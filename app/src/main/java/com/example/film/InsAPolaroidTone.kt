package com.example.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.model.ColorFlashGel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Single source of truth for the INS A ("MEXICAN FOOD" scanned Polaroid) look.
 * Both the real-time AGSL PreviewView shader (API 33+) and the final CPU export pipeline
 * read directly from these calibrated constants and math so preview matches output closely.
 */
object InsAPolaroidTone {
    // 1. Faded Instant Curve
    const val CONTRAST = 0.78f          // target 0.75 - 0.82
    const val BLACK_LIFT = 0.12f        // target 0.10 - 0.14 (warm milky brown floor)
    const val WHITE_POINT = 0.92f       // target 0.90 - 0.94 (faded cream white ceiling)
    const val HIGHLIGHT_ROLLOFF = 0.28f // very soft shoulder starting around 0.56
    const val SHOULDER_START = 0.56f

    // Warm milky-brown floor RGB (0..1)
    const val LIFT_R = 0.18f
    const val LIFT_G = 0.13f
    const val LIFT_B = 0.10f

    // Faded cream ceiling RGB (0..1)
    const val WHITE_R = 0.93f
    const val WHITE_G = 0.91f
    const val WHITE_B = 0.87f

    // 2. Global Pastel Color Calibration
    const val GLOBAL_SATURATION = 0.71f // target 0.68 - 0.75

    // 3. Split Tone (0..1 RGB)
    const val SHADOW_TINT_R = 0.306f    // #4E382C warm brown
    const val SHADOW_TINT_G = 0.220f
    const val SHADOW_TINT_B = 0.173f
    const val SHADOW_TINT_STRENGTH = 0.42f

    const val MID_TINT_R = 0.925f       // #ECE0CA soft cream
    const val MID_TINT_G = 0.878f
    const val MID_TINT_B = 0.792f
    const val MID_TINT_STRENGTH = 0.14f

    const val HIGH_TINT_R = 0.894f      // #E4F0EA subtle cyan-cream
    const val HIGH_TINT_G = 0.941f
    const val HIGH_TINT_B = 0.918f
    const val HIGH_TINT_STRENGTH = 0.16f

    // 4. Subtle Uneven Vertical Cast (top teal-cyan, bottom warm pink-cream)
    const val TOP_CAST_STRENGTH = 0.045f
    const val BOTTOM_CAST_STRENGTH = 0.048f

    // 5. Instant Softness, Subtle Cream Glow, Fine Grain & Uneven Vignette
    const val SOFTNESS_BLEND = 0.38f
    const val CREAM_GLOW_THRESHOLD = 0.74f
    const val CREAM_GLOW_ALPHA = 0.14f
    const val GRAIN_AMOUNT = 0.085f
    const val VIGNETTE_STRENGTH = 0.22f
    const val VIGNETTE_CENTER_X = 0.49f
    const val VIGNETTE_CENTER_Y = 0.51f

    // 6. Scanned Polaroid Frame (#E9F1EF greenish off-white paper)
    const val FRAME_PAPER_COLOR: Int = 0xFFE9F1EF.toInt()
    const val FRAME_BORDER_LINE_COLOR: Int = 0x73B2BEBA.toInt()
    const val FRAME_SIDE_RATIO = 0.068f
    const val FRAME_TOP_RATIO = 0.070f
    const val FRAME_BOTTOM_RATIO = 0.230f

