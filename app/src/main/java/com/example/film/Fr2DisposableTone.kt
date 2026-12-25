package com.example.film

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.model.ColorFlashGel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Single source of truth for Camera "Funsaver" (`id = "fr2"`, 35mm Disposable Camera — ISO 800).
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and full-bleed 3:2 exported photos match.
 *
 * Calibrated to closely emulate a real 30mm f/10 plastic-lens disposable camera (Kodak / Fujifilm
 * Quicksnap ISO 800 Noritsu/Frontier scan):
 * - Destroys modern smartphone oversharpening via true full-frame optical MTF softening
 *   (CPU: bilinear 0.44x optical pre-soft + wide Gaussian; GPU: wide 13-tap 2-ring Gaussian)
 *   blended 74% center -> 94% corners
 * - Soft analog negative latitude (contrast 0.95, gentle toe gamma 0.88, lifted matte teal-charcoal
 *   floor 0.054 — zero crushed pitch-black voids!)
 * - Airy creamy warm-ivory highlight roll-off (> 0.62 -> 0.966/0.948/0.916) with broad velvety
 *   optical halation/bloom (CPU: 1/8 + 1/16 smooth pyramid; GPU: wide 3-ring 12-tap bloom)
 * - Classic split-tone polarity: cool muted teal-slate shadows (-0.022/+0.010/+0.026) and warm
 *   creamy peach-ivory highlights (+0.024/+0.010/-0.020) plus subtle atmospheric film veil (0.026)
 * - Softened analog saturation (0.96) with turquoise-cerulean sky shift, coral/terracotta reds,
 *   warm peach skin, and deep muted forest-teal greens
 * - Organic low-frequency ISO 800 emulsion dye grain (resolution-normalized, soft dye clumps)
 */
object Fr2DisposableTone {
    // 1. Soft Analog Negative Contrast & Lifted Matte Film Base (Zero Crushed Blacks)
    const val CONTRAST = 0.95f                   // soft film negative latitude (never harsh HDR)
    const val S_CURVE_BLEND = 0.14f              // very gentle organic shoulder/toe
    const val SHADOW_TOE_GAMMA = 0.88f           // lifts dark shadow detail smoothly (zero dead black)
    const val BLACK_LIFT = 0.054f                // matte Frontier/Noritsu scanner floor
    const val BLACK_R = 0.048f
    const val BLACK_G = 0.056f
    const val BLACK_B = 0.060f
    const val WHITE_POINT = 0.945f               // soft warm creamy ivory ceiling
    const val WHITE_R = 0.966f
    const val WHITE_G = 0.948f
    const val WHITE_B = 0.916f
    const val FILM_VEIL_MIX = 0.026f             // subtle hazy analog scanner veil tying tones together

    const val SHADOW_COOL_R = -0.022f            // cool muted teal-slate shadow cast
    const val SHADOW_COOL_G = 0.010f
    const val SHADOW_COOL_B = 0.026f
    const val SHADOW_MASK_HIGH = 0.48f

    const val HIGHLIGHT_ROLLOFF_START = 0.62f    // gentle creamy roll-off on sunlit whites/sand
    const val FLASH_HIGHLIGHT_START = 0.68f      // xenon flash highlight knee
    const val HIGHLIGHT_WARM_R = 0.024f          // creamy peach-ivory sunlit glow
    const val HIGHLIGHT_WARM_G = 0.010f
    const val HIGHLIGHT_WARM_B = -0.020f
    const val HIGHLIGHT_MASK_LOW = 0.54f

    // 2. Natural Analog Color Palette (Zero Digital Neon)
    const val GLOBAL_SATURATION = 0.96f          // gentle vintage negative softness
    const val SKY_CYAN_HUE_SHIFT_DEG = -14.0f    // turquoise-cerulean sky & ocean
    const val SKY_CYAN_SAT_BOOST = 0.06f
    const val SKY_CYAN_G_ADD = 0.016f
    const val SKY_CYAN_R_SUB = 0.020f
    const val SKY_CYAN_B_ADD = 0.012f

    const val RED_WARM_R_ADD = 0.022f            // soft coral/terracotta (zero magenta/pink)
    const val RED_WARM_G_ADD = 0.005f
    const val RED_WARM_B_SUB = 0.018f
    const val RED_SAT_BOOST = 0.06f

