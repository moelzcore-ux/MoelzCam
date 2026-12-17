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
    fun catalogHasExactly18CamerasAndNoProhibitedTerms() {
        val cameras = CameraCatalog.cameras
        assertEquals(18, cameras.size)
        assertEquals("wide-17", cameras.first().id)
        assertEquals("vid-8", cameras.last().id)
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
}
