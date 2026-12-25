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
 * Single source of truth for GR D "POS" (Positive Film & default Color) — Positive Slide Punch.
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still/video pipeline so live preview, exported photos, and videos match closely.
 *
 * Calibrated for rich, dense warm primaries (crimson red, orange, amber yellow) with true
 * positive-slide contrast and tight black floor, while preserving clear blue skies, suppressing
 * neon greens, and keeping grain ultra-fine and clean.
 */
object GrDPositiveTone {
    // 1. Contrast & Black Point (Positive Slide Punch)
    const val BLACK_LIFT = 0.009f               // ultra-thin lifted blacks (0.006f - 0.012f)
    const val CONTRAST = 1.10f                  // slide-positive S-curve contrast (1.08f - 1.12f)
    const val S_CURVE_BLEND = 0.18f             // subtle S-curve reinforcement on top of contrast
    const val GAMMA_MIDTONE_LIFT = 0.98f        // preserves depth without washing out mid-shadows
    const val SHOULDER_START = 0.72f            // soft knee compression threshold
    const val HIGHLIGHT_KNEE_RANGE = 0.270f     // crisp sunlit ceiling without harsh white clipping
    const val HIGHLIGHT_POP = 0.030f            // +0.03f sunlit pop for luminance > 0.72
    const val HIGHLIGHT_ROLLOFF = 0.16f
    const val WHITE_POINT = 0.988f
    const val WHITE_R = 0.992f
    const val WHITE_G = 0.988f
    const val WHITE_B = 0.980f

    // 2. Selective Warm Primary Boost (Crimson Red, Orange, Amber Yellow)
    const val RED_SAT_BOOST = 0.24f             // +0.24f red/crimson saturation
    const val RED_R_ADD = 0.035f                // deepens crimson warmth
    const val RED_G_SUB = 0.018f                // suppresses chalky pink cast in reds
    const val RED_SHADOW_DEPTH = 0.06f          // slight luminance deepening for red lum < 0.55

    const val ORANGE_SAT_BOOST = 0.18f          // +0.18f orange saturation
    const val ORANGE_R_ADD = 0.024f
    const val ORANGE_G_ADD = 0.008f
    const val ORANGE_B_SUB = 0.014f

    const val YELLOW_SAT_BOOST = 0.14f          // +0.14f yellow/amber saturation
    const val YELLOW_R_ADD = 0.018f
    const val YELLOW_G_ADD = 0.012f
    const val YELLOW_B_SUB = 0.016f

    // 3. Global Baseline & Blue/Green Preservation
    const val GLOBAL_SATURATION = 1.00f         // neutral baseline so warm primaries stay vivid
    const val GREEN_RED_MUL = 0.94f             // shift foliage slightly toward emerald/sage
    const val GREEN_BLUE_ADD_FACTOR = 0.14f     // b += (g - r) * 0.14
    const val GREEN_HUE_SHIFT_DEG = 10.0f       // shift neon yellow-green toward cool sage
    const val GREEN_SAT_REDUCTION = 0.24f       // suppress neon green leaves/grass
    const val GREEN_LUMA_BOOST = 0.03f          // gentle foliage lift
    const val YELLOW_SAT_REDUCTION = 0.22f      // yellow-green neon limiter (leaves/chartreuse)
    const val SKY_HUE_SHIFT_DEG = -8.0f         // keep clear cyan-leaning blue sky
    const val SKY_SAT_REDUCTION = 0.21f         // preserves existing sky blue saturation (~0.79)
    const val SKY_LUMA_BOOST = 0.028f           // lift blue/cyan sky brightness gently

    // 4. Light Optical Softness, Subtle Bloom & Ultra-Fine Clean Grain
    const val BLUR_RADIUS_PX = 0.85f            // thin light optical softness
    const val BLUR_MIX = 0.34f                  // subtle 34% blend
    const val BLOOM_THRESHOLD = 0.72f           // extract sunlit highlights above 0.72
    const val HIGHLIGHT_DIFFUSION_BLEND = 0.07f // light clean glow without hazing contrast
    const val GRAIN_AMOUNT = 0.010f             // ultra-fine clean digital-film grain (0.008f - 0.012f)
    const val VIGNETTE_STRENGTH = 0.12f         // subtle clean corner falloff toward black floor

    // 5. Relative live user tuning offsets (-5..+5; 0 = exact identity)
    const val MIN_TUNE_LEVEL = -5
    const val MAX_TUNE_LEVEL = 5
    const val SAT_STEP_FACTOR = 0.08f           // 1.0f + satLevel * 0.08f (0.60f..1.40f)
    const val CON_STEP_FACTOR = 0.045f          // contrastOffset = conLevel * 0.045f (-0.225f..+0.225f)
    const val SHD_STEP_FACTOR = 0.032f          // shdLevel * 0.032f * shadowMask
    const val SHD_MASK_END = 0.55f              // shadowMask = 1.0 - smoothstep(0.0, 0.55, lum)

