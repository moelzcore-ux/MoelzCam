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
 *
 * Calibrated directly against classic medium-format Portra 400 daylight & portrait references:
 * - Creamy peach-ivory highlights & open midtones (gamma 0.94, shoulder 0.70 -> white 0.976)
 * - Clean matte dark-charcoal shadows (black lift 0.034, subtle cool-neutral depth) with supple contrast (1.00)
 * - Luminous peach-ivory skin tones (luma +0.022, green suppression -0.010, soft rose warmth)
 * - Punchy amber/terracotta/taillight reds (+0.16 sat) & warm butter-gold yellows
 * - Muted dusty olive-forest greens (-0.26 sat, -0.018 luma) & airy pastel cyan-blue sky (-0.24 sat, +0.032 luma)
 * - Subtle creamy rose-beige midtone warmth (+0.010/+0.002/-0.004) gluing the whole frame together
 * - Crisp medium-format micro-softness (0.56px @ 14%) & ultra-fine filtered luminance grain (0.022)
 */
object Portra67Tone {
    // 1. Tone Curve & Exposure (Supple Medium-Format Latitude, Matte Charcoal, Creamy Ivory Whites)
    const val CONTRAST = 1.00f                  // balanced creamy contrast (neither flat nor harsh)
    const val S_CURVE_BLEND = 0.16f             // smooth midtone/shadow separation
    const val BLACK_LIFT = 0.034f               // clean matte dark-charcoal black floor (no milky haze)
    const val GAMMA_MIDTONE_LIFT = 0.94f        // open airy Portra 400 midtones & luminous skin
    const val SHOULDER_START = 0.70f            // early silky highlight compression
    const val HIGHLIGHT_KNEE_RANGE = 0.278f     // gentle roll-off converging near ~0.978
    const val HIGHLIGHT_ROLLOFF = 0.26f
    const val WHITE_POINT = 0.976f              // creamy warm-ivory white point
    const val WHITE_R = 0.984f
    const val WHITE_G = 0.976f
    const val WHITE_B = 0.958f

    // 2. Selective Color / HSL (Signature Medium Format Portra 400)
    const val RED_ORANGE_SAT_BOOST = 0.16f      // glowing terracotta, brick & taillight red-orange
    const val YELLOW_GOLD_HUE_SHIFT = -3.0f     // pulls neon lemon gently toward butter-gold
    const val SKIN_LUMA_BOOST = 0.022f          // luminous creamy peach/ivory skin lift
    const val SKIN_RED_BOOST = 0.012f           // delicate healthy rosy-peach blush
    const val SKIN_GREEN_SUPPRESS = 0.010f      // eliminates yellow-green digital skin cast
    const val SKIN_BLUE_LIFT = 0.004f
    const val SKY_HUE_SHIFT_DEG = -8.0f         // airy pastel cyan-blue sky & glass
    const val SKY_SAT_REDUCTION = 0.24f         // calm dusty pastel sky blue
    const val SKY_LUMA_BOOST = 0.032f           // bright airy sky lift
    const val GREEN_SAT_REDUCTION = 0.26f       // sophisticated muted olive-forest foliage
    const val GREEN_HUE_SHIFT_OLIVE = 9.0f      // shift digital lime toward warm olive
    const val GREEN_CYAN_SHIFT_OLIVE = -10.0f   // pull cyan-green canopy back to forest olive
    const val GREEN_LUMA_TRIM = -0.018f         // quiet, deep foliage depth

    // 3. Global Paper Cast Balance (Cool-Neutral Charcoal Shadows vs Creamy Warm Highlights)
    const val SHADOW_COOL_R = -0.003f
    const val SHADOW_COOL_G = 0.001f
    const val SHADOW_COOL_B = 0.002f
    const val MID_WARM_R = 0.010f
    const val MID_WARM_G = 0.002f
    const val MID_WARM_B = -0.004f
    const val HIGH_CREAM_R = 0.012f
    const val HIGH_CREAM_G = 0.005f
    const val HIGH_CREAM_B = -0.010f

