package com.example.model

data class CapturedPhoto(
    val id: String,
    val cameraId: String,
    val cameraName: String,
    val filePath: String,
    val originalSourcePath: String? = null,
    val createdAtMillis: Long,
    val developProgress: Float, // 0f..1f
    val isDeveloping: Boolean,
    val isVideo: Boolean = false,
    val videoFramePaths: List<String> = emptyList(),
    val supportsLightbox: Boolean = false,
    val swirlyAperture: Float = 1.5f,
    val ratioLabel: String = "3:2",
    val savedToDeviceGallery: Boolean = false
)
