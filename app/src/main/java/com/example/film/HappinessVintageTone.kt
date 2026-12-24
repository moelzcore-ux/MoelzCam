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
 * Single source of truth for Camera "HAPPINESS" (Square 1:1 Vintage Toy/Instant Film — Faded Print).
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and exported photos match seamlessly.
 *
 * Strictly grades ONLY the inner 1:1 photo frame; the matte black film negative rebate border
 * and faded golden-yellow "MOELZ >> HAPPINESS" markings are rendered afterward on a fresh Canvas.
 */
object HappinessVintageTone {
    // 1. Tone Curve & Dynamic Range Compression (Matte & Chalky)
    const val CONTRAST = 0.82f                 // global contrast (0.80f - 0.84f)
    const val BLACK_LIFT_R = 0.095f            // dusty charcoal-brown lifted black (0.085f - 0.105f)
    const val BLACK_LIFT_G = 0.088f
    const val BLACK_LIFT_B = 0.082f
    const val SHOULDER_START = 0.68f           // soft compression above luminance 0.68
    const val WHITE_POINT = 0.895f             // chalky max white point (0.88f - 0.91f)
    const val WHITE_R = 0.904f
    const val WHITE_G = 0.895f
    const val WHITE_B = 0.876f

    // 2. Faded Color Palette & Nostalgic Split Toning
    const val GLOBAL_SATURATION = 0.77f        // chalky pastel saturation (0.74f - 0.80f)
    const val WARM_MID_R = 0.018f              // warm nostalgic photo-paper cast
    const val WARM_MID_G = 0.008f
    const val WARM_MID_B = -0.018f
    const val SHADOW_SLATE_R = 0.006f          // subtle cool dusty slate/mauve on paving & concrete
    const val SHADOW_SLATE_B = 0.012f

    // 3. Vintage Toy-Camera Lens Softness, Vignette & Warm Analog Grain (Zero Sharpening)
    const val BLUR_RADIUS_PX = 1.30f           // 1.1px - 1.5px soft lens radius (scaled with output)
    const val BLUR_MIX = 0.50f                 // 50% blend with original pixel
    const val VIGNETTE_STRENGTH = 0.21f        // 0.18f - 0.24f wide soft falloff
    const val GRAIN_AMOUNT = 0.062f            // 0.055f - 0.07f warm monochrome analog grain

    // 4. Square 1:1 Film Rebate Border Ratios
    const val BORDER_RATIO_X = 0.025f          // ~2.2% - 2.8% image width
    const val BORDER_RATIO_Y = 0.028f          // slightly taller for crisp edge markings

