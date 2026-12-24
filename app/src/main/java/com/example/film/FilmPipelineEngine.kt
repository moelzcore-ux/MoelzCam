package com.example.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.AspectRatioOption
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.model.ColorFlashGel
import com.example.model.FilmPresetId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

object FilmPipelineEngine {

    /**
     * Step 1-7 of Global Film Pipeline (PRD Section 9):
     * Crop -> Special Optics -> Curves & Grain -> Dust/Light Leak/Vignette -> Signature Borders/Stamps
     */
    fun processSingleFrame(
        rawBitmap: Bitmap,
        spec: CameraSpec,
        controls: CameraControlState,
        seed: Long = System.currentTimeMillis(),
        maxDimension: Int = 1280,
        frameIndex: Int? = null,
        skipSoftwarePortraitBlur: Boolean = false,
        applyScanBorder: Boolean = true,
        enableGrDBokeh: Boolean = false
    ): Bitmap {
        val profile = FilmRollCatalog.resolveProfile(spec, controls.filmRollId)
        val ratioOption = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
        val effectiveRatio = when {
            spec.id == "135-zoom" && controls.panoramaEnabled -> AspectRatioOption.RATIO_PANO.ratio
            spec.id == "happiness" -> 1.0f
            spec.id == "fr2" -> if (rawBitmap.width >= rawBitmap.height) 1.5f else 2f / 3f
            else -> ratioOption.ratio
        }

        // 1. Zoom crop if applicable (135 M6 28/52mm, 135 Zoom, VID 8 T/W)
        val zoomRatio = when (spec.id) {
            "135-m6" -> if (controls.is52mmLens) 1.75f else 1.0f
            "135-zoom", "vid-8" -> controls.zoomFactor.coerceIn(1.0f, 2.5f)
            else -> 1.0f
        }
        val zoomed = cropZoom(rawBitmap, zoomRatio)

        // 2. Aspect ratio crop & resize to balanced target resolution
        val cropped = cropToAspectAndScale(zoomed, effectiveRatio, maxDimension)

        // 3. Optical pre-effects (fisheye / swirly bokeh / soft focus / portrait mode)
        val opticallyProcessed = when {
            spec.id == "ins-a" && controls.insALens.name == "FISHEYE" ->
                FilmEffects.applyCircularFisheye(cropped, circleOnly = false)
            spec.supportsSwirlyLightbox -> FilmEffects.applySwirlyBokeh(cropped, aperture = 1.5f)
            controls.swirlyBokehEnabled -> FilmEffects.applySwirlyBokeh(cropped, aperture = 1.8f)
            enableGrDBokeh && controls.portraitMode -> {
                if (!skipSoftwarePortraitBlur) {
                    GrDSmartBokehEngine.applyPortraitBokeh(cropped, strength = 1.0f)
                } else if (GrDSmartBokehEngine.shouldReinforceHardwareBokeh(cropped)) {
                    // Hardware ExtensionMode.BOKEH reported active, but background remains sharp
                    // (common on non-human subjects like cups/straws/objects): reinforce smoothly.
                    GrDSmartBokehEngine.applyPortraitBokeh(cropped, strength = 0.88f)
                } else {
                    cropped
                }
            }
            controls.portraitMode && !skipSoftwarePortraitBlur ->
                FilmEffects.applyRadialSoftness(cropped, amount = 0.72f, sharpCenterRadius = 0.34f)
            spec.id == "135-m6" && controls.is52mmLens ->
                FilmEffects.applyRadialSoftness(cropped, amount = 0.45f, sharpCenterRadius = 0.38f)
            profile.insAPolaroidScan ->
                InsAPolaroidTone.applyFullFrameAnalogSoftness(cropped, InsAPolaroidTone.SOFTNESS_BLEND)
            profile.softFocusAmount > 0f ->
                FilmEffects.applyRadialSoftness(cropped, amount = profile.softFocusAmount, sharpCenterRadius = 0.25f)
            profile.wide17OpticalPipeline -> cropped
            profile.edgeSoftnessAmount > 0f ->
                FilmEffects.applyRadialSoftness(cropped, amount = profile.edgeSoftnessAmount, sharpCenterRadius = 0.56f)
            else -> cropped
        }

        // 4. Curves, Color, Luminance Grain, Flash & Color Gel
        val flashStrength = when {
            spec.id == "fr2" -> if (controls.flashEnabled) 1.0f else 0.0f
            spec.id == "minilux" && controls.rearStreetMode -> 0.75f
            controls.flashEnabled -> 0.70f
            else -> 0f
        }
        val gel = if (spec.id == "ins-a") controls.colorFlashGel else ColorFlashGel.NONE
        val graded = FilmEffects.applyCurvesAndGrain(
            src = opticallyProcessed,
            profile = profile,
            evStep = controls.evStep,
            flashStrength = flashStrength,
            colorFlashGel = gel,
            seed = seed
        )

        // 5. Dust, Scratches, Light Leaks, Vignette, Anamorphic Flare
        val withOverlays = FilmEffects.applyOpticalOverlays(graded, profile, seed)

        // 6. Signature Edges & Stamps
        val caption = if (spec.id == "135-zoom") {
            CameraControlState.ZOOM_CAPTIONS.getOrElse(controls.captionIndex) { "" }
        } else ""
        val autodate = spec.id == "135-zoom" && controls.autodateEnabled

        val stamped = FilmEffects.applySignatureFrameAndStamps(
            bitmap = withOverlays,
            profile = profile,
            captionText = caption,
            autodateEnabled = autodate,
            seed = seed
        )

        return when {
            !applyScanBorder -> stamped
            spec.id == "120-m7" -> applyMediumFormat120Border(
                bitmap = stamped,
                frameIndex = frameIndex ?: controls.filmAdvanceCount,
                seed = seed
            )
            spec.id == "67" -> if (controls.isFrameEnabled) {
                applyMediumFormat67ScanBorder(
                    bitmap = stamped,
                    seed = seed
                )
            } else {
                stamped
            }
            spec.id == "happiness" -> applyHappinessFilmRebateBorder(
                bitmap = stamped,
                seed = seed
            )
            else -> stamped
        }
    }

