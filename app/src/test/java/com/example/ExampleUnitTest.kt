package com.example

import com.example.film.FilmStockProfiles
import com.example.film.SpecialEdgeStyle
import com.example.model.AspectRatioOption
import com.example.model.CameraCatalog
import com.example.model.CameraCategory
import com.example.model.FilmPresetId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun catalogHas19CamerasIncludingGrDAndNoProhibitedTerms() {
        val cameras = CameraCatalog.cameras
        assertEquals(19, cameras.size)
        assertEquals("wide-17", cameras.first().id)
        assertEquals("gr-d", cameras.last().id)
        assertFalse(cameras.any { it.id in setOf("2-35", "watch", "moon") })

        val bannedFull = listOf("lunar rabbits", "store", "$1.99")
        cameras.forEach { cam ->
            val combined = "${cam.id} ${cam.name} ${cam.inspiration} ${cam.description}".lowercase()
            bannedFull.forEach { word ->
                assertFalse("Prohibited term '$word' in ${cam.name}", combined.contains(word))
            }
            assertFalse("Standalone 'PRO' in ${cam.name}", Regex("\\bpro\\b").containsMatchIn(cam.name.lowercase()))
            assertFalse("Standalone 'GET' in ${cam.name}", Regex("\\bget\\b").containsMatchIn(cam.name.lowercase()))
        }
    }

    @Test
    fun all18FilmProfilesAreConfiguredWithExpectedCharacteristics() {
        FilmPresetId.entries.forEach { preset ->
            val profile = FilmStockProfiles.get(preset)
            assertEquals(preset, profile.presetId)
            assertTrue("Grain must be positive for $preset", profile.grainAmount > 0f)
        }

        val wetPlate = FilmStockProfiles.get(FilmPresetId.WET_PLATE_BW)
        assertTrue(wetPlate.isMonochrome)
        assertTrue(wetPlate.orthoSkinBw)
        assertEquals(SpecialEdgeStyle.WET_PLATE_TORN, wetPlate.specialEdge)

        val wide17 = CameraCatalog.byId("wide-17")
        assertEquals(
            listOf(AspectRatioOption.RATIO_3_2, AspectRatioOption.RATIO_1_1, AspectRatioOption.RATIO_1_2),
            wide17.ratios
        )

        val vid8 = CameraCatalog.byId("vid-8")
        assertTrue(vid8.isVideoCamera)
        assertTrue(CameraCategory.VIDEO in vid8.categories)
        assertTrue(vid8.description.contains("15s"))
        assertEquals(listOf(AspectRatioOption.RATIO_16_9), vid8.ratios)
        assertEquals(18, com.example.model.CameraControlState("vid-8").super8Fps)
        assertEquals(1280, com.example.film.Super8Mp4Encoder.OUTPUT_WIDTH)
        assertEquals(720, com.example.film.Super8Mp4Encoder.OUTPUT_HEIGHT)

        val swirly2 = CameraCatalog.byId("swirly-2")
        assertTrue(swirly2.supportsSwirlyLightbox)

        val m7 = CameraCatalog.byId("120-m7")
        val m7Profile = FilmStockProfiles.get(m7.filterPreset)
        assertTrue(m7Profile.cinemaVision500T)
        assertTrue(m7Profile.halationBloom > 0f)
        assertTrue(m7Profile.shadowTintStrength > 0.3f)
        assertEquals(listOf(AspectRatioOption.RATIO_6_7, AspectRatioOption.RATIO_7_6), m7.ratios)
        assertTrue(com.example.model.CameraControlType.SWIRLY_BOKEH_TOGGLE in m7.controls)

        assertEquals(640, com.example.film.Super8Mp4Encoder.alignDimension16(640))
        assertEquals(480, com.example.film.Super8Mp4Encoder.alignDimension16(480))
        assertEquals(368, com.example.film.Super8Mp4Encoder.alignDimension16(360))

        assertEquals(CameraCategory.ALL, CameraCategory.entries[0])
        assertEquals(CameraCategory.FAVORITES, CameraCategory.entries[1])
        assertEquals("Favorites", CameraCategory.FAVORITES.label)

        val wide17Rolls = com.example.film.FilmRollCatalog.rollsForCamera("wide-17")
        assertEquals(2, wide17Rolls.size)
        assertEquals("xpro_slide", wide17Rolls[0].id)
        assertEquals("X-PRO", wide17Rolls[0].shortLabel)
        assertEquals("sun_400", wide17Rolls[1].id)
        assertEquals("SUN 400", wide17Rolls[1].shortLabel)
        assertTrue(wide17Rolls[1].profile.sun400DaylightNegative)
        assertTrue(wide17Rolls[1].profile.edgeSoftnessAmount > 0f)
        assertEquals("xpro_slide", com.example.model.CameraControlState("wide-17").filmRollId)
    }

    @Test
    fun super8EncoderDetectsCloudEmulatorsAndExtractsAnnexBCsd() {
        assertTrue(
            com.example.film.Super8Mp4Encoder.isEmulatorBuildProperties(
                fingerprint = "Android/aosp_cf_x86_64_phone/vsoc_x86_64:15/AP3A/123:userdebug/dev-keys",
                hardware = "cutf_cvm",
                board = "cutf",
                device = "vsoc_x86_64",
                model = "Cuttlefish x86_64 phone",
                product = "aosp_cf_x86_64_phone"
            )
        )
        assertFalse(
            com.example.film.Super8Mp4Encoder.isEmulatorBuildProperties(
                fingerprint = "google/husky/husky:15/AP3A/123:user/release-keys",
                hardware = "husky",
                board = "husky",
                device = "husky",
                model = "Pixel 8 Pro",
                product = "husky"
            )
        )

        val annexB = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E,
            0x00, 0x00, 0x00, 0x01, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte()
        )
        val (sps, pps) = com.example.film.Super8Mp4Encoder.parseAnnexBCsdBuffers(annexB)
        assertTrue(sps != null && sps.size == 8 && (sps[4].toInt() and 0x1F) == 7)
        assertTrue(pps != null && pps.size == 8 && (pps[4].toInt() and 0x1F) == 8)

        val (origin0, pts0) = com.example.film.Super8Mp4Encoder.normalizeMuxerPtsUs(
            rawPtsUs = 55_555L,
            firstPtsUs = -1L,
            lastWrittenPtsUs = -1L
        )
        assertEquals(55_555L, origin0)
        assertEquals(0L, pts0)
        val (_, pts1) = com.example.film.Super8Mp4Encoder.normalizeMuxerPtsUs(
            rawPtsUs = 111_110L,
            firstPtsUs = origin0,
            lastWrittenPtsUs = pts0
        )
        assertEquals(55_555L, pts1)
        val (_, ptsDup) = com.example.film.Super8Mp4Encoder.normalizeMuxerPtsUs(
            rawPtsUs = 111_110L,
            firstPtsUs = origin0,
            lastWrittenPtsUs = pts1
        )
        assertEquals(55_556L, ptsDup)

        assertEquals(
            android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME,
            com.example.film.Super8Mp4Encoder.toMuxerSampleFlags(
                android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME or
                    android.media.MediaCodec.BUFFER_FLAG_PARTIAL_FRAME or
                    android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM
            )
        )
        assertEquals(
            0,
            com.example.film.Super8Mp4Encoder.toMuxerSampleFlags(
                android.media.MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
            )
        )
    }

    @Test
    fun grDProfilesAndCustomCameraJsonWorkCorrectly() {
        val grD = CameraCatalog.byId("gr-d")
        assertEquals("GR D", grD.name)
        assertEquals("28mm Street Compact", grD.formatLabel)
        assertEquals(
            listOf(
                AspectRatioOption.RATIO_3_2,
                AspectRatioOption.RATIO_4_3,
                AspectRatioOption.RATIO_4_5,
                AspectRatioOption.RATIO_1_1,
                AspectRatioOption.RATIO_16_9
            ),
            grD.ratios
        )
        assertEquals(4f / 5f, AspectRatioOption.RATIO_4_5.ratio, 0.0001f)

        val grRolls = com.example.film.FilmRollCatalog.rollsForCamera("gr-d")
        assertEquals(2, grRolls.size)
        assertEquals("pos", grRolls[0].id)
        assertEquals("POS", grRolls[0].shortLabel)
        assertTrue(grRolls[0].profile.grPositiveFilm)
        assertFalse(grRolls[0].profile.isMonochrome)
        assertEquals("hcbw", grRolls[1].id)
        assertEquals("HC-BW", grRolls[1].shortLabel)
        assertTrue(grRolls[1].profile.grHighContrastBw)
        assertTrue(grRolls[1].profile.isMonochrome)

        val custom = com.example.model.CustomCameraProfile(
            name = "MY GR",
            subtitle = "Street 400",
            defaultMode = com.example.model.CustomCameraMode.BOTH,
            defaultRatio = AspectRatioOption.RATIO_1_1,
            isMonochrome = true,
            contrast = 0.6f,
            saturation = -0.2f,
            warmth = 0.3f,
            tint = -0.1f,
            shadowLift = 0.08f,
            highlightRolloff = 0.4f,
            grain = 0.7f,
            vignette = 0.5f
        )
        val clamped = custom.copy(name = "  ", contrast = 5f, shadowLift = 0.9f, grain = -1f).normalized()
        assertEquals("MY CAM", clamped.name)
        assertEquals(1f, clamped.contrast, 0.001f)
        assertEquals(0.2f, clamped.shadowLift, 0.001f)
        assertEquals(0f, clamped.grain, 0.001f)
        assertTrue(com.example.model.CustomCameraProfile.isCustomCameraId(custom.id))

        val spec = custom.toCameraSpec()
        assertEquals("MY GR", spec.name)
        assertEquals(AspectRatioOption.RATIO_1_1, spec.ratios.first())
        assertTrue(CameraCategory.VIDEO in spec.categories)
        val film = custom.toFilmStockProfile()
        assertTrue(film.isMonochrome)
        assertEquals(0f, film.saturation, 0.001f)
        assertTrue(film.grainCoarse)

        assertEquals(1280 to 720, com.example.film.StandardMp4Encoder.resolveOutputSize(AspectRatioOption.RATIO_16_9))
        assertEquals(1088 to 720, com.example.film.StandardMp4Encoder.resolveOutputSize(AspectRatioOption.RATIO_3_2))
        assertEquals(960 to 720, com.example.film.StandardMp4Encoder.resolveOutputSize(AspectRatioOption.RATIO_4_3))
        assertEquals(768 to 960, com.example.film.StandardMp4Encoder.resolveOutputSize(AspectRatioOption.RATIO_4_5))
        assertEquals(720 to 720, com.example.film.StandardMp4Encoder.resolveOutputSize(AspectRatioOption.RATIO_1_1))
        val (origin, pts0) = com.example.film.StandardMp4Encoder.normalizeMuxerPtsUs(100_000L, -1L, -1L)
        assertEquals(0L, pts0)
        assertEquals(50_000L, com.example.film.StandardMp4Encoder.normalizeMuxerPtsUs(150_000L, origin, pts0).second)
    }

    @Test
    fun insAPolaroidScanCalibrationMatchesReferenceSpecs() {
        val profile = FilmStockProfiles.get(FilmPresetId.INSTANT_LOMO_POP)
        assertTrue(profile.insAPolaroidScan)
        assertEquals(SpecialEdgeStyle.INSTANT_POLAROID_FRAME, profile.specialEdge)
        assertEquals(0f, profile.halationBloom, 0.0001f)
        assertEquals(0f, profile.lightLeakChance, 0.0001f)
        assertFalse(profile.grainCoarse)

        assertTrue(com.example.film.InsAPolaroidTone.CONTRAST in 0.84f..0.90f)
        assertTrue(com.example.film.InsAPolaroidTone.BLACK_LIFT in 0.06f..0.09f)
        assertTrue(com.example.film.InsAPolaroidTone.WHITE_POINT in 0.93f..0.96f)
        assertTrue(com.example.film.InsAPolaroidTone.GLOBAL_SATURATION in 0.78f..0.85f)
        assertTrue(com.example.film.InsAPolaroidTone.SOFTNESS_BLEND in 0.25f..0.35f)
        assertTrue(com.example.film.InsAPolaroidTone.SKIN_SAT_BOOST >= 1.10f)
        assertTrue(com.example.film.InsAPolaroidTone.AGSL_SHADER.contains("half4 main"))
        assertFalse(com.example.film.InsAPolaroidTone.AGSL_SHADER.contains("pow("))
        assertTrue(com.example.film.InsAPolaroidTone.FRAME_BOTTOM_RATIO > com.example.film.InsAPolaroidTone.FRAME_TOP_RATIO)
    }

    @Test
    fun grDPositiveSoftAiryPastelGreenCalibrationMatchesSpecs() {
        val pos = FilmStockProfiles.grDPositive()
        assertTrue(pos.grPositiveFilm)
        assertFalse(pos.isMonochrome)
        assertEquals(0, pos.dustCount)
        assertEquals(0, pos.scratchCount)
        assertTrue(com.example.film.GrDPositiveTone.BLACK_LIFT in 0.006f..0.012f)
        assertTrue(com.example.film.GrDPositiveTone.CONTRAST in 1.08f..1.12f)
        assertEquals(0.98f, com.example.film.GrDPositiveTone.GAMMA_MIDTONE_LIFT, 0.0001f)
        assertEquals(0.72f, com.example.film.GrDPositiveTone.SHOULDER_START, 0.0001f)
        assertEquals(0.030f, com.example.film.GrDPositiveTone.HIGHLIGHT_POP, 0.0001f)
        assertTrue(com.example.film.GrDPositiveTone.WHITE_POINT in 0.97f..1.00f)
        assertEquals(1.00f, com.example.film.GrDPositiveTone.GLOBAL_SATURATION, 0.0001f)
        assertEquals(0.24f, com.example.film.GrDPositiveTone.RED_SAT_BOOST, 0.0001f)
        assertEquals(0.035f, com.example.film.GrDPositiveTone.RED_R_ADD, 0.0001f)
        assertEquals(0.018f, com.example.film.GrDPositiveTone.RED_G_SUB, 0.0001f)
        assertEquals(0.18f, com.example.film.GrDPositiveTone.ORANGE_SAT_BOOST, 0.0001f)
        assertEquals(0.024f, com.example.film.GrDPositiveTone.ORANGE_R_ADD, 0.0001f)
        assertEquals(0.008f, com.example.film.GrDPositiveTone.ORANGE_G_ADD, 0.0001f)
        assertEquals(0.014f, com.example.film.GrDPositiveTone.ORANGE_B_SUB, 0.0001f)
        assertEquals(0.14f, com.example.film.GrDPositiveTone.YELLOW_SAT_BOOST, 0.0001f)
        assertEquals(0.018f, com.example.film.GrDPositiveTone.YELLOW_R_ADD, 0.0001f)
        assertEquals(0.012f, com.example.film.GrDPositiveTone.YELLOW_G_ADD, 0.0001f)
        assertEquals(0.016f, com.example.film.GrDPositiveTone.YELLOW_B_SUB, 0.0001f)
        assertEquals(0.94f, com.example.film.GrDPositiveTone.GREEN_RED_MUL, 0.0001f)
        assertEquals(0.14f, com.example.film.GrDPositiveTone.GREEN_BLUE_ADD_FACTOR, 0.0001f)
        assertTrue(com.example.film.GrDPositiveTone.GREEN_HUE_SHIFT_DEG in 8f..12f)
        assertTrue(com.example.film.GrDPositiveTone.GREEN_SAT_REDUCTION in 0.20f..0.28f)
        assertTrue(com.example.film.GrDPositiveTone.YELLOW_SAT_REDUCTION in 0.20f..0.28f)
        assertEquals(0.03f, com.example.film.GrDPositiveTone.GREEN_LUMA_BOOST, 0.0001f)
        assertEquals(0.21f, com.example.film.GrDPositiveTone.SKY_SAT_REDUCTION, 0.0001f)
        assertTrue(com.example.film.GrDPositiveTone.BLUR_RADIUS_PX in 0.7f..1.0f)
        assertTrue(com.example.film.GrDPositiveTone.BLUR_MIX in 0.28f..0.40f)
        assertEquals(0.72f, com.example.film.GrDPositiveTone.BLOOM_THRESHOLD, 0.0001f)
        assertTrue(com.example.film.GrDPositiveTone.HIGHLIGHT_DIFFUSION_BLEND in 0.05f..0.10f)
        assertTrue(com.example.film.GrDPositiveTone.GRAIN_AMOUNT in 0.008f..0.012f)
        assertTrue(com.example.film.GrDPositiveTone.AGSL_SHADER.contains("half4 main"))
        assertFalse(com.example.film.GrDPositiveTone.AGSL_SHADER.contains("pow("))

        val hcbw = FilmStockProfiles.grDHighContrastBw()
        assertTrue(hcbw.isMonochrome)
        assertTrue(hcbw.grHighContrastBw)
        assertFalse(hcbw.grPositiveFilm)
        assertEquals(0f, hcbw.shadowLift, 0.0001f)
        assertTrue(hcbw.contrast > 1.4f)
    }

    @Test
    fun camera67Portra400DaylightCalibrationMatchesSpecs() {
        val profile = FilmStockProfiles.get(FilmPresetId.MEDIUM_FORMAT_CLEAN)
        assertTrue(profile.portra400PastelDaylight)
        assertFalse(profile.isMonochrome)
        assertEquals(SpecialEdgeStyle.PORTRA_67_SCAN_BORDER, profile.specialEdge)
        assertEquals(0, profile.dustCount)
        assertEquals(0, profile.scratchCount)
        assertEquals(0f, profile.lightLeakChance, 0.0001f)
        assertEquals(0f, profile.halationBloom, 0.0001f)

        assertTrue(com.example.film.Portra67Tone.CONTRAST in 0.96f..1.04f)
        assertTrue(com.example.film.Portra67Tone.BLACK_LIFT in 0.028f..0.042f)
        assertEquals(0.94f, com.example.film.Portra67Tone.GAMMA_MIDTONE_LIFT, 0.0001f)
        assertEquals(0.70f, com.example.film.Portra67Tone.SHOULDER_START, 0.0001f)
        assertTrue(com.example.film.Portra67Tone.WHITE_POINT in 0.96f..0.99f)
        assertTrue(com.example.film.Portra67Tone.RED_ORANGE_SAT_BOOST in 0.12f..0.20f)
        assertTrue(com.example.film.Portra67Tone.SKY_SAT_REDUCTION in 0.20f..0.28f)
        assertEquals(0.26f, com.example.film.Portra67Tone.GREEN_SAT_REDUCTION, 0.0001f)
        assertTrue(com.example.film.Portra67Tone.GRAIN_AMOUNT in 0.018f..0.026f)
        assertTrue(com.example.film.Portra67Tone.VIGNETTE_STRENGTH in 0.05f..0.10f)
        assertTrue(com.example.film.Portra67Tone.INNER_BORDER_RATIO in 0.012f..0.018f)
        assertEquals(0.020f, com.example.film.Portra67Tone.OUTER_MARGIN_RATIO, 0.0001f)
        assertTrue(com.example.film.Portra67Tone.AGSL_SHADER.contains("half4 main"))
        assertFalse(com.example.film.Portra67Tone.AGSL_SHADER.contains("pow("))
        assertTrue(com.example.model.CameraControlState("67").isFrameEnabled)
    }

    @Test
    fun camera120M7Vision3500TCalibrationMatchesSpecs() {
        val profile = FilmStockProfiles.get(FilmPresetId.MEDIUM_FORMAT_SOFT)
        assertTrue(profile.cinemaVision500T)
        assertFalse(profile.isMonochrome)
        assertEquals(0, profile.dustCount)
        assertEquals(0, profile.scratchCount)
        assertEquals(0f, profile.lightLeakChance, 0.0001f)
        assertTrue(profile.shadowTintStrength > 0.3f)
        assertTrue(profile.halationBloom in 0.24f..0.30f)

        assertTrue(com.example.film.Vision500TTone.BLUR_RADIUS_PX in 1.8f..2.4f)
        assertTrue(com.example.film.Vision500TTone.BLUR_MIX in 0.60f..0.70f)
        assertEquals(0.55f, com.example.film.Vision500TTone.HALATION_THRESHOLD_LOW, 0.0001f)
        assertEquals(0.90f, com.example.film.Vision500TTone.HALATION_THRESHOLD_HIGH, 0.0001f)
        assertTrue(com.example.film.Vision500TTone.HALATION_INTENSITY in 0.24f..0.30f)
        assertEquals(0.08f, com.example.film.Vision500TTone.SHADOW_FALLOFF_LOW, 0.0001f)
        assertEquals(0.58f, com.example.film.Vision500TTone.SHADOW_FALLOFF_HIGH, 0.0001f)
        assertEquals(-0.045f, com.example.film.Vision500TTone.SHADOW_RED_SHIFT, 0.0001f)
        assertEquals(0.032f, com.example.film.Vision500TTone.SHADOW_GREEN_SHIFT, 0.0001f)
        assertEquals(0.058f, com.example.film.Vision500TTone.SHADOW_BLUE_SHIFT, 0.0001f)
        assertTrue(com.example.film.Vision500TTone.BLACK_LIFT in 0.045f..0.06f)
        assertTrue(com.example.film.Vision500TTone.GRAIN_AMOUNT in 0.06f..0.08f)
        assertTrue(com.example.film.Vision500TTone.AGSL_SHADER.contains("half4 main"))
        assertFalse(com.example.film.Vision500TTone.AGSL_SHADER.contains("pow("))
    }

    @Test
    fun happinessVintagePrintCalibrationMatchesSpecs() {
        val cam = CameraCatalog.byId("happiness")
        assertEquals(listOf(AspectRatioOption.RATIO_1_1), cam.ratios)
        val profile = FilmStockProfiles.get(cam.filterPreset)
        assertEquals(FilmPresetId.IRON_OLD_TONE, profile.presetId)
        assertTrue(profile.happinessVintagePrint)
        assertFalse(profile.isMonochrome)
        assertEquals(SpecialEdgeStyle.HAPPINESS_REBATE_BORDER, profile.specialEdge)
        assertFalse(profile.grainCoarse)
        assertEquals(0, profile.dustCount)
        assertEquals(0, profile.scratchCount)
        assertEquals(0f, profile.lightLeakChance, 0.0001f)

        assertTrue(com.example.film.HappinessVintageTone.CONTRAST in 0.80f..0.83f)
        assertEquals(0.105f, com.example.film.HappinessVintageTone.BLACK_LIFT_R, 0.0001f)
        assertEquals(0.082f, com.example.film.HappinessVintageTone.BLACK_LIFT_G, 0.0001f)
        assertEquals(0.102f, com.example.film.HappinessVintageTone.BLACK_LIFT_B, 0.0001f)
        assertEquals(0.86f, com.example.film.HappinessVintageTone.BLACK_LIFT_MIX, 0.0001f)
        assertEquals(0.89f, com.example.film.HappinessVintageTone.WHITE_POINT, 0.0001f)
        assertEquals(0.76f, com.example.film.HappinessVintageTone.GLOBAL_SATURATION, 0.0001f)
        assertEquals(0.024f, com.example.film.HappinessVintageTone.MID_HIGH_MAGENTA_R, 0.0001f)
        assertEquals(-0.016f, com.example.film.HappinessVintageTone.MID_HIGH_MAGENTA_G, 0.0001f)
        assertEquals(0.022f, com.example.film.HappinessVintageTone.MID_HIGH_MAGENTA_B, 0.0001f)
        assertEquals(0.0018f, com.example.film.HappinessVintageTone.OPTICAL_BLUR_RADIUS_RATIO, 0.00001f)
        assertEquals(0.65f, com.example.film.HappinessVintageTone.OPTICAL_BLUR_MIX, 0.0001f)
        assertEquals(0.0014f, com.example.film.HappinessVintageTone.DIR_BLUR_UV_X, 0.00001f)
        assertEquals(0.0008f, com.example.film.HappinessVintageTone.DIR_BLUR_UV_Y, 0.00001f)
        assertTrue(com.example.film.HappinessVintageTone.DIR_BLUR_MIX in 0.25f..0.30f)
        assertEquals(0.0035f, com.example.film.HappinessVintageTone.CA_STRENGTH, 0.00001f)
        assertTrue(com.example.film.HappinessVintageTone.GRAIN_AMOUNT in 0.075f..0.095f)
        assertTrue(com.example.film.HappinessVintageTone.BORDER_RATIO_X in 0.022f..0.028f)
        assertTrue(com.example.film.HappinessVintageTone.AGSL_SHADER.contains("half4 main"))
        assertFalse(com.example.film.HappinessVintageTone.AGSL_SHADER.contains("pow("))
    }

    @Test
    fun fr2DisposableIso800CalibrationMatchesSpecs() {
        val cam = CameraCatalog.byId("fr2")
        assertEquals("Funsaver", cam.name)
        assertEquals("Disposable 35mm", cam.formatLabel)
        assertEquals(listOf(AspectRatioOption.RATIO_3_2), cam.ratios)
        assertFalse(com.example.model.CameraControlState("fr2").flashEnabled)

        val profile = FilmStockProfiles.get(cam.filterPreset)
        assertEquals(FilmPresetId.FR2_DISPOSABLE_FLASH, profile.presetId)
        assertTrue(profile.fr2DisposableIso800)
        assertEquals(SpecialEdgeStyle.NONE, profile.specialEdge)
        assertFalse(profile.grainCoarse)
        assertEquals(0, profile.dustCount)
        assertEquals(0, profile.scratchCount)
        assertEquals(0f, profile.lightLeakChance, 0.0001f)

        assertTrue(com.example.film.Fr2DisposableTone.GLOBAL_BLUR_RADIUS_PX in 1.40f..1.80f)
        assertTrue(com.example.film.Fr2DisposableTone.GLOBAL_BLUR_MIX in 0.70f..0.82f)
        assertEquals(0.42f, com.example.film.Fr2DisposableTone.EDGE_SOFTNESS_START, 0.0001f)
        assertTrue(com.example.film.Fr2DisposableTone.OPTICAL_DOWNSCALE_FACTOR in 0.40f..0.52f)
        assertEquals(0.56f, com.example.film.Fr2DisposableTone.BLOOM_THRESHOLD_LOW, 0.0001f)
        assertEquals(0.90f, com.example.film.Fr2DisposableTone.BLOOM_THRESHOLD_HIGH, 0.0001f)
        assertTrue(com.example.film.Fr2DisposableTone.BLOOM_INTENSITY in 0.20f..0.28f)
        assertTrue(com.example.film.Fr2DisposableTone.CONTRAST in 0.92f..0.98f)
        assertTrue(com.example.film.Fr2DisposableTone.BLACK_LIFT in 0.048f..0.062f)
        assertEquals(0.945f, com.example.film.Fr2DisposableTone.WHITE_POINT, 0.0001f)
        assertTrue(com.example.film.Fr2DisposableTone.GLOBAL_SATURATION in 0.92f..1.00f)
        assertEquals(-14.0f, com.example.film.Fr2DisposableTone.SKY_CYAN_HUE_SHIFT_DEG, 0.0001f)
        assertEquals(0.022f, com.example.film.Fr2DisposableTone.RED_WARM_R_ADD, 0.0001f)
        assertEquals(0.018f, com.example.film.Fr2DisposableTone.RED_WARM_B_SUB, 0.0001f)
        assertEquals(-0.022f, com.example.film.Fr2DisposableTone.SHADOW_COOL_R, 0.0001f)
        assertEquals(0.010f, com.example.film.Fr2DisposableTone.SHADOW_COOL_G, 0.0001f)
        assertEquals(0.026f, com.example.film.Fr2DisposableTone.SHADOW_COOL_B, 0.0001f)
        assertEquals(0.48f, com.example.film.Fr2DisposableTone.SHADOW_MASK_HIGH, 0.0001f)
        assertEquals(0.024f, com.example.film.Fr2DisposableTone.HIGHLIGHT_WARM_R, 0.0001f)
        assertEquals(-0.020f, com.example.film.Fr2DisposableTone.HIGHLIGHT_WARM_B, 0.0001f)
        assertEquals(0.62f, com.example.film.Fr2DisposableTone.HIGHLIGHT_ROLLOFF_START, 0.0001f)
        assertEquals(0.68f, com.example.film.Fr2DisposableTone.FLASH_HIGHLIGHT_START, 0.0001f)
        assertTrue(com.example.film.Fr2DisposableTone.VIGNETTE_NORMAL in 0.24f..0.30f)
        assertTrue(com.example.film.Fr2DisposableTone.VIGNETTE_FLASH in 0.34f..0.40f)
        assertEquals(0.08f, com.example.film.Fr2DisposableTone.FLASH_CENTER_LIFT, 0.0001f)
        assertEquals(0.0028f, com.example.film.Fr2DisposableTone.CA_STRENGTH, 0.00001f)
        assertTrue(com.example.film.Fr2DisposableTone.GRAIN_AMOUNT in 0.036f..0.046f)
        assertTrue(com.example.film.Fr2DisposableTone.AGSL_SHADER.contains("half4 main"))
        assertFalse(com.example.film.Fr2DisposableTone.AGSL_SHADER.contains("pow("))
    }

    @Test
    fun wide17OpticalPipelineAndFilmRollCalibrationMatchesSpecs() {
        val rolls = com.example.film.FilmRollCatalog.rollsForCamera("wide-17")
        assertEquals(2, rolls.size)

        val xpro = rolls[0].profile
        val sun400 = rolls[1].profile
        assertTrue(xpro.wide17OpticalPipeline)
        assertFalse(xpro.sun400DaylightNegative)
        assertTrue(sun400.wide17OpticalPipeline)
        assertTrue(sun400.sun400DaylightNegative)

        // Base optical pipeline shared by all Wide 17 rolls
        assertEquals(0, xpro.dustCount)
        assertEquals(0, sun400.dustCount)
        assertEquals(0, xpro.scratchCount)
        assertEquals(0, sun400.scratchCount)
        assertEquals(0f, xpro.lightLeakChance, 0.0001f)
        assertEquals(0f, sun400.lightLeakChance, 0.0001f)

        assertTrue(com.example.film.Wide17OpticalTone.BASE_CONTRAST in 1.24f..1.26f)
        assertTrue(com.example.film.Wide17OpticalTone.BLACK_LIFT in 0.012f..0.016f)
        assertEquals(0.36f, com.example.film.Wide17OpticalTone.VIGNETTE_INNER_RADIUS, 0.0001f)
        assertEquals(1.05f, com.example.film.Wide17OpticalTone.VIGNETTE_OUTER_RADIUS, 0.0001f)
        assertEquals(1.85f, com.example.film.Wide17OpticalTone.VIGNETTE_POWER, 0.0001f)
        assertEquals(0.65f, com.example.film.Wide17OpticalTone.VIGNETTE_STRENGTH, 0.0001f)
        assertTrue(com.example.film.Wide17OpticalTone.GRAIN_AMOUNT in 0.055f..0.065f)
        assertTrue(com.example.film.Wide17OpticalTone.MOTION_BLUR_MIN_RATIO in 0.0016f..0.0024f)
        assertTrue(com.example.film.Wide17OpticalTone.MOTION_BLUR_MAX_RATIO in 0.0016f..0.0024f)
        assertEquals(0.10f, com.example.film.Wide17OpticalTone.LEAK_INTENSITY_MIN, 0.0001f)
        assertEquals(0.22f, com.example.film.Wide17OpticalTone.LEAK_INTENSITY_MAX, 0.0001f)
        assertEquals(0.0028f, com.example.film.Wide17OpticalTone.CA_STRENGTH, 0.00001f)
        assertEquals(0.58f, com.example.film.Wide17OpticalTone.EDGE_SOFTNESS_START_RADIUS, 0.0001f)

        // SUN 400 color specs
        assertEquals(-0.010f, com.example.film.Wide17OpticalTone.SUN400_SHADOW_R, 0.0001f)
        assertEquals(-0.002f, com.example.film.Wide17OpticalTone.SUN400_SHADOW_G, 0.0001f)
        assertEquals(0.018f, com.example.film.Wide17OpticalTone.SUN400_SHADOW_B, 0.0001f)
        assertEquals(0.022f, com.example.film.Wide17OpticalTone.SUN400_MID_R, 0.0001f)
        assertEquals(0.010f, com.example.film.Wide17OpticalTone.SUN400_MID_G, 0.0001f)
        assertEquals(-0.016f, com.example.film.Wide17OpticalTone.SUN400_MID_B, 0.0001f)
        assertEquals(0.028f, com.example.film.Wide17OpticalTone.SUN400_HIGH_R, 0.0001f)
        assertEquals(0.012f, com.example.film.Wide17OpticalTone.SUN400_HIGH_G, 0.0001f)
        assertEquals(-0.020f, com.example.film.Wide17OpticalTone.SUN400_HIGH_B, 0.0001f)
        assertEquals(1.14f, com.example.film.Wide17OpticalTone.SUN400_SATURATION, 0.0001f)
        assertEquals(1.00f, com.example.film.Wide17OpticalTone.SUN400_CONTRAST_MUL, 0.0001f)

        // X-Pro Slide color specs
        assertEquals(-0.042f, com.example.film.Wide17OpticalTone.XPRO_SHADOW_R, 0.0001f)
        assertEquals(0.022f, com.example.film.Wide17OpticalTone.XPRO_SHADOW_G, 0.0001f)
        assertEquals(0.036f, com.example.film.Wide17OpticalTone.XPRO_SHADOW_B, 0.0001f)
        assertEquals(-0.010f, com.example.film.Wide17OpticalTone.XPRO_MID_R, 0.0001f)
        assertEquals(0.014f, com.example.film.Wide17OpticalTone.XPRO_MID_G, 0.0001f)
        assertEquals(0.012f, com.example.film.Wide17OpticalTone.XPRO_MID_B, 0.0001f)
        assertEquals(0.024f, com.example.film.Wide17OpticalTone.XPRO_HIGH_R, 0.0001f)
        assertEquals(0.028f, com.example.film.Wide17OpticalTone.XPRO_HIGH_G, 0.0001f)
        assertEquals(-0.038f, com.example.film.Wide17OpticalTone.XPRO_HIGH_B, 0.0001f)
        assertEquals(1.24f, com.example.film.Wide17OpticalTone.XPRO_SATURATION, 0.0001f)
        assertEquals(1.06f, com.example.film.Wide17OpticalTone.XPRO_CONTRAST_MUL, 0.0001f)

        assertTrue(com.example.film.Wide17OpticalTone.AGSL_SHADER.contains("half4 main"))
        assertFalse(com.example.film.Wide17OpticalTone.AGSL_SHADER.contains("pow("))
    }

    @Test
    fun grDHardwareBokehOnlyConfigMatchesSpecs() {
        val grD = CameraCatalog.byId("gr-d")
        assertTrue(com.example.model.CameraControlType.PORTRAIT_MODE in grD.controls)
        val defaultState = com.example.model.CameraControlState("gr-d")
        assertEquals(1.0f, defaultState.zoomFactor, 0.001f)
        val pos = FilmStockProfiles.grDPositive()
        assertTrue(pos.grPositiveFilm)
        val hcbw = FilmStockProfiles.grDHighContrastBw()
        assertTrue(hcbw.grHighContrastBw)
    }

    @Test
    fun grDLiveTuningDefaultsShadersAndFormulasMatchSpecs() {
        val defaultState = com.example.model.CameraControlState("gr-d")
        assertEquals(0, defaultState.grSatLevel)
        assertEquals(0, defaultState.grConLevel)
        assertEquals(0, defaultState.grShdLevel)

        assertEquals(0.08f, com.example.film.GrDPositiveTone.SAT_STEP_FACTOR, 0.0001f)
        assertEquals(0.045f, com.example.film.GrDPositiveTone.CON_STEP_FACTOR, 0.0001f)
        assertEquals(0.032f, com.example.film.GrDPositiveTone.SHD_STEP_FACTOR, 0.0001f)
        assertEquals(0.55f, com.example.film.GrDPositiveTone.SHD_MASK_END, 0.0001f)

        // Exact identity when CON=0 and SHD=0
        for (sample in listOf(0.0f, 0.15f, 0.5f, 0.85f, 1.0f)) {
            assertEquals(
                sample,
                com.example.film.GrDPositiveTone.applyRelativeShadowAndContrast(sample, 0, 0),
                0.00001f
            )
        }
        // Shadow lift raises dark tones strongly while leaving highlights nearly untouched
        val liftedDark = com.example.film.GrDPositiveTone.applyRelativeShadowAndContrast(0.15f, 0, 5)
        val liftedHighlight = com.example.film.GrDPositiveTone.applyRelativeShadowAndContrast(0.85f, 0, 5)
        assertTrue(liftedDark > 0.25f)
        assertEquals(0.85f, liftedHighlight, 0.0001f)

        // Contrast +5 pushes shadows down and highlights up relative to midpoint 0.5
        assertEquals(
            0.5f,
            com.example.film.GrDPositiveTone.applyRelativeShadowAndContrast(0.5f, 5, 0),
            0.0001f
        )
        assertTrue(com.example.film.GrDPositiveTone.applyRelativeShadowAndContrast(0.25f, 5, 0) < 0.25f)
        assertTrue(com.example.film.GrDPositiveTone.applyRelativeShadowAndContrast(0.75f, 5, 0) > 0.75f)

        // AGSL shaders stay Adreno-safe (zero pow()) and expose tuning uniforms
        val posShader = com.example.film.GrDPositiveTone.AGSL_SHADER
        assertTrue(posShader.contains("uniform float satLevel;"))
        assertTrue(posShader.contains("uniform float conLevel;"))
        assertTrue(posShader.contains("uniform float shdLevel;"))
        assertTrue(posShader.contains("half4 main"))
        assertFalse(posShader.contains("pow("))

        val hcbwShader = com.example.film.GrDPositiveTone.HCBW_AGSL_SHADER
        assertTrue(hcbwShader.contains("uniform float conLevel;"))
        assertTrue(hcbwShader.contains("uniform float shdLevel;"))
        assertTrue(hcbwShader.contains("half4 main"))
        assertFalse(hcbwShader.contains("pow("))
    }
}
