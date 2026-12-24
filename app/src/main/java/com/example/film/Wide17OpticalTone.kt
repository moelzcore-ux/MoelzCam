package com.example.film

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.model.ColorFlashGel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Single source of truth for Camera "Wide 17" (Lomo LC-Wide).
 *
 * Strictly separates:
 * 1) BASE OPTICAL PIPELINE (always active across ALL Wide 17 film rolls):
 *    - High contrast hard S-curve (base contrast 1.25f, lifted blacks 0.014f)
 *    - Heavy wide vignette (inner 0.36f, outer 1.05f, power 1.85f, strength 0.65f)
 *      deepening blue sky corners to navy and bottom corners to near-black
 *    - Fine-medium monochrome analog grain (0.060f)
 *    - Subtle 3-tap directional motion blur (0.0016f..0.0024f * width, random angle per shot)
 *    - Dynamic Screen-blended light leaks (seed-driven corner/edge, 0.10f..0.22f intensity,
 *      dominant teal/cyan with subtle amber/magenta variation)
 *    - Lateral chromatic aberration (±0.0028 * dist^2) & optical edge softness (> 0.58f)
 * 2) FILM ROLL COLOR PROFILES:
 *    - SUN 400 (Warm Daylight Negative): cool slate shadow, golden midtone, creamy warm highlight,
 *      saturation 1.14f, contrast multiplier 1.00f
 *    - X-Pro Slide (Cross-Processed E-6): strong cyan-emerald shadow, cool-green/cyan midtone,
 *      warm yellow-green/chartreuse highlight, saturation 1.24f, contrast multiplier 1.06f
 */
object Wide17OpticalTone {
    // 1. Base Optical Pipeline Constants (shared by ALL Wide 17 film rolls)
    const val BASE_CONTRAST = 1.25f                // 1.24f - 1.26f
    const val BLACK_LIFT = 0.014f                  // 0.012f - 0.016f
    const val S_CURVE_BLEND = 0.44f                // Hard S-curve blend with linear contrast

    const val VIGNETTE_INNER_RADIUS = 0.36f        // Normalized center->corner radius
    const val VIGNETTE_OUTER_RADIUS = 1.05f
    const val VIGNETTE_POWER = 1.85f
    const val VIGNETTE_STRENGTH = 0.65f

    const val GRAIN_AMOUNT = 0.060f                // 0.055f - 0.065f monochrome analog grain

    const val MOTION_BLUR_MIN_RATIO = 0.0016f      // 0.0016f - 0.0024f * image width
    const val MOTION_BLUR_MAX_RATIO = 0.0024f
    const val PREVIEW_MOTION_BLUR_SCALE = 0.35f    // Very subtle in preview for crispness & speed

    const val LEAK_INTENSITY_MIN = 0.10f           // 0.10f - 0.22f
    const val LEAK_INTENSITY_MAX = 0.22f

    const val CA_STRENGTH = 0.0028f                // ±0.0028 * dist^2 lateral CA
    const val EDGE_SOFTNESS_START_RADIUS = 0.58f   // Normalized distance where optical softness begins

    // Luminance zone thresholds
    const val SHADOW_ZONE_MAX = 0.42f
    const val HIGHLIGHT_ZONE_MIN = 0.70f

    // 2. SUN 400 (Warm Daylight Negative) Color Profile
    const val SUN400_SHADOW_R = -0.010f
    const val SUN400_SHADOW_G = -0.002f
    const val SUN400_SHADOW_B = 0.018f
    const val SUN400_MID_R = 0.022f
    const val SUN400_MID_G = 0.010f
    const val SUN400_MID_B = -0.016f
    const val SUN400_HIGH_R = 0.028f
    const val SUN400_HIGH_G = 0.012f
    const val SUN400_HIGH_B = -0.020f
    const val SUN400_SATURATION = 1.14f
    const val SUN400_CONTRAST_MUL = 1.00f

    // 3. X-Pro Slide (Cross-Processed E-6) Color Profile
    const val XPRO_SHADOW_R = -0.042f
    const val XPRO_SHADOW_G = 0.022f
    const val XPRO_SHADOW_B = 0.036f
    const val XPRO_MID_R = -0.010f
    const val XPRO_MID_G = 0.014f
    const val XPRO_MID_B = 0.012f
    const val XPRO_HIGH_R = 0.024f
    const val XPRO_HIGH_G = 0.028f
    const val XPRO_HIGH_B = -0.038f
    const val XPRO_SATURATION = 1.24f
    const val XPRO_CONTRAST_MUL = 1.06f

