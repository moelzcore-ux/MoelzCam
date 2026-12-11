package com.example.film

import com.example.model.FilmPresetId

private fun rgbInt(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

enum class VignetteShape {
    NONE,
    SOFT_ROUND,
    STRONG_ROUND,
    SQUARE_BOX,
    ANAMORPHIC_OVAL,
    FLASH_FALLOFF
}

enum class SpecialEdgeStyle {
    NONE,
    WET_PLATE_TORN,
    WATCH_CIRCLE_STAMP,
    FR2_YELLOW_FRAME,
    INSTANT_POLAROID_FRAME,
    MOON_HDC_RESEAU,
    SUPER8_SPROCKET
}

data class FilmStockProfile(
    val presetId: FilmPresetId,
    val isMonochrome: Boolean = false,
    val orthoSkinBw: Boolean = false, // LF wet plate blue-sensitive B/W
    val contrast: Float = 1.08f,
    val saturation: Float = 1.0f,
    val shadowLift: Float = 0.0f, // 0f..0.15f
    val highlightRolloff: Float = 0.0f, // 0f..0.2f
    val warmth: Float = 0.0f, // -1f (cool) .. +1f (warm)
    val tintMagentaGreen: Float = 0.0f, // -1f (green) .. +1f (magenta)
    val shadowTintColor: Int = 0,
    val shadowTintStrength: Float = 0f,
    val highlightTintColor: Int = 0,
    val highlightTintStrength: Float = 0f,
    val redBoost: Float = 1.0f,
    val yellowBoost: Float = 1.0f,
    val grainAmount: Float = 0.16f, // 0.06f..0.40f
    val grainCoarse: Boolean = false,
    val dustCount: Int = 8,
    val scratchCount: Int = 2,
    val lightLeakChance: Float = 0.2f, // 0f..1f
    val vignetteShape: VignetteShape = VignetteShape.SOFT_ROUND,
    val vignetteStrength: Float = 0.35f,
    val specialEdge: SpecialEdgeStyle = SpecialEdgeStyle.NONE,
    val softFocusAmount: Float = 0f,
    val anamorphicFlare: Boolean = false,
    val fisheyeDistortion: Boolean = false
)

object FilmStockProfiles {
    fun get(id: FilmPresetId): FilmStockProfile = when (id) {
        FilmPresetId.XPRO_SLIDE_VIBRANT -> FilmStockProfile(
            presetId = id,
            contrast = 1.24f,
            saturation = 1.32f,
            shadowLift = 0.04f,
            warmth = 0.06f,
            shadowTintColor = rgbInt(0, 72, 65),
            shadowTintStrength = 0.22f,
            highlightTintColor = rgbInt(255, 224, 150),
            highlightTintStrength = 0.16f,
            grainAmount = 0.22f,
            dustCount = 10,
            scratchCount = 2,
            lightLeakChance = 0.55f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = 0.55f
        )

        FilmPresetId.MEDIUM_FORMAT_SOFT -> FilmStockProfile(
            presetId = id,
            contrast = 1.06f,
            saturation = 0.96f,
            shadowLift = 0.03f,
            highlightRolloff = 0.14f,
            warmth = 0.05f,
            grainAmount = 0.09f,
            dustCount = 4,
            scratchCount = 1,
            lightLeakChance = 0.08f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.22f
        )

        FilmPresetId.MEDIUM_FORMAT_CLEAN -> FilmStockProfile(
            presetId = id,
            contrast = 1.09f,
            saturation = 1.05f,
            highlightRolloff = 0.10f,
            warmth = 0.02f,
            grainAmount = 0.08f,
            dustCount = 3,
            scratchCount = 0,
            lightLeakChance = 0.05f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.18f
        )

        FilmPresetId.FUJIFILM_COOL_PRO -> FilmStockProfile(
            presetId = id,
            contrast = 1.12f,
            saturation = 1.06f,
            shadowLift = 0.03f,
            highlightRolloff = 0.12f,
            warmth = -0.14f,
            tintMagentaGreen = -0.06f,
            shadowTintColor = rgbInt(12, 58, 68),
            shadowTintStrength = 0.20f,
            highlightTintColor = rgbInt(215, 242, 245),
            highlightTintStrength = 0.10f,
            grainAmount = 0.11f,
            dustCount = 5,
            scratchCount = 1,
            lightLeakChance = 0.10f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.28f
        )

        FilmPresetId.IRON_OLD_TONE -> FilmStockProfile(
            presetId = id,
            contrast = 1.05f,
            saturation = 0.42f,
            shadowLift = 0.08f,
            warmth = -0.05f,
            shadowTintColor = rgbInt(42, 46, 48),
            shadowTintStrength = 0.24f,
            highlightTintColor = rgbInt(218, 212, 196),
            highlightTintStrength = 0.18f,
            grainAmount = 0.30f,
            grainCoarse = true,
            dustCount = 14,
            scratchCount = 4,
            lightLeakChance = 0.20f,
            vignetteShape = VignetteShape.SQUARE_BOX,
            vignetteStrength = 0.52f
        )

        FilmPresetId.MOON_BW_HIGH_CONTRAST -> FilmStockProfile(
            presetId = id,
            isMonochrome = true,
            contrast = 1.38f,
            saturation = 0f,
            shadowLift = 0.01f,
            warmth = -0.04f,
            grainAmount = 0.14f,
            dustCount = 4,
            scratchCount = 1,
            lightLeakChance = 0f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.34f,
            specialEdge = SpecialEdgeStyle.MOON_HDC_RESEAU
        )

        FilmPresetId.WET_PLATE_BW -> FilmStockProfile(
            presetId = id,
            isMonochrome = true,
            orthoSkinBw = true,
            contrast = 1.34f,
            saturation = 0f,
            shadowLift = 0.04f,
            highlightRolloff = 0.08f,
            grainAmount = 0.26f,
            grainCoarse = true,
            dustCount = 18,
            scratchCount = 6,
            lightLeakChance = 0f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = 0.62f,
            specialEdge = SpecialEdgeStyle.WET_PLATE_TORN
        )

        FilmPresetId.EARLY_35MM_WARM -> FilmStockProfile(
            presetId = id,
            contrast = 1.02f,
            saturation = 0.72f,
            shadowLift = 0.08f,
            warmth = 0.24f,
            shadowTintColor = rgbInt(58, 42, 26),
            shadowTintStrength = 0.18f,
            highlightTintColor = rgbInt(252, 232, 194),
            highlightTintStrength = 0.20f,
            grainAmount = 0.15f,
            dustCount = 11,
            scratchCount = 3,
            lightLeakChance = 0.25f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = 0.48f,
            softFocusAmount = 0.22f
        )

        FilmPresetId.FUJIFILM_PRO_NATURAL -> FilmStockProfile(
            presetId = id,
            contrast = 1.08f,
            saturation = 1.04f,
            shadowLift = 0.03f,
            highlightRolloff = 0.10f,
            warmth = 0.02f,
            tintMagentaGreen = -0.05f,
            grainAmount = 0.13f,
            dustCount = 5,
            scratchCount = 1,
            lightLeakChance = 0.15f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.26f
        )

        FilmPresetId.KODAK_SMOOTH_WARM -> FilmStockProfile(
            presetId = id,
            contrast = 1.10f,
            saturation = 1.10f,
            shadowLift = 0.03f,
            highlightRolloff = 0.10f,
            warmth = 0.14f,
            redBoost = 1.08f,
            yellowBoost = 1.06f,
            grainAmount = 0.14f,
            dustCount = 5,
            scratchCount = 1,
            lightLeakChance = 0.18f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.30f
        )

        FilmPresetId.KODACHROME_64 -> FilmStockProfile(
            presetId = id,
            contrast = 1.24f,
            saturation = 1.20f,
            shadowLift = 0.01f,
            warmth = 0.08f,
            redBoost = 1.22f,
            yellowBoost = 1.16f,
            shadowTintColor = rgbInt(18, 22, 32),
            shadowTintStrength = 0.12f,
            grainAmount = 0.16f,
            dustCount = 6,
            scratchCount = 1,
            lightLeakChance = 0.18f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.34f
        )

        FilmPresetId.NINETIES_POP_FLASH -> FilmStockProfile(
            presetId = id,
            contrast = 1.18f,
            saturation = 1.22f,
            shadowLift = 0.04f,
            warmth = 0.06f,
            grainAmount = 0.21f,
            dustCount = 8,
            scratchCount = 2,
            lightLeakChance = 0.35f,
            vignetteShape = VignetteShape.FLASH_FALLOFF,
            vignetteStrength = 0.42f
        )

        FilmPresetId.KODAK_BW_HALF -> FilmStockProfile(
            presetId = id,
            isMonochrome = true,
            contrast = 1.28f,
            saturation = 0f,
            shadowLift = 0.04f,
            grainAmount = 0.24f,
            grainCoarse = true,
            dustCount = 10,
            scratchCount = 3,
            lightLeakChance = 0.15f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.36f
        )

        FilmPresetId.BROWNIE_SOFT_DREAMY -> FilmStockProfile(
            presetId = id,
            contrast = 0.88f,
            saturation = 0.78f,
            shadowLift = 0.10f,
            warmth = 0.16f,
            highlightTintColor = rgbInt(255, 240, 210),
            highlightTintStrength = 0.22f,
            grainAmount = 0.20f,
            dustCount = 12,
            scratchCount = 3,
            lightLeakChance = 0.30f,
            vignetteShape = VignetteShape.SQUARE_BOX,
            vignetteStrength = 0.56f,
            softFocusAmount = 0.45f
        )

        FilmPresetId.INSTANT_LOMO_POP -> FilmStockProfile(
            presetId = id,
            contrast = 1.20f,
            saturation = 1.28f,
            shadowLift = 0.06f,
            warmth = 0.08f,
            shadowTintColor = rgbInt(24, 38, 65),
            shadowTintStrength = 0.16f,
            grainAmount = 0.22f,
            dustCount = 7,
            scratchCount = 1,
            lightLeakChance = 0.65f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = 0.48f,
            specialEdge = SpecialEdgeStyle.INSTANT_POLAROID_FRAME
        )

        FilmPresetId.LOMO_SUPERSAMPLER -> FilmStockProfile(
            presetId = id,
            contrast = 1.22f,
            saturation = 1.32f,
            shadowLift = 0.04f,
            warmth = 0.05f,
            grainAmount = 0.25f,
            dustCount = 10,
            scratchCount = 2,
            lightLeakChance = 0.60f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = 0.52f
        )

        FilmPresetId.ANAMORPHIC_CINEMATIC -> FilmStockProfile(
            presetId = id,
            contrast = 1.18f,
            saturation = 1.08f,
            shadowLift = 0.05f,
            warmth = -0.08f,
            shadowTintColor = rgbInt(8, 52, 68),
            shadowTintStrength = 0.25f,
            highlightTintColor = rgbInt(255, 210, 155),
            highlightTintStrength = 0.16f,
            grainAmount = 0.16f,
            dustCount = 5,
            scratchCount = 1,
            lightLeakChance = 0.12f,
            vignetteShape = VignetteShape.ANAMORPHIC_OVAL,
            vignetteStrength = 0.44f,
            anamorphicFlare = true
        )

        FilmPresetId.SWIRLY_BOKEH_50MM -> FilmStockProfile(
            presetId = id,
            contrast = 1.14f,
            saturation = 1.08f,
            shadowLift = 0.03f,
            highlightRolloff = 0.10f,
            warmth = 0.04f,
            grainAmount = 0.14f,
            dustCount = 5,
            scratchCount = 1,
            lightLeakChance = 0.10f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = 0.34f
        )

        FilmPresetId.WATCH_FISHEYE_NATURAL -> FilmStockProfile(
            presetId = id,
            contrast = 1.12f,
            saturation = 1.05f,
            warmth = 0.02f,
            grainAmount = 0.16f,
            dustCount = 5,
            scratchCount = 1,
            lightLeakChance = 0.12f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = 0.40f,
            specialEdge = SpecialEdgeStyle.WATCH_CIRCLE_STAMP,
            fisheyeDistortion = true
        )

        FilmPresetId.FR2_DISPOSABLE_FLASH -> FilmStockProfile(
            presetId = id,
            contrast = 1.22f,
            saturation = 1.16f,
            shadowLift = 0.06f,
            warmth = 0.04f,
            tintMagentaGreen = -0.07f,
            grainAmount = 0.36f,
            grainCoarse = true,
            dustCount = 12,
            scratchCount = 3,
            lightLeakChance = 0.42f,
            vignetteShape = VignetteShape.FLASH_FALLOFF,
            vignetteStrength = 0.48f,
            specialEdge = SpecialEdgeStyle.FR2_YELLOW_FRAME
        )

        FilmPresetId.SUPER8_WARM_GRAIN -> FilmStockProfile(
            presetId = id,
            contrast = 1.18f,
            saturation = 1.16f,
            shadowLift = 0.06f,
            warmth = 0.18f,
            shadowTintColor = rgbInt(42, 32, 16),
            shadowTintStrength = 0.18f,
            highlightTintColor = rgbInt(255, 224, 156),
            highlightTintStrength = 0.16f,
            grainAmount = 0.30f,
            grainCoarse = true,
            dustCount = 14,
            scratchCount = 4,
            lightLeakChance = 0.45f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = 0.46f,
            specialEdge = SpecialEdgeStyle.SUPER8_SPROCKET
        )
    }
}
