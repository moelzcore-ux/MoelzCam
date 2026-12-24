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
 * Single source of truth for Camera "#FR2" (35mm Disposable Camera — ISO 800 + Plastic Lens).
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and full-bleed 3:2 exported photos match.
 *
 * Includes a dedicated xenon disposable flash grading path when [isFlashShot] is enabled:
 * - On-axis center-lower light lift (+0.08) with fast radial falloff and 0.39 corner vignette
 * - Warm-crisp skin highlight roll-off above 0.78 luminance
 * - Subtle specular flash bloom (0.16, threshold > 0.78)
 */
object Fr2DisposableTone {
    // 1. Tone Curve & Shadows (Punchy Medium-High ISO 800)
    const val CONTRAST = 1.06f                   // 1.04f - 1.08f
    const val BLACK_LIFT = 0.036f                // 0.03f - 0.042f deep analog black
    const val SHADOW_COOL_R = -0.012f            // cool cyan-green shadow cast (lum < 0.35)
    const val SHADOW_COOL_G = 0.010f
    const val SHADOW_COOL_B = 0.014f
    const val SHADOW_MASK_HIGH = 0.35f

    const val HIGHLIGHT_ROLLOFF_START = 0.74f    // non-flash creamy highlight knee
    const val FLASH_HIGHLIGHT_START = 0.78f      // flash warm-crisp skin highlight knee
    const val HIGHLIGHT_WARM_R = 0.016f          // warm cream highlight cast (lum > 0.65)
    const val HIGHLIGHT_WARM_G = 0.008f
    const val HIGHLIGHT_WARM_B = -0.012f
    const val HIGHLIGHT_MASK_LOW = 0.65f

    // 2. Signature Disposable Film Color
    const val WARM_SAT_BOOST = 0.10f             // Red/Orange/Yellow +10%
    const val BLUE_SAT_BOOST = 0.06f             // Blue +6%
    const val BLUE_CYAN_GREEN_SHIFT = 0.015f     // Deep cyan-blue shift on blue-dominant pixels
    const val GREEN_EMERALD_HUE_SHIFT = 10.0f    // Tame digital yellow-green toward emerald-teal

    // 3. Single-Element Plastic Lens Optics (30mm f/10, Zero Sharpening)
    const val CENTER_BLUR_DIST = 0.25f           // micro-softness zone
    const val EDGE_BLUR_DIST_START = 0.35f       // radial blur ramp start
    const val CENTER_BLUR_RADIUS_PX = 0.6f       // ~0.6px micro-softness
    const val EDGE_BLUR_RADIUS_PX = 1.8f         // ~1.8px corner softness (scaled with res)
    const val CA_STRENGTH = 0.0025f              // lateral chromatic aberration (Red out / Blue in)
    const val VIGNETTE_NORMAL = 0.27f            // 0.24f - 0.30f non-flash corner vignette
    const val VIGNETTE_FLASH = 0.39f             // 0.36f - 0.42f flash active vignette

    // 4. Xenon Disposable Flash Character
    const val FLASH_CENTER_LIFT = 0.08f          // on-axis center-lower radial light boost
    const val FLASH_CENTER_Y = 0.56f             // slightly below frame center
    const val FLASH_BLOOM_THRESHOLD = 0.78f      // specular flash bloom threshold
    const val FLASH_BLOOM_INTENSITY = 0.16f      // 0.14f - 0.18f

    // 5. ISO 800 Analog Film Grain
    const val GRAIN_AMOUNT = 0.062f              // 0.055f - 0.07f luminance organic grain

