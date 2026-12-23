package com.example.film

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.media.Image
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
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.example.R
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Hardware-accelerated H.264/MP4 encoder for VID 8 Super 8 reels.
 * Locked to 1280x720 (16:9 LANDSCAPE) output and composites res/raw/super8_overlay.mp4
 * using a 2-pass OpenGL ES analog film pipeline:
 *  - Pass 1 (Ping-Pong FBO): Subtle gate weave (±0.0015) and ~20% temporal motion blending.
 *  - Pass 2 (Window Surface): 9-tap soft optical blur (1.2-1.8 texel), warm bloom/halation
 *    (luma > 0.68 with smooth knee), dynamic edge light leaks, subtle flicker, lifted blacks (~0.042),
 *    fine dynamic film grain, and final Multiply Blend (filmColor * ovColor) with R.raw.super8_overlay.
 *
 * All EGL14, GLES20, FBO, SurfaceTexture, and MediaCodec work inside Writer is pinned to a single
 * dedicated OS thread so coroutine dispatcher hops never invalidate the current EGLDisplay/EGLContext.
 */
object Super8Mp4Encoder {
    private const val TAG = "Super8Mp4Encoder"
    private const val OVERLAY_TAG = "Super8Overlay"
    private const val BIT_RATE = 3_200_000
    private const val I_FRAME_INTERVAL_SEC = 1
    private const val EGL_RECORDABLE_ANDROID = 0x3142

    const val OUTPUT_WIDTH = 1280
    const val OUTPUT_HEIGHT = 720

    /**
     * Rounds dimension to a multiple of 16 (minimum 64) for maximum compatibility
     * across Qualcomm, MediaTek, Exynos, and software H.264 encoders.
     */
    fun alignDimension16(value: Int): Int = ((value + 8) / 16 * 16).coerceAtLeast(64)

    fun hasOverlayAsset(context: Context?): Boolean {
        val ctx = context ?: return false
        var afd: AssetFileDescriptor? = null
        return try {
            afd = ctx.resources.openRawResourceFd(R.raw.super8_overlay)
            val available = afd != null && afd.length > 0L
            Log.d(OVERLAY_TAG, "Overlay asset check: available=$available length=${afd?.length ?: -1L}")
            available
        } catch (e: Resources.NotFoundException) {
            Log.e(OVERLAY_TAG, "R.raw.super8_overlay resource not found", e)
            false
        } catch (t: Throwable) {
            Log.e(OVERLAY_TAG, "Failed opening R.raw.super8_overlay asset check", t)
            false
        } finally {
            try {
                afd?.close()
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed closing AssetFileDescriptor during overlay check", t)
            }
        }
    }

    fun encodeFromJpegFiles(
        framePaths: List<String>,
        outputFile: File,
        fps: Int,
        context: Context? = null
    ): Boolean {
        if (framePaths.isEmpty()) return false
        if (encodeWithWriter(framePaths, outputFile, fps, context, preferSoftwareEncoder = false)) {
            return true
        }
        return encodeFromJpegFilesFallback(framePaths, outputFile, fps, context)
    }

    /**
     * Fallback pipeline invoked when the primary hardware/default Surface encoder produces 0 samples
     * or fails EGL swap:
     * 1. Retries OpenGL ES analog pipeline + R.raw.super8_overlay compositing using a software AVC Surface encoder.
     * 2. If Surface encoding still yields 0 samples, encodes directly via COLOR_FormatYUV420Flexible ByteBuffers.
     */
    fun encodeFromJpegFilesFallback(
        framePaths: List<String>,
        outputFile: File,
        fps: Int,
        context: Context? = null,
        skipSurfaceSoftwareRetry: Boolean = false
    ): Boolean {
        if (framePaths.isEmpty()) return false
        if (!skipSurfaceSoftwareRetry &&
            encodeWithWriter(framePaths, outputFile, fps, context, preferSoftwareEncoder = true)
        ) {
            return true
        }
        return encodeWithByteBufferYuv420(framePaths, outputFile, fps)
    }

    private fun resolveTargetDimensions(): Pair<Int, Int> = OUTPUT_WIDTH to OUTPUT_HEIGHT

    private fun encodeWithWriter(
        framePaths: List<String>,
        outputFile: File,
        fps: Int,
        context: Context?,
        preferSoftwareEncoder: Boolean
    ): Boolean {
        val (targetW, targetH) = resolveTargetDimensions()
        val writer = Writer(
            outputFile = outputFile,
            width = targetW,
            height = targetH,
            fps = fps,
            context = context,
            preferSoftwareEncoder = preferSoftwareEncoder
        )
        if (!writer.start()) return false
        var success = false
        var lastBmp: Bitmap? = null
        try {
            var written = 0
            for (path in framePaths) {
                val bmp = BitmapFactory.decodeFile(path) ?: continue
                writer.writeFrame(bmp)
                written++
                lastBmp?.recycle()
                lastBmp = bmp
            }
            if (written == 1 && lastBmp != null) {
                writer.writeFrame(lastBmp)
            }
            success = writer.finish()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed encoding MP4 from JPEG frames (preferSoftware=$preferSoftwareEncoder)", t)
            writer.abort()
        } finally {
            lastBmp?.recycle()
        }
        return success
    }

    internal fun isEmulatorBuildProperties(
        fingerprint: String,
        hardware: String,
        board: String,
        device: String,
        model: String,
        product: String,
        host: String = ""
    ): Boolean {
        val fp = fingerprint.lowercase()
        val hw = hardware.lowercase()
        val brd = board.lowercase()
        val dev = device.lowercase()
        val mdl = model.lowercase()
        val prd = product.lowercase()
        val hst = host.lowercase()
        return fp.contains("generic") ||
            fp.contains("emulator") ||
            fp.contains("sdk_gphone") ||
            fp.contains("aosp_cf") ||
            fp.contains("vsoc") ||
            fp.contains("cutf") ||
            hw.contains("goldfish") ||
            hw.contains("ranchu") ||
            hw.contains("cutf") ||
            hw.contains("vsoc") ||
            hw.contains("vbox") ||
            brd.contains("goldfish") ||
            brd.contains("ranchu") ||
            brd.contains("cutf") ||
            brd.contains("vsoc") ||
            dev.contains("generic") ||
            dev.contains("emulator") ||
            dev.contains("emu64") ||
            dev.contains("vsoc") ||
            dev.contains("cutf") ||
            mdl.contains("emulator") ||
            mdl.contains("android sdk built for") ||
            mdl.contains("sdk_gphone") ||
            mdl.contains("cuttlefish") ||
            mdl.contains("gce") ||
            prd.contains("sdk") ||
            prd.contains("emulator") ||
            prd.contains("emu64") ||
            prd.contains("aosp_cf") ||
            prd.contains("cf_x86") ||
            prd.contains("cf_arm") ||
            prd.contains("vsoc") ||
            hst.contains("abfarm")
    }

