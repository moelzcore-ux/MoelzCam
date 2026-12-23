package com.example.film

import android.graphics.Bitmap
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
 * Single source of truth for Camera "67" (Classic 6x7 Medium Format) — Portra 400 Daylight.
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and exported photos match seamlessly.
 */
object Portra67Tone {
    // 1. Tone Curve & Exposure (Low-Medium Contrast, Matte Charcoal Blacks, Creamy Highlights)
    const val CONTRAST = 0.90f                  // low-medium contrast (0.88f - 0.92f)
    const val BLACK_LIFT = 0.052f               // matte/charcoal lifted black floor (0.045f - 0.06f)
    const val GAMMA_MIDTONE_LIFT = 0.96f        // subtle midtone lift (~0.96f)
    const val SHOULDER_START = 0.72f            // creamy soft compression above luminance 0.72
    const val HIGHLIGHT_KNEE_RANGE = 0.252f     // converges softly toward ~0.972
    const val HIGHLIGHT_ROLLOFF = 0.24f
    const val WHITE_POINT = 0.968f              // warm-soft white point (0.96f - 0.98f)
    const val WHITE_R = 0.976f
    const val WHITE_G = 0.968f
    const val WHITE_B = 0.952f

    // 2. Selective Color / HSL (Signature Medium Format Portra 400 Daylight)
    const val RED_ORANGE_SAT_BOOST = 0.10f      // +8% to +12% punchy terracotta / red-orange
    const val SKIN_LUMA_BOOST = 0.014f          // creamy peach/ivory skin highlight lift
    const val SKIN_GREEN_SUPPRESS = 0.008f      // tame yellow/green cast on skin tones
    const val SKY_HUE_SHIFT_DEG = -7.0f         // shift blue slightly toward soft pastel cyan
    const val SKY_SAT_REDUCTION = 0.19f         // -16% to -22% dusty blue sky
    const val SKY_LUMA_BOOST = 0.026f           // airy sky lift
    const val GREEN_SAT_REDUCTION = 0.18f       // -18% foliage saturation
    const val GREEN_HUE_SHIFT_OLIVE = 7.0f      // shift digital yellow-green toward olive/forest
    const val GREEN_CYAN_SHIFT_OLIVE = -8.0f    // pull cyan-green foliage back to olive/forest
    const val GREEN_LUMA_TRIM = -0.012f         // subtle depth for rich forest foliage

    // 3. Medium Format Micro-Softness, Ultra-Fine Grain & Minimal Vignette
    const val BLUR_RADIUS_PX = 0.62f            // very light organic micro-softness (no blur)
    const val BLUR_MIX = 0.18f                  // 18% blend to remove S25 Ultra oversharpening
    const val GRAIN_AMOUNT = 0.034f             // ultra-fine analog luminance grain (0.028f - 0.04f)
    const val VIGNETTE_STRENGTH = 0.08f         // minimal falloff (0.06f - 0.10f)

    // 4. Clean 6x7 Flat Scan Frame Ratios (relative to image width)
    const val INNER_BORDER_RATIO = 0.015f       // ~1.2% - 1.8% thin matte black inner border
    const val OUTER_MARGIN_RATIO = 0.020f       // ~2.0% clean white outer margin

