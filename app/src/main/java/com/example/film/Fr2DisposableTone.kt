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
 * Sweet-spot analog disposable print calibration (matte, rich, never foggy/washed-out):
 * - Light global plastic-lens softness (~1.05px radius @ 30% blend; gentle edge softening) with clear subjects
 * - Tightened warm-cream halation/bloom on bright bulbs & flames (`smoothstep(0.68, 0.95, lum)`, 0.19 intensity)
 * - Balanced soft S-curve contrast (0.98), deep-charcoal lifted blacks (0.032) with thin cool-slate tint, clean white point (0.970)
 * - Alive analog saturation (0.97) with warm red-orange shift (eliminates magenta/pinkish red cast)
 * - Fine organic spatially-filtered monochrome ISO 800 grain (0.050)
 * - Preserved disposable corner vignette (0.29 normal / 0.39 flash) and xenon flash center falloff
 */
object Fr2DisposableTone {
    // 1. Deep Charcoal Shadows & Balanced Soft S-Curve Contrast
    const val CONTRAST = 0.98f                   // 0.96f - 1.00f dimensional matte contrast
    const val S_CURVE_BLEND = 0.22f              // gentle midtone dimension without harshness
    const val BLACK_LIFT = 0.032f                // 0.028f - 0.038f deep charcoal black floor
    const val WHITE_POINT = 0.970f               // 0.96f - 0.98f clean lively white point
    const val WHITE_R = 0.974f
    const val WHITE_G = 0.970f
    const val WHITE_B = 0.958f
    const val SHADOW_COOL_R = -0.004f            // subtle cool-slate/teal shadow tint (lum < 0.40)
    const val SHADOW_COOL_G = 0.006f
    const val SHADOW_COOL_B = 0.012f
    const val SHADOW_MASK_HIGH = 0.40f

    const val HIGHLIGHT_ROLLOFF_START = 0.72f    // clean highlight roll-off (non-flash)
    const val FLASH_HIGHLIGHT_START = 0.76f      // flash warm-crisp skin highlight knee
    const val HIGHLIGHT_WARM_R = 0.012f          // subtle warm cream highlight cast (lum > 0.70)
    const val HIGHLIGHT_WARM_G = 0.007f
    const val HIGHLIGHT_WARM_B = -0.010f
    const val HIGHLIGHT_MASK_LOW = 0.70f

    // 2. Alive Analog Color Palette (Warm Red-Orange, No Magenta Cast)
    const val GLOBAL_SATURATION = 0.97f          // 0.94f - 1.00f vivid yet analog
    const val RED_WARM_R_ADD = 0.022f            // shifts red-magenta -> warm red/coral-orange
    const val RED_WARM_G_ADD = 0.010f
    const val RED_WARM_B_SUB = 0.024f
    const val PEAK_BLUE_SAT_CAP = 0.08f          // gently tames extreme digital blue peaks
    const val PEAK_GREEN_SAT_CAP = 0.10f         // gently tames extreme neon green peaks

    // 3. Light Plastic Lens Optics (Clear Subject, Controlled Halation, Zero Sharpening)
    const val GLOBAL_BLUR_RADIUS_PX = 1.05f      // 0.9px - 1.2px light optical softness
    const val EDGE_BLUR_RADIUS_PX = 1.85f        // mild corner plastic-lens falloff
    const val GLOBAL_BLUR_MIX = 0.30f            // 25% - 35% blend so faces/subjects stay clear
    const val EDGE_BLUR_MIX = 0.62f              // gentle edge softening without muddying frame
    const val CA_STRENGTH = 0.0025f              // subtle lateral CA (Red out / Blue in)
    const val BLOOM_THRESHOLD_LOW = 0.68f        // smoothstep(0.68, 0.95, lum)
    const val BLOOM_THRESHOLD_HIGH = 0.95f
    const val BLOOM_INTENSITY = 0.19f            // 0.16f - 0.22f warm-cream bulb/flame glow
    const val VIGNETTE_NORMAL = 0.29f            // 0.26f - 0.32f non-flash corner vignette
    const val VIGNETTE_FLASH = 0.39f             // 0.36f - 0.42f flash active vignette

    // 4. Xenon Disposable Flash Character
    const val FLASH_CENTER_LIFT = 0.08f          // on-axis center-lower radial light boost
    const val FLASH_CENTER_Y = 0.56f             // slightly below frame center
    const val FLASH_BLOOM_BOOST = 0.03f          // gentle extra halation when flash fires (total 0.22)