    private data class LightLeakSpec(
        val cx: Float,
        val cy: Float,
        val radius: Float,
        val r: Float,
        val g: Float,
        val b: Float,
        val intensity: Float
    )

    /**
     * Adreno-safe AGSL shader (zero `pow()`, strictly ascending `smoothstep`, clamped taps)
     * providing real-time Wide 17 live preview grading matching the CPU capture pipeline.
     */
    val AGSL_SHADER: String = """
        uniform shader inputShader;
        uniform float2 resolution;
        uniform float evMul;
        uniform float isSun400;
        uniform float flashActive;
        uniform float previewLeakSeed;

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
            float2 shiftPx = dir * (0.0028 * dist2) * safeRes;
            float r = sampleClamped(coord + shiftPx, safeRes).r;
            float g = sampleClamped(coord, safeRes).g;
            float b = sampleClamped(coord - shiftPx, safeRes).b;
            return float3(r, g, b);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);
            float2 centerDelta = uv - float2(0.5, 0.5);
            float normDist = length(centerDelta) / 0.7071068;

            // 1. Lateral chromatic aberration (±0.0028 * dist^2)
            float3 baseCa = sampleLateralCA(fragCoord, safeRes);

            // 2. Very subtle micro directional blur in live preview (keeps viewfinder responsive)
            float2 mOffset = float2(0.00056, 0.00032) * safeRes.x;
            float3 motion = baseCa * 0.60
                + sampleClamped(fragCoord + mOffset, safeRes) * 0.20
                + sampleClamped(fragCoord - mOffset, safeRes) * 0.20;
            float3 col = motion;

            // 3. Mild optical edge softness beyond normalized radius > 0.58
            float edgeT = smoothstep(0.58, 1.02, normDist);
            if (edgeT > 0.005) {
                float eRad = mix(0.8, 2.2, edgeT) * clamp(max(safeRes.x, safeRes.y) / 1080.0, 0.85, 2.0);
                float3 eAvg = (
                    sampleClamped(fragCoord + float2(eRad, 0.0), safeRes) +
                    sampleClamped(fragCoord - float2(eRad, 0.0), safeRes) +
                    sampleClamped(fragCoord + float2(0.0, eRad), safeRes) +
                    sampleClamped(fragCoord - float2(0.0, eRad), safeRes)
                ) * 0.25;
                col = mix(col, eAvg, edgeT * 0.42);
            }

            // 4. Exposure & optional subtle flash center lift
            col = clamp(col * evMul, 0.0, 1.35);
            if (flashActive > 0.5) {
                float2 fd = uv - float2(0.5, 0.52);
                float centerLift = exp(-dot(fd, fd) * 4.0) * 0.09;
                col = clamp(col + col * centerLift + float3(0.04, 0.038, 0.035) * (centerLift * 8.0), 0.0, 1.35);
            }

            // 5. High-contrast hard S-curve (base 1.25 * per-roll mul, lifted blacks 0.014)
            float contrastMul = (isSun400 > 0.5) ? 1.00 : 1.06;
            float effContrast = 1.25 * contrastMul;
            float3 clamped = clamp(col, 0.0, 1.0);
            float3 linC = clamp((clamped - 0.5) * effContrast + 0.5, 0.0, 1.0);
            float3 s1 = clamped * clamped * (3.0 - 2.0 * clamped);
            float3 s2 = s1 * s1 * (3.0 - 2.0 * s1);
            float3 hardS = mix(s1, s2, 0.35);
            float3 curved = mix(linC, hardS, 0.44);
            float3 c = mix(float3(0.014, 0.014, 0.015), float3(0.985, 0.982, 0.974), curved);

            // 6. Per-roll color character (SUN 400 vs X-Pro Slide)
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float shadowMask = 1.0 - smoothstep(0.08, 0.42, lum);
            float highMask = smoothstep(0.70, 0.94, lum);
            float midMask = clamp(1.0 - shadowMask - highMask, 0.0, 1.0);

            if (isSun400 > 0.5) {
                // SUN 400: cool slate shadow, golden midtone, creamy warm highlight, sat 1.14
                c += float3(-0.010, -0.002, 0.018) * shadowMask;
                c += float3(0.022, 0.010, -0.016) * midMask;
                c += float3(0.028, 0.012, -0.020) * highMask;
                float sLum = dot(c, float3(0.299, 0.587, 0.114));
                c = float3(sLum) + (c - float3(sLum)) * 1.14;
            } else {
                // X-Pro Slide: strong cyan-emerald shadow, cool-green midtone, chartreuse highlight, sat 1.24
                c += float3(-0.042, 0.022, 0.036) * shadowMask;
                c += float3(-0.010, 0.014, 0.012) * midMask;
                c += float3(0.024, 0.028, -0.038) * highMask;
                float sLum = dot(c, float3(0.299, 0.587, 0.114));
                c = float3(sLum) + (c - float3(sLum)) * 1.24;
            }
            c = clamp(c, 0.0, 1.0);

            // 7. Heavy Wide Vignette (inner 0.36, outer 1.05, power 1.85, strength 0.65)
            // Deepens blue sky corners to navy and bottom corners to near-black.
            float vt = clamp((normDist - 0.36) / (1.05 - 0.36), 0.0, 1.0);
            float vPow = (vt > 0.0001) ? (vt * exp(0.85 * log(max(vt, 0.0001)))) : 0.0;
            float vig = clamp(vPow * 0.65, 0.0, 0.85);
            float3 vigTarget = mix(float3(0.008, 0.016, 0.042), float3(0.006, 0.006, 0.009), uv.y);
            c = mix(c, vigTarget, vig);

            // 8. Soft preview corner light leak haze (Screen blend, dominant teal/cyan at bottom-left)
            float2 leakCenter = float2(0.08 + 0.08 * fract(previewLeakSeed * 0.13), 0.88 - 0.06 * fract(previewLeakSeed * 0.29));
            float lDist = length(uv - leakCenter);
            float leakMask = (1.0 - smoothstep(0.0, 0.62, lDist));
            float3 leakCol = float3(0.14, 0.78, 0.76) * (leakMask * leakMask * 0.13);
            c = 1.0 - (1.0 - c) * (1.0 - leakCol);

            // 9. Fine-medium monochrome analog grain (0.060) weighted toward sky and shadows
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float grainWeight = 0.72 + 0.28 * (1.0 - gLum) + 0.18 * smoothstep(0.45, 0.85, gLum);
            float2 pxCoord = floor(fragCoord);
            float n = (hash21(pxCoord) + hash21(pxCoord + float2(37.0, 71.0)) - 1.0) * 0.060 * grainWeight;
            c += float3(n, n, n);

            return half4(clamp(c, 0.0, 1.0), 1.0);
        }
    """.trimIndent()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createRuntimeShader(
        width: Float,
        height: Float,
        evStep: Float,
        isSun400: Boolean,
        isFlashShot: Boolean,
        leakSeed: Float = 1.0f
    ): RuntimeShader {
        val shader = RuntimeShader(AGSL_SHADER)
        shader.setFloatUniform("resolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("evMul", 2f.pow(evStep * 0.45f))
        shader.setFloatUniform("isSun400", if (isSun400) 1f else 0f)
        shader.setFloatUniform("flashActive", if (isFlashShot) 1f else 0f)
        shader.setFloatUniform("previewLeakSeed", leakSeed)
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
     * Generates 1 (always) or 2 (45% chance) dynamic light leaks per photo seed.
     * Dominant teal/cyan haze (65%) with subtle amber (20%) or magenta (15%) variation.
     */
    private fun generateDynamicLightLeaks(seed: Long): List<LightLeakSpec> {
        val rng = Random(seed xor 0x17B0CAFE5L)
        val count = if (rng.nextFloat() < 0.45f) 2 else 1
        val leaks = ArrayList<LightLeakSpec>(count)

        repeat(count) { idx ->
            // Random corner or edge placement (biased toward bottom-left on primary when sampled)
            val corner = rng.nextInt(4)
            val (cx, cy) = when (corner) {
                0 -> Pair(rng.nextFloat() * 0.14f, 0.84f + rng.nextFloat() * 0.18f) // bottom-left
                1 -> Pair(0.86f + rng.nextFloat() * 0.16f, 0.82f + rng.nextFloat() * 0.20f) // bottom-right
                2 -> Pair(rng.nextFloat() * 0.15f, rng.nextFloat() * 0.22f) // top-left
                else -> Pair(0.85f + rng.nextFloat() * 0.16f, rng.nextFloat() * 0.22f) // top-right
            }
            val radius = 0.44f + rng.nextFloat() * 0.30f
            val baseIntensity = LEAK_INTENSITY_MIN + rng.nextFloat() * (LEAK_INTENSITY_MAX - LEAK_INTENSITY_MIN)
            val intensity = if (idx == 0) baseIntensity else baseIntensity * (0.55f + rng.nextFloat() * 0.25f)

            val hueRoll = rng.nextFloat()
            val (lr, lg, lb) = when {
                hueRoll < 0.65f -> Triple(0.14f + rng.nextFloat() * 0.10f, 0.78f + rng.nextFloat() * 0.14f, 0.76f + rng.nextFloat() * 0.16f) // teal/cyan
                hueRoll < 0.85f -> Triple(0.98f, 0.62f + rng.nextFloat() * 0.16f, 0.24f + rng.nextFloat() * 0.12f) // subtle amber
                else -> Triple(0.88f, 0.30f + rng.nextFloat() * 0.14f, 0.62f + rng.nextFloat() * 0.18f) // subtle magenta
            }
            leaks.add(LightLeakSpec(cx, cy, radius, lr, lg, lb, intensity))
        }
        return leaks
    }

    /**
     * Exact CPU counterpart to [AGSL_SHADER] for Wide 17 still captures and MX double exposures.
     * Applies Base Optical Pipeline + selected roll color profile (`SUN 400` or `X-Pro Slide`).
     */
    fun applyFullPipeline(
        src: Bitmap,
        isSun400: Boolean,
        evStep: Float,
        flashStrength: Float,
        colorFlashGel: ColorFlashGel,
        seed: Long
    ): Bitmap {
        val w = src.width
        val h = src.height
        val wf = w.toFloat().coerceAtLeast(1f)
        val hf = h.toFloat().coerceAtLeast(1f)
        val invW = 1f / wf
        val invH = 1f / hf
        val resScale = (max(wf, hf) / 1080f).coerceIn(0.85f, 2.2f)

        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)

        // Seed-driven per-shot motion blur angle & offset (0.0016f..0.0024f * width)
        val shotRng = Random(seed xor 0x1700D1AFL)
        val blurAngle = shotRng.nextFloat() * (2f * PI.toFloat())
        val blurRatio = MOTION_BLUR_MIN_RATIO + shotRng.nextFloat() * (MOTION_BLUR_MAX_RATIO - MOTION_BLUR_MIN_RATIO)
        val mbDx = cos(blurAngle) * blurRatio * wf
        val mbDy = sin(blurAngle) * blurRatio * wf

        // Pass 1: Lateral chromatic aberration (±0.0028 * dist^2)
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

        // Dynamic light leaks (Screen blend, seed-randomized per shot)
        val leaks = generateDynamicLightLeaks(seed)
        val maxDim = max(wf, hf)
        val evMul = 2f.pow(evStep * 0.45f)
        val isFlashShot = flashStrength > 0.05f
        val contrastMul = if (isSun400) SUN400_CONTRAST_MUL else XPRO_CONTRAST_MUL
        val effContrast = BASE_CONTRAST * contrastMul
        val seedInt = (seed xor 0x17A10EEDL).toInt()
        val gelColor = colorFlashGel.color

        val tmp = FloatArray(3)
        val outPx = IntArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            val fy = y.toFloat()
            val uvy = y * invH
            val dy = uvy - 0.5f
            val fdy = uvy - 0.52f
            for (x in 0 until w) {
                val idx = row + x
                val fx = x.toFloat()
                val uvx = x * invW
                val dx = uvx - 0.5f
                val normDist = hypot(dx, dy) / 0.7071068f

                // Pass 2: 3-tap micro directional motion blur
                val c0 = caPx[idx]
                var br = ((c0 shr 16) and 0xFF) * 0.50f
                var bg = ((c0 shr 8) and 0xFF) * 0.50f
                var bb = (c0 and 0xFF) * 0.50f

                sampleBilinearRgb(caPx, w, h, fx + mbDx, fy + mbDy, tmp)
                br += tmp[0] * 0.25f; bg += tmp[1] * 0.25f; bb += tmp[2] * 0.25f
                sampleBilinearRgb(caPx, w, h, fx - mbDx, fy - mbDy, tmp)
                br += tmp[0] * 0.25f; bg += tmp[1] * 0.25f; bb += tmp[2] * 0.25f

                var r = br / 255f
                var g = bg / 255f
                var b = bb / 255f

                // Optical edge softness outside normalized radius > 0.58f
                val edgeT = smoothstep(EDGE_SOFTNESS_START_RADIUS, 1.02f, normDist)
                if (edgeT > 0.005f) {
                    val eRad = (0.8f + 1.4f * edgeT) * resScale
                    var er = 0f; var eg = 0f; var eb = 0f
                    sampleBilinearRgb(caPx, w, h, fx + eRad, fy, tmp)
                    er += tmp[0]; eg += tmp[1]; eb += tmp[2]
                    sampleBilinearRgb(caPx, w, h, fx - eRad, fy, tmp)
                    er += tmp[0]; eg += tmp[1]; eb += tmp[2]
                    sampleBilinearRgb(caPx, w, h, fx, fy + eRad, tmp)
                    er += tmp[0]; eg += tmp[1]; eb += tmp[2]
                    sampleBilinearRgb(caPx, w, h, fx, fy - eRad, tmp)
                    er += tmp[0]; eg += tmp[1]; eb += tmp[2]
                    val eFactor = edgeT * 0.42f
                    r += (er / 1020f - r) * eFactor
                    g += (eg / 1020f - g) * eFactor
                    b += (eb / 1020f - b) * eFactor
                }

                // Exposure & optional subtle flash lift
                r = (r * evMul).coerceIn(0f, 1.35f)
                g = (g * evMul).coerceIn(0f, 1.35f)
                b = (b * evMul).coerceIn(0f, 1.35f)
                if (isFlashShot) {
                    val centerLift = exp((-(dx * dx + fdy * fdy) * 4.0f).toDouble()).toFloat() * 0.09f * flashStrength
                    r = (r + r * centerLift + 0.040f * (centerLift * 8f)).coerceIn(0f, 1.35f)
                    g = (g + g * centerLift + 0.038f * (centerLift * 8f)).coerceIn(0f, 1.35f)
                    b = (b + b * centerLift + 0.035f * (centerLift * 8f)).coerceIn(0f, 1.35f)
                }

                // Hard S-curve (base contrast 1.25 * per-roll mul, lifted blacks 0.014)
                val cr0 = r.coerceIn(0f, 1f)
                val cg0 = g.coerceIn(0f, 1f)
                val cb0 = b.coerceIn(0f, 1f)

                val lr = ((cr0 - 0.5f) * effContrast + 0.5f).coerceIn(0f, 1f)
                val lg = ((cg0 - 0.5f) * effContrast + 0.5f).coerceIn(0f, 1f)
                val lb = ((cb0 - 0.5f) * effContrast + 0.5f).coerceIn(0f, 1f)

                val s1r = cr0 * cr0 * (3f - 2f * cr0)
                val s1g = cg0 * cg0 * (3f - 2f * cg0)
                val s1b = cb0 * cb0 * (3f - 2f * cb0)
                val s2r = s1r * s1r * (3f - 2f * s1r)
                val s2g = s1g * s1g * (3f - 2f * s1g)
                val s2b = s1b * s1b * (3f - 2f * s1b)

                val hsr = s1r + (s2r - s1r) * 0.35f
                val hsg = s1g + (s2g - s1g) * 0.35f
                val hsb = s1b + (s2b - s1b) * 0.35f

                val curR = lr + (hsr - lr) * S_CURVE_BLEND
                val curG = lg + (hsg - lg) * S_CURVE_BLEND
                val curB = lb + (hsb - lb) * S_CURVE_BLEND

                r = BLACK_LIFT + (0.985f - BLACK_LIFT) * curR
                g = BLACK_LIFT + (0.982f - BLACK_LIFT) * curG
                b = (BLACK_LIFT + 0.001f) + (0.974f - (BLACK_LIFT + 0.001f)) * curB

                // Per-roll color grading (SUN 400 vs X-Pro Slide)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val shadowMask = 1f - smoothstep(0.08f, SHADOW_ZONE_MAX, lum)
                val highMask = smoothstep(HIGHLIGHT_ZONE_MIN, 0.94f, lum)
                val midMask = (1f - shadowMask - highMask).coerceIn(0f, 1f)

                if (isSun400) {
                    r += SUN400_SHADOW_R * shadowMask + SUN400_MID_R * midMask + SUN400_HIGH_R * highMask
                    g += SUN400_SHADOW_G * shadowMask + SUN400_MID_G * midMask + SUN400_HIGH_G * highMask
                    b += SUN400_SHADOW_B * shadowMask + SUN400_MID_B * midMask + SUN400_HIGH_B * highMask
                    val sLum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (sLum + (r - sLum) * SUN400_SATURATION).coerceIn(0f, 1f)
                    g = (sLum + (g - sLum) * SUN400_SATURATION).coerceIn(0f, 1f)
                    b = (sLum + (b - sLum) * SUN400_SATURATION).coerceIn(0f, 1f)
                } else {
                    r += XPRO_SHADOW_R * shadowMask + XPRO_MID_R * midMask + XPRO_HIGH_R * highMask
                    g += XPRO_SHADOW_G * shadowMask + XPRO_MID_G * midMask + XPRO_HIGH_G * highMask
                    b += XPRO_SHADOW_B * shadowMask + XPRO_MID_B * midMask + XPRO_HIGH_B * highMask
                    val sLum = 0.299f * r + 0.587f * g + 0.114f * b
                    r = (sLum + (r - sLum) * XPRO_SATURATION).coerceIn(0f, 1f)
                    g = (sLum + (g - sLum) * XPRO_SATURATION).coerceIn(0f, 1f)
                    b = (sLum + (b - sLum) * XPRO_SATURATION).coerceIn(0f, 1f)
                }

                if (gelColor != null) {
                    val gm = 0.18f
                    r = r * (1f - gm) + gelColor.red * gm
                    g = g * (1f - gm) + gelColor.green * gm
                    b = b * (1f - gm) + gelColor.blue * gm
                }

                // Heavy Wide Vignette (inner 0.36, outer 1.05, power 1.85, strength 0.65)
                val vt = ((normDist - VIGNETTE_INNER_RADIUS) / (VIGNETTE_OUTER_RADIUS - VIGNETTE_INNER_RADIUS))
                    .coerceIn(0f, 1f)
                val vPow = if (vt <= 0f) 0f else vt.pow(VIGNETTE_POWER)
                val vig = (vPow * VIGNETTE_STRENGTH).coerceIn(0f, 0.85f)
                val vtR = 0.008f + (0.006f - 0.008f) * uvy
                val vtG = 0.016f + (0.006f - 0.016f) * uvy
                val vtB = 0.042f + (0.009f - 0.042f) * uvy
                r += (vtR - r) * vig
                g += (vtG - g) * vig
                b += (vtB - b) * vig

                // Dynamic Light Leaks (Screen blend, seed-randomized per shot)
                for (i in leaks.indices) {
                    val leak = leaks[i]
                    val ldx = (uvx - leak.cx) * (wf / maxDim)
                    val ldy = (uvy - leak.cy) * (hf / maxDim)
                    val lDist = hypot(ldx, ldy)
                    val t = 1f - smoothstep(0f, leak.radius, lDist)
                    if (t > 0.001f) {
                        val falloff = t * t * leak.intensity
                        val lr = min(1f, leak.r * falloff)
                        val lg = min(1f, leak.g * falloff)
                        val lb = min(1f, leak.b * falloff)
                        r = 1f - (1f - r) * (1f - lr)
                        g = 1f - (1f - g) * (1f - lg)
                        b = 1f - (1f - b) * (1f - lb)
                    }
                }

                // Fine-medium monochrome analog grain (0.060) weighted toward sky and shadows
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val grainWeight = 0.72f + 0.28f * (1f - gLum) + 0.18f * smoothstep(0.45f, 0.85f, gLum)
                val n = (hash21(x, y, seedInt) + hash21(x + 37, y + 71, seedInt + 19) - 1f) *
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