    /**
     * Adreno-safe AGSL shader (zero `pow()`, bounded polynomial hash, smooth soft-knee shoulder)
     * implementing Portra 400 Daylight medium format grading for live camera preview on API 33+.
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

        float3 softKneeCompress(float3 col) {
            float inLum = dot(col, float3(0.299, 0.587, 0.114));
            if (inLum > 0.72) {
                float h = inLum - 0.72;
                float kneeLum = 0.72 + 0.252 * (1.0 - exp(-h * 3.96));
                col = col * (kneeLum / max(inLum, 0.0001));
            }
            return clamp(col, 0.0, 1.0);
        }

        float3 gammaLift096(float3 x) {
            float3 safeX = max(x, float3(0.0001));
            return clamp(exp(log(safeX) * 0.96), 0.0, 1.0);
        }

        float3 gradePortra67(float3 src, float2 uv, float2 fragCoord) {
            // 1. Exposure + creamy highlight roll-off above luminance 0.72
            float3 col = softKneeCompress(clamp(src * evMul, 0.0, 1.45));

            // 2. Subtle midtone lift (gamma ~0.96) + lifted matte charcoal blacks (0.052)
            //    + warm-soft white point (0.976, 0.968, 0.952) -> effective low-medium contrast (~0.90)
            float3 liftedMid = gammaLift096(col);
            float3 softS = liftedMid * liftedMid * (3.0 - 2.0 * liftedMid);
            float3 curved = mix(liftedMid, softS, 0.08);
            float3 c = mix(float3(0.052, 0.052, 0.052), float3(0.976, 0.968, 0.952), curved);
            c = clamp((c - 0.5) * 0.985 + 0.5, 0.0, 1.0);
            c = max(c, float3(0.050, 0.050, 0.049));

            // 3. Selective Color / HSL (signature Portra 400 Daylight)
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

                // Wrapped angular weight for Red / Orange / Terracotta (346..40 deg)
                float distRedWrap = min(abs(h - 12.0), 360.0 - abs(h - 12.0));
                float redOrangeMask = (1.0 - smoothstep(18.0, 36.0, distRedWrap))
                    * smoothstep(0.09, 0.28, s)
                    * smoothstep(0.10, 0.30, l)
                    * (1.0 - smoothstep(0.84, 0.96, l));

                // Skin tone mask (natural peach/ivory: hue 12..44, gentle chroma, mid-high luma)
                float skinMask = smoothstep(10.0, 19.0, h)
                    * (1.0 - smoothstep(34.0, 46.0, h))
                    * smoothstep(0.10, 0.22, s)
                    * (1.0 - smoothstep(0.56, 0.72, s))
                    * smoothstep(0.28, 0.44, l)
                    * (1.0 - smoothstep(0.86, 0.96, l));

                // Blue / Cyan sky & water mask (hue 180..258)
                float skyMask = smoothstep(178.0, 200.0, h)
                    * (1.0 - smoothstep(236.0, 258.0, h))
                    * smoothstep(0.06, 0.20, s)
                    * smoothstep(0.18, 0.40, l);

                // Green foliage mask split into yellowish-green (52..105) & cyan-green (132..172)
                float yellowGreenMask = smoothstep(50.0, 68.0, h)
                    * (1.0 - smoothstep(98.0, 118.0, h))
                    * smoothstep(0.06, 0.20, s);
                float deepGreenMask = smoothstep(90.0, 112.0, h)
                    * (1.0 - smoothstep(148.0, 174.0, h))
                    * smoothstep(0.06, 0.20, s);
                float cyanGreenMask = smoothstep(130.0, 148.0, h)
                    * (1.0 - smoothstep(166.0, 182.0, h))
                    * smoothstep(0.06, 0.20, s);
                float foliageMask = clamp(max(yellowGreenMask, deepGreenMask), 0.0, 1.0);

                // Hue shifts: sky -> pastel cyan, foliage -> rich olive/forest, skin -> clean peach
                float hDelta = -7.0 * skyMask
                    + 7.0 * yellowGreenMask
                    - 8.0 * cyanGreenMask
                    - 2.0 * skinMask;
                h = mod(h + hDelta + 360.0, 360.0);

                // Saturation tuning: rich red/orange (+10%), dusty sky (-19%), olive foliage (-18%)
                // Guard skin tones from oversaturating when overlapping warm red/orange hues.
                float warmBoost = 1.0 + 0.10 * redOrangeMask * (1.0 - skinMask * 0.65);
                s = clamp(
                    s * warmBoost * (1.0 - 0.19 * skyMask) * (1.0 - 0.18 * foliageMask),
                    0.0,
                    1.0
                );

                // Luminance tuning: airy sky (+0.026), creamy skin (+0.014), richer olive foliage (-0.012)
                l = clamp(
                    l + 0.026 * skyMask * (1.0 - l * 0.35)
                      + 0.014 * skinMask * (1.0 - l * 0.45)
                      - 0.012 * foliageMask * smoothstep(0.18, 0.55, l),
                    0.0,
                    1.0
                );

                float chromaOut = (1.0 - abs(2.0 * l - 1.0)) * s;
                float3 rgbPrime = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                c = clamp(float3(l) + chromaOut * (rgbPrime - 0.5), 0.0, 1.0);

                // Clean ivory/peach skin balance (remove subtle yellow-green digital cast)
                if (skinMask > 0.001) {
                    c = clamp(c + float3(0.006, -0.008, 0.004) * skinMask, 0.0, 1.0);
                }
            }

            // 4. Warm-neutral balance for beige, sand, wood, and concrete midtones
            float mLum = dot(c, float3(0.299, 0.587, 0.114));
            float dMid = mLum - 0.50;
            float midBell = exp(-(dMid * dMid) / 0.10) * smoothstep(0.14, 0.30, mLum);
            c = clamp(c + float3(0.008, 0.003, -0.005) * midBell, 0.0, 1.0);

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.2);
                c *= (1.0 + fCenter * flashStrength * 0.22 - (1.0 - fCenter) * flashStrength * 0.09);
            }

            // 5. Minimal natural vignette (0.08 toward matte charcoal; no dark corners)
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.48, 0.96, length(vd)) * 0.08;
            c = mix(c, float3(0.050, 0.049, 0.048), vig);

            // 6. Ultra-fine analog luminance grain concentrated subtly in midtones (0.034)
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float midGrainWeight = 4.0 * gLum * (1.0 - gLum);
            float n = (hash21(fragCoord) + hash21(fragCoord + float2(19.0, 37.0)) - 1.0) * 0.034 * midGrainWeight;
            c += float3(n);

            return clamp(c, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float4 center = inputShader.eval(fragCoord);

            // Very light 9-tap micro-softness (radius 0.62px, mix 18%) to tame digital oversharpening
            float r = 0.62;
            float d = r * 0.7071;
            float3 blurred = center.rgb * 0.24
                + (inputShader.eval(fragCoord + float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord - float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord + float2(0.0, r)).rgb
                 + inputShader.eval(fragCoord - float2(0.0, r)).rgb) * 0.12
                + (inputShader.eval(fragCoord + float2(d, d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, d)).rgb
                 + inputShader.eval(fragCoord + float2(d, -d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, -d)).rgb) * 0.07;
            float3 organic = mix(center.rgb, blurred, 0.18);

            return half4(gradePortra67(organic, uv, fragCoord), 1.0);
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
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "67" still photo export:
     * micro-softness (0.62px, 18% blend) -> creamy shoulder (>0.72) -> gamma 0.96 lift ->
     * lifted matte charcoal blacks (0.052) -> warm-soft white point (0.968) ->
     * selective HSL (punchy terracotta/red-orange +10%, creamy ivory skin, dusty cyan sky -19%,
     * olive/forest foliage -18%, warm-neutral beige) -> minimal vignette (0.08) ->
     * ultra-fine analog luminance grain (0.034).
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

        // 1. Very thin 9-tap micro-softness (18% blend) to remove S25 Ultra digital oversharpening
        val outPx = IntArray(w * h)
        val invMix = 1f - BLUR_MIX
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

                val origR = (c00 shr 16) and 0xFF
                val origG = (c00 shr 8) and 0xFF
                val origB = c00 and 0xFF

                val blurR = origR * 0.24f +
                    (((cL shr 16) and 0xFF) + ((cR shr 16) and 0xFF) +
                        ((cU shr 16) and 0xFF) + ((cD shr 16) and 0xFF)) * 0.12f +
                    (((cUL shr 16) and 0xFF) + ((cUR shr 16) and 0xFF) +
                        ((cDL shr 16) and 0xFF) + ((cDR shr 16) and 0xFF)) * 0.07f

                val blurG = origG * 0.24f +
                    (((cL shr 8) and 0xFF) + ((cR shr 8) and 0xFF) +
                        ((cU shr 8) and 0xFF) + ((cD shr 8) and 0xFF)) * 0.12f +
                    (((cUL shr 8) and 0xFF) + ((cUR shr 8) and 0xFF) +
                        ((cDL shr 8) and 0xFF) + ((cDR shr 8) and 0xFF)) * 0.07f

                val blurB = origB * 0.24f +
                    ((cL and 0xFF) + (cR and 0xFF) + (cU and 0xFF) + (cD and 0xFF)) * 0.12f +
                    ((cUL and 0xFF) + (cUR and 0xFF) + (cDL and 0xFF) + (cDR and 0xFF)) * 0.07f

                val sr = (origR * invMix + blurR * BLUR_MIX).toInt().coerceIn(0, 255)
                val sg = (origG * invMix + blurG * BLUR_MIX).toInt().coerceIn(0, 255)
                val sb = (origB * invMix + blurB * BLUR_MIX).toInt().coerceIn(0, 255)
                outPx[row + x] = (0xFF shl 24) or (sr shl 16) or (sg shl 8) or sb
            }
        }

        // 2. Tone curve + selective HSL + warm-neutral midtones + minimal vignette + fine grain
        val evMul = 2f.pow(evStep * 0.44f)
        val gammaLut = FloatArray(256) { i ->
            (i / 255f).coerceAtLeast(0.0001f).pow(GAMMA_MIDTONE_LIFT).coerceIn(0f, 1f)
        }

        var rngState = (seed xor 0x67BEEF40L).toInt()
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
                val px = outPx[idx]

                // Exposure + creamy highlight roll-off above luminance 0.72
                var r0 = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var g0 = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var b0 = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val inLum = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                if (inLum > SHOULDER_START) {
                    val hExcess = inLum - SHOULDER_START
                    val kneeLum = SHOULDER_START +
                        HIGHLIGHT_KNEE_RANGE * (1f - exp((-hExcess * 3.96f).toDouble()).toFloat())
                    val ratio = kneeLum / max(inLum, 0.0001f)
                    r0 *= ratio
                    g0 *= ratio
                    b0 *= ratio
                }
                r0 = r0.coerceIn(0f, 1f)
                g0 = g0.coerceIn(0f, 1f)
                b0 = b0.coerceIn(0f, 1f)

                // Gamma lift (0.96) + gentle S blend + matte charcoal lift (0.052) + warm white point
                val gr0 = gammaLut[(r0 * 255f).toInt().coerceIn(0, 255)]
                val gg0 = gammaLut[(g0 * 255f).toInt().coerceIn(0, 255)]
                val gb0 = gammaLut[(b0 * 255f).toInt().coerceIn(0, 255)]
                val sr0 = gr0 + (gr0 * gr0 * (3f - 2f * gr0) - gr0) * 0.08f
                val sg0 = gg0 + (gg0 * gg0 * (3f - 2f * gg0) - gg0) * 0.08f
                val sb0 = gb0 + (gb0 * gb0 * (3f - 2f * gb0) - gb0) * 0.08f

                var r = ((BLACK_LIFT + (WHITE_R - BLACK_LIFT) * sr0 - 0.5f) * 0.985f + 0.5f).coerceAtLeast(0.050f)
                var g = ((BLACK_LIFT + (WHITE_G - BLACK_LIFT) * sg0 - 0.5f) * 0.985f + 0.5f).coerceAtLeast(0.050f)
                var b = ((BLACK_LIFT + (WHITE_B - BLACK_LIFT) * sb0 - 0.5f) * 0.985f + 0.5f).coerceAtLeast(0.049f)

                // Selective Color / HSL (signature Portra 400 Daylight)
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

                    val distRedWrap = min(abs(hDeg - 12f), 360f - abs(hDeg - 12f))
                    val redOrangeMask = (1f - smoothstep(18f, 36f, distRedWrap)) *
                        smoothstep(0.09f, 0.28f, s) *
                        smoothstep(0.10f, 0.30f, l) *
                        (1f - smoothstep(0.84f, 0.96f, l))

                    val skinMask = smoothstep(10f, 19f, hDeg) *
                        (1f - smoothstep(34f, 46f, hDeg)) *
                        smoothstep(0.10f, 0.22f, s) *
                        (1f - smoothstep(0.56f, 0.72f, s)) *
                        smoothstep(0.28f, 0.44f, l) *
                        (1f - smoothstep(0.86f, 0.96f, l))

                    val skyMask = smoothstep(178f, 200f, hDeg) *
                        (1f - smoothstep(236f, 258f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s) *
                        smoothstep(0.18f, 0.40f, l)

                    val yellowGreenMask = smoothstep(50f, 68f, hDeg) *
                        (1f - smoothstep(98f, 118f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    val deepGreenMask = smoothstep(90f, 112f, hDeg) *
                        (1f - smoothstep(148f, 174f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    val cyanGreenMask = smoothstep(130f, 148f, hDeg) *
                        (1f - smoothstep(166f, 182f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    val foliageMask = max(yellowGreenMask, deepGreenMask).coerceIn(0f, 1f)

                    val hDelta = SKY_HUE_SHIFT_DEG * skyMask +
                        GREEN_HUE_SHIFT_OLIVE * yellowGreenMask +
                        GREEN_CYAN_SHIFT_OLIVE * cyanGreenMask -
                        2f * skinMask
                    hDeg = (hDeg + hDelta + 360f) % 360f

                    val warmBoost = 1f + RED_ORANGE_SAT_BOOST * redOrangeMask * (1f - skinMask * 0.65f)
                    s = (s * warmBoost *
                        (1f - SKY_SAT_REDUCTION * skyMask) *
                        (1f - GREEN_SAT_REDUCTION * foliageMask)).coerceIn(0f, 1f)

                    l = (l +
                        SKY_LUMA_BOOST * skyMask * (1f - l * 0.35f) +
                        SKIN_LUMA_BOOST * skinMask * (1f - l * 0.45f) +
                        GREEN_LUMA_TRIM * foliageMask * smoothstep(0.18f, 0.55f, l)).coerceIn(0f, 1f)

                    val chromaOut = (1f - abs(2f * l - 1f)) * s
                    val h6 = hDeg / 60f
                    val pr = (abs((h6 % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pg = (abs(((h6 + 4f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pb = (abs(((h6 + 2f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    r = (l + chromaOut * (pr - 0.5f)).coerceIn(0f, 1f)
                    g = (l + chromaOut * (pg - 0.5f)).coerceIn(0f, 1f)
                    b = (l + chromaOut * (pb - 0.5f)).coerceIn(0f, 1f)

                    if (skinMask > 0.001f) {
                        r = (r + 0.006f * skinMask).coerceIn(0f, 1f)
                        g = (g - SKIN_GREEN_SUPPRESS * skinMask).coerceIn(0f, 1f)
                        b = (b + 0.004f * skinMask).coerceIn(0f, 1f)
                    }
                }

                // Warm-neutral balance for beige, sand, wood, and concrete midtones
                val mLum = 0.299f * r + 0.587f * g + 0.114f * b
                val dMid = mLum - 0.50f
                val midBell = exp((-(dMid * dMid) / 0.10f).toDouble()).toFloat() * smoothstep(0.14f, 0.30f, mLum)
                r = (r + 0.008f * midBell).coerceIn(0f, 1f)
                g = (g + 0.003f * midBell).coerceIn(0f, 1f)
                b = (b - 0.005f * midBell).coerceIn(0f, 1f)

                // Optional flash & gel
                val uvx = x * invW
                val dx = uvx - 0.5f
                val dy = uvy - 0.5f
                if (flashStrength > 0f || gelColor != null) {
                    val fc = exp((-(dx * dx + dy * dy) * 4.2f).toDouble()).toFloat()
                    if (flashStrength > 0f) {
                        val boost = 1f + fc * flashStrength * 0.22f - (1f - fc) * flashStrength * 0.09f
                        r *= boost; g *= boost; b *= boost
                    }
                    if (gelColor != null) {
                        val gm = 0.24f * (0.4f + 0.6f * fc)
                        r = r * (1f - gm) + gelColor.red * gm
                        g = g * (1f - gm) + gelColor.green * gm
                        b = b * (1f - gm) + gelColor.blue * gm
                    }
                }

                // Minimal vignette (0.08 toward matte charcoal)
                val vig = smoothstep(0.48f, 0.96f, hypot(dx, dy)) * VIGNETTE_STRENGTH
                r = r + (0.050f - r) * vig
                g = g + (0.049f - g) * vig
                b = b + (0.048f - b) * vig

                // Ultra-fine analog luminance grain concentrated in midtones (0.034)
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val midGrainWeight = 4f * gLum * (1f - gLum)
                val n = (nextUnitFloat() + nextUnitFloat() - 1f) * GRAIN_AMOUNT * midGrainWeight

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
