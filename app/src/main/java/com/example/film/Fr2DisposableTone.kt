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
 * Single source of truth for Camera "Funsaver" (`id = "fr2"`, 35mm Disposable Camera — ISO 800).
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and full-bleed 3:2 exported photos match.
 *
 * Calibrated to match the classic Fujifilm Quicksnap / Disposable 35mm daylight look:
 * - Signature split-tone polarity: deep slate cyan-teal shadows (-0.028/+0.008/+0.026 on lum < 0.44)
 *   paired with warm creamy peach-ivory highlights (+0.022/+0.008/-0.022 on lum > 0.58)
 * - Sunny analog punch: S-curve contrast (1.09), tight analog black lift (0.024),
 *   soft warm highlight roll-off (> 0.68) into creamy ivory ceiling (0.978/0.962/0.936)
 * - Iconic turquoise-cerulean sky & water shift (cyan-leaning blue, preserved sky density)
 * - Vivid coral/terracotta reds (+0.026 R, +0.004 G, -0.022 B, +0.10 sat) & warm golden-peach skin
 * - Deep cool emerald/forest-teal foliage (never neon or washed-out gray)
 * - Plastic-lens softness (~0.95px @ 22% center, ~1.65px @ 42% edges past 0.58), gentle warm
 *   halation/bloom (0.70..0.94 @ 0.16), subtle lateral CA (±0.0024 * dist^2), classic dark
 *   corner vignette (0.28 normal / 0.39 flash), and visible fine-medium organic sky grain (0.042)
 */
object Fr2DisposableTone {
    // 1. Contrast & Black Point (Sunny Quicksnap Analog Punch + Deep Cool-Teal Shadows)
    const val CONTRAST = 1.09f                   // punchy sunny-day disposable S-curve
    const val S_CURVE_BLEND = 0.26f              // smooth analog toe/shoulder curve
    const val BLACK_LIFT = 0.024f                // grounded analog charcoal (never foggy gray)
    const val WHITE_POINT = 0.965f               // soft warm creamy ivory ceiling
    const val WHITE_R = 0.978f
    const val WHITE_G = 0.962f
    const val WHITE_B = 0.936f

    const val SHADOW_COOL_R = -0.028f            // classic Fujifilm slate cyan-teal shadow cast
    const val SHADOW_COOL_G = 0.008f
    const val SHADOW_COOL_B = 0.026f
    const val SHADOW_MASK_HIGH = 0.44f

    const val HIGHLIGHT_ROLLOFF_START = 0.68f    // soft shoulder starting earlier for creamy sand/railing
    const val FLASH_HIGHLIGHT_START = 0.74f      // xenon flash highlight knee
    const val HIGHLIGHT_WARM_R = 0.022f          // creamy peach-ivory sunlit highlights
    const val HIGHLIGHT_WARM_G = 0.008f
    const val HIGHLIGHT_WARM_B = -0.022f
    const val HIGHLIGHT_MASK_LOW = 0.58f

    // 2. Signature Disposable Color Separation
    const val GLOBAL_SATURATION = 1.08f          // lively sunny analog saturation
    const val SKY_CYAN_HUE_SHIFT_DEG = -14.0f    // shifts blue skies & water toward cyan-turquoise
    const val SKY_CYAN_SAT_BOOST = 0.08f         // preserves iconic rich Quicksnap sky density
    const val SKY_CYAN_G_ADD = 0.018f
    const val SKY_CYAN_R_SUB = 0.022f
    const val SKY_CYAN_B_ADD = 0.012f

    const val RED_WARM_R_ADD = 0.026f            // coral / terracotta pop (zero magenta/pink cast)
    const val RED_WARM_G_ADD = 0.004f
    const val RED_WARM_B_SUB = 0.022f
    const val RED_SAT_BOOST = 0.10f

    const val SKIN_WARM_R_ADD = 0.016f           // sun-kissed creamy peach skin tones
    const val SKIN_WARM_G_ADD = 0.006f
    const val SKIN_WARM_B_SUB = 0.012f

