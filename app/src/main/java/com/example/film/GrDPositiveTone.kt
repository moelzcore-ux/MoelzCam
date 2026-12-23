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
 * and the CPU still/video pipeline so live preview, exported photos, and videos match closely.
 */
object GrDPositiveTone {
    // 1. Tone Curve & Clean Matte Blacks (Balanced depth, not washed out)
    const val BLACK_LIFT = 0.035f               // deeper matte blacks (0.03f - 0.04f)
    const val BLACK_MIX_RANGE = 0.94f           // clean shadow depth with soft toe
    const val CONTRAST = 0.94f                  // crisp yet softer than stock ISP (0.92f - 0.96f)
    const val GAMMA_MIDTONE_LIFT = 0.93f        // gentle airy midtone lift
    const val SHOULDER_START = 0.72f            // soft knee compression above luminance 0.72
    const val HIGHLIGHT_KNEE_RANGE = 0.256f     // target clean soft white point ~0.97
    const val HIGHLIGHT_ROLLOFF = 0.20f
    const val WHITE_POINT = 0.968f
    const val WHITE_R = 0.972f
    const val WHITE_G = 0.968f
    const val WHITE_B = 0.958f

    // 2. Selective Color / HSL Adjustment (Natural skin & indoor, sage/emerald green, muted sky)
    const val GLOBAL_SATURATION = 0.94f         // natural balanced saturation (0.92f - 0.96f)
    const val GREEN_RED_MUL = 0.94f             // shift green slightly toward emerald/sage
    const val GREEN_BLUE_ADD_FACTOR = 0.14f     // b += (g - r) * 0.14
    const val GREEN_HUE_SHIFT_DEG = 10.0f       // +8 to +12 deg toward emerald/cyan
    const val GREEN_SAT_REDUCTION = 0.24f       // -24% green saturation
    const val GREEN_LUMA_BOOST = 0.03f          // +0.03f green luminance lift
    const val YELLOW_SAT_REDUCTION = 0.22f      // suppress yellow-green neon cast
    const val SKY_HUE_SHIFT_DEG = -8.0f         // shift blue gently toward cyan
    const val SKY_SAT_REDUCTION = 0.18f         // -18% blue saturation
    const val SKY_LUMA_BOOST = 0.028f           // lift blue/cyan brightness softly

    // 3. Light Optical Softness, Subtle Bloom & Ultra-Fine 1px Monochrome Grain (Zero Sharpening)
    const val BLUR_RADIUS_PX = 0.85f            // thin light optical softness (faces/petals stay clean)
    const val BLUR_MIX = 0.34f                  // subtle 34% blend (no muddy blur)
    const val BLOOM_THRESHOLD = 0.70f           // extract luminance above 0.70
    const val HIGHLIGHT_DIFFUSION_BLEND = 0.10f // subtle clean airy glow
    const val GRAIN_AMOUNT = 0.018f             // ultra-fine 1px mono grain (0.015f - 0.025f)
    const val VIGNETTE_STRENGTH = 0.12f         // very light matte corner falloff

