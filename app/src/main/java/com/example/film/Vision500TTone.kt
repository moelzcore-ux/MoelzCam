package com.example.film

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.model.ColorFlashGel
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Single source of truth for Camera "120 M7" (Mamiya 7 II — Dreamy Kodak Vision3 500T 3200K).
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and high-res exported photos match seamlessly.
 *
 * Strictly grades ONLY the inner photo frame; the black 120 negative border and crisp
 * "KODAK VISION3 500T" edge markings are composited afterward on a fresh Canvas in FilmPipelineEngine.
 */
object Vision500TTone {
    // 1. Dreamy Optical Softness (Dual-pass Gaussian diffusion; zero sharpening/unsharp mask)
    const val BLUR_RADIUS_PX = 2.10f           // target 1.8px - 2.4px (scaled proportionally to output)
    const val BLUR_DIFFUSION_MULTIPLIER = 1.95f // wide lens-diffusion radius multiplier for dreamy mist
    const val BLUR_DIFFUSION_WEIGHT = 0.34f    // blend of wide diffusion pass inside blur composite
    const val BLUR_MIX = 0.65f                 // 60% - 70% blend with original pixels

    // 2. Dreamy Bloom & Halation (Warm Red-Orange / Amber Glow on Embers, Streetlights, Reflections)
    const val HALATION_THRESHOLD_LOW = 0.55f   // smoothstep knee start
    const val HALATION_THRESHOLD_HIGH = 0.90f  // smoothstep knee end
    const val HALATION_INTENSITY = 0.27f       // 0.24f - 0.30f dreamy Vision3 500T halation
    const val HALATION_R = 1.00f
    const val HALATION_G = 0.48f
    const val HALATION_B = 0.16f

    // 3. Tone Curve & Hazy Lifted Blacks (Photo area only — never touches solid #0A0A0B 120 border)
    const val CONTRAST = 1.04f
    const val BLACK_LIFT = 0.052f              // 0.045f - 0.06f hazy matte filmic blacks
    const val BLACK_FLOOR_CLAMP = 0.020f       // keeps deep shadows hazy teal without red clipping
    const val SHOULDER_START = 0.70f           // creamy highlight roll-off so embers glow, not clip
    const val WHITE_R = 0.985f
    const val WHITE_G = 0.966f
    const val WHITE_B = 0.938f

    // 4. Strong Cool Cyan-Green / Teal Split Toning (3200K Tungsten in shadows & low-midtones)
    const val SHADOW_FALLOFF_LOW = 0.08f
    const val SHADOW_FALLOFF_HIGH = 0.58f      // expanded falloff smoothstep(0.58, 0.08, lum)
    const val SHADOW_RED_SHIFT = -0.045f       // r -= 0.045f * shadowMask
    const val SHADOW_GREEN_SHIFT = 0.032f      // g += 0.032f * shadowMask
    const val SHADOW_BLUE_SHIFT = 0.058f       // b += 0.058f * shadowMask

    // 5. Subtle Cool Neutral Dark Background Tint & Warm Tungsten Highlight Preservation
    const val NEUTRAL_COOL_R = -0.008f
    const val NEUTRAL_COOL_G = 0.005f
    const val NEUTRAL_COOL_B = 0.012f
    const val WARM_HIGH_R = 0.022f
    const val WARM_HIGH_G = 0.008f
    const val WARM_HIGH_B = -0.012f

    // 6. Monochrome Analog Film Grain (Applied LAST after blur & bloom; ISO 500 organic texture)
    const val GRAIN_AMOUNT = 0.070f            // 0.06f - 0.08f monochrome luminance grain

    // 7. Subtle Medium-Format Optical Vignette (inside photo area only)
    const val VIGNETTE_STRENGTH = 0.22f

