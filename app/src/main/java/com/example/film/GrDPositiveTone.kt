package com.example.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.model.ColorFlashGel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Single source of truth for GR D "POS" (Positive Film & default Color) — Soft Airy Pastel Green.
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still/video pipeline so preview, photos, and videos match closely.
 */
object GrDPositiveTone {
    // 1. Lifted Blacks & Soft Contrast (Airy / Low-Medium Contrast)
    const val CONTRAST = 0.80f                  // global contrast lowered by -0.20f
    const val BLACK_LIFT = 0.085f               // target 0.07f - 0.10f matte open blacks
    const val WHITE_POINT = 0.955f              // soft creamy highlight ceiling
    const val HIGHLIGHT_ROLLOFF = 0.22f
    const val SHOULDER_START = 0.56f

    // 2. Green / Yellow Sage Calibration & Global Saturation
    const val GLOBAL_SATURATION = 0.86f         // -14% global saturation (-12% to -16%)
    const val GREEN_HUE_SHIFT_DEG = 10.0f       // +8 to +12 deg toward cyan/emerald
    const val GREEN_SAT_REDUCTION = 0.25f       // -25% green saturation (-20% to -28%)
    const val YELLOW_SAT_REDUCTION = 0.23f      // -23% yellow saturation (-20% to -28%)
    const val GREEN_LUMA_BOOST = 0.042f         // lift foliage luminance for airy pastel sage

    // 3. Muted Airy Sky & Neutral White Balance
    const val SKY_SAT_REDUCTION = 0.18f
    const val SKY_HUE_SHIFT_DEG = -8.0f
    const val SKY_LUMA_BOOST = 0.028f

    // 4. Optical Softness & Highlight Diffusion (eliminates digital ISP sharpness, zero sharpening)
    const val BLUR_RADIUS_PX = 0.85f            // target 0.6px - 1.0px
    const val HIGHLIGHT_DIFFUSION_BLEND = 0.10f // target 0.08f - 0.12f
    const val GRAIN_AMOUNT = 0.085f
    const val VIGNETTE_STRENGTH = 0.18f

