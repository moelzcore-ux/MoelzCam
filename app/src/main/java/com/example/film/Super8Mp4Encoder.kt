package com.example.film

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Hardware-accelerated H.264/MP4 encoder for VID 8 Super 8 reels.
 * Encodes a stream of Bitmaps directly into a standard .mp4 file using
 * MediaCodec (COLOR_FormatSurface) + MediaMuxer with exact 18/24 FPS timestamps.
 */
object Super8Mp4Encoder {
    private const val TAG = "Super8Mp4Encoder"
    private const val BIT_RATE = 2_800_000
    private const val I_FRAME_INTERVAL_SEC = 1
    private const val EGL_RECORDABLE_ANDROID = 0x3142

    /**
     * Rounds dimension to a multiple of 16 (minimum 64) for maximum compatibility
     * across Qualcomm, MediaTek, Exynos, and software H.264 encoders.
     */
    fun alignDimension16(value: Int): Int = ((value + 8) / 16 * 16).coerceAtLeast(64)

    fun encodeFromJpegFiles(
        framePaths: List<String>,
        outputFile: File,
        fps: Int
    ): Boolean {
        if (framePaths.isEmpty()) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(framePaths.first(), bounds)
        val rawW = if (bounds.outWidth > 0) bounds.outWidth else 640
        val rawH = if (bounds.outHeight > 0) bounds.outHeight else 480
        val targetW = alignDimension16(maxOf(rawW, 640))
        val targetH = alignDimension16((targetW * rawH.toFloat() / rawW.toFloat()).toInt())

        val writer = Writer(outputFile = outputFile, width = targetW, height = targetH, fps = fps)
        if (!writer.start()) return false
        var success = false
        try {
            for (path in framePaths) {
                val bmp = BitmapFactory.decodeFile(path) ?: continue
                try {
                    writer.writeFrame(bmp)
                } finally {
                    bmp.recycle()
                }
            }
            success = writer.finish()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed encoding MP4 from JPEG frames", t)
            writer.abort()
        }
        return success
    }