    /**
     * Adreno-safe AGSL shader (zero `pow()`, strictly ascending `smoothstep` edges, bounded
     * polynomial hash) implementing dreamy Kodak Vision3 500T 3200K grading for live PreviewView.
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

        float3 softKneeHighlight(float3 col) {
            float lum = dot(col, float3(0.299, 0.587, 0.114));
            if (lum > 0.70) {
                float excess = lum - 0.70;
                float knee = 0.70 + 0.285 * (1.0 - exp(-excess * 3.55));
                col = col * (knee / max(lum, 0.0001));
            }
            return clamp(col, 0.0, 1.0);
        }

        float3 sampleNineTapBlur(float2 fragCoord, float r) {
            float d = r * 0.7071;
            return inputShader.eval(fragCoord).rgb * 0.24
                + (inputShader.eval(fragCoord + float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord - float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord + float2(0.0, r)).rgb
                 + inputShader.eval(fragCoord - float2(0.0, r)).rgb) * 0.12
                + (inputShader.eval(fragCoord + float2(d, d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, d)).rgb
                 + inputShader.eval(fragCoord + float2(d, -d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, -d)).rgb) * 0.07;
        }

        float3 extractEmberMask(float3 rgb) {
            float lum = dot(clamp(rgb * evMul, 0.0, 1.35), float3(0.299, 0.587, 0.114));
            float w = smoothstep(0.55, 0.90, lum);
            float softPower = w * (0.65 + 0.35 * w);
            return float3(1.0, 0.48, 0.16) * softPower;
        }

        float3 sampleWideHalation(float2 fragCoord, float scale) {
            float r1 = 4.2 * scale;
            float d1 = r1 * 0.7071;
            float r2 = 9.2 * scale;
            float d2 = r2 * 0.7071;
            float r3 = 14.5 * scale;
            float d3 = r3 * 0.7071;

            float3 sum = extractEmberMask(inputShader.eval(fragCoord).rgb) * 0.12;
            sum += (
                extractEmberMask(inputShader.eval(fragCoord + float2(r1, 0.0)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord - float2(r1, 0.0)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(0.0, r1)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord - float2(0.0, r1)).rgb)
            ) * 0.065;
            sum += (
                extractEmberMask(inputShader.eval(fragCoord + float2(d1, d1)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(-d1, d1)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(d1, -d1)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(-d1, -d1)).rgb)
            ) * 0.05;
            sum += (
                extractEmberMask(inputShader.eval(fragCoord + float2(r2, 0.0)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord - float2(r2, 0.0)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(0.0, r2)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord - float2(0.0, r2)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(d2, d2)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(-d2, d2)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(d2, -d2)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(-d2, -d2)).rgb)
            ) * 0.032;
            sum += (
                extractEmberMask(inputShader.eval(fragCoord + float2(r3, 0.0)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord - float2(r3, 0.0)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(0.0, r3)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord - float2(0.0, r3)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(d3, d3)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(-d3, d3)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(d3, -d3)).rgb) +
                extractEmberMask(inputShader.eval(fragCoord + float2(-d3, -d3)).rgb)
            ) * 0.020;
            return clamp(sum, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float resScale = clamp(max(safeRes.x, safeRes.y) / 1080.0, 0.85, 2.20);

            // 1. Dual-pass dreamy optical softness (radius 1.8px - 2.4px + wide diffusion, 65% mix)
            float rTight = 2.10 * resScale;
            float rWide = rTight * 1.95;
            float3 center = inputShader.eval(fragCoord).rgb;
            float3 tightBlur = sampleNineTapBlur(fragCoord, rTight);
            float3 wideBlur = sampleNineTapBlur(fragCoord, rWide);
            float3 dreamyBlur = mix(tightBlur, wideBlur, 0.34);
            float3 col = mix(center, dreamyBlur, 0.65);

            // 2. Exposure + creamy highlight shoulder roll-off (> 0.70)
            col = softKneeHighlight(clamp(col * evMul, 0.0, 1.45));

            // 3. Soft cinematic S-curve + hazy matte lifted blacks (0.052) inside photo area only
            float3 sCurve = col * col * (3.0 - 2.0 * col);
            float3 lin = clamp((col - 0.5) * 1.04 + 0.5, 0.0, 1.0);
            float3 curved = mix(lin, sCurve, 0.38);
            float3 c = mix(float3(0.052, 0.052, 0.052), float3(0.985, 0.966, 0.938), curved);

            // 4. Stronger cool cyan-green / teal shift in shadows & low-midtones (lum < 0.58)
            //    Uses (1.0 - smoothstep(0.08, 0.58, lum)) for strict Adreno compatibility.
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.08, 0.58, lum);
            c.r -= 0.045 * shadowMask;
            c.g += 0.032 * shadowMask;
            c.b += 0.058 * shadowMask;

            // Very delicate cool tint on low-saturation dark neutral backgrounds
            float chroma = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));
            float neutralDarkMask = (1.0 - smoothstep(0.10, 0.30, chroma))
                * (1.0 - smoothstep(0.18, 0.52, lum));
            c += float3(-0.008, 0.005, 0.012) * neutralDarkMask;
            c = clamp(c, float3(0.020, 0.020, 0.020), float3(1.0, 1.0, 1.0));

            // 5. Keep warm highlights, embers, skin tones, and food vibrant and glowing
            float warmMask = smoothstep(0.52, 0.86, lum);
            c = clamp(c + float3(0.022, 0.008, -0.012) * warmMask, 0.0, 1.0);

            float lumSat = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(mix(float3(lumSat), c, 1.08), 0.0, 1.0);
            if (c.r > c.g + 0.05 && c.r > c.b + 0.07 && lumSat > 0.24) {
                float dom = (c.r - max(c.g, c.b)) * 0.13;
                c.r = min(1.0, c.r + dom);
                c.g = max(0.0, c.g - dom * 0.14);
            }

            // 6. Dreamy wide red-orange/amber halation & bloom (smoothstep 0.55..0.90, 0.27)
            float3 glow = sampleWideHalation(fragCoord, resScale) * 0.27;
            c = 1.0 - (1.0 - c) * (1.0 - glow);

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 3.8);
                c *= (1.0 + fCenter * flashStrength * 0.26 - (1.0 - fCenter) * flashStrength * 0.12);
            }

            // 7. Subtle optical vignette inside photo frame (never touches solid black 120 border)
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.45, 0.96, length(vd)) * 0.22;
            c = mix(c, float3(0.030, 0.042, 0.048), vig);

            // 8. Soft organic monochrome analog film grain AFTER blur & bloom (0.070)
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float hiFade = 1.0 - smoothstep(0.58, 0.96, gLum);
            float midPeak = 4.0 * gLum * (1.0 - gLum);
            float grainWeight = hiFade * (0.72 + 0.28 * midPeak);
            float n = (hash21(fragCoord) + hash21(fragCoord + float2(17.0, 41.0)) - 1.0) * 0.070 * grainWeight;
            c = clamp(c + float3(n), 0.0, 1.0);

            return half4(c, 1.0);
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
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.48f))
        shader.setFloatUniform("flashStrength", flashStrength)
        return shader
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun sampleBilinearRgb(
        src: IntArray,
        w: Int,
        h: Int,
        fx: Float,
        fy: Float,
        outRgb: FloatArray
    ) {
        val cx = fx.coerceIn(0f, (w - 1).toFloat())
        val cy = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val tx = cx - x0
        val ty = cy - y0
        val itx = 1f - tx
        val ity = 1f - ty

        val row0 = y0 * w
        val row1 = y1 * w
        val c00 = src[row0 + x0]
        val c10 = src[row0 + x1]
        val c01 = src[row1 + x0]
        val c11 = src[row1 + x1]

        val w00 = itx * ity
        val w10 = tx * ity
        val w01 = itx * ty
        val w11 = tx * ty

        outRgb[0] = ((c00 shr 16) and 0xFF) * w00 +
            ((c10 shr 16) and 0xFF) * w10 +
            ((c01 shr 16) and 0xFF) * w01 +
            ((c11 shr 16) and 0xFF) * w11
        outRgb[1] = ((c00 shr 8) and 0xFF) * w00 +
            ((c10 shr 8) and 0xFF) * w10 +
            ((c01 shr 8) and 0xFF) * w01 +
            ((c11 shr 8) and 0xFF) * w11
        outRgb[2] = (c00 and 0xFF) * w00 +
            (c10 and 0xFF) * w10 +
            (c01 and 0xFF) * w01 +
            (c11 and 0xFF) * w11
    }

    private fun accumulateNineTapBlur(
        srcPx: IntArray,
        w: Int,
        h: Int,
        fx: Float,
        fy: Float,
        radius: Float,
        origR: Float,
        origG: Float,
        origB: Float,
        tmp: FloatArray,
        outBlur: FloatArray
    ) {
        val d = radius * 0.7071f
        var br = origR * 0.24f
        var bg = origG * 0.24f
        var bb = origB * 0.24f

        sampleBilinearRgb(srcPx, w, h, fx + radius, fy, tmp)
        br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
        sampleBilinearRgb(srcPx, w, h, fx - radius, fy, tmp)
        br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
        sampleBilinearRgb(srcPx, w, h, fx, fy + radius, tmp)
        br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
        sampleBilinearRgb(srcPx, w, h, fx, fy - radius, tmp)
        br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f

        sampleBilinearRgb(srcPx, w, h, fx + d, fy + d, tmp)
        br += tmp[0] * 0.07f; bg += tmp[1] * 0.07f; bb += tmp[2] * 0.07f
        sampleBilinearRgb(srcPx, w, h, fx - d, fy + d, tmp)
        br += tmp[0] * 0.07f; bg += tmp[1] * 0.07f; bb += tmp[2] * 0.07f
        sampleBilinearRgb(srcPx, w, h, fx + d, fy - d, tmp)
        br += tmp[0] * 0.07f; bg += tmp[1] * 0.07f; bb += tmp[2] * 0.07f
        sampleBilinearRgb(srcPx, w, h, fx - d, fy - d, tmp)
        br += tmp[0] * 0.07f; bg += tmp[1] * 0.07f; bb += tmp[2] * 0.07f

        outBlur[0] = br
        outBlur[1] = bg
        outBlur[2] = bb
    }

    /**
     * Builds a wide dreamy red-orange/amber halation bloom buffer extracted from
     * `smoothstep(0.55, 0.90, lum)` and blurred with 3 separable 5-tap box passes.
     */
    private fun buildWideHalationBuffer(
        srcPx: IntArray,
        w: Int,
        h: Int,
        evMul: Float
    ): FloatArray {
        val hw = (w / 8).coerceIn(64, 180)
        val hh = ((hw.toFloat() / w.coerceAtLeast(1)) * h).roundToInt().coerceIn(64, 220)
        val bufR = FloatArray(hw * hh)
        val bufG = FloatArray(hw * hh)
        val bufB = FloatArray(hw * hh)

        for (hy in 0 until hh) {
            val sy = ((hy + 0.5f) * h / hh).toInt().coerceIn(0, h - 1)
            val srcRow = sy * w
            val dstRow = hy * hw
            for (hx in 0 until hw) {
                val sx = ((hx + 0.5f) * w / hw).toInt().coerceIn(0, w - 1)
                val px = srcPx[srcRow + sx]
                val r = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.35f)
                val g = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.35f)
                val b = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.35f)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val m = smoothstep(HALATION_THRESHOLD_LOW, HALATION_THRESHOLD_HIGH, lum)
                val softPower = m * (0.65f + 0.35f * m)
                val idx = dstRow + hx
                bufR[idx] = HALATION_R * softPower
                bufG[idx] = HALATION_G * softPower
                bufB[idx] = HALATION_B * softPower
            }
        }

        val tmpR = FloatArray(hw * hh)
        val tmpG = FloatArray(hw * hh)
        val tmpB = FloatArray(hw * hh)
        repeat(3) {
            for (y in 0 until hh) {
                val row = y * hw
                for (x in 0 until hw) {
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    for (dx in -2..2) {
                        val sx = (x + dx).coerceIn(0, hw - 1)
                        val i = row + sx
                        sr += bufR[i]
                        sg += bufG[i]
                        sb += bufB[i]
                    }
                    val o = row + x
                    tmpR[o] = sr * 0.2f
                    tmpG[o] = sg * 0.2f
                    tmpB[o] = sb * 0.2f
                }
            }
            for (y in 0 until hh) {
                val row = y * hw
                for (x in 0 until hw) {
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    for (dy in -2..2) {
                        val sy = (y + dy).coerceIn(0, hh - 1)
                        val i = sy * hw + x
                        sr += tmpR[i]
                        sg += tmpG[i]
                        sb += tmpB[i]
                    }
                    val o = row + x
                    bufR[o] = sr * 0.2f
                    bufG[o] = sg * 0.2f
                    bufB[o] = sb * 0.2f
                }
            }
        }

        val out = FloatArray(w * h * 3)
        val sxScale = (hw - 1).coerceAtLeast(1).toFloat() / (w - 1).coerceAtLeast(1).toFloat()
        val syScale = (hh - 1).coerceAtLeast(1).toFloat() / (h - 1).coerceAtLeast(1).toFloat()
        for (y in 0 until h) {
            val fy = y * syScale
            val y0 = fy.toInt().coerceIn(0, hh - 1)
            val y1 = (y0 + 1).coerceAtMost(hh - 1)
            val ty = fy - y0
            val ity = 1f - ty
            val r0 = y0 * hw
            val r1 = y1 * hw
            val dstRow = y * w * 3
            for (x in 0 until w) {
                val fx = x * sxScale
                val x0 = fx.toInt().coerceIn(0, hw - 1)
                val x1 = (x0 + 1).coerceAtMost(hw - 1)
                val tx = fx - x0
                val itx = 1f - tx

                val w00 = itx * ity
                val w10 = tx * ity
                val w01 = itx * ty
                val w11 = tx * ty

                val i00 = r0 + x0
                val i10 = r0 + x1
                val i01 = r1 + x0
                val i11 = r1 + x1
                val outIdx = dstRow + x * 3
                out[outIdx] = (bufR[i00] * w00 + bufR[i10] * w10 + bufR[i01] * w01 + bufR[i11] * w11)
                    .coerceIn(0f, 1f)
                out[outIdx + 1] = (bufG[i00] * w00 + bufG[i10] * w10 + bufG[i01] * w01 + bufG[i11] * w11)
                    .coerceIn(0f, 1f)
                out[outIdx + 2] = (bufB[i00] * w00 + bufB[i10] * w10 + bufB[i01] * w01 + bufB[i11] * w11)
                    .coerceIn(0f, 1f)
            }
        }
        return out
    }

    /**
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "120 M7" still photo export:
     * dual-pass dreamy optical softness (radius 2.1px scaled proportionally + wide diffusion, 65%
     * blend, zero sharpening) -> highlight shoulder (>0.70) -> hazy lifted blacks (0.052) ->
     * strong cool cyan-teal shift in shadows & low-midtones (lum < 0.58) -> neutral dark cool
     * whisper -> warm tungsten highlight preservation -> wide dreamy red-orange/amber halation
     * (0.27) -> subtle vignette -> soft monochrome ISO 500 analog grain (0.070) LAST.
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

        val evMul = 2f.pow(evStep * 0.48f)

        // 1. Dual-pass dreamy optical softness (scales proportionally with S25 Ultra export resolution)
        val resScale = (max(w, h).toFloat() / 1080f).coerceIn(0.85f, 2.20f)
        val rTight = BLUR_RADIUS_PX * resScale
        val rWide = rTight * BLUR_DIFFUSION_MULTIPLIER
        val invMix = 1f - BLUR_MIX
        val invDiff = 1f - BLUR_DIFFUSION_WEIGHT

        val softenedPx = IntArray(w * h)
        val tmp = FloatArray(3)
        val tight = FloatArray(3)
        val wide = FloatArray(3)
        for (y in 0 until h) {
            val row = y * w
            val fy = y.toFloat()
            for (x in 0 until w) {
                val fx = x.toFloat()
                val c00 = srcPx[row + x]
                val origR = ((c00 shr 16) and 0xFF).toFloat()
                val origG = ((c00 shr 8) and 0xFF).toFloat()
                val origB = (c00 and 0xFF).toFloat()

                accumulateNineTapBlur(srcPx, w, h, fx, fy, rTight, origR, origG, origB, tmp, tight)
                accumulateNineTapBlur(srcPx, w, h, fx, fy, rWide, origR, origG, origB, tmp, wide)

                val dreamyR = tight[0] * invDiff + wide[0] * BLUR_DIFFUSION_WEIGHT
                val dreamyG = tight[1] * invDiff + wide[1] * BLUR_DIFFUSION_WEIGHT
                val dreamyB = tight[2] * invDiff + wide[2] * BLUR_DIFFUSION_WEIGHT

                val sr = (origR * invMix + dreamyR * BLUR_MIX).toInt().coerceIn(0, 255)
                val sg = (origG * invMix + dreamyG * BLUR_MIX).toInt().coerceIn(0, 255)
                val sb = (origB * invMix + dreamyB * BLUR_MIX).toInt().coerceIn(0, 255)
                softenedPx[row + x] = (0xFF shl 24) or (sr shl 16) or (sg shl 8) or sb
            }
        }

        // 2. Wide dreamy red-orange/amber halation bloom buffer (smoothstep 0.55..0.90)
        val halationRgb = buildWideHalationBuffer(softenedPx, w, h, evMul)

        // 3. Tone curve + lifted blacks + teal shadow shift + warm highlights + bloom + vignette + grain
        var rngState = (seed xor 0x5007CAFE.toLong()).toInt()
        fun nextUnitFloat(): Float {
            rngState = rngState * 1664525 + 1013904223
            return ((rngState ushr 8) and 0xFFFFFF) / 16777216f
        }

        val gelColor = colorFlashGel.color
        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)
        val outPx = IntArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            val uvy = y * invH
            val dy = uvy - 0.5f
            for (x in 0 until w) {
                val idx = row + x
                val px = softenedPx[idx]

                // Exposure + creamy highlight shoulder roll-off (> 0.70)
                var r0 = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var g0 = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var b0 = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val inLum = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                if (inLum > SHOULDER_START) {
                    val excess = inLum - SHOULDER_START
                    val knee = SHOULDER_START + 0.285f * (1f - exp((-excess * 3.55f).toDouble()).toFloat())
                    val ratio = knee / max(inLum, 0.0001f)
                    r0 *= ratio
                    g0 *= ratio
                    b0 *= ratio
                }
                r0 = r0.coerceIn(0f, 1f)
                g0 = g0.coerceIn(0f, 1f)
                b0 = b0.coerceIn(0f, 1f)

                // Soft cinematic S-curve + hazy matte lifted blacks (0.052) inside photo area only
                val sr0 = r0 * r0 * (3f - 2f * r0)
                val sg0 = g0 * g0 * (3f - 2f * g0)
                val sb0 = b0 * b0 * (3f - 2f * b0)
                val lr0 = ((r0 - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val lg0 = ((g0 - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val lb0 = ((b0 - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cr = lr0 + (sr0 - lr0) * 0.38f
                val cg = lg0 + (sg0 - lg0) * 0.38f
                val cb = lb0 + (sb0 - lb0) * 0.38f

                var r = BLACK_LIFT + (WHITE_R - BLACK_LIFT) * cr
                var g = BLACK_LIFT + (WHITE_G - BLACK_LIFT) * cg
                var b = BLACK_LIFT + (WHITE_B - BLACK_LIFT) * cb

                // Stronger cool cyan-green / teal split tone in shadows & low-midtones (lum < 0.58)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(SHADOW_FALLOFF_LOW, SHADOW_FALLOFF_HIGH, lum)
                r += SHADOW_RED_SHIFT * shadowMask
                g += SHADOW_GREEN_SHIFT * shadowMask
                b += SHADOW_BLUE_SHIFT * shadowMask

                // Subtle cool whisper on low-saturation dark neutral backgrounds
                val chroma = max(r, max(g, b)) - min(r, min(g, b))
                val neutralDarkMask = (1f - smoothstep(0.10f, 0.30f, chroma)) *
                    (1f - smoothstep(0.18f, 0.52f, lum))
                r = (r + NEUTRAL_COOL_R * neutralDarkMask).coerceIn(BLACK_FLOOR_CLAMP, 1f)
                g = (g + NEUTRAL_COOL_G * neutralDarkMask).coerceIn(BLACK_FLOOR_CLAMP, 1f)
                b = (b + NEUTRAL_COOL_B * neutralDarkMask).coerceIn(BLACK_FLOOR_CLAMP, 1f)

                // Keep warm tungsten highlights, embers, skin tones, and food vibrant
                val warmMask = smoothstep(0.52f, 0.86f, lum)
                r = (r + WARM_HIGH_R * warmMask).coerceIn(0f, 1f)
                g = (g + WARM_HIGH_G * warmMask).coerceIn(0f, 1f)
                b = (b + WARM_HIGH_B * warmMask).coerceIn(0f, 1f)

                val lumSat = 0.299f * r + 0.587f * g + 0.114f * b
                r = (lumSat + (r - lumSat) * 1.08f).coerceIn(0f, 1f)
                g = (lumSat + (g - lumSat) * 1.08f).coerceIn(0f, 1f)
                b = (lumSat + (b - lumSat) * 1.08f).coerceIn(0f, 1f)
                if (r > g + 0.05f && r > b + 0.07f && lumSat > 0.24f) {
                    val dom = (r - max(g, b)) * 0.13f
                    r = min(1f, r + dom)
                    g = max(0f, g - dom * 0.14f)
                }

                // Dreamy wide red-orange/amber halation bloom screen blend (0.27)
                val hIdx = idx * 3
                val glowR = halationRgb[hIdx] * HALATION_INTENSITY
                val glowG = halationRgb[hIdx + 1] * HALATION_INTENSITY
                val glowB = halationRgb[hIdx + 2] * HALATION_INTENSITY
                r = 1f - (1f - r) * (1f - glowR)
                g = 1f - (1f - g) * (1f - glowG)
                b = 1f - (1f - b) * (1f - glowB)

                // Optional flash falloff & gel
                val uvx = x * invW
                val dx = uvx - 0.5f
                if (flashStrength > 0f || gelColor != null) {
                    val fc = exp((-(dx * dx + dy * dy) * 3.8f).toDouble()).toFloat()
                    if (flashStrength > 0f) {
                        val boost = 1f + fc * flashStrength * 0.26f - (1f - fc) * flashStrength * 0.12f
                        r *= boost; g *= boost; b *= boost
                    }
                    if (gelColor != null) {
                        val gm = 0.24f * (0.4f + 0.6f * fc)
                        r = r * (1f - gm) + gelColor.red * gm
                        g = g * (1f - gm) + gelColor.green * gm
                        b = b * (1f - gm) + gelColor.blue * gm
                    }
                }

                // Subtle medium-format optical vignette inside photo frame only
                val vig = smoothstep(0.45f, 0.96f, hypot(dx, dy)) * VIGNETTE_STRENGTH
                r += (0.030f - r) * vig
                g += (0.042f - g) * vig
                b += (0.048f - b) * vig

                // Soft organic monochrome ISO 500 analog film grain AFTER blur & bloom (0.070)
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val hiFade = 1f - smoothstep(0.58f, 0.96f, gLum)
                val midPeak = 4f * gLum * (1f - gLum)
                val grainWeight = hiFade * (0.72f + 0.28f * midPeak)
                val n = (nextUnitFloat() + nextUnitFloat() - 1f) * GRAIN_AMOUNT * grainWeight

                val outR = ((r + n).coerceIn(0f, 1f) * 255f).toInt()
                val outG = ((g + n).coerceIn(0f, 1f) * 255f).toInt()
                val outB = ((b + n).coerceIn(0f, 1f) * 255f).toInt()
                outPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        graded.setPixels(outPx, 0, w, 0, 0, w, h)
        return graded
    }
}
