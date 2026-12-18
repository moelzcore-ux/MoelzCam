package com.example.model

import com.example.film.FilmStockProfile
import com.example.film.SpecialEdgeStyle
import com.example.film.VignetteShape
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class CustomCameraMode(val label: String) {
    PHOTO("PHOTO"),
    VIDEO("VIDEO"),
    BOTH("BOTH");

    companion object {
        fun fromName(raw: String?): CustomCameraMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BOTH
    }
}

data class CustomCameraProfile(
    val id: String = "custom_${UUID.randomUUID().toString().replace("-", "").take(12)}",
    val name: String,
    val subtitle: String,
    val defaultMode: CustomCameraMode = CustomCameraMode.BOTH,
    val defaultRatio: AspectRatioOption = AspectRatioOption.RATIO_3_2,
    val isMonochrome: Boolean = false,
    val contrast: Float = 0.0f, // -1.0f .. +1.0f
    val saturation: Float = 0.0f, // -1.0f .. +1.0f
    val warmth: Float = 0.0f, // -1.0f .. +1.0f
    val tint: Float = 0.0f, // -1.0f .. +1.0f
    val shadowLift: Float = 0.03f, // 0.0f .. 0.2f
    val highlightRolloff: Float = 0.0f, // -1.0f .. +1.0f
    val grain: Float = 0.18f, // 0.0f .. 1.0f
    val vignette: Float = 0.22f, // 0.0f .. 1.0f
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun normalized(): CustomCameraProfile = copy(
        name = name.trim().ifBlank { "MY CAM" }.take(24),
        subtitle = subtitle.trim().ifBlank { "Custom Film Profile" }.take(40),
        contrast = contrast.coerceIn(-1f, 1f),
        saturation = saturation.coerceIn(-1f, 1f),
        warmth = warmth.coerceIn(-1f, 1f),
        tint = tint.coerceIn(-1f, 1f),
        shadowLift = shadowLift.coerceIn(0f, 0.2f),
        highlightRolloff = highlightRolloff.coerceIn(-1f, 1f),
        grain = grain.coerceIn(0f, 1f),
        vignette = vignette.coerceIn(0f, 1f)
    )

    fun toCameraSpec(): CameraSpec {
        val clean = normalized()
        val categories = buildSet {
            add(CameraCategory.SPECIAL)
            if (clean.defaultMode == CustomCameraMode.VIDEO || clean.defaultMode == CustomCameraMode.BOTH) {
                add(CameraCategory.VIDEO)
            }
        }
        val orderedRatios = buildList {
            add(clean.defaultRatio)
            SUPPORTED_RATIOS.forEach { if (it != clean.defaultRatio) add(it) }
        }
        val controls = buildList {
            add(CameraControlType.EV_DIAL)
            add(CameraControlType.FORMAT_SWITCH)
            if (clean.defaultMode != CustomCameraMode.PHOTO) {
                add(CameraControlType.VIDEO_RECORD)
            }
        }
        val toneLabel = if (clean.isMonochrome) "Custom B&W" else "Custom Color"
        return CameraSpec(
            id = clean.id,
            name = clean.name,
            inspiration = clean.subtitle,
            formatLabel = "Custom ${clean.defaultRatio.label}",
            lensLabel = "28mm / Custom",
            filmLabel = toneLabel,
            description = "${clean.subtitle}. Default mode: ${clean.defaultMode.label}, ratio ${clean.defaultRatio.label}, custom ${if (clean.isMonochrome) "monochrome" else "color"} look.",
            categories = categories,
            ratios = orderedRatios,
            controls = controls,
            filterPreset = if (clean.isMonochrome) FilmPresetId.GR_D_HCBW else FilmPresetId.GR_D_POS,
            developDurationMs = 4500L,
            supportsSwirlyLightbox = false,
            isVideoCamera = clean.defaultMode == CustomCameraMode.VIDEO
        )
    }

    fun toFilmStockProfile(): FilmStockProfile {
        val clean = normalized()
        val mappedContrast = (1.0f + clean.contrast * 0.55f).coerceIn(0.45f, 1.65f)
        val mappedSaturation = if (clean.isMonochrome) {
            0f
        } else {
            (1.0f + clean.saturation * 0.85f).coerceIn(0f, 1.95f)
        }
        val mappedRolloff = if (clean.highlightRolloff >= 0f) {
            clean.highlightRolloff * 0.34f
        } else {
            // Negative values push highlights slightly crisper/brighter
            clean.highlightRolloff * 0.22f
        }
        val mappedGrain = (clean.grain * 0.42f).coerceIn(0f, 0.45f)
        val mappedVignette = clean.vignette.coerceIn(0f, 1f)
        return FilmStockProfile(
            presetId = if (clean.isMonochrome) FilmPresetId.GR_D_HCBW else FilmPresetId.GR_D_POS,
            isMonochrome = clean.isMonochrome,
            contrast = mappedContrast,
            saturation = mappedSaturation,
            shadowLift = clean.shadowLift,
            highlightRolloff = mappedRolloff,
            warmth = clean.warmth,
            tintMagentaGreen = clean.tint,
            grainAmount = mappedGrain,
            grainCoarse = clean.grain > 0.65f,
            dustCount = if (clean.grain > 0.55f) 5 else 2,
            scratchCount = 0,
            lightLeakChance = 0f,
            vignetteShape = if (mappedVignette > 0.02f) VignetteShape.SOFT_ROUND else VignetteShape.NONE,
            vignetteStrength = mappedVignette,
            specialEdge = SpecialEdgeStyle.NONE
        )
    }

    fun toJsonObject(): JSONObject {
        val clean = normalized()
        return JSONObject().apply {
            put("id", clean.id)
            put("name", clean.name)
            put("subtitle", clean.subtitle)
            put("defaultMode", clean.defaultMode.name)
            put("defaultRatio", clean.defaultRatio.name)
            put("isMonochrome", clean.isMonochrome)
            put("contrast", clean.contrast.toDouble())
            put("saturation", clean.saturation.toDouble())
            put("warmth", clean.warmth.toDouble())
            put("tint", clean.tint.toDouble())
            put("shadowLift", clean.shadowLift.toDouble())
            put("highlightRolloff", clean.highlightRolloff.toDouble())
            put("grain", clean.grain.toDouble())
            put("vignette", clean.vignette.toDouble())
            put("createdAtMillis", clean.createdAtMillis)
        }
    }

    companion object {
        val SUPPORTED_RATIOS: List<AspectRatioOption> = listOf(
            AspectRatioOption.RATIO_3_2,
            AspectRatioOption.RATIO_4_3,
            AspectRatioOption.RATIO_1_1,
            AspectRatioOption.RATIO_16_9
        )

        fun isCustomCameraId(id: String): Boolean = id.startsWith("custom_")

        fun fromJsonObject(obj: JSONObject): CustomCameraProfile? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val ratioName = obj.optString("defaultRatio")
            val ratio = SUPPORTED_RATIOS.firstOrNull { it.name == ratioName } ?: AspectRatioOption.RATIO_3_2
            return CustomCameraProfile(
                id = id,
                name = obj.optString("name", "MY CAM"),
                subtitle = obj.optString("subtitle", "Custom Film Profile"),
                defaultMode = CustomCameraMode.fromName(obj.optString("defaultMode")),
                defaultRatio = ratio,
                isMonochrome = obj.optBoolean("isMonochrome", false),
                contrast = obj.optDouble("contrast", 0.0).toFloat(),
                saturation = obj.optDouble("saturation", 0.0).toFloat(),
                warmth = obj.optDouble("warmth", 0.0).toFloat(),
                tint = obj.optDouble("tint", 0.0).toFloat(),
                shadowLift = obj.optDouble("shadowLift", 0.03).toFloat(),
                highlightRolloff = obj.optDouble("highlightRolloff", 0.0).toFloat(),
                grain = obj.optDouble("grain", 0.18).toFloat(),
                vignette = obj.optDouble("vignette", 0.22).toFloat(),
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
            ).normalized()
        }

        fun serializeList(list: List<CustomCameraProfile>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJsonObject()) }
            return arr.toString()
        }

        fun deserializeList(raw: String?): List<CustomCameraProfile> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        fromJsonObject(obj)?.let(::add)
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