    class Writer(
        private val outputFile: File,
        width: Int = 640,
        height: Int = 480,
        fps: Int = 18
    ) {
        val width: Int = alignDimension16(width)
        val height: Int = alignDimension16(height)
        val fps: Int = if (fps == 24) 24 else 18

        private var encoder: MediaCodec? = null
        private var inputSurface: Surface? = null
        private var muxer: MediaMuxer? = null
        private var trackIndex = -1
        private var muxerStarted = false

        private var useCanvasFallback = false
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var glProgram = 0
        private var glTextureId = 0
        private var posHandle = 0
        private var texHandle = 0
        private var vertexBuffer: FloatBuffer? = null
        private var texBuffer: FloatBuffer? = null

        private val bufferInfo = MediaCodec.BufferInfo()
        private var frameIndex = 0L
        private var writtenSamples = 0L
        private var lastPtsUs = -1L
        private val canvasPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val destRect = Rect(0, 0, this.width, this.height)

        fun start(): Boolean {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            // Primary attempt: EGL14 + EGLExt.eglPresentationTimeANDROID
            if (initCodecAndMuxer() && initEgl()) {
                useCanvasFallback = false
                return true
            }
            releaseInternal()

            // Fallback attempt: Surface.lockCanvas + deterministic muxer timestamps
            if (initCodecAndMuxer()) {
                useCanvasFallback = true
                return true
            }
            releaseInternal()
            runCatching { outputFile.delete() }
            return false
        }

        fun writeFrame(bitmap: Bitmap) {
            val enc = encoder ?: return
            drainEncoder(enc, endOfStream = false)

            if (useCanvasFallback) {
                val surface = inputSurface ?: return
                val canvas = surface.lockCanvas(null)
                try {
                    canvas.drawBitmap(bitmap, null, destRect, canvasPaint)
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }
            } else {
                renderBitmapToEgl(bitmap)
                val ptsNs = frameIndex * 1_000_000_000L / fps
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            }
            frameIndex++
        }

        fun finish(): Boolean {
            val enc = encoder ?: return false
            return try {
                if (frameIndex == 0L) {
                    abort()
                    return false
                }
                enc.signalEndOfInputStream()
                drainEncoder(enc, endOfStream = true)
                val ok = writtenSamples > 0L && outputFile.exists() && outputFile.length() > 0L
                releaseInternal()
                if (!ok) runCatching { outputFile.delete() }
                ok
            } catch (t: Throwable) {
                Log.e(TAG, "Error finishing MP4 writer", t)
                abort()
                false
            }
        }

        fun abort() {
            releaseInternal()
            runCatching { outputFile.delete() }
        }

        private fun initCodecAndMuxer(): Boolean {
            return try {
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SEC)
                }

                val codec = createAvcEncoder(format) ?: return false
                encoder = codec
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = codec.createInputSurface()
                codec.start()

                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                trackIndex = -1
                muxerStarted = false
                frameIndex = 0L
                writtenSamples = 0L
                lastPtsUs = -1L
                true
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to init MediaCodec/MediaMuxer", t)
                false
            }
        }

        private fun createAvcEncoder(format: MediaFormat): MediaCodec? {
            runCatching {
                return MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val codecName = list.findEncoderForFormat(format) ?: return null
            return runCatching { MediaCodec.createByCodecName(codecName) }.getOrNull()
        }

        private fun initEgl(): Boolean {
            return try {
                val surface = inputSurface ?: return false
                eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                if (eglDisplay === EGL14.EGL_NO_DISPLAY) return false

                val version = IntArray(2)
                if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

                val config = chooseEglConfig(withRecordableFlag = true)
                    ?: chooseEglConfig(withRecordableFlag = false)
                    ?: return false

                val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                eglContext = EGL14.eglCreateContext(
                    eglDisplay,
                    config,
                    EGL14.EGL_NO_CONTEXT,
                    contextAttribs,
                    0
                )
                if (eglContext === EGL14.EGL_NO_CONTEXT) return false

                val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
                eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surface, surfaceAttribs, 0)
                if (eglSurface === EGL14.EGL_NO_SURFACE) return false

                if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false

                initGlObjects()
                true
            } catch (t: Throwable) {
                Log.w(TAG, "EGL init failed, will use Surface.lockCanvas fallback", t)
                false
            }
        }

        private fun chooseEglConfig(withRecordableFlag: Boolean): EGLConfig? {
            val attribs = if (withRecordableFlag) {
                intArrayOf(
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL_RECORDABLE_ANDROID, 1,
                    EGL14.EGL_NONE
                )
            } else {
                intArrayOf(
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_NONE
                )
            }
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            val ok = EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, configs.size, numConfigs, 0)
            return if (ok && numConfigs[0] > 0) configs[0] else null
        }

        private fun initGlObjects() {
            val vertexShaderCode = """
                attribute vec4 aPosition;
                attribute vec2 aTexCoord;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vTexCoord = aTexCoord;
                }
            """.trimIndent()
            val fragmentShaderCode = """
                precision mediump float;
                varying vec2 vTexCoord;
                uniform sampler2D uTexture;
                void main() {
                    gl_FragColor = texture2D(uTexture, vTexCoord);
                }
            """.trimIndent()

            val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode)
            val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode)
            glProgram = GLES20.glCreateProgram().also { prog ->
                GLES20.glAttachShader(prog, vShader)
                GLES20.glAttachShader(prog, fShader)
                GLES20.glLinkProgram(prog)
            }
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)

            posHandle = GLES20.glGetAttribLocation(glProgram, "aPosition")
            texHandle = GLES20.glGetAttribLocation(glProgram, "aTexCoord")

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            glTextureId = textures[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glTextureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            val vertices = floatArrayOf(
                -1f, -1f,
                1f, -1f,
                -1f, 1f,
                1f, 1f
            )
            // GLUtils.texImage2D puts Bitmap row 0 (top) at t=0, while NDC y=+1 is top of frame.
            val texCoords = floatArrayOf(
                0f, 1f,
                1f, 1f,
                0f, 0f,
                1f, 0f
            )
            vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(vertices); position(0) }
            texBuffer = ByteBuffer.allocateDirect(texCoords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(texCoords); position(0) }
        }

        private fun compileShader(type: Int, code: String): Int {
            return GLES20.glCreateShader(type).also { shader ->
                GLES20.glShaderSource(shader, code)
                GLES20.glCompileShader(shader)
            }
        }

        private fun renderBitmapToEgl(bitmap: Bitmap) {
            val uploadBmp = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            try {
                GLES20.glViewport(0, 0, width, height)
                GLES20.glClearColor(0f, 0f, 0f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                GLES20.glUseProgram(glProgram)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glTextureId)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)

                GLES20.glEnableVertexAttribArray(posHandle)
                GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                GLES20.glEnableVertexAttribArray(texHandle)
                GLES20.glVertexAttribPointer(texHandle, 2, GLES20.GL_FLOAT, false, 0, texBuffer)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                GLES20.glDisableVertexAttribArray(posHandle)
                GLES20.glDisableVertexAttribArray(texHandle)
            } finally {
                if (uploadBmp !== bitmap) uploadBmp.recycle()
            }
        }

        private fun drainEncoder(enc: MediaCodec, endOfStream: Boolean) {
            val mux = muxer ?: return
            var tryAgainLoops = 0
            while (true) {
                val outputIndex = enc.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) break
                        tryAgainLoops++
                        if (tryAgainLoops > 250) break
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = mux.addTrack(enc.outputFormat)
                            mux.start()
                            muxerStarted = true
                        }
                    }
                    outputIndex >= 0 -> {
                        val encodedData = enc.getOutputBuffer(outputIndex)
                        if (encodedData != null) {
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                bufferInfo.size = 0
                            }
                            if (bufferInfo.size > 0 && muxerStarted) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                if (useCanvasFallback) {
                                    bufferInfo.presentationTimeUs = writtenSamples * 1_000_000L / fps
                                }
                                if (bufferInfo.presentationTimeUs <= lastPtsUs) {
                                    bufferInfo.presentationTimeUs = lastPtsUs + 1L
                                }
                                lastPtsUs = bufferInfo.presentationTimeUs
                                mux.writeSampleData(trackIndex, encodedData, bufferInfo)
                                writtenSamples++
                            }
                        }
                        enc.releaseOutputBuffer(outputIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            break
                        }
                    }
                }
            }
        }

        private fun releaseInternal() {
            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                runCatching {
                    EGL14.eglMakeCurrent(
                        eglDisplay,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT
                    )
                    if (glTextureId != 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(glTextureId), 0)
                        glTextureId = 0
                    }
                    if (glProgram != 0) {
                        GLES20.glDeleteProgram(glProgram)
                        glProgram = 0
                    }
                    if (eglSurface !== EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroySurface(eglDisplay, eglSurface)
                        eglSurface = EGL14.EGL_NO_SURFACE
                    }
                    if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(eglDisplay, eglContext)
                        eglContext = EGL14.EGL_NO_CONTEXT
                    }
                    EGL14.eglTerminate(eglDisplay)
                }
                eglDisplay = EGL14.EGL_NO_DISPLAY
            }
            runCatching {
                encoder?.stop()
            }
            runCatching {
                encoder?.release()
            }
            encoder = null
            runCatching {
                inputSurface?.release()
            }
            inputSurface = null
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching {
                muxer?.release()
            }
            muxer = null
            muxerStarted = false
        }
    }
}
