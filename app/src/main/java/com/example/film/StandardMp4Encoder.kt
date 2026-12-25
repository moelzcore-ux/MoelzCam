package com.example.film

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.util.Log
import com.example.model.AspectRatioOption
import com.example.model.ColorFlashGel
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Standalone H.264 MP4 encoder for GR D and custom camera video recording.
 * Completely independent from Super8Mp4Encoder.
 */
object StandardMp4Encoder {
    private const val TAG = "StandardMp4Encoder"
    private const val MIME_TYPE = "video/avc"
    private const val TIMEOUT_US = 15_000L

    fun alignDimension16(value: Int): Int = ((value + 8) / 16 * 16).coerceAtLeast(64)

    fun resolveOutputSize(aspectRatio: AspectRatioOption): Pair<Int, Int> {
        val shortEdge = 720
        return when (aspectRatio) {
            AspectRatioOption.RATIO_16_9 -> 1280 to 720
            AspectRatioOption.RATIO_3_2 -> alignDimension16((shortEdge * 3f / 2f).roundToInt()) to shortEdge
            AspectRatioOption.RATIO_4_3 -> alignDimension16((shortEdge * 4f / 3f).roundToInt()) to shortEdge
            AspectRatioOption.RATIO_4_5 -> 768 to 960
            AspectRatioOption.RATIO_1_1 -> alignDimension16(shortEdge) to alignDimension16(shortEdge)
            else -> {
                val r = aspectRatio.ratio.coerceIn(0.5f, 2.2f)
                if (r >= 1f) {
                    val w = alignDimension16((shortEdge * r).roundToInt().coerceAtMost(1280))
                    val h = alignDimension16((w / r).roundToInt())
                    w to h
                } else {
                    val h = alignDimension16((shortEdge / r).roundToInt().coerceAtMost(1280))
                    val w = alignDimension16((h * r).roundToInt())
                    w to h
                }
            }
        }
    }

    fun normalizeMuxerPtsUs(
        rawPtsUs: Long,
        firstPtsUs: Long,
        lastWrittenPtsUs: Long
    ): Pair<Long, Long> {
        val origin = if (firstPtsUs < 0L) rawPtsUs else firstPtsUs
        val shifted = (rawPtsUs - origin).coerceAtLeast(0L)
        val monotonic = if (lastWrittenPtsUs >= 0L && shifted <= lastWrittenPtsUs) {
            lastWrittenPtsUs + 1L
        } else {
            shifted
        }
        return origin to monotonic
    }

    fun toMuxerSampleFlags(codecFlags: Int): Int {
        var flags = 0
        if ((codecFlags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        return flags
    }

    fun parseAnnexBCsdBuffers(data: ByteArray): Pair<ByteArray?, ByteArray?> {
        val starts = ArrayList<Int>()
        var i = 0
        while (i <= data.size - 4) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                if (data[i + 2] == 1.toByte()) {
                    starts.add(i)
                    i += 3
                    continue
                } else if (data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()) {
                    starts.add(i)
                    i += 4
                    continue
                }
            }
            i++
        }
        if (starts.isEmpty()) return null to null

        var sps: ByteArray? = null
        var pps: ByteArray? = null
        for (idx in starts.indices) {
            val start = starts[idx]
            val end = if (idx + 1 < starts.size) starts[idx + 1] else data.size
            val prefixLen = if (start + 2 < data.size && data[start + 2] == 1.toByte()) 3 else 4
            val nalStart = start + prefixLen
            if (nalStart >= end) continue
            val nalType = data[nalStart].toInt() and 0x1F
            val chunk = data.copyOfRange(start, end)
            if (nalType == 7 && sps == null) sps = chunk
            if (nalType == 8 && pps == null) pps = chunk
        }
        return sps to pps
    }