    /**
     * Adreno-safe AGSL shader (zero `pow()`, bounded polynomial hash, branchless HSL rotation)
     * combining 0.85px vintage lens softness, highlight diffusion, lifted matte blacks,
     * and muted sage pastel green color grading.
     */
    val AGSL_SHADER: String = """
        uniform shader inputShader;
        uniform float2 resolution;
        uniform float evMul;
        uniform float flashStrength;

        float hash21(float2 p) {
            float2 wp = mod(floor(p), 512.0);
            float2 q = fract(wp * float2(0.1031, 0.1030));
            q += dot(q, q.yx + 33.33);
            return fract((q.x + q.y) * q.x);
        }

        float3 gradeGrDPositive(float3 src, float3 bloomSrc, float2 uv, float2 fragCoord) {
            float3 col = clamp(src * evMul, 0.0, 1.45);
            float3 bloomCol = clamp(bloomSrc * evMul, 0.0, 1.45);

            // Soft creamy highlight roll-off above 0.56
            float3 excess = max(col - 0.56, 0.0);
            float3 rolled = clamp(col - excess * 0.34 * (excess / (excess + 0.30)), 0.0, 1.0);

            // Very gentle S-curve (global contrast 0.80) + lifted matte blacks (~0.085)
            float3 linT = clamp((rolled - 0.5) * 0.80 + 0.5, 0.0, 1.0);
            float3 smoothT = rolled * rolled * (3.0 - 2.0 * rolled);
            float3 curved = clamp(linT * 0.72 + smoothT * 0.28, 0.0, 1.0);
            float3 c = mix(float3(0.015, 0.016, 0.018), float3(0.962, 0.958, 0.946), curved);

            // Soft highlight diffusion / gentle analog halation (0.10 blend on highlights)
            float bLum = dot(bloomCol, float3(0.299, 0.587, 0.114));
            float diffW = smoothstep(0.66, 0.94, bLum) * 0.10;
            float3 creamyBloom = clamp(bloomCol * float3(1.0, 0.988, 0.960), 0.0, 1.0);
            c = mix(c, max(c, creamyBloom), diffW);

            // Global saturation -14% (0.86)
            float lum0 = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(lum0) + (c - float3(lum0)) * 0.86, 0.0, 1.0);

            // HSL color calibration: muted sage greens (+10 deg toward cyan/emerald, -25% sat, +luma),
            // -23% yellow saturation, and muted airy cyan sky
            float maxC = max(c.r, max(c.g, c.b));
            float minC = min(c.r, min(c.g, c.b));
            float d = maxC - minC;
            if (d > 0.0005) {
                float l = 0.5 * (maxC + minC);
                float denom = (l > 0.5) ? max(2.0 - maxC - minC, 0.0005) : max(maxC + minC, 0.0005);
                float s = d / denom;
                float h = 0.0;
                if (maxC == c.r) {
                    h = ((c.g - c.b) / d + ((c.g < c.b) ? 6.0 : 0.0)) * 60.0;
                } else if (maxC == c.g) {
                    h = ((c.b - c.r) / d + 2.0) * 60.0;
                } else {
                    h = ((c.r - c.g) / d + 4.0) * 60.0;
                }

                float satMask = smoothstep(0.05, 0.18, s);
                float greenWeight = smoothstep(54.0, 82.0, h) * (1.0 - smoothstep(145.0, 172.0, h)) * satMask;
                float yellowWeight = smoothstep(34.0, 52.0, h) * (1.0 - smoothstep(70.0, 96.0, h)) * satMask;
                float skyWeight = smoothstep(182.0, 205.0, h) * (1.0 - smoothstep(232.0, 255.0, h))
                    * smoothstep(0.08, 0.24, s) * smoothstep(0.26, 0.48, l);

                // +10 deg shift toward cyan/emerald on greens, -8 deg on blue sky
                h = mod(h + 10.0 * greenWeight - 8.0 * skyWeight + 360.0, 360.0);

                // Reduce green (-25%), yellow (-23%), and sky (-18%) saturation
                float gyDesat = max(0.25 * greenWeight, 0.23 * yellowWeight);
                s = clamp(s * (1.0 - gyDesat) * (1.0 - 0.18 * skyWeight), 0.0, 1.0);

                // Lift green & sky luminance softly for airy pastel foliage & sky
                l = clamp(
                    l + 0.042 * greenWeight * (1.0 - l * 0.55) + 0.028 * skyWeight * (1.0 - l * 0.50),
                    0.0,
                    1.0
                );

                float chromaOut = (1.0 - abs(2.0 * l - 1.0)) * s;
                float3 rgbPrime = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                c = clamp(float3(l) + chromaOut * (rgbPrime - 0.5), 0.0, 1.0);
            }

            // Neutral white balance with delicate midtone warmth ONLY (shadows stay neutral matte)
            float mLum = dot(c, float3(0.299, 0.587, 0.114));
            float dMid = mLum - 0.54;
            float midBell = exp(-(dMid * dMid) / 0.085) * smoothstep(0.16, 0.34, mLum);
            c = clamp(c + float3(0.014, 0.006, -0.010) * midBell, 0.0, 1.0);

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.2);
                c *= (1.0 + fCenter * flashStrength * 0.24 - (1.0 - fCenter) * flashStrength * 0.12);
            }

            // Soft subtle vignette
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.42, 0.92, length(vd)) * 0.18;
            c = mix(c, float3(0.075, 0.078, 0.080), vig);

            // Fine organic film grain (gentle in shadows & highlights, subtle in midtones)
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float gWeight = 0.35 + 0.65 * (4.0 * gLum * (1.0 - gLum));
            float n = (hash21(fragCoord) + hash21(fragCoord + float2(17.0, 31.0)) - 1.0) * 0.018 * gWeight;
            c += float3(n, n * 0.98, n * 1.02);

            return clamp(c, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float4 center = inputShader.eval(fragCoord);

            // Thin ~0.85px vintage optical blur (removes S25 Ultra ISP digital crispness, zero sharpening)
            float r = 0.85;
            float d = 0.65;
            float3 soft = center.rgb * 0.28
                + (inputShader.eval(fragCoord + float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord - float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord + float2(0.0, r)).rgb
                 + inputShader.eval(fragCoord - float2(0.0, r)).rgb) * 0.115
                + (inputShader.eval(fragCoord + float2(d, d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, d)).rgb
                 + inputShader.eval(fragCoord + float2(d, -d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, -d)).rgb) * 0.065;

            // Wider highlight diffusion taps (~3.2px radius)
            float b = 3.2;
            float3 bloomSrc = (
                inputShader.eval(fragCoord + float2(b, b)).rgb +
                inputShader.eval(fragCoord + float2(-b, b)).rgb +
                inputShader.eval(fragCoord + float2(b, -b)).rgb +
                inputShader.eval(fragCoord + float2(-b, -b)).rgb
            ) * 0.25;

            return half4(gradeGrDPositive(soft, bloomSrc, uv, fragCoord), 1.0);
        }
    """.trimIndent()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createRuntimeShader(
        width: Float,
        height: Float,
        evStep: Float,
        flashStrength: Float = 0f
    ): RuntimeShader {
        val shader = RuntimeShader(AGSL_SHADER)
        shader.setFloatUniform("resolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.44f))
        shader.setFloatUniform("flashStrength", flashStrength)
        return shader
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for still photo export and GR D POS video frames:
     * 0.85px isotropic optical blur -> lifted matte curve -> soft highlight diffusion ->
     * sage green +10 deg shift & desaturation -> muted cyan sky -> fine organic grain.
     */
    fun applyFullPipeline(
        src: Bitmap,
        evStep: Float,
        flashStrength: Float,
        colorFlashGel: ColorFlashGel,
        seed: Long
    ): Bitmap {
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)

        // 1. Thin ~0.85px isotropic Gaussian blur (matches AGSL main weights, zero sharpening)
        val softPx = IntArray(w * h)
        for (y in 0 until h) {
            val yM = (y - 1).coerceAtLeast(0)
            val yP = (y + 1).coerceAtMost(h - 1)
            val row = y * w
            val rowM = yM * w
            val rowP = yP * w
            for (x in 0 until w) {
                val xM = (x - 1).coerceAtLeast(0)
                val xP = (x + 1).coerceAtMost(w - 1)

                val c00 = srcPx[row + x]
                val cL = srcPx[row + xM]
                val cR = srcPx[row + xP]
                val cU = srcPx[rowM + x]
                val cD = srcPx[rowP + x]
                val cUL = srcPx[rowM + xM]
                val cUR = srcPx[rowM + xP]
                val cDL = srcPx[rowP + xM]
                val cDR = srcPx[rowP + xP]

                val sr = ((c00 shr 16) and 0xFF) * 0.28f +
                    (((cL shr 16) and 0xFF) + ((cR shr 16) and 0xFF) +
                        ((cU shr 16) and 0xFF) + ((cD shr 16) and 0xFF)) * 0.115f +
                    (((cUL shr 16) and 0xFF) + ((cUR shr 16) and 0xFF) +
                        ((cDL shr 16) and 0xFF) + ((cDR shr 16) and 0xFF)) * 0.065f

                val sg = ((c00 shr 8) and 0xFF) * 0.28f +
                    (((cL shr 8) and 0xFF) + ((cR shr 8) and 0xFF) +
                        ((cU shr 8) and 0xFF) + ((cD shr 8) and 0xFF)) * 0.115f +
                    (((cUL shr 8) and 0xFF) + ((cUR shr 8) and 0xFF) +
                        ((cDL shr 8) and 0xFF) + ((cDR shr 8) and 0xFF)) * 0.065f

                val sb = (c00 and 0xFF) * 0.28f +
                    ((cL and 0xFF) + (cR and 0xFF) + (cU and 0xFF) + (cD and 0xFF)) * 0.115f +
                    ((cUL and 0xFF) + (cUR and 0xFF) + (cDL and 0xFF) + (cDR and 0xFF)) * 0.065f

                softPx[row + x] = (0xFF shl 24) or
                    (sr.toInt().coerceIn(0, 255) shl 16) or
                    (sg.toInt().coerceIn(0, 255) shl 8) or
                    sb.toInt().coerceIn(0, 255)
            }
        }

        // 2. Tone curve LUT + HSL calibration + fine organic grain
        val evMul = 2f.pow(evStep * 0.44f)
        val curvedLut = FloatArray(256)
        for (i in 0..255) {
            val col = (i / 255f * evMul).coerceIn(0f, 1.45f)
            val excess = max(col - SHOULDER_START, 0f)
            val rolled = (col - excess * 0.34f * (excess / (excess + 0.30f))).coerceIn(0f, 1f)
            val linT = ((rolled - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
            val smoothT = rolled * rolled * (3f - 2f * rolled)
            curvedLut[i] = (linT * 0.72f + smoothT * 0.28f).coerceIn(0f, 1f)
        }

        var rngState = (seed xor 0x5DEECE66DL).toInt()
        fun nextUnitFloat(): Float {
            rngState = rngState * 1664525 + 1013904223
            return ((rngState ushr 8) and 0xFFFFFF) / 16777216f
        }

        val gelColor = colorFlashGel.color
        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)

        for (y in 0 until h) {
            val rowOff = y * w
            val uvy = y * invH
            for (x in 0 until w) {
                val idx = rowOff + x
                val px = softPx[idx]

                var r = 0.015f + (0.962f - 0.015f) * curvedLut[(px shr 16) and 0xFF]
                var g = 0.016f + (0.958f - 0.016f) * curvedLut[(px shr 8) and 0xFF]
                var b = 0.018f + (0.946f - 0.018f) * curvedLut[px and 0xFF]

                // Global saturation -14% (0.86)
                val lum0 = 0.299f * r + 0.587f * g + 0.114f * b
                r = (lum0 + (r - lum0) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                g = (lum0 + (g - lum0) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                b = (lum0 + (b - lum0) * GLOBAL_SATURATION).coerceIn(0f, 1f)

                // HSL calibration: sage green +10 deg shift, -25% green / -23% yellow sat, airy cyan sky
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val d = maxC - minC
                if (d > 0.0005f) {
                    var l = 0.5f * (maxC + minC)
                    val denom = if (l > 0.5f) max(2f - maxC - minC, 0.0005f) else max(maxC + minC, 0.0005f)
                    var s = d / denom
                    var hDeg = when {
                        maxC == r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
                        maxC == g -> ((b - r) / d + 2f) * 60f
                        else -> ((r - g) / d + 4f) * 60f
                    }

                    val satMask = smoothstep(0.05f, 0.18f, s)
                    val greenWeight = smoothstep(54f, 82f, hDeg) * (1f - smoothstep(145f, 172f, hDeg)) * satMask
                    val yellowWeight = smoothstep(34f, 52f, hDeg) * (1f - smoothstep(70f, 96f, hDeg)) * satMask
                    val skyWeight = smoothstep(182f, 205f, hDeg) * (1f - smoothstep(232f, 255f, hDeg)) *
                        smoothstep(0.08f, 0.24f, s) * smoothstep(0.26f, 0.48f, l)

                    hDeg = ((hDeg + GREEN_HUE_SHIFT_DEG * greenWeight + SKY_HUE_SHIFT_DEG * skyWeight + 360f) % 360f)
                    val gyDesat = max(GREEN_SAT_REDUCTION * greenWeight, YELLOW_SAT_REDUCTION * yellowWeight)
                    s = (s * (1f - gyDesat) * (1f - SKY_SAT_REDUCTION * skyWeight)).coerceIn(0f, 1f)
                    l = (l + GREEN_LUMA_BOOST * greenWeight * (1f - l * 0.55f) +
                        SKY_LUMA_BOOST * skyWeight * (1f - l * 0.50f)).coerceIn(0f, 1f)

                    val chromaOut = (1f - abs(2f * l - 1f)) * s
                    val h6 = hDeg / 60f
                    val pr = (abs((h6 % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pg = (abs(((h6 + 4f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pb = (abs(((h6 + 2f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    r = (l + chromaOut * (pr - 0.5f)).coerceIn(0f, 1f)
                    g = (l + chromaOut * (pg - 0.5f)).coerceIn(0f, 1f)
                    b = (l + chromaOut * (pb - 0.5f)).coerceIn(0f, 1f)
                }

                // Neutral white balance with soft midtone warmth only (shadows stay neutral matte)
                val mLum = 0.299f * r + 0.587f * g + 0.114f * b
                val dMid = mLum - 0.54f
                val midBell = exp((-(dMid * dMid) / 0.085f).toDouble()).toFloat() * smoothstep(0.16f, 0.34f, mLum)
                r = (r + 0.014f * midBell).coerceIn(0f, 1f)
                g = (g + 0.006f * midBell).coerceIn(0f, 1f)
                b = (b - 0.010f * midBell).coerceIn(0f, 1f)

                // Optional flash & gel
                val uvx = x * invW
                if (flashStrength > 0f || gelColor != null) {
                    val dx = uvx - 0.5f
                    val dy = uvy - 0.5f
                    val fc = exp((-(dx * dx + dy * dy) * 4.2f).toDouble()).toFloat()
                    if (flashStrength > 0f) {
                        val boost = 1f + fc * flashStrength * 0.24f - (1f - fc) * flashStrength * 0.12f
                        r *= boost; g *= boost; b *= boost
                    }
                    if (gelColor != null) {
                        val gm = 0.24f * (0.4f + 0.6f * fc)
                        r = r * (1f - gm) + gelColor.red * gm
                        g = g * (1f - gm) + gelColor.green * gm
                        b = b * (1f - gm) + gelColor.blue * gm
                    }
                }

                // Fine organic film grain
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val gWeight = 0.35f + 0.65f * (4f * gLum * (1f - gLum))
                val n = (nextUnitFloat() + nextUnitFloat() - 1f) * 0.018f * gWeight

                val outR = ((r + n).coerceIn(0f, 1f) * 255f).toInt()
                val outG = ((g + n * 0.98f).coerceIn(0f, 1f) * 255f).toInt()
                val outB = ((b + n * 1.02f).coerceIn(0f, 1f) * 255f).toInt()
                softPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        graded.setPixels(softPx, 0, w, 0, 0, w, h)

        // 3. Soft creamy highlight diffusion (~0.10f blend on highlight areas, no sharpening)
        val tinyW = (w / 6).coerceIn(64, 180)
        val tinyH = ((tinyW.toFloat() / w) * h).toInt().coerceIn(64, 240)
        val tiny = Bitmap.createScaledBitmap(graded, tinyW, tinyH, true)
        val glowPx = IntArray(tinyW * tinyH)
        tiny.getPixels(glowPx, 0, tinyW, 0, 0, tinyW, tinyH)
        tiny.recycle()
        for (i in glowPx.indices) {
            val c = glowPx[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            if (lum > 0.66f) {
                val wHighlight = smoothstep(0.66f, 0.94f, lum)
                val or = (r * wHighlight).toInt().coerceIn(0, 255)
                val og = (g * 0.988f * wHighlight).toInt().coerceIn(0, 255)
                val ob = (b * 0.960f * wHighlight).toInt().coerceIn(0, 255)
                glowPx[i] = (0xFF shl 24) or (or shl 16) or (og shl 8) or ob
            } else {
                glowPx[i] = 0xFF shl 24
            }
        }
        val glowSmall = Bitmap.createBitmap(tinyW, tinyH, Bitmap.Config.ARGB_8888)
        glowSmall.setPixels(glowPx, 0, tinyW, 0, 0, tinyW, tinyH)
        val glowFull = Bitmap.createScaledBitmap(glowSmall, w, h, true)
        glowSmall.recycle()

        val canvas = Canvas(graded)
        canvas.drawBitmap(
            glowFull,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                alpha = (HIGHLIGHT_DIFFUSION_BLEND * 255f).toInt().coerceIn(16, 42)
            }
        )
        glowFull.recycle()

        return graded
    }
}