    /**
     * Wraps Camera "67" frames in a clean flat 6x7 medium format scan border:
     * - Very thin matte charcoal-black inner rebate (~1.5% image width) with subtly organic edges
     * - Very thin clean paper-white outer margin (~2.0% image width)
     * Distinct from 120 M7's wide Kodak-stamped negative rebate.
     */
    fun applyMediumFormat67ScanBorder(
        bitmap: Bitmap,
        seed: Long
    ): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val innerBorder = (w * Portra67Tone.INNER_BORDER_RATIO).roundToInt().coerceAtLeast(6)
        val outerMargin = (w * Portra67Tone.OUTER_MARGIN_RATIO).roundToInt().coerceAtLeast(8)
        val totalPad = innerBorder + outerMargin

        val totalW = w + totalPad * 2
        val totalH = h + totalPad * 2
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Clean paper-white scanner outer margin (#FAF9F7)
        canvas.drawColor(Color.rgb(250, 249, 247))

        val rng = Random(seed xor 0x67F00BL)
        val phaseA = rng.nextFloat() * (2f * PI.toFloat())
        val phaseB = rng.nextFloat() * (2f * PI.toFloat())
        val wobbleAmp = (innerBorder * 0.14f).coerceIn(0.6f, 2.2f)
        val outerGateWobble = (outerMargin * 0.06f).coerceIn(0.4f, 1.4f)

        fun buildOrganicRectPath(rect: RectF, amp: Float, steps: Int, cornerPad: Float): Path {
            val path = Path()
            val cw = rect.width()
            val ch = rect.height()
            // Top edge left -> right
            path.moveTo(rect.left + cornerPad, rect.top)
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val x = rect.left + cornerPad + (cw - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 3f + phaseA) * amp * 0.45f
                val jitter = (rng.nextFloat() - 0.5f) * amp * 0.65f
                path.lineTo(x, rect.top + wave + jitter)
            }
            path.quadTo(rect.right, rect.top, rect.right, rect.top + cornerPad)
            // Right edge top -> bottom
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val y = rect.top + cornerPad + (ch - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 2.5f + phaseB) * amp * 0.45f
                val jitter = (rng.nextFloat() - 0.5f) * amp * 0.65f
                path.lineTo(rect.right + wave + jitter, y)
            }
            path.quadTo(rect.right, rect.bottom, rect.right - cornerPad, rect.bottom)
            // Bottom edge right -> left
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val x = rect.right - cornerPad - (cw - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 3.5f + phaseB) * amp * 0.45f
                val jitter = (rng.nextFloat() - 0.5f) * amp * 0.65f
                path.lineTo(x, rect.bottom + wave + jitter)
            }
            path.quadTo(rect.left, rect.bottom, rect.left, rect.bottom - cornerPad)
            // Left edge bottom -> top
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val y = rect.bottom - cornerPad - (ch - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 2.8f + phaseA) * amp * 0.45f
                val jitter = (rng.nextFloat() - 0.5f) * amp * 0.65f
                path.lineTo(rect.left + wave + jitter, y)
            }
            path.quadTo(rect.left, rect.top, rect.left + cornerPad, rect.top)
            path.close()
            return path
        }

        // Thin matte charcoal-black film rebate (#151514) with subtle organic outer edge
        val matteBlackRect = RectF(
            outerMargin.toFloat(),
            outerMargin.toFloat(),
            (outerMargin + innerBorder * 2 + w).toFloat(),
            (outerMargin + innerBorder * 2 + h).toFloat()
        )
        val matteBlackPath = buildOrganicRectPath(
            rect = matteBlackRect,
            amp = outerGateWobble,
            steps = 28,
            cornerPad = (innerBorder * 0.25f).coerceAtLeast(1.5f)
        )
        val rebatePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(21, 21, 20)
            style = Paint.Style.FILL
        }
        canvas.drawPath(matteBlackPath, rebatePaint)

        // Photo window clipped to softly organic gate edges
        val photoRect = RectF(
            totalPad.toFloat(),
            totalPad.toFloat(),
            (totalPad + w).toFloat(),
            (totalPad + h).toFloat()
        )
        val photoPath = buildOrganicRectPath(
            rect = photoRect,
            amp = wobbleAmp,
            steps = 32,
            cornerPad = (w * 0.0035f).coerceIn(1.5f, 4.5f)
        )
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.save()
        canvas.clipPath(photoPath)
        canvas.drawBitmap(bitmap, totalPad.toFloat(), totalPad.toFloat(), imgPaint)
        canvas.restore()

        return out
    }

    /**
     * Wraps processed 120 M7 (6:7 / 7:6) frames in a dark rebated 120 film negative scan border
     * with authentic Kodak Vision3 500T edge markings, frame counters, and directional triangles.
     */
    private fun applyMediumFormat120Border(
        bitmap: Bitmap,
        frameIndex: Int,
        seed: Long
    ): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val marginX = (w * 0.025f).roundToInt().coerceAtLeast(8)
        val marginY = (h * 0.055f).roundToInt().coerceAtLeast(18)

        val totalW = w + marginX * 2
        val totalH = h + marginY * 2
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Deep film rebate black (#0A0A0B)
        canvas.drawColor(Color.rgb(10, 10, 11))
        canvas.drawBitmap(bitmap, marginX.toFloat(), marginY.toFloat(), null)

        val creamColor = Color.argb(235, 230, 222, 200) // #E6DEC8 with soft analog scan alpha (235)
        val textSizePx = (marginY * 0.36f).coerceAtLeast(9f)
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = creamColor
            textSize = textSizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.12f
        }

        val fm = edgePaint.fontMetrics
        val baselineCenterOffset = -(fm.ascent + fm.descent) / 2f
        val topCenterY = marginY * 0.5f
        val topBaselineY = topCenterY + baselineCenterOffset
        val botCenterY = marginY + h + marginY * 0.5f
        val botBaselineY = botCenterY + baselineCenterOffset

        val resolvedCounter = if (frameIndex > 0) {
            frameIndex
        } else {
            (abs((seed ushr 8) % 45L).toInt() + 10)
        }
        val leftFrameNum = ((resolvedCounter - 1) % 89) + 10
        val rightFrameNum = leftFrameNum + 1
        val lowerExposureNum = ((resolvedCounter - 1) % 12) + 1

        // Top rebate row: left frame number, centered film stock mark, right next frame number
        val insetX = (w * 0.04f).coerceAtLeast(marginX.toFloat())
        edgePaint.textAlign = Paint.Align.LEFT
        canvas.drawText(leftFrameNum.toString(), marginX + insetX, topBaselineY, edgePaint)

        edgePaint.textAlign = Paint.Align.CENTER
        canvas.drawText("KODAK  VISION3 500T", totalW * 0.5f, topBaselineY, edgePaint)

        edgePaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(rightFrameNum.toString(), marginX + w - insetX, topBaselineY, edgePaint)

        // Bottom rebate row: left small right-pointing triangle + center-offset triangle with frame index
        val triPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = creamColor
            style = Paint.Style.FILL
        }
        val triSize = textSizePx * 0.68f
        val triHalfH = triSize * 0.52f

        fun drawRightTriangle(tipLeftX: Float, centerY: Float) {
            val path = Path().apply {
                moveTo(tipLeftX, centerY - triHalfH)
                lineTo(tipLeftX + triSize * 0.88f, centerY)
                lineTo(tipLeftX, centerY + triHalfH)
                close()
            }
            canvas.drawPath(path, triPaint)
        }

        drawRightTriangle(marginX + insetX, botCenterY)

        val lowerComboX = totalW * 0.55f
        drawRightTriangle(lowerComboX, botCenterY)
        edgePaint.textAlign = Paint.Align.LEFT
        canvas.drawText(
            lowerExposureNum.toString(),
            lowerComboX + triSize * 0.88f + textSizePx * 0.42f,
            botBaselineY,
            edgePaint
        )

        return out
    }

    /**
     * Wraps Camera "HAPPINESS" 1:1 graded frames in a matte black vintage film negative rebate
     * border (~2.5% X / ~2.8% Y image width) with subtly rough organic inner film-gate edges and
     * faded golden-yellow (#B89F5D, alpha 0.85) monospace "MOELZ >> HAPPINESS" edge markings.
     * Rendered on a fresh Canvas AFTER all grading/blur/grain so text stays crisp.
     */
    fun applyHappinessFilmRebateBorder(
        bitmap: Bitmap,
        seed: Long
    ): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val marginX = (w * HappinessVintageTone.BORDER_RATIO_X).roundToInt().coerceAtLeast(8)
        val marginY = (w * HappinessVintageTone.BORDER_RATIO_Y).roundToInt().coerceAtLeast(10)

        val totalW = w + marginX * 2
        val totalH = h + marginY * 2
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Matte black film negative rebate (#11100F)
        canvas.drawColor(Color.rgb(0x11, 0x10, 0x0F))

        val rng = Random(seed xor 0x4A9912E5L)
        val phaseA = rng.nextFloat() * (2f * PI.toFloat())
        val phaseB = rng.nextFloat() * (2f * PI.toFloat())
        val wobbleAmp = (marginX * 0.14f).coerceIn(0.8f, 3.0f)
        val cornerPad = (w * 0.004f).coerceIn(1.5f, 5.0f)
        val steps = 36

        val rect = RectF(
            marginX.toFloat(),
            marginY.toFloat(),
            (marginX + w).toFloat(),
            (marginY + h).toFloat()
        )
        val gatePath = Path().apply {
            val cw = rect.width()
            val ch = rect.height()
            // Top rough organic film gate edge
            moveTo(rect.left + cornerPad, rect.top)
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val x = rect.left + cornerPad + (cw - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 4.2f + phaseA) * wobbleAmp * 0.42f
                val jitter = (rng.nextFloat() - 0.5f) * wobbleAmp * 0.78f
                lineTo(x, rect.top + wave + jitter)
            }
            quadTo(rect.right, rect.top, rect.right, rect.top + cornerPad)
            // Right rough organic film gate edge
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val y = rect.top + cornerPad + (ch - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 3.7f + phaseB) * wobbleAmp * 0.42f
                val jitter = (rng.nextFloat() - 0.5f) * wobbleAmp * 0.78f
                lineTo(rect.right + wave + jitter, y)
            }
            quadTo(rect.right, rect.bottom, rect.right - cornerPad, rect.bottom)
            // Bottom rough organic film gate edge
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val x = rect.right - cornerPad - (cw - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 4.5f + phaseB) * wobbleAmp * 0.42f
                val jitter = (rng.nextFloat() - 0.5f) * wobbleAmp * 0.78f
                lineTo(x, rect.bottom + wave + jitter)
            }
            quadTo(rect.left, rect.bottom, rect.left, rect.bottom - cornerPad)
            // Left rough organic film gate edge
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val y = rect.bottom - cornerPad - (ch - cornerPad * 2f) * t
                val wave = sin(t * PI.toFloat() * 3.9f + phaseA) * wobbleAmp * 0.42f
                val jitter = (rng.nextFloat() - 0.5f) * wobbleAmp * 0.78f
                lineTo(rect.left + wave + jitter, y)
            }
            quadTo(rect.left, rect.top, rect.left + cornerPad, rect.top)
            close()
        }

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.save()
        canvas.clipPath(gatePath)
        canvas.drawBitmap(bitmap, marginX.toFloat(), marginY.toFloat(), imgPaint)
        canvas.restore()

        // Crisp dot-matrix monospace edge markings in faded golden-yellow (#B89F5D, alpha 0.85)
        val textSizePx = (marginY * 0.48f).coerceAtLeast(7f)
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(217, 0xB8, 0x9F, 0x5D)
            textSize = textSizePx
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val fm = edgePaint.fontMetrics
        val baselineCenterOffset = -(fm.ascent + fm.descent) * 0.5f
        val topBaselineY = marginY * 0.5f + baselineCenterOffset
        val botBaselineY = marginY + h + marginY * 0.5f + baselineCenterOffset
        val textInsetX = marginX + (w * 0.008f)

        val edgeLabel = "MOELZ >> HAPPINESS"
        edgePaint.textAlign = Paint.Align.LEFT
        canvas.drawText(edgeLabel, textInsetX, topBaselineY, edgePaint)

        edgePaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(edgeLabel, (totalW - textInsetX), botBaselineY, edgePaint)

        return out
    }

    /**
     * Stacks two exposures onto one frame using analog Screen blend (Wide 17 MX, INS A MX).
     */
    fun blendDoubleExposure(firstFrame: Bitmap, secondFrame: Bitmap): Bitmap {
        val w = min(firstFrame.width, secondFrame.width)
        val h = min(firstFrame.height, secondFrame.height)
        val base = Bitmap.createScaledBitmap(firstFrame, w, h, true)
        val top = Bitmap.createScaledBitmap(secondFrame, w, h, true)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)
        val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            alpha = 220
        }
        canvas.drawBitmap(top, 0f, 0f, screenPaint)
        return out
    }

    /**
     * Stitches 2 vertical half-frame shots into a single Pen diptych with dark film divider.
     */
    fun stitchPenDiptych(topRaw: Bitmap, bottomRaw: Bitmap, controls: CameraControlState): Bitmap {
        val spec = com.example.model.CameraCatalog.byId("pen")
        val f1 = processSingleFrame(topRaw, spec, controls, seed = System.nanoTime(), maxDimension = 900)
        val f2 = processSingleFrame(bottomRaw, spec, controls, seed = System.nanoTime() + 19, maxDimension = 900)

        val frameW = min(f1.width, f2.width)
        val frameH = (frameW * 0.68f).roundToInt()
        val gap = (frameW * 0.035f).roundToInt().coerceAtLeast(10)
        val border = (frameW * 0.045f).roundToInt().coerceAtLeast(12)

        val totalW = frameW + border * 2
        val totalH = frameH * 2 + gap + border * 2
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(16, 16, 15))

        val s1 = Bitmap.createScaledBitmap(f1, frameW, frameH, true)
        val s2 = Bitmap.createScaledBitmap(f2, frameW, frameH, true)
        canvas.drawBitmap(s1, border.toFloat(), border.toFloat(), null)
        canvas.drawBitmap(s2, border.toFloat(), (border + frameH + gap).toFloat(), null)
        return out
    }

    /**
     * Stitches 4 sequential frames into a vertical Supersampler 1234 strip!
     */
    fun stitchSupersamplerStrip(frames: List<Bitmap>, controls: CameraControlState): Bitmap {
        val spec = com.example.model.CameraCatalog.byId("1234")
        val processed = frames.take(4).mapIndexed { i, bmp ->
            val cropped = cropToAspectAndScale(bmp, 1.55f, 820)
            val profile = FilmStockProfiles.get(FilmPresetId.LOMO_SUPERSAMPLER)
            val graded = FilmEffects.applyCurvesAndGrain(
                src = cropped,
                profile = profile,
                evStep = controls.evStep,
                flashStrength = 0f,
                colorFlashGel = ColorFlashGel.NONE,
                seed = System.nanoTime() + i * 31L
            )
            FilmEffects.applyOpticalOverlays(graded, profile, System.nanoTime() + i * 53L)
        }
        val frameW = processed.minOf { it.width }
        val frameH = (frameW / 1.55f).roundToInt()
        val gap = (frameW * 0.03f).roundToInt().coerceAtLeast(8)
        val pad = (frameW * 0.05f).roundToInt().coerceAtLeast(14)

        val out = Bitmap.createBitmap(
            frameW + pad * 2,
            frameH * processed.size + gap * (processed.size - 1) + pad * 2,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(12, 12, 12))
        processed.forEachIndexed { idx, frame ->
            val scaled = Bitmap.createScaledBitmap(frame, frameW, frameH, true)
            val y = pad + idx * (frameH + gap)
            canvas.drawBitmap(scaled, pad.toFloat(), y.toFloat(), null)
        }
        return out
    }

    /**
     * Stitches 4 exposures into a 2x2 6x7 frame for camera "67".
     */
    fun stitchQuad67(frames: List<Bitmap>, controls: CameraControlState): Bitmap {
        val spec = com.example.model.CameraCatalog.byId("67")
        val baseSeed = System.nanoTime()
        val processed = frames.take(4).mapIndexed { i, bmp ->
            processSingleFrame(
                bmp,
                spec,
                controls,
                seed = baseSeed + i * 47L,
                maxDimension = 720,
                applyScanBorder = false
            )
        }
        val cellW = processed.minOf { it.width }
        val cellH = processed.minOf { it.height }
        val gap = (cellW * 0.025f).roundToInt().coerceAtLeast(6)
        val pad = (cellW * 0.03f).roundToInt().coerceAtLeast(8)

        val out = Bitmap.createBitmap(
            cellW * 2 + gap + pad * 2,
            cellH * 2 + gap + pad * 2,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(21, 21, 20))
        processed.forEachIndexed { idx, frame ->
            val col = idx % 2
            val row = idx / 2
            val scaled = Bitmap.createScaledBitmap(frame, cellW, cellH, true)
            canvas.drawBitmap(
                scaled,
                (pad + col * (cellW + gap)).toFloat(),
                (pad + row * (cellH + gap)).toFloat(),
                null
            )
        }
        return if (controls.isFrameEnabled) {
            applyMediumFormat67ScanBorder(out, baseSeed)
        } else {
            out
        }
    }

    /**
     * Grades one Super 8 frame for VID 8 locked to 1280x720 (16:9 landscape) with warm Super 8 stock
     * and film grain, leaving halation, light leaks, gate weave, and border/dust compositing to
     * Super8Mp4Encoder's OpenGL ES + R.raw.super8_overlay pipeline.
     */
    fun processSuper8GradedFrame(
        rawFrame: Bitmap,
        frameIndex: Int
    ): Bitmap {
        val spec = com.example.model.CameraCatalog.byId("vid-8")
        val profile = FilmStockProfiles.get(spec.filterPreset)
        val rng = Random(frameIndex * 997L + 13L)
        val flickerEv = (rng.nextFloat() - 0.5f) * 0.14f
        val cropped = cropToAspectAndScale(
            rawFrame,
            AspectRatioOption.RATIO_16_9.ratio,
            Super8Mp4Encoder.OUTPUT_WIDTH
        )
        val normalized = if (
            cropped.width != Super8Mp4Encoder.OUTPUT_WIDTH ||
            cropped.height != Super8Mp4Encoder.OUTPUT_HEIGHT
        ) {
            val scaled = Bitmap.createScaledBitmap(
                cropped,
                Super8Mp4Encoder.OUTPUT_WIDTH,
                Super8Mp4Encoder.OUTPUT_HEIGHT,
                true
            )
            if (scaled !== cropped && cropped !== rawFrame) cropped.recycle()
            scaled
        } else {
            cropped
        }
        val seed = frameIndex * 313L + System.nanoTime()
        val graded = FilmEffects.applyCurvesAndGrain(
            src = normalized,
            profile = profile,
            evStep = flickerEv,
            flashStrength = 0f,
            colorFlashGel = ColorFlashGel.NONE,
            seed = seed
        )
        if (graded !== normalized && normalized !== rawFrame) normalized.recycle()
        return graded
    }

    private fun cropZoom(src: Bitmap, zoomFactor: Float): Bitmap {
        if (zoomFactor <= 1.02f) return src
        val newW = (src.width / zoomFactor).roundToInt().coerceAtLeast(10)
        val newH = (src.height / zoomFactor).roundToInt().coerceAtLeast(10)
        val x = ((src.width - newW) / 2).coerceAtLeast(0)
        val y = ((src.height - newH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(src, x, y, newW, newH)
    }

    fun cropToAspectAndScale(src: Bitmap, targetAspect: Float, maxDim: Int): Bitmap {
        val srcW = src.width.toFloat()
        val srcH = src.height.toFloat()
        val srcAspect = srcW / srcH

        val cropW: Int
        val cropH: Int
        if (srcAspect > targetAspect) {
            cropH = src.height
            cropW = (srcH * targetAspect).roundToInt().coerceIn(1, src.width)
        } else {
            cropW = src.width
            cropH = (srcW / targetAspect).roundToInt().coerceIn(1, src.height)
        }
        val startX = ((src.width - cropW) / 2).coerceAtLeast(0)
        val startY = ((src.height - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(src, startX, startY, cropW, cropH)

        val longest = maxOf(cropW, cropH)
        if (longest <= maxDim) return cropped
        val scale = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            cropped,
            (cropW * scale).roundToInt().coerceAtLeast(1),
            (cropH * scale).roundToInt().coerceAtLeast(1),
            true
        )
    }
}