    fun gradeVideoFrame(
        rawFrame: Bitmap,
        width: Int,
        height: Int,
        profile: FilmStockProfile,
        evStep: Float,
        frameIndex: Int,
        grSatLevel: Int = 0,
        grConLevel: Int = 0,
        grShdLevel: Int = 0
    ): Bitmap {
        val targetAspect = width.toFloat() / height.toFloat()
        val cropped = FilmPipelineEngine.cropToAspectAndScale(rawFrame, targetAspect, maxOf(width, height))
        val sized = if (cropped.width != width || cropped.height != height) {
            val scaled = Bitmap.createScaledBitmap(cropped, width, height, true)
            if (scaled !== cropped && cropped !== rawFrame) cropped.recycle()
            scaled
        } else {
            cropped
        }
        val seed = frameIndex * 1009L + 37L
        val graded = FilmEffects.applyCurvesAndGrain(
            src = sized,
            profile = profile,
            evStep = evStep,
            flashStrength = 0f,
            colorFlashGel = ColorFlashGel.NONE,
            seed = seed,
            grSatLevel = grSatLevel,
            grConLevel = grConLevel,
            grShdLevel = grShdLevel
        )
        if (graded !== sized && sized !== rawFrame) sized.recycle()

        val withVignette = if (profile.vignetteShape != VignetteShape.NONE && profile.vignetteStrength > 0.02f) {
            val vigProfile = profile.copy(dustCount = 0, scratchCount = 0, lightLeakChance = 0f, halationBloom = 0f)
            val applied = FilmEffects.applyOpticalOverlays(graded, vigProfile, seed)
            if (applied !== graded) graded.recycle()
            applied
        } else {
            graded
        }
        return withVignette
    }

    fun encodeBitmaps(
        frames: List<Bitmap>,
        outputFile: File,
        width: Int,
        height: Int,
        fps: Int = 24
    ): Boolean {
        if (frames.isEmpty()) return false
        val safeW = alignDimension16(width)
        val safeH = alignDimension16(height)
        val safeFps = fps.coerceIn(12, 30)
        val candidates = selectEncoderCandidates()

        for (candidate in candidates) {
            if (encodeWithCodec(frames, outputFile, safeW, safeH, safeFps, candidate)) {
                return true
            }
            runCatching { if (outputFile.exists()) outputFile.delete() }
        }
        return false
    }

    private data class EncoderCandidate(
        val codecName: String?,
        val colorFormat: Int
    )

    private fun selectEncoderCandidates(): List<EncoderCandidate> {
        val list = ArrayList<EncoderCandidate>()
        runCatching {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val softwareNames = ArrayList<EncoderCandidate>()
            val hardwareNames = ArrayList<EncoderCandidate>()
            val emulatorHwNames = ArrayList<EncoderCandidate>()
            val onEmulator = Super8Mp4Encoder.isEmulatorBuildProperties(
                fingerprint = Build.FINGERPRINT,
                hardware = Build.HARDWARE,
                board = Build.BOARD,
                device = Build.DEVICE,
                model = Build.MODEL,
                product = Build.PRODUCT,
                host = Build.HOST
            )

            for (info in codecList.codecInfos) {
                if (!info.isEncoder) continue
                if (!info.supportedTypes.any { it.equals(MIME_TYPE, ignoreCase = true) }) continue
                val caps = runCatching { info.getCapabilitiesForType(MIME_TYPE) }.getOrNull() ?: continue
                val format = pickYuvColorFormat(caps.colorFormats) ?: continue
                val lower = info.name.lowercase()
                val isSoftware = lower.startsWith("c2.android.") ||
                    lower.startsWith("omx.google.") ||
                    lower.contains("sw")
                val isEmulatorHw = lower.contains("goldfish") ||
                    lower.contains("ranchu") ||
                    lower.contains("virtio") ||
                    lower.contains("v4l2")
                val candidate = EncoderCandidate(info.name, format)
                when {
                    isSoftware -> softwareNames.add(candidate)
                    isEmulatorHw -> emulatorHwNames.add(candidate)
                    else -> hardwareNames.add(candidate)
                }
            }
            if (onEmulator) {
                list.addAll(softwareNames)
                list.addAll(hardwareNames)
                list.addAll(emulatorHwNames)
            } else {
                list.addAll(hardwareNames)
                list.addAll(softwareNames)
                list.addAll(emulatorHwNames)
            }
        }
        if (list.isEmpty()) {
            list.add(EncoderCandidate(null, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible))
        }
        return list
    }

    private fun pickYuvColorFormat(formats: IntArray): Int? {
        return when {
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            else -> null
        }
    }