    /**
     * Adreno-safe AGSL shader (zero `pow()`, bounded polynomial hash, smooth chalky shoulder)
     * implementing Faded Vintage Print grading for live PreviewView on API 33+.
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

        float3 chalkyHighlightCompress(float3 col) {
            float lum = dot(col, float3(0.299, 0.587, 0.114));
            if (lum > 0.68) {
                float h = lum - 0.68;
                float kneeLum = 0.68 + 0.218 * (1.0 - exp(-h * 4.25));
                col = col * (kneeLum / max(lum, 0.0001));
            }
            return clamp(col, 0.0, 0.905);
        }

        float3 sampleNineTapBlur(float2 fragCoord, float r) {
            float d = r * 0.7071;
            return inputShader.eval(fragCoord).rgb * 0.20
                + (inputShader.eval(fragCoord + float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord - float2(r, 0.0)).rgb
                 + inputShader.eval(fragCoord + float2(0.0, r)).rgb
                 + inputShader.eval(fragCoord - float2(0.0, r)).rgb) * 0.12
                + (inputShader.eval(fragCoord + float2(d, d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, d)).rgb
                 + inputShader.eval(fragCoord + float2(d, -d)).rgb
                 + inputShader.eval(fragCoord + float2(-d, -d)).rgb) * 0.08;
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float resScale = clamp(max(safeRes.x, safeRes.y) / 1080.0, 0.85, 2.0);

            // 1. Vintage plastic/toy lens softness (9-tap blur, radius 1.1px - 1.5px, 50% mix)
            float rBlur = 1.30 * resScale;
            float3 center = inputShader.eval(fragCoord).rgb;
            float3 blurred = sampleNineTapBlur(fragCoord, rBlur);
            float3 col = mix(center, blurred, 0.50);

            // 2. Exposure + chalky highlight compression above luminance 0.68 -> max ~0.895
            col = chalkyHighlightCompress(clamp(col * evMul, 0.0, 1.45));

            // 3. Matte & chalky tone curve (contrast ~0.82, dusty charcoal-brown blacks 0.095/0.088/0.082)
            float3 softLin = clamp((col - 0.5) * 0.96 + 0.5, 0.0, 1.0);
            float3 sCurve = col * col * (3.0 - 2.0 * col);
            float3 curved = mix(softLin, sCurve, 0.16);
            float3 c = mix(float3(0.095, 0.088, 0.082), float3(0.904, 0.895, 0.876), curved);

            // 4. Faded pastel saturation (0.77)
            float lum0 = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(lum0) + (c - float3(lum0)) * 0.77, 0.0, 0.91);

            // 5. Gentle skin-tone warm-tan guard (tame vivid orange/red cast)
            float maxC = max(c.r, max(c.g, c.b));
            float minC = min(c.r, min(c.g, c.b));
            float d = maxC - minC;
            if (d > 0.004) {
                float l = 0.5 * (maxC + minC);
                float denom = (l > 0.5) ? max(2.0 - maxC - minC, 0.001) : max(maxC + minC, 0.001);
                float s = d / denom;
                float h = 0.0;
                if (maxC == c.r) {
                    h = ((c.g - c.b) / d + ((c.g < c.b) ? 6.0 : 0.0)) * 60.0;
                } else if (maxC == c.g) {
                    h = ((c.b - c.r) / d + 2.0) * 60.0;
                } else {
                    h = ((c.r - c.g) / d + 4.0) * 60.0;
                }
                float skinMask = smoothstep(8.0, 18.0, h)
                    * (1.0 - smoothstep(38.0, 50.0, h))
                    * smoothstep(0.10, 0.24, s)
                    * smoothstep(0.26, 0.44, l)
                    * (1.0 - smoothstep(0.80, 0.91, l));
                if (skinMask > 0.001) {
                    float sLum = dot(c, float3(0.299, 0.587, 0.114));
                    float3 mutedTan = mix(float3(sLum), c, 0.86) + float3(-0.004, 0.004, 0.006);
                    c = mix(c, clamp(mutedTan, 0.0, 0.91), skinMask);
                }
            }

            // 6. Nostalgic warm print cast on midtones & highlights + cool dusty slate/mauve shadows
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float midHighMask = smoothstep(0.28, 0.72, lum);
            c += float3(0.018, 0.008, -0.018) * midHighMask;

            float shadowMask = 1.0 - smoothstep(0.14, 0.48, lum);
            c += float3(0.006, 0.0, 0.012) * shadowMask;
            c = clamp(c, float3(0.082, 0.078, 0.074), float3(0.908, 0.900, 0.884));

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.0);
                c *= (1.0 + fCenter * flashStrength * 0.20 - (1.0 - fCenter) * flashStrength * 0.10);
            }

            // 7. Wide soft vignette (0.21 toward dusty charcoal-brown, never pure black corners)
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.36, 0.94, length(vd)) * 0.21;
            c = mix(c, float3(0.095, 0.088, 0.082), vig);

            // 8. Organic warm-tinted analog print grain (0.062) applied AFTER soft blur
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float grainWeight = 0.58 + 0.42 * (4.0 * gLum * (1.0 - gLum));
            float2 pxCoord = floor(fragCoord);
            float n = (hash21(pxCoord) + hash21(pxCoord + float2(23.0, 47.0)) - 1.0) * 0.062 * grainWeight;
            c += float3(n * 1.03, n * 1.00, n * 0.94);

            return half4(clamp(c, 0.0, 0.92), 1.0);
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
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.45f))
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

    /**
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "HAPPINESS" still photo export:
     * 9-tap toy lens softness (1.30px scaled proportionally, 50% blend, zero sharpening) ->
     * chalky highlight shoulder (>0.68 -> ~0.895 max) -> matte dusty charcoal-brown blacks
     * (0.095, 0.088, 0.082) -> faded pastel saturation (0.77) -> natural warm-tan skin guard ->
     * warm nostalgic midtone/highlight cast + cool dusty slate/mauve shadows -> wide soft vignette
     * (0.21) -> organic warm monochrome analog print grain (0.062) AFTER blur.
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

        // 1. Vintage plastic/toy lens softness (scaled proportionally to output resolution)
        val resScale = (max(w, h).toFloat() / 1080f).coerceIn(0.85f, 2.0f)
        val rPx = BLUR_RADIUS_PX * resScale
        val dPx = rPx * 0.7071f
        val invMix = 1f - BLUR_MIX

        val softenedPx = IntArray(w * h)
        val tmp = FloatArray(3)
        for (y in 0 until h) {
            val row = y * w
            val fy = y.toFloat()
            for (x in 0 until w) {
                val fx = x.toFloat()
                val c00 = srcPx[row + x]
                val origR = ((c00 shr 16) and 0xFF).toFloat()
                val origG = ((c00 shr 8) and 0xFF).toFloat()
                val origB = (c00 and 0xFF).toFloat()

                var br = origR * 0.20f
                var bg = origG * 0.20f
                var bb = origB * 0.20f

                sampleBilinearRgb(srcPx, w, h, fx + rPx, fy, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(srcPx, w, h, fx - rPx, fy, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(srcPx, w, h, fx, fy + rPx, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(srcPx, w, h, fx, fy - rPx, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f

                sampleBilinearRgb(srcPx, w, h, fx + dPx, fy + dPx, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(srcPx, w, h, fx - dPx, fy + dPx, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(srcPx, w, h, fx + dPx, fy - dPx, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(srcPx, w, h, fx - dPx, fy - dPx, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f

                val sr = (origR * invMix + br * BLUR_MIX).toInt().coerceIn(0, 255)
                val sg = (origG * invMix + bg * BLUR_MIX).toInt().coerceIn(0, 255)
                val sb = (origB * invMix + bb * BLUR_MIX).toInt().coerceIn(0, 255)
                softenedPx[row + x] = (0xFF shl 24) or (sr shl 16) or (sg shl 8) or sb
            }
        }

        // 2. Tone curve + faded palette + split toning + vignette + warm analog grain
        val evMul = 2f.pow(evStep * 0.45f)
        var rngState = (seed xor 0x1956BEEFL).toInt()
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

                // Exposure + chalky highlight compression above luminance 0.68 -> max ~0.895
                var r0 = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var g0 = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var b0 = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val inLum = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                if (inLum > SHOULDER_START) {
                    val hExcess = inLum - SHOULDER_START
                    val kneeLum = SHOULDER_START + 0.218f * (1f - exp((-hExcess * 4.25f).toDouble()).toFloat())
                    val ratio = kneeLum / max(inLum, 0.0001f)
                    r0 *= ratio
                    g0 *= ratio
                    b0 *= ratio
                }
                r0 = r0.coerceIn(0f, 0.905f)
                g0 = g0.coerceIn(0f, 0.905f)
                b0 = b0.coerceIn(0f, 0.905f)

                // Matte & chalky tone curve (dusty charcoal-brown lifted blacks + soft white point)
                val lr0 = ((r0 - 0.5f) * 0.96f + 0.5f).coerceIn(0f, 1f)
                val lg0 = ((g0 - 0.5f) * 0.96f + 0.5f).coerceIn(0f, 1f)
                val lb0 = ((b0 - 0.5f) * 0.96f + 0.5f).coerceIn(0f, 1f)
                val sr0 = r0 * r0 * (3f - 2f * r0)
                val sg0 = g0 * g0 * (3f - 2f * g0)
                val sb0 = b0 * b0 * (3f - 2f * b0)
                val cr = lr0 + (sr0 - lr0) * 0.16f
                val cg = lg0 + (sg0 - lg0) * 0.16f
                val cb = lb0 + (sb0 - lb0) * 0.16f

                var r = BLACK_LIFT_R + (WHITE_R - BLACK_LIFT_R) * cr
                var g = BLACK_LIFT_G + (WHITE_G - BLACK_LIFT_G) * cg
                var b = BLACK_LIFT_B + (WHITE_B - BLACK_LIFT_B) * cb

                // Faded pastel saturation (0.77)
                val lum0 = 0.299f * r + 0.587f * g + 0.114f * b
                r = (lum0 + (r - lum0) * GLOBAL_SATURATION).coerceIn(0f, 0.91f)
                g = (lum0 + (g - lum0) * GLOBAL_SATURATION).coerceIn(0f, 0.91f)
                b = (lum0 + (b - lum0) * GLOBAL_SATURATION).coerceIn(0f, 0.91f)

                // Gentle skin-tone warm-tan guard (tame vivid orange/red cast)
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val d = maxC - minC
                if (d > 0.004f) {
                    val l = 0.5f * (maxC + minC)
                    val denom = if (l > 0.5f) max(2f - maxC - minC, 0.001f) else max(maxC + minC, 0.001f)
                    val s = d / denom
                    val hDeg = when {
                        maxC == r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
                        maxC == g -> ((b - r) / d + 2f) * 60f
                        else -> ((r - g) / d + 4f) * 60f
                    }
                    val skinMask = smoothstep(8f, 18f, hDeg) *
                        (1f - smoothstep(38f, 50f, hDeg)) *
                        smoothstep(0.10f, 0.24f, s) *
                        smoothstep(0.26f, 0.44f, l) *
                        (1f - smoothstep(0.80f, 0.91f, l))
                    if (skinMask > 0.001f) {
                        val sLum = 0.299f * r + 0.587f * g + 0.114f * b
                        val mtR = (sLum + (r - sLum) * 0.86f - 0.004f).coerceIn(0f, 0.91f)
                        val mtG = (sLum + (g - sLum) * 0.86f + 0.004f).coerceIn(0f, 0.91f)
                        val mtB = (sLum + (b - sLum) * 0.86f + 0.006f).coerceIn(0f, 0.91f)
                        r += (mtR - r) * skinMask
                        g += (mtG - g) * skinMask
                        b += (mtB - b) * skinMask
                    }
                }

                // Nostalgic warm cast on midtones & highlights + cool dusty slate/mauve shadows
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val midHighMask = smoothstep(0.28f, 0.72f, lum)
                r += WARM_MID_R * midHighMask
                g += WARM_MID_G * midHighMask
                b += WARM_MID_B * midHighMask

                val shadowMask = 1f - smoothstep(0.14f, 0.48f, lum)
                r = (r + SHADOW_SLATE_R * shadowMask).coerceIn(0.082f, 0.908f)
                g = g.coerceIn(0.078f, 0.900f)
                b = (b + SHADOW_SLATE_B * shadowMask).coerceIn(0.074f, 0.884f)

                // Optional flash & gel
                val uvx = x * invW
                val dx = uvx - 0.5f
                if (flashStrength > 0f || gelColor != null) {
                    val fc = exp((-(dx * dx + dy * dy) * 4.0f).toDouble()).toFloat()
                    if (flashStrength > 0f) {
                        val boost = 1f + fc * flashStrength * 0.20f - (1f - fc) * flashStrength * 0.10f
                        r *= boost; g *= boost; b *= boost
                    }
                    if (gelColor != null) {
                        val gm = 0.24f * (0.4f + 0.6f * fc)
                        r = r * (1f - gm) + gelColor.red * gm
                        g = g * (1f - gm) + gelColor.green * gm
                        b = b * (1f - gm) + gelColor.blue * gm
                    }
                }

                // Wide soft vignette (0.21 toward dusty charcoal-brown)
                val vig = smoothstep(0.36f, 0.94f, hypot(dx, dy)) * VIGNETTE_STRENGTH
                r += (BLACK_LIFT_R - r) * vig
                g += (BLACK_LIFT_G - g) * vig
                b += (BLACK_LIFT_B - b) * vig

                // Organic warm-tinted analog print grain (0.062) AFTER soft blur
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val grainWeight = 0.58f + 0.42f * (4f * gLum * (1f - gLum))
                val n = (nextUnitFloat() + nextUnitFloat() - 1f) * GRAIN_AMOUNT * grainWeight

                val outR = ((r + n * 1.03f).coerceIn(0f, 0.92f) * 255f).toInt()
                val outG = ((g + n * 1.00f).coerceIn(0f, 0.92f) * 255f).toInt()
                val outB = ((b + n * 0.94f).coerceIn(0f, 0.92f) * 255f).toInt()
                outPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        graded.setPixels(outPx, 0, w, 0, 0, w, h)
        return graded
    }
}
