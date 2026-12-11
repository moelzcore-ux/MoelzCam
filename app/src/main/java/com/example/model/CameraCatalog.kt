package com.example.model

/**
 * Curated catalog of 21 analog cameras matching PRD v1.1.
 * All cameras are unlocked out of the box.
 */
object CameraCatalog {
    val cameras: List<CameraSpec> = listOf(
        // 8A. Medium Format dan Rangefinder
        CameraSpec(
            id = "wide-17",
            name = "Wide 17",
            inspiration = "Inspired by LOMO LC-Wide",
            formatLabel = "35mm",
            lensLabel = "17mm Ultra-Wide",
            filmLabel = "X-Pro Slide",
            description = "17mm ultra-wide lens with Full Frame, Square, and Half Frame format switch plus MX double exposure in rich cross-processed slide colors.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM, CameraCategory.MEDIUM_FORMAT),
            ratios = listOf(AspectRatioOption.RATIO_3_2, AspectRatioOption.RATIO_1_1, AspectRatioOption.RATIO_1_2),
            controls = listOf(CameraControlType.FORMAT_SWITCH, CameraControlType.MX_DOUBLE_EXPOSURE, CameraControlType.FLASH_TOGGLE),
            filterPreset = FilmPresetId.XPRO_SLIDE_VIBRANT
        ),
        CameraSpec(
            id = "120-m7",
            name = "120 M7",
            inspiration = "Inspired by Mamiya 7 II",
            formatLabel = "Medium Format 6x7",
            lensLabel = "80mm f/4 Rangefinder",
            filmLabel = "Medium Format Natural",
            description = "Portable 6x7 medium format rangefinder with smooth highlight roll-off, fine detail, exposure dial (-2 to +2), and cocking advance lever.",
            categories = setOf(CameraCategory.MEDIUM_FORMAT),
            ratios = listOf(AspectRatioOption.RATIO_6_7),
            controls = listOf(CameraControlType.EV_DIAL, CameraControlType.FILM_ADVANCE),
            filterPreset = FilmPresetId.MEDIUM_FORMAT_SOFT
        ),
        CameraSpec(
            id = "67",
            name = "67",
            inspiration = "Classic 6x7 Medium Format",
            formatLabel = "Medium Format 6x7",
            lensLabel = "90mm f/2.8",
            filmLabel = "Clean 6x7 Color",
            description = "Clean natural medium format tones with Portrait Mode depth separation and a 4-exposure collage stitch mode into a single 6x7 frame.",
            categories = setOf(CameraCategory.MEDIUM_FORMAT),
            ratios = listOf(AspectRatioOption.RATIO_6_7),
            controls = listOf(CameraControlType.PORTRAIT_MODE, CameraControlType.QUAD_STITCH),
            filterPreset = FilmPresetId.MEDIUM_FORMAT_CLEAN
        ),
        CameraSpec(
            id = "503cw",
            name = "503CW",
            inspiration = "Inspired by Hasselblad 503CW",
            formatLabel = "Medium Format 6x6",
            lensLabel = "Carl Zeiss Planar 80mm",
            filmLabel = "Fujifilm Cool Tone",
            description = "Top-down waist-level finder with idle Peter Adams quote, LENS portrait dial, and cool Fujifilm colors with luminous skin tones.",
            categories = setOf(CameraCategory.MEDIUM_FORMAT),
            ratios = listOf(AspectRatioOption.RATIO_1_1),
            controls = listOf(CameraControlType.WAIST_FINDER, CameraControlType.LENS_DIAL, CameraControlType.PORTRAIT_MODE),
            filterPreset = FilmPresetId.FUJIFILM_COOL_PRO
        ),
        CameraSpec(
            id = "happiness",
            name = "Happiness",
            inspiration = "Inspired by Happiness Type 1 (1956)",
            formatLabel = "Medium Format",
            lensLabel = "Simple Twin Lens",
            filmLabel = "Vintage Iron Tone",
            description = "Vertical Art Deco steel box camera from 1956 with tactile iron finish, muted aged tones, medium contrast, and coarse square-vignette grain.",
            categories = setOf(CameraCategory.MEDIUM_FORMAT),
            ratios = listOf(AspectRatioOption.RATIO_1_1),
            controls = emptyList(),
            filterPreset = FilmPresetId.IRON_OLD_TONE
        ),
        CameraSpec(
            id = "moon",
            name = "MOON",
            inspiration = "Inspired by Hasselblad Data Camera (HDC)",
            formatLabel = "Medium Format 6x6",
            lensLabel = "Space Biogon 60mm",
            filmLabel = "Lunar B/W High Contrast",
            description = "50th anniversary lunar mission silver body with yellow accents, high-contrast monochrome film, Reseau crosses, and HDC telemetry stamp.",
            categories = setOf(CameraCategory.MEDIUM_FORMAT),
            ratios = listOf(AspectRatioOption.RATIO_1_1),
            controls = emptyList(),
            filterPreset = FilmPresetId.MOON_BW_HIGH_CONTRAST
        ),
        CameraSpec(
            id = "lf",
            name = "LF",
            inspiration = "Large Format Wet Plate Era",
            formatLabel = "Large Format",
            lensLabel = "Large Format Ground Glass",
            filmLabel = "Wet Plate B/W",
            description = "Ground glass viewfinder with grid, crosshair, and ruler. Produces high-contrast B/W wet plate portraits with torn glass edges and smooth skin.",
            categories = setOf(CameraCategory.MEDIUM_FORMAT, CameraCategory.SPECIAL),
            ratios = listOf(AspectRatioOption.RATIO_3_4),
            controls = listOf(CameraControlType.GROUND_GLASS_FOCUS),
            filterPreset = FilmPresetId.WET_PLATE_BW,
            developDurationMs = 9500L
        ),

        // 8B. 35mm Klasik
        CameraSpec(
            id = "135-a",
            name = "135 A",
            inspiration = "Inspired by Leica I (Type A), 1925",
            formatLabel = "35mm",
            lensLabel = "50mm Fixed",
            filmLabel = "1925 Early 35mm",
            description = "The 1925 pioneer of 35mm photography in black vulcanite and brass trim. Warm, soft early-century rendering with fine organic grain.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM),
            ratios = listOf(AspectRatioOption.RATIO_3_2),
            controls = listOf(CameraControlType.FILM_ADVANCE),
            filterPreset = FilmPresetId.EARLY_35MM_WARM
        ),
        CameraSpec(
            id = "minilux",
            name = "minilux",
            inspiration = "Inspired by Leica Minilux + Fujifilm Pro",
            formatLabel = "35mm",
            lensLabel = "NOMO SUMMART 1:2.4/35mm",
            filmLabel = "Fujifilm Pro",
            description = "Titanium-silver compact with top LCD readout. Tap MODE to engage fixed-focus Rear Street mode for rapid candid capture and natural skin tones.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM),
            ratios = listOf(AspectRatioOption.RATIO_3_2),
            controls = listOf(CameraControlType.FLASH_TOGGLE, CameraControlType.EV_DIAL, CameraControlType.REAR_STREET_MODE),
            filterPreset = FilmPresetId.FUJIFILM_PRO_NATURAL
        ),
        CameraSpec(
            id = "135-m6",
            name = "135 M6",
            inspiration = "Inspired by Classic Leica M6",
            formatLabel = "35mm",
            lensLabel = "28mm / 52mm Switchable",
            filmLabel = "Kodak Smooth Color",
            description = "Stealth all-black rangefinder with smooth warm Kodak tones, live 28mm wide to 52mm telephoto lens switch, EV dial, and SELFIE toggle.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM),
            ratios = listOf(AspectRatioOption.RATIO_3_2),
            controls = listOf(CameraControlType.EV_DIAL, CameraControlType.LENS_28_52, CameraControlType.SELFIE_SWITCH),
            filterPreset = FilmPresetId.KODAK_SMOOTH_WARM
        ),
        CameraSpec(
            id = "135-tc",
            name = "135 TC",
            inspiration = "Inspired by Minolta TC-1 Limited",
            formatLabel = "35mm",
            lensLabel = "NOMO LENS 28mm 1:3.5",
            filmLabel = "Kodachrome Slide",
            description = "Pocket luxury point-and-shoot with exposed Kodachrome canister window, AF display, and ON/OFF button to switch between Optical and LCD finder.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM),
            ratios = listOf(AspectRatioOption.RATIO_3_2),
            controls = listOf(CameraControlType.VIEWFINDER_ON_OFF, CameraControlType.SELFIE_SWITCH, CameraControlType.EV_DIAL),
            filterPreset = FilmPresetId.KODACHROME_64
        ),
        CameraSpec(
            id = "135-zoom",
            name = "135 Zoom",
            inspiration = "Inspired by Canon Autoboy Luna",
            formatLabel = "35mm",
            lensLabel = "38-105mm Zoom",
            filmLabel = "90s Point & Shoot",
            description = "90s silver compact featuring telescoping zoom, panorama mode, 5 selectable English captions, hard flash pop, and Japanese autodate stamp.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM),
            ratios = listOf(AspectRatioOption.RATIO_3_2, AspectRatioOption.RATIO_PANO),
            controls = listOf(
                CameraControlType.ZOOM_SLIDER,
                CameraControlType.PANORAMA_SWITCH,
                CameraControlType.CAPTION_SELECT,
                CameraControlType.AUTODATE_TOGGLE
            ),
            filterPreset = FilmPresetId.NINETIES_POP_FLASH
        ),
        CameraSpec(
            id = "pen",
            name = "Pen",
            inspiration = "Inspired by Olympus Pen (1959)",
            formatLabel = "Half-Frame 35mm",
            lensLabel = "28mm f/3.5 Half-Frame",
            filmLabel = "Kodak B/W Film",
            description = "Doubles your roll by automatically pairing two sequential vertical half-frame shots into a single gritty Kodak monochrome diptych.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM),
            ratios = listOf(AspectRatioOption.RATIO_DIPTYCH),
            controls = listOf(CameraControlType.HALF_FRAME_AUTO),
            filterPreset = FilmPresetId.KODAK_BW_HALF
        ),

        // 8C. Instant dan Mekanisme Aneh
        CameraSpec(
            id = "620-b",
            name = "620 B",
            inspiration = "Inspired by Kodak Brownie Target Six-20",
            formatLabel = "Box Format 620",
            lensLabel = "Meniscus Box Lens",
            filmLabel = "Pure Wonder Soft",
            description = "1900s brown-and-black Art Deco box camera with top waist finder, dreamy soft-focus edges, low contrast, and warm nostalgic box vignette.",
            categories = setOf(CameraCategory.INSTANT, CameraCategory.SPECIAL),
            ratios = listOf(AspectRatioOption.RATIO_1_1),
            controls = emptyList(),
            filterPreset = FilmPresetId.BROWNIE_SOFT_DREAMY
        ),
        CameraSpec(
            id = "ins-a",
            name = "INS A",
            inspiration = "Inspired by Lomo'Instant Automat",
            formatLabel = "Instant Film",
            lensLabel = "Wide / Fisheye / Close-up",
            filmLabel = "Instant Lomo Pop",
            description = "Red-and-white instant camera with multi-lens attachments, swappable color flash gels, MX double exposure, EV dial, and fast instant developing.",
            categories = setOf(CameraCategory.INSTANT),
            ratios = listOf(AspectRatioOption.RATIO_INSTANT),
            controls = listOf(
                CameraControlType.MULTI_LENS_SELECT,
                CameraControlType.COLOR_FLASH_SELECT,
                CameraControlType.MX_DOUBLE_EXPOSURE,
                CameraControlType.EV_DIAL
            ),
            filterPreset = FilmPresetId.INSTANT_LOMO_POP,
            developDurationMs = 4500L
        ),
        CameraSpec(
            id = "1234",
            name = "1234",
            inspiration = "Inspired by Lomography Supersampler",
            formatLabel = "35mm 4-Lens Strip",
            lensLabel = "4 Panoramic Lenses",
            filmLabel = "Lomo Vibrant",
            description = "Signature blue body with physical pull-ring. Tap NOW for a 1-second 4-frame burst, or drag & slowly release the ring to shoot frame by frame.",
            categories = setOf(CameraCategory.SPECIAL, CameraCategory.THIRTY_FIVE_MM),
            ratios = listOf(AspectRatioOption.RATIO_STRIP_4),
            controls = listOf(CameraControlType.BURST_NOW, CameraControlType.PULL_RING_1234),
            filterPreset = FilmPresetId.LOMO_SUPERSAMPLER
        ),

        // 8D. Lensa dan Efek Khusus
        CameraSpec(
            id = "2-35",
            name = "2.35",
            inspiration = "Anamorphic Cinema Lens Fans",
            formatLabel = "Anamorphic 2.35:1",
            lensLabel = "1.85x Anamorphic",
            filmLabel = "Cinema Teal & Flare",
            description = "Rectangular anamorphic front glass producing ultra-wide 2.35:1 cinema frames with horizontal blue lens flares, oval bokeh, and gentle barrel curve.",
            categories = setOf(CameraCategory.SPECIAL),
            ratios = listOf(AspectRatioOption.RATIO_2_35_1),
            controls = emptyList(),
            filterPreset = FilmPresetId.ANAMORPHIC_CINEMATIC
        ),
        CameraSpec(
            id = "swirly-2",
            name = "Swirly 2",
            inspiration = "Inspired by Voigtlander NOKTON 50mm f/1.5",
            formatLabel = "35mm",
            lensLabel = "NOKTON 50mm f/1.5",
            filmLabel = "Swirly Bokeh",
            description = "Classic rangefinder optics with rotating background bokeh and razor-sharp subject center. Adjust aperture post-capture in Gallery Lightbox.",
            categories = setOf(CameraCategory.SPECIAL),
            ratios = listOf(AspectRatioOption.RATIO_3_2),
            controls = listOf(CameraControlType.LIGHTBOX_APERTURE),
            filterPreset = FilmPresetId.SWIRLY_BOKEH_50MM,
            supportsSwirlyLightbox = true
        ),
        CameraSpec(
            id = "watch",
            name = "WATCH",
            inspiration = "330-Component Wristwatch Camera",
            formatLabel = "Circular Fisheye",
            lensLabel = "Circular Fisheye",
            filmLabel = "Natural Fisheye",
            description = "Live ticking skeleton watch movement concealing a circular fisheye lens. Turn crown or press the gold shutter for circular prints with red date stamp.",
            categories = setOf(CameraCategory.SPECIAL),
            ratios = listOf(AspectRatioOption.RATIO_1_1),
            controls = listOf(CameraControlType.WATCH_CROWN),
            filterPreset = FilmPresetId.WATCH_FISHEYE_NATURAL
        ),

        // 8E. Collab dan Video
        CameraSpec(
            id = "fr2",
            name = "#FR2",
            inspiration = "NOMO x #FR2 Fxxking Rabbits 2017",
            formatLabel = "Disposable 35mm",
            lensLabel = "Fixed Single-Use",
            filmLabel = "Fujifilm Disposable",
            description = "Bright yellow single-use edition with white rabbit emblem, permanent hard flash, gritty disposable grain, and signature yellow #FR2 frame.",
            categories = setOf(CameraCategory.THIRTY_FIVE_MM, CameraCategory.SPECIAL),
            ratios = listOf(AspectRatioOption.RATIO_3_2),
            controls = emptyList(),
            filterPreset = FilmPresetId.FR2_DISPOSABLE_FLASH
        ),
        CameraSpec(
            id = "vid-8",
            name = "VID 8",
            inspiration = "Inspired by Canon Super 8 310XL",
            formatLabel = "Super 8 Video",
            lensLabel = "T / W Power Zoom",
            filmLabel = "Super 8 Warm Grain",
            description = "Classic black leather Super 8 cine camera with T/W zoom slider, SELFIE switch, 10s max clip recording, moving grain, flicker, and sprocket edge.",
            categories = setOf(CameraCategory.VIDEO),
            ratios = listOf(AspectRatioOption.RATIO_4_3),
            controls = listOf(CameraControlType.ZOOM_TW_VIDEO, CameraControlType.SELFIE_SWITCH, CameraControlType.VIDEO_RECORD),
            filterPreset = FilmPresetId.SUPER8_WARM_GRAIN,
            developDurationMs = 7000L,
            isVideoCamera = true
        )
    )

    fun byId(id: String): CameraSpec = cameras.firstOrNull { it.id == id } ?: cameras.first()
}