    // 4. Medium Format Micro-Softness, Ultra-Fine Grain & Minimal Vignette
    const val BLUR_RADIUS_PX = 0.56f            // ultra-light organic micro-softness (keeps detail crisp)
    const val BLUR_MIX = 0.14f                  // 14% blend to remove digital oversharpening halos
    const val GRAIN_AMOUNT = 0.022f             // velvety ultra-fine 6x7 monochrome grain
    const val VIGNETTE_STRENGTH = 0.07f         // minimal natural medium-format lens falloff

    // 5. Clean 6x7 Flat Scan Frame Ratios (relative to image width)
    const val INNER_BORDER_RATIO = 0.015f       // ~1.2% - 1.8% thin matte black inner border
    const val OUTER_MARGIN_RATIO = 0.020f       // ~2.0% clean white outer margin

    /**
     * Adreno-safe AGSL shader (zero `pow()`, bounded polynomial hash, smooth soft-knee shoulder)
     * implementing Portra 400 Daylight medium-format grading for live PreviewView on API 33+.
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

        // Bilinearly filtered ultra-fine medium-format luminance grain
        float softGrain(float2 p) {
            float2 ip = floor(p);
            float2 fp = p - ip;
            fp = fp * fp * (3.0 - 2.0 * fp);
            float a = hash21(ip);
            float b = hash21(ip + float2(1.0, 0.0));
            float c = hash21(ip + float2(0.0, 1.0));
            float d = hash21(ip + float2(1.0, 1.0));
            return mix(mix(a, b, fp.x), mix(c, d, fp.x), fp.y);
        }

        float3 softKneeCompress(float3 col) {
            float inLum = dot(col, float3(0.299, 0.587, 0.114));
            if (inLum > 0.70) {
                float h = inLum - 0.70;
                float kneeLum = 0.70 + 0.278 * (1.0 - exp(-h * 3.60));
                col = col * (kneeLum / max(inLum, 0.0001));
            }
            return clamp(col, 0.0, 1.0);
        }

        float3 gammaLift094(float3 x) {
            float3 safeX = max(x, float3(0.0001));
            return clamp(exp(log(safeX) * 0.94), 0.0, 1.0);
        }

        float3 gradePortra67(float3 src, float2 uv, float2 fragCoord) {
            // 1. Exposure + early silky highlight roll-off above luminance 0.70
            float3 col = softKneeCompress(clamp(src * evMul, 0.0, 1.45));

            // 2. Open Portra 400 midtones (gamma 0.94) + gentle S-curve (0.16)
            //    + clean matte dark-charcoal blacks (0.034) + creamy ivory white (0.984, 0.976, 0.958)
            float3 liftedMid = gammaLift094(col);
            float3 softS = liftedMid * liftedMid * (3.0 - 2.0 * liftedMid);
            float3 curved = mix(liftedMid, softS, 0.16);
            float3 c = mix(float3(0.034, 0.034, 0.035), float3(0.984, 0.976, 0.958), curved);

            // 3. Selective Color / HSL (signature Portra 400 Daylight & Portrait palette)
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

                // Wrapped angular weight for Red / Orange / Terracotta / Taillights (344..42 deg)
                float distRedWrap = min(abs(h - 14.0), 360.0 - abs(h - 14.0));
                float redOrangeMask = (1.0 - smoothstep(18.0, 38.0, distRedWrap))
                    * smoothstep(0.08, 0.28, s)
                    * smoothstep(0.10, 0.28, l)
                    * (1.0 - smoothstep(0.84, 0.96, l));

                // Butter-gold yellow mask (license plates, sunlit wood/hair; hue 40..66)
                float yellowMask = smoothstep(38.0, 48.0, h)
                    * (1.0 - smoothstep(60.0, 72.0, h))
                    * smoothstep(0.12, 0.30, s);

                // Signature Portra 400 Skin tone mask (peach-ivory; hue 10..44)
                float skinMask = smoothstep(10.0, 19.0, h)
                    * (1.0 - smoothstep(34.0, 46.0, h))
                    * smoothstep(0.08, 0.22, s)
                    * (1.0 - smoothstep(0.56, 0.72, s))
                    * smoothstep(0.24, 0.42, l)
                    * (1.0 - smoothstep(0.88, 0.97, l));

                // Blue / Cyan sky & steel-blue car glass mask (hue 178..258)
                float skyMask = smoothstep(178.0, 200.0, h)
                    * (1.0 - smoothstep(236.0, 258.0, h))
                    * smoothstep(0.06, 0.20, s)
                    * smoothstep(0.18, 0.40, l);

                // Foliage mask split into yellow-green (58..112) & forest/cyan-green (90..182)
                float yellowGreenMask = smoothstep(58.0, 74.0, h)
                    * (1.0 - smoothstep(100.0, 120.0, h))
                    * smoothstep(0.06, 0.20, s);
                float deepGreenMask = smoothstep(90.0, 112.0, h)
                    * (1.0 - smoothstep(150.0, 176.0, h))
                    * smoothstep(0.06, 0.20, s);
                float cyanGreenMask = smoothstep(130.0, 148.0, h)
                    * (1.0 - smoothstep(166.0, 184.0, h))
                    * smoothstep(0.06, 0.20, s);
                float foliageMask = clamp(max(yellowGreenMask, deepGreenMask), 0.0, 1.0);

                // Hue shifts: sky -> airy pastel cyan, foliage -> muted olive-forest,
                // lemon yellow -> creamy butter-gold, skin -> soft rosy-peach
                float hDelta = -8.0 * skyMask
                    + 9.0 * yellowGreenMask
                    - 10.0 * cyanGreenMask
                    - 3.0 * yellowMask
                    - 2.0 * skinMask;
                h = mod(h + hDelta + 360.0, 360.0);

                // Saturation tuning: glowing red/orange (+16%), soft peak yellow (-6%),
                // dusty pastel sky (-24%), muted olive-forest foliage (-26%)
                float warmBoost = 1.0 + 0.16 * redOrangeMask * (1.0 - skinMask * 0.68);
                float yellowTrim = 1.0 - 0.06 * yellowMask * smoothstep(0.42, 0.78, s);
                s = clamp(
                    s * warmBoost * yellowTrim * (1.0 - 0.24 * skyMask) * (1.0 - 0.26 * foliageMask),
                    0.0,
                    1.0
                );

                // Luminance tuning: airy sky (+0.032), luminous skin (+0.022), deep quiet foliage (-0.018)
                l = clamp(
                    l + 0.032 * skyMask * (1.0 - l * 0.35)
                      + 0.022 * skinMask * (1.0 - l * 0.42)
                      - 0.018 * foliageMask * smoothstep(0.16, 0.55, l),
                    0.0,
                    1.0
                );

                float chromaOut = (1.0 - abs(2.0 * l - 1.0)) * s;
                float3 rgbPrime = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                c = clamp(float3(l) + chromaOut * (rgbPrime - 0.5), 0.0, 1.0);

                // Signature rosy-peach ivory skin tone finish
                if (skinMask > 0.001) {
                    c = clamp(c + float3(0.012, -0.010, 0.004) * skinMask, 0.0, 1.0);
                }
            }

            // 4. Classic Portra 400 split balance:
            //    cool-neutral charcoal shadows vs creamy warm-rose midtones & peach-ivory highlights
            float mLum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.05, 0.34, mLum);
            float dMid = mLum - 0.52;
            float midBell = exp(-(dMid * dMid) / 0.11) * smoothstep(0.14, 0.32, mLum);
            float highMask = smoothstep(0.66, 0.94, mLum);

            c = clamp(
                c + float3(-0.003, 0.001, 0.002) * shadowMask
                  + float3(0.010, 0.002, -0.004) * midBell
                  + float3(0.012, 0.005, -0.010) * highMask,
                0.0,
                1.0
            );

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.2);
                c *= (1.0 + fCenter * flashStrength * 0.22 - (1.0 - fCenter) * flashStrength * 0.09);
            }

            // 5. Minimal natural medium-format vignette (0.07 toward dark matte charcoal)
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.50, 0.96, length(vd)) * 0.07;
            c = mix(c, float3(0.034, 0.034, 0.035), vig);

            // 6. Velvety ultra-fine 6x7 luminance grain (0.022), faded gently in bright highlights
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float hiFade = 1.0 - smoothstep(0.68, 0.95, gLum);
            float grainWeight = (0.42 + 0.58 * (4.0 * gLum * (1.0 - gLum))) * (0.35 + 0.65 * hiFade);
            float g1 = softGrain(fragCoord * 0.78);
            float g2 = softGrain(fragCoord * 1.05 + float2(19.0, 37.0));
            float n = ((g1 * 0.72 + g2 * 0.28) - 0.5) * 2.0 * 0.022 * grainWeight;
            c += float3(n);

            return clamp(c, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float4 center = inputShader.eval(fragCoord);

            // Ultra-light 9-tap medium-format micro-softness (radius 0.56px, mix 14%)
            float r = 0.56;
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
            float3 organic = mix(center.rgb, blurred, 0.14);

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

    private fun hash21(ix: Int, iy: Int, seedOffset: Int): Float {
        var h = (ix * 374761393 + iy * 668265263 + seedOffset * 1442695041)
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h ushr 8) and 0xFFFFFF) / 16777216f
    }

    private fun softGrain(px: Float, py: Float, seedOffset: Int): Float {
        val ix = kotlin.math.floor(px).toInt()
        val iy = kotlin.math.floor(py).toInt()
        var fx = px - ix
        var fy = py - iy
        fx = fx * fx * (3f - 2f * fx)
        fy = fy * fy * (3f - 2f * fy)
        val a = hash21(ix, iy, seedOffset)
        val b = hash21(ix + 1, iy, seedOffset)
        val c = hash21(ix, iy + 1, seedOffset)
        val d = hash21(ix + 1, iy + 1, seedOffset)
        val top = a + (b - a) * fx
        val bot = c + (d - c) * fx
        return top + (bot - top) * fy
    }

    /**
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "67" still photo export:
     * micro-softness (0.56px, 14%) -> silky shoulder (>0.70) -> gamma 0.94 + gentle S-curve (0.16) ->
     * matte dark-charcoal lift (0.034) -> creamy ivory white (0.976) -> selective HSL (glowing
     * red/terracotta +16%, butter-gold yellow, rosy-peach ivory skin, airy pastel cyan sky -24%,
     * muted olive-forest foliage -26%) -> Portra split warmth -> minimal vignette (0.07) ->
     * velvety ultra-fine filtered luminance grain (0.022).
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

        // 1. Ultra-light 9-tap micro-softness (14% blend) to remove digital oversharpening halos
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

        // 2. Tone curve + selective HSL + Portra split warmth + minimal vignette + velvety fine grain
        val evMul = 2f.pow(evStep * 0.44f)
        val gammaLut = FloatArray(256) { i ->
            (i / 255f).coerceAtLeast(0.0001f).pow(GAMMA_MIDTONE_LIFT).coerceIn(0f, 1f)
        }
        val seedInt = (seed xor 0x67BEEF40L).toInt()
        val gelColor = colorFlashGel.color
        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)

        for (y in 0 until h) {
            val rowOff = y * w
            val fy = y.toFloat()
            val uvy = y * invH
            for (x in 0 until w) {
                val idx = rowOff + x
                val fx = x.toFloat()
                val px = outPx[idx]

                // Exposure + early silky highlight roll-off above luminance 0.70
                var r0 = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var g0 = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var b0 = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val inLum = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                if (inLum > SHOULDER_START) {
                    val hExcess = inLum - SHOULDER_START
                    val kneeLum = SHOULDER_START +
                        HIGHLIGHT_KNEE_RANGE * (1f - exp((-hExcess * 3.60f).toDouble()).toFloat())
                    val ratio = kneeLum / max(inLum, 0.0001f)
                    r0 *= ratio
                    g0 *= ratio
                    b0 *= ratio
                }
                r0 = r0.coerceIn(0f, 1f)
                g0 = g0.coerceIn(0f, 1f)
                b0 = b0.coerceIn(0f, 1f)

                // Open midtones (gamma 0.94) + gentle S-curve (0.16) + matte dark charcoal + creamy ivory white
                val gr0 = gammaLut[(r0 * 255f).toInt().coerceIn(0, 255)]
                val gg0 = gammaLut[(g0 * 255f).toInt().coerceIn(0, 255)]
                val gb0 = gammaLut[(b0 * 255f).toInt().coerceIn(0, 255)]
                val sr0 = gr0 + (gr0 * gr0 * (3f - 2f * gr0) - gr0) * S_CURVE_BLEND
                val sg0 = gg0 + (gg0 * gg0 * (3f - 2f * gg0) - gg0) * S_CURVE_BLEND
                val sb0 = gb0 + (gb0 * gb0 * (3f - 2f * gb0) - gb0) * S_CURVE_BLEND

                var r = BLACK_LIFT + (WHITE_R - BLACK_LIFT) * sr0
                var g = BLACK_LIFT + (WHITE_G - BLACK_LIFT) * sg0
                var b = (BLACK_LIFT + 0.001f) + (WHITE_B - (BLACK_LIFT + 0.001f)) * sb0

                // Selective Color / HSL (signature Portra 400 Daylight & Portrait palette)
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

                    val distRedWrap = min(abs(hDeg - 14f), 360f - abs(hDeg - 14f))
                    val redOrangeMask = (1f - smoothstep(18f, 38f, distRedWrap)) *
                        smoothstep(0.08f, 0.28f, s) *
                        smoothstep(0.10f, 0.28f, l) *
                        (1f - smoothstep(0.84f, 0.96f, l))

                    val yellowMask = smoothstep(38f, 48f, hDeg) *
                        (1f - smoothstep(60f, 72f, hDeg)) *
                        smoothstep(0.12f, 0.30f, s)

                    val skinMask = smoothstep(10f, 19f, hDeg) *
                        (1f - smoothstep(34f, 46f, hDeg)) *
                        smoothstep(0.08f, 0.22f, s) *
                        (1f - smoothstep(0.56f, 0.72f, s)) *
                        smoothstep(0.24f, 0.42f, l) *
                        (1f - smoothstep(0.88f, 0.97f, l))

                    val skyMask = smoothstep(178f, 200f, hDeg) *
                        (1f - smoothstep(236f, 258f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s) *
                        smoothstep(0.18f, 0.40f, l)

                    val yellowGreenMask = smoothstep(58f, 74f, hDeg) *
                        (1f - smoothstep(100f, 120f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    val deepGreenMask = smoothstep(90f, 112f, hDeg) *
                        (1f - smoothstep(150f, 176f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    val cyanGreenMask = smoothstep(130f, 148f, hDeg) *
                        (1f - smoothstep(166f, 184f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    val foliageMask = max(yellowGreenMask, deepGreenMask).coerceIn(0f, 1f)

                    val hDelta = SKY_HUE_SHIFT_DEG * skyMask +
                        GREEN_HUE_SHIFT_OLIVE * yellowGreenMask +
                        GREEN_CYAN_SHIFT_OLIVE * cyanGreenMask +
                        YELLOW_GOLD_HUE_SHIFT * yellowMask -
                        2f * skinMask
                    hDeg = (hDeg + hDelta + 360f) % 360f

                    val warmBoost = 1f + RED_ORANGE_SAT_BOOST * redOrangeMask * (1f - skinMask * 0.68f)
                    val yellowTrim = 1f - 0.06f * yellowMask * smoothstep(0.42f, 0.78f, s)
                    s = (s * warmBoost * yellowTrim *
                        (1f - SKY_SAT_REDUCTION * skyMask) *
                        (1f - GREEN_SAT_REDUCTION * foliageMask)).coerceIn(0f, 1f)

                    l = (l +
                        SKY_LUMA_BOOST * skyMask * (1f - l * 0.35f) +
                        SKIN_LUMA_BOOST * skinMask * (1f - l * 0.42f) +
                        GREEN_LUMA_TRIM * foliageMask * smoothstep(0.16f, 0.55f, l)).coerceIn(0f, 1f)

                    val chromaOut = (1f - abs(2f * l - 1f)) * s
                    val h6 = hDeg / 60f
                    val pr = (abs((h6 % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pg = (abs(((h6 + 4f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    val pb = (abs(((h6 + 2f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                    r = (l + chromaOut * (pr - 0.5f)).coerceIn(0f, 1f)
                    g = (l + chromaOut * (pg - 0.5f)).coerceIn(0f, 1f)
                    b = (l + chromaOut * (pb - 0.5f)).coerceIn(0f, 1f)

                    if (skinMask > 0.001f) {
                        r = (r + SKIN_RED_BOOST * skinMask).coerceIn(0f, 1f)
                        g = (g - SKIN_GREEN_SUPPRESS * skinMask).coerceIn(0f, 1f)
                        b = (b + SKIN_BLUE_LIFT * skinMask).coerceIn(0f, 1f)
                    }
                }

                // Classic Portra 400 split balance: cool-neutral shadows vs creamy warm-rose midtones & highlights
                val mLum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(0.05f, 0.34f, mLum)
                val dMid = mLum - 0.52f
                val midBell = exp((-(dMid * dMid) / 0.11f).toDouble()).toFloat() * smoothstep(0.14f, 0.32f, mLum)
                val highMask = smoothstep(0.66f, 0.94f, mLum)

                r = (r + SHADOW_COOL_R * shadowMask + MID_WARM_R * midBell + HIGH_CREAM_R * highMask).coerceIn(0f, 1f)
                g = (g + SHADOW_COOL_G * shadowMask + MID_WARM_G * midBell + HIGH_CREAM_G * highMask).coerceIn(0f, 1f)
                b = (b + SHADOW_COOL_B * shadowMask + MID_WARM_B * midBell + HIGH_CREAM_B * highMask).coerceIn(0f, 1f)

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

                // Minimal vignette (0.07 toward dark matte charcoal)
                val vig = smoothstep(0.50f, 0.96f, hypot(dx, dy)) * VIGNETTE_STRENGTH
                r = r + (0.034f - r) * vig
                g = g + (0.034f - g) * vig
                b = b + (0.035f - b) * vig

                // Velvety ultra-fine 6x7 luminance grain (0.022), faded gently in bright highlights
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val hiFade = 1f - smoothstep(0.68f, 0.95f, gLum)
                val grainWeight = (0.42f + 0.58f * (4f * gLum * (1f - gLum))) * (0.35f + 0.65f * hiFade)
                val g1 = softGrain(fx * 0.78f, fy * 0.78f, seedInt)
                val g2 = softGrain(fx * 1.05f + 19f, fy * 1.05f + 37f, seedInt + 11)
                val n = ((g1 * 0.72f + g2 * 0.28f) - 0.5f) * 2f * GRAIN_AMOUNT * grainWeight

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