    /**
     * Adreno-safe AGSL shader (zero `pow()`, bounded polynomial hash, seamless soft-knee roll-off)
     * implementing GR D Positive Film (POS) slide-positive calibration:
     * - Contrast 1.10, S-curve blend 0.18, ultra-thin black lift 0.009, highlight pop +0.03 (>0.72)
     * - Selective warm primary boosts: crimson red (+0.24 sat), orange (+0.18 sat), amber yellow (+0.14 sat)
     * - Preserved clear blue skies & active neon yellow-green/foliage limiter
     * - Ultra-fine clean monochrome grain (0.010), smoothly suppressed in sky/highlights
     * - Optional relative SAT/CON/SHD offsets applied after base tone (exact identity when 0,0,0)
     */
    val AGSL_SHADER: String = """
        uniform shader inputShader;
        uniform float2 resolution;
        uniform float evMul;
        uniform float flashStrength;
        uniform float satLevel;
        uniform float conLevel;
        uniform float shdLevel;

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
                float kneeLum = 0.72 + 0.270 * (1.0 - exp(-h * 3.70));
                col = col * (kneeLum / max(inLum, 0.0001));
            }
            return clamp(col, 0.0, 1.0);
        }

        float3 gammaLift098(float3 x) {
            float3 safeX = max(x, float3(0.0001));
            return clamp(exp(log(safeX) * 0.98), 0.0, 1.0);
        }

        float3 gradeGrDPositive(float3 src, float3 bloomSrc, float2 uv, float2 fragCoord) {
            // 1. Exposure + soft knee highlight roll-off above luminance 0.72
            float3 col = softKneeCompress(clamp(src * evMul, 0.0, 1.45));
            float3 bloomCol = softKneeCompress(clamp(bloomSrc * evMul, 0.0, 1.45));

            // 2. Positive Slide Punch: S-curve contrast 1.10, ultra-thin black lift (0.009),
            //    and slight sunlit highlight pop (+0.03 above lum 0.72) with soft ceiling guard.
            float3 liftedMid = gammaLift098(col);
            float3 softS = liftedMid * liftedMid * (3.0 - 2.0 * liftedMid);
            float3 curved = mix(liftedMid, softS, 0.18);
            curved = clamp((curved - 0.5) * 1.10 + 0.5, 0.0, 1.0);

            float popLum = dot(curved, float3(0.299, 0.587, 0.114));
            float hiPop = smoothstep(0.72, 0.90, popLum) * 0.030 * (1.0 - smoothstep(0.90, 1.0, popLum));
            curved = clamp(curved + float3(hiPop), 0.0, 1.0);

            float3 c = mix(float3(0.009, 0.009, 0.009), float3(0.992, 0.988, 0.980), curved);

            // 3. Light clean sunlit highlight bloom (luma > 0.72, blended back at 0.07)
            float bLum = dot(bloomCol, float3(0.299, 0.587, 0.114));
            float bloomW = smoothstep(0.72, 0.96, bLum) * 0.07;
            float3 creamyBloom = clamp(bloomCol * float3(1.0, 0.996, 0.988), 0.0, 1.0);
            c = mix(c, max(c, creamyBloom), bloomW);

            // 4. Foliage / Green channel direct shift toward emerald/sage (g > r && g > b)
            float greenDom = max(c.g - max(c.r, c.b), 0.0);
            float greenMask = smoothstep(0.004, 0.095, greenDom) * smoothstep(0.015, 0.085, c.g - c.r);
            if (greenMask > 0.001) {
                float3 em = c;
                em.r = c.r * 0.94;
                em.b = c.b + max(c.g - c.r, 0.0) * 0.14;
                float emLum = dot(em, float3(0.299, 0.587, 0.114));
                em = float3(emLum) + (em - float3(emLum)) * 0.76 + float3(0.03);
                c = mix(c, clamp(em, 0.0, 1.0), greenMask);
            }

            // 5. Selective HSL tuning: keep neon yellow-green limiter active (hue ~64..132)
            //    and preserve clear sky blues (-8 deg toward cyan, -21% sat, +0.028 luma)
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
                // Narrowed above pure yellow (64 deg) so amber/yellow stays rich while chartreuse/leaves are tamed
                float yellowGreenWeight = smoothstep(64.0, 78.0, h) * (1.0 - smoothstep(104.0, 132.0, h)) * satMask;
                float skyWeight = smoothstep(182.0, 206.0, h) * (1.0 - smoothstep(236.0, 258.0, h))
                    * smoothstep(0.07, 0.22, s) * smoothstep(0.24, 0.46, l);

                h = mod(h + 10.0 * yellowGreenWeight - 8.0 * skyWeight + 360.0, 360.0);
                s = clamp(s * (1.0 - 0.22 * yellowGreenWeight) * (1.0 - 0.21 * skyWeight), 0.0, 1.0);
                l = clamp(l + 0.028 * skyWeight * (1.0 - l * 0.45), 0.0, 1.0);

                float chromaOut = (1.0 - abs(2.0 * l - 1.0)) * s;
                float3 rgbPrime = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                c = clamp(float3(l) + chromaOut * (rgbPrime - 0.5), 0.0, 1.0);
            }

            // 6. Selective Warm Primary Boost (Merah / Crimson, Orange, Kuning / Amber)
            //    Weights are evaluated on the same pre-boost pixel to avoid cascading shifts.
            float3 baseW = c;
            float baseLum = dot(baseW, float3(0.299, 0.587, 0.114));

            float redWeight = smoothstep(0.05, 0.35, baseW.r - max(baseW.g, baseW.b));
            float orangeWeight = smoothstep(0.04, 0.28, (baseW.r - baseW.b) * 0.8)
                * smoothstep(0.02, 0.22, baseW.r - baseW.g)
                * smoothstep(0.05, 0.30, baseW.g - baseW.b);
            float pureYellowGuard = 1.0 - smoothstep(0.01, 0.06, baseW.g - baseW.r);
            float yellowWeight = smoothstep(0.05, 0.30, min(baseW.r, baseW.g) - baseW.b)
                * (1.0 - smoothstep(0.06, 0.25, abs(baseW.r - baseW.g)))
                * pureYellowGuard;

            if (redWeight > 0.001) {
                float rLum = dot(c, float3(0.299, 0.587, 0.114));
                c = float3(rLum) + (c - float3(rLum)) * (1.0 + 0.24 * redWeight);
                c.r += 0.035 * redWeight;
                c.g -= 0.018 * redWeight;
                float redShadowMask = (1.0 - smoothstep(0.18, 0.55, rLum)) * smoothstep(0.04, 0.14, rLum);
                c *= (1.0 - 0.06 * redWeight * redShadowMask);
                c = clamp(c, 0.0, 1.0);
            }

            if (orangeWeight > 0.001) {
                float oLum = dot(c, float3(0.299, 0.587, 0.114));
                c = float3(oLum) + (c - float3(oLum)) * (1.0 + 0.18 * orangeWeight);
                c.r += 0.024 * orangeWeight;
                c.g += 0.008 * orangeWeight;
                c.b -= 0.014 * orangeWeight;
                c = clamp(c, 0.0, 1.0);
            }

            if (yellowWeight > 0.001) {
                float yLum = dot(c, float3(0.299, 0.587, 0.114));
                float hiClipGuard = 1.0 - smoothstep(0.82, 0.98, yLum);
                float ySatWeight = yellowWeight * (0.45 + 0.55 * hiClipGuard);
                c = float3(yLum) + (c - float3(yLum)) * (1.0 + 0.14 * ySatWeight);
                c.r += 0.018 * yellowWeight * hiClipGuard;
                c.g += 0.012 * yellowWeight * hiClipGuard;
                c.b -= 0.016 * yellowWeight;
                c = clamp(c, 0.0, 1.0);
            }

            // 7. Gentle neutral midtone clarity (does not cool down boosted warm primaries)
            float warmMask = clamp(max(redWeight, max(orangeWeight, yellowWeight)), 0.0, 1.0);
            float dMid = baseLum - 0.52;
            float midBell = exp(-(dMid * dMid) / 0.09) * smoothstep(0.16, 0.34, baseLum) * (1.0 - warmMask);
            c = clamp(c + float3(0.0, 0.001, 0.004) * midBell, 0.0, 1.0);

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.2);
                c *= (1.0 + fCenter * flashStrength * 0.22 - (1.0 - fCenter) * flashStrength * 0.10);
            }

            // 8. Subtle corner falloff matching the ultra-thin 0.009 black floor
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.48, 0.96, length(vd)) * 0.12;
            c = mix(c, float3(0.009, 0.009, 0.010), vig);

            // 8.5 Relative live user tuning offsets (-5..+5; skipped when 0 for exact base identity)
            if (abs(conLevel) > 0.001) {
                float conOffset = conLevel * 0.045;
                c = clamp((c - 0.5) * (1.0 + conOffset) + 0.5, 0.0, 1.0);
            }
            if (abs(shdLevel) > 0.001) {
                float shdLum = dot(c, float3(0.299, 0.587, 0.114));
                float shadowMask = 1.0 - smoothstep(0.0, 0.55, shdLum);
                c = clamp(c + float3(shdLevel * 0.032 * shadowMask), 0.0, 1.0);
            }
            if (abs(satLevel) > 0.001) {
                float satLum = dot(c, float3(0.299, 0.587, 0.114));
                float satMul = clamp(1.0 + satLevel * 0.08, 0.60, 1.40);
                c = clamp(float3(satLum) + (c - float3(satLum)) * satMul, 0.0, 1.0);
            }

            // 9. Ultra-fine clean digital-film grain (0.010), faded in skies & highlights
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float hiFade = 1.0 - smoothstep(0.58, 0.90, gLum);
            float midGrainWeight = 4.0 * gLum * (1.0 - gLum) * hiFade;
            float2 pxCoord = floor(fragCoord);
            float n = (hash21(pxCoord) + hash21(pxCoord + float2(17.0, 31.0)) - 1.0) * 0.010 * midGrainWeight;
            c += float3(n);

            return clamp(c, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float4 center = inputShader.eval(fragCoord);

            // Thin 9-tap soft Gaussian blur at radius ~0.85px (mixed 34% so detail stays crisp)
            float r = 0.85;
            float d = r * 0.7071;
            float3 blurred = center.rgb * 0.22
                + (inputShader.eval(fragCoord + float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord - float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord + float2(0.0, r)).rgb
                 + inputShader.eval(fragCoord - float2(0.0, r)).rgb) * 0.12
                + (inputShader.eval(fragCoord + float2(d, d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, d)).rgb
                 + inputShader.eval(fragCoord + float2(d, -d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, -d)).rgb) * 0.075;
            float3 soft = mix(center.rgb, blurred, 0.34);

            // Soft 8-tap highlight bloom source (~3.4px & ~5.8px radius)
            float b1 = 3.4;
            float b2 = 5.8;
            float3 bloomRing1 = (
                inputShader.eval(fragCoord + float2(b1, b1)).rgb +
                inputShader.eval(fragCoord + float2(-b1, b1)).rgb +
                inputShader.eval(fragCoord + float2(b1, -b1)).rgb +
                inputShader.eval(fragCoord + float2(-b1, -b1)).rgb
            ) * 0.25;
            float3 bloomRing2 = (
                inputShader.eval(fragCoord + float2(b2, 0.0)).rgb +
                inputShader.eval(fragCoord - float2(b2, 0.0)).rgb +
                inputShader.eval(fragCoord + float2(0.0, b2)).rgb +
                inputShader.eval(fragCoord - float2(0.0, b2)).rgb
            ) * 0.25;
            float3 bloomSrc = bloomRing1 * 0.60 + bloomRing2 * 0.40;

            return half4(gradeGrDPositive(soft, bloomSrc, uv, fragCoord), 1.0);
        }
    """.trimIndent()

