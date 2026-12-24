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

/**
 * Single source of truth for Camera "Funsaver" (`id = "fr2"`, 35mm Disposable Camera — ISO 800).
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and full-bleed 3:2 exported photos match.
 *
 * Calibrated for an authentic drugstore disposable print feel:
 * - Global plastic-lens optical softness (~1.65px radius, 56% blend; softer at corners) with zero sharpening
 * - Soft warm-cream halation/bloom on bright bulbs & speculars (`smoothstep(0.62, 0.92, lum)`, 0.25 intensity)
 * - Low-contrast matte curve (0.88), milky lifted blacks (0.075) with dusty cool-slate/teal cast, soft white point (0.930)
 * - Muted analog color palette (0.85 global sat), soft coral-red shift, capped blue/green peaks
 * - Soft spatially-filtered monochrome ISO 800 grain (0.055) with zero harsh chroma speckle
 * - Preserved disposable corner vignette (0.29 normal / 0.39 flash) and xenon flash falloff
 */
object Fr2DisposableTone {
    // 1. Lifted Milky Shadows & Low-Contrast Matte Print Curve
    const val CONTRAST = 0.88f                   // 0.86f - 0.90f soft low-contrast print curve
    const val BLACK_LIFT = 0.075f                // 0.065f - 0.085f milky dark-charcoal floor
    const val WHITE_POINT = 0.930f               // 0.92f - 0.94f soft lab-scan white point
    const val WHITE_R = 0.936f
    const val WHITE_G = 0.928f
    const val WHITE_B = 0.910f
    const val SHADOW_COOL_R = -0.008f            // dusty cool-slate/teal shadow tint (lum < 0.45)
    const val SHADOW_COOL_G = 0.012f
    const val SHADOW_COOL_B = 0.024f
    const val SHADOW_MASK_HIGH = 0.45f

    const val HIGHLIGHT_ROLLOFF_START = 0.68f    // creamy highlight roll-off (lum > 0.68)
    const val FLASH_HIGHLIGHT_START = 0.72f      // soft flash skin highlight knee
    const val HIGHLIGHT_WARM_R = 0.014f          // warm cream highlight cast (lum > 0.68)
    const val HIGHLIGHT_WARM_G = 0.008f
    const val HIGHLIGHT_WARM_B = -0.012f
    const val HIGHLIGHT_MASK_LOW = 0.68f

    // 2. Muted Analog Color Palette
    const val GLOBAL_SATURATION = 0.85f          // 0.82f - 0.88f calm print saturation
    const val CORAL_RED_G_SHIFT = 0.022f         // soften deep red toward warm coral
    const val CORAL_RED_B_SHIFT = 0.010f
    const val PEAK_BLUE_SAT_CAP = 0.12f          // tame neon blue peaks
    const val PEAK_GREEN_SAT_CAP = 0.14f         // tame neon green peaks

    // 3. Single-Element Plastic Lens Optics (Global Softness + Halation, Zero Sharpening)
    const val GLOBAL_BLUR_RADIUS_PX = 1.65f      // 1.4px - 1.9px global optical softness
    const val EDGE_BLUR_RADIUS_PX = 2.40f        // softer toward corners
    const val GLOBAL_BLUR_MIX = 0.56f            // 50% - 60% blend across whole frame
    const val EDGE_BLUR_MIX = 0.78f              // stronger corner blur blend
    const val CA_STRENGTH = 0.0025f              // subtle lateral CA (Red out / Blue in)
    const val BLOOM_THRESHOLD_LOW = 0.62f        // smoothstep(0.62, 0.92, lum)
    const val BLOOM_THRESHOLD_HIGH = 0.92f
    const val BLOOM_INTENSITY = 0.25f            // 0.22f - 0.28f warm-cream bulb glow
    const val VIGNETTE_NORMAL = 0.29f            // 0.26f - 0.32f non-flash corner vignette
    const val VIGNETTE_FLASH = 0.39f             // 0.36f - 0.42f flash active vignette

    // 4. Xenon Disposable Flash Character
    const val FLASH_CENTER_LIFT = 0.08f          // on-axis center-lower radial light boost
    const val FLASH_CENTER_Y = 0.56f             // slightly below frame center
    const val FLASH_BLOOM_BOOST = 0.05f          // gentle extra halation when flash fires

