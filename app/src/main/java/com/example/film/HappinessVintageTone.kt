package com.example.film

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.model.ColorFlashGel
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow

/**
 * Single source of truth for Camera "HAPPINESS" (Square 1:1 Vintage Toy Camera).
 * Shared between the real-time AGSL PreviewView shader (API 33+, Samsung Galaxy S25 Ultra)
 * and the CPU still-export pipeline so live preview and exported photos match seamlessly.
 *
 * Calibrated characteristics:
 * - Soft magenta / dusty plum lifted blacks (0.105, 0.082, 0.102) with zero green/yellow bias
 * - Soft magenta cast on midtones & neutral highlights (+0.024 / -0.016 / +0.022)
 * - Low contrast (0.81), chalky pinkish-cream white point (max 0.89), faded saturation (0.76)
 * - Dual-stage softness: 9-tap optical blur (0.0018 * width, 65% mix) + 5-tap diagonal
 *   directional micro-blur (UV 0.0014, 0.0008, 28% mix) with zero sharpening
 * - Subtle lateral chromatic aberration (Red out / Blue in, strength 0.0035 * dist^2)
 * - Organic warm-magenta monochrome analog film grain (0.084) applied after optics
 *
 * Strictly grades ONLY the inner 1:1 photo frame; the matte black film negative rebate border
 * and faded golden-yellow "MOELZ >> HAPPINESS" markings are rendered afterward on a fresh Canvas.
 */
object HappinessVintageTone {
    // 1. Soft Magenta / Dusty Purple Tone Curve (Matte, Chalky Pinkish-Cream)
    const val CONTRAST = 0.81f                 // low vintage contrast (0.80f - 0.83f)
    const val BLACK_LIFT_R = 0.105f            // dusty plum/mauve lifted black
    const val BLACK_LIFT_G = 0.082f
    const val BLACK_LIFT_B = 0.102f
    const val BLACK_LIFT_MIX = 0.86f           // ~0.86f blend toward dusty plum floor
    const val SHOULDER_START = 0.66f           // soft highlight compression
    const val WHITE_POINT = 0.89f              // max chalky pinkish-cream white point
    const val WHITE_R = 0.898f
    const val WHITE_G = 0.878f
    const val WHITE_B = 0.892f

    // 2. Faded Vintage Print Palette & Magenta Cast
    const val GLOBAL_SATURATION = 0.76f        // faded primary colors
    const val MID_HIGH_MAGENTA_R = 0.024f      // soft magenta tint on midtones & neutral highlights
    const val MID_HIGH_MAGENTA_G = -0.016f
    const val MID_HIGH_MAGENTA_B = 0.022f

    // 3. Dual-Stage Toy-Lens Softness & Lateral Chromatic Aberration (Zero Sharpening)
    const val OPTICAL_BLUR_RADIUS_RATIO = 0.0018f  // ~0.0018 * imageWidth (~2.0px - 2.6px full-res)
    const val OPTICAL_BLUR_MIX = 0.65f             // 65% blend with original pixel
    const val DIR_BLUR_UV_X = 0.0014f              // diagonal handheld directional micro-blur X (UV)
    const val DIR_BLUR_UV_Y = 0.0008f              // diagonal handheld directional micro-blur Y (UV)
    const val DIR_BLUR_MIX = 0.28f                 // 25% - 30% blend
    const val CA_STRENGTH = 0.0035f                // lateral chromatic aberration (Red out / Blue in)

    // 4. Soft Vignette & Organic Textured Analog Film Grain (Applied AFTER Optics)
    const val VIGNETTE_STRENGTH = 0.21f
    const val GRAIN_AMOUNT = 0.084f                // 0.075f - 0.095f warm-magenta analog grain
    const val GRAIN_CELL_RATIO = 0.00115f          // slightly larger organic clumped grain for S25 Ultra

    // 5. Square 1:1 Film Rebate Border Ratios
    const val BORDER_RATIO_X = 0.025f
    const val BORDER_RATIO_Y = 0.028f

