package com.example.film

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Edge-aware foreground-masked portrait bokeh engine for Camera GR D (mode PORT).
 *
 * Used whenever:
 * 1) Hardware CameraX `ExtensionMode.BOKEH` is unavailable or fails to bind (`grDBokehActive == false`), OR
 * 2) Hardware bokeh reports active on a non-human scene (e.g. drinks, cups, straws, tabletop objects)
 *    but the measured background sharpness remains too high (`shouldReinforceHardwareBokeh == true`).
 *
 * Pipeline (strictly runs BEFORE POS / HC-BW color grading and GR D grain):
 * 1. Multi-scale high-frequency acutance map (preserves fine edges & thin straws)
 * 2. Border background color model (multi-bin periphery palette, handles varied cafe/outdoor walls)
 * 3. Tall upright spatial subject prior (protects portraits AND tall objects + upward straws)
 * 4. Geodesic edge-continuity propagation from core foreground seeds (protects connected thin straws)
 * 5. Joint bilateral / edge-aware matte refinement (snaps mask cleanly to subject boundaries)
 * 6. Normalized multi-pass separable Gaussian + 12-tap golden-angle optical bokeh disk blur with
 *    highlight orb boost on background pixels ONLY (zero foreground color bleed halo).
 */
object GrDSmartBokehEngine {
    const val WEAK_HW_BOKEH_RATIO_THRESHOLD = 0.45f
    private const val ANALYSIS_MAX_DIM = 208
    private const val BLUR_MAX_SCALE = 0.5f

    /**
     * Measures outer-background vs center-subject Laplacian sharpness ratio.
     * Returns true when hardware bokeh appears too weak (typical on non-human objects).
     */
    fun shouldReinforceHardwareBokeh(
        bitmap: Bitmap,
        ratioThreshold: Float = WEAK_HW_BOKEH_RATIO_THRESHOLD
    ): Boolean {
        return estimateBackgroundSharpnessRatio(bitmap) > ratioThreshold
    }

    /**
     * Computes average high-frequency acutance of outer upper/side background bands divided by
     * average acutance of the central subject region.
     * Lower values (~0.10 - 0.35) indicate strong background bokeh; higher values (> 0.45)
     * indicate the background is still largely sharp/legible.
     */
    fun estimateBackgroundSharpnessRatio(bitmap: Bitmap): Float {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 24 || h < 24) return 0f