    /**
     * Adreno-safe AGSL shader (zero `pow()`, strictly ascending `smoothstep`, fast tap count)
     * implementing #FR2 Disposable 35mm ISO 800 grading for live PreviewView on API 33+.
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

        float3 sampleRadialPlasticBlur(float2 fragCoord, float r, float2 safeRes) {
            float d = r * 0.7071;
            return sampleClamped(fragCoord, safeRes) * 0.24
                + (sampleClamped(fragCoord + float2(r, 0.0), safeRes)
                 + sampleClamped(fragCoord - float2(r, 0.0), safeRes)
                 + sampleClamped(fragCoord + float2(0.0, r), safeRes)
                 + sampleClamped(fragCoord - float2(0.0, r), safeRes)) * 0.11
                + (sampleClamped(fragCoord + float2(d, d), safeRes)
                 + sampleClamped(fragCoord + float2(-d, d), safeRes)
                 + sampleClamped(fragCoord + float2(d, -d), safeRes)
                 + sampleClamped(fragCoord + float2(-d, -d), safeRes)) * 0.08;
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

            // 2. Plastic lens radial edge softness (0.6px center -> 1.8px corner, zero sharpening)
            float edgeT = smoothstep(0.25, 0.68, dist);
            float edgeRamp = smoothstep(0.35, 0.72, dist);
            float rBlur = mix(0.6, 1.8, max(edgeT * 0.35, edgeRamp)) * resScale;
            float3 optBlur = sampleRadialPlasticBlur(fragCoord, rBlur, safeRes);
            float blurMix = mix(0.28, 0.76, edgeT);
            float3 col = clamp(caCenter + (optBlur - centerRaw) * blurMix, 0.0, 1.45);

            // 3. Optional xenon flash specular bloom (> 0.78 @ 0.16)
            if (flashActive > 0.5) {
                float bloomR = 3.8 * resScale;
                float3 b1 = sampleClamped(fragCoord + float2(bloomR, 0.0), safeRes);
                float3 b2 = sampleClamped(fragCoord - float2(bloomR, 0.0), safeRes);
                float3 b3 = sampleClamped(fragCoord + float2(0.0, bloomR), safeRes);
                float3 b4 = sampleClamped(fragCoord - float2(0.0, bloomR), safeRes);
                float3 bAvg = (b1 + b2 + b3 + b4) * 0.25;
                float bLum = dot(bAvg, float3(0.299, 0.587, 0.114));
                float bloomMask = smoothstep(0.78, 0.98, bLum);
                col += (bAvg * float3(1.04, 1.00, 0.93)) * (bloomMask * 0.16);
            }

            // 4. Exposure + On-axis xenon flash radial lift (+0.08 center-lower)
            col = clamp(col * evMul, 0.0, 1.45);
            if (flashActive > 0.5) {
                float2 fd = uv - float2(0.5, 0.56);
                float centerLight = exp(-dot(fd, fd) * 4.6);
                col += col * (centerLight * 0.14) + float3(0.08, 0.075, 0.068) * centerLight;
            }

            // 5. Creamy highlight roll-off (0.74 normal, 0.78 flash warm-crisp skin)
            float rollStart = (flashActive > 0.5) ? 0.78 : 0.74;
            col = highlightRollOff(col, rollStart, 0.968);

            // 6. Punchy ISO 800 tone curve (contrast ~1.06, deep analog lifted black 0.036)
            float3 sCurve = col * col * (3.0 - 2.0 * col);
            float3 linC = clamp((col - 0.5) * 1.06 + 0.5, 0.0, 1.0);
            float3 curved = mix(linC, sCurve, 0.28);
            float3 c = mix(float3(0.036, 0.037, 0.038), float3(0.968, 0.962, 0.948), curved);

            // 7. Signature disposable film color (warm punchy +10%, deep cyan-blue +6%, emerald-teal greens)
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

                float satScale = 1.0;
                // Red / Orange / Yellow punchy (+10%) with warm golden-peach skin protection
                float warmMask = (1.0 - smoothstep(42.0, 66.0, h)) + smoothstep(322.0, 348.0, h);
                warmMask = clamp(warmMask, 0.0, 1.0) * smoothstep(0.06, 0.18, s);
                satScale += warmMask * 0.10;

                // Green -> shift toward emerald-teal (tame neon digital yellow)
                float greenMask = smoothstep(66.0, 92.0, h) * (1.0 - smoothstep(148.0, 174.0, h)) * smoothstep(0.08, 0.22, s);
                if (greenMask > 0.001) {
                    c.r -= 0.016 * greenMask;
                    c.b += 0.018 * greenMask;
                }

                // Blue -> deep cyan-blue shift (g +0.015, sat +6%)
                float blueMask = smoothstep(184.0, 212.0, h) * (1.0 - smoothstep(254.0, 282.0, h)) * smoothstep(0.06, 0.20, s);
                if (blueMask > 0.001) {
                    c.g += 0.015 * blueMask;
                    satScale += 0.06 * blueMask;
                }

                float cLum = dot(c, float3(0.299, 0.587, 0.114));
                c = clamp(float3(cLum) + (c - float3(cLum)) * satScale, 0.0, 0.98);
            }

            // 8. Cool cyan-green shadow tint (lum < 0.35) & warm cream highlight cast (lum > 0.65)
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.06, 0.35, lum);
            c += float3(-0.012, 0.010, 0.014) * shadowMask;

            float highMask = smoothstep(0.65, 0.92, lum);
            float warmHScale = (flashActive > 0.5) ? 1.25 : 1.0;
            c += float3(0.016, 0.008, -0.012) * (highMask * warmHScale);

            // 9. Corner vignette (0.27 normal / 0.39 flash active)
            float vigStrength = (flashActive > 0.5) ? 0.39 : 0.27;
            float vig = smoothstep(0.32, 0.92, dist) * vigStrength;
            c = mix(c, float3(0.028, 0.032, 0.034), vig);

            // 10. ISO 800 organic luminance film grain (0.062) on top of blur
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float grainWeight = 0.56 + 0.44 * (4.0 * gLum * (1.0 - gLum));
            float2 pxCoord = floor(fragCoord);
            float n = (hash21(pxCoord) + hash21(pxCoord + float2(29.0, 53.0)) - 1.0) * 0.062 * grainWeight;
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
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "#FR2" 3:2 full-bleed export:
     * 1. Lateral chromatic aberration (Red out +0.0025*dist^2 / Blue in -0.0025*dist^2)
     * 2. Radial plastic lens edge softness (0.6px center -> 1.8px corner, zero sharpening)
     * 3. Optional xenon flash specular bloom (> 0.78 @ 0.16) + center-lower light lift (+0.08)
     * 4. Creamy highlight roll-off (0.74 normal / 0.78 flash) + contrast 1.06 + lifted black 0.036
     * 5. Disposable film color (warm +10%, deep cyan-blue +6%, emerald-teal greens)
     * 6. Cool cyan-green shadow tint + warm cream highlight cast
     * 7. Corner vignette (0.27 normal / 0.39 flash) + ISO 800 organic grain (0.062)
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

        // Pass 2: Radial plastic lens softness + optional specular flash bloom
        val evMul = 2f.pow(evStep * 0.45f)
        val vigStrength = if (isFlashShot) VIGNETTE_FLASH else VIGNETTE_NORMAL
        val rollStart = if (isFlashShot) FLASH_HIGHLIGHT_START else HIGHLIGHT_ROLLOFF_START
        val bloomR = 3.8f * resScale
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

                val edgeT = smoothstep(CENTER_BLUR_DIST, 0.68f, dist)
                val edgeRamp = smoothstep(EDGE_BLUR_DIST_START, 0.72f, dist)
                val rBlur = (CENTER_BLUR_RADIUS_PX +
                    (EDGE_BLUR_RADIUS_PX - CENTER_BLUR_RADIUS_PX) * max(edgeT * 0.35f, edgeRamp)) * resScale
                val dBlur = rBlur * 0.7071f

                var br = origR * 0.24f
                var bg = origG * 0.24f
                var bb = origB * 0.24f

                sampleBilinearRgb(caPx, w, h, fx + rBlur, fy, tmp)
                br += tmp[0] * 0.11f; bg += tmp[1] * 0.11f; bb += tmp[2] * 0.11f
                sampleBilinearRgb(caPx, w, h, fx - rBlur, fy, tmp)
                br += tmp[0] * 0.11f; bg += tmp[1] * 0.11f; bb += tmp[2] * 0.11f
                sampleBilinearRgb(caPx, w, h, fx, fy + rBlur, tmp)
                br += tmp[0] * 0.11f; bg += tmp[1] * 0.11f; bb += tmp[2] * 0.11f
                sampleBilinearRgb(caPx, w, h, fx, fy - rBlur, tmp)
                br += tmp[0] * 0.11f; bg += tmp[1] * 0.11f; bb += tmp[2] * 0.11f

                sampleBilinearRgb(caPx, w, h, fx + dBlur, fy + dBlur, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(caPx, w, h, fx - dBlur, fy + dBlur, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(caPx, w, h, fx + dBlur, fy - dBlur, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(caPx, w, h, fx - dBlur, fy - dBlur, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f

                val blurMix = 0.28f + (0.76f - 0.28f) * edgeT
                var r = (origR + (br - origR) * blurMix) / 255f
                var g = (origG + (bg - origG) * blurMix) / 255f
                var b = (origB + (bb - origB) * blurMix) / 255f

                // Optional specular flash bloom (> 0.78 @ 0.16)
                if (isFlashShot) {
                    var blR = 0f; var blG = 0f; var blB = 0f
                    sampleBilinearRgb(caPx, w, h, fx + bloomR, fy, tmp)
                    blR += tmp[0]; blG += tmp[1]; blB += tmp[2]
                    sampleBilinearRgb(caPx, w, h, fx - bloomR, fy, tmp)
                    blR += tmp[0]; blG += tmp[1]; blB += tmp[2]
                    sampleBilinearRgb(caPx, w, h, fx, fy + bloomR, tmp)
                    blR += tmp[0]; blG += tmp[1]; blB += tmp[2]
                    sampleBilinearRgb(caPx, w, h, fx, fy - bloomR, tmp)
                    blR += tmp[0]; blG += tmp[1]; blB += tmp[2]
                    blR /= 1020f; blG /= 1020f; blB /= 1020f
                    val bLum = 0.299f * blR + 0.587f * blG + 0.114f * blB
                    val bloomMask = smoothstep(FLASH_BLOOM_THRESHOLD, 0.98f, bLum)
                    r += blR * 1.04f * bloomMask * FLASH_BLOOM_INTENSITY
                    g += blG * 1.00f * bloomMask * FLASH_BLOOM_INTENSITY
                    b += blB * 0.93f * bloomMask * FLASH_BLOOM_INTENSITY
                }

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

                // Creamy highlight roll-off (0.74 normal, 0.78 flash warm-crisp skin)
                val inLum = 0.299f * r + 0.587f * g + 0.114f * b
                if (inLum > rollStart) {
                    val head = max(0.968f - rollStart, 0.04f)
                    val hExcess = inLum - rollStart
                    val knee = rollStart + head * (1f - exp((-hExcess * (2.6f / head)).toDouble()).toFloat())
                    val ratio = knee / max(inLum, 0.0001f)
                    r *= ratio; g *= ratio; b *= ratio
                }
                r = r.coerceIn(0f, 0.968f)
                g = g.coerceIn(0f, 0.968f)
                b = b.coerceIn(0f, 0.968f)

                // Punchy ISO 800 tone curve (contrast 1.06, deep analog lifted black 0.036)
                val sr = r * r * (3f - 2f * r)
                val sg = g * g * (3f - 2f * g)
                val sb = b * b * (3f - 2f * b)
                val lr = ((r - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val lg = ((g - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val lb = ((b - 0.5f) * CONTRAST + 0.5f).coerceIn(0f, 1f)
                val cr = lr + (sr - lr) * 0.28f
                val cg = lg + (sg - lg) * 0.28f
                val cb = lb + (sb - lb) * 0.28f

                r = BLACK_LIFT + (0.968f - BLACK_LIFT) * cr
                g = (BLACK_LIFT + 0.001f) + (0.962f - (BLACK_LIFT + 0.001f)) * cg
                b = (BLACK_LIFT + 0.002f) + (0.948f - (BLACK_LIFT + 0.002f)) * cb

                // Signature disposable film color (warm +10%, emerald-teal greens, deep cyan-blue +6%)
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

                    var satScale = 1.0f
                    val warmMask = ((1f - smoothstep(42f, 66f, hDeg)) + smoothstep(322f, 348f, hDeg))
                        .coerceIn(0f, 1f) * smoothstep(0.06f, 0.18f, s)
                    satScale += warmMask * WARM_SAT_BOOST

                    val greenMask = smoothstep(66f, 92f, hDeg) *
                        (1f - smoothstep(148f, 174f, hDeg)) *
                        smoothstep(0.08f, 0.22f, s)
                    if (greenMask > 0.001f) {
                        r -= 0.016f * greenMask
                        b += 0.018f * greenMask
                    }

                    val blueMask = smoothstep(184f, 212f, hDeg) *
                        (1f - smoothstep(254f, 282f, hDeg)) *
                        smoothstep(0.06f, 0.20f, s)
                    if (blueMask > 0.001f) {
                        g += BLUE_CYAN_GREEN_SHIFT * blueMask
                        satScale += BLUE_SAT_BOOST * blueMask
                    }

                    val cLum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (cLum + (r - cLum) * satScale).coerceIn(0f, 0.98f)
                    g = (cLum + (g - cLum) * satScale).coerceIn(0f, 0.98f)
                    b = (cLum + (b - cLum) * satScale).coerceIn(0f, 0.98f)
                }

                // Cool cyan-green shadow tint (lum < 0.35) & warm cream highlight cast (lum > 0.65)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(0.06f, SHADOW_MASK_HIGH, lum)
                r += SHADOW_COOL_R * shadowMask
                g += SHADOW_COOL_G * shadowMask
                b += SHADOW_COOL_B * shadowMask

                val highMask = smoothstep(HIGHLIGHT_MASK_LOW, 0.92f, lum)
                val warmHScale = if (isFlashShot) 1.25f else 1.0f
                r += HIGHLIGHT_WARM_R * highMask * warmHScale
                g += HIGHLIGHT_WARM_G * highMask * warmHScale
                b += HIGHLIGHT_WARM_B * highMask * warmHScale

                if (gelColor != null) {
                    val gm = 0.20f
                    r = r * (1f - gm) + gelColor.red * gm
                    g = g * (1f - gm) + gelColor.green * gm
                    b = b * (1f - gm) + gelColor.blue * gm
                }

                // Corner vignette (0.27 normal / 0.39 flash)
                val vig = smoothstep(0.32f, 0.92f, dist) * vigStrength
                r += (0.028f - r) * vig
                g += (0.032f - g) * vig
                b += (0.034f - b) * vig

                // ISO 800 organic luminance film grain (0.062) on top of blur
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val grainWeight = 0.56f + 0.44f * (4f * gLum * (1f - gLum))
                val n = (hash21(x, y, seedInt) + hash21(x + 29, y + 53, seedInt + 11) - 1f) *
                    GRAIN_AMOUNT * grainWeight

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