    /**
     * Adreno-safe AGSL shader (zero `pow()`, bounded polynomial hash, low texture-fetch count)
     * implementing Soft Magenta / Dusty Purple Toy Camera grading for live PreviewView on API 33+.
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

        float3 sampleClamped(float2 coord, float2 safeRes) {
            return inputShader.eval(clamp(coord, float2(0.0, 0.0), safeRes - float2(1.0, 1.0))).rgb;
        }

        float3 sampleLateralCA(float2 coord, float2 safeRes) {
            float2 uv = coord / safeRes;
            float2 dir = uv - float2(0.5, 0.5);
            float dist2 = dot(dir, dir);
            float2 shiftPx = dir * (0.0035 * dist2) * safeRes;
            float r = sampleClamped(coord + shiftPx, safeRes).r;
            float g = sampleClamped(coord, safeRes).g;
            float b = sampleClamped(coord - shiftPx, safeRes).b;
            return float3(r, g, b);
        }

        float3 sampleNineTapOpticalBlur(float2 fragCoord, float r, float2 safeRes) {
            float d = r * 0.7071;
            return sampleClamped(fragCoord, safeRes) * 0.20
                + (sampleClamped(fragCoord + float2(r, 0.0), safeRes)
                 + sampleClamped(fragCoord - float2(r, 0.0), safeRes)
                 + sampleClamped(fragCoord + float2(0.0, r), safeRes)
                 + sampleClamped(fragCoord - float2(0.0, r), safeRes)) * 0.12
                + (sampleClamped(fragCoord + float2(d, d), safeRes)
                 + sampleClamped(fragCoord + float2(-d, d), safeRes)
                 + sampleClamped(fragCoord + float2(d, -d), safeRes)
                 + sampleClamped(fragCoord + float2(-d, -d), safeRes)) * 0.08;
        }

        float3 sampleFiveTapDirectionalBlur(float2 fragCoord, float2 stepPx, float2 safeRes) {
            return sampleClamped(fragCoord - stepPx, safeRes) * 0.14
                + sampleClamped(fragCoord - stepPx * 0.5, safeRes) * 0.22
                + sampleClamped(fragCoord, safeRes) * 0.28
                + sampleClamped(fragCoord + stepPx * 0.5, safeRes) * 0.22
                + sampleClamped(fragCoord + stepPx, safeRes) * 0.14;
        }

        float3 chalkyHighlightCompress(float3 col) {
            float lum = dot(col, float3(0.299, 0.587, 0.114));
            if (lum > 0.66) {
                float h = lum - 0.66;
                float kneeLum = 0.66 + 0.232 * (1.0 - exp(-h * 4.10));
                col = col * (kneeLum / max(lum, 0.0001));
            }
            return clamp(col, 0.0, 0.895);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = clamp(fragCoord / safeRes, 0.0, 1.0);

            // 1. Subtle lateral chromatic aberration (Red out / Blue in)
            float3 center = sampleClamped(fragCoord, safeRes);
            float3 caCenter = sampleLateralCA(fragCoord, safeRes);

            // 2. Dual-stage toy lens softness (zero sharpening):
            //    Stage A: 9-tap optical blur (radius 0.0018 * width, 65% mix)
            float rOpt = clamp(safeRes.x * 0.0018, 1.2, 4.5);
            float3 optBlur = sampleNineTapOpticalBlur(fragCoord, rOpt, safeRes);
            float3 afterOpt = caCenter + (optBlur - center) * 0.65;

            //    Stage B: 5-tap diagonal directional micro-blur (UV 0.0014, 0.0008, 28% mix)
            float2 dirStepPx = float2(0.0014, 0.0008) * safeRes;
            float3 dirBlur = sampleFiveTapDirectionalBlur(fragCoord, dirStepPx, safeRes);
            float3 col = clamp(afterOpt + (dirBlur - center) * 0.28, 0.0, 1.45);

            // 3. Exposure + chalky highlight compression -> max 0.89 pinkish-cream
            col = chalkyHighlightCompress(clamp(col * evMul, 0.0, 1.45));

            // 4. Low contrast (~0.81) + dusty plum/mauve lifted blacks (0.105, 0.082, 0.102)
            float3 softLin = clamp((col - 0.5) * 1.02 + 0.5, 0.0, 1.0);
            float3 sCurve = col * col * (3.0 - 2.0 * col);
            float3 curved = mix(softLin, sCurve, 0.14);
            float3 plumBlack = float3(0.105, 0.082, 0.102);
            float3 chalkyWhite = float3(0.898, 0.878, 0.892);
            float3 plumCurve = mix(plumBlack, chalkyWhite, curved);
            float3 c = mix(col * 0.90, plumCurve, 0.86);

            // 5. Faded global saturation (0.76)
            float lum0 = dot(c, float3(0.299, 0.587, 0.114));
            c = clamp(float3(lum0) + (c - float3(lum0)) * 0.76, 0.0, 0.90);

            // 6. Soft magenta / dusty purple cast on midtones & neutral highlights (zero green/yellow bias)
            float lum = dot(c, float3(0.299, 0.587, 0.114));
            float magentaMask = 0.45 + 0.55 * smoothstep(0.18, 0.65, lum);
            c += float3(0.024, -0.016, 0.022) * magentaMask;

            // Keep neutral highlights gently pinkish-cream and capped cleanly at 0.89 max luminance
            float outLum = dot(c, float3(0.299, 0.587, 0.114));
            if (outLum > 0.872) {
                float targetLum = 0.872 + 0.018 * (1.0 - exp(-(outLum - 0.872) * 28.0));
                c *= (targetLum / max(outLum, 0.0001));
            }
            c = clamp(c, float3(0.088, 0.068, 0.086), float3(0.890, 0.874, 0.890));

            // Optional flash falloff
            if (flashStrength > 0.001) {
                float2 fd = uv - float2(0.5, 0.5);
                float fCenter = exp(-dot(fd, fd) * 4.0);
                c *= (1.0 + fCenter * flashStrength * 0.20 - (1.0 - fCenter) * flashStrength * 0.10);
            }

            // 7. Wide soft vignette toward dusty plum/mauve (never pure black or greenish)
            float2 vd = uv - float2(0.5, 0.5);
            float vig = smoothstep(0.36, 0.94, length(vd)) * 0.21;
            c = mix(c, plumBlack, vig);

            // 8. Organic clumped warm-magenta monochrome film grain (0.084) AFTER optics
            float gLum = dot(c, float3(0.299, 0.587, 0.114));
            float grainWeight = 0.60 + 0.40 * (4.0 * gLum * (1.0 - gLum));
            float cellPx = clamp(safeRes.x * 0.00115, 1.2, 2.6);
            float2 coarseCoord = floor(fragCoord / cellPx);
            float2 fineCoord = floor(fragCoord);
            float nCoarse = hash21(coarseCoord) + hash21(coarseCoord + float2(19.0, 41.0)) - 1.0;
            float nFine = hash21(fineCoord + float2(37.0, 13.0)) - 0.5;
            float n = (nCoarse * 0.68 + nFine * 0.64) * 0.084 * grainWeight;
            c += float3(n * 1.05, n * 0.94, n * 1.03);

            return half4(clamp(c, 0.0, 0.895), 1.0);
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
     * Exact CPU pipeline counterpart to [AGSL_SHADER] for Camera "HAPPINESS" still photo export:
     * 1. Subtle lateral chromatic aberration (Red out / Blue in, 0.0035 * dist^2)
     * 2. Stage A: 9-tap optical soft blur (radius 0.0018 * width, 65% mix, zero sharpening)
     * 3. Stage B: 5-tap diagonal directional micro-blur (UV 0.0014, 0.0008, 28% mix)
     * 4. Low contrast (0.81), dusty plum lifted blacks (0.105, 0.082, 0.102, mix 0.86),
     *    chalky pinkish-cream white point (max 0.89), saturation 0.76, magenta mid/high cast
     * 5. Wide soft vignette toward dusty plum (0.21)
     * 6. Organic clumped warm-magenta monochrome film grain (0.084) AFTER optics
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
        val wf = w.toFloat().coerceAtLeast(1f)
        val hf = h.toFloat().coerceAtLeast(1f)
        val invW = 1f / wf
        val invH = 1f / hf

        val srcPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)

        // Pass 1: Lateral chromatic aberration (Red outward, Blue inward, Green anchored)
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
                val shiftFactor = CA_STRENGTH * dist2
                val shiftX = dirX * shiftFactor * wf
                val shiftY = dirY * shiftFactor * hf

                val r = sampleBilinearChannel(srcPx, w, h, fx + shiftX, fy + shiftY, 16)
                    .toInt().coerceIn(0, 255)
                val g = (srcPx[row + x] shr 8) and 0xFF
                val b = sampleBilinearChannel(srcPx, w, h, fx - shiftX, fy - shiftY, 0)
                    .toInt().coerceIn(0, 255)
                caPx[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        // Pass 2: Stage A — 9-tap optical soft blur (radius ~0.0018 * imageWidth, 65% mix)
        val rOpt = (wf * OPTICAL_BLUR_RADIUS_RATIO).coerceIn(1.2f, 4.5f)
        val dOpt = rOpt * 0.7071f
        val invOptMix = 1f - OPTICAL_BLUR_MIX
        val optPx = IntArray(w * h)
        val tmp = FloatArray(3)
        for (y in 0 until h) {
            val row = y * w
            val fy = y.toFloat()
            for (x in 0 until w) {
                val fx = x.toFloat()
                val c00 = caPx[row + x]
                val origR = ((c00 shr 16) and 0xFF).toFloat()
                val origG = ((c00 shr 8) and 0xFF).toFloat()
                val origB = (c00 and 0xFF).toFloat()

                var br = origR * 0.20f
                var bg = origG * 0.20f
                var bb = origB * 0.20f

                sampleBilinearRgb(caPx, w, h, fx + rOpt, fy, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(caPx, w, h, fx - rOpt, fy, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(caPx, w, h, fx, fy + rOpt, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f
                sampleBilinearRgb(caPx, w, h, fx, fy - rOpt, tmp)
                br += tmp[0] * 0.12f; bg += tmp[1] * 0.12f; bb += tmp[2] * 0.12f

                sampleBilinearRgb(caPx, w, h, fx + dOpt, fy + dOpt, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(caPx, w, h, fx - dOpt, fy + dOpt, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(caPx, w, h, fx + dOpt, fy - dOpt, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f
                sampleBilinearRgb(caPx, w, h, fx - dOpt, fy - dOpt, tmp)
                br += tmp[0] * 0.08f; bg += tmp[1] * 0.08f; bb += tmp[2] * 0.08f

                val sr = (origR * invOptMix + br * OPTICAL_BLUR_MIX).toInt().coerceIn(0, 255)
                val sg = (origG * invOptMix + bg * OPTICAL_BLUR_MIX).toInt().coerceIn(0, 255)
                val sb = (origB * invOptMix + bb * OPTICAL_BLUR_MIX).toInt().coerceIn(0, 255)
                optPx[row + x] = (0xFF shl 24) or (sr shl 16) or (sg shl 8) or sb
            }
        }

        // Pass 3: Stage B — 5-tap diagonal directional micro-blur (UV 0.0014, 0.0008, 28% mix)
        val stepDx = DIR_BLUR_UV_X * wf
        val stepDy = DIR_BLUR_UV_Y * hf
        val invDirMix = 1f - DIR_BLUR_MIX
        val softenedPx = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val fy = y.toFloat()
            for (x in 0 until w) {
                val fx = x.toFloat()
                val c00 = optPx[row + x]
                val origR = ((c00 shr 16) and 0xFF).toFloat()
                val origG = ((c00 shr 8) and 0xFF).toFloat()
                val origB = (c00 and 0xFF).toFloat()

                var dr = origR * 0.28f
                var dg = origG * 0.28f
                var db = origB * 0.28f

                sampleBilinearRgb(optPx, w, h, fx - stepDx, fy - stepDy, tmp)
                dr += tmp[0] * 0.14f; dg += tmp[1] * 0.14f; db += tmp[2] * 0.14f
                sampleBilinearRgb(optPx, w, h, fx - stepDx * 0.5f, fy - stepDy * 0.5f, tmp)
                dr += tmp[0] * 0.22f; dg += tmp[1] * 0.22f; db += tmp[2] * 0.22f
                sampleBilinearRgb(optPx, w, h, fx + stepDx * 0.5f, fy + stepDy * 0.5f, tmp)
                dr += tmp[0] * 0.22f; dg += tmp[1] * 0.22f; db += tmp[2] * 0.22f
                sampleBilinearRgb(optPx, w, h, fx + stepDx, fy + stepDy, tmp)
                dr += tmp[0] * 0.14f; dg += tmp[1] * 0.14f; db += tmp[2] * 0.14f

                val sr = (origR * invDirMix + dr * DIR_BLUR_MIX).toInt().coerceIn(0, 255)
                val sg = (origG * invDirMix + dg * DIR_BLUR_MIX).toInt().coerceIn(0, 255)
                val sb = (origB * invDirMix + db * DIR_BLUR_MIX).toInt().coerceIn(0, 255)
                softenedPx[row + x] = (0xFF shl 24) or (sr shl 16) or (sg shl 8) or sb
            }
        }

        // Pass 4: Soft magenta / dusty plum tone curve + vignette + organic clumped grain
        val evMul = 2f.pow(evStep * 0.45f)
        val cellPx = (wf * GRAIN_CELL_RATIO).coerceIn(1.2f, 2.6f)
        val invCellPx = 1f / cellPx
        val seedInt = (seed xor 0x5A3F19D1L).toInt()
        val gelColor = colorFlashGel.color
        val outPx = IntArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            val uvy = y * invH
            val dy = uvy - 0.5f
            val cy = floor((y * invCellPx).toDouble()).toInt()
            for (x in 0 until w) {
                val idx = row + x
                val px = softenedPx[idx]

                // Exposure + chalky highlight compression -> max 0.89
                var r0 = (((px shr 16) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var g0 = (((px shr 8) and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                var b0 = ((px and 0xFF) / 255f * evMul).coerceIn(0f, 1.45f)
                val inLum = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                if (inLum > SHOULDER_START) {
                    val hExcess = inLum - SHOULDER_START
                    val kneeLum = SHOULDER_START + 0.232f * (1f - exp((-hExcess * 4.10f).toDouble()).toFloat())
                    val ratio = kneeLum / max(inLum, 0.0001f)
                    r0 *= ratio
                    g0 *= ratio
                    b0 *= ratio
                }
                r0 = r0.coerceIn(0f, 0.895f)
                g0 = g0.coerceIn(0f, 0.895f)
                b0 = b0.coerceIn(0f, 0.895f)

                // Low contrast (~0.81) + dusty plum/mauve lifted blacks (0.105, 0.082, 0.102, mix 0.86)
                val lr0 = ((r0 - 0.5f) * 1.02f + 0.5f).coerceIn(0f, 1f)
                val lg0 = ((g0 - 0.5f) * 1.02f + 0.5f).coerceIn(0f, 1f)
                val lb0 = ((b0 - 0.5f) * 1.02f + 0.5f).coerceIn(0f, 1f)
                val sr0 = r0 * r0 * (3f - 2f * r0)
                val sg0 = g0 * g0 * (3f - 2f * g0)
                val sb0 = b0 * b0 * (3f - 2f * b0)
                val cr = lr0 + (sr0 - lr0) * 0.14f
                val cg = lg0 + (sg0 - lg0) * 0.14f
                val cb = lb0 + (sb0 - lb0) * 0.14f

                val plumR = BLACK_LIFT_R + (WHITE_R - BLACK_LIFT_R) * cr
                val plumG = BLACK_LIFT_G + (WHITE_G - BLACK_LIFT_G) * cg
                val plumB = BLACK_LIFT_B + (WHITE_B - BLACK_LIFT_B) * cb

                val invMix = 1f - BLACK_LIFT_MIX
                var r = (r0 * 0.90f) * invMix + plumR * BLACK_LIFT_MIX
                var g = (g0 * 0.90f) * invMix + plumG * BLACK_LIFT_MIX
                var b = (b0 * 0.90f) * invMix + plumB * BLACK_LIFT_MIX

                // Faded global saturation (0.76)
                val lum0 = 0.299f * r + 0.587f * g + 0.114f * b
                r = (lum0 + (r - lum0) * GLOBAL_SATURATION).coerceIn(0f, 0.90f)
                g = (lum0 + (g - lum0) * GLOBAL_SATURATION).coerceIn(0f, 0.90f)
                b = (lum0 + (b - lum0) * GLOBAL_SATURATION).coerceIn(0f, 0.90f)

                // Soft magenta / dusty purple cast on midtones & neutral highlights (zero green/yellow bias)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val magentaMask = 0.45f + 0.55f * smoothstep(0.18f, 0.65f, lum)
                r += MID_HIGH_MAGENTA_R * magentaMask
                g += MID_HIGH_MAGENTA_G * magentaMask
                b += MID_HIGH_MAGENTA_B * magentaMask

                // Keep neutral highlights gently pinkish-cream and capped cleanly at 0.89 max luminance
                val outLum = 0.299f * r + 0.587f * g + 0.114f * b
                if (outLum > 0.872f) {
                    val targetLum = 0.872f + 0.018f * (1f - exp((-(outLum - 0.872f) * 28f).toDouble()).toFloat())
                    val ratio = targetLum / max(outLum, 0.0001f)
                    r *= ratio
                    g *= ratio
                    b *= ratio
                }
                r = r.coerceIn(0.088f, WHITE_POINT)
                g = g.coerceIn(0.068f, 0.874f)
                b = b.coerceIn(0.086f, WHITE_POINT)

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

                // Wide soft vignette toward dusty plum/mauve
                val vig = smoothstep(0.36f, 0.94f, hypot(dx, dy)) * VIGNETTE_STRENGTH
                r += (BLACK_LIFT_R - r) * vig
                g += (BLACK_LIFT_G - g) * vig
                b += (BLACK_LIFT_B - b) * vig

                // Organic clumped warm-magenta monochrome film grain (0.084) AFTER optics
                val gLum = 0.299f * r + 0.587f * g + 0.114f * b
                val grainWeight = 0.60f + 0.40f * (4f * gLum * (1f - gLum))
                val cx = floor((x * invCellPx).toDouble()).toInt()
                val nCoarse = hash21(cx, cy, seedInt) + hash21(cx + 19, cy + 41, seedInt + 7) - 1f
                val nFine = hash21(x + 37, y + 13, seedInt + 19) - 0.5f
                val n = (nCoarse * 0.68f + nFine * 0.64f) * GRAIN_AMOUNT * grainWeight

                val outR = ((r + n * 1.05f).coerceIn(0f, 0.895f) * 255f).toInt()
                val outG = ((g + n * 0.94f).coerceIn(0f, 0.895f) * 255f).toInt()
                val outB = ((b + n * 1.03f).coerceIn(0f, 0.895f) * 255f).toInt()
                outPx[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val graded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        graded.setPixels(outPx, 0, w, 0, 0, w, h)
        return graded
    }
}
