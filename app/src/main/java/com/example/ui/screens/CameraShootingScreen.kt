package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.film.FilmRollCatalog
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.model.CustomCameraMode
import com.example.model.CustomCameraProfile
import com.example.ui.components.AnalogViewfinderBox
import com.example.ui.components.Brownie620BBody
import com.example.ui.components.Camera135ABody
import com.example.ui.components.Camera135M6Body
import com.example.ui.components.Camera135TCBody
import com.example.ui.components.Camera135ZoomBody
import com.example.ui.components.Camera67Body
import com.example.ui.components.CameraBodyGrD
import com.example.ui.components.HappinessScreen
import com.example.ui.components.CameraCaptureBridge
import com.example.ui.components.Fr2DisposableBody
import com.example.ui.components.FunsaverScreen
import com.example.ui.components.HappinessBody
import com.example.ui.components.Hasselblad503CWBody
import com.example.ui.components.InsABody
import com.example.ui.components.LargeFormatWetPlateBody
import com.example.ui.components.M7Body
import com.example.ui.components.MiniluxBody
import com.example.ui.components.PenHalfFrameBody
import com.example.ui.components.Supersampler1234Body
import com.example.ui.components.Swirly2Body
import com.example.ui.components.Vid8Super8ScreenBody
import com.example.ui.components.Wide17Body
import com.example.ui.theme.DarkroomBlack
import com.example.ui.theme.DarkroomSurface
import com.example.ui.theme.DarkroomTextPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ShutterRed
import com.example.ui.viewmodel.MultiFrameBufferUi
import kotlinx.coroutines.delay