    const val GREEN_RED_MUL = 0.94f              // deep cool forest/emerald-teal foliage
    const val GREEN_BLUE_ADD_FACTOR = 0.08f
    const val GREEN_DEEP_SAT_BOOST = 0.04f
    const val GREEN_DEEP_LUMA_DROP = 0.042f

    // 3. Plastic Lens Optics & Warm Creamy Halation
    const val GLOBAL_BLUR_RADIUS_PX = 0.95f      // authentic single-element plastic lens softness
    const val EDGE_BLUR_RADIUS_PX = 1.65f        // noticeably softer disposable corners (> 0.58)
    const val GLOBAL_BLUR_MIX = 0.22f            // removes digital sharpening without mushy faces
    const val EDGE_BLUR_MIX = 0.42f              // soft corner falloff
    const val EDGE_SOFTNESS_START = 0.58f
    const val CA_STRENGTH = 0.0024f              // subtle lateral CA (±0.0024 * dist^2)
    const val BLOOM_THRESHOLD_LOW = 0.70f        // bright railings, sand, water sparkle, lamps
    const val BLOOM_THRESHOLD_HIGH = 0.94f
    const val BLOOM_INTENSITY = 0.16f            // gentle creamy sunlit halation
    const val VIGNETTE_NORMAL = 0.28f            // classic Quicksnap darkened sky corners
    const val VIGNETTE_FLASH = 0.39f             // stronger flash-shot corner falloff

    // 4. Xenon Disposable Flash Character
    const val FLASH_CENTER_LIFT = 0.08f          // on-axis center-lower radial light boost
    const val FLASH_CENTER_Y = 0.56f
    const val FLASH_BLOOM_BOOST = 0.04f          // slightly stronger glow with flash

    // 5. Tactile Organic ISO 800 Film Grain (Clearly Visible in Cyan Sky & Shadows)
    const val GRAIN_AMOUNT = 0.042f