    // 5. Organic Soft ISO 800 Monochrome Film Grain
    const val GRAIN_AMOUNT = 0.050f              // 0.045f - 0.055f soft luminance grain

    /**
     * Adreno-safe AGSL shader (zero `pow()`, strictly ascending `smoothstep`, fast tap count)
     * implementing Funsaver Disposable 35mm ISO 800 sweet-spot grading for API 33+.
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
                float knee = startLum + head * (1.0 - exp(-h * (2.6 / head)));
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

            // 2. Light global plastic-lens softness (~1.05px @ 30%, mild edge ramp to 1.85px @ 62%)
            float edgeT = smoothstep(0.36, 0.82, dist);
            float rBlur = mix(1.05, 1.85, edgeT) * resScale;
            float3 optBlur = samplePlasticBlur(fragCoord, rBlur, safeRes);
            float blurMix = mix(0.30, 0.62, edgeT);
            float3 col = clamp(caCenter + (optBlur - centerRaw) * blurMix, 0.0, 1.45);

            // 3. Controlled warm-cream halation/bloom on bright bulbs & flames (threshold 0.68 -> 0.95)
            float br1 = 3.2 * resScale;
            float br2 = 6.2 * resScale;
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
            float3 bAvg = innerBloom * 0.60 + outerBloom * 0.40;
            float bLum = dot(bAvg, float3(0.299, 0.587, 0.114));
            float bloomMask = smoothstep(0.68, 0.95, bLum);
            float bloomPower = (flashActive > 0.5) ? (0.19 + 0.03) : 0.19;
            float3 warmBloom = bAvg * float3(1.05, 0.99, 0.88);
            col = clamp(col + warmBloom * (bloomMask * bloomPower), 0.0, 1.45);

            // 4. Exposure + On-axis xenon flash radial lift (+0.08 center-lower)
            col = clamp(col * evMul, 0.0, 1.45);
            if (flashActive > 0.5) {
                float2 fd = uv - float2(0.5, 0.56);
                float centerLight = exp(-dot(fd, fd) * 4.6);
                col += col * (centerLight * 0.14) + float3(0.08, 0.075, 0.068) * centerLight;
            }

            // 5. Clean highlight roll-off (0.72 normal, 0.76 flash) -> lively white point 0.970
            float rollStart = (flashActive > 0.5) ? 0.76 : 0.72;
            col = highlightRollOff(col, rollStart, 0.974);

            // 6. Soft S-curve contrast (0.98) mapped cleanly onto deep charcoal black (0.032)
            //    and clean white point (0.974, 0.970, 0.958) without foggy washout
            float3 sCurve = col * col * (3.0 - 2.0 * col);
            float3 curved = mix(col, sCurve, 0.22);
            curved = clamp((curved - 0.5) * 0.98 + 0.5, 0.0, 1.0);
            float3 tNorm = clamp((curved - 0.01) / 0.98, 0.0, 1.0);
            float3 c = mix(float3(0.032, 0.033, 0.035), float3(0.974, 0.970, 0.958), tNorm);

            // 7. Alive analog global saturation (0.97)
            float gSatLum = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(gSatLum) + (c - float3(gSatLum)) * 0.97, 0.0, 0.98);

            // 8. Warm red-orange shift for red-dominant pixels (eliminates pinkish/magenta cast)
            float redDom = max(c.r - max(c.g, c.b), 0.0);
            float redMask = smoothstep(0.02, 0.22, redDom);
            if (redMask > 0.001) {
                c.r = clamp(c.r + 0.022 * redMask, 0.0, 0.98);
                c.g = clamp(c.g + 0.010 * redMask, 0.0, 0.98);
                c.b = clamp(c.b - 0.024 * redMask, 0.0, 0.98);
            }

            // 9. Gentle peak capping on neon greens & blues while keeping colors alive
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

                float greenMask = smoothstep(68.0, 94.0, h) * (1.0 - smoothstep(148.0, 174.0, h)) * smoothstep(0.16, 0.40, s);
                if (greenMask > 0.001) {
                    c.r -= 0.010 * greenMask;
                    c.b += 0.012 * greenMask;
                    satTrim -= 0.10 * greenMask * smoothstep(0.28, 0.68, s);
                }

                float blueMask = smoothstep(186.0, 214.0, h) * (1.0 - smoothstep(254.0, 282.0, h)) * smoothstep(0.18, 0.42, s);
                if (blueMask > 0.001) {
                    c.g += 0.008 * blueMask;
                    satTrim -= 0.08 * blueMask * smoothstep(0.32, 0.72, s);
                }

                float cLum = dot(c, float3(0.299, 0.587, 0.114));
                c = clamp(float3(cLum) + (c - float3(cLum)) * max(satTrim, 0.78), 0.0, 0.98);
            }

            // 10. Thin cool-slate/teal shadow tint (lum < 0.40) & subtle warm highlight cast (lum > 0.70)
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.04, 0.40, lum);
            c += float3(-0.004, 0.006, 0.012) * shadowMask;

            float highMask = smoothstep(0.70, 0.94, lum);
            float warmHScale = (flashActive > 0.5) ? 1.15 : 1.0;
            c += float3(0.012, 0.007, -0.010) * (highMask * warmHScale);

            // 11. Signature Funsaver corner vignette (0.29 normal / 0.39 flash) into deep charcoal slate
            float vigStrength = (flashActive > 0.5) ? 0.39 : 0.29;
            float vig = smoothstep(0.32, 0.92, dist) * vigStrength;
            c = mix(c, float3(0.028, 0.032, 0.038), vig);

            // 12. Organic soft spatially-filtered monochrome ISO 800 grain (0.050)
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float hiFade = 1.0 - smoothstep(0.70, 0.96, gLum);
            float grainWeight = (0.56 + 0.44 * (4.0 * gLum * (1.0 - gLum))) * (0.45 + 0.55 * hiFade);
            float g1 = softGrain(fragCoord * 0.72);
            float g2 = softGrain(fragCoord * 0.96 + float2(19.0, 37.0));
            float n = ((g1 * 0.72 + g2 * 0.28) - 0.5) * 2.0 * 0.050 * grainWeight;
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
     * 2. Light global plastic lens softness (~1.05px @ 30%, mild edge ramp ~1.85px @ 62%)
     * 3. Controlled warm-cream halation/bloom (`smoothstep(0.68, 0.95, lum)`, 0.19)
     * 4. On-axis xenon flash radial lift (+0.08 center-lower) when flash is enabled
     * 5. Clean roll-off (0.72 / 0.76 flash) -> soft S-curve (0.98), deep charcoal black (0.032), clean white (0.970)
     * 6. Alive global saturation (0.97) + warm red-orange shift (removes magenta/pinkish red)
     * 7. Thin cool-slate/teal shadows (lum < 0.40) + subtle warm highlight cast (lum > 0.70)
     * 8. Corner vignette (0.29 normal / 0.39 flash) + soft filtered monochrome ISO 800 grain (0.050)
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

        // Pass 2: Light global blur + controlled bloom + deep charcoal soft S-curve + warm red shift + grain
        val evMul = 2f.pow(evStep * 0.45f)
        val vigStrength = if (isFlashShot) VIGNETTE_FLASH else VIGNETTE_NORMAL
        val rollStart = if (isFlashShot) FLASH_HIGHLIGHT_START else HIGHLIGHT_ROLLOFF_START
        val bloomPower = if (isFlashShot) BLOOM_INTENSITY + FLASH_BLOOM_BOOST else BLOOM_INTENSITY
        val br1 = 3.2f * resScale
        val br2 = 6.2f * resScale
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

                val edgeT = smoothstep(0.36f, 0.82f, dist)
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

                // Controlled warm-cream halation/bloom (threshold 0.68 -> 0.95)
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

                val bAvgR = inR * 0.60f + outBR * 0.40f
                val bAvgG = inG * 0.60f + outBG * 0.40f
                val bAvgB = inB * 0.60f + outBB * 0.40f
                val bLum = 0.299f * bAvgR + 0.587f * bAvgG + 0.114f * bAvgB
                val bloomMask = smoothstep(BLOOM_THRESHOLD_LOW, BLOOM_THRESHOLD_HIGH, bLum)
                r = (r + bAvgR * 1.05f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                g = (g + bAvgG * 0.99f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                b = (b + bAvgB * 0.88f * bloomMask * bloomPower).coerceIn(0f, 1.45f)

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

                // Clean highlight roll-off (0.72 normal, 0.76 flash) -> lively white point 0.970
                val inLum = 0.299f * r + 0.587f * g + 0.114f * b
                if (inLum > rollStart) {
                    val head = max(WHITE_R - rollStart, 0.04f)
                    val hExcess = inLum - rollStart
                    val knee = rollStart + head * (1f - exp((-hExcess * (2.6f / head)).toDouble()).toFloat())
                    val ratio = knee / max(inLum, 0.0001f)
                    r *= ratio; g *= ratio; b *= ratio
                }
                r = r.coerceIn(0f, WHITE_R)
                g = g.coerceIn(0f, WHITE_R)
                b = b.coerceIn(0f, WHITE_R)

                // Soft S-curve contrast (0.98) mapped cleanly onto deep charcoal black (0.032)
                // and clean white point (0.974, 0.970, 0.958)
                val sr = r + (r * r * (3f - 2f * r) - r) * S_CURVE_BLEND
                val sg = g + (g * g * (3f - 2f * g) - g) * S_CURVE_BLEND
                val sb = b + (b * b * (3f - 2f * b) - b) * S_CURVE_BLEND
                val cr = ((sr - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cg = ((sg - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cb = ((sb - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val tr = ((cr - 0.01f) / CONTRAST).coerceIn(0f, 1f)
                val tg = ((cg - 0.01f) / CONTRAST).coerceIn(0f, 1f)
                val tb = ((cb - 0.01f) / CONTRAST).coerceIn(0f, 1f)

                r = BLACK_LIFT + (WHITE_R - BLACK_LIFT) * tr
                g = (BLACK_LIFT + 0.001f) + (WHITE_G - (BLACK_LIFT + 0.001f)) * tg
                b = (BLACK_LIFT + 0.003f) + (WHITE_B - (BLACK_LIFT + 0.003f)) * tb

                // Alive analog global saturation (0.97)
                val gSatLum = 0.299f * r + 0.587f * g + 0.114f * b
                r = (gSatLum + (r - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.98f)
                g = (gSatLum + (g - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.98f)
                b = (gSatLum + (b - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.98f)

                // Warm red-orange shift for red-dominant pixels (eliminates pinkish/magenta cast)
                val redDom = max(r - max(g, b), 0f)
                val redMask = smoothstep(0.02f, 0.22f, redDom)
                if (redMask > 0.001f) {
                    r = (r + RED_WARM_R_ADD * redMask).coerceIn(0f, 0.98f)
                    g = (g + RED_WARM_G_ADD * redMask).coerceIn(0f, 0.98f)
                    b = (b - RED_WARM_B_SUB * redMask).coerceIn(0f, 0.98f)
                }

                // Gentle peak capping on neon greens & blues while keeping colors alive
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
                    val greenMask = smoothstep(68f, 94f, hDeg) *
                        (1f - smoothstep(148f, 174f, hDeg)) *
                        smoothstep(0.16f, 0.40f, s)
                    if (greenMask > 0.001f) {
                        r -= 0.010f * greenMask
                        b += 0.012f * greenMask
                        satTrim -= PEAK_GREEN_SAT_CAP * greenMask * smoothstep(0.28f, 0.68f, s)
                    }

                    val blueMask = smoothstep(186f, 214f, hDeg) *
                        (1f - smoothstep(254f, 282f, hDeg)) *
                        smoothstep(0.18f, 0.42f, s)
                    if (blueMask > 0.001f) {
                        g += 0.008f * blueMask
                        satTrim -= PEAK_BLUE_SAT_CAP * blueMask * smoothstep(0.32f, 0.72f, s)
                    }

                    val clampedTrim = max(satTrim, 0.78f)
                    val cLum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (cLum + (r - cLum) * clampedTrim).coerceIn(0f, 0.98f)
                    g = (cLum + (g - cLum) * clampedTrim).coerceIn(0f, 0.98f)
                    b = (cLum + (b - cLum) * clampedTrim).coerceIn(0f, 0.98f)
                }

                // Thin cool-slate/teal shadow tint (lum < 0.40) & subtle warm highlight cast (lum > 0.70)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(0.04f, SHADOW_MASK_HIGH, lum)
                r += SHADOW_COOL_R * shadowMask
                g += SHADOW_COOL_G * shadowMask
                b += SHADOW_COOL_B * shadowMask

                val highMask = smoothstep(HIGHLIGHT_MASK_LOW, 0.94f, lum)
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

                // Corner vignette (0.29 normal / 0.39 flash) into deep charcoal slate
                val vig = smoothstep(0.32f, 0.92f, dist) * vigStrength
                r += (0.028f - r) * vig
                g += (0.032f - g) * vig
                b += (0.038f - b) * vig

                // Organic soft spatially-filtered monochrome ISO 800 grain (0.050)
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val hiFade = 1f - smoothstep(0.70f, 0.96f, gLum)
                val grainWeight = (0.56f + 0.44f * (4f * gLum * (1f - gLum))) * (0.45f + 0.55f * hiFade)
                val g1 = softGrain(fx * 0.72f, fy * 0.72f, seedInt)
                val g2 = softGrain(fx * 0.96f + 19f, fy * 0.96f + 37f, seedInt + 11)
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
