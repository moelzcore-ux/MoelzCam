package com.example.film

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Hardware-accelerated H.264/MP4 encoder for VID 8 Super 8 reels.
 * Encodes a stream of Bitmaps into a standard .mp4 file using MediaCodec (COLOR_FormatSurface),
 * EGL14, and MediaMuxer with exact 18/24 FPS timestamps, compositing res/raw/super8_overlay.mp4
 * via an OpenGL ES Luminance Mask + Overlay Blend shader with automatic seamless looping.
 *
 * All EGL14, GLES20, SurfaceTexture, and MediaCodec work inside Writer is pinned to a single
 * dedicated OS thread so coroutine dispatcher hops never invalidate the current EGLDisplay/EGLContext.
 */
object Super8Mp4Encoder {
    private const val TAG = "Super8Mp4Encoder"
    private const val BIT_RATE = 2_800_000
    private const val I_FRAME_INTERVAL_SEC = 1
    private const val EGL_RECORDABLE_ANDROID = 0x3142
    private const val OVERLAY_RESOURCE_NAME = "super8_overlay"
    private const val DEFAULT_OVERLAY_OPACITY = 0.62f

    /**
     * Rounds dimension to a multiple of 16 (minimum 64) for maximum compatibility
     * across Qualcomm, MediaTek, Exynos, and software H.264 encoders.
     */
    fun alignDimension16(value: Int): Int = ((value + 8) / 16 * 16).coerceAtLeast(64)