    // 5. Soft Filtered ISO 800 Monochrome Film Grain
    const val GRAIN_AMOUNT = 0.055f              // 0.048f - 0.062f soft luminance grain

    /**
     * Adreno-safe AGSL shader (zero `pow()`, strictly ascending `smoothstep`, fast tap count)
     * implementing Funsaver Disposable 35mm ISO 800 grading for live PreviewView on API 33+.
     */
    val AGSL_SHADER: String = """
        uniform shader inputShader;
        uniform float2 resolution;
        uniform float evMul;
        uniform float flashActive;

        float hash21(float2 p) {
            float2 wp = mod(floor(p), 512.0);
            float2 q = fract(wp * float2(0.1031, 0.1030));
            q += dot(q, q.yx + 33.33);
            return fract((q.x + q.y) * q.x);
        }

        // Bilinearly filtered soft luminance grain (avoids sharp digital 1px speckles)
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

        float3 sampleClamped(float2 coord, float2 safeRes) {
            return inputShader.eval(clamp(coord, float2(0.0, 0.0), safeRes - float2(1.0, 1.0))).rgb;
        }

        float3 sampleLateralCA(float2 coord, float2 safeRes) {
            float2 uv = coord / safeRes;
            float2 dir = uv - float2(0.5, 0.5);
            float dist2 = dot(dir, dir);
            float2 shiftPx = dir * (0.0025 * dist2) * safeRes;
            float r = sampleClamped(coord + shiftPx, safeRes).r;
            float g = sampleClamped(coord, safeRes).g;
            float b = sampleClamped(coord - shiftPx, safeRes).b;
            return float3(r, g, b);
        }

        float3 samplePlasticBlur(float2 fragCoord, float r, float2 safeRes) {
            float d = r * 0.7071;
            return sampleClamped(fragCoord, safeRes) * 0.22
                + (sampleClamped(fragCoord + float2(r, 0.0), safeRes)
                 + sampleClamped(fragCoord - float2(r, 0.0), safeRes)
                 + sampleClamped(fragCoord + float2(0.0, r), safeRes)
                 + sampleClamped(fragCoord - float2(0.0, r), safeRes)) * 0.12
                + (sampleClamped(fragCoord + float2(d, d), safeRes)
                 + sampleClamped(fragCoord + float2(-d, d), safeRes)
                 + sampleClamped(fragCoord + float2(d, -d), safeRes)
                 + sampleClamped(fragCoord + float2(-d, -d), safeRes)) * 0.075;
        }

        float3 highlightRollOff(float3 col, float startLum, float maxLum) {
            float lum = dot(col, float3(0.299, 0.587, 0.114));
            if (lum > startLum) {
                float head = max(maxLum - startLum, 0.04);
                float h = lum - startLum;
                float knee = startLum + head * (1.0 - exp(-h * (2.4 / head)));
                col *= (knee / max(lum, 0.0001));
            }
            return clamp(col, 0.0, maxLum);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float resScale = clamp(max(safeRes.x, safeRes.y) / 1080.0, 0.85, 2.2);

            float2 centerDelta = uv - float2(0.5, 0.5);
            float dist = length(centerDelta);

            // 1. Subtle lateral chromatic aberration (Red out / Blue in)
            float3 centerRaw = sampleClamped(fragCoord, safeRes);
            float3 caCenter = sampleLateralCA(fragCoord, safeRes);

            // 2. Global plastic-lens optical softness across full frame (~1.65px @ 56%, softer at edges)
            float edgeT = smoothstep(0.28, 0.78, dist);
            float rBlur = mix(1.65, 2.40, edgeT) * resScale;
            float3 optBlur = samplePlasticBlur(fragCoord, rBlur, safeRes);
            float blurMix = mix(0.56, 0.78, edgeT);
            float3 col = clamp(caCenter + (optBlur - centerRaw) * blurMix, 0.0, 1.45);

            // 3. Soft warm-cream halation/bloom on bright bulbs & speculars (threshold 0.62 -> 0.92)
            float br1 = 3.5 * resScale;
            float br2 = 7.2 * resScale;
            float3 innerBloom = (
                sampleClamped(fragCoord + float2(br1, br1 * 0.4), safeRes) +
                sampleClamped(fragCoord + float2(-br1, -br1 * 0.4), safeRes) +
                sampleClamped(fragCoord + float2(-br1 * 0.4, br1), safeRes) +
                sampleClamped(fragCoord + float2(br1 * 0.4, -br1), safeRes)
            ) * 0.25;
            float3 outerBloom = (
                sampleClamped(fragCoord + float2(br2, 0.0), safeRes) +
                sampleClamped(fragCoord - float2(br2, 0.0), safeRes) +
                sampleClamped(fragCoord + float2(0.0, br2), safeRes) +
                sampleClamped(fragCoord - float2(0.0, br2), safeRes)
            ) * 0.25;
            float3 bAvg = innerBloom * 0.58 + outerBloom * 0.42;
            float bLum = dot(bAvg, float3(0.299, 0.587, 0.114));
            float bloomMask = smoothstep(0.62, 0.92, bLum);
            float bloomPower = (flashActive > 0.5) ? (0.25 + 0.05) : 0.25;
            float3 warmBloom = bAvg * float3(1.06, 0.98, 0.86);
            col = clamp(col + warmBloom * (bloomMask * bloomPower), 0.0, 1.45);

            // 4. Exposure + On-axis xenon flash radial lift (+0.08 center-lower)
            col = clamp(col * evMul, 0.0, 1.45);
            if (flashActive > 0.5) {
                float2 fd = uv - float2(0.5, 0.56);
                float centerLight = exp(-dot(fd, fd) * 4.6);
                col += col * (centerLight * 0.14) + float3(0.08, 0.075, 0.068) * centerLight;
            }

            // 5. Creamy lab-scan highlight roll-off (0.68 normal, 0.72 flash) -> soft white point 0.930
            float rollStart = (flashActive > 0.5) ? 0.72 : 0.68;
            col = highlightRollOff(col, rollStart, 0.936);

            // 6. Low-contrast matte print curve (contrast 0.88) mapped cleanly onto milky blacks (0.075)
            //    and soft scan-lab paper white (0.936, 0.928, 0.910) with zero crushed shadow band
            float3 lowC = clamp((col - 0.5) * 0.88 + 0.5, 0.0, 1.0);
            float3 tNorm = clamp((lowC - 0.06) / 0.88, 0.0, 1.0);
            float3 c = mix(float3(0.075, 0.076, 0.080), float3(0.936, 0.928, 0.910), tNorm);

            // 7. Muted global saturation (0.85) so reds/blues/yellows stay calm and filmic
            float gSatLum = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(gSatLum) + (c - float3(gSatLum)) * 0.85, 0.0, 0.94);

            // 8. Analog dye shifts: soften deep red -> coral, cap neon blue & green peaks
            float maxC = max(c.r, max(c.g, c.b));
            float minC = min(c.r, min(c.g, c.b));
            float d = maxC - minC;
            if (d > 0.005) {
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

                float satTrim = 1.0;

                // Soften intense red -> warm faded coral
                float redMask = ((1.0 - smoothstep(14.0, 32.0, h)) + smoothstep(326.0, 348.0, h));
                redMask = clamp(redMask, 0.0, 1.0) * smoothstep(0.18, 0.48, s);
                if (redMask > 0.001) {
                    c.g += 0.022 * redMask;
                    c.b += 0.010 * redMask;
                    satTrim -= 0.06 * redMask;
                }

                // Tame neon yellow-green / green peaks toward muted olive-teal
                float greenMask = smoothstep(66.0, 92.0, h) * (1.0 - smoothstep(148.0, 174.0, h)) * smoothstep(0.12, 0.36, s);
                if (greenMask > 0.001) {
                    c.r -= 0.012 * greenMask;
                    c.b += 0.014 * greenMask;
                    satTrim -= 0.14 * greenMask * smoothstep(0.24, 0.64, s);
                }

                // Hold back bright digital blue peaks toward calm slate-cyan
                float blueMask = smoothstep(184.0, 212.0, h) * (1.0 - smoothstep(254.0, 282.0, h)) * smoothstep(0.14, 0.38, s);
                if (blueMask > 0.001) {
                    c.g += 0.010 * blueMask;
                    satTrim -= 0.12 * blueMask * smoothstep(0.28, 0.68, s);
                }

                float cLum = dot(c, float3(0.299, 0.587, 0.114));
                c = clamp(float3(cLum) + (c - float3(cLum)) * max(satTrim, 0.72), 0.0, 0.94);
            }

            // 9. Dusty cool-slate/teal milky shadows (lum < 0.45) & warm cream highlight cast (lum > 0.68)
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.06, 0.45, lum);
            c += float3(-0.008, 0.012, 0.024) * shadowMask;

            float highMask = smoothstep(0.68, 0.92, lum);
            float warmHScale = (flashActive > 0.5) ? 1.15 : 1.0;
            c += float3(0.014, 0.008, -0.012) * (highMask * warmHScale);

            // 10. Signature Funsaver corner vignette (0.29 normal / 0.39 flash) into milky dark slate
            float vigStrength = (flashActive > 0.5) ? 0.39 : 0.29;
            float vig = smoothstep(0.32, 0.92, dist) * vigStrength;
            c = mix(c, float3(0.058, 0.068, 0.078), vig);

            // 11. Organic soft spatially-filtered monochrome grain (0.055), richest in midtones & lifted shadows
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float hiFade = 1.0 - smoothstep(0.68, 0.95, gLum);
            float grainWeight = (0.58 + 0.42 * (4.0 * gLum * (1.0 - gLum))) * (0.45 + 0.55 * hiFade);
            float g1 = softGrain(fragCoord * 0.68);
            float g2 = softGrain(fragCoord * 0.92 + float2(19.0, 37.0));
            float n = ((g1 * 0.72 + g2 * 0.28) - 0.5) * 2.0 * 0.055 * grainWeight;
            c += float3(n, n, n);

            return half4(clamp(c, 0.0, 1.0), 1.0);
        }
    """.trimIndent()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createRuntimeShader(
        width: Float,
        height: Float,
        evStep: Float,
        isFlashShot: Boolean
    ): RuntimeShader {
        val shader = RuntimeShader(AGSL_SHADER)
        shader.setFloatUniform("resolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.45f))
        shader.setFloatUniform("flashActive", if (isFlashShot) 1f else 0f)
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

    private fun sampleBilinearChannel(
        src: IntArray,
        w: Int,
        h: Int,
        fx: Float,
        fy: Float,
        shift: Int
    ): Float {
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
        val v00 = (src[row0 + x0] shr shift) and 0xFF
        val v10 = (src[row0 + x1] shr shift) and 0xFF
        val v01 = (src[row1 + x0] shr shift) and 0xFF
        val v11 = (src[row1 + x1] shr shift) and 0xFF

        return v00 * (itx * ity) +
            v10 * (tx * ity) +
            v01 * (itx * ty) +
            v11 * (tx * ty)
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
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "Funsaver" 3:2 full-bleed export:
     * 1. Subtle lateral chromatic aberration (Red out +0.0025*dist^2 / Blue in -0.0025*dist^2)
     * 2. Global plastic lens softness (~1.65px @ 56%, softer edges ~2.40px @ 78%, zero sharpening)
     * 3. Warm-cream halation/bloom on bright bulbs & speculars (`smoothstep(0.62, 0.92, lum)`, 0.25)
     * 4. On-axis xenon flash radial lift (+0.08 center-lower) when flash is enabled
     * 5. Creamy roll-off (0.68 normal / 0.72 flash) -> low-contrast curve (0.88), milky black (0.075), soft white (0.930)
     * 6. Muted global saturation (0.85), soft coral-red shift, capped blue/green peaks
     * 7. Dusty cool-slate/teal shadows (lum < 0.45) + warm cream highlight cast (lum > 0.68)
     * 8. Corner vignette (0.29 normal / 0.39 flash) + soft filtered monochrome grain (0.055)
     */
    fun applyFullPipeline(
        src: Bitmap,
        evStep: Float,
        flashStrength: Float,
        colorFlashGel: ColorFlashGel,
        seed: Long
    ): Bitmap {
        val isFlashShot = flashStrength > 0.05f
        val w = src.width
        val h = src.height
        val wf = w.toFloat().coerceAtLeast(1f)
        val hf = h.toFloat().coerceAtLeast(1f)
        val invW = 1f / wf
        val invH = 1f / hf
        val resScale = (max(wf, hf) / 1080f).coerceIn(0.85f, 2.2f)

        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)

        // Pass 1: Subtle lateral chromatic aberration (Red outward, Blue inward)
        val caPx = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val fy = y.toFloat()
            val dirY = y * invH - 0.5f
            val dirY2 = dirY * dirY
            for (x in 0 until w) {
                val fx = x.toFloat()
                val dirX = x * invW - 0.5f
                val dist2 = dirX * dirX + dirY2
                val sf = CA_STRENGTH * dist2
                val sx = dirX * sf * wf
                val sy = dirY * sf * hf

                val r = sampleBilinearChannel(srcPx, w, h, fx + sx, fy + sy, 16).toInt().coerceIn(0, 255)
                val g = (srcPx[row + x] shr 8) and 0xFF
                val b = sampleBilinearChannel(srcPx, w, h, fx - sx, fy - sy, 0).toInt().coerceIn(0, 255)
                caPx[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        // Pass 2: Global plastic lens softness + warm-cream halation/bloom + milky print curve + soft grain
        val evMul = 2f.pow(evStep * 0.45f)
        val vigStrength = if (isFlashShot) VIGNETTE_FLASH else VIGNETTE_NORMAL
        val rollStart = if (isFlashShot) FLASH_HIGHLIGHT_START else HIGHLIGHT_ROLLOFF_START
        val bloomPower = if (isFlashShot) BLOOM_INTENSITY + FLASH_BLOOM_BOOST else BLOOM_INTENSITY
        val br1 = 3.5f * resScale
        val br2 = 7.2f * resScale
        val seedInt = (seed xor 0x2F2F800L).toInt()
        val gelColor = colorFlashGel.color
        val tmp = FloatArray(3)
        val outPx = IntArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            val fy = y.toFloat()
            val uvy = y * invH
            val dy = uvy - 0.5f
            val fdy = uvy - FLASH_CENTER_Y
            for (x in 0 until w) {
                val idx = row + x
                val fx = x.toFloat()
                val uvx = x * invW
                val dx = uvx - 0.5f
                val dist = hypot(dx, dy)

                val c00 = caPx[idx]
                val origR = ((c00 shr 16) and 0xFF).toFloat()
                val origG = ((c00 shr 8) and 0xFF).toFloat()
                val origB = (c00 and 0xFF).toFloat()

                val edgeT = smoothstep(0.28f, 0.78f, dist)
                val rBlur = (GLOBAL_BLUR_RADIUS_PX +
                    (EDGE_BLUR_RADIUS_PX - GLOBAL_BLUR_RADIUS_PX) * edgeT) * resScale
                val dBlur = rBlur * 0.7071f

                var br = origR * 0.22f
                var bg = origG * 0.22f
                var bb = origB * 0.22f

                sampleBilinearRgb(caPx, w, h, fx + rBlur, fy, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(caPx, w, h, fx - rBlur, fy, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(caPx, w, h, fx, fy + rBlur, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(caPx, w, h, fx, fy - rBlur, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f

                sampleBilinearRgb(caPx, w, h, fx + dBlur, fy + dBlur, tmp)
                br += tmp[0] * 0.075f; bg += tmp[1] * 0.075f; bb += tmp[2] * 0.075f
                sampleBilinearRgb(caPx, w, h, fx - dBlur, fy + dBlur, tmp)
                br += tmp[0] * 0.075f; bg += tmp[1] * 0.075f; bb += tmp[2] * 0.075f
                sampleBilinearRgb(caPx, w, h, fx + dBlur, fy - dBlur, tmp)
                br += tmp[0] * 0.075f; bg += tmp[1] * 0.075f; bb += tmp[2] * 0.075f
                sampleBilinearRgb(caPx, w, h, fx - dBlur, fy - dBlur, tmp)
                br += tmp[0] * 0.075f; bg += tmp[1] * 0.075f; bb += tmp[2] * 0.075f

                val blurMix = GLOBAL_BLUR_MIX + (EDGE_BLUR_MIX - GLOBAL_BLUR_MIX) * edgeT
                var r = (origR + (br - origR) * blurMix) / 255f
                var g = (origG + (bg - origG) * blurMix) / 255f
                var b = (origB + (bb - origB) * blurMix) / 255f

                // Soft warm-cream halation/bloom (always active for bulbs, lights & speculars)
                var inR = 0f; var inG = 0f; var inB = 0f
                val br1y = br1 * 0.4f
                sampleBilinearRgb(caPx, w, h, fx + br1, fy + br1y, tmp)
                inR += tmp[0]; inG += tmp[1]; inB += tmp[2]
                sampleBilinearRgb(caPx, w, h, fx - br1, fy - br1y, tmp)
                inR += tmp[0]; inG += tmp[1]; inB += tmp[2]
                sampleBilinearRgb(caPx, w, h, fx - br1y, fy + br1, tmp)
                inR += tmp[0]; inG += tmp[1]; inB += tmp[2]
                sampleBilinearRgb(caPx, w, h, fx + br1y, fy - br1, tmp)
                inR += tmp[0]; inG += tmp[1]; inB += tmp[2]
                inR /= 1020f; inG /= 1020f; inB /= 1020f

                var outBR = 0f; var outBG = 0f; var outBB = 0f
                sampleBilinearRgb(caPx, w, h, fx + br2, fy, tmp)
                outBR += tmp[0]; outBG += tmp[1]; outBB += tmp[2]
                sampleBilinearRgb(caPx, w, h, fx - br2, fy, tmp)
                outBR += tmp[0]; outBG += tmp[1]; outBB += tmp[2]
                sampleBilinearRgb(caPx, w, h, fx, fy + br2, tmp)
                outBR += tmp[0]; outBG += tmp[1]; outBB += tmp[2]
                sampleBilinearRgb(caPx, w, h, fx, fy - br2, tmp)
                outBR += tmp[0]; outBG += tmp[1]; outBB += tmp[2]
                outBR /= 1020f; outBG /= 1020f; outBB /= 1020f

                val bAvgR = inR * 0.58f + outBR * 0.42f
                val bAvgG = inG * 0.58f + outBG * 0.42f
                val bAvgB = inB * 0.58f + outBB * 0.42f
                val bLum = 0.299f * bAvgR + 0.587f * bAvgG + 0.114f * bAvgB
                val bloomMask = smoothstep(BLOOM_THRESHOLD_LOW, BLOOM_THRESHOLD_HIGH, bLum)
                r = (r + bAvgR * 1.06f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                g = (g + bAvgG * 0.98f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                b = (b + bAvgB * 0.86f * bloomMask * bloomPower).coerceIn(0f, 1.45f)

                // Exposure + On-axis xenon flash center-lower lift (+0.08)
                r = (r * evMul).coerceIn(0f, 1.45f)
                g = (g * evMul).coerceIn(0f, 1.45f)
                b = (b * evMul).coerceIn(0f, 1.45f)
                if (isFlashShot) {
                    val fdx = dx
                    val centerLight = exp((-(fdx * fdx + fdy * fdy) * 4.6f).toDouble()).toFloat()
                    r += r * (centerLight * 0.14f) + FLASH_CENTER_LIFT * centerLight
                    g += g * (centerLight * 0.14f) + (FLASH_CENTER_LIFT - 0.005f) * centerLight
                    b += b * (centerLight * 0.14f) + (FLASH_CENTER_LIFT - 0.012f) * centerLight
                }

                // Creamy lab-scan highlight roll-off (0.68 normal, 0.72 flash) -> soft white point 0.930
                val inLum = 0.299f * r + 0.587f * g + 0.114f * b
                if (inLum > rollStart) {
                    val head = max(WHITE_R - rollStart, 0.04f)
                    val hExcess = inLum - rollStart
                    val knee = rollStart + head * (1f - exp((-hExcess * (2.4f / head)).toDouble()).toFloat())
                    val ratio = knee / max(inLum, 0.0001f)
                    r *= ratio; g *= ratio; b *= ratio
                }
                r = r.coerceIn(0f, WHITE_R)
                g = g.coerceIn(0f, WHITE_R)
                b = b.coerceIn(0f, WHITE_R)

                // Low-contrast matte print curve (contrast 0.88) mapped cleanly onto milky blacks (0.075)
                // and soft scan-lab paper white (0.936, 0.928, 0.910)
                val lr = ((r - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val lg = ((g - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val lb = ((b - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val tr = ((lr - 0.06f) / CONTRAST).coerceIn(0f, 1f)
                val tg = ((lg - 0.06f) / CONTRAST).coerceIn(0f, 1f)
                val tb = ((lb - 0.06f) / CONTRAST).coerceIn(0f, 1f)

                r = BLACK_LIFT + (WHITE_R - BLACK_LIFT) * tr
                g = (BLACK_LIFT + 0.001f) + (WHITE_G - (BLACK_LIFT + 0.001f)) * tg
                b = (BLACK_LIFT + 0.005f) + (WHITE_B - (BLACK_LIFT + 0.005f)) * tb

                // Muted global saturation (0.85)
                val gSatLum = 0.299f * r + 0.587f * g + 0.114f * b
                r = (gSatLum + (r - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.94f)
                g = (gSatLum + (g - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.94f)
                b = (gSatLum + (b - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.94f)

                // Analog dye shifts: soften deep red -> coral, cap neon blue & green peaks
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val d = maxC - minC
                if (d > 0.005f) {
                    val l = 0.5f * (maxC + minC)
                    val denom = if (l > 0.5f) max(2f - maxC - minC, 0.001f) else max(maxC + minC, 0.001f)
                    val s = d / denom
                    val hDeg = when {
                        maxC == r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
                        maxC == g -> ((b - r) / d + 2f) * 60f
                        else -> ((r - g) / d + 4f) * 60f
                    }

                    var satTrim = 1.0f
                    val redMask = ((1f - smoothstep(14f, 32f, hDeg)) + smoothstep(326f, 348f, hDeg))
                        .coerceIn(0f, 1f) * smoothstep(0.18f, 0.48f, s)
                    if (redMask > 0.001f) {
                        g += CORAL_RED_G_SHIFT * redMask
                        b += CORAL_RED_B_SHIFT * redMask
                        satTrim -= 0.06f * redMask
                    }

                    val greenMask = smoothstep(66f, 92f, hDeg) *
                        (1f - smoothstep(148f, 174f, hDeg)) *
                        smoothstep(0.12f, 0.36f, s)
                    if (greenMask > 0.001f) {
                        r -= 0.012f * greenMask
                        b += 0.014f * greenMask
                        satTrim -= PEAK_GREEN_SAT_CAP * greenMask * smoothstep(0.24f, 0.64f, s)
                    }

                    val blueMask = smoothstep(184f, 212f, hDeg) *
                        (1f - smoothstep(254f, 282f, hDeg)) *
                        smoothstep(0.14f, 0.38f, s)
                    if (blueMask > 0.001f) {
                        g += 0.010f * blueMask
                        satTrim -= PEAK_BLUE_SAT_CAP * blueMask * smoothstep(0.28f, 0.68f, s)
                    }

                    val clampedTrim = max(satTrim, 0.72f)
                    val cLum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (cLum + (r - cLum) * clampedTrim).coerceIn(0f, 0.94f)
                    g = (cLum + (g - cLum) * clampedTrim).coerceIn(0f, 0.94f)
                    b = (cLum + (b - cLum) * clampedTrim).coerceIn(0f, 0.94f)
                }

                // Dusty cool-slate/teal milky shadows (lum < 0.45) & warm cream highlight cast (lum > 0.68)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(0.06f, SHADOW_MASK_HIGH, lum)
                r += SHADOW_COOL_R * shadowMask
                g += SHADOW_COOL_G * shadowMask
                b += SHADOW_COOL_B * shadowMask

                val highMask = smoothstep(HIGHLIGHT_MASK_LOW, 0.92f, lum)
                val warmHScale = if (isFlashShot) 1.15f else 1.0f
                r += HIGHLIGHT_WARM_R * highMask * warmHScale
                g += HIGHLIGHT_WARM_G * highMask * warmHScale
                b += HIGHLIGHT_WARM_B * highMask * warmHScale

                if (gelColor != null) {
                    val gm = 0.20f
                    r = r * (1f - gm) + gelColor.red * gm
                    g = g * (1f - gm) + gelColor.green * gm
                    b = b * (1f - gm) + gelColor.blue * gm
                }

                // Corner vignette (0.29 normal / 0.39 flash) into milky dark slate
                val vig = smoothstep(0.32f, 0.92f, dist) * vigStrength
                r += (0.058f - r) * vig
                g += (0.068f - g) * vig
                b += (0.078f - b) * vig

                // Organic soft spatially-filtered monochrome grain (0.055)
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val hiFade = 1f - smoothstep(0.68f, 0.95f, gLum)
                val grainWeight = (0.58f + 0.42f * (4f * gLum * (1f - gLum))) * (0.45f + 0.55f * hiFade)
                val g1 = softGrain(fx * 0.68f, fy * 0.68f, seedInt)
                val g2 = softGrain(fx * 0.92f + 19f, fy * 0.92f + 37f, seedInt + 11)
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
