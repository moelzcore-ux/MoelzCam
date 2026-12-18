package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CustomCameraProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.customCamerasDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "custom_cameras_prefs"
)

class CustomCameraRepository(private val context: Context) {
    private val profilesJsonKey = stringPreferencesKey("custom_camera_profiles_json")

    fun observeAll(): Flow<List<CustomCameraProfile>> =
        context.customCamerasDataStore.data.map { prefs ->
            CustomCameraProfile.deserializeList(prefs[profilesJsonKey])
                .sortedByDescending { it.createdAtMillis }
        }

    suspend fun save(profile: CustomCameraProfile) {
        val clean = profile.normalized()
        context.customCamerasDataStore.edit { prefs ->
            val current = CustomCameraProfile.deserializeList(prefs[profilesJsonKey]).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == clean.id }
            if (existingIdx >= 0) {
                current[existingIdx] = clean
            } else {
                current.add(0, clean)
            }
            prefs[profilesJsonKey] = CustomCameraProfile.serializeList(current)
        }
    }

    suspend fun delete(cameraId: String) {
        context.customCamerasDataStore.edit { prefs ->
            val current = CustomCameraProfile.deserializeList(prefs[profilesJsonKey])
            val remaining = current.filterNot { it.id == cameraId }
            prefs[profilesJsonKey] = CustomCameraProfile.serializeList(remaining)
        }
    }
}