    const val SKIN_WARM_R_ADD = 0.016f           // creamy sun-kissed peach skin
    const val SKIN_WARM_G_ADD = 0.006f
    const val SKIN_WARM_B_SUB = 0.012f

    const val GREEN_RED_MUL = 0.94f              // muted forest/emerald-teal foliage
    const val GREEN_BLUE_ADD_FACTOR = 0.09f
    const val GREEN_SAT_REDUCTION = 0.06f
    const val GREEN_DEEP_LUMA_DROP = 0.030f

    // 3. True Plastic 30mm f/10 Meniscus Lens Optics & Wide Velvety Halation
    const val GLOBAL_BLUR_RADIUS_PX = 1.55f      // strong enough to kill S25 Ultra ISP sharpening
    const val EDGE_BLUR_RADIUS_PX = 2.85f        // noticeably softer plastic corners
    const val GLOBAL_BLUR_MIX = 0.74f            // true full-frame disposable softness
    const val EDGE_BLUR_MIX = 0.94f              // dreamy soft edges
    const val EDGE_SOFTNESS_START = 0.42f
    const val OPTICAL_DOWNSCALE_FACTOR = 0.46f   // CPU optical MTF pre-soft eliminates 1-2px sharpening halos
    const val CA_STRENGTH = 0.0028f              // subtle plastic lateral CA (±0.0028 * dist^2)
    const val BLOOM_THRESHOLD_LOW = 0.56f        // bright railings, sand, water, lamps, ashtray rims
    const val BLOOM_THRESHOLD_HIGH = 0.90f
    const val BLOOM_INTENSITY = 0.24f            // dreamy wide creamy-warm halation glow
    const val VIGNETTE_NORMAL = 0.26f            // classic Quicksnap soft corner falloff
    const val VIGNETTE_FLASH = 0.36f             // stronger flash-shot falloff

    // 4. Xenon Disposable Flash Character
    const val FLASH_CENTER_LIFT = 0.08f
    const val FLASH_CENTER_Y = 0.56f
    const val FLASH_BLOOM_BOOST = 0.05f

    // 5. Soft Low-Frequency Organic ISO 800 Emulsion Dye Grain
    const val GRAIN_AMOUNT = 0.040f

