package com.example.model

enum class CameraCategory(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    MEDIUM_FORMAT("Medium Format"),
    THIRTY_FIVE_MM("35mm"),
    INSTANT("Instant"),
    SPECIAL("Special"),
    VIDEO("Video")
}

enum class FilmPresetId {
    XPRO_SLIDE_VIBRANT,
    MEDIUM_FORMAT_SOFT,
    MEDIUM_FORMAT_CLEAN,
    FUJIFILM_COOL_PRO,
    IRON_OLD_TONE,
    WET_PLATE_BW,
    EARLY_35MM_WARM,
    FUJIFILM_PRO_NATURAL,
    KODAK_SMOOTH_WARM,
    KODACHROME_64,
    NINETIES_POP_FLASH,
    KODAK_BW_HALF,
    BROWNIE_SOFT_DREAMY,
    INSTANT_LOMO_POP,
    LOMO_SUPERSAMPLER,
    SWIRLY_BOKEH_50MM,
    FR2_DISPOSABLE_FLASH,
    SUPER8_WARM_GRAIN,
    GR_D_POS,
    GR_D_HCBW
}

enum class CameraControlType {
    FORMAT_SWITCH,
    MX_DOUBLE_EXPOSURE,
    EV_DIAL,
    FILM_ADVANCE,
    PORTRAIT_MODE,
    QUAD_STITCH,
    WAIST_FINDER,
    LENS_DIAL,
    GROUND_GLASS_FOCUS,
    FLASH_TOGGLE,
    REAR_STREET_MODE,
    LENS_28_52,
    SELFIE_SWITCH,
    VIEWFINDER_ON_OFF,
    ZOOM_SLIDER,
    PANORAMA_SWITCH,
    CAPTION_SELECT,
    AUTODATE_TOGGLE,
    HALF_FRAME_AUTO,
    COLOR_FLASH_SELECT,
    MULTI_LENS_SELECT,
    BURST_NOW,
    PULL_RING_1234,
    LIGHTBOX_APERTURE,
    ZOOM_TW_VIDEO,
    VIDEO_RECORD,
    SWIRLY_BOKEH_TOGGLE
}

enum class AspectRatioOption(val label: String, val ratio: Float) {
    RATIO_3_2("3:2", 3f / 2f),
    RATIO_1_1("1:1", 1f),
    RATIO_1_2("1:2", 0.5f),
    RATIO_6_7("6:7", 6f / 7f),
    RATIO_7_6("7:6", 7f / 6f),
    RATIO_3_4("3:4", 3f / 4f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_4_5("4:5", 4f / 5f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_PANO("PANO", 2.8f),
    RATIO_INSTANT("INSTANT", 0.82f),
    RATIO_DIPTYCH("DIPTYCH", 0.72f),
    RATIO_STRIP_4("STRIP 4x", 0.42f)
}

data class CameraSpec(
    val id: String,
    val name: String,
    val inspiration: String,
    val formatLabel: String,
    val lensLabel: String,
    val filmLabel: String,
    val description: String,
    val categories: Set<CameraCategory>,
    val ratios: List<AspectRatioOption>,
    val controls: List<CameraControlType>,
    val filterPreset: FilmPresetId,
    val developDurationMs: Long = 6500L,
    val supportsSwirlyLightbox: Boolean = false,
    val isVideoCamera: Boolean = false
)
