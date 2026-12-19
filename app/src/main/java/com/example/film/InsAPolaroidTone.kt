package com.example.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.model.ColorFlashGel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Single source of truth for the INS A ("MEXICAN FOOD" scanned Polaroid) v2 look.
 * Both the real-time AGSL PreviewView shader (API 33+) and the final CPU export pipeline
 * share the same tone curve, color separation, optical softness + subtle CA, clumpy grain,
 * and smooth borderless chemical washes. The paper frame is added ONLY on final photo export.
 */
object InsAPolaroidTone {
    // 1. Calibrated Instant Curve (removes grey-brown veil & restores facial/object depth)
    const val CONTRAST = 0.87f             // target 0.84 - 0.90
    const val BLACK_LIFT = 0.075f          // target 0.06 - 0.09
    const val WHITE_POINT = 0.945f         // target 0.93 - 0.96
    const val HIGHLIGHT_ROLLOFF = 0.24f    // gentle analog shoulder above 0.58
    const val SHOULDER_START = 0.58f
    const val MIDTONE_CONTRAST = 0.14f     // local depth so faces/hair never go flat

    // Deepest darks stay rich dark brown-black; shadow floor lifts softly to ~0.075
    const val DEEP_BLACK_R = 0.048f
    const val DEEP_BLACK_G = 0.038f
    const val DEEP_BLACK_B = 0.034f

    const val LIFT_R = 0.088f
    const val LIFT_G = 0.072f
    const val LIFT_B = 0.062f

    // Faded cream ceiling RGB (~0.945 luminance)
    const val WHITE_R = 0.955f
    const val WHITE_G = 0.942f
    const val WHITE_B = 0.918f

    // 2. Restored Color Separation & Skin Protection
    const val GLOBAL_SATURATION = 0.82f    // target 0.78 - 0.85
    const val SKIN_SAT_BOOST = 1.10f       // +10% warm natural skin saturation

    // 3. Subtle Split Tone (no uniform sepia cast)
    const val SHADOW_TINT_R = 0.306f       // #4E382C thin warm brown
    const val SHADOW_TINT_G = 0.220f
    const val SHADOW_TINT_B = 0.173f
    const val SHADOW_TINT_STRENGTH = 0.16f

    const val MID_TINT_R = 0.925f          // #ECE0CA light cream
    const val MID_TINT_G = 0.878f
    const val MID_TINT_B = 0.792f
    const val MID_TINT_STRENGTH = 0.06f

    const val HIGH_TINT_R = 0.894f         // #E4F0EA thin cyan-cream
    const val HIGH_TINT_G = 0.941f
    const val HIGH_TINT_B = 0.918f
    const val HIGH_TINT_STRENGTH = 0.10f

    // 4. Delicate Smooth Edge/Vertical Cast (top teal-cyan, bottom warm pink-cream)
    const val TOP_CAST_STRENGTH = 0.026f
    const val BOTTOM_CAST_STRENGTH = 0.028f

    // 5. Optical Instant Softness, Subtle CA, Cream Glow, Clumpy Grain & Uneven Vignette
    const val SOFTNESS_BLEND = 0.30f       // target 25% - 35% blur mix
    const val CHROMATIC_ABERRATION_PX = 1.35f
    const val CREAM_GLOW_THRESHOLD = 0.76f
    const val CREAM_GLOW_ALPHA = 0.13f
    const val GRAIN_AMOUNT = 0.095f        // clumpy uneven grain, stronger in shadow/midtone
    const val VIGNETTE_STRENGTH = 0.20f
    const val VIGNETTE_CENTER_X = 0.49f
    const val VIGNETTE_CENTER_Y = 0.51f

    // 6. Scanned Polaroid Frame (#E9F1EF greenish off-white paper)
    const val FRAME_PAPER_COLOR: Int = 0xFFE9F1EF.toInt()
    const val FRAME_BORDER_LINE_COLOR: Int = 0x7AB0BCBA.toInt()
    const val FRAME_SIDE_RATIO = 0.068f
    const val FRAME_TOP_RATIO = 0.070f
    const val FRAME_BOTTOM_RATIO = 0.230f

