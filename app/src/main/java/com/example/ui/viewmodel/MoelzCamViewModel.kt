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
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CustomCameraRepository
import com.example.data.MediaStoreExporter
import com.example.data.MoelzDatabase
import com.example.data.PhotoEntity
import com.example.data.SettingsRepository
import com.example.film.FilmEffects
import com.example.film.FilmPipelineEngine
import com.example.film.FilmRollCatalog
import com.example.film.ShutterSoundEngine
import com.example.film.StandardMp4Encoder
import com.example.film.Super8Mp4Encoder
import com.example.model.CameraCatalog
import com.example.model.CameraCategory
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.model.CapturedPhoto
import com.example.model.ColorFlashGel
import com.example.model.CustomCameraProfile
import com.example.model.InsALensAttachment
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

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
    private val customCameraRepo = CustomCameraRepository(application)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow(CameraCategory.ALL)
    val selectedCategory: StateFlow<CameraCategory> = _selectedCategory.asStateFlow()

    val customProfiles: StateFlow<List<CustomCameraProfile>> = customCameraRepo.observeAll()
        .map { list ->
            FilmRollCatalog.updateCustomProfiles(list.associate { it.id to it.toFilmStockProfile() })
            list
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCameras: StateFlow<List<CameraSpec>> = customProfiles
        .map { custom -> CameraCatalog.cameras + custom.map { it.toCameraSpec() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CameraCatalog.cameras)

    val activeCameraId: StateFlow<String> = settingsRepo.activeCameraId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CameraCatalog.cameras.first().id)

    val activeCamera: StateFlow<CameraSpec> = combine(activeCameraId, allCameras) { id, cams ->
        cams.firstOrNull { it.id == id } ?: cams.first()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CameraCatalog.cameras.first())

    val favoriteCameraIds: StateFlow<Set<String>> = settingsRepo.favoriteCameraIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val filteredCameras: StateFlow<List<CameraSpec>> = combine(
        _searchQuery,
        _selectedCategory,
        favoriteCameraIds,
        allCameras
    ) { query, cat, favIds, cams ->
        val q = query.trim().lowercase()
        cams.filter { cam ->
            val matchesCat = when (cat) {
                CameraCategory.ALL -> true
                CameraCategory.FAVORITES -> cam.id in favIds
                else -> cat in cam.categories
            }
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
            CameraCatalog.cameras.associate {
                it.id to CameraControlState(
                    it.id,
                    selectedRatioIndex = if (it.id == "gr-d") 2 else 0,
                    filmRollId = if (it.id == "gr-d") "pos" else "xpro_slide"
                )
            }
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

    private val _basicVideoRecordingSeconds = MutableStateFlow<Float?>(null)
    val basicVideoRecordingSeconds: StateFlow<Float?> = _basicVideoRecordingSeconds.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _lightboxPreview = MutableStateFlow<Bitmap?>(null)
    val lightboxPreview: StateFlow<Bitmap?> = _lightboxPreview.asStateFlow()

    private var bufferedRawFrames = mutableListOf<Bitmap>()
    private var bufferedCameraId: String? = null
    private var super8Frames = mutableListOf<Deferred<ByteArray>>()
    private var basicVideoFrames = mutableListOf<Deferred<ByteArray>>()
    private var basicVideoCameraId: String? = null
    private val inFlightExports: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val renderSemaphore = Semaphore(3)
    private val exportSemaphore = Semaphore(3)

    @Volatile
    private var hardwareBokehActive: Boolean = false

    fun updateHardwareBokehActive(active: Boolean) {
        hardwareBokehActive = active
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val staleDeveloping = photoDao.observeAll().first().filter { it.isDeveloping }
            staleDeveloping.forEach { entity ->
                photoDao.updateDevelopProgress(entity.id, 1f, false)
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

    fun toggleFavoriteCamera(cameraId: String) {
        ShutterSoundEngine.playDialTick()
        viewModelScope.launch {
            settingsRepo.toggleFavoriteCamera(cameraId)
        }
    }

    fun setFilmRoll(filmRollId: String) {
        updateControls(activeCamera.value.id) { it.copy(filmRollId = filmRollId) }
    }

    private fun resolveCameraSpec(cameraId: String): CameraSpec =
        allCameras.value.firstOrNull { it.id == cameraId } ?: CameraCatalog.byId(cameraId)

    fun saveCustomCamera(profile: CustomCameraProfile, onSaved: (() -> Unit)? = null) {
        val clean = profile.normalized()
        viewModelScope.launch {
            customCameraRepo.save(clean)
            val updatedMap = customProfiles.value
                .associate { it.id to it.toFilmStockProfile() }
                .toMutableMap()
            updatedMap[clean.id] = clean.toFilmStockProfile()
            FilmRollCatalog.updateCustomProfiles(updatedMap)
            settingsRepo.setActiveCameraId(clean.id)
            _toastMessage.value = "Saved camera \"${clean.name}\""
            onSaved?.invoke()
        }
    }

    fun deleteCustomCamera(cameraId: String) {
        viewModelScope.launch {
            customCameraRepo.delete(cameraId)
            if (activeCameraId.value == cameraId) {
                settingsRepo.setActiveCameraId(CameraCatalog.cameras.first().id)
            }
            _toastMessage.value = "Deleted custom camera"
        }
    }

    fun updateControls(cameraId: String, transform: (CameraControlState) -> CameraControlState) {
        val defaultRoll = if (cameraId == "gr-d") "pos" else "xpro_slide"
        val defaultRatio = if (cameraId == "gr-d") 2 else 0
        val current = controlsByCamera.value[cameraId]
            ?: CameraControlState(cameraId, selectedRatioIndex = defaultRatio, filmRollId = defaultRoll)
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
        val defaultRoll = if (spec.id == "gr-d") "pos" else "xpro_slide"
        val defaultRatio = if (spec.id == "gr-d") 2 else 0
        val controls = controlsByCamera.value[spec.id]
            ?: CameraControlState(spec.id, selectedRatioIndex = defaultRatio, filmRollId = defaultRoll)
        val isHeavy = spec.id in setOf("503cw", "lf", "120-m7", "67")
        ShutterSoundEngine.playMechanicalShutter(isHeavyMediumFormat = isHeavy)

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
                return
            } else {
                val frames = bufferedRawFrames.toList()
                clearMultiFrameBuffer()
                viewModelScope.launch(Dispatchers.Default) {
                    renderSemaphore.withPermit {
                        val finalBitmap = when {
                            spec.id == "pen" -> FilmPipelineEngine.stitchPenDiptych(frames[0], frames[1], controls)
                            spec.id == "1234" -> FilmPipelineEngine.stitchSupersamplerStrip(frames, controls)
                            spec.id == "67" -> FilmPipelineEngine.stitchQuad67(frames, controls)
                            else -> {
                                val f1 = FilmPipelineEngine.processSingleFrame(frames[0], spec, controls, seed = System.nanoTime())
                                val f2 = FilmPipelineEngine.processSingleFrame(frames[1], spec, controls, seed = System.nanoTime() + 99)
                                FilmPipelineEngine.blendDoubleExposure(f1, f2)
                            }
                        }
                        saveProcessedPhoto(spec, controls, finalBitmap, rawSource = null)
                    }
                }
                return
            }
        }

        // Single frame processing — bounded parallel background pipeline (max 3 concurrent)
        viewModelScope.launch(Dispatchers.Default) {
            renderSemaphore.withPermit {
                val rawSourceForLightbox = if (spec.supportsSwirlyLightbox) {
                    FilmPipelineEngine.cropToAspectAndScale(rawBitmap, 1.5f, 1100)
                } else null
                val isGrDOrCustom = spec.id == "gr-d" || CustomCameraProfile.isCustomCameraId(spec.id)
                val enableGrDBokeh = isGrDOrCustom && controls.portraitMode && !controls.isSelfieFrontCamera
                val skipSoftwareBlur = hardwareBokehActive && isGrDOrCustom
                if (isGrDOrCustom && controls.portraitMode) {
                    Log.d(
                        "moelzCam_GRD",
                        "Capture PORT: spec=${spec.id}, hardwareBokehActive=$hardwareBokehActive, enableGrDBokeh=$enableGrDBokeh, skipSoftwareBlur=$skipSoftwareBlur, zoom=${controls.zoomFactor}"
                    )
                }
                val processed = FilmPipelineEngine.processSingleFrame(
                    rawBitmap,
                    spec,
                    controls,
                    skipSoftwarePortraitBlur = skipSoftwareBlur,
                    enableGrDBokeh = enableGrDBokeh
                )
                saveProcessedPhoto(spec, controls, processed, rawSource = rawSourceForLightbox)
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
        clearMultiFrameBuffer()
        viewModelScope.launch(Dispatchers.Default) {
            renderSemaphore.withPermit {
                val padded = if (frames.size >= 4) frames.take(4) else List(4) { i -> frames[i % frames.size] }
                val strip = FilmPipelineEngine.stitchSupersamplerStrip(padded, controls)
                saveProcessedPhoto(spec, controls, strip, rawSource = null)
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
            val scaled = FilmPipelineEngine.cropToAspectAndScale(
                frame,
                16f / 9f,
                Super8Mp4Encoder.OUTPUT_WIDTH
            )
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
        viewModelScope.launch(Dispatchers.Default) {
            renderSemaphore.withPermit {
                val id = UUID.randomUUID().toString()
                val now = System.currentTimeMillis()
                val mp4File = MediaStoreExporter.getVideoAppFile(getApplication(), "vid8_${id}.mp4")
                val compressed = pendingFrames.awaitAll()
                if (compressed.isEmpty()) return@withPermit

                val gradedAt: (Int) -> Bitmap? = { idx ->
                    if (idx in compressed.indices) {
                        val bytes = compressed[idx]
                        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        raw?.let {
                            val graded = FilmPipelineEngine.processSuper8GradedFrame(
                                rawFrame = it,
                                frameIndex = idx
                            )
                            it.recycle()
                            graded
                        }
                    } else null
                }

                val paths = ArrayList<String>(compressed.size)
                var currGraded: Bitmap? = gradedAt(0)
                var initialPhoto: CapturedPhoto? = null

                var mp4Writer: Super8Mp4Encoder.Writer? = null
                var writerStarted = false
                var completedEncoding = false
                var mp4Ok = false

                try {
                    if (currGraded != null) {
                        val firstFile = withContext(Dispatchers.IO) {
                            MediaStoreExporter.saveBitmapToAppStorage(
                                getApplication(),
                                currGraded!!,
                                "vid8_${id}_0.jpg"
                            )
                        }
                        paths.add(firstFile.absolutePath)

                        val draft = CapturedPhoto(
                            id = id,
                            cameraId = spec.id,
                            cameraName = spec.name,
                            filePath = firstFile.absolutePath,
                            originalSourcePath = null,
                            createdAtMillis = now,
                            developProgress = 0.2f,
                            isDeveloping = true,
                            isVideo = true,
                            videoFramePaths = listOf(firstFile.absolutePath),
                            supportsLightbox = false,
                            ratioLabel = "SUPER 8 16:9 • $fps FPS"
                        )
                        initialPhoto = draft
                        photoDao.upsert(PhotoEntity.fromDomain(draft))
                        _toastMessage.value = "VID 8 encoding MP4 (${compressed.size} frames @ $fps fps)..."

                        val w = Super8Mp4Encoder.Writer(
                            outputFile = mp4File,
                            width = Super8Mp4Encoder.OUTPUT_WIDTH,
                            height = Super8Mp4Encoder.OUTPUT_HEIGHT,
                            fps = fps,
                            context = getApplication()
                        )
                        if (w.start()) {
                            mp4Writer = w
                            writerStarted = true
                            w.writeFrame(currGraded!!)
                            if (compressed.size == 1) {
                                w.writeFrame(currGraded!!)
                            }
                        }
                    }

                    currGraded?.recycle()
                    currGraded = gradedAt(1)

                    for (idx in 1 until compressed.size) {
                        val curr = currGraded
                        if (curr != null) {
                            if (writerStarted) {
                                mp4Writer?.writeFrame(curr)
                            }
                            val file = withContext(Dispatchers.IO) {
                                MediaStoreExporter.saveBitmapToAppStorage(
                                    getApplication(),
                                    curr,
                                    "vid8_${id}_$idx.jpg"
                                )
                            }
                            paths.add(file.absolutePath)
                        }
                        currGraded?.recycle()
                        currGraded = gradedAt(idx + 1)
                    }

                    mp4Ok = if (writerStarted) (mp4Writer?.finish() == true) else false
                    completedEncoding = true
                    if (!mp4Ok && paths.isNotEmpty()) {
                        mp4Ok = Super8Mp4Encoder.encodeFromJpegFilesFallback(
                            framePaths = paths,
                            outputFile = mp4File,
                            fps = fps,
                            context = getApplication(),
                            skipSurfaceSoftwareRetry = (mp4Writer?.usedSoftwareEncoder == true)
                        )
                    }
                } finally {
                    currGraded?.recycle()
                    if (!completedEncoding && writerStarted) {
                        mp4Writer?.abort()
                    }
                    val base = initialPhoto
                    if (base != null && paths.isNotEmpty()) {
                        val completedPhoto = base.copy(
                            originalSourcePath = if (mp4Ok) mp4File.absolutePath else null,
                            developProgress = 1f,
                            isDeveloping = false,
                            videoFramePaths = paths.toList()
                        )
                        photoDao.upsert(PhotoEntity.fromDomain(completedPhoto))
                        _toastMessage.value = if (mp4Ok) {
                            "VID 8 reel ready (${paths.size} frames @ $fps fps)"
                        } else {
                            "VID 8 reel saved (${paths.size} frames)"
                        }
                        viewModelScope.launch(Dispatchers.IO) {
                            exportDevelopedMediaToDevice(completedPhoto)
                        }
                    }
                }
            }
        }
    }

    // --- GR D & Custom Camera Basic Video Recording (standalone StandardMp4Encoder) ---
    fun startBasicVideoRecording() {
        basicVideoFrames.clear()
        basicVideoCameraId = activeCamera.value.id
        _basicVideoRecordingSeconds.value = 0f
    }

    fun appendBasicVideoRawFrame(frame: Bitmap) {
        if (_basicVideoRecordingSeconds.value == null) return
        if (basicVideoFrames.size >= 450) return
        val camId = basicVideoCameraId ?: activeCamera.value.id
        val spec = resolveCameraSpec(camId)
        val controls = controlsByCamera.value[camId]
            ?: CameraControlState(camId, filmRollId = if (camId == "gr-d") "pos" else "xpro_slide")
        val ratioOption = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
        val (targetW, targetH) = StandardMp4Encoder.resolveOutputSize(ratioOption)
        val job = viewModelScope.async(Dispatchers.Default) {
            val scaled = FilmPipelineEngine.cropToAspectAndScale(
                frame,
                targetW.toFloat() / targetH.toFloat(),
                maxOf(targetW, targetH)
            )
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, baos)
            if (scaled !== frame) scaled.recycle()
            baos.toByteArray()
        }
        basicVideoFrames.add(job)
    }

    fun updateBasicVideoElapsed(seconds: Float) {
        _basicVideoRecordingSeconds.value = seconds
    }

    fun finishBasicVideoRecording() {
        val pending = basicVideoFrames.toList()
        val camId = basicVideoCameraId ?: activeCamera.value.id
        basicVideoFrames.clear()
        basicVideoCameraId = null
        _basicVideoRecordingSeconds.value = null
        if (pending.isEmpty()) return

        val spec = resolveCameraSpec(camId)
        val defaultRoll = if (camId == "gr-d") "pos" else "xpro_slide"
        val controls = controlsByCamera.value[camId] ?: CameraControlState(camId, filmRollId = defaultRoll)
        val ratioOption = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
        val profile = FilmRollCatalog.resolveProfile(spec, controls.filmRollId)
        val (outW, outH) = StandardMp4Encoder.resolveOutputSize(ratioOption)
        val fps = 20

        viewModelScope.launch(Dispatchers.Default) {
            renderSemaphore.withPermit {
                val id = UUID.randomUUID().toString()
                val now = System.currentTimeMillis()
                val mp4File = MediaStoreExporter.getVideoAppFile(getApplication(), "clip_${spec.id}_$id.mp4")
                val compressed = pending.awaitAll()
                if (compressed.isEmpty()) return@withPermit

                val toneTag = when {
                    spec.id == "gr-d" && controls.filmRollId == "hcbw" -> "HC-BW"
                    spec.id == "gr-d" -> "POS"
                    profile.isMonochrome -> "B&W"
                    else -> "CLR"
                }

                val gradedFrames = ArrayList<Bitmap>(compressed.size)
                val paths = ArrayList<String>(compressed.size)
                var initialPhoto: CapturedPhoto? = null
                var mp4Ok = false

                try {
                    compressed.forEachIndexed { idx, bytes ->
                        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@forEachIndexed
                        val graded = StandardMp4Encoder.gradeVideoFrame(
                            rawFrame = raw,
                            width = outW,
                            height = outH,
                            profile = profile,
                            evStep = controls.evStep,
                            frameIndex = idx
                        )
                        raw.recycle()
                        gradedFrames.add(graded)
                        val jpg = withContext(Dispatchers.IO) {
                            MediaStoreExporter.saveBitmapToAppStorage(
                                getApplication(),
                                graded,
                                "clip_${spec.id}_${id}_$idx.jpg"
                            )
                        }
                        paths.add(jpg.absolutePath)

                        if (initialPhoto == null) {
                            val draft = CapturedPhoto(
                                id = id,
                                cameraId = spec.id,
                                cameraName = spec.name,
                                filePath = jpg.absolutePath,
                                originalSourcePath = null,
                                createdAtMillis = now,
                                developProgress = 0.2f,
                                isDeveloping = true,
                                isVideo = true,
                                videoFramePaths = listOf(jpg.absolutePath),
                                supportsLightbox = false,
                                ratioLabel = "${ratioOption.label} • $toneTag MP4"
                            )
                            initialPhoto = draft
                            photoDao.upsert(PhotoEntity.fromDomain(draft))
                            _toastMessage.value = "${spec.name} encoding MP4..."
                        }
                    }

                    if (gradedFrames.isNotEmpty()) {
                        mp4Ok = StandardMp4Encoder.encodeBitmaps(
                            frames = gradedFrames,
                            outputFile = mp4File,
                            width = outW,
                            height = outH,
                            fps = fps
                        )
                    }
                } finally {
                    gradedFrames.forEach { if (!it.isRecycled) it.recycle() }
                    val base = initialPhoto
                    if (base != null && paths.isNotEmpty()) {
                        val completedPhoto = base.copy(
                            originalSourcePath = if (mp4Ok) mp4File.absolutePath else null,
                            developProgress = 1f,
                            isDeveloping = false,
                            videoFramePaths = paths.toList()
                        )
                        photoDao.upsert(PhotoEntity.fromDomain(completedPhoto))
                        _toastMessage.value = if (mp4Ok) {
                            "${spec.name} video ready"
                        } else {
                            "${spec.name} clip captured (${paths.size} frames)"
                        }
                        viewModelScope.launch(Dispatchers.IO) {
                            exportDevelopedMediaToDevice(completedPhoto)
                        }
                    }
                }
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
        val (file, rawPath) = withContext(Dispatchers.IO) {
            val savedFile = MediaStoreExporter.saveBitmapToAppStorage(
                getApplication(),
                finalBitmap,
                "photo_${spec.id}_$id.jpg"
            )
            val savedRawPath = if (rawSource != null) {
                MediaStoreExporter.saveBitmapToAppStorage(
                    getApplication(),
                    rawSource,
                    "raw_${spec.id}_$id.jpg"
                ).absolutePath
            } else null
            savedFile to savedRawPath
        }

        val ratio = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }.label
        val photo = CapturedPhoto(
            id = id,
            cameraId = spec.id,
            cameraName = spec.name,
            filePath = file.absolutePath,
            originalSourcePath = rawPath,
            createdAtMillis = now,
            developProgress = 1f,
            isDeveloping = false,
            isVideo = false,
            supportsLightbox = spec.supportsSwirlyLightbox && rawPath != null,
            swirlyAperture = 1.5f,
            ratioLabel = ratio
        )
        photoDao.upsert(PhotoEntity.fromDomain(photo))
        _toastMessage.value = "${spec.name} saved to Darkroom Album"
        viewModelScope.launch(Dispatchers.IO) {
            exportDevelopedMediaToDevice(photo)
        }
    }

    fun deletePhoto(photo: CapturedPhoto) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(photo.filePath).delete() }
            photo.originalSourcePath?.let { runCatching { File(it).delete() } }
            photo.videoFramePaths.forEach { runCatching { File(it).delete() } }
            photoDao.deleteById(photo.id)
        }
    }

    private suspend fun ensureSuper8Mp4File(photo: CapturedPhoto): File? {
        if (!photo.isVideo) return null
        photo.originalSourcePath?.let { path ->
            val existing = File(path)
            if (existing.exists() && existing.length() > 0L) return existing
        }
        if (photo.cameraId != "vid-8") return null
        val fallbackFile = MediaStoreExporter.getVideoAppFile(getApplication(), "vid8_${photo.id}.mp4")
        if (fallbackFile.exists() && fallbackFile.length() > 0L) {
            photoDao.upsert(PhotoEntity.fromDomain(photo.copy(originalSourcePath = fallbackFile.absolutePath)))
            return fallbackFile
        }
        if (photo.videoFramePaths.isEmpty()) return null
        val fps = if (photo.ratioLabel.contains("24")) 24 else 18
        val encoded = withContext(Dispatchers.Default) {
            Super8Mp4Encoder.encodeFromJpegFiles(
                framePaths = photo.videoFramePaths,
                outputFile = fallbackFile,
                fps = fps,
                context = getApplication()
            )
        }
        if (!encoded) return null
        photoDao.upsert(PhotoEntity.fromDomain(photo.copy(originalSourcePath = fallbackFile.absolutePath)))
        return fallbackFile
    }

    private suspend fun exportDevelopedMediaToDevice(photo: CapturedPhoto) {
        if (!inFlightExports.add(photo.id)) return
        try {
            exportSemaphore.withPermit {
                val safeName = photo.cameraName.replace(Regex("[^A-Za-z0-9_-]"), "_")
                val saved = if (photo.isVideo) {
                    val mp4File = ensureSuper8Mp4File(photo) ?: return@withPermit
                    MediaStoreExporter.saveVideoToDeviceGallery(
                        getApplication(),
                        mp4File.absolutePath,
                        "moelzCam_${safeName}_${photo.createdAtMillis}.mp4"
                    )
                } else {
                    MediaStoreExporter.saveToDeviceGallery(
                        getApplication(),
                        photo.filePath,
                        "moelzCam_${safeName}_${photo.createdAtMillis}.jpg"
                    )
                }
                if (saved) photoDao.markSavedToDevice(photo.id)
            }
        } finally {
            inFlightExports.remove(photo.id)
        }
    }

    fun savePhotoToDevice(photo: CapturedPhoto) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!inFlightExports.add(photo.id)) return@launch
            try {
                exportSemaphore.withPermit {
                    val safeName = photo.cameraName.replace(Regex("[^A-Za-z0-9_-]"), "_")
                    val uniqueSuffix = System.currentTimeMillis()
                    if (photo.isVideo) {
                        val hasExistingMp4 = photo.originalSourcePath?.let { File(it).let { f -> f.exists() && f.length() > 0L } } == true
                        if (!hasExistingMp4) {
                            _toastMessage.value = "Encoding Super 8 MP4 video..."
                        }
                        val mp4File = ensureSuper8Mp4File(photo)
                        val ok = if (mp4File != null) {
                            MediaStoreExporter.saveVideoToDeviceGallery(
                                getApplication(),
                                mp4File.absolutePath,
                                "moelzCam_${safeName}_${uniqueSuffix}.mp4"
                            )
                        } else false

                        if (ok) {
                            photoDao.markSavedToDevice(photo.id)
                            _toastMessage.value = "Saved video to Movies/moelzCam"
                            withContext(Dispatchers.Main) {
                                android.widget.Toast.makeText(
                                    getApplication(),
                                    "Saved video to Movies/moelzCam",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        } else {
                            _toastMessage.value = "Could not save video to device gallery"
                            withContext(Dispatchers.Main) {
                                android.widget.Toast.makeText(
                                    getApplication(),
                                    "Could not save video to device gallery",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    } else {
                        val ok = MediaStoreExporter.saveToDeviceGallery(
                            getApplication(),
                            photo.filePath,
                            "moelzCam_${safeName}_${uniqueSuffix}.jpg"
                        )
                        if (ok) {
                            photoDao.markSavedToDevice(photo.id)
                            _toastMessage.value = "Saved to Pictures/moelzCam"
                            withContext(Dispatchers.Main) {
                                android.widget.Toast.makeText(
                                    getApplication(),
                                    "Saved to Pictures/moelzCam",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        } else {
                            _toastMessage.value = "Could not save to device gallery"
                            withContext(Dispatchers.Main) {
                                android.widget.Toast.makeText(
                                    getApplication(),
                                    "Could not save to device gallery",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
            } finally {
                inFlightExports.remove(photo.id)
            }
        }
    }

    fun sharePhoto(photo: CapturedPhoto) {
        if (!photo.isVideo) {
            MediaStoreExporter.sharePhoto(getApplication(), photo.filePath, photo.cameraName, isVideo = false)
            return
        }
        viewModelScope.launch {
            val mp4File = ensureSuper8Mp4File(photo)
            if (mp4File != null) {
                MediaStoreExporter.sharePhoto(getApplication(), mp4File.absolutePath, photo.cameraName, isVideo = true)
            } else {
                _toastMessage.value = "Could not prepare Super 8 MP4 video"
            }
        }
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