    /**
     * Adreno-safe AGSL shader (zero `pow()`) matching the exact GR D HC-BW still curve in
     * [FilmEffects.applyCurvesAndGrain] plus optional relative CON/SHD live offsets.
     */
    val HCBW_AGSL_SHADER: String = """
        uniform shader inputShader;
        uniform float2 resolution;
        uniform float evMul;
        uniform float contrast;
        uniform float conLevel;
        uniform float shdLevel;

        float hcbwCurve(float v) {
            float clamped = clamp(v * evMul, 0.0, 1.5);
            float shouldered = (clamped > 0.52) ? (0.52 + (clamped - 0.52) * 1.052) : clamped;
            float t = clamp(shouldered, 0.0, 1.0);
            float crushed = clamp((t - 0.14) / 0.80, 0.0, 1.0);
            float smoothV = crushed * crushed * (3.0 - 2.0 * crushed);
            float lin = clamp((crushed - 0.5) * (contrast * 0.92) + 0.5, 0.0, 1.0);
            return clamp(lin * 0.45 + smoothV * 0.55, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float4 src = inputShader.eval(fragCoord);
            float r = hcbwCurve(src.r);
            float g = hcbwCurve(src.g);
            float b = hcbwCurve(src.b);
            float lum = clamp(0.299 * r + 0.587 * g + 0.114 * b, 0.0, 1.0);

            if (abs(conLevel) > 0.001) {
                float conOffset = conLevel * 0.045;
                lum = clamp((lum - 0.5) * (1.0 + conOffset) + 0.5, 0.0, 1.0);
            }
            if (abs(shdLevel) > 0.001) {
                float shadowMask = 1.0 - smoothstep(0.0, 0.55, lum);
                lum = clamp(lum + shdLevel * 0.032 * shadowMask, 0.0, 1.0);
            }

            return half4(half(lum), half(lum), half(lum), half(1.0));
        }
    """.trimIndent()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createRuntimeShader(
        width: Float,
        height: Float,
        evStep: Float,
        flashStrength: Float = 0f,
        satLevel: Int = 0,
        conLevel: Int = 0,
        shdLevel: Int = 0
    ): RuntimeShader {
        val shader = RuntimeShader(AGSL_SHADER)
        shader.setFloatUniform("resolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.44f))
        shader.setFloatUniform("flashStrength", flashStrength)
        shader.setFloatUniform("satLevel", satLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL).toFloat())
        shader.setFloatUniform("conLevel", conLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL).toFloat())
        shader.setFloatUniform("shdLevel", shdLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL).toFloat())
        return shader
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createHcbwRuntimeShader(
        width: Float,
        height: Float,
        evStep: Float,
        contrast: Float,
        conLevel: Int = 0,
        shdLevel: Int = 0
    ): RuntimeShader {
        val shader = RuntimeShader(HCBW_AGSL_SHADER)
        shader.setFloatUniform("resolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.5f))
        shader.setFloatUniform("contrast", contrast)
        shader.setFloatUniform("conLevel", conLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL).toFloat())
        shader.setFloatUniform("shdLevel", shdLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL).toFloat())
        return shader
    }

    fun applyRelativeShadowAndContrast(lum: Float, conLevel: Int, shdLevel: Int): Float {
        var v = lum.coerceIn(0f, 1f)
        if (conLevel != 0) {
            val conMul = 1f + conLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL) * CON_STEP_FACTOR
            v = ((v - 0.5f) * conMul + 0.5f).coerceIn(0f, 1f)
        }
        if (shdLevel != 0) {
            val shadowMask = 1f - smoothstep(0f, SHD_MASK_END, v)
            v = (v + shdLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL) * SHD_STEP_FACTOR * shadowMask).coerceIn(0f, 1f)
        }
        return v
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for still photo export and GR D POS video frames:
     * thin 9-tap optical softness (~0.85px mixed 34%) -> soft-knee roll-off (>0.72) -> Positive Slide
     * contrast (1.10), ultra-thin black lift (0.009), sunlit highlight pop (+0.03 above 0.72) ->
     * light clean bloom (>0.72 @ 0.07) -> sage/emerald foliage & yellow-green neon limiter ->
     * preserved cyan sky -> selective warm primary boost (red/crimson, orange, amber yellow) ->
     * ultra-fine clean monochrome grain (0.010).
     */
    fun applyFullPipeline(
        src: Bitmap,
        evStep: Float,
        flashStrength: Float,
        colorFlashGel: ColorFlashGel,
        seed: Long,
        satLevel: Int = 0,
        conLevel: Int = 0,
        shdLevel: Int = 0
    ): Bitmap {
        val clampedSat = satLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL)
        val clampedCon = conLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL)
        val clampedShd = shdLevel.coerceIn(MIN_TUNE_LEVEL, MAX_TUNE_LEVEL)
        val satMul = (1f + clampedSat * SAT_STEP_FACTOR).coerceIn(0.60f, 1.40f)
        val conMul = 1f + clampedCon * CON_STEP_FACTOR
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)

        // 1. 9-tap soft Gaussian blur (~0.85px radius) blended 34% with original
        val softPx = IntArray(w * h)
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

                val blurR = origR * 0.22f +
                    (((cL shr 16) and 0xFF) + ((cR shr 16) and 0xFF) +
                        ((cU shr 16) and 0xFF) + ((cD shr 16) and 0xFF)) * 0.12f +
                    (((cUL shr 16) and 0xFF) + ((cUR shr 16) and 0xFF) +
                        ((cDL shr 16) and 0xFF) + ((cDR shr 16) and 0xFF)) * 0.075f

                val blurG = origG * 0.22f +
                    (((cL shr 8) and 0xFF) + ((cR shr 8) and 0xFF) +
                        ((cU shr 8) and 0xFF) + ((cD shr 8) and 0xFF)) * 0.12f +
                    (((cUL shr 8) and 0xFF) + ((cUR shr 8) and 0xFF) +
                        ((cDL shr 8) and 0xFF) + ((cDR shr 8) and 0xFF)) * 0.075f

                val blurB = origB * 0.22f +
                    ((cL and 0xFF) + (cR and 0xFF) + (cU and 0xFF) + (cD and 0xFF)) * 0.12f +
                    ((cUL and 0xFF) + (cUR and 0xFF) + (cDL and 0xFF) + (cDR and 0xFF)) * 0.075f

                val sr = origR * invMix + blurR * BLUR_MIX
                val sg = origG * invMix + blurG * BLUR_MIX
                val sb = origB * invMix + blurB * BLUR_MIX

                softPx[row + x] = (0xFF shl 24) or
                    (sr.toInt().coerceIn(0, 255) shl 16) or
                    (sg.toInt().coerceIn(0, 255) shl 8) or
                    sb.toInt().coerceIn(0, 255)
            }
        }

        // 2. Soft highlight bloom source (blurred low-res extraction above luminance 0.72)
        val tinyW = (w / 6).coerceIn(64, 180)
        val tinyH = ((tinyW.toFloat() / w) * h).toInt().coerceIn(64, 240)
        val softBaseBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        softBaseBmp.setPixels(softPx, 0, w, 0, 0, w, h)
        val bloomSmall = Bitmap.createScaledBitmap(softBaseBmp, tinyW, tinyH, true)
        softBaseBmp.recycle()
        val bloomFull = Bitmap.createScaledBitmap(bloomSmall, w, h, true)
        bloomSmall.recycle()
        val bloomPx = IntArray(w * h)
        bloomFull.getPixels(bloomPx, 0, w, 0, 0, w, h)
        bloomFull.recycle()

        // 3. Tone curve + bloom + green limiter + sky preservation + warm primary boost + ultra-fine grain
        val evMul = 2f.pow(evStep * 0.44f)
        val gammaLut = FloatArray(256) { i ->
            (i / 255f).coerceAtLeast(0.0001f).pow(GAMMA_MIDTONE_LIFT).coerceIn(0f, 1f)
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

                // Exposure + soft-knee highlight compression above luminance 0.72
                var r0 = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var g0 = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var b0 = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val inLum = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                if (inLum > SHOULDER_START) {
                    val hExcess = inLum - SHOULDER_START
                    val kneeLum = SHOULDER_START + HIGHLIGHT_KNEE_RANGE * (1f - exp((-hExcess * 3.70f).toDouble()).toFloat())
                    val ratio = kneeLum / max(inLum, 0.0001f)
                    r0 *= ratio
                    g0 *= ratio
                    b0 *= ratio
                }
                r0 = r0.coerceIn(0f, 1f)
                g0 = g0.coerceIn(0f, 1f)
                b0 = b0.coerceIn(0f, 1f)

                // Positive Slide Punch: S-curve contrast 1.10, ultra-thin black lift (0.009),
                // and slight sunlit highlight pop (+0.03 above lum 0.72)
                val gr = gammaLut[(r0 * 255f).toInt().coerceIn(0, 255)]
                val gg = gammaLut[(g0 * 255f).toInt().coerceIn(0, 255)]
                val gb = gammaLut[(b0 * 255f).toInt().coerceIn(0, 255)]
                var cr = ((gr + (gr * gr * (3f - 2f * gr) - gr) * S_CURVE_BLEND - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                var cg = ((gg + (gg * gg * (3f - 2f * gg) - gg) * S_CURVE_BLEND - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                var cb = ((gb + (gb * gb * (3f - 2f * gb) - gb) * S_CURVE_BLEND - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)

                val popLum = 0.299f * cr + 0.587f * cg + 0.114f * cb
                val hiPop = smoothstep(SHOULDER_START, 0.90f, popLum) * HIGHLIGHT_POP * (1f - smoothstep(0.90f, 1.0f, popLum))
                cr = (cr + hiPop).coerceIn(0f, 1f)
                cg = (cg + hiPop).coerceIn(0f, 1f)
                cb = (cb + hiPop).coerceIn(0f, 1f)

                var r = BLACK_LIFT + (WHITE_R - BLACK_LIFT) * cr
                var g = BLACK_LIFT + (WHITE_G - BLACK_LIFT) * cg
                var b = BLACK_LIFT + (WHITE_B - BLACK_LIFT) * cb

                // Light clean sunlit highlight bloom (luma > 0.72, blended back at 0.07)
                val bpx = bloomPx[idx]
                var br = (((bpx shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var bg = (((bpx shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var bb = ((bpx and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val bInLum = 0.299f * br + 0.587f * bg + 0.114f * bb
                if (bInLum > SHOULDER_START) {
                    val hExcess = bInLum - SHOULDER_START
                    val kneeLum = SHOULDER_START + HIGHLIGHT_KNEE_RANGE * (1f - exp((-hExcess * 3.70f).toDouble()).toFloat())
                    val ratio = kneeLum / max(bInLum, 0.0001f)
                    br *= ratio
                    bg *= ratio
                    bb *= ratio
                }
                val bLum = (0.299f * br + 0.587f * bg + 0.114f * bb).coerceIn(0f, 1f)
                if (bLum > BLOOM_THRESHOLD) {
                    val bloomW = smoothstep(BLOOM_THRESHOLD, 0.96f, bLum) * HIGHLIGHT_DIFFUSION_BLEND
                    val cbR = (br * 1.000f).coerceIn(0f, 1f)
                    val cbG = (bg * 0.996f).coerceIn(0f, 1f)
                    val cbB = (bb * 0.988f).coerceIn(0f, 1f)
                    r = r + (max(r, cbR) - r) * bloomW
                    g = g + (max(g, cbG) - g) * bloomW
                    b = b + (max(b, cbB) - b) * bloomW
                }

                // Direct Foliage / Green channel shift toward emerald/sage (g > r && g > b)
                val greenDom = max(g - max(r, b), 0f)
                val greenMask = smoothstep(0.004f, 0.095f, greenDom) * smoothstep(0.015f, 0.085f, g - r)
                if (greenMask > 0.001f) {
                    val emR = r * GREEN_RED_MUL
                    val emG = g
                    val emB = b + max(g - r, 0f) * GREEN_BLUE_ADD_FACTOR
                    val emLum = 0.299f * emR + 0.587f * emG + 0.114f * emB
                    val greenSatMul = 1f - GREEN_SAT_REDUCTION
                    val finalEmR = (emLum + (emR - emLum) * greenSatMul + GREEN_LUMA_BOOST).coerceIn(0f, 1f)
                    val finalEmG = (emLum + (emG - emLum) * greenSatMul + GREEN_LUMA_BOOST).coerceIn(0f, 1f)
                    val finalEmB = (emLum + (emB - emLum) * greenSatMul + GREEN_LUMA_BOOST).coerceIn(0f, 1f)
                    r = r + (finalEmR - r) * greenMask
                    g = g + (finalEmG - g) * greenMask
                    b = b + (finalEmB - b) * greenMask
                }

                // Selective HSL tuning: neon yellow-green limiter (hue 64..132) & preserved cyan sky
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
                    val yellowGreenWeight = smoothstep(64f, 78f, hDeg) * (1f - smoothstep(104f, 132f, hDeg)) * satMask
                    val skyWeight = smoothstep(182f, 206f, hDeg) * (1f - smoothstep(236f, 258f, hDeg)) *
                        smoothstep(0.07f, 0.22f, s) * smoothstep(0.24f, 0.46f, l)

                    hDeg = (hDeg + GREEN_HUE_SHIFT_DEG * yellowGreenWeight + SKY_HUE_SHIFT_DEG * skyWeight + 360f) % 360f
                    s = (s * (1f - YELLOW_SAT_REDUCTION * yellowGreenWeight) * (1f - SKY_SAT_REDUCTION * skyWeight)).coerceIn(0f, 1f)
                    l = (l + SKY_LUMA_BOOST * skyWeight * (1f - l * 0.45f)).coerceIn(0f, 1f)

                    val chromaOut = (1f - abs(2f * l - 1f)) * s
                    val h6 = hDeg / 60f
                    val pr = (abs((h6 % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pg = (abs(((h6 + 4f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pb = (abs(((h6 + 2f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    r = (l + chromaOut * (pr - 0.5f)).coerceIn(0f, 1f)
                    g = (l + chromaOut * (pg - 0.5f)).coerceIn(0f, 1f)
                    b = (l + chromaOut * (pb - 0.5f)).coerceIn(0f, 1f)
                }

                // Selective Warm Primary Boost (Merah / Crimson, Orange, Kuning / Amber)
                val baseR = r
                val baseG = g
                val baseB = b
                val baseLum = 0.299f * baseR + 0.587f * baseG + 0.114f * baseB

                val redWeight = smoothstep(0.05f, 0.35f, baseR - max(baseG, baseB))
                val orangeWeight = smoothstep(0.04f, 0.28f, (baseR - baseB) * 0.8f) *
                    smoothstep(0.02f, 0.22f, baseR - baseG) *
                    smoothstep(0.05f, 0.30f, baseG - baseB)
                val pureYellowGuard = 1f - smoothstep(0.01f, 0.06f, baseG - baseR)
                val yellowWeight = smoothstep(0.05f, 0.30f, min(baseR, baseG) - baseB) *
                    (1f - smoothstep(0.06f, 0.25f, abs(baseR - baseG))) *
                    pureYellowGuard

                if (redWeight > 0.001f) {
                    val rLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val rSatMul = 1f + RED_SAT_BOOST * redWeight
                    r = rLum + (r - rLum) * rSatMul + RED_R_ADD * redWeight
                    g = rLum + (g - rLum) * rSatMul - RED_G_SUB * redWeight
                    b = rLum + (b - rLum) * rSatMul
                    val redShadowMask = (1f - smoothstep(0.18f, 0.55f, rLum)) * smoothstep(0.04f, 0.14f, rLum)
                    val depthMul = 1f - RED_SHADOW_DEPTH * redWeight * redShadowMask
                    r = (r * depthMul).coerceIn(0f, 1f)
                    g = (g * depthMul).coerceIn(0f, 1f)
                    b = (b * depthMul).coerceIn(0f, 1f)
                }

                if (orangeWeight > 0.001f) {
                    val oLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val oSatMul = 1f + ORANGE_SAT_BOOST * orangeWeight
                    r = (oLum + (r - oLum) * oSatMul + ORANGE_R_ADD * orangeWeight).coerceIn(0f, 1f)
                    g = (oLum + (g - oLum) * oSatMul + ORANGE_G_ADD * orangeWeight).coerceIn(0f, 1f)
                    b = (oLum + (b - oLum) * oSatMul - ORANGE_B_SUB * orangeWeight).coerceIn(0f, 1f)
                }

                if (yellowWeight > 0.001f) {
                    val yLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val hiClipGuard = 1f - smoothstep(0.82f, 0.98f, yLum)
                    val ySatMul = 1f + YELLOW_SAT_BOOST * yellowWeight * (0.45f + 0.55f * hiClipGuard)
                    r = (yLum + (r - yLum) * ySatMul + YELLOW_R_ADD * yellowWeight * hiClipGuard).coerceIn(0f, 1f)
                    g = (yLum + (g - yLum) * ySatMul + YELLOW_G_ADD * yellowWeight * hiClipGuard).coerceIn(0f, 1f)
                    b = (yLum + (b - yLum) * ySatMul - YELLOW_B_SUB * yellowWeight).coerceIn(0f, 1f)
                }

                // Gentle neutral midtone clarity (leaves boosted warm primaries untouched)
                val warmMask = max(redWeight, max(orangeWeight, yellowWeight)).coerceIn(0f, 1f)
                val dMid = baseLum - 0.52f
                val midBell = exp((-(dMid * dMid) / 0.09f).toDouble()).toFloat() *
                    smoothstep(0.16f, 0.34f, baseLum) *
                    (1f - warmMask)
                g = (g + 0.001f * midBell).coerceIn(0f, 1f)
                b = (b + 0.004f * midBell).coerceIn(0f, 1f)

                // Optional flash & gel
                val uvx = x * invW
                val dx = uvx - 0.5f
                val dy = uvy - 0.5f
                if (flashStrength > 0f || gelColor != null) {
                    val fc = exp((-(dx * dx + dy * dy) * 4.2f).toDouble()).toFloat()
                    if (flashStrength > 0f) {
                        val boost = 1f + fc * flashStrength * 0.22f - (1f - fc) * flashStrength * 0.10f
                        r *= boost; g *= boost; b *= boost
                    }
                    if (gelColor != null) {
                        val gm = 0.24f * (0.4f + 0.6f * fc)
                        r = r * (1f - gm) + gelColor.red * gm
                        g = g * (1f - gm) + gelColor.green * gm
                        b = b * (1f - gm) + gelColor.blue * gm
                    }
                }

                // Subtle corner falloff matching the ultra-thin 0.009 black floor
                val vig = smoothstep(0.48f, 0.96f, hypot(dx, dy)) * VIGNETTE_STRENGTH
                r = r + (0.009f - r) * vig
                g = g + (0.009f - g) * vig
                b = b + (0.010f - b) * vig

                // Relative live user tuning offsets (-5..+5; skipped when 0 for exact base identity)
                if (clampedCon != 0) {
                    r = ((r - 0.5f) * conMul + 0.5f).coerceIn(0f, 1f)
                    g = ((g - 0.5f) * conMul + 0.5f).coerceIn(0f, 1f)
                    b = ((b - 0.5f) * conMul + 0.5f).coerceIn(0f, 1f)
                }
                if (clampedShd != 0) {
                    val shdLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val shadowMask = 1f - smoothstep(0f, SHD_MASK_END, shdLum)
                    val shdOff = clampedShd * SHD_STEP_FACTOR * shadowMask
                    r = (r + shdOff).coerceIn(0f, 1f)
                    g = (g + shdOff).coerceIn(0f, 1f)
                    b = (b + shdOff).coerceIn(0f, 1f)
                }
                if (clampedSat != 0) {
                    val satLum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (satLum + (r - satLum) * satMul).coerceIn(0f, 1f)
                    g = (satLum + (g - satLum) * satMul).coerceIn(0f, 1f)
                    b = (satLum + (b - satLum) * satMul).coerceIn(0f, 1f)
                }

                // Ultra-fine clean digital-film grain (0.010), faded in skies & highlights
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val hiFade = 1f - smoothstep(0.58f, 0.90f, gLum)
                val midGrainWeight = 4f * gLum * (1f - gLum) * hiFade
                val n = (nextUnitFloat() + nextUnitFloat() - 1f) * GRAIN_AMOUNT * midGrainWeight

                val outR = ((r + n).coerceIn(0f, 1f) * 255f).toInt()
                val outG = ((g + n).coerceIn(0f, 1f) * 255f).toInt()
                val outB = ((b + n).coerceIn(0f, 1f) * 255f).toInt()
                softPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        graded.setPixels(softPx, 0, w, 0, 0, w, h)
        return graded
    }
}