    /**
     * Adreno-safe AGSL shader (zero `pow()`, strictly ascending `smoothstep`, fast tap count)
     * implementing Funsaver Disposable 35mm ISO 800 calibrated to the Fujifilm Quicksnap references.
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

        // Bilinearly filtered organic ISO 800 luminance grain (clean, non-digital, zero RGB confetti)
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
            float2 shiftPx = dir * (0.0024 * dist2) * safeRes;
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

            // 1. Subtle plastic-lens lateral CA (±0.0024 * dist^2)
            float3 centerRaw = sampleClamped(fragCoord, safeRes);
            float3 caCenter = sampleLateralCA(fragCoord, safeRes);

            // 2. Authentic plastic single-element softness (~0.95px @ 22% center, ~1.65px @ 42% edges)
            float edgeT = smoothstep(0.58, 0.96, dist);
            float rBlur = mix(0.95, 1.65, edgeT) * resScale;
            float3 optBlur = samplePlasticBlur(fragCoord, rBlur, safeRes);
            float blurMix = mix(0.22, 0.42, edgeT);
            float3 col = clamp(caCenter + (optBlur - centerRaw) * blurMix, 0.0, 1.45);

            // 3. Gentle warm creamy halation/bloom (smoothstep(0.70, 0.94, lum), 0.16)
            float br1 = 3.4 * resScale;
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
            float bloomMask = smoothstep(0.70, 0.94, bLum);
            float bloomPower = (flashActive > 0.5) ? (0.16 + 0.04) : 0.16;
            float3 warmBloom = bAvg * float3(1.06, 0.99, 0.88);
            col = clamp(col + warmBloom * (bloomMask * bloomPower), 0.0, 1.45);

            // 4. Exposure + On-axis xenon flash radial lift (+0.08 center-lower)
            col = clamp(col * evMul, 0.0, 1.45);
            if (flashActive > 0.5) {
                float2 fd = uv - float2(0.5, 0.56);
                float centerLight = exp(-dot(fd, fd) * 4.6);
                col += col * (centerLight * 0.14) + float3(0.08, 0.075, 0.068) * centerLight;
            }

            // 5. Creamy highlight shoulder roll-off (0.68 normal, 0.74 flash) -> warm ivory ceiling
            float rollStart = (flashActive > 0.5) ? 0.74 : 0.68;
            col = highlightRollOff(col, rollStart, 0.978);

            // 6. Sunny Quicksnap S-curve (1.09) + grounded teal-charcoal lift (0.024) + warm ivory white point
            float3 sCurve = col * col * (3.0 - 2.0 * col);
            float3 curved = mix(col, sCurve, 0.26);
            curved = clamp((curved - 0.5) * 1.09 + 0.5, 0.0, 1.0);
            float3 c = mix(float3(0.022, 0.025, 0.028), float3(0.978, 0.962, 0.936), curved);

            // 7. Lively sunny global saturation (1.08)
            float gSatLum = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(gSatLum) + (c - float3(gSatLum)) * 1.08, 0.0, 0.99);

            // 8. Selective HSL shift for iconic Fujifilm turquoise-cerulean sky & water
            float maxC = max(c.r, max(c.g, c.b));
            float minC = min(c.r, min(c.g, c.b));
            float d = maxC - minC;
            if (d > 0.001) {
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

                float skyCyanWeight = smoothstep(178.0, 202.0, h)
                    * (1.0 - smoothstep(238.0, 260.0, h))
                    * smoothstep(0.06, 0.20, s);
                if (skyCyanWeight > 0.001) {
                    h = mod(h - 14.0 * skyCyanWeight + 360.0, 360.0);
                    s = clamp(s * (1.0 + 0.08 * skyCyanWeight), 0.0, 1.0);
                    float chromaOut = (1.0 - abs(2.0 * l - 1.0)) * s;
                    float3 rgbPrime = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                    float3 shifted = clamp(float3(l) + chromaOut * (rgbPrime - 0.5), 0.0, 1.0);
                    shifted.r = clamp(shifted.r - 0.022 * skyCyanWeight, 0.0, 1.0);
                    shifted.g = clamp(shifted.g + 0.018 * skyCyanWeight, 0.0, 1.0);
                    shifted.b = clamp(shifted.b + 0.012 * skyCyanWeight, 0.0, 1.0);
                    c = mix(c, shifted, skyCyanWeight);
                }
            }

            // 9. Warm coral/terracotta reds (never magenta/pink) & sun-kissed creamy peach skin
            float redDom = max(c.r - max(c.g, c.b), 0.0);
            float redMask = smoothstep(0.035, 0.28, redDom);
            if (redMask > 0.001) {
                float rLum = dot(c, float3(0.299, 0.587, 0.114));
                c = float3(rLum) + (c - float3(rLum)) * (1.0 + 0.10 * redMask);
                c.r = clamp(c.r + 0.026 * redMask, 0.0, 0.99);
                c.g = clamp(c.g + 0.004 * redMask, 0.0, 0.99);
                c.b = clamp(c.b - 0.022 * redMask, 0.0, 0.99);
            }

            float skinLum = dot(c, float3(0.299, 0.587, 0.114));
            float skinMask = smoothstep(0.02, 0.14, c.r - c.b)
                * smoothstep(0.005, 0.09, c.r - c.g)
                * (1.0 - smoothstep(0.18, 0.34, c.r - c.g))
                * smoothstep(0.28, 0.52, skinLum)
                * (1.0 - smoothstep(0.84, 0.96, skinLum));
            if (skinMask > 0.001) {
                c.r = clamp(c.r + 0.016 * skinMask, 0.0, 0.99);
                c.g = clamp(c.g + 0.006 * skinMask, 0.0, 0.99);
                c.b = clamp(c.b - 0.012 * skinMask, 0.0, 0.99);
            }

            // 10. Deep cool emerald/forest-teal foliage (never neon yellow-green or gray)
            float greenDom = max(c.g - max(c.r, c.b), 0.0);
            float greenMask = smoothstep(0.012, 0.13, greenDom);
            if (greenMask > 0.001) {
                float grLum = dot(c, float3(0.299, 0.587, 0.114));
                float3 em = c;
                em.r = c.r * 0.94;
                em.b = c.b + max(c.g - c.r, 0.0) * 0.08;
                em = float3(grLum) + (em - float3(grLum)) * (1.0 + 0.04 * greenMask);
                em *= (1.0 - 0.042 * greenMask * (1.0 - smoothstep(0.50, 0.84, grLum)));
                c = mix(c, clamp(em, 0.0, 0.99), greenMask);
            }

            // 11. Signature split-tone polarity: cool cyan-teal slate shadows & warm creamy peach highlights
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.03, 0.44, lum);
            c = clamp(c + float3(-0.028, 0.008, 0.026) * shadowMask, 0.0, 1.0);

            float highMask = smoothstep(0.58, 0.92, lum);
            float warmHScale = (flashActive > 0.5) ? 1.12 : 1.0;
            c = clamp(c + float3(0.022, 0.008, -0.022) * (highMask * warmHScale), 0.0, 1.0);

            // 12. Classic Quicksnap corner vignette (0.28 normal / 0.39 flash) into cool teal-charcoal
            float vigStrength = (flashActive > 0.5) ? 0.39 : 0.28;
            float vig = smoothstep(0.32, 0.94, dist) * vigStrength;
            c = mix(c, float3(0.016, 0.028, 0.036), vig);

            // 13. Tactile organic ISO 800 monochrome grain (clearly visible in cyan sky & shadows)
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float specFade = 1.0 - smoothstep(0.82, 0.98, gLum);
            float skyBoost = smoothstep(0.34, 0.58, gLum) * (1.0 - smoothstep(0.76, 0.94, gLum)) * 0.26;
            float grainWeight = (0.44 + 0.56 * (4.0 * gLum * (1.0 - gLum)) + skyBoost) * (0.30 + 0.70 * specFade);
            float g1 = softGrain(fragCoord * 0.72);
            float g2 = softGrain(fragCoord * 1.14 + float2(23.0, 41.0));
            float n = ((g1 * 0.66 + g2 * 0.34) - 0.5) * 2.0 * 0.042 * grainWeight;
            c += float3(n, n, n * 0.96);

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
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "Funsaver" 3:2 full-bleed export.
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

        // Pass 1: Subtle lateral chromatic aberration (±0.0024 * dist^2)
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

        // Pass 2: Plastic softness + warm halation + Quicksnap split-tone + cyan sky + coral reds + sky grain
        val evMul = 2f.pow(evStep * 0.45f)
        val vigStrength = if (isFlashShot) VIGNETTE_FLASH else VIGNETTE_NORMAL
        val rollStart = if (isFlashShot) FLASH_HIGHLIGHT_START else HIGHLIGHT_ROLLOFF_START
        val bloomPower = if (isFlashShot) BLOOM_INTENSITY + FLASH_BLOOM_BOOST else BLOOM_INTENSITY
        val br1 = 3.4f * resScale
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

                val edgeT = smoothstep(EDGE_SOFTNESS_START, 0.96f, dist)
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

                // Gentle warm creamy halation/bloom (0.70 -> 0.94 @ 0.16)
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
                r = (r + bAvgR * 1.06f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                g = (g + bAvgG * 0.99f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                b = (b + bAvgB * 0.88f * bloomMask * bloomPower).coerceIn(0f, 1.45f)

                // Exposure + On-axis xenon flash center-lower lift (+0.08)
                r = (r * evMul).coerceIn(0f, 1.45f)
                g = (g * evMul).coerceIn(0f, 1.45f)
                b = (b * evMul).coerceIn(0f, 1.45f)
                if (isFlashShot) {
                    val centerLight = exp((-(dx * dx + fdy * fdy) * 4.6f).toDouble()).toFloat()
                    r += r * (centerLight * 0.14f) + FLASH_CENTER_LIFT * centerLight
                    g += g * (centerLight * 0.14f) + (FLASH_CENTER_LIFT - 0.005f) * centerLight
                    b += b * (centerLight * 0.14f) + (FLASH_CENTER_LIFT - 0.012f) * centerLight
                }

                // Creamy highlight shoulder roll-off (0.68 normal, 0.74 flash) -> warm ivory ceiling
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

                // Sunny Quicksnap S-curve (1.09) + grounded teal-charcoal lift (0.024) + warm ivory white point
                val sr = r + (r * r * (3f - 2f * r) - r) * S_CURVE_BLEND
                val sg = g + (g * g * (3f - 2f * g) - g) * S_CURVE_BLEND
                val sb = b + (b * b * (3f - 2f * b) - b) * S_CURVE_BLEND
                val cr = ((sr - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cg = ((sg - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cb = ((sb - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)

                r = 0.022f + (WHITE_R - 0.022f) * cr
                g = 0.025f + (WHITE_G - 0.025f) * cg
                b = 0.028f + (WHITE_B - 0.028f) * cb

                // Lively sunny global saturation (1.08)
                val gSatLum = 0.299f * r + 0.587f * g + 0.114f * b
                r = (gSatLum + (r - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.99f)
                g = (gSatLum + (g - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.99f)
                b = (gSatLum + (b - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.99f)

                // Selective HSL shift for iconic Fujifilm turquoise-cerulean sky & water
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val d = maxC - minC
                if (d > 0.001f) {
                    val l = 0.5f * (maxC + minC)
                    val denom = if (l > 0.5f) max(2f - maxC - minC, 0.001f) else max(maxC + minC, 0.001f)
                    var s = d / denom
                    var hDeg = when {
                        maxC == r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
                        maxC == g -> ((b - r) / d + 2f) * 60f
                        else -> ((r - g) / d + 4f) * 60f
                    }
                    val skyCyanWeight = smoothstep(178f, 202f, hDeg) *
                        (1f - smoothstep(238f, 260f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    if (skyCyanWeight > 0.001f) {
                        hDeg = (hDeg + SKY_CYAN_HUE_SHIFT_DEG * skyCyanWeight + 360f) % 360f
                        s = (s * (1f + SKY_CYAN_SAT_BOOST * skyCyanWeight)).coerceIn(0f, 1f)
                        val chromaOut = (1f - abs(2f * l - 1f)) * s
                        val h6 = hDeg / 60f
                        val pr = (abs((h6 % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                        val pg = (abs(((h6 + 4f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                        val pb = (abs(((h6 + 2f) % 6f) - 3f) - 1f).coerceIn(0f, 1f)
                        val sR = (l + chromaOut * (pr - 0.5f) - SKY_CYAN_R_SUB * skyCyanWeight).coerceIn(0f, 1f)
                        val sG = (l + chromaOut * (pg - 0.5f) + SKY_CYAN_G_ADD * skyCyanWeight).coerceIn(0f, 1f)
                        val sB = (l + chromaOut * (pb - 0.5f) + SKY_CYAN_B_ADD * skyCyanWeight).coerceIn(0f, 1f)
                        r += (sR - r) * skyCyanWeight
                        g += (sG - g) * skyCyanWeight
                        b += (sB - b) * skyCyanWeight
                    }
                }

                // Warm coral/terracotta reds (never magenta/pink)
                val redDom = max(r - max(g, b), 0f)
                val redMask = smoothstep(0.035f, 0.28f, redDom)
                if (redMask > 0.001f) {
                    val rLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val rSatMul = 1f + RED_SAT_BOOST * redMask
                    r = (rLum + (r - rLum) * rSatMul + RED_WARM_R_ADD * redMask).coerceIn(0f, 0.99f)
                    g = (rLum + (g - rLum) * rSatMul + RED_WARM_G_ADD * redMask).coerceIn(0f, 0.99f)
                    b = (rLum + (b - rLum) * rSatMul - RED_WARM_B_SUB * redMask).coerceIn(0f, 0.99f)
                }

                // Sun-kissed creamy peach skin tones
                val skinLum = 0.299f * r + 0.587f * g + 0.114f * b
                val skinMask = smoothstep(0.02f, 0.14f, r - b) *
                    smoothstep(0.005f, 0.09f, r - g) *
                    (1f - smoothstep(0.18f, 0.34f, r - g)) *
                    smoothstep(0.28f, 0.52f, skinLum) *
                    (1f - smoothstep(0.84f, 0.96f, skinLum))
                if (skinMask > 0.001f) {
                    r = (r + SKIN_WARM_R_ADD * skinMask).coerceIn(0f, 0.99f)
                    g = (g + SKIN_WARM_G_ADD * skinMask).coerceIn(0f, 0.99f)
                    b = (b - SKIN_WARM_B_SUB * skinMask).coerceIn(0f, 0.99f)
                }

                // Deep cool emerald/forest-teal foliage (never neon yellow-green or gray)
                val greenDom = max(g - max(r, b), 0f)
                val greenMask = smoothstep(0.012f, 0.13f, greenDom)
                if (greenMask > 0.001f) {
                    val grLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val emR = r * GREEN_RED_MUL
                    val emG = g
                    val emB = b + max(g - r, 0f) * GREEN_BLUE_ADD_FACTOR
                    val gSatMul = 1f + GREEN_DEEP_SAT_BOOST * greenMask
                    val depthMul = 1f - GREEN_DEEP_LUMA_DROP * greenMask * (1f - smoothstep(0.50f, 0.84f, grLum))
                    val finalEmR = ((grLum + (emR - grLum) * gSatMul) * depthMul).coerceIn(0f, 0.99f)
                    val finalEmG = ((grLum + (emG - grLum) * gSatMul) * depthMul).coerceIn(0f, 0.99f)
                    val finalEmB = ((grLum + (emB - grLum) * gSatMul) * depthMul).coerceIn(0f, 0.99f)
                    r += (finalEmR - r) * greenMask
                    g += (finalEmG - g) * greenMask
                    b += (finalEmB - b) * greenMask
                }

                // Signature split-tone polarity: cool cyan-teal slate shadows & warm creamy peach highlights
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(0.03f, SHADOW_MASK_HIGH, lum)
                r = (r + SHADOW_COOL_R * shadowMask).coerceIn(0f, 1f)
                g = (g + SHADOW_COOL_G * shadowMask).coerceIn(0f, 1f)
                b = (b + SHADOW_COOL_B * shadowMask).coerceIn(0f, 1f)

                val highMask = smoothstep(HIGHLIGHT_MASK_LOW, 0.92f, lum)
                val warmHScale = if (isFlashShot) 1.12f else 1.0f
                r = (r + HIGHLIGHT_WARM_R * highMask * warmHScale).coerceIn(0f, 1f)
                g = (g + HIGHLIGHT_WARM_G * highMask * warmHScale).coerceIn(0f, 1f)
                b = (b + HIGHLIGHT_WARM_B * highMask * warmHScale).coerceIn(0f, 1f)

                if (gelColor != null) {
                    val gm = 0.20f
                    r = r * (1f - gm) + gelColor.red * gm
                    g = g * (1f - gm) + gelColor.green * gm
                    b = b * (1f - gm) + gelColor.blue * gm
                }

                // Classic Quicksnap corner vignette (0.28 normal / 0.39 flash) into cool teal-charcoal
                val vig = smoothstep(0.32f, 0.94f, dist) * vigStrength
                r += (0.016f - r) * vig
                g += (0.028f - g) * vig
                b += (0.036f - b) * vig

                // Tactile organic ISO 800 monochrome grain (clearly visible in cyan sky & shadows)
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val specFade = 1f - smoothstep(0.82f, 0.98f, gLum)
                val skyBoost = smoothstep(0.34f, 0.58f, gLum) * (1f - smoothstep(0.76f, 0.94f, gLum)) * 0.26f
                val grainWeight = (0.44f + 0.56f * (4f * gLum * (1f - gLum)) + skyBoost) * (0.30f + 0.70f * specFade)
                val g1 = softGrain(fx * 0.72f, fy * 0.72f, seedInt)
                val g2 = softGrain(fx * 1.14f + 23f, fy * 1.14f + 41f, seedInt + 11)
                val n = ((g1 * 0.66f + g2 * 0.34f) - 0.5f) * 2f * GRAIN_AMOUNT * grainWeight

                val outR = ((r + n).coerceIn(0f, 1f) * 255f).toInt()
                val outG = ((g + n).coerceIn(0f, 1f) * 255f).toInt()
                val outB = ((b + n * 0.96f).coerceIn(0f, 1f) * 255f).toInt()
                outPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        graded.setPixels(outPx, 0, w, 0, 0, w, h)
        return graded
    }
}