@Composable
fun CameraShootingScreen(
    spec: CameraSpec,
    controls: CameraControlState,
    developingCount: Int,
    isProcessingShot: Boolean,
    multiFrameBuffer: MultiFrameBufferUi?,
    super8RecordingSeconds: Float?,
    customProfile: CustomCameraProfile? = null,
    basicVideoRecordingSeconds: Float? = null,
    toastMessage: String?,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onRawPhotoCaptured: (android.graphics.Bitmap) -> Unit,
    onSupersamplerBurstFrames: (List<android.graphics.Bitmap>) -> Unit,
    onStartSuper8: () -> Unit,
    onAppendSuper8Frame: (android.graphics.Bitmap) -> Unit,
    onUpdateSuper8Elapsed: (Float) -> Unit,
    onFinishSuper8: () -> Unit,
    onStartBasicVideo: () -> Unit = {},
    onAppendBasicVideoFrame: (android.graphics.Bitmap) -> Unit = {},
    onUpdateBasicVideoElapsed: (Float) -> Unit = {},
    onFinishBasicVideo: () -> Unit = {},
    onImportPhotoUri: (Uri) -> Unit,
    onGenerateSampleScene: () -> android.graphics.Bitmap,
    onOpenLibrary: () -> Unit,
    onOpenGallery: () -> Unit,
    onClearToast: () -> Unit,
    onHardwareBokehStateChanged: (Boolean) -> Unit = {}
) {
    BackHandler { onOpenLibrary() }

    val isGrDOrCustom = spec.id == "gr-d" || CustomCameraProfile.isCustomCameraId(spec.id)
    var isBasicVideoMode by remember(spec.id, customProfile?.defaultMode) {
        mutableStateOf(customProfile?.defaultMode == CustomCameraMode.VIDEO)
    }

    var captureBridge by remember { mutableStateOf<CameraCaptureBridge?>(null) }
    var showShutterFlash by remember { mutableStateOf(false) }
    var showFrontScreenFlash by remember { mutableStateOf(false) }
    var vid8MinZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableStateOf(1.0f) }
    var vid8MaxZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableStateOf(2.5f) }
    var grDMinZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(1.0f) }
    var grDMaxZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(5.0f) }
    var grDBokehActive by remember(spec.id, controls.isSelfieFrontCamera) { mutableStateOf(false) }
    var grDLiveEv by remember(spec.id, controls.evStep) { mutableFloatStateOf(controls.evStep) }
    var grDLiveZoom by remember(spec.id, controls.zoomFactor) { mutableFloatStateOf(controls.zoomFactor) }
    var grDLiveSat by remember(spec.id, controls.grSatLevel) { mutableIntStateOf(controls.grSatLevel) }
    var grDLiveCon by remember(spec.id, controls.grConLevel) { mutableIntStateOf(controls.grConLevel) }
    var grDLiveShd by remember(spec.id, controls.grShdLevel) { mutableIntStateOf(controls.grShdLevel) }
    var cam67MinZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(1.0f) }
    var cam67MaxZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(5.0f) }
    var cam67MinEv by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(-2.0f) }
    var cam67MaxEv by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(2.0f) }
    var cam67EvStep by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(0.3f) }

    LaunchedEffect(grDBokehActive, isGrDOrCustom) {
        onHardwareBokehStateChanged(isGrDOrCustom && grDBokehActive)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let(onImportPhotoUri) }
    )

    // Auto-clear toast
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2300L)
            onClearToast()
        }
    }

    // Super 8 15s recording ticker at selected 18 or 24 fps
    LaunchedEffect(super8RecordingSeconds != null) {
        if (super8RecordingSeconds != null) {
            val fps = if (controls.super8Fps == 24) 24 else 18
            val framePeriodMs = 1000L / fps
            val start = System.currentTimeMillis()
            var nextFrameAt = start
            while (true) {
                val now = System.currentTimeMillis()
                val elapsed = (now - start) / 1000f
                if (elapsed >= 15.0f) {
                    onFinishSuper8()
                    break
                }
                onUpdateSuper8Elapsed(elapsed)
                if (now >= nextFrameAt) {
                    captureBridge?.grabFrame()?.let(onAppendSuper8Frame)
                    nextFrameAt += framePeriodMs
                    if (nextFrameAt < now) nextFrameAt = now + framePeriodMs
                }
                delay(8L)
            }
        }
    }

    // GR D & Custom Camera MP4 video ticker (20 fps, max 20s clip for responsive encoding)
    LaunchedEffect(basicVideoRecordingSeconds != null) {
        if (basicVideoRecordingSeconds != null) {
            val framePeriodMs = 50L
            val start = System.currentTimeMillis()
            var nextFrameAt = start
            val maxClipSec = if (spec.id == "happiness") 15.0f else 20.0f
            while (true) {
                val now = System.currentTimeMillis()
                val elapsed = (now - start) / 1000f
                if (elapsed >= maxClipSec) {
                    onFinishBasicVideo()
                    break
                }
                onUpdateBasicVideoElapsed(elapsed)
                if (now >= nextFrameAt) {
                    captureBridge?.grabFrame()?.let(onAppendBasicVideoFrame)
                    nextFrameAt += framePeriodMs
                    if (nextFrameAt < now) nextFrameAt = now + framePeriodMs
                }
                delay(10L)
            }
        }
    }

    val triggerShutter = {
        if (!isProcessingShot) {
            if (controls.isSelfieFrontCamera && controls.flashEnabled) {
                showFrontScreenFlash = true
            } else {
                showShutterFlash = true
            }
            val bridge = captureBridge
            if (bridge != null) {
                bridge.capturePhoto { bmp -> onRawPhotoCaptured(bmp) }
            } else {
                onRawPhotoCaptured(onGenerateSampleScene())
            }
        }
    }

    LaunchedEffect(showShutterFlash) {
        if (showShutterFlash) {
            delay(110L)
            showShutterFlash = false
        }
    }

    LaunchedEffect(showFrontScreenFlash) {
        if (showFrontScreenFlash) {
            delay(350L)
            showFrontScreenFlash = false
        }
    }

    if (spec.id == "vid-8") {
        Box(modifier = Modifier.fillMaxSize()) {
            val vid8ViewfinderSlot: @Composable (Modifier) -> Unit = { vfMod ->
                AnalogViewfinderBox(
                    spec = spec,
                    controls = controls,
                    modifier = vfMod,
                    cornerRadiusDp = 3f,
                    onZoomRangeChanged = { minZ, maxZ ->
                        vid8MinZoom = minZ
                        vid8MaxZoom = maxZ
                    },
                    onBridgeReady = { captureBridge = it },
                    sampleFallback = onGenerateSampleScene
                )
            }

            Vid8Super8ScreenBody(
                isRecording = super8RecordingSeconds != null,
                recordingDurationSec = super8RecordingSeconds ?: 0f,
                selectedFps = if (controls.super8Fps == 24) 24 else 18,
                zoomRatio = controls.zoomFactor.coerceIn(vid8MinZoom, vid8MaxZoom),
                minZoomRatio = vid8MinZoom,
                maxZoomRatio = vid8MaxZoom,
                isFrontCamera = controls.isSelfieFrontCamera,
                developingCount = developingCount,
                onBack = onOpenLibrary,
                onImportMedia = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSwitchCamera = {
                    onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) }
                },
                onOpenGallery = onOpenGallery,
                onSelectFps = { fps ->
                    if (super8RecordingSeconds == null) {
                        onUpdateControls { it.copy(super8Fps = fps) }
                    }
                },
                onZoomChange = { nextZoom ->
                    onUpdateControls { it.copy(zoomFactor = nextZoom.coerceIn(vid8MinZoom, vid8MaxZoom)) }
                },
                onToggleRecord = {
                    if (super8RecordingSeconds == null) onStartSuper8() else onFinishSuper8()
                },
                viewfinder = vid8ViewfinderSlot
            )

            AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 116.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
        return
    }

    if (isGrDOrCustom) {
        val enableGrDBokeh = controls.portraitMode &&
            !isBasicVideoMode &&
            !controls.isSelfieFrontCamera

        LaunchedEffect(enableGrDBokeh) {
            if (enableGrDBokeh && grDLiveZoom < 1.0f) {
                grDLiveZoom = 1.0f
                onUpdateControls { it.copy(zoomFactor = 1.0f) }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val grDViewfinderSlot: @Composable (Modifier) -> Unit = { vfMod ->
                AnalogViewfinderBox(
                    spec = spec,
                    controls = controls,
                    modifier = vfMod,
                    enableTapToFocus = true,
                    showEvSlider = true,
                    enableHardwareEv = true,
                    evValue = grDLiveEv,
                    onEvChange = { newEv ->
                        grDLiveEv = newEv
                        onUpdateControls { it.copy(evStep = newEv) }
                    },
                    applyLiveFilterPreview = true,
                    onZoomRangeChanged = { minZ, maxZ ->
                        grDMinZoom = minZ
                        grDMaxZoom = maxZ
                    },
                    enableBokehExtension = enableGrDBokeh,
                    maxZoomCap = 10.0f,
                    zoomOverride = if (enableGrDBokeh) {
                        grDLiveZoom.coerceIn(maxOf(1.0f, grDMinZoom), maxOf(1.0f, grDMaxZoom))
                    } else {
                        grDLiveZoom.coerceIn(grDMinZoom, grDMaxZoom)
                    },
                    onBokehStateChanged = { active ->
                        grDBokehActive = active
                        onHardwareBokehStateChanged(active)
                    },
                    grSatLevel = grDLiveSat,
                    grConLevel = grDLiveCon,
                    grShdLevel = grDLiveShd,
                    onBridgeReady = { captureBridge = it },
                    sampleFallback = onGenerateSampleScene
                )
            }

            CameraBodyGrD(
                spec = spec,
                controls = controls,
                customProfile = customProfile,
                isVideoMode = isBasicVideoMode,
                recordingSeconds = basicVideoRecordingSeconds,
                evValue = grDLiveEv,
                zoomValue = grDLiveZoom.coerceIn(grDMinZoom, grDMaxZoom),
                satValue = grDLiveSat,
                conValue = grDLiveCon,
                shdValue = grDLiveShd,
                minZoomRatio = grDMinZoom,
                maxZoomRatio = grDMaxZoom,
                isBokehActive = grDBokehActive && enableGrDBokeh,
                developingCount = developingCount,
                onBack = onOpenLibrary,
                onImportMedia = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSwitchCamera = {
                    onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) }
                },
                onOpenGallery = onOpenGallery,
                showTopBar = true,
                onSelectVideoMode = { isBasicVideoMode = it },
                onEvPreviewChange = { nextEv -> grDLiveEv = nextEv },
                onEvCommit = { nextEv ->
                    grDLiveEv = nextEv
                    onUpdateControls { it.copy(evStep = nextEv) }
                },
                onZoomPreviewChange = { nextZoom ->
                    grDLiveZoom = nextZoom.coerceIn(grDMinZoom, grDMaxZoom)
                },
                onZoomCommit = { nextZoom ->
                    val clamped = nextZoom.coerceIn(grDMinZoom, grDMaxZoom)
                    grDLiveZoom = clamped
                    onUpdateControls { it.copy(zoomFactor = clamped) }
                },
                onSatPreviewChange = { nextSat ->
                    grDLiveSat = nextSat.coerceIn(-5, 5)
                },
                onSatCommit = { nextSat ->
                    val clamped = nextSat.coerceIn(-5, 5)
                    grDLiveSat = clamped
                    onUpdateControls { it.copy(grSatLevel = clamped) }
                },
                onConPreviewChange = { nextCon ->
                    grDLiveCon = nextCon.coerceIn(-5, 5)
                },
                onConCommit = { nextCon ->
                    val clamped = nextCon.coerceIn(-5, 5)
                    grDLiveCon = clamped
                    onUpdateControls { it.copy(grConLevel = clamped) }
                },
                onShdPreviewChange = { nextShd ->
                    grDLiveShd = nextShd.coerceIn(-5, 5)
                },
                onShdCommit = { nextShd ->
                    val clamped = nextShd.coerceIn(-5, 5)
                    grDLiveShd = clamped
                    onUpdateControls { it.copy(grShdLevel = clamped) }
                },
                onUpdateControls = onUpdateControls,
                onShutterPhoto = triggerShutter,
                onToggleVideoRecord = {
                    if (basicVideoRecordingSeconds == null) onStartBasicVideo() else onFinishBasicVideo()
                },
                viewfinder = grDViewfinderSlot
            )

            AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 116.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = showShutterFlash,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
            }
        }
        return
    }

    if (spec.id == "happiness") {
        var happyMinZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(1.0f) }
        var happyMaxZoom by remember(spec.id, controls.isSelfieFrontCamera) { mutableFloatStateOf(4.0f) }
        var happyLiveEv by remember(spec.id, controls.evStep) { mutableFloatStateOf(controls.evStep) }
        var happyLiveZoom by remember(spec.id, controls.zoomFactor) { mutableFloatStateOf(controls.zoomFactor) }

        Box(modifier = Modifier.fillMaxSize()) {
            val happyViewfinderSlot: @Composable (Modifier) -> Unit = { vfMod ->
                AnalogViewfinderBox(
                    spec = spec,
                    controls = controls,
                    modifier = vfMod,
                    enableTapToFocus = true,
                    showEvSlider = true,
                    enableHardwareEv = true,
                    evValue = happyLiveEv,
                    onEvChange = { newEv ->
                        happyLiveEv = newEv
                        onUpdateControls { it.copy(evStep = newEv) }
                    },
                    applyLiveFilterPreview = true,
                    onZoomRangeChanged = { minZ, maxZ ->
                        happyMinZoom = minZ
                        happyMaxZoom = maxZ
                    },
                    maxZoomCap = 4.0f,
                    zoomOverride = happyLiveZoom.coerceIn(happyMinZoom, happyMaxZoom),
                    cornerRadiusDp = 3f,
                    focusAccentColor = Color(0xFFB89F5D),
                    onBridgeReady = { captureBridge = it },
                    sampleFallback = onGenerateSampleScene
                )
            }

            HappinessScreen(
                controls = controls,
                isVideoMode = isBasicVideoMode,
                recordingSeconds = basicVideoRecordingSeconds,
                evValue = happyLiveEv,
                zoomValue = happyLiveZoom.coerceIn(happyMinZoom, happyMaxZoom),
                minZoomRatio = happyMinZoom,
                maxZoomRatio = happyMaxZoom,
                developingCount = developingCount,
                onBack = onOpenLibrary,
                onImportMedia = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSwitchCamera = {
                    onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) }
                },
                onOpenGallery = onOpenGallery,
                onSelectVideoMode = { isBasicVideoMode = it },
                onEvChange = { nextEv ->
                    happyLiveEv = nextEv
                    onUpdateControls { it.copy(evStep = nextEv) }
                },
                onZoomChange = { nextZoom ->
                    val clamped = nextZoom.coerceIn(happyMinZoom, happyMaxZoom)
                    happyLiveZoom = clamped
                    onUpdateControls { it.copy(zoomFactor = clamped) }
                },
                onShutterPhoto = triggerShutter,
                onToggleVideoRecord = {
                    if (basicVideoRecordingSeconds == null) onStartBasicVideo() else onFinishBasicVideo()
                },
                viewfinder = happyViewfinderSlot
            )

            AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 116.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = showShutterFlash,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.52f)))
            }
        }
        return
    }

    if (spec.id == "fr2") {
        var funsaverEv by remember(spec.id, controls.evStep) { mutableFloatStateOf(controls.evStep) }
        var funsaverShotCount by remember(spec.id) { mutableIntStateOf(0) }

        val triggerFunsaverShutter = {
            if (!isProcessingShot) {
                funsaverShotCount += 1
                triggerShutter()
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val funsaverViewfinderSlot: @Composable (Modifier) -> Unit = { vfMod ->
                AnalogViewfinderBox(
                    spec = spec,
                    controls = controls,
                    modifier = vfMod,
                    enableTapToFocus = true,
                    showEvSlider = true,
                    enableHardwareEv = true,
                    evValue = funsaverEv,
                    onEvChange = { newEv ->
                        funsaverEv = newEv
                        onUpdateControls { it.copy(evStep = newEv) }
                    },
                    applyLiveFilterPreview = true,
                    cornerRadiusDp = 6f,
                    focusAccentColor = Color(0xFFF2C94C),
                    onBridgeReady = { captureBridge = it },
                    sampleFallback = onGenerateSampleScene
                )
            }

            FunsaverScreen(
                controls = controls,
                developingCount = developingCount,
                shotCounter = funsaverShotCount,
                onBack = onOpenLibrary,
                onImportMedia = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onSwitchCamera = {
                    onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) }
                },
                onOpenGallery = onOpenGallery,
                onUpdateControls = onUpdateControls,
                onShutterPhoto = triggerFunsaverShutter,
                viewfinder = funsaverViewfinderSlot
            )

            AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 122.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = showShutterFlash,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.52f)))
            }

            AnimatedVisibility(
                visible = showFrontScreenFlash,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFFFDF4E3).copy(alpha = 0.96f)))
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomBlack)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
    ) {
        // Top Indicator Bar: Active Camera Name + Library + Import Photo + Flip + Gallery
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkroomSurface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onOpenLibrary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("camera_top_library_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_camera_library),
                        tint = DarkroomTextPrimary
                    )
                }
                Column {
                    val activeRoll = remember(spec.id, controls.filmRollId) {
                        FilmRollCatalog.resolveRoll(spec.id, controls.filmRollId)
                    }
                    Text(
                        text = spec.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = DarkroomTextPrimary
                    )
                    Text(
                        text = activeRoll?.name ?: spec.filmLabel,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = Color(0xFFA09E97)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("import_photo_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddPhotoAlternate,
                        contentDescription = stringResource(R.string.cd_import_photo),
                        tint = DarkroomTextPrimary
                    )
                }

                IconButton(
                    onClick = { onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) } },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("flip_camera_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FlipCameraAndroid,
                        contentDescription = stringResource(R.string.cd_flip_camera),
                        tint = DarkroomTextPrimary
                    )
                }

                IconButton(
                    onClick = onOpenGallery,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("camera_top_gallery_btn")
                ) {
                    BadgedBox(
                        badge = {
                            if (developingCount > 0) {
                                Badge(containerColor = ShutterRed, contentColor = Color.White) {
                                    Text(developingCount.toString(), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = stringResource(R.string.cd_gallery),
                            tint = DarkroomTextPrimary
                        )
                    }
                }
            }
        }

        // Full-bleed physical camera body UI
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val enableGrDBokeh = isGrDOrCustom &&
                controls.portraitMode &&
                !isBasicVideoMode &&
                !controls.isSelfieFrontCamera

            val isCamera67 = spec.id == "67"
            val viewfinderSlot: @Composable (Modifier) -> Unit = { vfMod ->
                AnalogViewfinderBox(
                    spec = spec,
                    controls = controls,
                    modifier = vfMod,
                    isCircularFisheye = (spec.id == "ins-a" && controls.insALens.name == "FISHEYE"),
                    isGroundGlass = spec.id == "lf",
                    isWaistFinder = spec.id == "503cw",
                    isOpticalRangefinder = spec.id == "135-tc" && !controls.isLcdViewfinder,
                    enableTapToFocus = isGrDOrCustom,
                    showEvSlider = isGrDOrCustom,
                    enableHardwareEv = isGrDOrCustom || isCamera67,
                    evValue = if (isGrDOrCustom) grDLiveEv else controls.evStep,
                    onEvChange = if (isGrDOrCustom) {
                        { newEv ->
                            grDLiveEv = newEv
                            onUpdateControls { it.copy(evStep = newEv) }
                        }
                    } else null,
                    onExposureRangeChanged = if (isCamera67) {
                        { minE, maxE, stepE ->
                            cam67MinEv = minE
                            cam67MaxEv = maxE
                            cam67EvStep = stepE
                        }
                    } else null,
                    showScanFramePreview = isCamera67 && controls.isFrameEnabled,
                    applyLiveFilterPreview = isGrDOrCustom || spec.id == "fr2" || spec.id == "wide-17",
                    onWaistFinderToggle = {
                        onUpdateControls { it.copy(waistFinderOpen = !it.waistFinderOpen) }
                    },
                    onZoomRangeChanged = when {
                        isGrDOrCustom -> { minZ, maxZ ->
                            grDMinZoom = minZ
                            grDMaxZoom = maxZ
                        }
                        isCamera67 -> { minZ, maxZ ->
                            cam67MinZoom = minZ
                            cam67MaxZoom = maxZ
                        }
                        else -> null
                    },
                    enableBokehExtension = enableGrDBokeh,
                    maxZoomCap = if (isGrDOrCustom || isCamera67) 10.0f else 4.0f,
                    zoomOverride = if (isGrDOrCustom) grDLiveZoom.coerceIn(grDMinZoom, grDMaxZoom) else null,
                    onBokehStateChanged = if (isGrDOrCustom) {
                        { active ->
                            grDBokehActive = active
                            onHardwareBokehStateChanged(active)
                        }
                    } else null,
                    onBridgeReady = { captureBridge = it },
                    sampleFallback = onGenerateSampleScene
                )
            }

            when {
                spec.id == "wide-17" -> Wide17Body(spec, controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "120-m7" -> M7Body(spec, controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "67" -> Camera67Body(
                    spec = spec,
                    controls = controls,
                    onUpdateControls = onUpdateControls,
                    onShutter = triggerShutter,
                    viewfinder = viewfinderSlot,
                    minZoomRatio = cam67MinZoom,
                    maxZoomRatio = cam67MaxZoom,
                    minEv = cam67MinEv,
                    maxEv = cam67MaxEv,
                    evStepSize = cam67EvStep
                )
                spec.id == "503cw" -> Hasselblad503CWBody(controls, onUpdateControls, onOpenLibrary, triggerShutter, viewfinderSlot)
                spec.id == "happiness" -> HappinessBody(triggerShutter, viewfinderSlot)
                spec.id == "lf" -> LargeFormatWetPlateBody(onOpenLibrary, onOpenGallery, triggerShutter, viewfinderSlot)
                spec.id == "135-a" -> Camera135ABody(controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "minilux" -> MiniluxBody(controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "135-m6" -> Camera135M6Body(controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "135-tc" -> Camera135TCBody(controls, onUpdateControls, onOpenLibrary, triggerShutter, viewfinderSlot)
                spec.id == "135-zoom" -> Camera135ZoomBody(controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "pen" -> PenHalfFrameBody(multiFrameBuffer?.capturedCount ?: 0, triggerShutter, viewfinderSlot)
                spec.id == "620-b" -> Brownie620BBody(triggerShutter, viewfinderSlot)
                spec.id == "ins-a" -> InsABody(controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "1234" -> Supersampler1234Body(isProcessingShot, captureBridge, onSupersamplerBurstFrames, viewfinderSlot)
                spec.id == "swirly-2" -> Swirly2Body(onOpenLibrary, onOpenGallery, triggerShutter, viewfinderSlot)
                spec.id == "fr2" -> Fr2DisposableBody(controls, onUpdateControls, triggerShutter, viewfinderSlot)
                else -> Wide17Body(spec, controls, onUpdateControls, triggerShutter, viewfinderSlot)
            }

            // Multi-frame indicator badge (Pen 1/2, MX 1/2, 67 4-in-1)
            if (multiFrameBuffer != null && multiFrameBuffer.cameraId == spec.id) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ShutterRed,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Text(
                        text = multiFrameBuffer.label,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Developing / Capture Toast overlay
            androidx.compose.animation.AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 94.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // Mechanical shutter blackout flash
            androidx.compose.animation.AnimatedVisibility(
                visible = showShutterFlash,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
            }

            // Front screen flash (0.35s warm-white pulse for selfie captures with FLASH ON)
            androidx.compose.animation.AnimatedVisibility(
                visible = showFrontScreenFlash,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFFFDF4E3).copy(alpha = 0.96f)))
            }
        }
    }
}