    /**
     * Exact AGSL shader shared with [gradePixelRgb] and [applyFullFrameAnalogSoftness].
     * Uses Adreno-safe bounded hashes (no `sin` overflow, no `pow(0.0, exp)` NaN) and
     * continuous `smoothstep` hue masks so corner cyan box leaks cannot occur.
     */
    val AGSL_SHADER: String = """
        uniform shader inputShader;
        uniform float2 resolution;
        uniform float evMul;
        uniform float flashStrength;
        uniform float gelMix;
        uniform float3 gelColor;

        float hash21(float2 p) {
            float2 wp = mod(floor(p), 512.0);
            float2 q = fract(wp * float2(0.1031, 0.1030));
            q += dot(q, q.yx + 33.33);
            return fract((q.x + q.y) * q.x);
        }

        float valueNoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float3 applyInsATone(float3 src, float2 uv, float2 fragCoord) {
            float3 col = clamp(src * evMul, 0.0, 1.45);

            // Soft analog highlight roll-off above 0.58
            float3 excess = max(col - 0.58, 0.0);
            float3 rolled = clamp(col - excess * 0.336 * (excess / (excess + 0.30)), 0.0, 1.0);

            // Calibrated instant curve (contrast = 0.87) with deep-toe protection for dark hair/eyes
            float3 linT = clamp((rolled - 0.5) * 0.87 + 0.5, 0.0, 1.0);
            float3 smoothT = rolled * rolled * (3.0 - 2.0 * rolled);
            float3 bodyT = linT * 0.56 + smoothT * 0.44;
            float3 toeMask = smoothstep(0.0, 0.18, rolled);
            float3 curved = clamp(mix(rolled * 0.65, bodyT, toeMask), 0.0, 1.0);

            float3 deepBlack = float3(0.048, 0.038, 0.034);
            float3 liftRgb = float3(0.088, 0.072, 0.062);
            float3 whiteRgb = float3(0.955, 0.942, 0.918);
            float3 floorRgb = mix(deepBlack, liftRgb, toeMask);
            float3 c = mix(floorRgb, whiteRgb, curved);

            // Local/midtone contrast so faces, hair & objects keep depth (no washed-out veil)
            float midLum = dot(c, float3(0.299, 0.587, 0.114));
            float dMidL = midLum - 0.44;
            float midBell = exp(-(dMidL * dMidL) / 0.12);
            c = clamp(c + (c - float3(0.44)) * (0.14 * midBell), 0.0, 1.0);

            // Global color separation (saturation = 0.82)
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(lum) + (c - float3(lum)) * 0.82, 0.0, 1.0);

            // Smooth continuous selective HSL separation (no hard threshold jumps)
            float r = c.r;
            float g = c.g;
            float b = c.b;
            float maxC = max(r, max(g, b));
            float minC = min(r, min(g, b));
            float chroma = maxC - minC;

            // Warm natural skin protection + 10% saturation boost
            float skinMask = smoothstep(0.015, 0.065, r - g)
                * (1.0 - smoothstep(0.22, 0.36, r - g))
                * smoothstep(-0.01, 0.045, g - b)
                * smoothstep(0.14, 0.28, lum)
                * (1.0 - smoothstep(0.76, 0.90, lum));
            if (skinMask > 0.001) {
                float skLum = dot(c, float3(0.299, 0.587, 0.114));
                float3 skSat = float3(skLum) + (c - float3(skLum)) * (1.0 + 0.10 * skinMask);
                skSat += float3(0.014, 0.004, -0.008) * skinMask;
                c = clamp(skSat, 0.0, 1.0);
            }

            // Sky blue -> cyan-grey
            float blueDom = smoothstep(0.02, 0.11, b - r)
                * smoothstep(-0.04, 0.05, b - g)
                * clamp((b - r) / 0.40, 0.0, 1.0);
            if (blueDom > 0.001) {
                float sl = dot(c, float3(0.299, 0.587, 0.114));
                c.r = mix(c.r, sl + 0.012, 0.26 * blueDom);
                c.g = clamp(c.g + 0.040 * blueDom, 0.0, 1.0);
                c.b = mix(c.b, sl + 0.022, 0.22 * blueDom);
            }

            // Clouds / bright near-neutral highlights -> delicate pink cast
            float cloudMask = smoothstep(0.68, 0.84, lum) * (1.0 - smoothstep(0.05, 0.15, chroma));
            if (cloudMask > 0.001) {
                c += float3(0.018, -0.005, 0.009) * cloudMask;
            }

            // Lively faded orange-red (protects reds from turning brown)
            float redDom = smoothstep(0.11, 0.25, r - g)
                * smoothstep(0.12, 0.26, r - b)
                * clamp((r - max(g, b)) / 0.40, 0.0, 1.0);
            if (redDom > 0.001) {
                float rl = dot(c, float3(0.299, 0.587, 0.114));
                c = mix(c, float3(rl), 0.08 * redDom);
                c += float3(-0.008, 0.050, 0.008) * redDom;
            }

            // Yellow -> warm mustard
            float yDom = smoothstep(0.06, 0.16, min(r, g) - b)
                * (1.0 - smoothstep(0.05, 0.16, abs(r - g)))
                * clamp((min(r, g) - b) / 0.38, 0.0, 1.0);
            if (yDom > 0.001) {
                float yl = dot(c, float3(0.299, 0.587, 0.114));
                c = mix(c, float3(yl), 0.12 * yDom);
                c += float3(-0.018, -0.036, 0.014) * yDom;
            }

            // Green -> sage
            float gDom = smoothstep(0.02, 0.10, g - r)
                * smoothstep(0.02, 0.10, g - b)
                * clamp((g - max(r, b)) / 0.34, 0.0, 1.0);
            if (gDom > 0.001) {
                float gl = dot(c, float3(0.299, 0.587, 0.114));
                c = mix(c, float3(gl), 0.25 * gDom);
                c += float3(0.018, 0.006, 0.022) * gDom;
            }

            // Brown / wood stays warm
            float woodMask = smoothstep(0.01, 0.06, r - g)
                * smoothstep(0.01, 0.06, g - b)
                * smoothstep(0.14, 0.24, lum)
                * (1.0 - smoothstep(0.50, 0.66, lum))
                * smoothstep(0.04, 0.12, r - b)
                * (1.0 - smoothstep(0.30, 0.42, r - b));
            if (woodMask > 0.001) {
                c += float3(0.022, 0.008, -0.014) * woodMask;
            }

            c = clamp(c, 0.0, 1.0);

            // Subtle split tone: shadow warm brown (gated off deepest blacks), light cream mid, thin cyan-cream highlight
            float tLum = dot(c, float3(0.299, 0.587, 0.114));
            float invLum = clamp(1.0 - tLum, 0.0, 1.0);
            float shGate = smoothstep(0.04, 0.16, tLum);
            float shW = shGate * invLum * invLum * 0.16;
            c = mix(c, float3(0.306, 0.220, 0.173), shW);

            float dMid = tLum - 0.50;
            float midW = exp(-(dMid * dMid) / 0.09) * 0.06;
            c = mix(c, float3(0.925, 0.878, 0.792), midW);

            float hiW = tLum * tLum * 0.10;
            c = mix(c, float3(0.894, 0.941, 0.918), hiW);

            // Smooth borderless top teal-cyan / bottom warm pink-cream cast + ultra-soft low-freq wash
            float topT = clamp(1.0 - uv.y, 0.0, 1.0);
            float botT = clamp(uv.y, 0.0, 1.0);
            c += float3(-0.014, 0.008, 0.014) * (topT * topT);
            c += float3(0.018, 0.004, 0.008) * (botT * botT);
            float chemWave = cos(uv.x * 4.3 + uv.y * 2.9);
            c += float3(0.007 * chemWave, -0.002 * chemWave, -0.006 * chemWave);

            // Soft cream highlight glow (never red halation)
            float glowLum = dot(c, float3(0.299, 0.587, 0.114));
            float gw = smoothstep(0.76, 0.96, glowLum) * 0.085;
            c = mix(c, float3(0.985, 0.945, 0.865), gw);

            // Optional color flash gel
            if (gelMix > 0.001) {
                float2 gd = uv - float2(0.5, 0.5);
                float gCenter = exp(-dot(gd, gd) * 4.8);
                c = mix(c, gelColor, gelMix * (0.4 + 0.6 * gCenter));
            }

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.8);
                c *= (1.0 + fCenter * flashStrength * 0.24 - (1.0 - fCenter) * flashStrength * 0.12);
            }

            // Subtle uneven edge vignette
            float2 vd = float2((uv.x - 0.49) * 1.04, (uv.y - 0.51) * 0.96);
            float vDist = length(vd);
            float vig = smoothstep(0.48, 0.96, vDist) * 0.20;
            c = mix(c, float3(0.14, 0.11, 0.10), vig);

            // Clumpy uneven grain: stronger in shadow/midtone, delicate in highlights
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float dG = gLum - 0.36;
            float gWeight = (1.0 - smoothstep(0.46, 0.94, gLum) * 0.76) * (0.68 + 0.44 * exp(-(dG * dG) / 0.16));
            float clumpMod = 0.58 + 0.84 * valueNoise(fragCoord * 0.22);
            float coarseN = valueNoise(fragCoord * 0.52) - 0.5;
            float fineN = hash21(fragCoord) - 0.5;
            float grain = (coarseN * 0.60 + fineN * 0.40) * clumpMod * gWeight * 0.044;
            c += float3(grain, grain * 0.97, grain * 1.03);

            return clamp(c, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float4 center = inputShader.eval(fragCoord);

            // Very subtle radial optical chromatic aberration (stronger toward outer edges)
            float2 radial = uv - float2(0.5, 0.5);
            float r2 = dot(radial, radial);
            float2 caOff = radial * (2.7 * r2);
            float3 caSample = float3(
                inputShader.eval(fragCoord + caOff).r,
                center.g,
                inputShader.eval(fragCoord - caOff).b
            );
            float3 caBase = mix(center.rgb, caSample, 0.75);

            // 8-tap optical instant softness (30% blur mix, zero sharpening)
            float2 ax = float2(1.65, 1.65);
            float2 dg = float2(1.20, 1.20);
            float3 soft = (
                inputShader.eval(fragCoord + float2(ax.x, 0.0)).rgb +
                inputShader.eval(fragCoord - float2(ax.x, 0.0)).rgb +
                inputShader.eval(fragCoord + float2(0.0, ax.y)).rgb +
                inputShader.eval(fragCoord - float2(0.0, ax.y)).rgb +
                inputShader.eval(fragCoord + float2(dg.x, dg.y)).rgb +
                inputShader.eval(fragCoord + float2(-dg.x, dg.y)).rgb +
                inputShader.eval(fragCoord + float2(dg.x, -dg.y)).rgb +
                inputShader.eval(fragCoord + float2(-dg.x, -dg.y)).rgb
            ) * 0.125;
            float3 base = mix(caBase, soft, 0.30);

            return half4(applyInsATone(base, uv, fragCoord), 1.0);
        }
    """.trimIndent()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createRuntimeShader(
        width: Float,
        height: Float,
        evStep: Float,
        flashStrength: Float = 0f,
        colorFlashGel: ColorFlashGel = ColorFlashGel.NONE
    ): RuntimeShader {
        val shader = RuntimeShader(AGSL_SHADER)
        shader.setFloatUniform("resolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.42f))
        shader.setFloatUniform("flashStrength", flashStrength)
        val gelColor = colorFlashGel.color
        if (gelColor != null) {
            shader.setFloatUniform("gelMix", 0.24f)
            shader.setFloatUniform("gelColor", gelColor.red, gelColor.green, gelColor.blue)
        } else {
            shader.setFloatUniform("gelMix", 0f)
            shader.setFloatUniform("gelColor", 0f, 0f, 0f)
        }
        return shader
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Exact CPU pixel-level counterpart to [AGSL_SHADER] used when exporting final INS A photos.
     * Features calibrated curve, midtone depth, skin +10% protection, smooth HSL separation,
     * and multi-scale clumpy uneven grain (stronger in shadows/midtones, weaker in highlights).
     */
    fun applyFinalToneAndGrain(
        src: Bitmap,
        evStep: Float,
        flashStrength: Float,
        colorFlashGel: ColorFlashGel,
        seed: Long
    ): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val evMul = 2f.pow(evStep * 0.42f)
        val gelColor = colorFlashGel.color
        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)

        // Precompute calibrated instant curve LUT with deep-toe protection
        val curvedLut = FloatArray(256)
        val toeLut = FloatArray(256)
        for (i in 0..255) {
            val col = (i / 255f * evMul).coerceIn(0f, 1.45f)
            val excess = max(col - SHOULDER_START, 0f)
            val rolled = (col - excess * 0.336f * (excess / (excess + 0.30f))).coerceIn(0f, 1f)
            val linT = ((rolled - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
            val smoothT = rolled * rolled * (3f - 2f * rolled)
            val bodyT = linT * 0.56f + smoothT * 0.44f
            val toe = smoothstep(0f, 0.18f, rolled)
            toeLut[i] = toe
            curvedLut[i] = ((rolled * 0.65f) * (1f - toe) + bodyT * toe).coerceIn(0f, 1f)
        }

        // Precompute smooth borderless vertical cast per row
        val rowCastR = FloatArray(h)
        val rowCastG = FloatArray(h)
        val rowCastB = FloatArray(h)
        for (y in 0 until h) {
            val uvy = y * invH
            val topT = (1f - uvy).coerceIn(0f, 1f)
            val botT = uvy.coerceIn(0f, 1f)
            val topW = topT * topT
            val botW = botT * botT
            rowCastR[y] = -0.014f * topW + 0.018f * botW
            rowCastG[y] = 0.008f * topW + 0.004f * botW
            rowCastB[y] = 0.014f * topW + 0.008f * botW
        }

        // Multi-scale clumpy grain maps (coarse 4px + medium 2px clumps)
        var rngState = (seed xor 0x5DEECE66DL).toInt()
        fun nextUnitFloat(): Float {
            rngState = rngState * 1664525 + 1013904223
            return ((rngState ushr 8) and 0xFFFFFF) / 16777216f
        }

        val cw = ((w + 3) / 4) + 2
        val ch = ((h + 3) / 4) + 2
        val coarseMap = FloatArray(cw * ch) {
            nextUnitFloat()
        }

        val mw = ((w + 1) / 2) + 2
        val mh = ((h + 1) / 2) + 2
        val medMap = FloatArray(mw * mh) {
            (nextUnitFloat() + nextUnitFloat() - 1f) * 0.5f
        }

        for (y in 0 until h) {
            val rowOff = y * w
            val uvy = y * invH
            val rc = rowCastR[y]
            val gc = rowCastG[y]
            val bc = rowCastB[y]

            val cyF = y * 0.25f
            val cy0 = cyF.toInt()
            val cyFrac = cyF - cy0
            val cRow0 = cy0 * cw
            val cRow1 = (cy0 + 1) * cw

            val myF = y * 0.5f
            val my0 = myF.toInt()
            val myFrac = myF - my0
            val mRow0 = my0 * mw
            val mRow1 = (my0 + 1) * mw

            for (x in 0 until w) {
                val idx = rowOff + x
                val px = pixels[idx]

                val ir = (px shr 16) and 0xFF
                val ig = (px shr 8) and 0xFF
                val ib = px and 0xFF

                val cr = curvedLut[ir]
                val cg = curvedLut[ig]
                val cb = curvedLut[ib]

                val tr = toeLut[ir]
                val tg = toeLut[ig]
                val tb = toeLut[ib]

                val floorR = DEEP_BLACK_R + (LIFT_R - DEEP_BLACK_R) * tr
                val floorG = DEEP_BLACK_G + (LIFT_G - DEEP_BLACK_G) * tg
                val floorB = DEEP_BLACK_B + (LIFT_B - DEEP_BLACK_B) * tb

                var r = floorR + (WHITE_R - floorR) * cr
                var g = floorG + (WHITE_G - floorG) * cg
                var b = floorB + (WHITE_B - floorB) * cb

                // Midtone/local contrast so faces, hair & objects keep depth
                val midLum = 0.299f * r + 0.587f * g + 0.114f * b
                val dMidL = midLum - 0.44f
                val midBell = exp((-(dMidL * dMidL) / 0.12f).toDouble()).toFloat()
                val mc = MIDTONE_CONTRAST * midBell
                r = (r + (r - 0.44f) * mc).coerceIn(0f, 1f)
                g = (g + (g - 0.44f) * mc).coerceIn(0f, 1f)
                b = (b + (b - 0.44f) * mc).coerceIn(0f, 1f)

                // Global color separation (0.82)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                r = (lum + (r - lum) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                g = (lum + (g - lum) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                b = (lum + (b - lum) * GLOBAL_SATURATION).coerceIn(0f, 1f)

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val chroma = maxC - minC

                // Skin tone warm natural protection + 10% saturation boost
                val skinMask = smoothstep(0.015f, 0.065f, r - g) *
                    (1f - smoothstep(0.22f, 0.36f, r - g)) *
                    smoothstep(-0.01f, 0.045f, g - b) *
                    smoothstep(0.14f, 0.28f, lum) *
                    (1f - smoothstep(0.76f, 0.90f, lum))
                if (skinMask > 0.001f) {
                    val skLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val boost = 1f + (SKIN_SAT_BOOST - 1f) * skinMask
                    r = (skLum + (r - skLum) * boost + 0.014f * skinMask).coerceIn(0f, 1f)
                    g = (skLum + (g - skLum) * boost + 0.004f * skinMask).coerceIn(0f, 1f)
                    b = (skLum + (b - skLum) * boost - 0.008f * skinMask).coerceIn(0f, 1f)
                }

                // Sky blue -> cyan-grey
                val blueDom = smoothstep(0.02f, 0.11f, b - r) *
                    smoothstep(-0.04f, 0.05f, b - g) *
                    ((b - r) / 0.40f).coerceIn(0f, 1f)
                if (blueDom > 0.001f) {
                    val sl = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (r + (sl + 0.012f - r) * (0.26f * blueDom)).coerceIn(0f, 1f)
                    g = (g + 0.040f * blueDom).coerceIn(0f, 1f)
                    b = (b + (sl + 0.022f - b) * (0.22f * blueDom)).coerceIn(0f, 1f)
                }

                // Clouds / bright near-neutral highlights -> delicate pink cast
                val cloudMask = smoothstep(0.68f, 0.84f, lum) * (1f - smoothstep(0.05f, 0.15f, chroma))
                if (cloudMask > 0.001f) {
                    r = (r + 0.018f * cloudMask).coerceIn(0f, 1f)
                    g = (g - 0.005f * cloudMask).coerceIn(0f, 1f)
                    b = (b + 0.009f * cloudMask).coerceIn(0f, 1f)
                }

                // Lively faded orange-red
                val redDom = smoothstep(0.11f, 0.25f, r - g) *
                    smoothstep(0.12f, 0.26f, r - b) *
                    ((r - max(g, b)) / 0.40f).coerceIn(0f, 1f)
                if (redDom > 0.001f) {
                    val rl = 0.299f * r + 0.587f * g + 0.114f * b
                    val dm = 0.08f * redDom
                    r = (r + (rl - r) * dm - 0.008f * redDom).coerceIn(0f, 1f)
                    g = (g + (rl - g) * dm + 0.050f * redDom).coerceIn(0f, 1f)
                    b = (b + (rl - b) * dm + 0.008f * redDom).coerceIn(0f, 1f)
                }

                // Yellow -> warm mustard
                val yDom = smoothstep(0.06f, 0.16f, min(r, g) - b) *
                    (1f - smoothstep(0.05f, 0.16f, abs(r - g))) *
                    ((min(r, g) - b) / 0.38f).coerceIn(0f, 1f)
                if (yDom > 0.001f) {
                    val yl = 0.299f * r + 0.587f * g + 0.114f * b
                    val dm = 0.12f * yDom
                    r = (r + (yl - r) * dm - 0.018f * yDom).coerceIn(0f, 1f)
                    g = (g + (yl - g) * dm - 0.036f * yDom).coerceIn(0f, 1f)
                    b = (b + (yl - b) * dm + 0.014f * yDom).coerceIn(0f, 1f)
                }

                // Green -> sage
                val gDom = smoothstep(0.02f, 0.10f, g - r) *
                    smoothstep(0.02f, 0.10f, g - b) *
                    ((g - max(r, b)) / 0.34f).coerceIn(0f, 1f)
                if (gDom > 0.001f) {
                    val gl = 0.299f * r + 0.587f * g + 0.114f * b
                    val dm = 0.25f * gDom
                    r = (r + (gl - r) * dm + 0.018f * gDom).coerceIn(0f, 1f)
                    g = (g + (gl - g) * dm + 0.006f * gDom).coerceIn(0f, 1f)
                    b = (b + (gl - b) * dm + 0.022f * gDom).coerceIn(0f, 1f)
                }

                // Brown / wood stays warm
                val woodMask = smoothstep(0.01f, 0.06f, r - g) *
                    smoothstep(0.01f, 0.06f, g - b) *
                    smoothstep(0.14f, 0.24f, lum) *
                    (1f - smoothstep(0.50f, 0.66f, lum)) *
                    smoothstep(0.04f, 0.12f, r - b) *
                    (1f - smoothstep(0.30f, 0.42f, r - b))
                if (woodMask > 0.001f) {
                    r = (r + 0.022f * woodMask).coerceIn(0f, 1f)
                    g = (g + 0.008f * woodMask).coerceIn(0f, 1f)
                    b = (b - 0.014f * woodMask).coerceIn(0f, 1f)
                }

                // Subtle split tone (shadow warm brown gated off deepest black, light cream mid, thin cyan-cream high)
                val tLum = 0.299f * r + 0.587f * g + 0.114f * b
                val invLum = (1f - tLum).coerceIn(0f, 1f)
                val shW = smoothstep(0.04f, 0.16f, tLum) * invLum * invLum * SHADOW_TINT_STRENGTH
                r += (SHADOW_TINT_R - r) * shW
                g += (SHADOW_TINT_G - g) * shW
                b += (SHADOW_TINT_B - b) * shW

                val dMid = tLum - 0.50f
                val midW = exp((-(dMid * dMid) / 0.09f).toDouble()).toFloat() * MID_TINT_STRENGTH
                r += (MID_TINT_R - r) * midW
                g += (MID_TINT_G - g) * midW
                b += (MID_TINT_B - b) * midW

                val hiW = tLum * tLum * HIGH_TINT_STRENGTH
                r += (HIGH_TINT_R - r) * hiW
                g += (HIGH_TINT_G - g) * hiW
                b += (HIGH_TINT_B - b) * hiW

                // Smooth borderless top teal-cyan / bottom warm pink-cream cast
                val uvx = x * invW
                val chemWave = cos(uvx * 4.3f + uvy * 2.9f)
                r += rc + 0.007f * chemWave
                g += gc - 0.002f * chemWave
                b += bc - 0.006f * chemWave

                // Soft cream highlight lift (no red halation)
                val glowLum = 0.299f * r + 0.587f * g + 0.114f * b
                val gw = smoothstep(CREAM_GLOW_THRESHOLD, 0.96f, glowLum) * 0.085f
                if (gw > 0.0005f) {
                    r += (0.985f - r) * gw
                    g += (0.945f - g) * gw
                    b += (0.865f - b) * gw
                }

                // Optional INS A flash & color gel
                if (flashStrength > 0f || gelColor != null) {
                    val dx = uvx - 0.5f
                    val dy = uvy - 0.5f
                    val centerWeight = exp((-(dx * dx + dy * dy) * 4.8f).toDouble()).toFloat()
                    if (flashStrength > 0f) {
                        val boost = 1f + centerWeight * flashStrength * 0.24f - (1f - centerWeight) * flashStrength * 0.12f
                        r *= boost; g *= boost; b *= boost
                    }
                    if (gelColor != null) {
                        val gelMix = 0.24f * (0.4f + 0.6f * centerWeight)
                        r = r * (1f - gelMix) + gelColor.red * gelMix
                        g = g * (1f - gelMix) + gelColor.green * gelMix
                        b = b * (1f - gelMix) + gelColor.blue * gelMix
                    }
                }

                // Subtle uneven warm-brown edge vignette
                val vx = (uvx - VIGNETTE_CENTER_X) * 1.04f
                val vy = (uvy - VIGNETTE_CENTER_Y) * 0.96f
                val vDist = hypot(vx, vy)
                val vig = smoothstep(0.48f, 0.96f, vDist) * VIGNETTE_STRENGTH
                r = r * (1f - vig) + 0.14f * vig
                g = g * (1f - vig) + 0.11f * vig
                b = b * (1f - vig) + 0.10f * vig

                // Clumpy uneven grain: coarse clump modulation + medium grain + fine grain
                val cxF = x * 0.25f
                val cx0 = cxF.toInt()
                val cxFrac = cxF - cx0
                val c00 = coarseMap[cRow0 + cx0]
                val c10 = coarseMap[cRow0 + cx0 + 1]
                val c01 = coarseMap[cRow1 + cx0]
                val c11 = coarseMap[cRow1 + cx0 + 1]
                val clumpEnv = (c00 + (c10 - c00) * cxFrac) * (1f - cyFrac) +
                    (c01 + (c11 - c01) * cxFrac) * cyFrac
                val clumpMod = 0.58f + 0.84f * clumpEnv

                val mxF = x * 0.5f
                val mx0 = mxF.toInt()
                val mxFrac = mxF - mx0
                val m00 = medMap[mRow0 + mx0]
                val m10 = medMap[mRow0 + mx0 + 1]
                val m01 = medMap[mRow1 + mx0]
                val m11 = medMap[mRow1 + mx0 + 1]
                val medNoise = (m00 + (m10 - m00) * mxFrac) * (1f - myFrac) +
                    (m01 + (m11 - m01) * mxFrac) * myFrac

                val fineNoise = (nextUnitFloat() + nextUnitFloat() - 1f) * 0.5f
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val dG = gLum - 0.36f
                val gWeight = (1f - smoothstep(0.46f, 0.94f, gLum) * 0.76f) *
                    (0.68f + 0.44f * exp((-(dG * dG) / 0.16f).toDouble()).toFloat())
                val grain = (medNoise * 0.60f + fineNoise * 0.40f) * clumpMod * gWeight * 0.044f

                val outR = ((r + grain).coerceIn(0f, 1f) * 255f).toInt()
                val outG = ((g + grain * 0.97f).coerceIn(0f, 1f) * 255f).toInt()
                val outB = ((b + grain * 1.03f).coerceIn(0f, 1f) * 255f).toInt()
                pixels[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Optical instant lens softness (25-35% soft blur mix, zero sharpening) combined with
     * very subtle radial chromatic aberration at outer high-contrast edges.
     */
    fun applyFullFrameAnalogSoftness(src: Bitmap, blend: Float = SOFTNESS_BLEND): Bitmap {
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)

        val caPx = IntArray(w * h)
        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)
        val scalePx = max(w, h) / 960f

        // 1. Subtle radial optical Chromatic Aberration (R shifted outward, B inward near edges)
        for (y in 0 until h) {
            val dy = y * invH - 0.5f
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = x * invW - 0.5f
                val r2 = dx * dx + dy * dy
                val centerPx = srcPx[rowOff + x]
                if (r2 < 0.03f) {
                    caPx[rowOff + x] = centerPx
                    continue
                }
                val shiftX = dx * r2 * CHROMATIC_ABERRATION_PX * 3.2f * scalePx
                val shiftY = dy * r2 * CHROMATIC_ABERRATION_PX * 3.2f * scalePx
                val rx = (x + shiftX + 0.5f).toInt().coerceIn(0, w - 1)
                val ry = (y + shiftY + 0.5f).toInt().coerceIn(0, h - 1)
                val bx = (x - shiftX + 0.5f).toInt().coerceIn(0, w - 1)
                val by = (y - shiftY + 0.5f).toInt().coerceIn(0, h - 1)

                val cR = (centerPx shr 16) and 0xFF
                val cG = (centerPx shr 8) and 0xFF
                val cB = centerPx and 0xFF
                val sR = (srcPx[ry * w + rx] shr 16) and 0xFF
                val sB = srcPx[by * w + bx] and 0xFF

                val outR = (cR + ((sR - cR) * 0.72f)).toInt().coerceIn(0, 255)
                val outB = (cB + ((sB - cB) * 0.72f)).toInt().coerceIn(0, 255)
                caPx[rowOff + x] = (0xFF shl 24) or (outR shl 16) or (cG shl 8) or outB
            }
        }

        val caBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        caBitmap.setPixels(caPx, 0, w, 0, 0, w, h)

        // 2. Smooth 30% optical blur mix (melts pores, hair sharpness & tile crispness organically)
        val downW = (w * 0.33f).toInt().coerceAtLeast(32)
        val downH = (h * 0.33f).toInt().coerceAtLeast(32)
        val tiny = Bitmap.createScaledBitmap(caBitmap, downW, downH, true)
        val soft = Bitmap.createScaledBitmap(tiny, w, h, true)
        tiny.recycle()

        val canvas = Canvas(caBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (blend.coerceIn(0.20f, 0.45f) * 255f).toInt()
        }
        canvas.drawBitmap(soft, 0f, 0f, paint)
        soft.recycle()
        return caBitmap
    }

    /**
     * Subtle scanned instant defects: faint cream highlight bloom, smooth multi-stop low-frequency
     * chemical mottling (drawn edge-to-edge so zero box/circle seams can appear),
     * faint vertical roller/scan streaks, and minimal micro-dust. Zero red halation.
     */
    fun applyChemicalAndScanOverlays(src: Bitmap, seed: Long): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val rng = Random(seed + 131L)

        // 1. Soft cream highlight glow (never red)
        val tinyW = (out.width / 8).coerceIn(64, 140)
        val tinyH = ((tinyW.toFloat() / out.width) * out.height).toInt().coerceIn(64, 180)
        val tiny = Bitmap.createScaledBitmap(out, tinyW, tinyH, true)
        val px = IntArray(tinyW * tinyH)
        tiny.getPixels(px, 0, tinyW, 0, 0, tinyW, tinyH)
        tiny.recycle()
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            if (lum > CREAM_GLOW_THRESHOLD) {
                val intensity = ((lum - CREAM_GLOW_THRESHOLD) / (1f - CREAM_GLOW_THRESHOLD)).coerceIn(0f, 1f)
                val or = (252 * intensity).toInt().coerceIn(0, 255)
                val og = (242 * intensity).toInt().coerceIn(0, 255)
                val ob = (224 * intensity).toInt().coerceIn(0, 255)
                px[i] = (0xFF shl 24) or (or shl 16) or (og shl 8) or ob
            } else {
                px[i] = 0xFF shl 24
            }
        }
        val glowSmall = Bitmap.createBitmap(tinyW, tinyH, Bitmap.Config.ARGB_8888)
        glowSmall.setPixels(px, 0, tinyW, 0, 0, tinyW, tinyH)
        val glowFull = Bitmap.createScaledBitmap(glowSmall, out.width, out.height, true)
        glowSmall.recycle()
        canvas.drawBitmap(
            glowFull,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                alpha = (CREAM_GLOW_ALPHA * 255f).toInt().coerceIn(10, 46)
            }
        )
        glowFull.recycle()

        // 2. Smooth low-frequency chemical washes (cyan, pink, cream) drawn over full canvas
        // with 3-stop falloff so washes dissolve seamlessly with zero sharp boxes or seams
        val mottlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val washPalette = intArrayOf(
            Color.rgb(186, 212, 208), // faint cyan-mist
            Color.rgb(228, 202, 202), // faint warm pink
            Color.rgb(228, 222, 204)  // faint cream
        )
        repeat(4) { idx ->
            val mx = w * (0.15f + rng.nextFloat() * 0.70f)
            val my = h * (0.15f + rng.nextFloat() * 0.70f)
            val rad = max(w, h) * (0.50f + rng.nextFloat() * 0.25f)
            val baseCol = washPalette[idx % washPalette.size]
            val cr = Color.red(baseCol)
            val cg = Color.green(baseCol)
            val cb = Color.blue(baseCol)
            val a = 8 + rng.nextInt(7)
            mottlePaint.shader = RadialGradient(
                mx, my, rad,
                intArrayOf(
                    Color.argb(a, cr, cg, cb),
                    Color.argb(a / 3, cr, cg, cb),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, mottlePaint)
        }

        // 3. Faint vertical scan / roller streaks
        val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(3) {
            val sx = w * (0.08f + rng.nextFloat() * 0.84f)
            val sw = w * (0.012f + rng.nextFloat() * 0.026f)
            val bright = rng.nextBoolean()
            val alpha = 5 + rng.nextInt(6)
            val col = if (bright) Color.argb(alpha, 240, 238, 228) else Color.argb(alpha, 78, 70, 64)
            streakPaint.shader = LinearGradient(
                sx - sw, 0f, sx + sw, 0f,
                intArrayOf(Color.TRANSPARENT, col, Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(sx - sw, 0f, sx + sw, h, streakPaint)
        }

        // 4. Minimal micro-dust specs
        val dustPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(4) {
            val dx = rng.nextFloat() * w
            val dy = rng.nextFloat() * h
            val dr = (0.5f + rng.nextFloat() * 1.0f) * (w / 900f).coerceAtLeast(0.6f)
            dustPaint.color = if (rng.nextBoolean()) {
                Color.argb(46, 238, 236, 226)
            } else {
                Color.argb(44, 68, 56, 48)
            }
            canvas.drawCircle(dx, dy, dr, dustPaint)
        }

        return out
    }

    /**
     * Scanned Polaroid frame (#E9F1EF greenish off-white paper, real fine paper grain,
     * subtly organic non-ruler-straight photo-to-frame cutout edge, recessed shadow, and
     * delicate inner-edge chemical smudge). Applied ONLY to final exported photo.
     */
    fun applyScannedPolaroidFrame(bitmap: Bitmap, seed: Long): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val padSide = (w * FRAME_SIDE_RATIO).toInt().coerceAtLeast(18)
        val padTop = (w * FRAME_TOP_RATIO).toInt().coerceAtLeast(18)
        val padBot = (h * FRAME_BOTTOM_RATIO).toInt().coerceAtLeast(52)

        val totalW = w + padSide * 2
        val totalH = h + padTop + padBot
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)

        // 1. Base #E9F1EF paper with genuine pixel-level paper grain & subtle fiber noise
        val baseR = Color.red(FRAME_PAPER_COLOR)
        val baseG = Color.green(FRAME_PAPER_COLOR)
        val baseB = Color.blue(FRAME_PAPER_COLOR)
        val paperPixels = IntArray(totalW * totalH)
        var pState = ((seed + 409L) xor 0x9E3779B9L).toInt()
        for (y in 0 until totalH) {
            val rowOff = y * totalW
            // Subtle scanner vertical luminance micro-band across paper
            val scanBand = ((sin(y * 0.045) * 1.2)).toInt()
            for (x in 0 until totalW) {
                if (x in padSide until (padSide + w) && y in padTop until (padTop + h)) {
                    paperPixels[rowOff + x] = FRAME_PAPER_COLOR
                    continue
                }
                pState = pState * 1664525 + 1013904223
                val n1 = ((pState ushr 24) and 0xFF) - 128
                pState = pState * 1664525 + 1013904223
                val n2 = ((pState ushr 24) and 0xFF) - 128
                // Triangular noise (-6..+6) for realistic matte paper texture
                val delta = ((n1 + n2) * 5) shr 8 + scanBand
                val pr = (baseR + delta).coerceIn(0, 255)
                val pg = (baseG + delta).coerceIn(0, 255)
                val pb = (baseB + delta - 1).coerceIn(0, 255)
                paperPixels[rowOff + x] = (0xFF shl 24) or (pr shl 16) or (pg shl 8) or pb
            }
        }
        out.setPixels(paperPixels, 0, totalW, 0, 0, totalW, totalH)

        val canvas = Canvas(out)
        val rng = Random(seed + 409L)

        // Subtle soft paper washes & micro fibers on frame
        val washPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(4) {
            val wx = rng.nextFloat() * totalW
            val wy = rng.nextFloat() * totalH
            val rad = max(totalW, totalH) * (0.45f + rng.nextFloat() * 0.30f)
            val tint = if (rng.nextBoolean()) {
                Color.argb(14, 210, 222, 218)
            } else {
                Color.argb(12, 246, 250, 246)
            }
            washPaint.shader = RadialGradient(
                wx, wy, rad,
                intArrayOf(tint, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, totalW.toFloat(), totalH.toFloat(), washPaint)
        }

        val fiberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.1f }
        repeat(460) {
            val fx = rng.nextFloat() * totalW
            val fy = rng.nextFloat() * totalH
            val len = 2f + rng.nextFloat() * 7f
            fiberPaint.color = if (rng.nextBoolean()) {
                Color.argb(16, 178, 192, 188)
            } else {
                Color.argb(16, 250, 252, 250)
            }
            val ang = rng.nextFloat() * 6.28f
            canvas.drawLine(fx, fy, fx + cos(ang) * len, fy + sin(ang) * len, fiberPaint)
        }

        // 2. Organic non-ruler-straight cutout window path
        val left = padSide.toFloat()
        val top = padTop.toFloat()
        val right = (padSide + w).toFloat()
        val bottom = (padTop + h).toFloat()
        val amp = (min(w, h) * 0.0018f).coerceIn(0.8f, 2.0f)
        val steps = 32
        val phase1 = rng.nextFloat() * 6.28f
        val phase2 = rng.nextFloat() * 6.28f

        val windowPath = Path()
        windowPath.moveTo(left, top)
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            val wobble = sin(t * 14f + phase1) * amp * 0.55f + (rng.nextFloat() - 0.5f) * amp * 0.7f
            windowPath.lineTo(left + w * t, top + wobble)
        }
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            val wobble = cos(t * 13f + phase2) * amp * 0.55f + (rng.nextFloat() - 0.5f) * amp * 0.7f
            windowPath.lineTo(right + wobble, top + h * t)
        }
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            val wobble = sin(t * 15f + phase2) * amp * 0.55f + (rng.nextFloat() - 0.5f) * amp * 0.7f
            windowPath.lineTo(right - w * t, bottom + wobble)
        }
        for (i in 1 until steps) {
            val t = i / steps.toFloat()
            val wobble = cos(t * 14f + phase1) * amp * 0.55f + (rng.nextFloat() - 0.5f) * amp * 0.7f
            windowPath.lineTo(left + wobble, bottom - h * t)
        }
        windowPath.close()

        // 3. Recessed thin shadow under paper frame cutout
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (min(w, h) * 0.0045f).coerceIn(2.5f, 5.0f)
            color = Color.argb(38, 82, 92, 88)
        }
        canvas.drawPath(windowPath, shadowPaint)

        // 4. Draw photo clipped to organic cutout + faint edge chemical smudge inside edges
        canvas.save()
        canvas.clipPath(windowPath)
        canvas.drawBitmap(bitmap, left, top, null)

        val edgeSmudgeDepth = (min(w, h) * 0.022f).coerceIn(10f, 24f)
        val smudgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Very faint bottom pod chemical residue
        smudgePaint.shader = LinearGradient(
            0f, bottom, 0f, bottom - edgeSmudgeDepth * 1.4f,
            intArrayOf(Color.argb(26, 214, 224, 218), Color.argb(10, 198, 212, 208), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(left, bottom - edgeSmudgeDepth * 1.4f, right, bottom, smudgePaint)

        // Subtle warm-brown residue spot along one edge
        val sx = left + w * (0.22f + rng.nextFloat() * 0.56f)
        val sy = if (rng.nextBoolean()) bottom else top
        val sRad = edgeSmudgeDepth * 2.4f
        smudgePaint.shader = RadialGradient(
            sx, sy, sRad,
            intArrayOf(Color.argb(22, 174, 162, 148), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(sx, sy, sRad, smudgePaint)
        canvas.restore()

        // 5. Delicate organic hairline boundary between photo and #E9F1EF paper frame
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (min(w, h) * 0.002f).coerceIn(1.5f, 2.5f)
            color = FRAME_BORDER_LINE_COLOR
        }
        canvas.drawPath(windowPath, borderPaint)

        return out
    }
}
