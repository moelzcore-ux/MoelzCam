package com.example.model

import androidx.compose.ui.graphics.Color

enum class ColorFlashGel(val label: String, val color: Color?) {
    NONE("OFF", null),
    AMBER("AMB", Color(0xFFFF9800)),
    CYAN("CYN", Color(0xFF00BCD4)),
    MAGENTA("MAG", Color(0xFFE91E63)),
    EMERALD("GRN", Color(0xFF4CAF50))
}

enum class InsALensAttachment(val label: String) {
    WIDE("WIDE"),
    FISHEYE("FISH"),
    CLOSEUP("MACRO")
}

data class CameraControlState(
    val cameraId: String,
    val selectedRatioIndex: Int = 0,
    val evStep: Float = 0.0f, // -2.0f to +2.0f
    val flashEnabled: Boolean = false,
    val mxDoubleExposure: Boolean = false,
    val portraitMode: Boolean = false,
    val quadStitchMode: Boolean = false,
    val rearStreetMode: Boolean = false,
    val is52mmLens: Boolean = false, // 135 M6: false=28mm, true=52mm
    val isSelfieFrontCamera: Boolean = false,
    val isLcdViewfinder: Boolean = true, // 135 TC: optical vs LCD
    val zoomFactor: Float = 1.0f, // 1.0f..2.5f
    val panoramaEnabled: Boolean = false,
    val captionIndex: Int = 0, // 0=none, 1..5 captions
    val autodateEnabled: Boolean = true,
    val colorFlashGel: ColorFlashGel = ColorFlashGel.NONE,
    val insALens: InsALensAttachment = InsALensAttachment.WIDE,
    val waistFinderOpen: Boolean = false,
    val filmAdvanceCount: Int = 0,
    val swirlyBokehEnabled: Boolean = false,
    val super8Fps: Int = 18, // 18 or 24 fps for VID 8
    val filmRollId: String = "xpro_slide",
    val isFrameEnabled: Boolean = true, // Camera 67: flat 6x7 scan border ON/OFF
    val grSatLevel: Int = 0, // GR D live tuning: -5..+5 (default 0)
    val grConLevel: Int = 0, // GR D live tuning: -5..+5 (default 0)
    val grShdLevel: Int = 0  // GR D live tuning: -5..+5 (default 0)
) {
    companion object {
        val ZOOM_CAPTIONS = listOf("", "HELLO", "MEMORIES", "TOKYO", "LOVE", "VACATION")
    }
}