        val scale = (240f / max(w, h).toFloat()).coerceAtMost(1f)
        val sw = (w * scale).roundToInt().coerceAtLeast(16)
        val sh = (h * scale).roundToInt().coerceAtLeast(16)
        val small = if (sw == w && sh == h) bitmap else Bitmap.createScaledBitmap(bitmap, sw, sh, true)

        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== bitmap) small.recycle()

        val luma = FloatArray(sw * sh)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        var centerSum = 0.0
        var centerCount = 0
        var bgSum = 0.0
        var bgCount = 0

        val cLeft = (sw * 0.28f).toInt()
        val cRight = (sw * 0.72f).toInt()
        val cTop = (sh * 0.26f).toInt()
        val cBottom = (sh * 0.78f).toInt()

        val sideBand = (sw * 0.16f).toInt()
        val topBand = (sh * 0.20f).toInt()

        for (y in 1 until sh - 1) {
            val row = y * sw
            for (x in 1 until sw - 1) {
                val lap = abs(
                    luma[row + x] * 4f -
                        luma[row + x - 1] -
                        luma[row + x + 1] -
                        luma[row - sw + x] -
                        luma[row + sw + x]
                )
                if (x in cLeft..cRight && y in cTop..cBottom) {
                    centerSum += lap
                    centerCount++
                } else if (y < topBand || ((x < sideBand || x > sw - sideBand) && y < (sh * 0.78f).toInt())) {
                    bgSum += lap
                    bgCount++
                }
            }
        }

        if (centerCount == 0 || bgCount == 0) return 0f
        val centerAvg = (centerSum / centerCount).toFloat()
        if (centerAvg < 1.5f) return 0f
        val bgAvg = (bgSum / bgCount).toFloat()
        return (bgAvg / centerAvg).coerceIn(0f, 2f)
    }

    /**
     * Applies foreground-masked, multi-pass optical bokeh blur to the background while keeping
     * the primary subject and connected thin structures (straws, rims, hair) tack sharp.
     */
    fun applyPortraitBokeh(
        src: Bitmap,
        strength: Float = 1.0f
    ): Bitmap {
        val clampedStrength = strength.coerceIn(0f, 1f)
        if (clampedStrength < 0.04f) return src

        val w = src.width
        val h = src.height
        if (w < 32 || h < 32) return src

        // 1. Build low-res analysis grid for fast global subject segmentation
        val aScale = (ANALYSIS_MAX_DIM.toFloat() / max(w, h).toFloat()).coerceAtMost(1f)
        val aw = (w * aScale).roundToInt().coerceAtLeast(24)
        val ah = (h * aScale).roundToInt().coerceAtLeast(24)
        val aBmp = Bitmap.createScaledBitmap(src, aw, ah, true)
        val aPx = IntArray(aw * ah)
        aBmp.getPixels(aPx, 0, aw, 0, 0, aw, ah)
        aBmp.recycle()

        // Compute normalized foreground alpha matte on analysis grid
        val coarseMask = buildSubjectMask(src, w, h, aPx, aw, ah)

        // 2. Build decontaminated half-resolution bokeh background (zero foreground halo!)
        val bw = (w * BLUR_MAX_SCALE).roundToInt().coerceAtLeast(24)
        val bh = (h * BLUR_MAX_SCALE).roundToInt().coerceAtLeast(24)
        val bBmp = Bitmap.createScaledBitmap(src, bw, bh, true)
        val bPx = IntArray(bw * bh)
        bBmp.getPixels(bPx, 0, bw, 0, 0, bw, bh)
        bBmp.recycle()

        val nBlur = bw * bh
        val premR = FloatArray(nBlur)
        val premG = FloatArray(nBlur)
        val premB = FloatArray(nBlur)
        val bgWeights = FloatArray(nBlur)

        for (y in 0 until bh) {
            val ay = (y.toFloat() / (bh - 1).coerceAtLeast(1)) * (ah - 1)
            val row = y * bw
            for (x in 0 until bw) {
                val ax = (x.toFloat() / (bw - 1).coerceAtLeast(1)) * (aw - 1)
                val fg = sampleBilinear(coarseMask, aw, ah, ax, ay)
                // Normalized background weight so sharp subject colors never bleed into the bokeh
                val bgW = (1f - fg).coerceIn(0f, 1f).pow(1.45f).coerceAtLeast(0.008f)
                val c = bPx[row + x]
                var r = ((c shr 16) and 0xFF) / 255f
                var g = ((c shr 8) and 0xFF) / 255f
                var b = (c and 0xFF) / 255f

                // Highlight orb lift (turns point lights & bright cafe windows into creamy bokeh orbs)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                if (lum > 0.66f) {
                    val lift = 1f + ((lum - 0.66f) / 0.34f).pow(1.5f) * 0.52f * clampedStrength
                    r *= lift
                    g *= lift
                    b *= lift
                }

                val idx = row + x
                premR[idx] = r * bgW
                premG[idx] = g * bgW
                premB[idx] = b * bgW
                bgWeights[idx] = bgW
            }
        }

        // Multi-pass wide separable box/Gaussian blur (3 cascaded passes approximates true Gaussian)
        val passRadius = (max(bw, bh) * 0.020f * clampedStrength).roundToInt().coerceIn(4, 16)
        val tmpR = FloatArray(nBlur)
        val tmpG = FloatArray(nBlur)
        val tmpB = FloatArray(nBlur)
        val tmpW = FloatArray(nBlur)

        repeat(3) {
            boxBlurH(premR, tmpR, bw, bh, passRadius)
            boxBlurH(premG, tmpG, bw, bh, passRadius)
            boxBlurH(premB, tmpB, bw, bh, passRadius)
            boxBlurH(bgWeights, tmpW, bw, bh, passRadius)

            boxBlurV(tmpR, premR, bw, bh, passRadius)
            boxBlurV(tmpG, premG, bw, bh, passRadius)
            boxBlurV(tmpB, premB, bw, bh, passRadius)
            boxBlurV(tmpW, bgWeights, bw, bh, passRadius)
        }

        // Normalize after Gaussian passes
        val normR = FloatArray(nBlur)
        val normG = FloatArray(nBlur)
        val normB = FloatArray(nBlur)
        for (i in 0 until nBlur) {
            val inv = 1f / bgWeights[i].coerceAtLeast(0.0001f)
            normR[i] = (premR[i] * inv).coerceIn(0f, 1.3f)
            normG[i] = (premG[i] * inv).coerceIn(0f, 1.3f)
            normB[i] = (premB[i] * inv).coerceIn(0f, 1.3f)
        }

        // 12-tap golden-angle optical bokeh disk pass for silky creamy DSLR out-of-focus rendering
        val diskR = FloatArray(nBlur)
        val diskG = FloatArray(nBlur)
        val diskB = FloatArray(nBlur)
        val diskRadius = (max(bw, bh) * 0.014f * clampedStrength).coerceIn(3f, 11f)
        val goldenAngle = 2.39996323f
        val tapX = FloatArray(12)
        val tapY = FloatArray(12)
        for (t in 0 until 12) {
            val rad = diskRadius * kotlin.math.sqrt((t + 0.5f) / 12f)
            val ang = t * goldenAngle
            tapX[t] = cos(ang) * rad
            tapY[t] = sin(ang) * rad
        }

        for (y in 0 until bh) {
            val row = y * bw
            for (x in 0 until bw) {
                val idx = row + x
                var sR = normR[idx] * 0.9f
                var sG = normG[idx] * 0.9f
                var sB = normB[idx] * 0.9f
                var wSum = 0.9f
                for (t in 0 until 12) {
                    val sx = (x + tapX[t]).roundToInt().coerceIn(0, bw - 1)
                    val sy = (y + tapY[t]).roundToInt().coerceIn(0, bh - 1)
                    val sIdx = sy * bw + sx
                    val sr = normR[sIdx]
                    val sg = normG[sIdx]
                    val sb = normB[sIdx]
                    val sLum = 0.299f * sr + 0.587f * sg + 0.114f * sb
                    // Bright bokeh speculars get higher gather weight for rounded creamy discs
                    val tw = 1f + if (sLum > 0.65f) (sLum - 0.65f) * 1.4f else 0f
                    sR += sr * tw
                    sG += sg * tw
                    sB += sb * tw
                    wSum += tw
                }
                val invW = 1f / wSum
                // Softly compress lifted highlight orbs back into 0..1 display range
                diskR[idx] = compressOrb(sR * invW)
                diskG[idx] = compressOrb(sG * invW)
                diskB[idx] = compressOrb(sB * invW)
            }
        }

        // 3. Full-resolution edge-aware composite (keeps subject & thin straw edges razor sharp)
        val fullPx = IntArray(w * h)
        src.getPixels(fullPx, 0, w, 0, 0, w, h)
        val outPx = IntArray(w * h)

        val invWm1 = 1f / (w - 1).coerceAtLeast(1)
        val invHm1 = 1f / (h - 1).coerceAtLeast(1)
        val aScaleX = (aw - 1).toFloat() * invWm1
        val aScaleY = (ah - 1).toFloat() * invHm1
        val bScaleX = (bw - 1).toFloat() * invWm1
        val bScaleY = (bh - 1).toFloat() * invHm1

        // Slight radius for fast local edge snapping on the matte at full resolution
        val snapStep = max(2, (max(w, h) * 0.0045f).roundToInt())

        for (y in 0 until h) {
            val row = y * w
            val ay = y * aScaleY
            val by = y * bScaleY
            for (x in 0 until w) {
                val idx = row + x
                val c = fullPx[idx]
                val origR = ((c shr 16) and 0xFF) / 255f
                val origG = ((c shr 8) and 0xFF) / 255f
                val origB = (c and 0xFF) / 255f

                val ax = x * aScaleX
                val rawAlpha = sampleBilinear(coarseMask, aw, ah, ax, ay)

                // Fast edge-aware matte refinement in transition band (keeps crisp straw/cup edges)
                val alpha = if (rawAlpha > 0.08f && rawAlpha < 0.92f) {
                    refineAlphaAtPixel(
                        fullPx = fullPx,
                        w = w,
                        h = h,
                        x = x,
                        y = y,
                        origR = origR,
                        origG = origG,
                        origB = origB,
                        coarseMask = coarseMask,
                        aw = aw,
                        ah = ah,
                        aScaleX = aScaleX,
                        aScaleY = aScaleY,
                        step = snapStep,
                        fallbackAlpha = rawAlpha
                    )
                } else {
                    rawAlpha
                }

                // Shape alpha crisply: strong subject stays 100% sharp, background melts smoothly
                val shapedFg = smoothstep(0.22f, 0.72f, alpha)
                val bgMix = ((1f - shapedFg) * clampedStrength).coerceIn(0f, 1f)

                if (bgMix < 0.01f) {
                    outPx[idx] = c
                } else {
                    val bx = x * bScaleX
                    val br = sampleBilinear(diskR, bw, bh, bx, by)
                    val bg = sampleBilinear(diskG, bw, bh, bx, by)
                    val bb = sampleBilinear(diskB, bw, bh, bx, by)

                    val outR = ((origR + (br - origR) * bgMix).coerceIn(0f, 1f) * 255f).toInt()
                    val outG = ((origG + (bg - origG) * bgMix).coerceIn(0f, 1f) * 255f).toInt()
                    val outB = ((origB + (bb - origB) * bgMix).coerceIn(0f, 1f) * 255f).toInt()
                    outPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Multi-cue subject segmentation combining:
     * - Pooled high-frequency acutance (preserves fine edges & thin straws)
     * - Peripheral background color palette distance
     * - Upright center-vertical spatial prior
     * - Geodesic propagation along connected strong edges / foreground colors
     * - Morphological close to prevent pinholes inside the subject
     */
    private fun buildSubjectMask(
        src: Bitmap,
        origW: Int,
        origH: Int,
        aPx: IntArray,
        aw: Int,
        ah: Int
    ): FloatArray {
        val n = aw * ah
        val rf = FloatArray(n)
        val gf = FloatArray(n)
        val bf = FloatArray(n)
        val luma = FloatArray(n)

        for (i in 0 until n) {
            val c = aPx[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            rf[i] = r
            gf[i] = g
            bf[i] = b
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        // A. Build pooled high-res edge sharpness map (so thin 2-4px straws keep full score)
        val edgeMap = buildPooledEdgeMap(src, origW, origH, aw, ah)

        // B. Build compact periphery background color model (top + left + right edges)
        val bgSamplesR = ArrayList<Float>(128)
        val bgSamplesG = ArrayList<Float>(128)
        val bgSamplesB = ArrayList<Float>(128)
        val bandX = max(2, (aw * 0.08f).toInt())
        val bandY = max(2, (ah * 0.09f).toInt())
        val stride = max(2, min(aw, ah) / 22)

        for (y in 0 until ah step stride) {
            for (x in 0 until aw step stride) {
                val inTop = y < bandY
                val inSides = (x < bandX || x >= aw - bandX) && y < (ah * 0.72f).toInt()
                if (inTop || inSides) {
                    val idx = y * aw + x
                    bgSamplesR.add(rf[idx])
                    bgSamplesG.add(gf[idx])
                    bgSamplesB.add(bf[idx])
                }
            }
        }
        val bgPaletteCount = bgSamplesR.size

        // C. Combine Spatial Prior + Color Contrast + Edge Acutance
        val score = FloatArray(n)
        for (y in 0 until ah) {
            val ny = y.toFloat() / (ah - 1).coerceAtLeast(1)
            val row = y * aw
            for (x in 0 until aw) {
                val nx = x.toFloat() / (aw - 1).coerceAtLeast(1)
                val idx = row + x

                // Tall upright spatial prior (covers human head-to-torso AND cup + tall straw)
                val dx = (nx - 0.50f) / 0.34f
                val dy = (ny - 0.55f) / 0.44f
                val spatial = exp((-(dx * dx + dy * dy) * 0.92f).toDouble()).toFloat()

                // Extra subtle upward slim corridor for tall straws / stems / heads
                val slimDx = (nx - 0.50f) / 0.16f
                val slimDy = (ny - 0.30f) / 0.34f
                val upperCorridor = exp((-(slimDx * slimDx + slimDy * slimDy) * 1.1f).toDouble()).toFloat() * 0.35f
                val prior = (spatial + upperCorridor).coerceIn(0f, 1f)

                // Color contrast against periphery background palette (robust 3rd-closest distance)
                var minD1 = 2f
                var minD2 = 2f
                var minD3 = 2f
                val pr = rf[idx]
                val pg = gf[idx]
                val pb = bf[idx]
                for (k in 0 until bgPaletteCount) {
                    val dr = pr - bgSamplesR[k]
                    val dg = pg - bgSamplesG[k]
                    val db = pb - bgSamplesB[k]
                    val d = dr * dr + dg * dg + db * db
                    if (d < minD1) {
                        minD3 = minD2; minD2 = minD1; minD1 = d
                    } else if (d < minD2) {
                        minD3 = minD2; minD2 = d
                    } else if (d < minD3) {
                        minD3 = d
                    }
                }
                val bgColorDist = (minD2 * 0.5f + minD3 * 0.5f)
                val colorContrast = smoothstep(0.012f, 0.14f, bgColorDist)

                // Local sharpness score
                val edge = edgeMap[idx]

                // Outer edge penalty (ensures far corners definitely receive bokeh)
                val borderFade = smoothstep(0.0f, 0.10f, min(nx, 1f - nx)) *
                    smoothstep(0.0f, 0.08f, ny)

                val rawScore = (prior * 0.48f + colorContrast * 0.34f + edge * 0.36f) *
                    (0.28f + 0.72f * prior) *
                    borderFade
                score[idx] = rawScore.coerceIn(0f, 1f)
            }
        }

        // Normalize robustly around the center foreground peak so scores stay scene-adaptive
        var maxCenter = 0.25f
        for (y in (ah * 0.25f).toInt() until (ah * 0.80f).toInt()) {
            val row = y * aw
            for (x in (aw * 0.25f).toInt() until (aw * 0.75f).toInt()) {
                val s = score[row + x]
                if (s > maxCenter) maxCenter = s
            }
        }
        val normScale = 1f / maxCenter.coerceAtLeast(0.35f)
        for (i in 0 until n) {
            score[i] = smoothstep(0.28f, 0.72f, (score[i] * normScale).coerceIn(0f, 1f))
        }

        // D. Geodesic thin-structure preservation (propagates foreground along connected sharp edges
        // such as a thin straw rising vertically/diagonally from the cup into upper background!)
        val propagated = score.copyOf()
        val next = FloatArray(n)
        repeat(7) {
            System.arraycopy(propagated, 0, next, 0, n)
            for (y in 1 until ah - 1) {
                val row = y * aw
                for (x in 1 until aw - 1) {
                    val idx = row + x
                    val cur = propagated[idx]
                    if (cur > 0.88f) continue
                    val localEdge = edgeMap[idx]
                    // Only propagate strongly through actual crisp edge structures / high-contrast thin shafts
                    if (localEdge < 0.24f) continue
                    val nyBest = max(
                        max(propagated[idx - aw], propagated[idx + aw]),
                        max(propagated[idx - 1], propagated[idx + 1])
                    )
                    if (nyBest > cur + 0.08f) {
                        val boost = min(nyBest * 0.90f, 0.94f) * smoothstep(0.22f, 0.52f, localEdge)
                        if (boost > cur) next[idx] = boost
                    }
                }
            }
            System.arraycopy(next, 0, propagated, 0, n)
        }

        // E. Morphological 3x3 close (dilate then erode) to fill pinholes inside cup / subject body
        val dilated = FloatArray(n)
        val closed = FloatArray(n)
        for (y in 0 until ah) {
            for (x in 0 until aw) {
                var m = 0f
                for (dy in -1..1) {
                    val sy = (y + dy).coerceIn(0, ah - 1)
                    val sRow = sy * aw
                    for (dx in -1..1) {
                        val sx = (x + dx).coerceIn(0, aw - 1)
                        val v = propagated[sRow + sx]
                        if (v > m) m = v
                    }
                }
                dilated[y * aw + x] = m
            }
        }
        for (y in 0 until ah) {
            for (x in 0 until aw) {
                var m = 1f
                for (dy in -1..1) {
                    val sy = (y + dy).coerceIn(0, ah - 1)
                    val sRow = sy * aw
                    for (dx in -1..1) {
                        val sx = (x + dx).coerceIn(0, aw - 1)
                        val v = dilated[sRow + sx]
                        if (v < m) m = v
                    }
                }
                closed[y * aw + x] = m
            }
        }

        // Gentle 1-pass joint bilateral smooth to remove mask chatter without softening crisp borders
        val refined = FloatArray(n)
        for (y in 0 until ah) {
            val row = y * aw
            for (x in 0 until aw) {
                val idx = row + x
                val cr = rf[idx]
                val cg = gf[idx]
                val cb = bf[idx]
                var sVal = 0f
                var sW = 0f
                for (dy in -2..2) {
                    val sy = (y + dy).coerceIn(0, ah - 1)
                    val sRow = sy * aw
                    for (dx in -2..2) {
                        val sx = (x + dx).coerceIn(0, aw - 1)
                        val sIdx = sRow + sx
                        val dr = rf[sIdx] - cr
                        val dg = gf[sIdx] - cg
                        val db = bf[sIdx] - cb
                        val colDist2 = dr * dr + dg * dg + db * db
                        val wCol = exp((-colDist2 * 38f).toDouble()).toFloat()
                        val wSpa = exp((-(dx * dx + dy * dy) * 0.22f).toDouble()).toFloat()
                        val wt = wCol * wSpa
                        sVal += closed[sIdx] * wt
                        sW += wt
                    }
                }
                val baseVal = sVal / sW.coerceAtLeast(0.0001f)
                // Always keep strong connected thin-edge features sharp
                refined[idx] = max(baseVal, propagated[idx] * smoothstep(0.32f, 0.60f, edgeMap[idx]))
            }
        }
        return refined
    }

    /**
     * Computes a max-pooled edge acutance map from a sharper intermediate scale so thin objects
     * (like a 2-4px drinking straw) retain full edge strength on the coarse analysis grid.
     */
    private fun buildPooledEdgeMap(
        src: Bitmap,
        origW: Int,
        origH: Int,
        aw: Int,
        ah: Int
    ): FloatArray {
        val eScale = (416f / max(origW, origH).toFloat()).coerceAtMost(1f)
        val ew = (origW * eScale).roundToInt().coerceAtLeast(aw)
        val eh = (origH * eScale).roundToInt().coerceAtLeast(ah)
        val eBmp = if (ew == origW && eh == origH) src else Bitmap.createScaledBitmap(src, ew, eh, true)
        val ePx = IntArray(ew * eh)
        eBmp.getPixels(ePx, 0, ew, 0, 0, ew, eh)
        if (eBmp !== src) eBmp.recycle()

        val luma = FloatArray(ew * eh)
        for (i in ePx.indices) {
            val c = ePx[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        }

        val edgeMap = FloatArray(aw * ah)
        for (ey in 1 until eh - 1) {
            val eRow = ey * ew
            val ay = (ey * ah / eh).coerceIn(0, ah - 1)
            val aRow = ay * aw
            for (ex in 1 until ew - 1) {
                val gx = (luma[eRow + ex + 1] - luma[eRow + ex - 1])
                val gy = (luma[eRow + ew + ex] - luma[eRow - ew + ex])
                val mag = hypot(gx, gy)
                val ax = (ex * aw / ew).coerceIn(0, aw - 1)
                val aIdx = aRow + ax
                if (mag > edgeMap[aIdx]) edgeMap[aIdx] = mag
            }
        }

        // Soft normalize against strong percentile-like ceiling
        var maxEdge = 0.08f
        for (i in edgeMap.indices) {
            if (edgeMap[i] > maxEdge) maxEdge = edgeMap[i]
        }
        val norm = 1f / (maxEdge * 0.65f).coerceAtLeast(0.08f)
        for (i in edgeMap.indices) {
            edgeMap[i] = (edgeMap[i] * norm).coerceIn(0f, 1f)
        }
        return edgeMap
    }

    private fun refineAlphaAtPixel(
        fullPx: IntArray,
        w: Int,
        h: Int,
        x: Int,
        y: Int,
        origR: Float,
        origG: Float,
        origB: Float,
        coarseMask: FloatArray,
        aw: Int,
        ah: Int,
        aScaleX: Float,
        aScaleY: Float,
        step: Int,
        fallbackAlpha: Float
    ): Float {
        var sAlpha = fallbackAlpha * 1.2f
        var sWeight = 1.2f
        for (dy in -step..step step step) {
            val sy = (y + dy).coerceIn(0, h - 1)
            val sRow = sy * w
            val say = sy * aScaleY
            for (dx in -step..step step step) {
                if (dx == 0 && dy == 0) continue
                val sx = (x + dx).coerceIn(0, w - 1)
                val nc = fullPx[sRow + sx]
                val nr = ((nc shr 16) and 0xFF) / 255f
                val ng = ((nc shr 8) and 0xFF) / 255f
                val nb = (nc and 0xFF) / 255f
                val dr = nr - origR
                val dg = ng - origG
                val db = nb - origB
                val dist2 = dr * dr + dg * dg + db * db
                val wt = exp((-dist2 * 52f).toDouble()).toFloat()
                val na = sampleBilinear(coarseMask, aw, ah, sx * aScaleX, say)
                sAlpha += na * wt
                sWeight += wt
            }
        }
        return (sAlpha / sWeight).coerceIn(0f, 1f)
    }

    private fun boxBlurH(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val diam = radius * 2 + 1
        val inv = 1f / diam
        for (y in 0 until h) {
            val row = y * w
            var sum = src[row] * (radius + 1)
            for (k in 1..radius) {
                sum += src[row + k.coerceAtMost(w - 1)]
            }
            dst[row] = sum * inv
            for (x in 1 until w) {
                val outX = (x - radius - 1).coerceAtLeast(0)
                val inX = (x + radius).coerceAtMost(w - 1)
                sum += src[row + inX] - src[row + outX]
                dst[row + x] = sum * inv
            }
        }
    }

    private fun boxBlurV(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val diam = radius * 2 + 1
        val inv = 1f / diam
        for (x in 0 until w) {
            var sum = src[x] * (radius + 1)
            for (k in 1..radius) {
                sum += src[k.coerceAtMost(h - 1) * w + x]
            }
            dst[x] = sum * inv
            for (y in 1 until h) {
                val outY = (y - radius - 1).coerceAtLeast(0)
                val inY = (y + radius).coerceAtMost(h - 1)
                sum += src[inY * w + x] - src[outY * w + x]
                dst[y * w + x] = sum * inv
            }
        }
    }

    private fun sampleBilinear(arr: FloatArray, w: Int, h: Int, fx: Float, fy: Float): Float {
        val cx = fx.coerceIn(0f, (w - 1).toFloat())
        val cy = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val tx = cx - x0
        val ty = cy - y0
        val row0 = y0 * w
        val row1 = y1 * w
        val top = arr[row0 + x0] + (arr[row0 + x1] - arr[row0 + x0]) * tx
        val bot = arr[row1 + x0] + (arr[row1 + x1] - arr[row1 + x0]) * tx
        return top + (bot - top) * ty
    }

    private fun compressOrb(v: Float): Float {
        if (v <= 0.88f) return v.coerceAtLeast(0f)
        val excess = v - 0.88f
        return (0.88f + 0.12f * (1f - exp((-excess * 3.8f).toDouble()).toFloat())).coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