    private fun encodeWithCodec(
        frames: List<Bitmap>,
        outputFile: File,
        width: Int,
        height: Int,
        fps: Int,
        candidate: EncoderCandidate
    ): Boolean {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var muxerStopAttempted = false
        var trackIndex = -1
        var samplesWritten = 0
        var firstPtsUs = -1L
        var lastWrittenPtsUs = -1L
        val bufferInfo = MediaCodec.BufferInfo()
        val frameDurationUs = 1_000_000L / fps
        val argbBuffer = IntArray(width * height)
        val yuvScratch = ByteArray(width * height * 3 / 2)

        return try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val format = MediaFormat.createVideoFormat(MIME_TYPE, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, candidate.colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 4).coerceIn(1_500_000, 6_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            codec = if (candidate.codecName != null) {
                MediaCodec.createByCodecName(candidate.codecName)
            } else {
                MediaCodec.createEncoderByType(MIME_TYPE)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val feedList = if (frames.size == 1) listOf(frames[0], frames[0]) else frames
            var inputDone = false
            var outputDone = false
            var frameIndex = 0
            var eosTryAgainCount = 0
            var cachedSps: ByteArray? = null
            var cachedPps: ByteArray? = null

            fun copyDirect(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).apply {
                put(bytes)
                flip()
            }

            fun tryStartMuxer(outputFormat: MediaFormat?) {
                if (muxerStarted) return
                val fmt = outputFormat ?: MediaFormat.createVideoFormat(MIME_TYPE, width, height)
                val existingCsd0 = if (fmt.containsKey("csd-0")) fmt.getByteBuffer("csd-0") else null
                val existingCsd1 = if (fmt.containsKey("csd-1")) fmt.getByteBuffer("csd-1") else null
                if (existingCsd0 != null && existingCsd0.remaining() > 0 && (existingCsd1 == null || existingCsd1.remaining() <= 0)) {
                    val dup = existingCsd0.duplicate()
                    val bytes = ByteArray(dup.remaining())
                    dup.get(bytes)
                    val (sps, pps) = parseAnnexBCsdBuffers(bytes)
                    if (sps != null) {
                        fmt.setByteBuffer("csd-0", copyDirect(sps))
                        if (cachedSps == null) cachedSps = sps
                    }
                    if (pps != null) {
                        fmt.setByteBuffer("csd-1", copyDirect(pps))
                        if (cachedPps == null) cachedPps = pps
                    }
                }
                val spsBytes = cachedSps
                if (spsBytes != null && (!fmt.containsKey("csd-0") || fmt.getByteBuffer("csd-0") == null)) {
                    fmt.setByteBuffer("csd-0", copyDirect(spsBytes))
                }
                val ppsBytes = cachedPps
                if (ppsBytes != null && (!fmt.containsKey("csd-1") || fmt.getByteBuffer("csd-1") == null)) {
                    fmt.setByteBuffer("csd-1", copyDirect(ppsBytes))
                }
                if (!fmt.containsKey("csd-0") || fmt.getByteBuffer("csd-0") == null) {
                    Log.w(TAG, "Deferring MediaMuxer start until AVC csd-0 is available")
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
            }

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        if (frameIndex >= feedList.size) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                frameIndex * frameDurationUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val src = feedList[frameIndex]
                            val scaled = if (src.width != width || src.height != height) {
                                Bitmap.createScaledBitmap(src, width, height, true)
                            } else {
                                src
                            }
                            scaled.getPixels(argbBuffer, 0, width, 0, 0, width, height)
                            if (scaled !== src) scaled.recycle()

                            val ptsUs = (frameIndex + 1L) * frameDurationUs
                            val image = if (candidate.colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) {
                                runCatching { codec.getInputImage(inIdx) }.getOrNull()
                            } else {
                                null
                            }

                            if (image != null) {
                                fillYuv420Image(image, argbBuffer, width, height)
                                codec.queueInputBuffer(inIdx, 0, width * height * 3 / 2, ptsUs, 0)
                            } else {
                                val inBuf = codec.getInputBuffer(inIdx)
                                val isSemiPlanar = candidate.colorFormat != MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
                                fillYuvArray(argbBuffer, yuvScratch, width, height, isSemiPlanar)
                                if (inBuf != null) {
                                    inBuf.clear()
                                    val copyLen = minOf(inBuf.capacity(), yuvScratch.size)
                                    inBuf.put(yuvScratch, 0, copyLen)
                                    codec.queueInputBuffer(inIdx, 0, copyLen, ptsUs, 0)
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, 0, ptsUs, 0)
                                }
                            }
                            frameIndex++
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputDone) {
                            eosTryAgainCount++
                            if (eosTryAgainCount > 300) {
                                outputDone = true
                            }
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        eosTryAgainCount = 0
                        if (!muxerStarted) {
                            val newFmt = codec.outputFormat
                            val csd0 = newFmt.getByteBuffer("csd-0")
                            val csd1 = newFmt.getByteBuffer("csd-1")
                            if (csd0 != null && csd1 == null) {
                                val dup = csd0.duplicate()
                                val bytes = ByteArray(dup.remaining())
                                dup.get(bytes)
                                val (sps, pps) = parseAnnexBCsdBuffers(bytes)
                                if (sps != null && pps != null) {
                                    newFmt.setByteBuffer("csd-0", ByteBuffer.wrap(sps))
                                    newFmt.setByteBuffer("csd-1", ByteBuffer.wrap(pps))
                                    cachedSps = sps
                                    cachedPps = pps
                                }
                            }
                            tryStartMuxer(newFmt)
                        }
                    }
                    outIdx >= 0 -> {
                        eosTryAgainCount = 0
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (isCodecConfig) {
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val cfg = ByteArray(bufferInfo.size)
                                outBuf.get(cfg)
                                val (sps, pps) = parseAnnexBCsdBuffers(cfg)
                                if (sps != null) cachedSps = sps
                                if (pps != null) cachedPps = pps
                            }
                        } else if (outBuf != null && bufferInfo.size > 0) {
                            if (!muxerStarted) {
                                tryStartMuxer(runCatching { codec.outputFormat }.getOrNull())
                            }
                            if (muxerStarted &&
                                trackIndex >= 0 &&
                                bufferInfo.offset >= 0 &&
                                bufferInfo.offset + bufferInfo.size <= outBuf.capacity()
                            ) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val (origin, normPts) = normalizeMuxerPtsUs(
                                    bufferInfo.presentationTimeUs,
                                    firstPtsUs,
                                    lastWrittenPtsUs
                                )
                                firstPtsUs = origin
                                lastWrittenPtsUs = normPts
                                val sampleInfo = MediaCodec.BufferInfo().apply {
                                    set(
                                        bufferInfo.offset,
                                        bufferInfo.size,
                                        normPts,
                                        toMuxerSampleFlags(bufferInfo.flags)
                                    )
                                }
                                muxer?.writeSampleData(trackIndex, outBuf, sampleInfo)
                                samplesWritten++
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (isEos) {
                            outputDone = true
                        }
                    }
                }
            }

            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            codec = null
            if (muxerStarted && trackIndex >= 0 && samplesWritten > 0 && !muxerStopAttempted) {
                muxerStopAttempted = true
                Thread.yield()
                muxer?.stop()
            }
            muxerStarted && samplesWritten > 0 && outputFile.exists() && outputFile.length() > 0L
        } catch (e: Exception) {
            Log.e(TAG, "Encode failed with codec=${candidate.codecName}: ${e.message}", e)
            false
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted && trackIndex >= 0 && samplesWritten > 0 && !muxerStopAttempted) {
                muxerStopAttempted = true
                runCatching {
                    Thread.yield()
                    muxer?.stop()
                }.onFailure { err -> Log.e(TAG, "Failed stopping MediaMuxer cleanly", err) }
            }
            runCatching { muxer?.release() }
            muxer = null
        }
    }

    private fun fillYuv420Image(image: Image, argb: IntArray, width: Int, height: Int) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (y in 0 until height) {
            val rowOff = y * width
            val yBase = y * yRowStride
            val uvRow = y shr 1
            for (x in 0 until width) {
                val c = argb[rowOff + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                val yPos = yBase + x * yPixelStride
                if (yPos < yBuf.limit()) {
                    yBuf.put(yPos, luma.coerceIn(0, 255).toByte())
                }
                if ((y and 1) == 0 && (x and 1) == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    val uvCol = x shr 1
                    val uPos = uvRow * uRowStride + uvCol * uPixelStride
                    val vPos = uvRow * vRowStride + uvCol * vPixelStride
                    if (uPos < uBuf.limit()) uBuf.put(uPos, u.coerceIn(0, 255).toByte())
                    if (vPos < vBuf.limit()) vBuf.put(vPos, v.coerceIn(0, 255).toByte())
                }
            }
        }
    }

    private fun fillYuvArray(argb: IntArray, out: ByteArray, width: Int, height: Int, semiPlanar: Boolean) {
        val frameSize = width * height
        var yIdx = 0
        var uvIdx = frameSize
        var uIdx = frameSize
        var vIdx = frameSize + frameSize / 4

        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val c = argb[rowOff + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                out[yIdx++] = luma.coerceIn(0, 255).toByte()
                if ((y and 1) == 0 && (x and 1) == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    if (semiPlanar) {
                        if (uvIdx + 1 < out.size) {
                            out[uvIdx++] = u.coerceIn(0, 255).toByte()
                            out[uvIdx++] = v.coerceIn(0, 255).toByte()
                        }
                    } else {
                        if (uIdx < out.size) out[uIdx++] = u.coerceIn(0, 255).toByte()
                        if (vIdx < out.size) out[vIdx++] = v.coerceIn(0, 255).toByte()
                    }
                }
            }
        }
    }
}