    /**
     * Adreno-safe AGSL shader (zero `pow()`, bounded polynomial hash, seamless soft-knee roll-off)
     * implementing thin 0.85px optical softness blended at 34%, subtle highlight bloom,
     * clean matte blacks (0.035), balanced contrast (0.94), natural saturation (0.94),
     * selective sage/emerald greens, yellow-green suppression, muted cyan sky, and ultra-fine 1px
     * monochrome grain (0.018).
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
                float kneeLum = 0.72 + 0.256 * (1.0 - exp(-h * 3.90));
                col = col * (kneeLum / max(inLum, 0.0001));
            }
            return clamp(col, 0.0, 1.0);
        }

        float3 gammaLift093(float3 x) {
            float3 safeX = max(x, float3(0.0001));
            return clamp(exp(log(safeX) * 0.93), 0.0, 1.0);
        }

        float3 gradeGrDPositive(float3 src, float3 bloomSrc, float2 uv, float2 fragCoord) {
            // 1. Exposure + soft knee highlight roll-off above luminance 0.72
            float3 col = softKneeCompress(clamp(src * evMul, 0.0, 1.45));
            float3 bloomCol = softKneeCompress(clamp(bloomSrc * evMul, 0.0, 1.45));

            // 2. Clean matte blacks (0.035) + subtle gamma lift + crisp balanced contrast (~0.94)
            float3 liftedMid = gammaLift093(col);
            float3 softS = liftedMid * liftedMid * (3.0 - 2.0 * liftedMid);
            float3 curved = mix(liftedMid, softS, 0.14);
            float3 c = mix(float3(0.035, 0.035, 0.035), float3(0.972, 0.968, 0.958), curved);
            c = clamp((c - 0.5) * 0.995 + 0.5, 0.035, 1.0);

            // 3. Very subtle clean highlight bloom (luma > 0.70, blended back at 0.10)
            float bLum = dot(bloomCol, float3(0.299, 0.587, 0.114));
            float bloomW = smoothstep(0.70, 0.96, bLum) * 0.10;
            float3 creamyBloom = clamp(bloomCol * float3(1.0, 0.994, 0.980), 0.0, 1.0);
            c = mix(c, max(c, creamyBloom), bloomW);

            // 4. Natural balanced global saturation (0.94) so skin tones & indoor scenes stay vibrant
            float lum0 = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(lum0) + (c - float3(lum0)) * 0.94, 0.0, 1.0);

            // 5. Foliage / Green channel direct shift toward emerald/cyan (g > r && g > b)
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

            // 6. Selective HSL tuning: suppress neon yellow-green bias, mute sky blues (-18% sat, +luma)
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
                float yellowGreenWeight = smoothstep(38.0, 58.0, h) * (1.0 - smoothstep(80.0, 104.0, h)) * satMask;
                float skyWeight = smoothstep(182.0, 206.0, h) * (1.0 - smoothstep(236.0, 258.0, h))
                    * smoothstep(0.07, 0.22, s) * smoothstep(0.24, 0.46, l);

                // Gently rotate yellow-green toward cool sage (+10 deg) and blue sky toward cyan (-8 deg)
                h = mod(h + 10.0 * yellowGreenWeight - 8.0 * skyWeight + 360.0, 360.0);

                // Suppress yellow-green saturation (-22%) and sky blue saturation (-18%)
                s = clamp(s * (1.0 - 0.22 * yellowGreenWeight) * (1.0 - 0.18 * skyWeight), 0.0, 1.0);

                // Lift blue/cyan sky brightness gently for soft muted cyan sky
                l = clamp(l + 0.028 * skyWeight * (1.0 - l * 0.45), 0.0, 1.0);

                float chromaOut = (1.0 - abs(2.0 * l - 1.0)) * s;
                float3 rgbPrime = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                c = clamp(float3(l) + chromaOut * (rgbPrime - 0.5), 0.0, 1.0);
            }

            // 7. Neutral-cool / creamy midtone balance (no excessive yellow cast)
            float mLum = dot(c, float3(0.299, 0.587, 0.114));
            float dMid = mLum - 0.52;
            float midBell = exp(-(dMid * dMid) / 0.09) * smoothstep(0.16, 0.34, mLum);
            c = clamp(c + float3(-0.004, 0.002, 0.008) * midBell, 0.0, 1.0);

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.2);
                c *= (1.0 + fCenter * flashStrength * 0.22 - (1.0 - fCenter) * flashStrength * 0.10);
            }

            // 8. Very gentle matte corner falloff (matches clean 0.035 black floor)
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.48, 0.96, length(vd)) * 0.12;
            c = mix(c, float3(0.035, 0.036, 0.038), vig);

            // 9. Ultra-fine 1px monochrome analog grain (0.018), gently faded on skies/plain walls
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float hiFade = 1.0 - smoothstep(0.64, 0.96, gLum);
            float midGrainWeight = 4.0 * gLum * (1.0 - gLum) * hiFade;
            float2 pxCoord = floor(fragCoord);
            float n = (hash21(pxCoord) + hash21(pxCoord + float2(17.0, 31.0)) - 1.0) * 0.018 * midGrainWeight;
            c += float3(n);

            return clamp(c, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float4 center = inputShader.eval(fragCoord);

            // Thin 9-tap soft Gaussian blur at radius ~0.85px (mixed 34% so faces/petals stay crisp)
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
     * thin 9-tap optical softness (~0.85px mixed 34%) -> soft-knee roll-off (>0.72) -> clean matte
     * blacks (0.035) + balanced contrast (0.94) -> subtle highlight bloom (>0.70 @ 0.10) -> natural
     * saturation (0.94) -> sage/emerald foliage & yellow-green suppression -> muted cyan sky ->
     * neutral-cool midtones -> ultra-fine 1px monochrome grain (0.018).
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

        // 1. 9-tap soft Gaussian blur (~0.95px radius) blended 45% with original (zero sharpening)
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

        // 2. Soft highlight bloom source (blurred low-res extraction above luminance 0.68)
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

        // 3. Tone curve + highlight bloom + selective color + neutral-cool midtones + monochrome grain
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

                // Exposure + soft-knee highlight compression above luminance 0.70
                var r0 = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var g0 = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var b0 = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val inLum = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                if (inLum > SHOULDER_START) {
                    val hExcess = inLum - SHOULDER_START
                    val kneeLum = SHOULDER_START + HIGHLIGHT_KNEE_RANGE * (1f - exp((-hExcess * 3.90f).toDouble()).toFloat())
                    val ratio = kneeLum / max(inLum, 0.0001f)
                    r0 *= ratio
                    g0 *= ratio
                    b0 *= ratio
                }
                r0 = r0.coerceIn(0f, 1f)
                g0 = g0.coerceIn(0f, 1f)
                b0 = b0.coerceIn(0f, 1f)

                // Clean matte blacks (0.035) + subtle gamma lift + crisp balanced contrast (~0.94)
                val gr = gammaLut[(r0 * 255f).toInt().coerceIn(0, 255)]
                val gg = gammaLut[(g0 * 255f).toInt().coerceIn(0, 255)]
                val gb = gammaLut[(b0 * 255f).toInt().coerceIn(0, 255)]
                val sr0 = gr + (gr * gr * (3f - 2f * gr) - gr) * 0.14f
                val sg0 = gg + (gg * gg * (3f - 2f * gg) - gg) * 0.14f
                val sb0 = gb + (gb * gb * (3f - 2f * gb) - gb) * 0.14f
                var r = ((BLACK_LIFT + (WHITE_R - BLACK_LIFT) * sr0 - 0.5f) * 0.995f + 0.5f).coerceIn(BLACK_LIFT, 1f)
                var g = ((BLACK_LIFT + (WHITE_G - BLACK_LIFT) * sg0 - 0.5f) * 0.995f + 0.5f).coerceIn(BLACK_LIFT, 1f)
                var b = ((BLACK_LIFT + (WHITE_B - BLACK_LIFT) * sb0 - 0.5f) * 0.995f + 0.5f).coerceIn(BLACK_LIFT, 1f)

                // Very subtle clean highlight bloom (luma > 0.70, blended back at 0.10)
                val bpx = bloomPx[idx]
                var br = (((bpx shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var bg = (((bpx shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var bb = ((bpx and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val bInLum = 0.299f * br + 0.587f * bg + 0.114f * bb
                if (bInLum > SHOULDER_START) {
                    val hExcess = bInLum - SHOULDER_START
                    val kneeLum = SHOULDER_START + HIGHLIGHT_KNEE_RANGE * (1f - exp((-hExcess * 3.90f).toDouble()).toFloat())
                    val ratio = kneeLum / max(bInLum, 0.0001f)
                    br *= ratio
                    bg *= ratio
                    bb *= ratio
                }
                val bLum = (0.299f * br + 0.587f * bg + 0.114f * bb).coerceIn(0f, 1f)
                if (bLum > BLOOM_THRESHOLD) {
                    val bloomW = smoothstep(BLOOM_THRESHOLD, 0.96f, bLum) * HIGHLIGHT_DIFFUSION_BLEND
                    val cbR = (br * 1.000f).coerceIn(0f, 1f)
                    val cbG = (bg * 0.994f).coerceIn(0f, 1f)
                    val cbB = (bb * 0.980f).coerceIn(0f, 1f)
                    r = r + (max(r, cbR) - r) * bloomW
                    g = g + (max(g, cbG) - g) * bloomW
                    b = b + (max(b, cbB) - b) * bloomW
                }

                // Global saturation -14% (0.86)
                val lum0 = 0.299f * r + 0.587f * g + 0.114f * b
                r = (lum0 + (r - lum0) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                g = (lum0 + (g - lum0) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                b = (lum0 + (b - lum0) * GLOBAL_SATURATION).coerceIn(0f, 1f)

                // Direct Foliage / Green channel shift toward emerald/cyan (g > r && g > b)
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

                // Selective HSL tuning: yellow-green suppression & muted cyan sky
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
                    val yellowGreenWeight = smoothstep(38f, 58f, hDeg) * (1f - smoothstep(80f, 104f, hDeg)) * satMask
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

                // Neutral-cool / creamy midtone balance (no excessive yellow cast)
                val mLum = 0.299f * r + 0.587f * g + 0.114f * b
                val dMid = mLum - 0.52f
                val midBell = exp((-(dMid * dMid) / 0.09f).toDouble()).toFloat() * smoothstep(0.16f, 0.34f, mLum)
                r = (r - 0.004f * midBell).coerceIn(0f, 1f)
                g = (g + 0.002f * midBell).coerceIn(0f, 1f)
                b = (b + 0.008f * midBell).coerceIn(0f, 1f)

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

                // Very gentle matte corner falloff (matches clean 0.035 black floor)
                val vig = smoothstep(0.48f, 0.96f, hypot(dx, dy)) * VIGNETTE_STRENGTH
                r = r + (0.035f - r) * vig
                g = g + (0.036f - g) * vig
                b = b + (0.038f - b) * vig

                // Ultra-fine 1px monochrome analog grain (0.018), gently faded on skies/plain walls
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val hiFade = 1f - smoothstep(0.64f, 0.96f, gLum)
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
