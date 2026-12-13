package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MediaStoreExporter
import com.example.data.MoelzDatabase
import com.example.data.PhotoEntity
import com.example.data.SettingsRepository
import com.example.film.FilmEffects
import com.example.film.FilmPipelineEngine
import com.example.film.ShutterSoundEngine
import com.example.model.CameraCatalog
import com.example.model.CameraCategory
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.model.CapturedPhoto
import com.example.model.ColorFlashGel
import com.example.model.InsALensAttachment
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class MultiFrameBufferUi(
    val cameraId: String,
    val capturedCount: Int,
    val targetCount: Int,
    val label: String
)

class MoelzCamViewModel(application: Application) : AndroidViewModel(application) {
    private val db = MoelzDatabase.getInstance(application)
    private val photoDao = db.photoDao()
    private val settingsRepo = SettingsRepository(application)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow(CameraCategory.ALL)
    val selectedCategory: StateFlow<CameraCategory> = _selectedCategory.asStateFlow()

    val activeCameraId: StateFlow<String> = settingsRepo.activeCameraId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CameraCatalog.cameras.first().id)

    val activeCamera: StateFlow<CameraSpec> = activeCameraId
        .map { CameraCatalog.byId(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CameraCatalog.cameras.first())

    val filteredCameras: StateFlow<List<CameraSpec>> = combine(
        _searchQuery,
        _selectedCategory
    ) { query, cat ->
        val q = query.trim().lowercase()
        CameraCatalog.cameras.filter { cam ->
            val matchesCat = cat == CameraCategory.ALL || cat in cam.categories
            val matchesSearch = q.isEmpty() ||
                cam.name.lowercase().contains(q) ||
                cam.inspiration.lowercase().contains(q) ||
                cam.filmLabel.lowercase().contains(q) ||
                cam.formatLabel.lowercase().contains(q)
            matchesCat && matchesSearch
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CameraCatalog.cameras)

    val controlsByCamera: StateFlow<Map<String, CameraControlState>> = settingsRepo.observeAllControls()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            CameraCatalog.cameras.associate { it.id to CameraControlState(it.id) }
        )

    val photos: StateFlow<List<CapturedPhoto>> = photoDao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val developingCount: StateFlow<Int> = photos
        .map { list -> list.count { it.isDeveloping } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _isProcessingShot = MutableStateFlow(false)
    val isProcessingShot: StateFlow<Boolean> = _isProcessingShot.asStateFlow()

    private val _multiFrameBuffer = MutableStateFlow<MultiFrameBufferUi?>(null)
    val multiFrameBuffer: StateFlow<MultiFrameBufferUi?> = _multiFrameBuffer.asStateFlow()

    private val _super8RecordingSeconds = MutableStateFlow<Float?>(null)
    val super8RecordingSeconds: StateFlow<Float?> = _super8RecordingSeconds.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _lightboxPreview = MutableStateFlow<Bitmap?>(null)
    val lightboxPreview: StateFlow<Bitmap?> = _lightboxPreview.asStateFlow()

    private var bufferedRawFrames = mutableListOf<Bitmap>()
    private var bufferedCameraId: String? = null
    private var super8Frames = mutableListOf<Deferred<ByteArray>>()
    private var developingLoopJob: Job? = null

    init {
        startDevelopingTicker()
    }

    private fun startDevelopingTicker() {
        developingLoopJob?.cancel()
        developingLoopJob = viewModelScope.launch {
            while (true) {
                delay(150L)
                val currentDeveloping = photos.value.filter { it.isDeveloping }
                for (photo in currentDeveloping) {
                    val spec = CameraCatalog.byId(photo.cameraId)
                    val step = 150f / spec.developDurationMs.toFloat()
                    val next = (photo.developProgress + step).coerceAtMost(1f)
                    val stillDeveloping = next < 1f
                    photoDao.updateDevelopProgress(photo.id, next, stillDeveloping)
                    if (!stillDeveloping && !photo.isVideo && !photo.savedToDeviceGallery) {
                        val saved = MediaStoreExporter.saveToDeviceGallery(
                            getApplication(),
                            photo.filePath,
                            "moelzCam_${photo.cameraName.replace(" ", "_")}_${photo.createdAtMillis}.jpg"
                        )
                        if (saved) photoDao.markSavedToDevice(photo.id)
                    }
                }
            }
        }
    }

    fun agitateDevelopingFilms() {
        val currentDeveloping = photos.value.filter { it.isDeveloping }
        if (currentDeveloping.isEmpty()) return
        viewModelScope.launch {
            ShutterSoundEngine.playDialTick()
            for (photo in currentDeveloping) {
                val next = (photo.developProgress + 0.24f).coerceAtMost(1f)
                val stillDeveloping = next < 1f
                photoDao.updateDevelopProgress(photo.id, next, stillDeveloping)
                if (!stillDeveloping && !photo.isVideo && !photo.savedToDeviceGallery) {
                    val saved = MediaStoreExporter.saveToDeviceGallery(
                        getApplication(),
                        photo.filePath,
                        "moelzCam_${photo.cameraName.replace(" ", "_")}_${photo.createdAtMillis}.jpg"
                    )
                    if (saved) photoDao.markSavedToDevice(photo.id)
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: CameraCategory) {
        _selectedCategory.value = category
    }

    fun selectCamera(cameraId: String) {
        if (bufferedCameraId != cameraId) {
            clearMultiFrameBuffer()
        }
        viewModelScope.launch {
            settingsRepo.setActiveCameraId(cameraId)
        }
    }

    fun updateControls(cameraId: String, transform: (CameraControlState) -> CameraControlState) {
        val current = controlsByCamera.value[cameraId] ?: CameraControlState(cameraId)
        val updated = transform(current)
        ShutterSoundEngine.playDialTick()
        viewModelScope.launch {
            settingsRepo.saveControls(updated)
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun clearMultiFrameBuffer() {
        bufferedRawFrames.clear()
        bufferedCameraId = null
        _multiFrameBuffer.value = null
    }

    fun onRawPhotoCaptured(rawBitmap: Bitmap) {
        val spec = activeCamera.value
        val controls = controlsByCamera.value[spec.id] ?: CameraControlState(spec.id)
        val isHeavy = spec.id in setOf("503cw", "lf", "120-m7", "67")
        ShutterSoundEngine.playMechanicalShutter(isHeavyMediumFormat = isHeavy)

        viewModelScope.launch {
            _isProcessingShot.value = true
            try {
                // Handle multi-exposure / multi-frame cameras
                val targetMultiCount = when {
                    spec.id == "pen" -> 2
                    spec.id == "67" && controls.quadStitchMode -> 4
                    spec.id == "1234" -> 4
                    (spec.id == "wide-17" || spec.id == "ins-a") && controls.mxDoubleExposure -> 2
                    else -> 1
                }

                if (targetMultiCount > 1) {
                    if (bufferedCameraId != spec.id) {
                        bufferedRawFrames.clear()
                        bufferedCameraId = spec.id
                    }
                    bufferedRawFrames.add(rawBitmap)
                    val count = bufferedRawFrames.size
                    if (count < targetMultiCount) {
                        val label = when {
                            spec.id == "pen" -> "Half-Frame $count/2"
                            spec.id == "1234" -> "Strip $count/4"
                            spec.id == "67" -> "4-in-1 Frame $count/4"
                            else -> "MX Double Exp $count/2"
                        }
                        _multiFrameBuffer.value = MultiFrameBufferUi(spec.id, count, targetMultiCount, label)
                        _toastMessage.value = "$label captured — shoot next frame"
                        _isProcessingShot.value = false
                        return@launch
                    } else {
                        val frames = bufferedRawFrames.toList()
                        clearMultiFrameBuffer()
                        val finalBitmap = withContext(Dispatchers.Default) {
                            when {
                                spec.id == "pen" -> FilmPipelineEngine.stitchPenDiptych(frames[0], frames[1], controls)
                                spec.id == "1234" -> FilmPipelineEngine.stitchSupersamplerStrip(frames, controls)
                                spec.id == "67" -> FilmPipelineEngine.stitchQuad67(frames, controls)
                                else -> {
                                    val f1 = FilmPipelineEngine.processSingleFrame(frames[0], spec, controls, seed = System.nanoTime())
                                    val f2 = FilmPipelineEngine.processSingleFrame(frames[1], spec, controls, seed = System.nanoTime() + 99)
                                    FilmPipelineEngine.blendDoubleExposure(f1, f2)
                                }
                            }
                        }
                        saveProcessedPhoto(spec, controls, finalBitmap, rawSource = null)
                        _isProcessingShot.value = false
                        return@launch
                    }
                }

                // Single frame processing
                val rawSourceForLightbox = if (spec.supportsSwirlyLightbox) {
                    FilmPipelineEngine.cropToAspectAndScale(rawBitmap, 1.5f, 1100)
                } else null

                val processed = withContext(Dispatchers.Default) {
                    FilmPipelineEngine.processSingleFrame(rawBitmap, spec, controls)
                }
                saveProcessedPhoto(spec, controls, processed, rawSource = rawSourceForLightbox)
            } finally {
                _isProcessingShot.value = false
            }
        }
    }

    /**
     * For 1234 "NOW" 1-second burst or manual pull-ring release capturing 4 frames rapidly.
     */
    fun onSupersamplerBurstFrames(frames: List<Bitmap>) {
        if (frames.isEmpty()) return
        val spec = CameraCatalog.byId("1234")
        val controls = controlsByCamera.value["1234"] ?: CameraControlState("1234")
        viewModelScope.launch {
            _isProcessingShot.value = true
            clearMultiFrameBuffer()
            try {
                val padded = if (frames.size >= 4) frames.take(4) else List(4) { i -> frames[i % frames.size] }
                val strip = withContext(Dispatchers.Default) {
                    FilmPipelineEngine.stitchSupersamplerStrip(padded, controls)
                }
                saveProcessedPhoto(spec, controls, strip, rawSource = null)
            } finally {
                _isProcessingShot.value = false
            }
        }
    }

    fun startSuper8Recording() {
        super8Frames.clear()
        _super8RecordingSeconds.value = 0f
    }

    fun appendSuper8RawFrame(frame: Bitmap) {
        if (_super8RecordingSeconds.value == null) return
        if (super8Frames.size >= 380) return // max ~15s at up to 24 fps
        val job = viewModelScope.async(Dispatchers.Default) {
            val scaled = FilmPipelineEngine.cropToAspectAndScale(frame, 4f / 3f, 480)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
            if (scaled !== frame) scaled.recycle()
            baos.toByteArray()
        }
        super8Frames.add(job)
    }

    fun updateSuper8Elapsed(seconds: Float) {
        _super8RecordingSeconds.value = seconds
    }

    fun finishSuper8Recording() {
        val pendingFrames = super8Frames.toList()
        super8Frames.clear()
        _super8RecordingSeconds.value = null
        if (pendingFrames.isEmpty()) return

        val spec = CameraCatalog.byId("vid-8")
        val controls = controlsByCamera.value["vid-8"] ?: CameraControlState("vid-8")
        val fps = if (controls.super8Fps == 24) 24 else 18
        viewModelScope.launch {
            _isProcessingShot.value = true
            try {
                val id = UUID.randomUUID().toString()
                val now = System.currentTimeMillis()
                val savedPaths = withContext(Dispatchers.Default) {
                    val compressed = pendingFrames.awaitAll()
                    val gradedAt: (Int) -> Bitmap? = { idx ->
                        if (idx in compressed.indices) {
                            val bytes = compressed[idx]
                            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            raw?.let {
                                val graded = FilmPipelineEngine.processSuper8GradedFrame(it, idx)
                                it.recycle()
                                graded
                            }
                        } else null
                    }

                    val paths = ArrayList<String>(compressed.size)
                    var prevGraded: Bitmap? = null
                    var currGraded: Bitmap? = gradedAt(0)
                    var nextGraded: Bitmap? = gradedAt(1)

                    for (idx in compressed.indices) {
                        val curr = currGraded
                        if (curr != null) {
                            val composed = FilmPipelineEngine.composeSuper8StripFrame(
                                currentGraded = curr,
                                prevGraded = prevGraded,
                                nextGraded = nextGraded,
                                frameIndex = idx
                            )
                            val file = MediaStoreExporter.saveBitmapToAppStorage(
                                getApplication(),
                                composed,
                                "vid8_${id}_$idx.jpg"
                            )
                            composed.recycle()
                            paths.add(file.absolutePath)
                        }
                        prevGraded?.recycle()
                        prevGraded = currGraded
                        currGraded = nextGraded
                        nextGraded = gradedAt(idx + 2)
                    }
                    prevGraded?.recycle()
                    currGraded?.recycle()
                    nextGraded?.recycle()
                    paths
                }
                if (savedPaths.isEmpty()) return@launch
                val photo = CapturedPhoto(
                    id = id,
                    cameraId = spec.id,
                    cameraName = spec.name,
                    filePath = savedPaths.first(),
                    originalSourcePath = null,
                    createdAtMillis = now,
                    developProgress = 0.05f,
                    isDeveloping = true,
                    isVideo = true,
                    videoFramePaths = savedPaths,
                    supportsLightbox = false,
                    ratioLabel = "SUPER 8 • $fps FPS"
                )
                photoDao.upsert(PhotoEntity.fromDomain(photo))
                _toastMessage.value = "VID 8 reel developing (${savedPaths.size} frames @ $fps fps)"
            } finally {
                _isProcessingShot.value = false
            }
        }
    }

    fun importPhotoFromUri(uri: Uri) {
        viewModelScope.launch {
            val bmp = MediaStoreExporter.decodeOrientedBitmapFromUri(getApplication(), uri)
            if (bmp != null) {
                onRawPhotoCaptured(bmp)
            } else {
                _toastMessage.value = "Could not load selected photo"
            }
        }
    }

    /**
     * Generates a rich synthetic analog calibration scene if the device/emulator camera is unavailable.
     */
    fun generateSampleSceneBitmap(): Bitmap {
        val w = 960
        val h = 1280
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // Sunset & architectural skyline test chart for validating color, skin-like tones, highlights & shadows
        val skyPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.65f,
                intArrayOf(Color.rgb(24, 52, 96), Color.rgb(188, 92, 68), Color.rgb(248, 198, 120)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), skyPaint)

        // Sun highlight for anamorphic flare & swirly bokeh testing
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 245, 220) }
        c.drawCircle(w * 0.72f, h * 0.34f, 64f, sunPaint)

        // Foreground silhouette buildings + neon accent + skin-tone portrait medallion
        val bldgPaint = Paint().apply { color = Color.rgb(34, 38, 44) }
        c.drawRect(0f, h * 0.58f, w * 0.28f, h.toFloat(), bldgPaint)
        c.drawRect(w * 0.32f, h * 0.52f, w * 0.62f, h.toFloat(), Paint().apply { color = Color.rgb(46, 52, 60) })
        c.drawRect(w * 0.66f, h * 0.62f, w.toFloat(), h.toFloat(), bldgPaint)

        val windowPaint = Paint().apply { color = Color.rgb(255, 212, 125) }
        for (row in 0..5) {
            for (col in 0..2) {
                if ((row + col) % 2 == 0) {
                    c.drawRect(
                        w * (0.36f + col * 0.08f),
                        h * (0.56f + row * 0.06f),
                        w * (0.41f + col * 0.08f),
                        h * (0.59f + row * 0.06f),
                        windowPaint
                    )
                }
            }
        }

        // Warm portrait subject silhouette for skin tone & Swirly 2 center sharpness verification
        val portraitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 174, 146) }
        c.drawCircle(w * 0.5f, h * 0.44f, 88f, portraitPaint)
        val coatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(190, 52, 48) }
        c.drawRoundRect(w * 0.36f, h * 0.54f, w * 0.64f, h * 0.88f, 44f, 44f, coatPaint)

        return bmp
    }

    private suspend fun saveProcessedPhoto(
        spec: CameraSpec,
        controls: CameraControlState,
        finalBitmap: Bitmap,
        rawSource: Bitmap?
    ) {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val file = MediaStoreExporter.saveBitmapToAppStorage(
            getApplication(),
            finalBitmap,
            "photo_${spec.id}_$id.jpg"
        )
        val rawPath = if (rawSource != null) {
            MediaStoreExporter.saveBitmapToAppStorage(
                getApplication(),
                rawSource,
                "raw_${spec.id}_$id.jpg"
            ).absolutePath
        } else null

        val ratio = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }.label
        val photo = CapturedPhoto(
            id = id,
            cameraId = spec.id,
            cameraName = spec.name,
            filePath = file.absolutePath,
            originalSourcePath = rawPath,
            createdAtMillis = now,
            developProgress = 0.04f,
            isDeveloping = true,
            isVideo = false,
            supportsLightbox = spec.supportsSwirlyLightbox && rawPath != null,
            swirlyAperture = 1.5f,
            ratioLabel = ratio
        )
        photoDao.upsert(PhotoEntity.fromDomain(photo))
        _toastMessage.value = "${spec.name} developing in Gallery"
    }

    fun deletePhoto(photo: CapturedPhoto) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(photo.filePath).delete() }
            photo.originalSourcePath?.let { runCatching { File(it).delete() } }
            photo.videoFramePaths.forEach { runCatching { File(it).delete() } }
            photoDao.deleteById(photo.id)
        }
    }

    fun savePhotoToDevice(photo: CapturedPhoto) {
        viewModelScope.launch {
            val safeName = photo.cameraName.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val uniqueSuffix = System.currentTimeMillis()
            val ok = MediaStoreExporter.saveToDeviceGallery(
                getApplication(),
                photo.filePath,
                "moelzCam_${safeName}_${uniqueSuffix}.jpg"
            )
            if (ok) {
                photoDao.markSavedToDevice(photo.id)
                _toastMessage.value = "Saved to Pictures/moelzCam"
                android.widget.Toast.makeText(
                    getApplication(),
                    "Saved to Pictures/moelzCam",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                _toastMessage.value = "Could not save to device gallery"
                android.widget.Toast.makeText(
                    getApplication(),
                    "Could not save to device gallery",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun sharePhoto(photo: CapturedPhoto) {
        MediaStoreExporter.sharePhoto(getApplication(), photo.filePath, photo.cameraName)
    }

    // --- Swirly 2 Lightbox ---
    fun renderLightboxPreview(photo: CapturedPhoto, aperture: Float) {
        val srcPath = photo.originalSourcePath ?: photo.filePath
        viewModelScope.launch(Dispatchers.Default) {
            val base = BitmapFactory.decodeFile(srcPath) ?: return@launch
            val scaled = FilmPipelineEngine.cropToAspectAndScale(base, 1.5f, 760)
            val swirled = FilmEffects.applySwirlyBokeh(scaled, aperture)
            val profile = com.example.film.FilmStockProfiles.get(com.example.model.FilmPresetId.SWIRLY_BOKEH_50MM)
            val graded = FilmEffects.applyCurvesAndGrain(
                swirled,
                profile,
                evStep = 0f,
                flashStrength = 0f,
                colorFlashGel = ColorFlashGel.NONE,
                seed = photo.createdAtMillis
            )
            _lightboxPreview.value = FilmEffects.applyOpticalOverlays(graded, profile, photo.createdAtMillis)
        }
    }

    fun saveLightboxCopy(originalPhoto: CapturedPhoto, aperture: Float, onSaved: () -> Unit) {
        val srcPath = originalPhoto.originalSourcePath ?: originalPhoto.filePath
        viewModelScope.launch {
            _isProcessingShot.value = true
            try {
                val result = withContext(Dispatchers.Default) {
                    val base = BitmapFactory.decodeFile(srcPath) ?: return@withContext null
                    val swirled = FilmEffects.applySwirlyBokeh(base, aperture)
                    val profile = com.example.film.FilmStockProfiles.get(com.example.model.FilmPresetId.SWIRLY_BOKEH_50MM)
                    val graded = FilmEffects.applyCurvesAndGrain(
                        swirled,
                        profile,
                        evStep = 0f,
                        flashStrength = 0f,
                        colorFlashGel = ColorFlashGel.NONE,
                        seed = System.currentTimeMillis()
                    )
                    FilmEffects.applyOpticalOverlays(graded, profile, System.currentTimeMillis())
                } ?: return@launch

                val newId = UUID.randomUUID().toString()
                val now = System.currentTimeMillis()
                val file = MediaStoreExporter.saveBitmapToAppStorage(
                    getApplication(),
                    result,
                    "swirly_copy_${newId}.jpg"
                )
                val copyPhoto = CapturedPhoto(
                    id = newId,
                    cameraId = originalPhoto.cameraId,
                    cameraName = "${originalPhoto.cameraName} f/${String.format("%.1f", aperture)}",
                    filePath = file.absolutePath,
                    originalSourcePath = originalPhoto.originalSourcePath,
                    createdAtMillis = now,
                    developProgress = 1f,
                    isDeveloping = false,
                    supportsLightbox = true,
                    swirlyAperture = aperture,
                    ratioLabel = "3:2"
                )
                photoDao.upsert(PhotoEntity.fromDomain(copyPhoto))
                MediaStoreExporter.saveToDeviceGallery(
                    getApplication(),
                    file.absolutePath,
                    "moelzCam_Swirly2_f${aperture}_$now.jpg"
                )
                _toastMessage.value = "Saved new copy (f/${String.format("%.1f", aperture)})"
                onSaved()
            } finally {
                _isProcessingShot.value = false
            }
        }
    }
}
