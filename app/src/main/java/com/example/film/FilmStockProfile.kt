package com.example.film

import com.example.model.CameraSpec
import com.example.model.FilmPresetId

private fun rgbInt(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

enum class VignetteShape {
    NONE,
    SOFT_ROUND,
    STRONG_ROUND,
    SQUARE_BOX,
    FLASH_FALLOFF
}

enum class SpecialEdgeStyle {
    NONE,
    WET_PLATE_TORN,
    FR2_YELLOW_FRAME,
    INSTANT_POLAROID_FRAME,
    SUPER8_SPROCKET,
    THIN_SCAN_BORDER,
    PORTRA_67_SCAN_BORDER,
    HAPPINESS_REBATE_BORDER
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
    val cinemaVision500T: Boolean = false,
    val halationBloom: Float = 0f,
    val sun400DaylightNegative: Boolean = false,
    val edgeSoftnessAmount: Float = 0f,
    val portra400PastelDaylight: Boolean = false,
    val grPositiveFilm: Boolean = false,
    val grHighContrastBw: Boolean = false,
    val insAPolaroidScan: Boolean = false,
    val happinessVintagePrint: Boolean = false,
    val fr2DisposableIso800: Boolean = false,
    val wide17OpticalPipeline: Boolean = false
)

data class FilmRollSpec(
    val id: String,
    val name: String,
    val shortLabel: String,
    val profile: FilmStockProfile
)

object FilmStockProfiles {
    fun get(id: FilmPresetId): FilmStockProfile = when (id) {
        FilmPresetId.XPRO_SLIDE_VIBRANT -> FilmStockProfile(
            presetId = id,
            contrast = Wide17OpticalTone.BASE_CONTRAST * Wide17OpticalTone.XPRO_CONTRAST_MUL,
            saturation = Wide17OpticalTone.XPRO_SATURATION,
            shadowLift = Wide17OpticalTone.BLACK_LIFT,
            warmth = -0.02f,
            tintMagentaGreen = -0.04f,
            shadowTintColor = rgbInt(0, 72, 65),
            shadowTintStrength = 0.28f,
            highlightTintColor = rgbInt(235, 240, 148),
            highlightTintStrength = 0.18f,
            grainAmount = Wide17OpticalTone.GRAIN_AMOUNT,
            grainCoarse = false,
            dustCount = 0,
            scratchCount = 0,
            lightLeakChance = 0f,
            vignetteShape = VignetteShape.STRONG_ROUND,
            vignetteStrength = Wide17OpticalTone.VIGNETTE_STRENGTH,
            specialEdge = SpecialEdgeStyle.NONE,
            edgeSoftnessAmount = 0.30f,
            wide17OpticalPipeline = true
        )

        // 120 M7 — Dreamy Kodak Vision3 500T (5219) 3200K Tungsten 120 Medium Format Cinema Negative
        FilmPresetId.MEDIUM_FORMAT_SOFT -> FilmStockProfile(
            presetId = id,
            contrast = Vision500TTone.CONTRAST,
            saturation = 1.08f,
            shadowLift = Vision500TTone.BLACK_LIFT,
            highlightRolloff = 0.18f,
            warmth = -0.03f,
            tintMagentaGreen = -0.04f,
            shadowTintColor = rgbInt(8, 52, 68),
            shadowTintStrength = 0.42f,
            highlightTintColor = rgbInt(255, 218, 166),
            highlightTintStrength = 0.24f,
            redBoost = 1.08f,
            yellowBoost = 1.05f,
            grainAmount = Vision500TTone.GRAIN_AMOUNT,
            grainCoarse = false,
            dustCount = 0,
            scratchCount = 0,
            lightLeakChance = 0.0f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = Vision500TTone.VIGNETTE_STRENGTH,
            softFocusAmount = 0f,
            cinemaVision500T = true,
            halationBloom = Vision500TTone.HALATION_INTENSITY
        )

        // 67 (Classic 6x7 Medium Format) — Medium Format Portra 400 Daylight calibration
        FilmPresetId.MEDIUM_FORMAT_CLEAN -> FilmStockProfile(
            presetId = id,
            contrast = Portra67Tone.CONTRAST,
            saturation = 0.96f,
            shadowLift = Portra67Tone.BLACK_LIFT,
            highlightRolloff = Portra67Tone.HIGHLIGHT_ROLLOFF,
            warmth = 0.03f,
            tintMagentaGreen = -0.01f,
            shadowTintColor = rgbInt(13, 13, 12),
            shadowTintStrength = 0.04f,
            highlightTintColor = rgbInt(249, 247, 243),
            highlightTintStrength = 0.08f,
            redBoost = 1.0f + Portra67Tone.RED_ORANGE_SAT_BOOST * 0.4f,
            yellowBoost = 1.0f,
            grainAmount = Portra67Tone.GRAIN_AMOUNT,
            grainCoarse = false,
            dustCount = 0,
            scratchCount = 0,
            lightLeakChance = 0.0f,
            halationBloom = 0.0f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = Portra67Tone.VIGNETTE_STRENGTH,
            specialEdge = SpecialEdgeStyle.PORTRA_67_SCAN_BORDER,
            portra400PastelDaylight = true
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

        // HAPPINESS (Square 1:1 Vintage Toy Camera) — Soft Magenta / Dusty Purple calibration
        FilmPresetId.IRON_OLD_TONE -> FilmStockProfile(
            presetId = id,
            contrast = HappinessVintageTone.CONTRAST,
            saturation = HappinessVintageTone.GLOBAL_SATURATION,
            shadowLift = HappinessVintageTone.BLACK_LIFT_R,
            highlightRolloff = 0.19f,
            warmth = 0.01f,
            tintMagentaGreen = 0.12f,
            shadowTintColor = rgbInt(27, 21, 26),
            shadowTintStrength = 0.16f,
            highlightTintColor = rgbInt(229, 224, 227),
            highlightTintStrength = 0.12f,
            grainAmount = HappinessVintageTone.GRAIN_AMOUNT,
            grainCoarse = false,
            dustCount = 0,
            scratchCount = 0,
            lightLeakChance = 0.0f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = HappinessVintageTone.VIGNETTE_STRENGTH,
            specialEdge = SpecialEdgeStyle.HAPPINESS_REBATE_BORDER,
            happinessVintagePrint = true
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
            contrast = InsAPolaroidTone.CONTRAST,
            saturation = InsAPolaroidTone.GLOBAL_SATURATION,
            shadowLift = InsAPolaroidTone.BLACK_LIFT,
            highlightRolloff = InsAPolaroidTone.HIGHLIGHT_ROLLOFF,
            warmth = 0.04f,
            tintMagentaGreen = 0.02f,
            shadowTintColor = rgbInt(78, 56, 44),
            shadowTintStrength = InsAPolaroidTone.SHADOW_TINT_STRENGTH,
            highlightTintColor = rgbInt(228, 240, 234),
            highlightTintStrength = InsAPolaroidTone.HIGH_TINT_STRENGTH,
            grainAmount = InsAPolaroidTone.GRAIN_AMOUNT,
            grainCoarse = false,
            dustCount = 4,
            scratchCount = 0,
            lightLeakChance = 0f,
            halationBloom = 0f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = InsAPolaroidTone.VIGNETTE_STRENGTH,
            specialEdge = SpecialEdgeStyle.INSTANT_POLAROID_FRAME,
            softFocusAmount = 0f,
            insAPolaroidScan = true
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

        // #FR2 (35mm Disposable Camera — ISO 800 + Plastic Lens 30mm f/10, full-bleed 3:2)
        FilmPresetId.FR2_DISPOSABLE_FLASH -> FilmStockProfile(
            presetId = id,
            contrast = Fr2DisposableTone.CONTRAST,
            saturation = Fr2DisposableTone.GLOBAL_SATURATION,
            shadowLift = Fr2DisposableTone.BLACK_LIFT,
            highlightRolloff = 0.16f,
            warmth = 0.02f,
            tintMagentaGreen = -0.02f,
            shadowTintColor = rgbInt(22, 34, 38),
            shadowTintStrength = 0.12f,
            highlightTintColor = rgbInt(248, 240, 226),
            highlightTintStrength = 0.10f,
            grainAmount = Fr2DisposableTone.GRAIN_AMOUNT,
            grainCoarse = false,
            dustCount = 0,
            scratchCount = 0,
            lightLeakChance = 0.0f,
            halationBloom = 0.0f,
            vignetteShape = VignetteShape.SOFT_ROUND,
            vignetteStrength = Fr2DisposableTone.VIGNETTE_NORMAL,
            specialEdge = SpecialEdgeStyle.NONE,
            fr2DisposableIso800 = true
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

        FilmPresetId.GR_D_POS -> grDPositive()

        FilmPresetId.GR_D_HCBW -> grDHighContrastBw()
    }

    /**
     * Ricoh GR Positive Film (POS) — Soft Airy Pastel Green:
     * lifted matte blacks (0.08), soft-knee highlight roll-off (>0.70 -> ~0.95), gamma 0.93 lift,
     * gentle global contrast (0.84), calm saturation (0.86), emerald-sage greens, muted cyan sky,
     * 0.95px 9-tap optical softness (45% blend), highlight bloom (>0.68 @ 0.12), and fine mono grain.
     */
    fun grDPositive(): FilmStockProfile = FilmStockProfile(
        presetId = FilmPresetId.GR_D_POS,
        isMonochrome = false,
        contrast = GrDPositiveTone.CONTRAST,
        saturation = GrDPositiveTone.GLOBAL_SATURATION,
        shadowLift = GrDPositiveTone.BLACK_LIFT,
        highlightRolloff = GrDPositiveTone.HIGHLIGHT_ROLLOFF,
        warmth = -0.01f,
        tintMagentaGreen = 0.0f,
        shadowTintColor = rgbInt(20, 21, 22),
        shadowTintStrength = 0.02f,
        highlightTintColor = rgbInt(244, 242, 239),
        highlightTintStrength = 0.06f,
        redBoost = 1.0f,
        yellowBoost = 1.0f,
        grainAmount = GrDPositiveTone.GRAIN_AMOUNT,
        grainCoarse = false,
        dustCount = 0,
        scratchCount = 0,
        lightLeakChance = 0f,
        vignetteShape = VignetteShape.SOFT_ROUND,
        vignetteStrength = GrDPositiveTone.VIGNETTE_STRENGTH,
        specialEdge = SpecialEdgeStyle.NONE,
        grPositiveFilm = true
    )

    /**
     * Ricoh GR High-Contrast B&W (HC-BW): punchy street monochrome with deep crushed blacks,
     * crisp bright highlights, and gritty organic grain.
     */
    fun grDHighContrastBw(): FilmStockProfile = FilmStockProfile(
        presetId = FilmPresetId.GR_D_HCBW,
        isMonochrome = true,
        contrast = 1.56f,
        saturation = 0f,
        shadowLift = 0.0f,
        highlightRolloff = -0.08f,
        warmth = 0f,
        grainAmount = 0.30f,
        grainCoarse = true,
        dustCount = 4,
        scratchCount = 0,
        lightLeakChance = 0f,
        vignetteShape = VignetteShape.STRONG_ROUND,
        vignetteStrength = 0.34f,
        specialEdge = SpecialEdgeStyle.NONE,
        grHighContrastBw = true
    )

    /**
     * Sun 400 (CN 400) — Classic 35mm warm daylight color negative running on Wide 17's
     * shared Base Optical Pipeline (high contrast S-curve, heavy wide vignette, dynamic light leaks,
     * analog grain, lateral CA, micro motion blur, and optical edge softness).
     */
    fun sun400(): FilmStockProfile = FilmStockProfile(
        presetId = FilmPresetId.XPRO_SLIDE_VIBRANT,
        contrast = Wide17OpticalTone.BASE_CONTRAST * Wide17OpticalTone.SUN400_CONTRAST_MUL,
        saturation = Wide17OpticalTone.SUN400_SATURATION,
        shadowLift = Wide17OpticalTone.BLACK_LIFT,
        highlightRolloff = 0.14f,
        warmth = 0.05f,
        tintMagentaGreen = -0.02f,
        shadowTintColor = rgbInt(14, 24, 34),
        shadowTintStrength = 0.18f,
        highlightTintColor = rgbInt(255, 232, 192),
        highlightTintStrength = 0.18f,
        redBoost = 1.03f,
        yellowBoost = 1.04f,
        grainAmount = Wide17OpticalTone.GRAIN_AMOUNT,
        grainCoarse = false,
        dustCount = 0,
        scratchCount = 0,
        lightLeakChance = 0f,
        vignetteShape = VignetteShape.STRONG_ROUND,
        vignetteStrength = Wide17OpticalTone.VIGNETTE_STRENGTH,
        specialEdge = SpecialEdgeStyle.NONE,
        halationBloom = 0f,
        sun400DaylightNegative = true,
        edgeSoftnessAmount = 0.30f,
        wide17OpticalPipeline = true
    )
}

object FilmRollCatalog {
    val wide17Rolls: List<FilmRollSpec> = listOf(
        FilmRollSpec(
            id = "xpro_slide",
            name = "X-Pro Slide",
            shortLabel = "X-PRO",
            profile = FilmStockProfiles.get(FilmPresetId.XPRO_SLIDE_VIBRANT)
        ),
        FilmRollSpec(
            id = "sun_400",
            name = "Sun 400",
            shortLabel = "SUN 400",
            profile = FilmStockProfiles.sun400()
        )
    )

    val grDRolls: List<FilmRollSpec> = listOf(
        FilmRollSpec(
            id = "pos",
            name = "Positive Film",
            shortLabel = "POS",
            profile = FilmStockProfiles.grDPositive()
        ),
        FilmRollSpec(
            id = "hcbw",
            name = "High-Contrast B&W",
            shortLabel = "HC-BW",
            profile = FilmStockProfiles.grDHighContrastBw()
        )
    )

    private val rollsByCameraId: Map<String, List<FilmRollSpec>> = mapOf(
        "wide-17" to wide17Rolls,
        "gr-d" to grDRolls
    )

    @Volatile
    private var customProfilesById: Map<String, FilmStockProfile> = emptyMap()

    fun updateCustomProfiles(profiles: Map<String, FilmStockProfile>) {
        customProfilesById = profiles
    }

    fun rollsForCamera(cameraId: String): List<FilmRollSpec> =
        rollsByCameraId[cameraId].orEmpty()

    fun resolveRoll(cameraId: String, rollId: String): FilmRollSpec? {
        val rolls = rollsByCameraId[cameraId] ?: return null
        return rolls.firstOrNull { it.id == rollId } ?: rolls.firstOrNull()
    }

    fun resolveProfile(spec: CameraSpec, rollId: String): FilmStockProfile {
        customProfilesById[spec.id]?.let { return it }
        return resolveRoll(spec.id, rollId)?.profile ?: FilmStockProfiles.get(spec.filterPreset)
    }
}