    /**
     * Exact AGSL shader shared in spirit and parameters with [gradePixelRgb].
     * Used at 60-120fps on Android 13+ (including Samsung Galaxy S25 Ultra).
     */
    val AGSL_SHADER: String = """
        uniform shader inputShader;
        uniform float2 resolution;
        uniform float evMul;
        uniform float flashStrength;
        uniform float gelMix;
        uniform float3 gelColor;

        float3 applyInsATone(float3 src, float2 uv) {
            float3 col = clamp(src * evMul, 0.0, 1.45);

            // Very soft highlight roll-off above 0.56
            float3 excess = max(col - 0.56, 0.0);
            float3 rolled = col - excess * (0.28 * 1.45) * (excess / (excess + 0.32));
            rolled = clamp(rolled, 0.0, 1.0);

            // Faded instant low-contrast curve (contrast = 0.78)
            float3 smoothT = rolled * rolled * (3.0 - 2.0 * rolled);
            float3 linT = clamp((rolled - 0.5) * 0.78 + 0.5, 0.0, 1.0);
            float3 curved = clamp(linT * 0.72 + smoothT * 0.28, 0.0, 1.0);

            // Black lift (0.12 -> warm milky brown) & white point (0.92 -> faded cream)
            float3 liftRgb = float3(0.18, 0.13, 0.10);
            float3 whiteRgb = float3(0.93, 0.91, 0.87);
            float3 c = mix(liftRgb, whiteRgb, curved);

            // Global pastel saturation (0.71)
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(lum) + (c - float3(lum)) * 0.71, 0.0, 1.0);

            // Selective Polaroid pastel hues
            float r = c.r;
            float g = c.g;
            float b = c.b;
            float maxC = max(r, max(g, b));
            float minC = min(r, min(g, b));
            float chroma = maxC - minC;

            // Sky blue -> faded cyan-grey
            if (b > r + 0.03 && b >= g - 0.04) {
                float blueDom = clamp((b - r) / 0.42, 0.0, 1.0);
                float sl = dot(c, float3(0.299, 0.587, 0.114));
                c.r = mix(c.r, sl + 0.015, 0.28 * blueDom);
                c.g = clamp(c.g + 0.038 * blueDom, 0.0, 1.0);
                c.b = mix(c.b, sl + 0.025, 0.24 * blueDom);
            }
            // Clouds / bright near-neutral highlights -> delicate pink cast
            else if (lum > 0.68 && chroma < 0.14) {
                float cld = clamp((lum - 0.68) / 0.24, 0.0, 1.0) * (1.0 - chroma / 0.14);
                c.r = clamp(c.r + 0.024 * cld, 0.0, 1.0);
                c.g = clamp(c.g - 0.006 * cld, 0.0, 1.0);
                c.b = clamp(c.b + 0.010 * cld, 0.0, 1.0);
            }
            // Red -> faded orange-red (-15% saturation)
            else if (r > g + 0.05 && r > b + 0.06) {
                float redDom = clamp((r - max(g, b)) / 0.42, 0.0, 1.0);
                float rl = dot(c, float3(0.299, 0.587, 0.114));
                c = mix(c, float3(rl), 0.15 * redDom);
                c.r = clamp(c.r - 0.012 * redDom, 0.0, 1.0);
                c.g = clamp(c.g + 0.042 * redDom, 0.0, 1.0);
                c.b = clamp(c.b + 0.014 * redDom, 0.0, 1.0);
            }
            // Yellow -> dull mustard
            else if (r > b + 0.08 && g > b + 0.07 && r >= g - 0.04) {
                float yDom = clamp((min(r, g) - b) / 0.40, 0.0, 1.0);
                float yl = dot(c, float3(0.299, 0.587, 0.114));
                c = mix(c, float3(yl), 0.16 * yDom);
                c.r = clamp(c.r - 0.028 * yDom, 0.0, 1.0);
                c.g = clamp(c.g - 0.036 * yDom, 0.0, 1.0);
                c.b = clamp(c.b + 0.018 * yDom, 0.0, 1.0);
            }
            // Green -> faded sage
            else if (g > r + 0.025 && g > b + 0.025) {
                float gDom = clamp((g - max(r, b)) / 0.36, 0.0, 1.0);
                float gl = dot(c, float3(0.299, 0.587, 0.114));
                c = mix(c, float3(gl), 0.28 * gDom);
                c.r = clamp(c.r + 0.022 * gDom, 0.0, 1.0);
                c.g = clamp(c.g + 0.008 * gDom, 0.0, 1.0);
                c.b = clamp(c.b + 0.024 * gDom, 0.0, 1.0);
            }
            // Brown / wood stays warm
            if (r > g && g > b && lum > 0.14 && lum < 0.62 && (r - b) > 0.05 && (r - b) < 0.38) {
                float wood = clamp(1.0 - abs(lum - 0.36) / 0.26, 0.0, 1.0);
                c.r = clamp(c.r + 0.022 * wood, 0.0, 1.0);
                c.g = clamp(c.g + 0.008 * wood, 0.0, 1.0);
                c.b = clamp(c.b - 0.014 * wood, 0.0, 1.0);
            }

            // Split tone: shadow warm brown, midtone cream, highlight cyan-cream
            float tLum = dot(c, float3(0.299, 0.587, 0.114));
            float shW = pow(clamp(1.0 - tLum, 0.0, 1.0), 1.8) * 0.42;
            c = mix(c, float3(0.306, 0.220, 0.173), shW);

            float dMid = tLum - 0.50;
            float midW = exp(-(dMid * dMid) / 0.09) * 0.14;
            c = mix(c, float3(0.925, 0.878, 0.792), midW);

            float hiW = pow(clamp(tLum, 0.0, 1.0), 2.0) * 0.16;
            c = mix(c, float3(0.894, 0.941, 0.918), hiW);

            // Very delicate uneven top teal-cyan / bottom warm pink-cream cast
            float topW = pow(clamp(1.0 - uv.y, 0.0, 1.0), 1.6) * 0.045;
            c += float3(-0.020, 0.010, 0.018) * (topW / 0.045);
            float botW = pow(clamp(uv.y, 0.0, 1.0), 1.6) * 0.048;
            c += float3(0.026, 0.004, 0.010) * (botW / 0.048);

            // Soft cream highlight glow (no red halation)
            float glowLum = dot(c, float3(0.299, 0.587, 0.114));
            if (glowLum > 0.74) {
                float gw = clamp((glowLum - 0.74) / 0.22, 0.0, 1.0) * 0.085;
                c = mix(c, float3(0.985, 0.945, 0.865), gw);
            }

            // Optional color flash gel if enabled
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
            float2 vd = float2((uv.x - 0.49) * 1.05, (uv.y - 0.51) * 0.96);
            float vDist = length(vd);
            float vig = smoothstep(0.46, 0.94, vDist) * 0.22;
            c = mix(c, float3(0.18, 0.14, 0.12), vig);

            // Very fine subtle grain (no heavy retro speckle)
            float n = fract(sin(dot(uv * resolution, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
            c += n * 0.028;

            return clamp(c, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = fragCoord / safeRes;
            float4 center = inputShader.eval(fragCoord);

            // Gentle analog softness (4-tap low-radius blend, zero sharpening)
            float2 off = float2(1.35, 1.35);
            float3 soft = (
                inputShader.eval(fragCoord + float2(off.x, 0.0)).rgb +
                inputShader.eval(fragCoord - float2(off.x, 0.0)).rgb +
                inputShader.eval(fragCoord + float2(0.0, off.y)).rgb +
                inputShader.eval(fragCoord - float2(0.0, off.y)).rgb
            ) * 0.25;
            float3 base = mix(center.rgb, soft, 0.34);

            return half4(applyInsATone(base, uv), 1.0);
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

    /**
     * Exact CPU pixel-level counterpart to [AGSL_SHADER] used when exporting final INS A photos.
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
        val rng = Random(seed)
        val gelColor = colorFlashGel.color
        val invW = 1f / w.coerceAtLeast(1)
        val invH = 1f / h.coerceAtLeast(1)

        // Precompute faded instant curve LUT matching AGSL_SHADER exactly
        val lut = FloatArray(256)
        for (i in 0..255) {
            val col = (i / 255f * evMul).coerceIn(0f, 1.45f)
            val excess = max(col - SHOULDER_START, 0f)
            val rolled = (col - excess * (HIGHLIGHT_ROLLOFF * 1.45f) * (excess / (excess + 0.32f))).coerceIn(0f, 1f)
            val smoothT = rolled * rolled * (3f - 2f * rolled)
            val linT = ((rolled - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
            lut[i] = (linT * 0.72f + smoothT * 0.28f).coerceIn(0f, 1f)
        }

        // Precompute very subtle uneven vertical cast per row (top teal-cyan, bottom warm pink-cream)
        val rowCastR = FloatArray(h)
        val rowCastG = FloatArray(h)
        val rowCastB = FloatArray(h)
        for (y in 0 until h) {
            val uvy = y * invH
            val topF = (1f - uvy).coerceIn(0f, 1f).pow(1.6f)
            val botF = uvy.coerceIn(0f, 1f).pow(1.6f)
            rowCastR[y] = -0.020f * topF + 0.026f * botF
            rowCastG[y] = 0.010f * topF + 0.004f * botF
            rowCastB[y] = 0.018f * topF + 0.010f * botF
        }

        for (y in 0 until h) {
            val rowOff = y * w
            val uvy = y * invH
            val rc = rowCastR[y]
            val gc = rowCastG[y]
            val bc = rowCastB[y]
            for (x in 0 until w) {
                val idx = rowOff + x
                val px = pixels[idx]

                val cr = lut[(px shr 16) and 0xFF]
                val cg = lut[(px shr 8) and 0xFF]
                val cb = lut[px and 0xFF]

                // Black lift (warm milky brown) -> white point (faded cream)
                var r = LIFT_R + (WHITE_R - LIFT_R) * cr
                var g = LIFT_G + (WHITE_G - LIFT_G) * cg
                var b = LIFT_B + (WHITE_B - LIFT_B) * cb

                // Global pastel saturation (0.71)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                r = (lum + (r - lum) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                g = (lum + (g - lum) * GLOBAL_SATURATION).coerceIn(0f, 1f)
                b = (lum + (b - lum) * GLOBAL_SATURATION).coerceIn(0f, 1f)

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val chroma = maxC - minC

                // Sky blue -> faded cyan-grey
                if (b > r + 0.03f && b >= g - 0.04f) {
                    val blueDom = ((b - r) / 0.42f).coerceIn(0f, 1f)
                    val sl = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (r + (sl + 0.015f - r) * (0.28f * blueDom)).coerceIn(0f, 1f)
                    g = (g + 0.038f * blueDom).coerceIn(0f, 1f)
                    b = (b + (sl + 0.025f - b) * (0.24f * blueDom)).coerceIn(0f, 1f)
                }
                // Clouds / bright near-neutral highlights -> delicate pink cast
                else if (lum > 0.68f && chroma < 0.14f) {
                    val cld = ((lum - 0.68f) / 0.24f).coerceIn(0f, 1f) * (1f - chroma / 0.14f)
                    r = (r + 0.024f * cld).coerceIn(0f, 1f)
                    g = (g - 0.006f * cld).coerceIn(0f, 1f)
                    b = (b + 0.010f * cld).coerceIn(0f, 1f)
                }
                // Red -> faded orange-red (-15% saturation)
                else if (r > g + 0.05f && r > b + 0.06f) {
                    val redDom = ((r - max(g, b)) / 0.42f).coerceIn(0f, 1f)
                    val rl = 0.299f * r + 0.587f * g + 0.114f * b
                    val dm = 0.15f * redDom
                    r = (r + (rl - r) * dm - 0.012f * redDom).coerceIn(0f, 1f)
                    g = (g + (rl - g) * dm + 0.042f * redDom).coerceIn(0f, 1f)
                    b = (b + (rl - b) * dm + 0.014f * redDom).coerceIn(0f, 1f)
                }
                // Yellow -> dull mustard
                else if (r > b + 0.08f && g > b + 0.07f && r >= g - 0.04f) {
                    val yDom = ((min(r, g) - b) / 0.40f).coerceIn(0f, 1f)
                    val yl = 0.299f * r + 0.587f * g + 0.114f * b
                    val dm = 0.16f * yDom
                    r = (r + (yl - r) * dm - 0.028f * yDom).coerceIn(0f, 1f)
                    g = (g + (yl - g) * dm - 0.036f * yDom).coerceIn(0f, 1f)
                    b = (b + (yl - b) * dm + 0.018f * yDom).coerceIn(0f, 1f)
                }
                // Green -> faded sage
                else if (g > r + 0.025f && g > b + 0.025f) {
                    val gDom = ((g - max(r, b)) / 0.36f).coerceIn(0f, 1f)
                    val gl = 0.299f * r + 0.587f * g + 0.114f * b
                    val dm = 0.28f * gDom
                    r = (r + (gl - r) * dm + 0.022f * gDom).coerceIn(0f, 1f)
                    g = (g + (gl - g) * dm + 0.008f * gDom).coerceIn(0f, 1f)
                    b = (b + (gl - b) * dm + 0.024f * gDom).coerceIn(0f, 1f)
                }
                // Brown / wood stays warm
                if (r > g && g > b && lum > 0.14f && lum < 0.62f && (r - b) > 0.05f && (r - b) < 0.38f) {
                    val wood = (1f - abs(lum - 0.36f) / 0.26f).coerceIn(0f, 1f)
                    r = (r + 0.022f * wood).coerceIn(0f, 1f)
                    g = (g + 0.008f * wood).coerceIn(0f, 1f)
                    b = (b - 0.014f * wood).coerceIn(0f, 1f)
                }

                // Split tone: shadow warm brown, midtone cream, highlight cyan-cream
                val tLum = 0.299f * r + 0.587f * g + 0.114f * b
                val shW = (1f - tLum).coerceIn(0f, 1f).pow(1.8f) * SHADOW_TINT_STRENGTH
                r += (SHADOW_TINT_R - r) * shW
                g += (SHADOW_TINT_G - g) * shW
                b += (SHADOW_TINT_B - b) * shW

                val dMid = tLum - 0.50f
                val midW = exp((-(dMid * dMid) / 0.09f).toDouble()).toFloat() * MID_TINT_STRENGTH
                r += (MID_TINT_R - r) * midW
                g += (MID_TINT_G - g) * midW
                b += (MID_TINT_B - b) * midW

                val hiW = tLum.coerceIn(0f, 1f).pow(2.0f) * HIGH_TINT_STRENGTH
                r += (HIGH_TINT_R - r) * hiW
                g += (HIGH_TINT_G - g) * hiW
                b += (HIGH_TINT_B - b) * hiW

                // Very delicate uneven top teal-cyan / bottom warm pink-cream cast
                r += rc
                g += gc
                b += bc

                // Soft cream highlight lift (no red halation)
                val glowLum = 0.299f * r + 0.587f * g + 0.114f * b
                if (glowLum > CREAM_GLOW_THRESHOLD) {
                    val gw = ((glowLum - CREAM_GLOW_THRESHOLD) / 0.22f).coerceIn(0f, 1f) * 0.085f
                    r += (0.985f - r) * gw
                    g += (0.945f - g) * gw
                    b += (0.865f - b) * gw
                }

                // Optional INS A flash & color gel
                val uvx = x * invW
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
                val vx = (uvx - VIGNETTE_CENTER_X) * 1.05f
                val vy = (uvy - VIGNETTE_CENTER_Y) * 0.96f
                val vDist = hypot(vx, vy)
                val vRaw = ((vDist - 0.46f) / (0.94f - 0.46f)).coerceIn(0f, 1f)
                val vig = (vRaw * vRaw * (3f - 2f * vRaw)) * VIGNETTE_STRENGTH
                r = r * (1f - vig) + 0.18f * vig
                g = g * (1f - vig) + 0.14f * vig
                b = b * (1f - vig) + 0.12f * vig

                // Very fine organic silver grain
                val n = (rng.nextFloat() + rng.nextFloat() - 1f) * 0.024f
                val outR = ((r + n).coerceIn(0f, 1f) * 255f).toInt()
                val outG = ((g + n * 0.97f).coerceIn(0f, 1f) * 255f).toInt()
                val outB = ((b + n * 1.02f).coerceIn(0f, 1f) * 255f).toInt()
                pixels[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Full-frame gentle analog softness (eliminates harsh digital edge crispness without smearing).
     */
    fun applyFullFrameAnalogSoftness(src: Bitmap, blend: Float = SOFTNESS_BLEND): Bitmap {
        val w = src.width
        val h = src.height
        val downW = (w * 0.36f).toInt().coerceAtLeast(32)
        val downH = (h * 0.36f).toInt().coerceAtLeast(32)
        val tiny = Bitmap.createScaledBitmap(src, downW, downH, true)
        val soft = Bitmap.createScaledBitmap(tiny, w, h, true)
        tiny.recycle()

        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (blend.coerceIn(0f, 0.7f) * 255f).toInt()
        }
        canvas.drawBitmap(soft, 0f, 0f, paint)
        soft.recycle()
        return out
    }

    /**
     * Subtle scanned instant defects: faint cream highlight bloom, low-frequency chemical mottling,
     * faint vertical roller/scan streaks, and minimal micro-dust. Zero red halation.
     */
    fun applyChemicalAndScanOverlays(src: Bitmap, seed: Long): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val rng = Random(seed + 131L)

        // 1. Very thin soft cream highlight glow (never red)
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
                alpha = (CREAM_GLOW_ALPHA * 255f).toInt().coerceIn(10, 48)
            }
        )
        glowFull.recycle()

        // 2. Very faint low-frequency chemical mottling (subtle random color washes)
        val mottlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val washPalette = intArrayOf(
            Color.rgb(192, 212, 208), // faint cyan-grey
            Color.rgb(226, 206, 202), // faint warm pink-cream
            Color.rgb(212, 206, 186)  // faint muted taupe
        )
        repeat(4) {
            val mx = rng.nextFloat() * w
            val my = rng.nextFloat() * h
            val rad = max(w, h) * (0.28f + rng.nextFloat() * 0.24f)
            val baseCol = washPalette[rng.nextInt(washPalette.size)]
            val a = 8 + rng.nextInt(8) // very subtle (3%-6%)
            mottlePaint.shader = RadialGradient(
                mx, my, rad,
                intArrayOf(
                    Color.argb(a, Color.red(baseCol), Color.green(baseCol), Color.blue(baseCol)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(mx, my, rad, mottlePaint)
        }

        // 3. Faint vertical scan / roller streaks
        val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(3) {
            val sx = w * (0.10f + rng.nextFloat() * 0.80f)
            val sw = w * (0.008f + rng.nextFloat() * 0.022f)
            val bright = rng.nextBoolean()
            val alpha = 5 + rng.nextInt(6)
            val col = if (bright) Color.argb(alpha, 240, 238, 228) else Color.argb(alpha, 82, 74, 68)
            streakPaint.shader = LinearGradient(
                sx - sw, 0f, sx + sw, 0f,
                intArrayOf(Color.TRANSPARENT, col, Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(sx - sw, 0f, sx + sw, h, streakPaint)
        }

        // 4. Tiny organic micro-dust specs (very restrained)
        val dustPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(4) {
            val dx = rng.nextFloat() * w
            val dy = rng.nextFloat() * h
            val dr = (0.5f + rng.nextFloat() * 1.1f) * (w / 900f).coerceAtLeast(0.6f)
            dustPaint.color = if (rng.nextBoolean()) {
                Color.argb(52, 238, 236, 226)
            } else {
                Color.argb(48, 70, 58, 50)
            }
            canvas.drawCircle(dx, dy, dr, dustPaint)
        }

        return out
    }

    /**
     * Scanned Polaroid frame (#E9F1EF greenish off-white paper, thicker bottom chin,
     * delicate paper texture, subtle hairline inner edge). Applied ONLY to final exported photo.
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
        val canvas = Canvas(out)

        // Base greenish off-white paper (#E9F1EF)
        canvas.drawColor(FRAME_PAPER_COLOR)

        // Very subtle scanned paper texture (low-frequency wash + tiny fibers)
        val rng = Random(seed + 409L)
        val washPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(3) {
            val wx = rng.nextFloat() * totalW
            val wy = rng.nextFloat() * totalH
            val rad = max(totalW, totalH) * (0.45f + rng.nextFloat() * 0.25f)
            val tint = if (rng.nextBoolean()) {
                Color.argb(10, 214, 224, 220)
            } else {
                Color.argb(9, 245, 248, 244)
            }
            washPaint.shader = RadialGradient(
                wx, wy, rad,
                intArrayOf(tint, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(wx, wy, rad, washPaint)
        }

        val fiberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1f }
        repeat(320) {
            val fx = rng.nextFloat() * totalW
            val fy = rng.nextFloat() * totalH
            val len = 2f + rng.nextFloat() * 6f
            fiberPaint.color = if (rng.nextBoolean()) {
                Color.argb(12, 185, 198, 194)
            } else {
                Color.argb(14, 250, 252, 250)
            }
            val ang = rng.nextFloat() * 3.14f
            canvas.drawLine(fx, fy, fx + sin(ang) * len, fy + (rng.nextFloat() - 0.5f) * len, fiberPaint)
        }

        // Subtle recessed inner border & shadow separating photo and paper frame
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = FRAME_BORDER_LINE_COLOR
        }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(28, 86, 94, 90)
        }
        canvas.drawRect(
            padSide - 2f,
            padTop - 2f,
            (padSide + w + 2).toFloat(),
            (padTop + h + 2).toFloat(),
            shadowPaint
        )

        // Draw photo inside frame window
        canvas.drawBitmap(bitmap, padSide.toFloat(), padTop.toFloat(), null)

        // Crisp hairline inner boundary between photo and #E9F1EF frame
        canvas.drawRect(
            padSide.toFloat(),
            padTop.toFloat(),
            (padSide + w).toFloat(),
            (padTop + h).toFloat(),
            borderPaint
        )

        return out
    }
}
