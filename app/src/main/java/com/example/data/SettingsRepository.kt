package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CameraCatalog
import com.example.model.CameraControlState
import com.example.model.ColorFlashGel
import com.example.model.InsALensAttachment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "moelzcam_prefs")

class SettingsRepository(private val context: Context) {
    private val activeCameraKey = stringPreferencesKey("active_camera_id")
    private val favoriteCameraIdsKey = stringSetPreferencesKey("favorite_camera_ids")

    val activeCameraId: Flow<String> = context.settingsDataStore.data.map { prefs ->
        val id = prefs[activeCameraKey] ?: CameraCatalog.cameras.first().id
        if (CameraCatalog.cameras.any { it.id == id } || id.startsWith("custom_")) {
            id
        } else {
            CameraCatalog.cameras.first().id
        }
    }

    val favoriteCameraIds: Flow<Set<String>> = context.settingsDataStore.data.map { prefs ->
        prefs[favoriteCameraIdsKey] ?: emptySet()
    }

    suspend fun setActiveCameraId(cameraId: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[activeCameraKey] = cameraId
        }
    }

    suspend fun toggleFavoriteCamera(cameraId: String) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[favoriteCameraIdsKey] ?: emptySet()
            prefs[favoriteCameraIdsKey] = if (cameraId in current) {
                current - cameraId
            } else {
                current + cameraId
            }
        }
    }

    fun observeAllControls(): Flow<Map<String, CameraControlState>> =
        context.settingsDataStore.data.map { prefs ->
            val map = LinkedHashMap<String, CameraControlState>()
            CameraCatalog.cameras.forEach { spec ->
                val raw = prefs[stringPreferencesKey("ctrl_${spec.id}")]
                map[spec.id] = decode(spec.id, raw)
            }
            prefs.asMap().forEach { (key, value) ->
                if (key.name.startsWith("ctrl_custom_") && value is String) {
                    val camId = key.name.removePrefix("ctrl_")
                    map[camId] = decode(camId, value)
                }
            }
            map
        }

    suspend fun saveControls(state: CameraControlState) {
        context.settingsDataStore.edit { prefs ->
            prefs[stringPreferencesKey("ctrl_${state.cameraId}")] = encode(state)
        }
    }

    private fun encode(s: CameraControlState): String = listOf(
        s.selectedRatioIndex,
        s.evStep,
        s.flashEnabled,
        s.mxDoubleExposure,
        s.portraitMode,
        s.quadStitchMode,
        s.rearStreetMode,
        s.is52mmLens,
        s.isSelfieFrontCamera,
        s.isLcdViewfinder,
        s.zoomFactor,
        s.panoramaEnabled,
        s.captionIndex,
        s.autodateEnabled,
        s.colorFlashGel.name,
        s.insALens.name,
        s.waistFinderOpen,
        s.filmAdvanceCount,
        s.swirlyBokehEnabled,
        s.super8Fps,
        s.filmRollId,
        s.isFrameEnabled,
        s.grSatLevel.coerceIn(-5, 5),
        s.grConLevel.coerceIn(-5, 5),
        s.grShdLevel.coerceIn(-5, 5)
    ).joinToString("|")

    private fun decode(cameraId: String, raw: String?): CameraControlState {
        val defaultRoll = if (cameraId == "gr-d") "pos" else "xpro_slide"
        val defaultRatio = if (cameraId == "gr-d") 2 else 0
        if (raw.isNullOrBlank()) {
            return CameraControlState(cameraId = cameraId, selectedRatioIndex = defaultRatio, filmRollId = defaultRoll)
        }
        val p = raw.split("|")
        if (p.size < 18) {
            return CameraControlState(cameraId = cameraId, selectedRatioIndex = defaultRatio, filmRollId = defaultRoll)
        }
        return runCatching {
            CameraControlState(
                cameraId = cameraId,
                selectedRatioIndex = p[0].toInt(),
                evStep = p[1].toFloat(),
                flashEnabled = p[2].toBoolean(),
                mxDoubleExposure = p[3].toBoolean(),
                portraitMode = p[4].toBoolean(),
                quadStitchMode = p[5].toBoolean(),
                rearStreetMode = p[6].toBoolean(),
                is52mmLens = p[7].toBoolean(),
                isSelfieFrontCamera = p[8].toBoolean(),
                isLcdViewfinder = p[9].toBoolean(),
                zoomFactor = p[10].toFloat(),
                panoramaEnabled = p[11].toBoolean(),
                captionIndex = p[12].toInt(),
                autodateEnabled = p[13].toBoolean(),
                colorFlashGel = ColorFlashGel.valueOf(p[14]),
                insALens = InsALensAttachment.valueOf(p[15]),
                waistFinderOpen = p[16].toBoolean(),
                filmAdvanceCount = p[17].toInt(),
                swirlyBokehEnabled = p.getOrNull(18)?.toBooleanStrictOrNull() ?: false,
                super8Fps = p.getOrNull(19)?.toIntOrNull()?.let { if (it == 24) 24 else 18 } ?: 18,
                filmRollId = p.getOrNull(20)?.takeIf { it.isNotBlank() } ?: defaultRoll,
                isFrameEnabled = p.getOrNull(21)?.toBooleanStrictOrNull() ?: true,
                grSatLevel = p.getOrNull(22)?.toIntOrNull()?.coerceIn(-5, 5) ?: 0,
                grConLevel = p.getOrNull(23)?.toIntOrNull()?.coerceIn(-5, 5) ?: 0,
                grShdLevel = p.getOrNull(24)?.toIntOrNull()?.coerceIn(-5, 5) ?: 0
            )
        }.getOrDefault(CameraControlState(cameraId = cameraId, filmRollId = defaultRoll))
    }
}
