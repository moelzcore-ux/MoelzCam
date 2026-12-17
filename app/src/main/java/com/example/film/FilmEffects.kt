package com.example.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.model.ColorFlashGel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object FilmEffects {

    /**
     * Fast ColorMatrix for real-time 60fps viewfinder preview matching the camera's film stock.
     */
    fun buildPreviewColorMatrix(profile: FilmStockProfile, evStep: Float): ColorMatrix {
        val cm = ColorMatrix()
        if (profile.isMonochrome) {
            val sat = ColorMatrix()
            sat.setSaturation(0f)
            cm.postConcat(sat)
        } else if (profile.saturation != 1f) {
            val sat = ColorMatrix()
            sat.setSaturation(profile.saturation)
            cm.postConcat(sat)
        }

        val c = profile.contrast
        val evScale = 2f.pow(evStep * 0.45f)
        val scale = c * evScale
        val translate = (-0.5f * c + 0.5f + profile.shadowLift * 0.6f) * 255f

        val rGain = scale * (1f + profile.warmth * 0.18f) * profile.redBoost
        val gGain = scale * (1f - profile.tintMagentaGreen * 0.12f)
        val bGain = scale * (1f - profile.warmth * 0.18f)

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                rGain, 0f, 0f, 0f, translate,
                0f, gGain, 0f, 0f, translate,
                0f, 0f, bGain, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(toneMatrix)
        return cm
    }

    /**
     * Pixel-level film curve, color grading, split toning, and luminance-aware organic silver halide grain.
     */
    fun applyCurvesAndGrain(
        src: Bitmap,
        profile: FilmStockProfile,
        evStep: Float,
        flashStrength: Float,
        colorFlashGel: ColorFlashGel,
        seed: Long
    ): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val evMul = 2f.pow(evStep * 0.5f)
        val lutR = IntArray(256)
        val lutG = IntArray(256)
        val lutB = IntArray(256)

        val lift = (profile.shadowLift * 255f)
        val rolloff = profile.highlightRolloff
        val contrast = profile.contrast

        val shR = Color.red(profile.shadowTintColor)
        val shG = Color.green(profile.shadowTintColor)
        val shB = Color.blue(profile.shadowTintColor)
        val hiR = Color.red(profile.highlightTintColor)
        val hiG = Color.green(profile.highlightTintColor)
        val hiB = Color.blue(profile.highlightTintColor)

        for (i in 0..255) {
            val norm = (i / 255f) * evMul
            // Filmic S-curve + shadow lift + highlight shoulder roll-off
            val clamped = norm.coerceIn(0f, 1.5f)
            val shouldered = if (rolloff > 0f && clamped > 0.62f) {
                0.62f + (clamped - 0.62f) * (1f - rolloff * 1.45f)
            } else clamped
            val sCurve = when {
                profile.cinemaVision500T -> {
                    val t = shouldered.coerceIn(0f, 1f)
                    val smooth = t * t * (3f - 2f * t)
                    val lin = ((t - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                    (lin * 0.62f + smooth * 0.38f).coerceIn(0f, 1f)
                }
                profile.sun400DaylightNegative -> {
                    // Natural toe curve: deep rich shadows with slight toe depth + punchy medium-high mid contrast
                    val t = shouldered.coerceIn(0f, 1f)
                    val toe = (t * t * (1.35f - 0.35f * t)).coerceIn(0f, 1f)
                    val smooth = t * t * (3f - 2f * t)
                    val lin = ((t - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                    val mixed = lin * 0.56f + smooth * 0.30f + toe * 0.14f
                    mixed.coerceIn(0f, 1f)
                }
                profile.portra400PastelDaylight -> {
                    // Airy Portra 400 medium format curve: creamy shoulder highlight roll-off + luminous midtones
                    val k = 2.8f
                    val denom = (1f - exp(-k.toDouble())).toFloat()
                    val shoulder = if (clamped > 0.56f) {
                        val u = ((clamped - 0.56f) / 0.94f).coerceIn(0f, 1f)
                        0.56f + 0.44f * ((1f - exp((-u * k).toDouble()).toFloat()) / denom)
                    } else {
                        clamped
                    }
                    val t = shoulder.coerceIn(0f, 1f)
                    val airyLin = ((t - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                    val midLift = 0.032f * sin(t * PI).toFloat()
                    (airyLin + midLift).coerceIn(0f, 1f)
                }
                else -> ((shouldered - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
            }
            val lifted = (lift + sCurve * (255f - lift)).coerceIn(0f, 255f)

            var r = lifted * (1f + profile.warmth * 0.16f) * profile.redBoost
            var g = lifted * (1f - profile.tintMagentaGreen * 0.10f)
            var b = lifted * (1f - profile.warmth * 0.16f)

            // Split tone shadows & highlights
            val tNorm = lifted / 255f
            if (profile.shadowTintStrength > 0f) {
                val shadowCurve = if (profile.cinemaVision500T || profile.sun400DaylightNegative) {
                    // Preserve deep black floor while tinting lower shadows subtly
                    ((1f - tNorm).pow(1.65f)) * (0.28f + 0.72f * (tNorm * 4f).coerceIn(0f, 1f))
                } else {
                    (1f - tNorm).pow(2.0f)
                }
                val sw = shadowCurve * profile.shadowTintStrength
                r = r * (1f - sw) + shR * sw
                g = g * (1f - sw) + shG * sw
                b = b * (1f - sw) + shB * sw
            }
            if (profile.highlightTintStrength > 0f) {
                val hw = (tNorm.pow(1.85f)) * profile.highlightTintStrength
                r = r * (1f - hw) + hiR * hw
                g = g * (1f - hw) + hiG * hw
                b = b * (1f - hw) + hiB * hw
            }

            lutR[i] = r.toInt().coerceIn(0, 255)
            lutG[i] = g.toInt().coerceIn(0, 255)
            lutB[i] = b.toInt().coerceIn(0, 255)
        }

        val rng = Random(seed)
        val grainAmp = profile.grainAmount * 68f
        val sat = profile.saturation
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxRad = hypot(cx, cy).coerceAtLeast(1f)
        val gelColor = colorFlashGel.color

        // Precompute coarse grain row jitter if grainCoarse
        var prevNoise = 0f

        for (y in 0 until h) {
            val rowOffset = y * w
            val dy = (y - cy) / maxRad
            for (x in 0 until w) {
                val idx = rowOffset + x
                val px = pixels[idx]
                var r = lutR[(px shr 16) and 0xFF]
                var g = lutG[(px shr 8) and 0xFF]
                var b = lutB[px and 0xFF]

                if (profile.isMonochrome) {
                    val lum = if (profile.orthoSkinBw) {
                        // Orthochromatic / wet plate collodion: higher blue sensitivity, smooth skin
                        (0.24f * r + 0.42f * g + 0.34f * b).toInt().coerceIn(0, 255)
                    } else {
                        (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
                    }
                    r = lum; g = lum; b = lum
                } else {
                    if (sat != 1f) {
                        val lum = 0.299f * r + 0.587f * g + 0.114f * b
                        r = (lum + (r - lum) * sat).toInt().coerceIn(0, 255)
                        g = (lum + (g - lum) * sat).toInt().coerceIn(0, 255)
                        b = (lum + (b - lum) * sat).toInt().coerceIn(0, 255)
                    }
                    if (profile.cinemaVision500T) {
                        val pxLum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                        if (pxLum < 0.44f) {
                            // Vision3 500T tungsten cool cyan-teal / Prussian blue shadow density
                            val sw = ((0.44f - pxLum) / 0.44f).pow(1.35f)
                            r = (r * (1f - 0.16f * sw)).toInt().coerceIn(0, 255)
                            g = (g + 4f * sw).toInt().coerceIn(0, 255)
                            b = (b + 14f * sw).toInt().coerceIn(0, 255)
                        }
                        if (r > g + 16 && r > b + 22) {
                            // Preserve crisp cinema crimson-reds (signs, neon, practical accents)
                            val dom = (r - max(g, b)) * 0.14f
                            r = (r + dom).toInt().coerceIn(0, 255)
                            g = (g - dom * 0.22f).toInt().coerceIn(0, 255)
                        }
                    }
                    if (profile.sun400DaylightNegative) {
                        // Punchy azure-cyan sky blues & deep cool-olive foliage (never neon green)
                        if (b > r + 10 && b >= g - 8) {
                            val skyDom = ((b - r) / 110f).coerceIn(0f, 1f)
                            val lumFactor = (0.35f + 0.65f * ((0.299f * r + 0.587f * g + 0.114f * b) / 255f))
                            val strength = skyDom * lumFactor
                            r = (r - 16f * strength).toInt().coerceIn(0, 255)
                            g = (g + 16f * strength).toInt().coerceIn(0, 255)
                            b = (b + 28f * strength).toInt().coerceIn(0, 255)
                        } else if (g > r + 6 && g > b + 6) {
                            val greenExcess = ((g - max(r, b)) / 95f).coerceIn(0f, 1f)
                            // Deepen & cool foliage toward rich olive
                            r = (r * (1f - 0.04f * greenExcess) + 6f * greenExcess).toInt().coerceIn(0, 255)
                            g = (g * (1f - 0.14f * greenExcess)).toInt().coerceIn(0, 255)
                            b = (b * (1f - 0.03f * greenExcess) + 5f * greenExcess).toInt().coerceIn(0, 255)
                        }
                    }
                    if (profile.portra400PastelDaylight) {
                        // Selective pastel daylight grading:
                        // 1. Preserve & enrich warm reds/oranges/terracotta & skin tones
                        if (r > b + 10 && r >= g - 4) {
                            val warmDom = ((r - b) / 110f).coerceIn(0f, 1f)
                            r = (r + 12f * warmDom).toInt().coerceIn(0, 255)
                            g = (g + 4f * warmDom).toInt().coerceIn(0, 255)
                            b = (b - 5f * warmDom).toInt().coerceIn(0, 255)
                        } else if (b > r + 8 && b >= g - 8) {
                            // 2. Soft muted sky-blue / cool-greyish blue
                            val blueDom = ((b - r) / 115f).coerceIn(0f, 1f)
                            val lumSky = 0.299f * r + 0.587f * g + 0.114f * b
                            val desatMix = 0.24f * blueDom
                            r = (r * (1f - desatMix) + lumSky * desatMix + 4f * blueDom).toInt().coerceIn(0, 255)
                            g = (g * (1f - desatMix * 0.6f) + lumSky * (desatMix * 0.6f) + 6f * blueDom).toInt().coerceIn(0, 255)
                            b = (b * (1f - desatMix * 0.45f) + lumSky * (desatMix * 0.45f) + 3f * blueDom).toInt().coerceIn(0, 255)
                        } else if (g > r + 6 && g > b + 4) {
                            // 3. Soft airy pastel sage / mint greens (avoid harsh dark or neon greens)
                            val greenDom = ((g - max(r, b)) / 95f).coerceIn(0f, 1f)
                            r = (r + 12f * greenDom).toInt().coerceIn(0, 255)
                            g = (g + 4f * greenDom).toInt().coerceIn(0, 255)
                            b = (b + 10f * greenDom).toInt().coerceIn(0, 255)
                        }

                        // 4. Subtle warm peach/cream midtone & highlight lift
                        val lumP = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                        if (lumP > 0.28f) {
                            val peachWeight = ((lumP - 0.28f) / 0.72f).coerceIn(0f, 1f) *
                                (1f - 0.35f * (lumP - 0.65f).coerceAtLeast(0f))
                            r = (r + 5f * peachWeight).toInt().coerceIn(0, 255)
                            g = (g + 2f * peachWeight).toInt().coerceIn(0, 255)
                            b = (b - 2f * peachWeight).toInt().coerceIn(0, 255)
                        }
                    }
                    if (profile.yellowBoost != 1f && r > b && g > b) {
                        val boost = (profile.yellowBoost - 1f) * 0.45f
                        r = (r + r * boost).toInt().coerceIn(0, 255)
                        g = (g + g * boost).toInt().coerceIn(0, 255)
                    }
                }

                // Flash center falloff & color flash gel
                if (flashStrength > 0f || gelColor != null) {
                    val dx = (x - cx) / maxRad
                    val dist = sqrt(dx * dx + dy * dy)
                    val flashCenter = exp((-dist * dist * 2.4f).toDouble()).toFloat()
                    if (flashStrength > 0f) {
                        val boost = 1f + flashCenter * flashStrength * 0.35f - (1f - flashCenter) * flashStrength * 0.18f
                        r = (r * boost).toInt().coerceIn(0, 255)
                        g = (g * boost).toInt().coerceIn(0, 255)
                        b = (b * boost).toInt().coerceIn(0, 255)
                    }
                    if (gelColor != null) {
                        val gR = (gelColor.red * 255f)
                        val gG = (gelColor.green * 255f)
                        val gB = (gelColor.blue * 255f)
                        val gelMix = 0.28f * (0.4f + 0.6f * flashCenter)
                        r = (r * (1f - gelMix) + gR * gelMix).toInt().coerceIn(0, 255)
                        g = (g * (1f - gelMix) + gG * gelMix).toInt().coerceIn(0, 255)
                        b = (b * (1f - gelMix) + gB * gelMix).toInt().coerceIn(0, 255)
                    }
                }

                // Luminance-weighted organic film grain
                val lumNorm = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val midtoneWeight = when {
                    profile.sun400DaylightNegative -> {
                        // Keep organic fine-medium grain visible across bright daylight skies and midtones
                        val peak = 4f * lumNorm * (1f - lumNorm)
                        val skyBoost = if (lumNorm in 0.45f..0.86f) 0.22f else 0f
                        (0.32f + 0.68f * peak + skyBoost).coerceIn(0.32f, 1.0f)
                    }
                    profile.portra400PastelDaylight -> {
                        // Very fine organic medium-format grain gently visible in sky and midtones
                        val peak = 4f * lumNorm * (1f - lumNorm)
                        val skyPresence = if (lumNorm in 0.42f..0.88f) 0.25f else 0f
                        (0.12f + 0.76f * peak + skyPresence).coerceIn(0.12f, 0.95f)
                    }
                    else -> {
                        (4f * lumNorm * (1f - lumNorm)).coerceIn(0.25f, 1.0f)
                    }
                }
                val rawNoise = (rng.nextFloat() + rng.nextFloat() - 1f) // triangular ~Gaussian
                val n = if (profile.grainCoarse) {
                    prevNoise = prevNoise * 0.42f + rawNoise * 0.58f
                    prevNoise * grainAmp * midtoneWeight
                } else {
                    rawNoise * grainAmp * midtoneWeight
                }

                val outR = (r + n).toInt().coerceIn(0, 255)
                val outG = (g + n * 0.96f).toInt().coerceIn(0, 255)
                val outB = (b + n * 1.04f).toInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Spherical circular fisheye mapping inside a dark frame (WATCH & INS A fisheye).
     */
    fun applyCircularFisheye(src: Bitmap, circleOnly: Boolean = true): Bitmap {
        val size = min(src.width, src.height)
        val w = if (circleOnly) size else src.width
        val h = if (circleOnly) size else src.height
        val srcPixels = IntArray(src.width * src.height)
        src.getPixels(srcPixels, 0, src.width, 0, 0, src.width, src.height)

        val dstPixels = IntArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = min(w, h) * (if (circleOnly) 0.41f else 0.55f)
        val srcCx = src.width * 0.5f
        val srcCy = src.height * 0.5f
        val srcScale = min(src.width, src.height) * 0.5f

        for (y in 0 until h) {
            val dy = (y - cy) / radius
            val dy2 = dy * dy
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = (x - cx) / radius
                val r2 = dx * dx + dy2
                if (circleOnly && r2 > 1.0f) {
                    // Soft optical edge falloff on pitch-black background
                    dstPixels[rowOff + x] = Color.rgb(8, 6, 4)
                    continue
                }
                val r = sqrt(r2.coerceAtMost(1.0f))
                val theta = atan2(dy, dx)
                // Barrel fisheye mapping: r_src = sin(r * PI / 2) or r^0.68
                val warpedR = sin(r * (PI * 0.48)).toFloat()
                val sx = (srcCx + cos(theta) * warpedR * srcScale).toInt().coerceIn(0, src.width - 1)
                val sy = (srcCy + sin(theta) * warpedR * srcScale).toInt().coerceIn(0, src.height - 1)
                var col = srcPixels[sy * src.width + sx]

                if (circleOnly && r > 0.90f) {
                    val edgeShade = ((1.0f - r) / 0.10f).coerceIn(0f, 1f)
                    val rr = (Color.red(col) * edgeShade).toInt()
                    val gg = (Color.green(col) * edgeShade).toInt()
                    val bb = (Color.blue(col) * edgeShade).toInt()
                    col = Color.rgb(rr, gg, bb)
                }
                dstPixels[rowOff + x] = col
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Real-time Swirly Bokeh (Petzval / Voigtlander NOKTON 50mm f/1.5) tangential blur.
     * Center subject stays razor sharp; outer bokeh rotates tangentially proportional to aperture openness.
     */
    fun applySwirlyBokeh(src: Bitmap, aperture: Float): Bitmap {
        // aperture ranges 1.5 (max swirl) to 8.0 (almost none)
        val swirlStrength = ((8.0f - aperture.coerceIn(1.5f, 8.0f)) / 6.5f).coerceIn(0f, 1f)
        if (swirlStrength < 0.04f) return src.copy(Bitmap.Config.ARGB_8888, true)

        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        val dstPx = IntArray(w * h)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = hypot(cx, cy).coerceAtLeast(1f)
        val maxAngle = 0.095f * swirlStrength
        val samples = 7
        val halfSamples = samples / 2

        for (y in 0 until h) {
            val dy = y - cy
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val rNorm = hypot(dx, dy) / maxR
                if (rNorm < 0.28f) {
                    dstPx[rowOff + x] = srcPx[rowOff + x]
                    continue
                }
                val outerWeight = ((rNorm - 0.28f) / 0.72f).pow(1.6f)
                val stepAngle = maxAngle * outerWeight / halfSamples
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (s in -halfSamples..halfSamples) {
                    val a = s * stepAngle
                    val cosA = cos(a)
                    val sinA = sin(a)
                    val sx = (cx + dx * cosA - dy * sinA).toInt().coerceIn(0, w - 1)
                    val sy = (cy + dx * sinA + dy * cosA).toInt().coerceIn(0, h - 1)
                    val c = srcPx[sy * w + sx]
                    sumR += (c shr 16) and 0xFF
                    sumG += (c shr 8) and 0xFF
                    sumB += c and 0xFF
                }
                dstPx[rowOff + x] = Color.rgb(sumR / samples, sumG / samples, sumB / samples)
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPx, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Gentle radial soft-focus / portrait depth falloff blur for 620 B, Portrait Mode (67, 503CW).
     */
    fun applyRadialSoftness(src: Bitmap, amount: Float, sharpCenterRadius: Float = 0.35f): Bitmap {
        if (amount <= 0.02f) return src
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        val dstPx = IntArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = hypot(cx, cy).coerceAtLeast(1f)
        val blurRadius = (amount * 7f).toInt().coerceIn(1, 7)

        for (y in 0 until h) {
            val dy = y - cy
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val rNorm = hypot(dx, dy) / maxR
                val centerPx = srcPx[rowOff + x]
                if (rNorm < sharpCenterRadius) {
                    dstPx[rowOff + x] = centerPx
                    continue
                }
                val blend = ((rNorm - sharpCenterRadius) / (1f - sharpCenterRadius)).coerceIn(0f, 1f)
                val step = max(1, (blurRadius * blend).toInt())
                var sR = 0; var sG = 0; var sB = 0; var cnt = 0
                for (oy in -step..step step step) {
                    val sy = (y + oy).coerceIn(0, h - 1)
                    for (ox in -step..step step step) {
                        val sx = (x + ox).coerceIn(0, w - 1)
                        val c = srcPx[sy * w + sx]
                        sR += (c shr 16) and 0xFF
                        sG += (c shr 8) and 0xFF
                        sB += c and 0xFF
                        cnt++
                    }
                }
                val origR = (centerPx shr 16) and 0xFF
                val origG = (centerPx shr 8) and 0xFF
                val origB = centerPx and 0xFF
                val outR = (origR * (1f - blend) + (sR / cnt) * blend).toInt().coerceIn(0, 255)
                val outG = (origG * (1f - blend) + (sG / cnt) * blend).toInt().coerceIn(0, 255)
                val outB = (origB * (1f - blend) + (sB / cnt) * blend).toInt().coerceIn(0, 255)
                dstPx[rowOff + x] = Color.rgb(outR, outG, outB)
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPx, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Applies vignette, randomized light leaks, dust, scratches, and anamorphic horizontal blue flares.
     */
    fun applyOpticalOverlays(
        bitmap: Bitmap,
        profile: FilmStockProfile,
        seed: Long
    ): Bitmap {
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val rng = Random(seed)

        // 1. Subtle Kodak Vision3 500T warm tungsten highlight bloom / AHU halation
        if (profile.halationBloom > 0f) {
            applyCinemaHalationBloom(out, canvas, profile.halationBloom)
        }

        // 2. Randomized organic light leaks (Lomo / Instant / Disposable / Vintage)
        if (profile.lightLeakChance > 0f && rng.nextFloat() < profile.lightLeakChance) {
            val leakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            val leakCount = 1 + rng.nextInt(2)
            repeat(leakCount) {
                val onLeft = rng.nextBoolean()
                val lx = if (onLeft) w * (rng.nextFloat() * 0.16f) else w * (0.84f + rng.nextFloat() * 0.16f)
                val ly = h * (0.12f + rng.nextFloat() * 0.76f)
                val rad = max(w, h) * (0.38f + rng.nextFloat() * 0.28f)
                val isWarmAmber = rng.nextFloat() < 0.75f
                val inner = if (isWarmAmber) Color.argb(155, 255, 115, 32) else Color.argb(135, 235, 45, 95)
                val mid = if (isWarmAmber) Color.argb(78, 255, 196, 64) else Color.argb(65, 255, 90, 40)
                leakPaint.shader = RadialGradient(
                    lx, ly, rad,
                    intArrayOf(inner, mid, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(lx, ly, rad, leakPaint)
            }
        }

        // 3. Vignette
        if (profile.vignetteShape != VignetteShape.NONE && profile.vignetteStrength > 0f) {
            val alpha = (profile.vignetteStrength * 230).toInt().coerceIn(0, 235)
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rad = max(w, h) * when (profile.vignetteShape) {
                VignetteShape.STRONG_ROUND -> 0.68f
                VignetteShape.SQUARE_BOX -> 0.64f
                else -> 0.80f
            }
            vigPaint.shader = RadialGradient(
                w * 0.5f, h * 0.5f, rad,
                intArrayOf(Color.TRANSPARENT, Color.argb((alpha * 0.35f).toInt(), 0, 0, 0), Color.argb(alpha, 0, 0, 0)),
                floatArrayOf(0.42f, 0.76f, 1.0f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, vigPaint)
        }

        // 4. Random dust specks & fine emulsion scratches
        val dustPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(profile.dustCount) {
            val dx = rng.nextFloat() * w
            val dy = rng.nextFloat() * h
            val r = (0.7f + rng.nextFloat() * 1.8f) * (w / 900f).coerceAtLeast(0.7f)
            dustPaint.color = if (rng.nextBoolean()) {
                Color.argb(95 + rng.nextInt(80), 245, 240, 230)
            } else {
                Color.argb(90 + rng.nextInt(70), 25, 22, 20)
            }
            canvas.drawCircle(dx, dy, r, dustPaint)
        }

        val scratchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (0.8f + rng.nextFloat() * 0.9f) * (w / 900f).coerceAtLeast(0.7f)
        }
        repeat(profile.scratchCount) {
            val sx = rng.nextFloat() * w
            val sy = rng.nextFloat() * h
            val len = h * (0.04f + rng.nextFloat() * 0.14f)
            val angle = rng.nextFloat() * 0.6f - 0.3f
            scratchPaint.color = if (rng.nextBoolean()) Color.argb(70, 255, 250, 240) else Color.argb(65, 18, 18, 18)
            val path = Path().apply {
                moveTo(sx, sy)
                quadTo(
                    sx + sin(angle) * len * 0.5f + (rng.nextFloat() - 0.5f) * 14f,
                    sy + len * 0.5f,
                    sx + sin(angle) * len,
                    sy + len
                )
            }
            canvas.drawPath(path, scratchPaint)
        }

        return out
    }

    /**
     * Extracts bright specular highlights & streetlamps and composites a soft warm tungsten-amber
     * cinema bloom (Kodak Vision3 500T AHU / subtle halation character).
     */
    private fun applyCinemaHalationBloom(
        source: Bitmap,
        targetCanvas: Canvas,
        strength: Float
    ) {
        val targetW = (source.width / 8).coerceIn(72, 168)
        val targetH = ((targetW.toFloat() / source.width) * source.height).toInt().coerceIn(72, 220)
        val tiny = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        val px = IntArray(targetW * targetH)
        tiny.getPixels(px, 0, targetW, 0, 0, targetW, targetH)
        tiny.recycle()

        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            if (lum > 0.72f) {
                val intensity = ((lum - 0.72f) / 0.28f).pow(1.4f).coerceIn(0f, 1f)
                val outR = (255f * intensity).toInt().coerceIn(0, 255)
                val outG = (168f * intensity).toInt().coerceIn(0, 255)
                val outB = (92f * intensity).toInt().coerceIn(0, 255)
                px[i] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            } else {
                px[i] = (0xFF shl 24)
            }
        }

        // Two separable 5-tap box blur passes at low resolution for creamy optical glow
        val temp = IntArray(targetW * targetH)
        repeat(2) {
            // Horizontal pass
            for (y in 0 until targetH) {
                val row = y * targetW
                for (x in 0 until targetW) {
                    var sr = 0; var sg = 0; var sb = 0
                    for (dx in -2..2) {
                        val sx = (x + dx).coerceIn(0, targetW - 1)
                        val c = px[row + sx]
                        sr += (c shr 16) and 0xFF
                        sg += (c shr 8) and 0xFF
                        sb += c and 0xFF
                    }
                    temp[row + x] = (0xFF shl 24) or ((sr / 5) shl 16) or ((sg / 5) shl 8) or (sb / 5)
                }
            }
            // Vertical pass
            for (y in 0 until targetH) {
                val row = y * targetW
                for (x in 0 until targetW) {
                    var sr = 0; var sg = 0; var sb = 0
                    for (dy in -2..2) {
                        val sy = (y + dy).coerceIn(0, targetH - 1)
                        val c = temp[sy * targetW + x]
                        sr += (c shr 16) and 0xFF
                        sg += (c shr 8) and 0xFF
                        sb += c and 0xFF
                    }
                    px[row + x] = (0xFF shl 24) or ((sr / 5) shl 16) or ((sg / 5) shl 8) or (sb / 5)
                }
            }
        }

        val bloomSmall = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        bloomSmall.setPixels(px, 0, targetW, 0, 0, targetW, targetH)
        val bloomFull = Bitmap.createScaledBitmap(bloomSmall, source.width, source.height, true)
        bloomSmall.recycle()

        val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            alpha = (strength * 255f).toInt().coerceIn(0, 220)
        }
        targetCanvas.drawBitmap(bloomFull, 0f, 0f, bloomPaint)
        bloomFull.recycle()
    }

    /**
     * Applies camera-specific physical film borders, wet plate torn glass edges, WATCH vertical red date stamp,
     * MOON HDC Reseau crosses, #FR2 yellow frame, 135 Zoom caption/autodate, or Super 8 sprocket.
     */
    fun applySignatureFrameAndStamps(
        bitmap: Bitmap,
        profile: FilmStockProfile,
        captionText: String,
        autodateEnabled: Boolean,
        seed: Long
    ): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val rng = Random(seed + 77)

        return when (profile.specialEdge) {
            SpecialEdgeStyle.WET_PLATE_TORN -> {
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(245, 244, 240)) // white gallery plate border

                val margin = min(w, h) * 0.045f
                val innerRect = RectF(margin, margin, w - margin, h - margin)

                // Draw jagged torn wet-plate collodion mask
                val tornPath = Path()
                val steps = 36
                tornPath.moveTo(innerRect.left, innerRect.top)
                for (i in 1..steps) {
                    val x = innerRect.left + innerRect.width() * (i / steps.toFloat())
                    val jitter = (rng.nextFloat() - 0.5f) * margin * 0.55f
                    tornPath.lineTo(x, innerRect.top + jitter)
                }
                for (i in 1..steps) {
                    val y = innerRect.top + innerRect.height() * (i / steps.toFloat())
                    val jitter = (rng.nextFloat() - 0.5f) * margin * 0.55f
                    tornPath.lineTo(innerRect.right + jitter, y)
                }
                for (i in steps downTo 0) {
                    val x = innerRect.left + innerRect.width() * (i / steps.toFloat())
                    val jitter = (rng.nextFloat() - 0.5f) * margin * 0.55f
                    tornPath.lineTo(x, innerRect.bottom + jitter)
                }
                for (i in steps downTo 0) {
                    val y = innerRect.top + innerRect.height() * (i / steps.toFloat())
                    val jitter = (rng.nextFloat() - 0.5f) * margin * 0.55f
                    tornPath.lineTo(innerRect.left + jitter, y)
                }
                tornPath.close()

                canvas.save()
                canvas.clipPath(tornPath)
                canvas.drawBitmap(bitmap, 0f, 0f, null)

                // Dark silver nitrate edge stains
                val stainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = margin * 1.1f
                    color = Color.argb(165, 16, 15, 14)
                }
                canvas.drawPath(tornPath, stainPaint)

                // Random chemical pour blobs near corners
                val chemPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                repeat(3) {
                    val cx = if (rng.nextBoolean()) innerRect.left + rng.nextFloat() * margin * 2f else innerRect.right - rng.nextFloat() * margin * 2f
                    val cy = innerRect.top + rng.nextFloat() * innerRect.height()
                    val rad = margin * (1.8f + rng.nextFloat() * 2.2f)
                    chemPaint.shader = RadialGradient(
                        cx, cy, rad,
                        intArrayOf(Color.argb(120, 220, 215, 200), Color.argb(85, 25, 25, 24), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(cx, cy, rad, chemPaint)
                }
                canvas.restore()
                out
            }

            SpecialEdgeStyle.FR2_YELLOW_FRAME -> {
                val padX = (w * 0.055f).toInt()
                val padTop = (h * 0.055f).toInt()
                val padBot = (h * 0.13f).toInt()
                val out = Bitmap.createBitmap(w + padX * 2, h + padTop + padBot, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(246, 202, 21)) // Iconic #FR2 Yellow
                canvas.drawBitmap(bitmap, padX.toFloat(), padTop.toFloat(), null)

                val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(20, 20, 20)
                    textSize = padBot * 0.44f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    letterSpacing = 0.08f
                }
                canvas.drawText("#FR2", padX.toFloat(), (h + padTop + padBot * 0.66f), logoPaint)

                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(35, 35, 35)
                    textSize = padBot * 0.24f
                    typeface = Typeface.MONOSPACE
                    textAlign = Paint.Align.RIGHT
                }
                val today = SimpleDateFormat("yy MM dd", Locale.US).format(Date())
                canvas.drawText("SINGLE-USE • $today", (w + padX).toFloat(), (h + padTop + padBot * 0.62f), subPaint)
                out
            }

            SpecialEdgeStyle.INSTANT_POLAROID_FRAME -> {
                val padSide = (w * 0.065f).toInt()
                val padTop = (w * 0.065f).toInt()
                val padBot = (h * 0.21f).toInt()
                val out = Bitmap.createBitmap(w + padSide * 2, h + padTop + padBot, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(244, 242, 236)) // Warm instant paper white

                // Subtle inner shadow around print window
                val frameShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(215, 212, 204)
                }
                canvas.drawRect(
                    padSide - 3f,
                    padTop - 3f,
                    (padSide + w + 3).toFloat(),
                    (padTop + h + 3).toFloat(),
                    frameShadow
                )
                canvas.drawBitmap(bitmap, padSide.toFloat(), padTop.toFloat(), null)
                out
            }

            SpecialEdgeStyle.SUPER8_SPROCKET -> {
                applySuper8FilmStripFrame(
                    current = bitmap,
                    prevFrame = null,
                    nextFrame = null,
                    seed = seed
                )
            }

            SpecialEdgeStyle.THIN_SCAN_BORDER -> {
                val border = (min(w, h) * 0.014f).toInt().coerceAtLeast(4)
                val out = Bitmap.createBitmap(w + border * 2, h + border * 2, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(10, 10, 10))
                val gateRadius = (min(w, h) * 0.008f).coerceAtLeast(2f)
                val clipRect = RectF(
                    border.toFloat(),
                    border.toFloat(),
                    (border + w).toFloat(),
                    (border + h).toFloat()
                )
                val gatePath = Path().apply {
                    addRoundRect(clipRect, gateRadius, gateRadius, Path.Direction.CW)
                }
                canvas.save()
                canvas.clipPath(gatePath)
                canvas.drawBitmap(bitmap, border.toFloat(), border.toFloat(), null)
                canvas.restore()
                out
            }

            SpecialEdgeStyle.NONE -> {
                if (captionText.isNotBlank() || autodateEnabled) {
                    val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    val canvas = Canvas(out)
                    if (captionText.isNotBlank()) {
                        val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.argb(235, 255, 248, 225)
                            textSize = min(w, h) * 0.055f
                            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                            setShadowLayer(4f, 2f, 2f, Color.argb(180, 0, 0, 0))
                        }
                        canvas.drawText(captionText, w * 0.06f, h * 0.92f, capPaint)
                    }
                    if (autodateEnabled) {
                        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(255, 110, 40)
                            textSize = min(w, h) * 0.036f
                            typeface = Typeface.MONOSPACE
                            textAlign = Paint.Align.RIGHT
                        }
                        val jpDate = SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
                        canvas.drawText(jpDate, w * 0.94f, h * 0.92f, datePaint)
                    }
                    out
                } else {
                    bitmap
                }
            }
        }
    }

    /**
     * Renders the authentic Super 8 telecine film strip matching the reference video:
     * warm dusty dark-sepia film base, left rounded black sprocket hole with pale amber rim,
     * rounded 4:3 active gate window, subtle gate weave, and peeking adjacent prev/next frames.
     */
    fun applySuper8FilmStripFrame(
        current: Bitmap,
        prevFrame: Bitmap?,
        nextFrame: Bitmap?,
        seed: Long
    ): Bitmap {
        val w = current.width
        val h = current.height
        val wf = w.toFloat()
        val hf = h.toFloat()
        val rng = Random(seed + 413L)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Warm dusty dark sepia-charcoal emulsion film base
        canvas.drawColor(Color.rgb(29, 21, 17))

        val stripW = wf * 0.155f
        val weaveX = (rng.nextFloat() - 0.5f) * wf * 0.005f
        val weaveY = (rng.nextFloat() - 0.5f) * hf * 0.008f

        val frameLeft = stripW + wf * 0.010f + weaveX
        val frameRight = wf - wf * 0.016f + weaveX
        val mainTop = hf * 0.102f + weaveY
        val mainBot = hf * 0.898f + weaveY
        val barGap = hf * 0.038f
        val cornerR = min(wf, hf) * 0.044f

        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // 1. Top peeking previous frame (bottom portion of prev frame)
        val topPeekBottom = (mainTop - barGap).coerceAtLeast(4f)
        val topPeekRect = RectF(frameLeft, -cornerR, frameRight, topPeekBottom)
        val topPath = Path().apply {
            addRoundRect(topPeekRect, cornerR, cornerR, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(topPath)
        val topSrc = prevFrame ?: current
        val topDest = RectF(
            frameLeft,
            topPeekBottom - (mainBot - mainTop),
            frameRight,
            topPeekBottom
        )
        canvas.drawBitmap(topSrc, null, topDest, drawPaint)
        canvas.restore()

        // 2. Center active Super 8 frame window with rounded gate corners
        val mainRect = RectF(frameLeft, mainTop, frameRight, mainBot)
        val mainPath = Path().apply {
            addRoundRect(mainRect, cornerR, cornerR, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(mainPath)
        canvas.drawBitmap(current, null, mainRect, drawPaint)
        canvas.restore()

        // 3. Bottom peeking next frame (top portion of next frame)
        val botPeekTop = (mainBot + barGap).coerceAtMost(hf - 4f)
        val botPeekRect = RectF(frameLeft, botPeekTop, frameRight, hf + cornerR)
        val botPath = Path().apply {
            addRoundRect(botPeekRect, cornerR, cornerR, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(botPath)
        val botSrc = nextFrame ?: current
        val botDest = RectF(
            frameLeft,
            botPeekTop,
            frameRight,
            botPeekTop + (mainBot - mainTop)
        )
        canvas.drawBitmap(botSrc, null, botDest, drawPaint)
        canvas.restore()

        // 4. Left Super 8 sprocket perforation hole (pitch black center + pale warm cream rim)
        val holeRect = RectF(
            stripW * 0.21f + weaveX * 0.4f,
            hf * 0.39f + weaveY * 0.6f,
            stripW * 0.79f + weaveX * 0.4f,
            hf * 0.61f + weaveY * 0.6f
        )
        val holeCorner = stripW * 0.16f
        val holeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(6, 5, 4)
        }
        canvas.drawRoundRect(holeRect, holeCorner, holeCorner, holeFillPaint)

        val holeRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (wf * 0.0042f).coerceAtLeast(1.5f)
            color = Color.rgb(174, 144, 106)
        }
        canvas.drawRoundRect(holeRect, holeCorner, holeCorner, holeRimPaint)

        // 5. Analog emulsion grain, dust specks & faint amber edge warmth on the film borders
        val borderGrainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(90) {
            val gx = rng.nextFloat() * stripW * 1.05f
            val gy = rng.nextFloat() * hf
            val gr = (0.7f + rng.nextFloat() * 1.4f) * (wf / 600f).coerceAtLeast(0.7f)
            borderGrainPaint.color = if (rng.nextFloat() < 0.65f) {
                Color.argb(45 + rng.nextInt(55), 210, 175, 138)
            } else {
                Color.argb(55 + rng.nextInt(50), 12, 9, 7)
            }
            canvas.drawCircle(gx, gy, gr, borderGrainPaint)
        }
        repeat(35) {
            val dx = frameLeft + rng.nextFloat() * (frameRight - frameLeft)
            val dy = if (rng.nextBoolean()) {
                topPeekBottom + rng.nextFloat() * (mainTop - topPeekBottom)
            } else {
                mainBot + rng.nextFloat() * (botPeekTop - mainBot)
            }
            val dr = (0.7f + rng.nextFloat() * 1.3f) * (wf / 600f).coerceAtLeast(0.7f)
            borderGrainPaint.color = Color.argb(65, 222, 195, 160)
            canvas.drawCircle(dx, dy, dr, borderGrainPaint)
        }

        return out
    }
}
