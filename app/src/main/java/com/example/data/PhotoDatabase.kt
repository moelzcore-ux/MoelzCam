package com.example.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.model.CapturedPhoto
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "captured_photos")
data class PhotoEntity(
    @PrimaryKey val id: String,
    val cameraId: String,
    val cameraName: String,
    val filePath: String,
    val originalSourcePath: String?,
    val createdAtMillis: Long,
    val developProgress: Float,
    val isDeveloping: Boolean,
    val isVideo: Boolean,
    val videoFramesJoined: String, // newline-separated paths
    val supportsLightbox: Boolean,
    val swirlyAperture: Float,
    val ratioLabel: String,
    val savedToDeviceGallery: Boolean
) {
    fun toDomain(): CapturedPhoto = CapturedPhoto(
        id = id,
        cameraId = cameraId,
        cameraName = cameraName,
        filePath = filePath,
        originalSourcePath = originalSourcePath,
        createdAtMillis = createdAtMillis,
        developProgress = developProgress,
        isDeveloping = isDeveloping,
        isVideo = isVideo,
        videoFramePaths = if (videoFramesJoined.isBlank()) emptyList() else videoFramesJoined.split("\n"),
        supportsLightbox = supportsLightbox,
        swirlyAperture = swirlyAperture,
        ratioLabel = ratioLabel,
        savedToDeviceGallery = savedToDeviceGallery
    )

    companion object {
        fun fromDomain(photo: CapturedPhoto): PhotoEntity = PhotoEntity(
            id = photo.id,
            cameraId = photo.cameraId,
            cameraName = photo.cameraName,
            filePath = photo.filePath,
            originalSourcePath = photo.originalSourcePath,
            createdAtMillis = photo.createdAtMillis,
            developProgress = photo.developProgress,
            isDeveloping = photo.isDeveloping,
            isVideo = photo.isVideo,
            videoFramesJoined = photo.videoFramePaths.joinToString("\n"),
            supportsLightbox = photo.supportsLightbox,
            swirlyAperture = photo.swirlyAperture,
            ratioLabel = photo.ratioLabel,
            savedToDeviceGallery = photo.savedToDeviceGallery
        )
    }
}

@Dao
interface PhotoDao {
    @Query("SELECT * FROM captured_photos ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM captured_photos WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PhotoEntity)

    @Query("UPDATE captured_photos SET developProgress = :progress, isDeveloping = :isDeveloping WHERE id = :id")
    suspend fun updateDevelopProgress(id: String, progress: Float, isDeveloping: Boolean)

    @Query("UPDATE captured_photos SET savedToDeviceGallery = 1 WHERE id = :id")
    suspend fun markSavedToDevice(id: String)

    @Query("DELETE FROM captured_photos WHERE id = :id")
    suspend fun deleteById(id: String)
}