    /**
     * Adreno-safe AGSL shader (zero `pow()`, strictly ascending `smoothstep`, fast tap count)
     * implementing Funsaver Disposable 35mm ISO 800 with true plastic-lens softness, broad
     * creamy halation, lifted matte teal-charcoal shadows, and soft emulsion grain.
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

        // Smooth bilinearly interpolated film emulsion grain clump (zero razor-sharp digital speckle)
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
            float2 shiftPx = dir * (0.0028 * dist2) * safeRes;
            float r = sampleClamped(coord + shiftPx, safeRes).r;
            float g = sampleClamped(coord, safeRes).g;
            float b = sampleClamped(coord - shiftPx, safeRes).b;
            return float3(r, g, b);
        }

        // Wide 13-tap 2-ring Gaussian blur that genuinely destroys smartphone ISP oversharpening
        float3 samplePlasticGaussian(float2 fragCoord, float r, float2 safeRes) {
            float r2 = r * 1.82;
            float d1 = r * 0.7071;
            float d2 = r2 * 0.7071;
            float3 c0 = sampleClamped(fragCoord, safeRes) * 0.14;
            float3 ring1 = (
                sampleClamped(fragCoord + float2(r, 0.0), safeRes) +
                sampleClamped(fragCoord - float2(r, 0.0), safeRes) +
                sampleClamped(fragCoord + float2(0.0, r), safeRes) +
                sampleClamped(fragCoord - float2(0.0, r), safeRes) +
                sampleClamped(fragCoord + float2(d1, d1), safeRes) +
                sampleClamped(fragCoord + float2(-d1, d1), safeRes) +
                sampleClamped(fragCoord + float2(d1, -d1), safeRes) +
                sampleClamped(fragCoord + float2(-d1, -d1), safeRes)
            ) * 0.075;
            float3 ring2 = (
                sampleClamped(fragCoord + float2(r2, 0.0), safeRes) +
                sampleClamped(fragCoord - float2(r2, 0.0), safeRes) +
                sampleClamped(fragCoord + float2(0.0, r2), safeRes) +
                sampleClamped(fragCoord - float2(0.0, r2), safeRes) +
                sampleClamped(fragCoord + float2(d2, d2), safeRes) +
                sampleClamped(fragCoord + float2(-d2, -d2), safeRes)
            ) * 0.0433;
            return c0 + ring1 + ring2;
        }

        float3 shadowToeLift(float3 x) {
            float3 safeX = clamp(x, float3(0.0001), float3(1.0));
            return clamp(exp(log(safeX) * 0.88), 0.0, 1.0);
        }

        float3 highlightRollOff(float3 col, float startLum, float maxLum) {
            float lum = dot(col, float3(0.299, 0.587, 0.114));
            if (lum > startLum) {
                float head = max(maxLum - startLum, 0.05);
                float h = lum - startLum;
                float knee = startLum + head * (1.0 - exp(-h * (2.3 / head)));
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

            // 1. Subtle plastic-lens lateral CA (±0.0028 * dist^2)
            float3 centerRaw = sampleClamped(fragCoord, safeRes);
            float3 caCenter = sampleLateralCA(fragCoord, safeRes);

            // 2. Full-frame 30mm f/10 plastic lens optical softness (74% center -> 94% corners)
            float edgeT = smoothstep(0.42, 0.94, dist);
            float rBlur = mix(1.55, 2.85, edgeT) * resScale;
            float3 optBlur = samplePlasticGaussian(fragCoord, rBlur, safeRes);
            float blurMix = mix(0.74, 0.94, edgeT);
            float3 col = clamp(mix(caCenter, optBlur + (caCenter - centerRaw) * 0.55, blurMix), 0.0, 1.45);

            // 3. Broad dreamy creamy-warm optical halation/bloom (3-ring wide radius)
            float br1 = 5.5 * resScale;
            float br2 = 11.5 * resScale;
            float br3 = 19.0 * resScale;
            float3 bRing1 = (
                sampleClamped(fragCoord + float2(br1, br1 * 0.35), safeRes) +
                sampleClamped(fragCoord + float2(-br1, -br1 * 0.35), safeRes) +
                sampleClamped(fragCoord + float2(-br1 * 0.35, br1), safeRes) +
                sampleClamped(fragCoord + float2(br1 * 0.35, -br1), safeRes)
            ) * 0.25;
            float3 bRing2 = (
                sampleClamped(fragCoord + float2(br2, 0.0), safeRes) +
                sampleClamped(fragCoord - float2(br2, 0.0), safeRes) +
                sampleClamped(fragCoord + float2(0.0, br2), safeRes) +
                sampleClamped(fragCoord - float2(0.0, br2), safeRes)
            ) * 0.25;
            float3 bRing3 = (
                sampleClamped(fragCoord + float2(br3 * 0.707, br3 * 0.707), safeRes) +
                sampleClamped(fragCoord + float2(-br3 * 0.707, br3 * 0.707), safeRes) +
                sampleClamped(fragCoord + float2(br3 * 0.707, -br3 * 0.707), safeRes) +
                sampleClamped(fragCoord + float2(-br3 * 0.707, -br3 * 0.707), safeRes)
            ) * 0.25;
            float3 bAvg = bRing1 * 0.44 + bRing2 * 0.34 + bRing3 * 0.22;
            float bLum = dot(bAvg, float3(0.299, 0.587, 0.114));
            float bloomMask = smoothstep(0.56, 0.90, bLum);
            float bloomPower = (flashActive > 0.5) ? (0.24 + 0.05) : 0.24;
            float3 warmBloom = bAvg * float3(1.06, 0.96, 0.85);
            col = clamp(col + warmBloom * (bloomMask * bloomPower), 0.0, 1.45);

            // 4. Exposure + On-axis xenon flash radial lift (+0.08 center-lower)
            col = clamp(col * evMul, 0.0, 1.45);
            if (flashActive > 0.5) {
                float2 fd = uv - float2(0.5, 0.56);
                float centerLight = exp(-dot(fd, fd) * 4.6);
                col += col * (centerLight * 0.14) + float3(0.08, 0.075, 0.068) * centerLight;
            }

            // 5. Creamy highlight shoulder roll-off (0.62 normal, 0.68 flash) -> warm ivory ceiling
            float rollStart = (flashActive > 0.5) ? 0.68 : 0.62;
            col = highlightRollOff(col, rollStart, 0.966);

            // 6. Soft analog negative curve: toe lift (gamma 0.88), gentle contrast (0.95),
            //    matte teal-charcoal film base (0.048/0.056/0.060), creamy ivory ceiling
            float3 toe = shadowToeLift(col);
            float3 sCurve = toe * toe * (3.0 - 2.0 * toe);
            float3 curved = mix(toe, sCurve, 0.14);
            curved = clamp((curved - 0.5) * 0.95 + 0.5, 0.0, 1.0);
            float3 c = mix(float3(0.048, 0.056, 0.060), float3(0.966, 0.948, 0.916), curved);

            // Subtle atmospheric Frontier/Noritsu scanner veil tying shadows & highlights softly
            c = mix(c, float3(0.46, 0.48, 0.47), 0.026);

            // 7. Gentle analog saturation (0.96) removing modern digital vibrancy
            float gSatLum = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(gSatLum) + (c - float3(gSatLum)) * 0.96, 0.0, 0.98);

            // 8. Iconic Fujifilm turquoise-cerulean sky & ocean shift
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
                    s = clamp(s * (1.0 + 0.06 * skyCyanWeight), 0.0, 1.0);
                    float chromaOut = (1.0 - abs(2.0 * l - 1.0)) * s;
                    float3 rgbPrime = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                    float3 shifted = clamp(float3(l) + chromaOut * (rgbPrime - 0.5), 0.0, 1.0);
                    shifted.r = clamp(shifted.r - 0.020 * skyCyanWeight, 0.0, 1.0);
                    shifted.g = clamp(shifted.g + 0.016 * skyCyanWeight, 0.0, 1.0);
                    shifted.b = clamp(shifted.b + 0.012 * skyCyanWeight, 0.0, 1.0);
                    c = mix(c, shifted, skyCyanWeight);
                }
            }

            // 9. Soft coral/terracotta reds & warm creamy peach skin
            float redDom = max(c.r - max(c.g, c.b), 0.0);
            float redMask = smoothstep(0.035, 0.28, redDom);
            if (redMask > 0.001) {
                float rLum = dot(c, float3(0.299, 0.587, 0.114));
                c = float3(rLum) + (c - float3(rLum)) * (1.0 + 0.06 * redMask);
                c.r = clamp(c.r + 0.022 * redMask, 0.0, 0.98);
                c.g = clamp(c.g + 0.005 * redMask, 0.0, 0.98);
                c.b = clamp(c.b - 0.018 * redMask, 0.0, 0.98);
            }

            float skinLum = dot(c, float3(0.299, 0.587, 0.114));
            float skinMask = smoothstep(0.02, 0.14, c.r - c.b)
                * smoothstep(0.005, 0.09, c.r - c.g)
                * (1.0 - smoothstep(0.18, 0.34, c.r - c.g))
                * smoothstep(0.26, 0.50, skinLum)
                * (1.0 - smoothstep(0.84, 0.96, skinLum));
            if (skinMask > 0.001) {
                c.r = clamp(c.r + 0.016 * skinMask, 0.0, 0.98);
                c.g = clamp(c.g + 0.006 * skinMask, 0.0, 0.98);
                c.b = clamp(c.b - 0.012 * skinMask, 0.0, 0.98);
            }

            // 10. Deep muted forest/emerald-teal foliage (zero garish neon greens)
            float greenDom = max(c.g - max(c.r, c.b), 0.0);
            float greenMask = smoothstep(0.012, 0.13, greenDom);
            if (greenMask > 0.001) {
                float grLum = dot(c, float3(0.299, 0.587, 0.114));
                float3 em = c;
                em.r = c.r * 0.94;
                em.b = c.b + max(c.g - c.r, 0.0) * 0.09;
                em = float3(grLum) + (em - float3(grLum)) * (1.0 - 0.06 * greenMask);
                em *= (1.0 - 0.030 * greenMask * (1.0 - smoothstep(0.50, 0.84, grLum)));
                c = mix(c, clamp(em, 0.0, 0.98), greenMask);
            }

            // 11. Split-tone polarity: cool muted teal-slate shadows & warm creamy peach highlights
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.06, 0.48, lum);
            c = clamp(c + float3(-0.022, 0.010, 0.026) * shadowMask, 0.0, 1.0);

            float highMask = smoothstep(0.54, 0.90, lum);
            float warmHScale = (flashActive > 0.5) ? 1.12 : 1.0;
            c = clamp(c + float3(0.024, 0.010, -0.020) * (highMask * warmHScale), 0.0, 1.0);

            // 12. Soft Quicksnap corner vignette toward matte teal-charcoal (never pitch black!)
            float vigStrength = (flashActive > 0.5) ? 0.36 : 0.26;
            float vig = smoothstep(0.32, 0.94, dist) * vigStrength;
            c = mix(c, float3(0.046, 0.058, 0.066), vig);

            // 13. Soft low-frequency organic ISO 800 emulsion dye grain (resolution-normalized)
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float darkEase = smoothstep(0.04, 0.22, gLum);
            float specFade = 1.0 - smoothstep(0.80, 0.96, gLum);
            float skyBoost = smoothstep(0.34, 0.62, gLum) * (1.0 - smoothstep(0.76, 0.94, gLum)) * 0.28;
            float grainWeight = (0.34 + 0.66 * (4.0 * gLum * (1.0 - gLum)) + skyBoost)
                * (0.45 + 0.55 * darkEase)
                * (0.32 + 0.68 * specFade);
            float2 gp = fragCoord / max(resScale, 0.75);
            float g1 = softGrain(gp * 0.42);
            float g2 = softGrain(gp * 0.74 + float2(29.0, 47.0));
            float n = ((g1 * 0.64 + g2 * 0.36) - 0.5) * 2.0 * 0.040 * grainWeight;
            float gc = (softGrain(gp * 0.36 + float2(71.0, 13.0)) - 0.5) * 2.0 * 0.008 * grainWeight;
            c += float3(n * 1.04 + gc, n * 0.98, n * 0.90 - gc * 0.6);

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
     * 1. Optical MTF pre-softening (bilinear 0.46x downscale+upscale kills Samsung ISP sharpening halos)
     * 2. Wide 2-ring Gaussian lens softness (74% center -> 94% corners) + subtle lateral CA
     * 3. Multi-radius pyramid warm creamy halation/bloom (1/8 + 1/16 blurred smooth glow)
     * 4. Soft analog negative latitude (toe gamma 0.88, contrast 0.95, matte teal-charcoal lift 0.054)
     * 5. Split-tone polarity, cyan-turquoise sky, coral reds, peach skin, muted forest greens
     * 6. Soft low-frequency resolution-normalized ISO 800 emulsion dye grain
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

        // Pass 0: True optical MTF pre-softening via bilinear downscale-upscale (removes 1-2px ISP sharpening halos)
        val softW = (w * OPTICAL_DOWNSCALE_FACTOR).toInt().coerceAtLeast(64)
        val softH = (h * OPTICAL_DOWNSCALE_FACTOR).toInt().coerceAtLeast(64)
        val downScaled = Bitmap.createScaledBitmap(src, softW, softH, true)
        val upSoft = Bitmap.createScaledBitmap(downScaled, w, h, true)
        downScaled.recycle()

        val srcPx = IntArray(w * h)
        val mtfPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        upSoft.getPixels(mtfPx, 0, w, 0, 0, w, h)
        upSoft.recycle()

        // Build broad silky multi-radius bloom pyramid (1/8 and 1/16 downscaled bright pass)
        val b1W = (w / 8).coerceIn(48, 220)
        val b1H = (h / 8).coerceIn(48, 220)
        val b2W = (w / 16).coerceIn(24, 120)
        val b2H = (h / 16).coerceIn(24, 120)

        val srcForBloom = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        srcForBloom.setPixels(mtfPx, 0, w, 0, 0, w, h)
        val bloomSmall1 = Bitmap.createScaledBitmap(srcForBloom, b1W, b1H, true)
        val bloomSmall2 = Bitmap.createScaledBitmap(bloomSmall1, b2W, b2H, true)
        srcForBloom.recycle()
        val bloomFull1 = Bitmap.createScaledBitmap(bloomSmall1, w, h, true)
        val bloomFull2 = Bitmap.createScaledBitmap(bloomSmall2, w, h, true)
        bloomSmall1.recycle()
        bloomSmall2.recycle()
        val bloomPx1 = IntArray(w * h)
        val bloomPx2 = IntArray(w * h)
        bloomFull1.getPixels(bloomPx1, 0, w, 0, 0, w, h)
        bloomFull2.getPixels(bloomPx2, 0, w, 0, 0, w, h)
        bloomFull1.recycle()
        bloomFull2.recycle()

        // Pass 1: Subtle lateral CA on the MTF-softened base (prevents harsh colored sharpening fringes)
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

                val r = sampleBilinearChannel(mtfPx, w, h, fx + sx, fy + sy, 16).toInt().coerceIn(0, 255)
                val g = (mtfPx[row + x] shr 8) and 0xFF
                val b = sampleBilinearChannel(mtfPx, w, h, fx - sx, fy - sy, 0).toInt().coerceIn(0, 255)
                caPx[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        // Precompute shadow toe gamma LUT (0.88)
        val toeLut = FloatArray(256) { i ->
            exp(ln((i / 255f).coerceAtLeast(0.0001f).toDouble()) * SHADOW_TOE_GAMMA.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
        }

        // Pass 2: Corner optical softening + wide bloom + analog negative curve + color + emulsion grain
        val evMul = 2f.pow(evStep * 0.45f)
        val vigStrength = if (isFlashShot) VIGNETTE_FLASH else VIGNETTE_NORMAL
        val rollStart = if (isFlashShot) FLASH_HIGHLIGHT_START else HIGHLIGHT_ROLLOFF_START
        val bloomPower = if (isFlashShot) BLOOM_INTENSITY + FLASH_BLOOM_BOOST else BLOOM_INTENSITY
        val seedInt = (seed xor 0x2F2F800L).toInt()
        val gelColor = colorFlashGel.color
        val invResScale = 1f / resScale.coerceAtLeast(0.75f)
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

                val edgeT = smoothstep(EDGE_SOFTNESS_START, 0.94f, dist)
                val s0 = srcPx[idx]
                val s0R = ((s0 shr 16) and 0xFF).toFloat()
                val s0G = ((s0 shr 8) and 0xFF).toFloat()
                val s0B = (s0 and 0xFF).toFloat()

                val m0 = caPx[idx]
                val m0R = ((m0 shr 16) and 0xFF).toFloat()
                val m0G = ((m0 shr 8) and 0xFF).toFloat()
                val m0B = (m0 and 0xFF).toFloat()

                // Extra soft corner blur layered gently over the global MTF-softened base
                val cornerR = (1.1f + 2.2f * edgeT) * resScale
                var crBlur = m0R * 0.28f
                var cgBlur = m0G * 0.28f
                var cbBlur = m0B * 0.28f
                sampleBilinearRgb(caPx, w, h, fx + cornerR, fy, tmp)
                crBlur += tmp[0] * 0.18f; cgBlur += tmp[1] * 0.18f; cbBlur += tmp[2] * 0.18f
                sampleBilinearRgb(caPx, w, h, fx - cornerR, fy, tmp)
                crBlur += tmp[0] * 0.18f; cgBlur += tmp[1] * 0.18f; cbBlur += tmp[2] * 0.18f
                sampleBilinearRgb(caPx, w, h, fx, fy + cornerR, tmp)
                crBlur += tmp[0] * 0.18f; cgBlur += tmp[1] * 0.18f; cbBlur += tmp[2] * 0.18f
                sampleBilinearRgb(caPx, w, h, fx, fy - cornerR, tmp)
                crBlur += tmp[0] * 0.18f; cgBlur += tmp[1] * 0.18f; cbBlur += tmp[2] * 0.18f

                // Keep only 26% center / 6% edge hint of raw pixel so digital sharpening is thoroughly gone
                val blurMix = GLOBAL_BLUR_MIX + (EDGE_BLUR_MIX - GLOBAL_BLUR_MIX) * edgeT
                val softTargetR = m0R + (crBlur - m0R) * (0.45f + 0.55f * edgeT)
                val softTargetG = m0G + (cgBlur - m0G) * (0.45f + 0.55f * edgeT)
                val softTargetB = m0B + (cbBlur - m0B) * (0.45f + 0.55f * edgeT)

                var r = (s0R + (softTargetR - s0R) * blurMix) / 255f
                var g = (s0G + (softTargetG - s0G) * blurMix) / 255f
                var b = (s0B + (softTargetB - s0B) * blurMix) / 255f

                // Broad velvety creamy-warm halation/bloom from 1/8 + 1/16 pyramid
                val bp1 = bloomPx1[idx]
                val bp2 = bloomPx2[idx]
                val bAvgR = (((bp1 shr 16) and 0xFF) * 0.55f + ((bp2 shr 16) and 0xFF) * 0.45f) / 255f
                val bAvgG = (((bp1 shr 8) and 0xFF) * 0.55f + ((bp2 shr 8) and 0xFF) * 0.45f) / 255f
                val bAvgB = ((bp1 and 0xFF) * 0.55f + (bp2 and 0xFF) * 0.45f) / 255f
                val bLum = 0.299f * bAvgR + 0.587f * bAvgG + 0.114f * bAvgB
                val bloomMask = smoothstep(BLOOM_THRESHOLD_LOW, BLOOM_THRESHOLD_HIGH, bLum)
                r = (r + bAvgR * 1.06f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                g = (g + bAvgG * 0.96f * bloomMask * bloomPower).coerceIn(0f, 1.45f)
                b = (b + bAvgB * 0.85f * bloomMask * bloomPower).coerceIn(0f, 1.45f)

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

                // Creamy highlight shoulder roll-off (0.62 normal, 0.68 flash) -> warm ivory ceiling
                val inLum = 0.299f * r + 0.587f * g + 0.114f * b
                if (inLum > rollStart) {
                    val head = max(WHITE_R - rollStart, 0.05f)
                    val hExcess = inLum - rollStart
                    val knee = rollStart + head * (1f - exp((-hExcess * (2.3f / head)).toDouble()).toFloat())
                    val ratio = knee / max(inLum, 0.0001f)
                    r *= ratio; g *= ratio; b *= ratio
                }
                r = r.coerceIn(0f, WHITE_R)
                g = g.coerceIn(0f, WHITE_R)
                b = b.coerceIn(0f, WHITE_R)

                // Soft analog negative curve: toe lift (gamma 0.88), gentle contrast (0.95), matte base
                val tr = toeLut[(r * 255f).toInt().coerceIn(0, 255)]
                val tg = toeLut[(g * 255f).toInt().coerceIn(0, 255)]
                val tb = toeLut[(b * 255f).toInt().coerceIn(0, 255)]
                val sr = tr + (tr * tr * (3f - 2f * tr) - tr) * S_CURVE_BLEND
                val sg = tg + (tg * tg * (3f - 2f * tg) - tg) * S_CURVE_BLEND
                val sb = tb + (tb * tb * (3f - 2f * tb) - tb) * S_CURVE_BLEND
                val cr = ((sr - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cg = ((sg - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cb = ((sb - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)

                r = BLACK_R + (WHITE_R - BLACK_R) * cr
                g = BLACK_G + (WHITE_G - BLACK_G) * cg
                b = BLACK_B + (WHITE_B - BLACK_B) * cb

                // Subtle atmospheric Frontier/Noritsu scanner veil
                r += (0.46f - r) * FILM_VEIL_MIX
                g += (0.48f - g) * FILM_VEIL_MIX
                b += (0.47f - b) * FILM_VEIL_MIX

                // Gentle analog saturation (0.96)
                val gSatLum = 0.299f * r + 0.587f * g + 0.114f * b
                r = (gSatLum + (r - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.98f)
                g = (gSatLum + (g - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.98f)
                b = (gSatLum + (b - gSatLum) * GLOBAL_SATURATION).coerceIn(0f, 0.98f)

                // Iconic Fujifilm turquoise-cerulean sky & ocean shift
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

                // Soft coral/terracotta reds
                val redDom = max(r - max(g, b), 0f)
                val redMask = smoothstep(0.035f, 0.28f, redDom)
                if (redMask > 0.001f) {
                    val rLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val rSatMul = 1f + RED_SAT_BOOST * redMask
                    r = (rLum + (r - rLum) * rSatMul + RED_WARM_R_ADD * redMask).coerceIn(0f, 0.98f)
                    g = (rLum + (g - rLum) * rSatMul + RED_WARM_G_ADD * redMask).coerceIn(0f, 0.98f)
                    b = (rLum + (b - rLum) * rSatMul - RED_WARM_B_SUB * redMask).coerceIn(0f, 0.98f)
                }

                // Sun-kissed creamy peach skin tones
                val skinLum = 0.299f * r + 0.587f * g + 0.114f * b
                val skinMask = smoothstep(0.02f, 0.14f, r - b) *
                    smoothstep(0.005f, 0.09f, r - g) *
                    (1f - smoothstep(0.18f, 0.34f, r - g)) *
                    smoothstep(0.26f, 0.50f, skinLum) *
                    (1f - smoothstep(0.84f, 0.96f, skinLum))
                if (skinMask > 0.001f) {
                    r = (r + SKIN_WARM_R_ADD * skinMask).coerceIn(0f, 0.98f)
                    g = (g + SKIN_WARM_G_ADD * skinMask).coerceIn(0f, 0.98f)
                    b = (b - SKIN_WARM_B_SUB * skinMask).coerceIn(0f, 0.98f)
                }

                // Deep muted forest/emerald-teal foliage
                val greenDom = max(g - max(r, b), 0f)
                val greenMask = smoothstep(0.012f, 0.13f, greenDom)
                if (greenMask > 0.001f) {
                    val grLum = 0.299f * r + 0.587f * g + 0.114f * b
                    val emR = r * GREEN_RED_MUL
                    val emG = g
                    val emB = b + max(g - r, 0f) * GREEN_BLUE_ADD_FACTOR
                    val gSatMul = 1f - GREEN_SAT_REDUCTION * greenMask
                    val depthMul = 1f - GREEN_DEEP_LUMA_DROP * greenMask * (1f - smoothstep(0.50f, 0.84f, grLum))
                    val finalEmR = ((grLum + (emR - grLum) * gSatMul) * depthMul).coerceIn(0f, 0.98f)
                    val finalEmG = ((grLum + (emG - grLum) * gSatMul) * depthMul).coerceIn(0f, 0.98f)
                    val finalEmB = ((grLum + (emB - grLum) * gSatMul) * depthMul).coerceIn(0f, 0.98f)
                    r += (finalEmR - r) * greenMask
                    g += (finalEmG - g) * greenMask
                    b += (finalEmB - b) * greenMask
                }

                // Split-tone polarity: cool muted teal-slate shadows & warm creamy peach highlights
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(0.06f, SHADOW_MASK_HIGH, lum)
                r = (r + SHADOW_COOL_R * shadowMask).coerceIn(0f, 1f)
                g = (g + SHADOW_COOL_G * shadowMask).coerceIn(0f, 1f)
                b = (b + SHADOW_COOL_B * shadowMask).coerceIn(0f, 1f)

                val highMask = smoothstep(HIGHLIGHT_MASK_LOW, 0.90f, lum)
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

                // Soft Quicksnap corner vignette toward matte teal-charcoal (never pitch black!)
                val vig = smoothstep(0.32f, 0.94f, dist) * vigStrength
                r += (0.046f - r) * vig
                g += (0.058f - g) * vig
                b += (0.066f - b) * vig

                // Soft low-frequency organic ISO 800 emulsion dye grain (resolution-normalized)
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val darkEase = smoothstep(0.04f, 0.22f, gLum)
                val specFade = 1f - smoothstep(0.80f, 0.96f, gLum)
                val skyBoost = smoothstep(0.34f, 0.62f, gLum) * (1f - smoothstep(0.76f, 0.94f, gLum)) * 0.28f
                val grainWeight = (0.34f + 0.66f * (4f * gLum * (1f - gLum)) + skyBoost) *
                    (0.45f + 0.55f * darkEase) *
                    (0.32f + 0.68f * specFade)
                val gx = fx * invResScale
                val gy = fy * invResScale
                val g1 = softGrain(gx * 0.42f, gy * 0.42f, seedInt)
                val g2 = softGrain(gx * 0.74f + 29f, gy * 0.74f + 47f, seedInt + 11)
                val n = ((g1 * 0.64f + g2 * 0.36f) - 0.5f) * 2f * GRAIN_AMOUNT * grainWeight
                val gc = (softGrain(gx * 0.36f + 71f, gy * 0.36f + 13f, seedInt + 23) - 0.5f) * 2f * 0.008f * grainWeight

                val outR = ((r + n * 1.04f + gc).coerceIn(0f, 1f) * 255f).toInt()
                val outG = ((g + n * 0.98f).coerceIn(0f, 1f) * 255f).toInt()
                val outB = ((b + n * 0.90f - gc * 0.6f).coerceIn(0f, 1f) * 255f).toInt()
                outPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        graded.setPixels(outPx, 0, w, 0, 0, w, h)
        return graded
    }
}