    private fun isRunningOnEmulator(): Boolean {
        if (isEmulatorBuildProperties(
                fingerprint = Build.FINGERPRINT,
                hardware = Build.HARDWARE,
                board = Build.BOARD,
                device = Build.DEVICE,
                model = Build.MODEL,
                product = Build.PRODUCT,
                host = Build.HOST
            )
        ) {
            return true
        }
        return runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                val n = info.name.lowercase()
                n.contains("goldfish") || n.contains("ranchu") || n.contains("virtio") || n.contains("cuttlefish")
            }
        }.getOrDefault(false)
    }

    private fun isBuggyEmulatorHardwareCodec(info: MediaCodecInfo): Boolean {
        val name = info.name.lowercase()
        return name.contains("goldfish") ||
            name.contains("ranchu") ||
            name.contains("virtio") ||
            name.contains("v4l2")
    }

    private fun isSoftwareCodec(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (info.isSoftwareOnly) return true
        }
        val name = info.name.lowercase()
        return name.startsWith("omx.google.") || name.startsWith("c2.android.")
    }

    internal fun parseAnnexBCsdBuffers(configBytes: ByteArray): Pair<ByteArray?, ByteArray?> {
        if (configBytes.isEmpty()) return null to null
        val startOffsets = ArrayList<Int>()
        val startCodeLengths = ArrayList<Int>()
        var i = 0
        while (i + 3 < configBytes.size) {
            if (configBytes[i] == 0.toByte() && configBytes[i + 1] == 0.toByte()) {
                if (configBytes[i + 2] == 1.toByte()) {
                    startOffsets.add(i)
                    startCodeLengths.add(3)
                    i += 3
                    continue
                } else if (i + 4 < configBytes.size &&
                    configBytes[i + 2] == 0.toByte() &&
                    configBytes[i + 3] == 1.toByte()
                ) {
                    startOffsets.add(i)
                    startCodeLengths.add(4)
                    i += 4
                    continue
                }
            }
            i++
        }
        if (startOffsets.isEmpty()) return configBytes to null

        var sps: ByteArray? = null
        var pps: ByteArray? = null
        for (idx in startOffsets.indices) {
            val start = startOffsets[idx]
            val scLen = startCodeLengths[idx]
            val end = if (idx + 1 < startOffsets.size) startOffsets[idx + 1] else configBytes.size
            if (start + scLen >= end) continue
            val nalType = configBytes[start + scLen].toInt() and 0x1F
            val nalSlice = configBytes.copyOfRange(start, end)
            when (nalType) {
                7 -> if (sps == null) sps = nalSlice
                8 -> if (pps == null) pps = nalSlice
            }
        }
        return if (sps != null) (sps to pps) else (configBytes to null)
    }

    private fun copyDirectBuffer(bytes: ByteArray): ByteBuffer {
        return ByteBuffer.allocateDirect(bytes.size).apply {
            put(bytes)
            flip()
        }
    }

    private fun applyAvcCsdIfMissing(format: MediaFormat, codecConfig: ByteArray?): MediaFormat {
        val existingCsd0 = if (format.containsKey("csd-0")) format.getByteBuffer("csd-0") else null
        val existingCsd1 = if (format.containsKey("csd-1")) format.getByteBuffer("csd-1") else null

        var sps: ByteArray? = null
        var pps: ByteArray? = null

        if (existingCsd0 != null && existingCsd0.remaining() > 0) {
            val csd0Bytes = ByteArray(existingCsd0.remaining())
            existingCsd0.duplicate().get(csd0Bytes)
            if (existingCsd1 != null && existingCsd1.remaining() > 0) {
                val csd1Bytes = ByteArray(existingCsd1.remaining())
                existingCsd1.duplicate().get(csd1Bytes)
                format.setByteBuffer("csd-0", copyDirectBuffer(csd0Bytes))
                format.setByteBuffer("csd-1", copyDirectBuffer(csd1Bytes))
                return format
            }
            val parsed = parseAnnexBCsdBuffers(csd0Bytes)
            sps = parsed.first
            pps = parsed.second
        }

        if ((sps == null || pps == null) && codecConfig != null && codecConfig.isNotEmpty()) {
            val parsedCfg = parseAnnexBCsdBuffers(codecConfig)
            if (sps == null) sps = parsedCfg.first
            if (pps == null) pps = parsedCfg.second
        }

        if (sps != null) {
            format.setByteBuffer("csd-0", copyDirectBuffer(sps))
        }
        if (pps != null) {
            format.setByteBuffer("csd-1", copyDirectBuffer(pps))
        }
        return format
    }

    private fun hasValidAvcCsd(format: MediaFormat): Boolean {
        val csd0 = if (format.containsKey("csd-0")) format.getByteBuffer("csd-0") else null
        val hasCsd0 = csd0 != null && csd0.remaining() > 0
        if (hasCsd0) {
            val csd1 = if (format.containsKey("csd-1")) format.getByteBuffer("csd-1") else null
            if (csd1 == null || csd1.remaining() <= 0) {
                Log.w(TAG, "AVC format has csd-0 (${csd0!!.remaining()}B) without separate csd-1")
            }
        }
        return hasCsd0
    }

    internal fun normalizeMuxerPtsUs(
        rawPtsUs: Long,
        firstPtsUs: Long,
        lastWrittenPtsUs: Long
    ): Pair<Long, Long> {
        val origin = if (firstPtsUs < 0L) rawPtsUs.coerceAtLeast(0L) else firstPtsUs
        val relative = (rawPtsUs - origin).coerceAtLeast(0L)
        val monotonic = if (lastWrittenPtsUs >= 0L && relative <= lastWrittenPtsUs) {
            lastWrittenPtsUs + 1L
        } else {
            relative
        }
        return origin to monotonic
    }

    internal fun toMuxerSampleFlags(codecFlags: Int): Int {
        return if ((codecFlags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
            MediaCodec.BUFFER_FLAG_KEY_FRAME
        } else {
            0
        }
    }

    private fun findAvcEncoder(
        format: MediaFormat,
        requiredColorFormat: Int,
        preferSoftware: Boolean
    ): MediaCodec? {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val candidates = list.codecInfos.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }
        }

        val matching = candidates.filter { info ->
            runCatching {
                val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                val supportsColor = caps.colorFormats.any { it == requiredColorFormat }
                supportsColor && (caps.isFormatSupported(format) || caps.videoCapabilities?.isSizeSupported(
                    format.getInteger(MediaFormat.KEY_WIDTH),
                    format.getInteger(MediaFormat.KEY_HEIGHT)
                ) == true)
            }.getOrDefault(false)
        }

        val onEmulator = isRunningOnEmulator()
        val preferSwOrder = preferSoftware || onEmulator
        val ordered = if (preferSoftware) {
            val swOnly = matching.filter { isSoftwareCodec(it) }
            swOnly.ifEmpty { matching.filterNot { isBuggyEmulatorHardwareCodec(it) }.ifEmpty { matching } }
        } else if (preferSwOrder) {
            matching.sortedBy { info ->
                when {
                    isSoftwareCodec(info) -> 0
                    isBuggyEmulatorHardwareCodec(info) -> 2
                    else -> 1
                }
            }
        } else {
            matching.sortedBy { info ->
                when {
                    isBuggyEmulatorHardwareCodec(info) -> 2
                    isSoftwareCodec(info) -> 1
                    else -> 0
                }
            }
        }

        for (info in ordered) {
            runCatching {
                return MediaCodec.createByCodecName(info.name)
            }
        }

        if (!preferSoftware && !onEmulator) {
            runCatching {
                return MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
            val codecName = list.findEncoderForFormat(format) ?: return null
            return runCatching { MediaCodec.createByCodecName(codecName) }.getOrNull()
        }
        return null
    }

    private fun findSoftwareVideoDecoder(mime: String): MediaCodec? {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val softwareDecoders = list.codecInfos.filter { info ->
            !info.isEncoder &&
                isSoftwareCodec(info) &&
                info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
        for (info in softwareDecoders) {
            try {
                return MediaCodec.createByCodecName(info.name)
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed creating software overlay decoder ${info.name}", t)
            }
        }
        return null
    }

    /**
     * Universal software/ByteBuffer fallback locked to 1280x720 (16:9 landscape)
     * using COLOR_FormatYUV420Flexible (no EGLSurface required).
     */
    private fun encodeWithByteBufferYuv420(
        framePaths: List<String>,
        outputFile: File,
        fps: Int
    ): Boolean {
        val normalizedFps = if (fps == 24) 24 else 18
        val (targetW, targetH) = resolveTargetDimensions()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, targetW, targetH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, normalizedFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SEC)
        }

        val codec = findAvcEncoder(
            format = format,
            requiredColorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            preferSoftware = true
        ) ?: findAvcEncoder(
            format = format,
            requiredColorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            preferSoftware = false
        ) ?: return false

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        data class QueuedSample(val data: ByteArray, val info: MediaCodec.BufferInfo)

        var muxer: MediaMuxer? = null
        var pendingFormat: MediaFormat? = null
        var pendingCodecConfig: ByteArray? = null
        var trackIndex = -1
        var muxerStarted = false
        var muxerStopped = false
        var muxerStopAttempted = false
        var pendingFirstSample: QueuedSample? = null
        var writtenSamples = 0L
        var firstPtsUs = -1L
        var lastPtsUs = -1L
        val bufferInfo = MediaCodec.BufferInfo()
        val scaledBmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val scaledCanvas = Canvas(scaledBmp)
        val scaledPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dstRect = Rect(0, 0, targetW, targetH)
        val argbPixels = IntArray(targetW * targetH)

        fun writeSampleToMuxer(data: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (info.size <= 0 || data.remaining() <= 0) return
            if (!muxerStarted) {
                val fmt = applyAvcCsdIfMissing(pendingFormat ?: codec.outputFormat, pendingCodecConfig)
                if (!hasValidAvcCsd(fmt)) {
                    Log.w(TAG, "Skipping YUV fallback MediaMuxer start: missing AVC csd-0")
                    return
                }
                val createdMuxer = MediaMuxer(
                    outputFile.absolutePath,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                ).apply {
                    setOrientationHint(0)
                }
                trackIndex = createdMuxer.addTrack(fmt)
                createdMuxer.start()
                muxer = createdMuxer
                muxerStarted = true
                muxerStopped = false
                muxerStopAttempted = false
            }
            if (trackIndex < 0) return
            val (originPts, normalizedPts) = normalizeMuxerPtsUs(
                rawPtsUs = info.presentationTimeUs,
                firstPtsUs = firstPtsUs,
                lastWrittenPtsUs = lastPtsUs
            )
            firstPtsUs = originPts
            lastPtsUs = normalizedPts
            info.presentationTimeUs = normalizedPts
            muxer?.writeSampleData(trackIndex, data, info)
            writtenSamples++
        }

        fun flushPendingFirstSampleIfNeeded() {
            val first = pendingFirstSample ?: return
            pendingFirstSample = null
            writeSampleToMuxer(copyDirectBuffer(first.data), first.info)
        }

        fun drainYuvEncoder(endOfStream: Boolean) {
            var tryAgainLoops = 0
            val maxLoops = if (writtenSamples == 0L && pendingFirstSample == null) 300 else 250
            while (true) {
                val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) break
                        tryAgainLoops++
                        if (tryAgainLoops > maxLoops) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            pendingFormat = codec.outputFormat
                        }
                    }
                    outIdx >= 0 -> {
                        tryAgainLoops = 0
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val encoded = codec.getOutputBuffer(outIdx)
                        if (encoded != null &&
                            bufferInfo.size > 0 &&
                            bufferInfo.offset >= 0 &&
                            bufferInfo.offset + bufferInfo.size <= encoded.capacity()
                        ) {
                            val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                            if (isCodecConfig) {
                                encoded.position(bufferInfo.offset)
                                encoded.limit(bufferInfo.offset + bufferInfo.size)
                                val cfg = ByteArray(bufferInfo.size)
                                encoded.get(cfg)
                                pendingCodecConfig = cfg
                                if (!isKeyFrame) {
                                    bufferInfo.size = 0
                                }
                            }
                            if (bufferInfo.size > 0) {
                                if (!muxerStarted && pendingFirstSample == null && !isKeyFrame) {
                                    // Wait for the first keyframe before starting MediaMuxer
                                } else {
                                    val cleanFlags = toMuxerSampleFlags(bufferInfo.flags)
                                    val samplePtsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L)
                                    encoded.position(bufferInfo.offset)
                                    encoded.limit(bufferInfo.offset + bufferInfo.size)
                                    if (!muxerStarted && pendingFirstSample == null) {
                                        val copy = ByteArray(bufferInfo.size)
                                        encoded.get(copy)
                                        val copyInfo = MediaCodec.BufferInfo().apply {
                                            set(0, copy.size, samplePtsUs, cleanFlags)
                                        }
                                        pendingFirstSample = QueuedSample(copy, copyInfo)
                                    } else if (pendingFormat == null && pendingCodecConfig == null && !muxerStarted && !endOfStream) {
                                        // Wait for INFO_OUTPUT_FORMAT_CHANGED or CODEC_CONFIG so CSD is ready
                                    } else {
                                        flushPendingFirstSampleIfNeeded()
                                        val sampleInfo = MediaCodec.BufferInfo().apply {
                                            set(bufferInfo.offset, bufferInfo.size, samplePtsUs, cleanFlags)
                                        }
                                        writeSampleToMuxer(encoded, sampleInfo)
                                    }
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (isEos) {
                            break
                        }
                    }
                }
            }
            if (endOfStream && pendingFirstSample != null) {
                val single = pendingFirstSample!!
                flushPendingFirstSampleIfNeeded()
                if (muxerStarted && writtenSamples > 0L) {
                    val secondInfo = MediaCodec.BufferInfo().apply {
                        set(
                            0,
                            single.data.size,
                            single.info.presentationTimeUs + 1_000_000L / normalizedFps,
                            single.info.flags
                        )
                    }
                    writeSampleToMuxer(copyDirectBuffer(single.data), secondInfo)
                }
            }
        }

        return try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val expandedPaths = if (framePaths.size == 1) listOf(framePaths[0], framePaths[0]) else framePaths
            var frameIdx = 0L
            for (path in expandedPaths) {
                val decoded = BitmapFactory.decodeFile(path) ?: continue
                try {
                    scaledCanvas.drawBitmap(decoded, null, dstRect, scaledPaint)
                } finally {
                    decoded.recycle()
                }
                scaledBmp.getPixels(argbPixels, 0, targetW, 0, 0, targetW, targetH)

                var queued = false
                var inputWaits = 0
                while (!queued && inputWaits < 120) {
                    drainYuvEncoder(endOfStream = false)
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val ptsUs = (frameIdx + 1L) * 1_000_000L / normalizedFps
                        val image = runCatching { codec.getInputImage(inIdx) }.getOrNull()
                        val bytesWritten = if (image != null) {
                            fillYuvImageFromArgb(image, argbPixels, targetW, targetH)
                        } else {
                            val buf = codec.getInputBuffer(inIdx)
                            if (buf != null) fillI420BufferFromArgb(buf, argbPixels, targetW, targetH) else 0
                        }
                        if (bytesWritten > 0) {
                            codec.queueInputBuffer(inIdx, 0, bytesWritten, ptsUs, 0)
                            frameIdx++
                        } else {
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, 0)
                        }
                        queued = true
                    } else {
                        inputWaits++
                    }
                }
            }

            if (frameIdx == 0L) return false

            var eosQueued = false
            var eosWaits = 0
            while (!eosQueued && eosWaits < 80) {
                drainYuvEncoder(endOfStream = false)
                val inIdx = codec.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val ptsUs = (frameIdx + 1L) * 1_000_000L / normalizedFps
                    codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosQueued = true
                } else {
                    eosWaits++
                }
            }
            drainYuvEncoder(endOfStream = true)
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted && trackIndex >= 0 && writtenSamples > 0L && !muxerStopped && !muxerStopAttempted) {
                muxerStopAttempted = true
                Thread.yield()
                try {
                    muxer?.stop()
                    muxerStopped = true
                } catch (stopErr: Throwable) {
                    Log.e(
                        TAG,
                        "YUV fallback MediaMuxer.stop() failed (trackIndex=$trackIndex writtenSamples=$writtenSamples lastPtsUs=$lastPtsUs)",
                        stopErr
                    )
                }
            }
            muxerStopped && writtenSamples > 0L && outputFile.exists() && outputFile.length() > 0L
        } catch (t: Throwable) {
            Log.e(TAG, "ByteBuffer YUV420 fallback encoding failed", t)
            false
        } finally {
            scaledBmp.recycle()
            pendingFirstSample = null
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted && trackIndex >= 0 && writtenSamples > 0L && !muxerStopped && !muxerStopAttempted) {
                muxerStopAttempted = true
                runCatching {
                    Thread.yield()
                    muxer?.stop()
                    muxerStopped = true
                }.onFailure { err ->
                    Log.e(TAG, "Failed stopping YUV fallback MediaMuxer", err)
                }
            }
            runCatching { muxer?.release() }
            muxer = null
            if (!muxerStopped || writtenSamples == 0L || !outputFile.exists() || outputFile.length() == 0L) {
                runCatching { outputFile.delete() }
            }
        }
    }

    private fun fillYuvImageFromArgb(image: Image, argb: IntArray, width: Int, height: Int): Int {
        val planes = image.planes
        if (planes.size < 3) return 0
        val yBuf = planes[0].buffer
        val uBuf = planes[1].buffer
        val vBuf = planes[2].buffer
        val yRowStride = planes[0].rowStride
        val yPixelStride = planes[0].pixelStride
        val uRowStride = planes[1].rowStride
        val uPixelStride = planes[1].pixelStride
        val vRowStride = planes[2].rowStride
        val vPixelStride = planes[2].pixelStride

        for (j in 0 until height) {
            val rowOffset = j * width
            val yRowPos = j * yRowStride
            val uvRow = j ushr 1
            val uRowPos = uvRow * uRowStride
            val vRowPos = uvRow * vRowStride
            val writeUvRow = (j and 1) == 0

            for (i in 0 until width) {
                val c = argb[rowOffset + i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                yBuf.put(yRowPos + i * yPixelStride, y.toByte())

                if (writeUvRow && (i and 1) == 0) {
                    val uvCol = i ushr 1
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    uBuf.put(uRowPos + uvCol * uPixelStride, u.toByte())
                    vBuf.put(vRowPos + uvCol * vPixelStride, v.toByte())
                }
            }
        }
        return width * height * 3 / 2
    }

    private fun fillI420BufferFromArgb(buffer: ByteBuffer, argb: IntArray, width: Int, height: Int): Int {
        buffer.clear()
        val ySize = width * height
        val uvSize = ySize / 4
        if (buffer.capacity() < ySize + uvSize * 2) return 0
        val vStart = ySize + uvSize
        for (j in 0 until height) {
            val rowOffset = j * width
            val uvRowOffset = (j ushr 1) * (width ushr 1)
            val writeUvRow = (j and 1) == 0
            for (i in 0 until width) {
                val c = argb[rowOffset + i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                buffer.put(rowOffset + i, y.toByte())
                if (writeUvRow && (i and 1) == 0) {
                    val uvIdx = uvRowOffset + (i ushr 1)
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    buffer.put(ySize + uvIdx, u.toByte())
                    buffer.put(vStart + uvIdx, v.toByte())
                }
            }
        }
        return ySize + uvSize * 2
    }

    class Writer(
        private val outputFile: File,
        width: Int = OUTPUT_WIDTH,
        height: Int = OUTPUT_HEIGHT,
        fps: Int = 18,
        private val context: Context? = null,
        private val preferSoftwareEncoder: Boolean = false
    ) {
        // Output locked strictly to LANDSCAPE 1280x720 (16:9) for VID 8 Super 8 reels
        val width: Int = OUTPUT_WIDTH
        val height: Int = OUTPUT_HEIGHT
        val fps: Int = if (fps == 24) 24 else 18

        // Dedicated single thread owning EGLDisplay, EGLContext, FBOs, SurfaceTexture, and MediaCodec
        private val encoderExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "Super8EglEncoder").apply { isDaemon = true }
        }

        private data class PendingSample(val data: ByteArray, val info: MediaCodec.BufferInfo)

        private var encoder: MediaCodec? = null
        private var inputSurface: Surface? = null
        private var muxer: MediaMuxer? = null
        private var pendingOutputFormat: MediaFormat? = null
        private var pendingCodecConfig: ByteArray? = null
        private var pendingFirstSample: PendingSample? = null
        private var trackIndex = -1
        private var muxerStarted = false
        private var muxerStopped = false
        private var muxerStopAttempted = false

        @Volatile
        var usedSoftwareEncoder: Boolean = false
            private set

        private var useCanvasFallback = false
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglInitialized = false
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var eglSurfaceBroken = false

        // Base uploaded frame texture + Ping-Pong FBO textures for temporal frame blending
        private var glBaseTextureId = 0
        private var overlayTextureId = 0
        private val pingPongTextures = IntArray(2)
        private val pingPongFbos = IntArray(2)
        private var pingPongIndex = 0
        private var hasPrevFrame = false

        // Pass 1 GL program: Gate weave (±0.0015) and temporal motion blur (~20%)
        private var glTemporalProgram = 0
        private var tempPosHandle = -1
        private var tempBaseCoordHandle = -1
        private var tempFboCoordHandle = -1
        private var tempCurrentTexUniform = -1
        private var tempPrevTexUniform = -1
        private var tempHasPrevUniform = -1
        private var tempTimeSecUniform = -1

        // Pass 2 GL program: 9-tap soft blur, bloom/halation, light leaks, flicker, lifted blacks, grain, Multiply Blend
        private var glCompositeProgram = 0
        private var compPosHandle = -1
        private var compVideoCoordHandle = -1
        private var compOvCoordHandle = -1
        private var compVideoTexUniform = -1
        private var compOvTexUniform = -1
        private var compOvMatrixUniform = -1
        private var compOverlayReadyUniform = -1
        private var compTimeSecUniform = -1
        private var compTexelSizeUniform = -1

        private var vertexBuffer: FloatBuffer? = null
        private var baseTexBuffer: FloatBuffer? = null
        private var fboTexBuffer: FloatBuffer? = null
        private var overlayTexBuffer: FloatBuffer? = null

        // Looping MediaExtractor + MediaCodec overlay decoder -> SurfaceTexture (OES)
        private var overlayDecoderActive = false
        private var overlayExtractor: MediaExtractor? = null
        private var overlayDecoder: MediaCodec? = null
        private var overlaySurface: Surface? = null
        private var overlaySurfaceTexture: SurfaceTexture? = null
        private var overlayHandlerThread: HandlerThread? = null
        private val overlayBufferInfo = MediaCodec.BufferInfo()
        private var overlayInputEos = false
        private var overlayFrameReady = false
        private var overlayConsecutiveTimeouts = 0
        private var overlayDecodedFrames = 0L
        private var overlayEosLoopCount = 0L
        private val overlayFrameLock = Object()
        private var overlayFrameAvailable = false
        private var overlayFrameSequence = 0L
        private val overlayTexMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
        private val overlayOrientationMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
        private val combinedOverlayMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

        private val bufferInfo = MediaCodec.BufferInfo()
        private var frameIndex = 0L
        private var writtenSamples = 0L
        private var firstPtsUs = -1L
        private var lastPtsUs = -1L
        private val canvasPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val destRect = Rect(0, 0, this.width, this.height)

        private fun <T> runOnEncoderThread(block: () -> T): T {
            return encoderExecutor.submit(Callable { block() }).get()
        }

        fun start(): Boolean {
            if (encoderExecutor.isShutdown) return false
            return try {
                val started = runOnEncoderThread { startOnThread() }
                if (!started) {
                    runCatching { encoderExecutor.shutdown() }
                }
                started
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
            eglSurfaceBroken = false
            hasPrevFrame = false
            pingPongIndex = 0

            // Primary attempt: EGL14 + 2-pass analog shaders + R.raw.super8_overlay Multiply Blend
            if (initCodecAndMuxer() && initEgl()) {
                useCanvasFallback = false
                initOverlayDecoderSafely()
                return true
            }
            releaseInternal()

            // Secondary attempt: Surface.lockCanvas + deterministic muxer timestamps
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
            if (eglSurfaceBroken) return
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
                    eglSurfaceBroken = true
                    return
                }
                val overlayReady = if (overlayDecoderActive) {
                    advanceOverlayFrame()
                } else {
                    false
                }
                renderBitmapWithAnalogPipeline(bitmap, overlayReady = overlayReady)
                GLES20.glFlush()
                val ptsNs = (frameIndex + 1L) * 1_000_000_000L / fps
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
                val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                if (!swapped) {
                    val err = EGL14.eglGetError()
                    Log.w(TAG, "eglSwapBuffers failed with 0x${Integer.toHexString(err)}")
                    eglSurfaceBroken = true
                    return
                }
            }
            frameIndex++
            drainEncoder(enc, endOfStream = false)
        }

        private fun finishOnThread(): Boolean {
            val enc = encoder ?: return false
            return try {
                if (frameIndex == 0L || eglSurfaceBroken) {
                    abortOnThread()
                    return false
                }
                enc.signalEndOfInputStream()
                drainEncoder(enc, endOfStream = true)
                releaseMediaAndEglBeforeMuxerStop()
                stopMuxerOnce()
                Log.d(
                    OVERLAY_TAG,
                    "Finished Super8 encode: outputFrames=$frameIndex writtenSamples=$writtenSamples overlayDecodedFrames=$overlayDecodedFrames overlayEosLoops=$overlayEosLoopCount"
                )
                muxerStopped && writtenSamples > 0L && outputFile.exists() && outputFile.length() > 0L
            } catch (t: Throwable) {
                Log.e(TAG, "Error finishing MP4 encoder", t)
                false
            } finally {
                releaseInternal()
                if (!muxerStopped || !outputFile.exists() || outputFile.length() == 0L || writtenSamples == 0L) {
                    runCatching { outputFile.delete() }
                }
            }
        }

        private fun abortOnThread() {
            pendingFirstSample = null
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
                EGL14.eglGetCurrentDisplay() == eglDisplay &&
                EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW) == eglSurface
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

                val codec = findAvcEncoder(
                    format = format,
                    requiredColorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                    preferSoftware = preferSoftwareEncoder
                ) ?: return false
                encoder = codec
                usedSoftwareEncoder = runCatching { isSoftwareCodec(codec.codecInfo) }.getOrDefault(preferSoftwareEncoder)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = codec.createInputSurface()
                codec.start()

                // Defer MediaMuxer creation until a keyframe + next sample are ready
                // so aborted or 0-sample runs never touch MediaMuxer/MPEG4Writer.
                muxer = null
                pendingOutputFormat = null
                pendingCodecConfig = null
                pendingFirstSample = null
                trackIndex = -1
                muxerStarted = false
                muxerStopped = false
                muxerStopAttempted = false
                frameIndex = 0L
                writtenSamples = 0L
                firstPtsUs = -1L
                lastPtsUs = -1L
                true
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to init MediaCodec (preferSoftware=$preferSoftwareEncoder)", t)
                false
            }
        }

        private fun initEgl(): Boolean {
            return try {
                val surface = inputSurface ?: return false
                eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                if (eglDisplay === EGL14.EGL_NO_DISPLAY) return false

                val version = IntArray(2)
                if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false
                eglInitialized = true

                val attempts = listOf(
                    true to 8,
                    false to 8,
                    false to 0
                )
                var ready = false
                for ((withRecordableFlag, alphaSize) in attempts) {
                    val config = chooseEglConfig(withRecordableFlag = withRecordableFlag, alphaSize = alphaSize)
                        ?: continue
                    val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                    val ctx = EGL14.eglCreateContext(
                        eglDisplay,
                        config,
                        EGL14.EGL_NO_CONTEXT,
                        contextAttribs,
                        0
                    )
                    if (ctx === EGL14.EGL_NO_CONTEXT) continue

                    val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
                    val winSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surface, surfaceAttribs, 0)
                    if (winSurface === EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroyContext(eglDisplay, ctx)
                        continue
                    }

                    if (!EGL14.eglMakeCurrent(eglDisplay, winSurface, winSurface, ctx)) {
                        EGL14.eglDestroySurface(eglDisplay, winSurface)
                        EGL14.eglDestroyContext(eglDisplay, ctx)
                        continue
                    }
                    eglContext = ctx
                    eglSurface = winSurface
                    ready = true
                    break
                }
                if (!ready) return false

                initGlObjects()
                true
            } catch (t: Throwable) {
                Log.w(TAG, "EGL init failed, will fall back", t)
                false
            }
        }

        private fun chooseEglConfig(withRecordableFlag: Boolean, alphaSize: Int): EGLConfig? {
            val attribs = if (withRecordableFlag) {
                intArrayOf(
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, alphaSize,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL_RECORDABLE_ANDROID, 1,
                    EGL14.EGL_NONE
                )
            } else {
                intArrayOf(
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, alphaSize,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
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
            // Pass 1 Shader: Subtle Gate Weave (±0.0015) and Temporal Frame Blending (~20%)
            val temporalVertexShader = """
                attribute vec4 aPosition;
                attribute vec2 aBaseTexCoord;
                attribute vec2 aFboTexCoord;
                varying vec2 vBaseTexCoord;
                varying vec2 vFboTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vBaseTexCoord = aBaseTexCoord;
                    vFboTexCoord = aFboTexCoord;
                }
            """.trimIndent()
            val temporalFragmentShader = """
                #ifdef GL_FRAGMENT_PRECISION_HIGH
                precision highp float;
                #else
                precision mediump float;
                #endif
                varying vec2 vBaseTexCoord;
                varying vec2 vFboTexCoord;
                uniform sampler2D uCurrentTex;
                uniform sampler2D uPrevTex;
                uniform float uHasPrev;
                uniform float uTimeSec;

                void main() {
                    vec2 weave = vec2(
                        sin(uTimeSec * 19.3 + 0.7) * 0.0015,
                        cos(uTimeSec * 23.7 + 1.4) * 0.0015
                    );
                    vec2 baseUv = clamp(vBaseTexCoord + weave, vec2(0.0), vec2(1.0));
                    vec3 currFrame = texture2D(uCurrentTex, baseUv).rgb;
                    vec3 prevFrame = texture2D(uPrevTex, vFboTexCoord).rgb;
                    vec3 blended = mix(currFrame, prevFrame, 0.20 * uHasPrev);
                    gl_FragColor = vec4(blended, 1.0);
                }
            """.trimIndent()

            glTemporalProgram = buildProgram(temporalVertexShader, temporalFragmentShader)
            tempPosHandle = GLES20.glGetAttribLocation(glTemporalProgram, "aPosition")
            tempBaseCoordHandle = GLES20.glGetAttribLocation(glTemporalProgram, "aBaseTexCoord")
            tempFboCoordHandle = GLES20.glGetAttribLocation(glTemporalProgram, "aFboTexCoord")
            tempCurrentTexUniform = GLES20.glGetUniformLocation(glTemporalProgram, "uCurrentTex")
            tempPrevTexUniform = GLES20.glGetUniformLocation(glTemporalProgram, "uPrevTex")
            tempHasPrevUniform = GLES20.glGetUniformLocation(glTemporalProgram, "uHasPrev")
            tempTimeSecUniform = GLES20.glGetUniformLocation(glTemporalProgram, "uTimeSec")

            // Pass 2 Shader:
            // 1) 9-tap soft box-gaussian optical blur (1.45 texel radius on 1280x720)
            // 2) Bloom & warm amber/red-orange halation (luma > 0.68, soft knee smoothstep(0.60, 0.92, lum))
            // 3) Subtle sinusoidal edge light leaks + organic flicker + lifted blacks (0.042)
            // 4) Dynamic fine analog film grain (stronger in shadows/midtones, lighter in pure highlights)
            // 5) Final Multiply Blend with R.raw.super8_overlay (filmColor * ovColor)
            val compositeVertexShader = """
                attribute vec4 aPosition;
                attribute vec2 aVideoTexCoord;
                attribute vec2 aOverlayTexCoord;
                uniform mat4 uOverlayTexMatrix;
                varying vec2 vVideoTexCoord;
                varying vec2 vOverlayTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vVideoTexCoord = aVideoTexCoord;
                    vOverlayTexCoord = (uOverlayTexMatrix * vec4(aOverlayTexCoord, 0.0, 1.0)).xy;
                }
            """.trimIndent()
            val compositeFragmentShader = """
                #extension GL_OES_EGL_image_external : require
                #ifdef GL_FRAGMENT_PRECISION_HIGH
                precision highp float;
                #else
                precision mediump float;
                #endif
                varying vec2 vVideoTexCoord;
                varying vec2 vOverlayTexCoord;
                uniform sampler2D uVideoTex;
                uniform samplerExternalOES uOverlayTex;
                uniform float uOverlayReady;
                uniform float uTimeSec;
                uniform vec2 uTexelSize;

                float luma(vec3 c) {
                    return dot(c, vec3(0.299, 0.587, 0.114));
                }

                float hashGrain(vec2 p) {
                    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                    p3 += dot(p3, p3.yzx + 33.33);
                    return fract((p3.x + p3.y) * p3.z);
                }

                vec3 bloomTap(vec2 uv) {
                    vec3 c = texture2D(uVideoTex, clamp(uv, vec2(0.0), vec2(1.0))).rgb;
                    float lum = luma(c);
                    float knee = smoothstep(0.60, 0.92, lum);
                    float excess = clamp((lum - 0.68) / 0.32, 0.0, 1.0);
                    float weight = max(knee * 0.85, excess);
                    return c * weight;
                }

                void main() {
                    vec2 uv = clamp(vVideoTexCoord, vec2(0.0), vec2(1.0));

                    // 1. 9-tap Box-Gaussian Optical Softness (radius ~1.45 texel for 1280x720)
                    vec2 r = uTexelSize * 1.45;
                    vec3 c00 = texture2D(uVideoTex, clamp(uv + vec2(-r.x, -r.y), vec2(0.0), vec2(1.0))).rgb;
                    vec3 c10 = texture2D(uVideoTex, clamp(uv + vec2( 0.0, -r.y), vec2(0.0), vec2(1.0))).rgb;
                    vec3 c20 = texture2D(uVideoTex, clamp(uv + vec2( r.x, -r.y), vec2(0.0), vec2(1.0))).rgb;
                    vec3 c01 = texture2D(uVideoTex, clamp(uv + vec2(-r.x,  0.0), vec2(0.0), vec2(1.0))).rgb;
                    vec3 c11 = texture2D(uVideoTex, uv).rgb;
                    vec3 c21 = texture2D(uVideoTex, clamp(uv + vec2( r.x,  0.0), vec2(0.0), vec2(1.0))).rgb;
                    vec3 c02 = texture2D(uVideoTex, clamp(uv + vec2(-r.x,  r.y), vec2(0.0), vec2(1.0))).rgb;
                    vec3 c12 = texture2D(uVideoTex, clamp(uv + vec2( 0.0,  r.y), vec2(0.0), vec2(1.0))).rgb;
                    vec3 c22 = texture2D(uVideoTex, clamp(uv + vec2( r.x,  r.y), vec2(0.0), vec2(1.0))).rgb;

                    vec3 softBase =
                        c11 * 0.25 +
                        (c10 + c01 + c21 + c12) * 0.125 +
                        (c00 + c20 + c02 + c22) * 0.0625;

                    // 2. Bloom & Warm Amber/Red-Orange Halation (threshold > 0.68, soft knee 0.60..0.92)
                    vec2 bStep1 = uTexelSize * 4.2;
                    vec2 bStep2 = uTexelSize * 8.4;
                    vec3 bloomAccum = bloomTap(uv) * 0.20;
                    bloomAccum += bloomTap(uv + vec2(-bStep1.x, 0.0)) * 0.10;
                    bloomAccum += bloomTap(uv + vec2( bStep1.x, 0.0)) * 0.10;
                    bloomAccum += bloomTap(uv + vec2(0.0, -bStep1.y)) * 0.10;
                    bloomAccum += bloomTap(uv + vec2(0.0,  bStep1.y)) * 0.10;
                    bloomAccum += bloomTap(uv + vec2(-bStep2.x, -bStep2.y)) * 0.10;
                    bloomAccum += bloomTap(uv + vec2( bStep2.x, -bStep2.y)) * 0.10;
                    bloomAccum += bloomTap(uv + vec2(-bStep2.x,  bStep2.y)) * 0.10;
                    bloomAccum += bloomTap(uv + vec2( bStep2.x,  bStep2.y)) * 0.10;

                    float bloomLum = luma(bloomAccum);
                    vec3 halationTint = bloomAccum * vec3(1.16, 0.74, 0.44) + vec3(0.20, 0.06, 0.015) * bloomLum;
                    vec3 bloomGlow = mix(bloomAccum, halationTint, 0.52) * 0.21;

                    // 3. Light Leaks hangat oranye/amber tipis di tepi kiri & kanan berbasis sinus uTimeSec
                    float leftEdge = smoothstep(0.26, 0.0, uv.x);
                    float rightEdge = smoothstep(0.74, 1.0, uv.x);
                    float leftSin = max(0.0, sin(uTimeSec * 1.15 + 0.4));
                    float rightSin = max(0.0, sin(uTimeSec * 0.85 + 2.6));
                    float leftPulse = leftSin * leftSin * leftSin;
                    float rightPulse = rightSin * rightSin * rightSin;
                    vec3 leftLeak = vec3(1.0, 0.46, 0.12) * (leftEdge * leftPulse * 0.22);
                    vec3 rightLeak = vec3(1.0, 0.60, 0.18) * (rightEdge * rightPulse * 0.18);

                    // 4. Flicker tipis + soft bloom merge + lifted blacks (0.042)
                    float flicker = 1.0 + sin(uTimeSec * 37.0 + cos(uTimeSec * 19.0)) * 0.018;
                    vec3 filmColor = softBase * flicker;
                    filmColor = filmColor + bloomGlow * (vec3(1.0) - filmColor * 0.35) + leftLeak + rightLeak;
                    filmColor = clamp(filmColor, 0.0, 1.0);
                    filmColor = filmColor * 0.958 + vec3(0.042);

                    // 5. Fine Dynamic Analog Film Grain (kuat di shadow/midtone, halus di pure highlight)
                    vec2 grainSeed = uv * vec2(1280.0, 720.0) + vec2(fract(uTimeSec * 17.3), fract(uTimeSec * 29.7)) * 419.0;
                    float g1 = hashGrain(grainSeed);
                    float g2 = hashGrain(grainSeed + vec2(17.13, 31.71));
                    float signedGrain = ((g1 + g2) * 0.5) - 0.5;
                    float filmLum = luma(filmColor);
                    float highlightDamp = 1.0 - smoothstep(0.66, 0.96, filmLum) * 0.62;
                    float shadowMidWeight = mix(1.18, 0.85, smoothstep(0.15, 0.72, filmLum));
                    float grainAmp = 0.056 * shadowMidWeight * highlightDamp;
                    filmColor = clamp(filmColor + vec3(signedGrain * grainAmp), 0.0, 1.0);

                    // 6. Final Composite: Multiply Blend dengan super8_overlay.mp4 di tahap paling akhir
                    vec3 finalColor = filmColor;
                    if (uOverlayReady > 0.5) {
                        vec2 ovUv = clamp(vOverlayTexCoord, vec2(0.0), vec2(1.0));
                        vec3 ovColor = texture2D(uOverlayTex, ovUv).rgb;
                        finalColor = filmColor * ovColor;
                    }
                    gl_FragColor = vec4(clamp(finalColor, 0.0, 1.0), 1.0);
                }
            """.trimIndent()

            glCompositeProgram = buildProgram(compositeVertexShader, compositeFragmentShader)
            compPosHandle = GLES20.glGetAttribLocation(glCompositeProgram, "aPosition")
            compVideoCoordHandle = GLES20.glGetAttribLocation(glCompositeProgram, "aVideoTexCoord")
            compOvCoordHandle = GLES20.glGetAttribLocation(glCompositeProgram, "aOverlayTexCoord")
            compVideoTexUniform = GLES20.glGetUniformLocation(glCompositeProgram, "uVideoTex")
            compOvTexUniform = GLES20.glGetUniformLocation(glCompositeProgram, "uOverlayTex")
            compOvMatrixUniform = GLES20.glGetUniformLocation(glCompositeProgram, "uOverlayTexMatrix")
            compOverlayReadyUniform = GLES20.glGetUniformLocation(glCompositeProgram, "uOverlayReady")
            compTimeSecUniform = GLES20.glGetUniformLocation(glCompositeProgram, "uTimeSec")
            compTexelSizeUniform = GLES20.glGetUniformLocation(glCompositeProgram, "uTexelSize")

            val textures = IntArray(4)
            GLES20.glGenTextures(4, textures, 0)
            glBaseTextureId = textures[0]
            overlayTextureId = textures[1]
            pingPongTextures[0] = textures[2]
            pingPongTextures[1] = textures[3]

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glBaseTextureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, overlayTextureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

            GLES20.glGenFramebuffers(2, pingPongFbos, 0)
            for (i in 0 until 2) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, pingPongTextures[i])
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D,
                    0,
                    GLES20.GL_RGBA,
                    width,
                    height,
                    0,
                    GLES20.GL_RGBA,
                    GLES20.GL_UNSIGNED_BYTE,
                    null
                )
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, pingPongFbos[i])
                GLES20.glFramebufferTexture2D(
                    GLES20.GL_FRAMEBUFFER,
                    GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D,
                    pingPongTextures[i],
                    0
                )
                val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
                check(status == GLES20.GL_FRAMEBUFFER_COMPLETE) {
                    "Framebuffer $i incomplete: 0x${Integer.toHexString(status)}"
                }
            }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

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
            // Standard GL bottom-up coords (0,0)..(1,1) for FBO textures and SurfaceTexture matrix transform.
            val fboAndOverlayCoords = floatArrayOf(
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
            fboTexBuffer = ByteBuffer.allocateDirect(fboAndOverlayCoords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(fboAndOverlayCoords); position(0) }
            overlayTexBuffer = ByteBuffer.allocateDirect(fboAndOverlayCoords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(fboAndOverlayCoords); position(0) }

            Log.d(
                OVERLAY_TAG,
                "GL pipeline initialized: target=${width}x${height}, glBaseTextureId=$glBaseTextureId, overlayTextureId=$overlayTextureId"
            )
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
            val ctx = context ?: run {
                Log.e(OVERLAY_TAG, "Context is null; cannot open R.raw.super8_overlay")
                return
            }
            if (!ensureEglCurrent()) {
                Log.e(OVERLAY_TAG, "EGL context is not current; cannot initialize R.raw.super8_overlay decoder")
                return
            }
            if (overlayTextureId == 0) {
                Log.e(OVERLAY_TAG, "overlayTextureId is 0; cannot attach SurfaceTexture for R.raw.super8_overlay")
                return
            }

            try {
                // Open R.raw.super8_overlay, feed MediaExtractor.setDataSource, and close afd right after setDataSource
                var afd: AssetFileDescriptor? = null
                val extractor: MediaExtractor = try {
                    afd = ctx.resources.openRawResourceFd(R.raw.super8_overlay)
                    if (afd == null) {
                        Log.e(OVERLAY_TAG, "openRawResourceFd(R.raw.super8_overlay) returned null")
                        return
                    }
                    Log.d(
                        OVERLAY_TAG,
                        "Opening R.raw.super8_overlay fd: startOffset=${afd.startOffset}, length=${afd.length}"
                    )
                    MediaExtractor().apply {
                        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    }
                } catch (e: Resources.NotFoundException) {
                    Log.e(OVERLAY_TAG, "R.raw.super8_overlay resource not found", e)
                    return
                } catch (t: Throwable) {
                    Log.e(OVERLAY_TAG, "MediaExtractor.setDataSource failed for R.raw.super8_overlay", t)
                    return
                } finally {
                    try {
                        afd?.close()
                        Log.d(OVERLAY_TAG, "Closed AssetFileDescriptor after MediaExtractor.setDataSource")
                    } catch (t: Throwable) {
                        Log.e(OVERLAY_TAG, "Failed closing AssetFileDescriptor for R.raw.super8_overlay", t)
                    }
                }
                overlayExtractor = extractor

                var videoTrackIdx = -1
                var videoFormat: MediaFormat? = null
                try {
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
                        Log.e(OVERLAY_TAG, "No video track found in R.raw.super8_overlay (trackCount=${extractor.trackCount})")
                        releaseOverlayDecoder()
                        return
                    }
                    extractor.selectTrack(videoTrackIdx)
                } catch (t: Throwable) {
                    Log.e(OVERLAY_TAG, "Failed selecting video track from MediaExtractor for R.raw.super8_overlay", t)
                    releaseOverlayDecoder()
                    return
                }

                val mime = videoFormat.getString(MediaFormat.KEY_MIME) ?: "video/avc"
                val ovWidth = if (videoFormat.containsKey(MediaFormat.KEY_WIDTH)) {
                    videoFormat.getInteger(MediaFormat.KEY_WIDTH)
                } else 0
                val ovHeight = if (videoFormat.containsKey(MediaFormat.KEY_HEIGHT)) {
                    videoFormat.getInteger(MediaFormat.KEY_HEIGHT)
                } else 0
                val ovRotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    videoFormat.containsKey(MediaFormat.KEY_ROTATION)
                ) {
                    videoFormat.getInteger(MediaFormat.KEY_ROTATION)
                } else 0
                val ovDurationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                    videoFormat.getLong(MediaFormat.KEY_DURATION)
                } else -1L

                Log.d(
                    OVERLAY_TAG,
                    "Overlay track ready: track=$videoTrackIdx mime=$mime size=${ovWidth}x${ovHeight} rotation=$ovRotation durationUs=$ovDurationUs"
                )

                Matrix.setIdentityM(overlayOrientationMatrix, 0)
                if (ovRotation != 0) {
                    Matrix.translateM(overlayOrientationMatrix, 0, 0.5f, 0.5f, 0f)
                    Matrix.rotateM(overlayOrientationMatrix, 0, -ovRotation.toFloat(), 0f, 0f, 1f)
                    Matrix.translateM(overlayOrientationMatrix, 0, -0.5f, -0.5f, 0f)
                }
                Matrix.setIdentityM(overlayTexMatrix, 0)
                Matrix.setIdentityM(combinedOverlayMatrix, 0)

                val st: SurfaceTexture
                val surf: Surface
                try {
                    val thread = HandlerThread("Super8OverlayFrameSync").apply { start() }
                    overlayHandlerThread = thread
                    val handler = Handler(thread.looper)

                    st = SurfaceTexture(overlayTextureId).apply {
                        if (ovWidth > 0 && ovHeight > 0) {
                            setDefaultBufferSize(ovWidth, ovHeight)
                        }
                        setOnFrameAvailableListener({
                            synchronized(overlayFrameLock) {
                                overlayFrameAvailable = true
                                overlayFrameSequence++
                                overlayFrameLock.notifyAll()
                            }
                        }, handler)
                    }
                    overlaySurfaceTexture = st
                    surf = Surface(st)
                    overlaySurface = surf
                } catch (t: Throwable) {
                    Log.e(OVERLAY_TAG, "Failed creating SurfaceTexture/Surface for R.raw.super8_overlay", t)
                    releaseOverlayDecoder()
                    return
                }

                val startedDecoder = try {
                    val primary = MediaCodec.createDecoderByType(mime)
                    primary.configure(videoFormat, surf, null, 0)
                    primary.start()
                    Log.d(OVERLAY_TAG, "Started primary overlay decoder: ${primary.name}")
                    primary
                } catch (primaryErr: Throwable) {
                    Log.e(OVERLAY_TAG, "Primary MediaCodec decoder failed for R.raw.super8_overlay ($mime); trying software decoder", primaryErr)
                    try {
                        val swDecoder = findSoftwareVideoDecoder(mime)
                        if (swDecoder == null) {
                            Log.e(OVERLAY_TAG, "No software decoder available for $mime")
                            releaseOverlayDecoder()
                            return
                        }
                        swDecoder.configure(videoFormat, surf, null, 0)
                        swDecoder.start()
                        Log.d(OVERLAY_TAG, "Started software fallback overlay decoder: ${swDecoder.name}")
                        swDecoder
                    } catch (swErr: Throwable) {
                        Log.e(OVERLAY_TAG, "Software MediaCodec decoder failed for R.raw.super8_overlay ($mime)", swErr)
                        releaseOverlayDecoder()
                        return
                    }
                }

                overlayDecoder = startedDecoder
                overlayInputEos = false
                overlayFrameReady = false
                overlayConsecutiveTimeouts = 0
                overlayDecodedFrames = 0L
                overlayEosLoopCount = 0L
                synchronized(overlayFrameLock) {
                    overlayFrameAvailable = false
                    overlayFrameSequence = 0L
                }
                overlayDecoderActive = true
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Unexpected error initializing R.raw.super8_overlay decoder", t)
                releaseOverlayDecoder()
            }
        }

        /**
         * Decodes the next video frame from R.raw.super8_overlay onto overlaySurfaceTexture,
         * draining output buffers cleanly and seamlessly looping at BUFFER_FLAG_END_OF_STREAM
         * using MediaExtractor.SEEK_TO_CLOSEST_SYNC + MediaCodec.flush() without touching GL textures.
         */
        private fun advanceOverlayFrame(): Boolean {
            if (!ensureEglCurrent()) {
                Log.e(OVERLAY_TAG, "EGL context invalid before decoding R.raw.super8_overlay frame")
                return false
            }
            val extractor = overlayExtractor ?: return false
            val decoder = overlayDecoder ?: return false
            val st = overlaySurfaceTexture ?: return false

            return try {
                var decodedOne = false
                var attempts = 0
                val maxAttempts = if (!overlayFrameReady) 240 else 120
                val budgetMs = if (!overlayFrameReady) 1_400L else 140L
                val deadlineMs = System.currentTimeMillis() + budgetMs
                while (!decodedOne && attempts < maxAttempts && System.currentTimeMillis() < deadlineMs) {
                    attempts++
                    if (!overlayInputEos) {
                        val inIdx = decoder.dequeueInputBuffer(2_000L)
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

                    val outIdx = decoder.dequeueOutputBuffer(overlayBufferInfo, 2_000L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFmt = runCatching { decoder.outputFormat }.getOrNull()
                            Log.d(OVERLAY_TAG, "Overlay decoder output format changed: $newFmt")
                        }
                        outIdx >= 0 -> {
                            val isEos = (overlayBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            val render = overlayBufferInfo.size > 0
                            val expectedSeq = if (render) {
                                synchronized(overlayFrameLock) {
                                    overlayFrameAvailable = false
                                    overlayFrameSequence + 1L
                                }
                            } else {
                                0L
                            }

                            decoder.releaseOutputBuffer(outIdx, render)

                            if (render) {
                                if (awaitOverlaySurfaceTexture(expectedSeq) && ensureEglCurrent()) {
                                    GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                                    st.updateTexImage()
                                    st.getTransformMatrix(overlayTexMatrix)
                                    Matrix.multiplyMM(
                                        combinedOverlayMatrix,
                                        0,
                                        overlayTexMatrix,
                                        0,
                                        overlayOrientationMatrix,
                                        0
                                    )
                                    overlayFrameReady = true
                                    overlayConsecutiveTimeouts = 0
                                    overlayDecodedFrames++
                                    if (overlayDecodedFrames == 1L || overlayDecodedFrames % 30L == 0L) {
                                        Log.d(
                                            OVERLAY_TAG,
                                            "Decoded overlay frames=$overlayDecodedFrames (sx=${overlayTexMatrix[0]}, sy=${overlayTexMatrix[5]}, ty=${overlayTexMatrix[13]})"
                                        )
                                    }
                                    decodedOne = true
                                } else {
                                    Log.e(OVERLAY_TAG, "Timed out waiting for SurfaceTexture frame from R.raw.super8_overlay")
                                    break
                                }
                            }

                            if (isEos) {
                                overlayEosLoopCount++
                                Log.d(
                                    OVERLAY_TAG,
                                    "Overlay reached EOF (loop=$overlayEosLoopCount, decodedFrames=$overlayDecodedFrames); seeking to 0 (SEEK_TO_CLOSEST_SYNC) & flushing decoder"
                                )
                                extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                                decoder.flush()
                                overlayInputEos = false
                            }
                        }
                    }
                }
                if (!decodedOne) {
                    overlayConsecutiveTimeouts++
                    if (!overlayFrameReady && overlayConsecutiveTimeouts >= 6) {
                        Log.e(OVERLAY_TAG, "Overlay decoder timed out 6 consecutive times before first frame; disabling R.raw.super8_overlay for remaining frames")
                        releaseOverlayDecoder()
                        return false
                    }
                }
                overlayFrameReady
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Overlay decode step failed for R.raw.super8_overlay", t)
                releaseOverlayDecoder()
                false
            }
        }

        private fun awaitOverlaySurfaceTexture(expectedSeq: Long): Boolean {
            synchronized(overlayFrameLock) {
                val timeoutMs = if (!overlayFrameReady) 400L else 180L
                val deadline = System.currentTimeMillis() + timeoutMs
                while (!overlayFrameAvailable && overlayFrameSequence < expectedSeq) {
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) return false
                    overlayFrameLock.wait(remaining)
                }
                overlayFrameAvailable = false
                return true
            }
        }

        private fun renderBitmapWithAnalogPipeline(bitmap: Bitmap, overlayReady: Boolean) {
            val uploadBmp = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            try {
                val timeSec = frameIndex.toFloat() / fps.toFloat()
                val texelX = 1.0f / width.toFloat()
                val texelY = 1.0f / height.toFloat()

                val currIdx = pingPongIndex
                val prevIdx = 1 - pingPongIndex
                val currFbo = pingPongFbos[currIdx]
                val currTex = pingPongTextures[currIdx]
                val prevTex = pingPongTextures[prevIdx]

                // --- Pass 1: Subtle Gate Weave (±0.0015) + Temporal Frame Blending (~20%) into Ping-Pong FBO ---
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, currFbo)
                GLES20.glViewport(0, 0, width, height)
                GLES20.glClearColor(0f, 0f, 0f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                GLES20.glUseProgram(glTemporalProgram)

                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glBaseTextureId)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)
                GLES20.glUniform1i(tempCurrentTexUniform, 0)

                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, prevTex)
                GLES20.glUniform1i(tempPrevTexUniform, 1)

                GLES20.glUniform1f(tempHasPrevUniform, if (hasPrevFrame) 1f else 0f)
                GLES20.glUniform1f(tempTimeSecUniform, timeSec)

                GLES20.glEnableVertexAttribArray(tempPosHandle)
                GLES20.glVertexAttribPointer(tempPosHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                GLES20.glEnableVertexAttribArray(tempBaseCoordHandle)
                GLES20.glVertexAttribPointer(tempBaseCoordHandle, 2, GLES20.GL_FLOAT, false, 0, baseTexBuffer)
                GLES20.glEnableVertexAttribArray(tempFboCoordHandle)
                GLES20.glVertexAttribPointer(tempFboCoordHandle, 2, GLES20.GL_FLOAT, false, 0, fboTexBuffer)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                GLES20.glDisableVertexAttribArray(tempPosHandle)
                GLES20.glDisableVertexAttribArray(tempBaseCoordHandle)
                GLES20.glDisableVertexAttribArray(tempFboCoordHandle)

                // --- Pass 2: 9-Tap Soft Blur + Bloom/Halation + Light Leaks + Flicker + Lifted Blacks + Grain + Multiply Blend ---
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                GLES20.glViewport(0, 0, width, height)
                GLES20.glClearColor(0f, 0f, 0f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                GLES20.glUseProgram(glCompositeProgram)

                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, currTex)
                GLES20.glUniform1i(compVideoTexUniform, 0)

                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, overlayTextureId)
                GLES20.glUniform1i(compOvTexUniform, 1)

                GLES20.glUniformMatrix4fv(compOvMatrixUniform, 1, false, combinedOverlayMatrix, 0)
                GLES20.glUniform1f(compOverlayReadyUniform, if (overlayReady) 1f else 0f)
                GLES20.glUniform1f(compTimeSecUniform, timeSec)
                GLES20.glUniform2f(compTexelSizeUniform, texelX, texelY)

                GLES20.glEnableVertexAttribArray(compPosHandle)
                GLES20.glVertexAttribPointer(compPosHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                GLES20.glEnableVertexAttribArray(compVideoCoordHandle)
                GLES20.glVertexAttribPointer(compVideoCoordHandle, 2, GLES20.GL_FLOAT, false, 0, fboTexBuffer)
                GLES20.glEnableVertexAttribArray(compOvCoordHandle)
                GLES20.glVertexAttribPointer(compOvCoordHandle, 2, GLES20.GL_FLOAT, false, 0, overlayTexBuffer)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                GLES20.glDisableVertexAttribArray(compPosHandle)
                GLES20.glDisableVertexAttribArray(compVideoCoordHandle)
                GLES20.glDisableVertexAttribArray(compOvCoordHandle)

                pingPongIndex = prevIdx
                hasPrevFrame = true
            } finally {
                if (uploadBmp !== bitmap) uploadBmp.recycle()
            }
        }

        private fun writeSampleToMuxer(
            enc: MediaCodec,
            data: ByteBuffer,
            info: MediaCodec.BufferInfo
        ) {
            if (info.size <= 0 || data.remaining() <= 0) return
            if (!muxerStarted) {
                val fmt = applyAvcCsdIfMissing(pendingOutputFormat ?: enc.outputFormat, pendingCodecConfig)
                if (!hasValidAvcCsd(fmt)) {
                    Log.w(TAG, "Skipping MediaMuxer start: missing AVC csd-0")
                    return
                }
                val createdMuxer = MediaMuxer(
                    outputFile.absolutePath,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                ).apply {
                    setOrientationHint(0)
                }
                trackIndex = createdMuxer.addTrack(fmt)
                createdMuxer.start()
                muxer = createdMuxer
                muxerStarted = true
                muxerStopped = false
                muxerStopAttempted = false
            }
            if (trackIndex < 0) return
            val (originPts, normalizedPts) = normalizeMuxerPtsUs(
                rawPtsUs = info.presentationTimeUs,
                firstPtsUs = firstPtsUs,
                lastWrittenPtsUs = lastPtsUs
            )
            firstPtsUs = originPts
            lastPtsUs = normalizedPts
            info.presentationTimeUs = normalizedPts
            muxer?.writeSampleData(trackIndex, data, info)
            writtenSamples++
        }

        private fun flushPendingFirstSampleIfNeeded(enc: MediaCodec) {
            val first = pendingFirstSample ?: return
            pendingFirstSample = null
            writeSampleToMuxer(enc, copyDirectBuffer(first.data), first.info)
        }

        private fun drainEncoder(enc: MediaCodec, endOfStream: Boolean) {
            var tryAgainLoops = 0
            val maxTryAgainLoops = if (writtenSamples == 0L && pendingFirstSample == null) 300 else 250
            while (true) {
                val outputIndex = enc.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) break
                        tryAgainLoops++
                        if (tryAgainLoops > maxTryAgainLoops) break
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            pendingOutputFormat = enc.outputFormat
                        }
                    }
                    outputIndex >= 0 -> {
                        tryAgainLoops = 0
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val encodedData = enc.getOutputBuffer(outputIndex)
                        if (encodedData != null &&
                            bufferInfo.size > 0 &&
                            bufferInfo.offset >= 0 &&
                            bufferInfo.offset + bufferInfo.size <= encodedData.capacity()
                        ) {
                            val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                            if (isCodecConfig) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                val cfg = ByteArray(bufferInfo.size)
                                encodedData.get(cfg)
                                pendingCodecConfig = cfg
                                if (!isKeyFrame) {
                                    bufferInfo.size = 0
                                }
                            }
                            if (bufferInfo.size > 0) {
                                if (!muxerStarted && pendingFirstSample == null && !isKeyFrame) {
                                    // Wait for first keyframe before initializing MediaMuxer
                                } else {
                                    val cleanFlags = toMuxerSampleFlags(bufferInfo.flags)
                                    val rawPtsUs = if (useCanvasFallback) {
                                        (writtenSamples + if (pendingFirstSample != null) 1L else 0L) * 1_000_000L / fps
                                    } else {
                                        bufferInfo.presentationTimeUs.coerceAtLeast(0L)
                                    }
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    if (!muxerStarted && pendingFirstSample == null) {
                                        val copy = ByteArray(bufferInfo.size)
                                        encodedData.get(copy)
                                        val copyInfo = MediaCodec.BufferInfo().apply {
                                            set(0, copy.size, rawPtsUs, cleanFlags)
                                        }
                                        pendingFirstSample = PendingSample(copy, copyInfo)
                                    } else if (pendingOutputFormat == null && pendingCodecConfig == null && !muxerStarted && !endOfStream) {
                                        // Wait for INFO_OUTPUT_FORMAT_CHANGED or CODEC_CONFIG so CSD is ready
                                    } else {
                                        flushPendingFirstSampleIfNeeded(enc)
                                        val sampleInfo = MediaCodec.BufferInfo().apply {
                                            set(bufferInfo.offset, bufferInfo.size, rawPtsUs, cleanFlags)
                                        }
                                        writeSampleToMuxer(enc, encodedData, sampleInfo)
                                    }
                                }
                            }
                        }
                        enc.releaseOutputBuffer(outputIndex, false)
                        if (isEos) {
                            break
                        }
                    }
                }
            }
            if (endOfStream && pendingFirstSample != null) {
                val single = pendingFirstSample!!
                flushPendingFirstSampleIfNeeded(enc)
                if (muxerStarted && writtenSamples > 0L) {
                    val secondInfo = MediaCodec.BufferInfo().apply {
                        set(
                            0,
                            single.data.size,
                            single.info.presentationTimeUs + 1_000_000L / fps,
                            single.info.flags
                        )
                    }
                    writeSampleToMuxer(enc, copyDirectBuffer(single.data), secondInfo)
                }
            }
        }

        private fun releaseOverlayDecoder() {
            Log.d(
                OVERLAY_TAG,
                "Releasing overlay decoder (decodedFrames=$overlayDecodedFrames, eosLoops=$overlayEosLoopCount)"
            )
            overlayDecoderActive = false
            overlayFrameReady = false
            overlayInputEos = false
            try {
                overlaySurfaceTexture?.setOnFrameAvailableListener(null)
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed clearing SurfaceTexture frame listener", t)
            }
            try {
                overlayDecoder?.stop()
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed stopping overlay MediaCodec decoder", t)
            }
            try {
                overlayDecoder?.release()
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed releasing overlay MediaCodec decoder", t)
            }
            overlayDecoder = null
            try {
                overlayExtractor?.release()
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed releasing overlay MediaExtractor", t)
            }
            overlayExtractor = null
            try {
                overlaySurface?.release()
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed releasing overlay Surface", t)
            }
            overlaySurface = null
            try {
                overlaySurfaceTexture?.release()
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed releasing overlay SurfaceTexture", t)
            }
            overlaySurfaceTexture = null
            try {
                overlayHandlerThread?.quitSafely()
            } catch (t: Throwable) {
                Log.e(OVERLAY_TAG, "Failed stopping overlay HandlerThread", t)
            }
            overlayHandlerThread = null
        }

        private fun releaseMediaAndEglBeforeMuxerStop() {
            if (eglDisplay !== EGL14.EGL_NO_DISPLAY && eglInitialized) {
                runCatching { ensureEglCurrent() }
            }
            releaseOverlayDecoder()

            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                runCatching {
                    if (eglInitialized) {
                        ensureEglCurrent()
                        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                        if (pingPongFbos[0] != 0 || pingPongFbos[1] != 0) {
                            GLES20.glDeleteFramebuffers(2, pingPongFbos, 0)
                            pingPongFbos[0] = 0
                            pingPongFbos[1] = 0
                        }
                        if (pingPongTextures[0] != 0 || pingPongTextures[1] != 0) {
                            GLES20.glDeleteTextures(2, pingPongTextures, 0)
                            pingPongTextures[0] = 0
                            pingPongTextures[1] = 0
                        }
                        if (glBaseTextureId != 0) {
                            GLES20.glDeleteTextures(1, intArrayOf(glBaseTextureId), 0)
                            glBaseTextureId = 0
                        }
                        if (overlayTextureId != 0) {
                            GLES20.glDeleteTextures(1, intArrayOf(overlayTextureId), 0)
                            overlayTextureId = 0
                        }
                        if (glTemporalProgram != 0) {
                            GLES20.glDeleteProgram(glTemporalProgram)
                            glTemporalProgram = 0
                        }
                        if (glCompositeProgram != 0) {
                            GLES20.glDeleteProgram(glCompositeProgram)
                            glCompositeProgram = 0
                        }
                        GLES20.glFinish()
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
                }
                eglDisplay = EGL14.EGL_NO_DISPLAY
                eglInitialized = false
                hasPrevFrame = false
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
            pendingFirstSample = null
            pendingCodecConfig = null
        }

        private fun stopMuxerOnce() {
            if (muxerStarted && trackIndex >= 0 && writtenSamples > 0L && !muxerStopped && !muxerStopAttempted) {
                muxerStopAttempted = true
                Thread.yield()
                try {
                    muxer?.stop()
                    muxerStopped = true
                } catch (stopErr: Throwable) {
                    Log.e(
                        TAG,
                        "MediaMuxer.stop() failed (trackIndex=$trackIndex writtenSamples=$writtenSamples lastPtsUs=$lastPtsUs)",
                        stopErr
                    )
                }
            }
        }

        private fun releaseInternal() {
            releaseMediaAndEglBeforeMuxerStop()
            stopMuxerOnce()
            runCatching {
                muxer?.release()
            }
            muxer = null
            muxerStarted = false
            muxerStopped = false
            muxerStopAttempted = false
            pendingOutputFormat = null
            trackIndex = -1
        }
    }
}