    fun encodeFromJpegFiles(
        framePaths: List<String>,
        outputFile: File,
        fps: Int,
        context: Context? = null
    ): Boolean {
        if (framePaths.isEmpty()) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(framePaths.first(), bounds)
        val rawW = if (bounds.outWidth > 0) bounds.outWidth else 640
        val rawH = if (bounds.outHeight > 0) bounds.outHeight else 480
        val targetW = alignDimension16(maxOf(rawW, 640))
        val targetH = alignDimension16((targetW * rawH.toFloat() / rawW.toFloat()).toInt())

        val writer = Writer(
            outputFile = outputFile,
            width = targetW,
            height = targetH,
            fps = fps,
            context = context
        )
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
        fps: Int = 18,
        private val context: Context? = null,
        private val overlayOpacity: Float = DEFAULT_OVERLAY_OPACITY
    ) {
        val width: Int = alignDimension16(width)
        val height: Int = alignDimension16(height)
        val fps: Int = if (fps == 24) 24 else 18

        // Dedicated single thread owning EGLDisplay, EGLContext, SurfaceTexture, and MediaCodec
        private val encoderExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "Super8EglEncoder").apply { isDaemon = true }
        }

        private var encoder: MediaCodec? = null
        private var inputSurface: Surface? = null
        private var muxer: MediaMuxer? = null
        private var trackIndex = -1
        private var muxerStarted = false

        private var useCanvasFallback = false
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        // Base-only GL program (safe fallback when overlay asset is missing or unavailable)
        private var glBaseProgram = 0
        private var basePosHandle = -1
        private var baseTexHandle = -1
        private var baseTexUniform = -1
        private var glBaseTextureId = 0

        // Dual-texture GL program (Luminance Mask + Overlay Blend with OES SurfaceTexture)
        private var glOverlayProgram = 0
        private var ovPosHandle = -1
        private var ovBaseCoordHandle = -1
        private var ovCoordHandle = -1
        private var ovBaseTexUniform = -1
        private var ovTexUniform = -1
        private var ovTexMatrixUniform = -1
        private var ovOpacityUniform = -1
        private var glOverlayTextureId = 0

        private var vertexBuffer: FloatBuffer? = null
        private var baseTexBuffer: FloatBuffer? = null
        private var overlayTexBuffer: FloatBuffer? = null

        // Looping MediaExtractor + MediaCodec overlay decoder -> SurfaceTexture
        private var overlayDecoderActive = false
        private var overlayExtractor: MediaExtractor? = null
        private var overlayDecoder: MediaCodec? = null
        private var overlaySurface: Surface? = null
        private var overlaySurfaceTexture: SurfaceTexture? = null
        private var overlayHandlerThread: HandlerThread? = null
        private val overlayBufferInfo = MediaCodec.BufferInfo()
        private var overlayInputEos = false
        private var overlayFrameReady = false
        private val overlayFrameLock = Object()
        private var overlayNewFrameAvailable = false
        private val overlayTexMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

        private val bufferInfo = MediaCodec.BufferInfo()
        private var frameIndex = 0L
        private var writtenSamples = 0L
        private var lastPtsUs = -1L
        private val canvasPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val destRect = Rect(0, 0, this.width, this.height)

        private fun <T> runOnEncoderThread(block: () -> T): T {
            return encoderExecutor.submit(Callable { block() }).get()
        }

        fun start(): Boolean {
            if (encoderExecutor.isShutdown) return false
            return try {
                runOnEncoderThread { startOnThread() }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed starting Super8 encoder", t)
                abort()
                false
            }
        }

        fun writeFrame(bitmap: Bitmap) {
            if (encoderExecutor.isShutdown) return
            runOnEncoderThread {
                writeFrameOnThread(bitmap)
            }
        }

        fun finish(): Boolean {
            if (encoderExecutor.isShutdown) return false
            return try {
                runOnEncoderThread { finishOnThread() }
            } catch (t: Throwable) {
                Log.e(TAG, "Error finishing MP4 writer", t)
                runCatching {
                    if (!encoderExecutor.isShutdown) {
                        runOnEncoderThread { abortOnThread() }
                    }
                }
                false
            } finally {
                runCatching { encoderExecutor.shutdown() }
            }
        }

        fun abort() {
            if (!encoderExecutor.isShutdown) {
                runCatching {
                    runOnEncoderThread { abortOnThread() }
                }
                runCatching { encoderExecutor.shutdown() }
            }
        }

        private fun startOnThread(): Boolean {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            // Primary attempt: EGL14 + EGLExt.eglPresentationTimeANDROID + optional overlay MP4 decoder
            if (initCodecAndMuxer() && initEgl()) {
                useCanvasFallback = false
                initOverlayDecoderSafely()
                return true
            }
            releaseInternal()

            // Fallback attempt: Surface.lockCanvas + deterministic muxer timestamps (no overlay)
            if (initCodecAndMuxer()) {
                useCanvasFallback = true
                return true
            }
            releaseInternal()
            runCatching { outputFile.delete() }
            return false
        }

        private fun writeFrameOnThread(bitmap: Bitmap) {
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
                if (!ensureEglCurrent()) {
                    Log.w(TAG, "EGL context lost before frame render; skipping frame")
                    return
                }
                val hasOverlay = if (overlayDecoderActive) {
                    advanceOverlayFrame()
                } else {
                    false
                }
                renderBitmapToEgl(bitmap, useOverlay = hasOverlay)
                val ptsNs = frameIndex * 1_000_000_000L / fps
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            }
            frameIndex++
        }

        private fun finishOnThread(): Boolean {
            val enc = encoder ?: return false
            return try {
                if (frameIndex == 0L) {
                    abortOnThread()
                    return false
                }
                enc.signalEndOfInputStream()
                drainEncoder(enc, endOfStream = true)
                writtenSamples > 0L && outputFile.exists() && outputFile.length() > 0L
            } catch (t: Throwable) {
                Log.e(TAG, "Error draining MP4 encoder on finish", t)
                false
            } finally {
                releaseInternal()
                if (!outputFile.exists() || outputFile.length() == 0L || writtenSamples == 0L) {
                    runCatching { outputFile.delete() }
                }
            }
        }

        private fun abortOnThread() {
            releaseInternal()
            runCatching { outputFile.delete() }
        }

        private fun ensureEglCurrent(): Boolean {
            if (eglDisplay === EGL14.EGL_NO_DISPLAY ||
                eglContext === EGL14.EGL_NO_CONTEXT ||
                eglSurface === EGL14.EGL_NO_SURFACE
            ) {
                return false
            }
            if (EGL14.eglGetCurrentContext() == eglContext &&
                EGL14.eglGetCurrentDisplay() == eglDisplay
            ) {
                return true
            }
            return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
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
            val baseVertexShader = """
                attribute vec4 aPosition;
                attribute vec2 aTexCoord;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vTexCoord = aTexCoord;
                }
            """.trimIndent()
            val baseFragmentShader = """
                precision mediump float;
                varying vec2 vTexCoord;
                uniform sampler2D uTexture;
                void main() {
                    gl_FragColor = texture2D(uTexture, vTexCoord);
                }
            """.trimIndent()

            glBaseProgram = buildProgram(baseVertexShader, baseFragmentShader)
            basePosHandle = GLES20.glGetAttribLocation(glBaseProgram, "aPosition")
            baseTexHandle = GLES20.glGetAttribLocation(glBaseProgram, "aTexCoord")
            baseTexUniform = GLES20.glGetUniformLocation(glBaseProgram, "uTexture")

            // Dual-texture Super 8 compositing shader: Luminance Mask sprocket + Overlay Blend
            val overlayVertexShader = """
                attribute vec4 aPosition;
                attribute vec2 aBaseTexCoord;
                attribute vec2 aOverlayTexCoord;
                uniform mat4 uOverlayTexMatrix;
                varying vec2 vBaseTexCoord;
                varying vec2 vOverlayTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vBaseTexCoord = aBaseTexCoord;
                    vOverlayTexCoord = (uOverlayTexMatrix * vec4(aOverlayTexCoord, 0.0, 1.0)).xy;
                }
            """.trimIndent()
            val overlayFragmentShader = """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 vBaseTexCoord;
                varying vec2 vOverlayTexCoord;
                uniform sampler2D uBaseTex;
                uniform samplerExternalOES uOverlayTex;
                uniform float uOverlayOpacity;

                void main() {
                    vec3 baseColor = texture2D(uBaseTex, vBaseTexCoord).rgb;
                    vec3 ovColor   = texture2D(uOverlayTex, vOverlayTexCoord).rgb;

                    // 1. Deteksi lubang sprocket hitam pekat di sisi kiri (luminance sangat rendah)
                    float ovLuma = dot(ovColor, vec3(0.299, 0.587, 0.114));
                    float sprocketMask = smoothstep(0.04, 0.12, ovLuma);

                    // 2. Blend grain, debu, dan bercak menggunakan Overlay Blend agar kontras video tetap terjaga
                    vec3 blended = mix(
                        2.0 * baseColor * ovColor,
                        1.0 - 2.0 * (1.0 - baseColor) * (1.0 - ovColor),
                        step(0.5, baseColor)
                    );

                    // 3. Campur tekstur overlay (uOverlayOpacity ~0.55f - 0.70f) lalu timpa lubang sprocket hitam solid
                    vec3 finalColor = mix(baseColor, blended, uOverlayOpacity);
                    gl_FragColor = vec4(finalColor * sprocketMask, 1.0);
                }
            """.trimIndent()

            glOverlayProgram = buildProgram(overlayVertexShader, overlayFragmentShader)
            ovPosHandle = GLES20.glGetAttribLocation(glOverlayProgram, "aPosition")
            ovBaseCoordHandle = GLES20.glGetAttribLocation(glOverlayProgram, "aBaseTexCoord")
            ovCoordHandle = GLES20.glGetAttribLocation(glOverlayProgram, "aOverlayTexCoord")
            ovBaseTexUniform = GLES20.glGetUniformLocation(glOverlayProgram, "uBaseTex")
            ovTexUniform = GLES20.glGetUniformLocation(glOverlayProgram, "uOverlayTex")
            ovTexMatrixUniform = GLES20.glGetUniformLocation(glOverlayProgram, "uOverlayTexMatrix")
            ovOpacityUniform = GLES20.glGetUniformLocation(glOverlayProgram, "uOverlayOpacity")

            val textures = IntArray(2)
            GLES20.glGenTextures(2, textures, 0)
            glBaseTextureId = textures[0]
            glOverlayTextureId = textures[1]

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glBaseTextureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, glOverlayTextureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            val vertices = floatArrayOf(
                -1f, -1f,
                1f, -1f,
                -1f, 1f,
                1f, 1f
            )
            // GLUtils.texImage2D places Bitmap row 0 (top) at t=0, while NDC y=+1 is top of frame.
            val baseTexCoords = floatArrayOf(
                0f, 1f,
                1f, 1f,
                0f, 0f,
                1f, 0f
            )
            // SurfaceTexture transform matrix transforms standard GL bottom-up coords (0,0)..(1,1).
            val overlayTexCoords = floatArrayOf(
                0f, 0f,
                1f, 0f,
                0f, 1f,
                1f, 1f
            )

            vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(vertices); position(0) }
            baseTexBuffer = ByteBuffer.allocateDirect(baseTexCoords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(baseTexCoords); position(0) }
            overlayTexBuffer = ByteBuffer.allocateDirect(overlayTexCoords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(overlayTexCoords); position(0) }
        }

        private fun buildProgram(vertexCode: String, fragmentCode: String): Int {
            val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexCode)
            val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentCode)
            val program = GLES20.glCreateProgram()
            check(program != 0) { "glCreateProgram failed" }
            GLES20.glAttachShader(program, vShader)
            GLES20.glAttachShader(program, fShader)
            GLES20.glLinkProgram(program)
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)

            val linkStatus = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
            if (linkStatus[0] == 0) {
                val log = GLES20.glGetProgramInfoLog(program)
                GLES20.glDeleteProgram(program)
                error("Shader link failed: $log")
            }
            return program
        }

        private fun compileShader(type: Int, code: String): Int {
            val shader = GLES20.glCreateShader(type)
            check(shader != 0) { "glCreateShader failed for type $type" }
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
            val compiled = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
            if (compiled[0] == 0) {
                val log = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                error("Shader compile failed: $log")
            }
            return shader
        }

        private fun initOverlayDecoderSafely() {
            val ctx = context ?: return
            if (!ensureEglCurrent()) return
            var afd: AssetFileDescriptor? = null
            try {
                val resId = ctx.resources.getIdentifier(OVERLAY_RESOURCE_NAME, "raw", ctx.packageName)
                if (resId == 0) {
                    Log.w(TAG, "Overlay asset res/raw/$OVERLAY_RESOURCE_NAME not found; encoding without overlay.")
                    return
                }
                afd = ctx.resources.openRawResourceFd(resId) ?: return

                val extractor = MediaExtractor().apply {
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                overlayExtractor = extractor

                var videoTrackIdx = -1
                var videoFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("video/")) {
                        videoTrackIdx = i
                        videoFormat = fmt
                        break
                    }
                }
                if (videoTrackIdx < 0 || videoFormat == null) {
                    Log.w(TAG, "No video track in res/raw/$OVERLAY_RESOURCE_NAME; encoding without overlay.")
                    releaseOverlayDecoder()
                    return
                }

                extractor.selectTrack(videoTrackIdx)
                val mime = videoFormat.getString(MediaFormat.KEY_MIME) ?: "video/avc"

                val thread = HandlerThread("Super8OverlayFrameSync").apply { start() }
                overlayHandlerThread = thread
                val handler = Handler(thread.looper)

                val st = SurfaceTexture(glOverlayTextureId).apply {
                    setOnFrameAvailableListener({
                        synchronized(overlayFrameLock) {
                            overlayNewFrameAvailable = true
                            overlayFrameLock.notifyAll()
                        }
                    }, handler)
                }
                overlaySurfaceTexture = st
                val surf = Surface(st)
                overlaySurface = surf

                val decoder = MediaCodec.createDecoderByType(mime)
                overlayDecoder = decoder
                decoder.configure(videoFormat, surf, null, 0)
                decoder.start()

                overlayInputEos = false
                overlayFrameReady = false
                overlayDecoderActive = true
            } catch (t: Throwable) {
                Log.w(TAG, "Overlay decoder init failed; falling back to base encoding without overlay", t)
                releaseOverlayDecoder()
            } finally {
                runCatching { afd?.close() }
            }
        }

        /**
         * Decodes the next video frame from res/raw/super8_overlay.mp4 onto overlaySurfaceTexture,
         * seamlessly looping back to 0 when BUFFER_FLAG_END_OF_STREAM is reached.
         */
        private fun advanceOverlayFrame(): Boolean {
            if (!ensureEglCurrent()) return false
            val extractor = overlayExtractor ?: return false
            val decoder = overlayDecoder ?: return false
            val st = overlaySurfaceTexture ?: return false

            return try {
                var decodedOne = false
                var attempts = 0
                while (!decodedOne && attempts < 140) {
                    attempts++
                    if (!overlayInputEos) {
                        val inIdx = decoder.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = decoder.getInputBuffer(inIdx)
                            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                overlayInputEos = true
                            } else {
                                val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                                val flags = extractor.sampleFlags
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, flags)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = decoder.dequeueOutputBuffer(overlayBufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                        outIdx >= 0 -> {
                            val isEos = (overlayBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            val render = overlayBufferInfo.size > 0
                            if (render) {
                                synchronized(overlayFrameLock) {
                                    overlayNewFrameAvailable = false
                                }
                            }
                            decoder.releaseOutputBuffer(outIdx, render)

                            if (render) {
                                if (awaitOverlaySurfaceTexture() && ensureEglCurrent()) {
                                    st.updateTexImage()
                                    st.getTransformMatrix(overlayTexMatrix)
                                    overlayFrameReady = true
                                    decodedOne = true
                                }
                            }

                            if (isEos) {
                                // Seamless loop back to start of super8_overlay.mp4
                                extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                                decoder.flush()
                                overlayInputEos = false
                            }
                        }
                    }
                }
                overlayFrameReady
            } catch (t: Throwable) {
                Log.w(TAG, "Overlay decode step failed; falling back to base encoding", t)
                releaseOverlayDecoder()
                false
            }
        }

        private fun awaitOverlaySurfaceTexture(): Boolean {
            synchronized(overlayFrameLock) {
                val deadline = System.currentTimeMillis() + 350L
                while (!overlayNewFrameAvailable) {
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) return false
                    overlayFrameLock.wait(remaining)
                }
                overlayNewFrameAvailable = false
                return true
            }
        }

        private fun renderBitmapToEgl(bitmap: Bitmap, useOverlay: Boolean) {
            val uploadBmp = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            try {
                GLES20.glViewport(0, 0, width, height)
                GLES20.glClearColor(0f, 0f, 0f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                if (useOverlay && glOverlayProgram != 0) {
                    GLES20.glUseProgram(glOverlayProgram)

                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glBaseTextureId)
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)
                    GLES20.glUniform1i(ovBaseTexUniform, 0)

                    GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                    GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, glOverlayTextureId)
                    GLES20.glUniform1i(ovTexUniform, 1)

                    GLES20.glUniformMatrix4fv(ovTexMatrixUniform, 1, false, overlayTexMatrix, 0)
                    GLES20.glUniform1f(ovOpacityUniform, overlayOpacity.coerceIn(0f, 1f))

                    GLES20.glEnableVertexAttribArray(ovPosHandle)
                    GLES20.glVertexAttribPointer(ovPosHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                    GLES20.glEnableVertexAttribArray(ovBaseCoordHandle)
                    GLES20.glVertexAttribPointer(ovBaseCoordHandle, 2, GLES20.GL_FLOAT, false, 0, baseTexBuffer)
                    GLES20.glEnableVertexAttribArray(ovCoordHandle)
                    GLES20.glVertexAttribPointer(ovCoordHandle, 2, GLES20.GL_FLOAT, false, 0, overlayTexBuffer)

                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                    GLES20.glDisableVertexAttribArray(ovPosHandle)
                    GLES20.glDisableVertexAttribArray(ovBaseCoordHandle)
                    GLES20.glDisableVertexAttribArray(ovCoordHandle)
                } else {
                    GLES20.glUseProgram(glBaseProgram)

                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glBaseTextureId)
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)
                    GLES20.glUniform1i(baseTexUniform, 0)

                    GLES20.glEnableVertexAttribArray(basePosHandle)
                    GLES20.glVertexAttribPointer(basePosHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                    GLES20.glEnableVertexAttribArray(baseTexHandle)
                    GLES20.glVertexAttribPointer(baseTexHandle, 2, GLES20.GL_FLOAT, false, 0, baseTexBuffer)

                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                    GLES20.glDisableVertexAttribArray(basePosHandle)
                    GLES20.glDisableVertexAttribArray(baseTexHandle)
                }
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

        private fun releaseOverlayDecoder() {
            overlayDecoderActive = false
            overlayFrameReady = false
            overlayInputEos = false
            runCatching {
                overlaySurfaceTexture?.setOnFrameAvailableListener(null)
            }
            runCatching {
                overlayDecoder?.stop()
            }
            runCatching {
                overlayDecoder?.release()
            }
            overlayDecoder = null
            runCatching {
                overlayExtractor?.release()
            }
            overlayExtractor = null
            runCatching {
                overlaySurface?.release()
            }
            overlaySurface = null
            runCatching {
                overlaySurfaceTexture?.release()
            }
            overlaySurfaceTexture = null
            runCatching {
                overlayHandlerThread?.quitSafely()
            }
            overlayHandlerThread = null
        }

        private fun releaseInternal() {
            // Release SurfaceTexture while EGL context is still valid on this thread
            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                runCatching { ensureEglCurrent() }
            }
            releaseOverlayDecoder()

            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                runCatching {
                    ensureEglCurrent()
                    if (glBaseTextureId != 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(glBaseTextureId), 0)
                        glBaseTextureId = 0
                    }
                    if (glOverlayTextureId != 0) {
                        GLES20.glDeleteTextures(1, intArrayOf(glOverlayTextureId), 0)
                        glOverlayTextureId = 0
                    }
                    if (glBaseProgram != 0) {
                        GLES20.glDeleteProgram(glBaseProgram)
                        glBaseProgram = 0
                    }
                    if (glOverlayProgram != 0) {
                        GLES20.glDeleteProgram(glOverlayProgram)
                        glOverlayProgram = 0
                    }
                    EGL14.eglMakeCurrent(
                        eglDisplay,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT
                    )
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
