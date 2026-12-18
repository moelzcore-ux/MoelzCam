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
import com.example.ui.components.CameraCaptureBridge
import com.example.ui.components.Fr2DisposableBody
import com.example.ui.components.HappinessBody
import com.example.ui.components.Hasselblad503CWBody
import com.example.ui.components.InsABody
import com.example.ui.components.LargeFormatWetPlateBody
import com.example.ui.components.M7Body
import com.example.ui.components.MiniluxBody
import com.example.ui.components.PenHalfFrameBody
import com.example.ui.components.Supersampler1234Body
import com.example.ui.components.Swirly2Body
import com.example.ui.components.Vid8Super8Body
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
    onClearToast: () -> Unit
) {
    BackHandler { onOpenLibrary() }

    val isGrDOrCustom = spec.id == "gr-d" || CustomCameraProfile.isCustomCameraId(spec.id)
    var isBasicVideoMode by remember(spec.id, customProfile?.defaultMode) {
        mutableStateOf(customProfile?.defaultMode == CustomCameraMode.VIDEO)
    }

    var captureBridge by remember { mutableStateOf<CameraCaptureBridge?>(null) }
    var showShutterFlash by remember { mutableStateOf(false) }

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
            while (true) {
                val now = System.currentTimeMillis()
                val elapsed = (now - start) / 1000f
                if (elapsed >= 20.0f) {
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
            showShutterFlash = true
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
                    evValue = controls.evStep,
                    onEvChange = if (isGrDOrCustom) {
                        { newEv -> onUpdateControls { it.copy(evStep = newEv) } }
                    } else null,
                    applyLiveFilterPreview = isGrDOrCustom,
                    onWaistFinderToggle = {
                        onUpdateControls { it.copy(waistFinderOpen = !it.waistFinderOpen) }
                    },
                    onBridgeReady = { captureBridge = it },
                    sampleFallback = onGenerateSampleScene
                )
            }

            when {
                spec.id == "wide-17" -> Wide17Body(spec, controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "120-m7" -> M7Body(spec, controls, onUpdateControls, triggerShutter, viewfinderSlot)
                spec.id == "67" -> Camera67Body(spec, controls, onUpdateControls, triggerShutter, viewfinderSlot)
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
                spec.id == "fr2" -> Fr2DisposableBody(triggerShutter, viewfinderSlot)
                spec.id == "vid-8" -> Vid8Super8Body(
                    controls = controls,
                    recordingSeconds = super8RecordingSeconds,
                    onUpdateControls = onUpdateControls,
                    onToggleRecord = {
                        if (super8RecordingSeconds == null) onStartSuper8() else onFinishSuper8()
                    },
                    viewfinder = viewfinderSlot
                )
                isGrDOrCustom -> CameraBodyGrD(
                    spec = spec,
                    controls = controls,
                    customProfile = customProfile,
                    isVideoMode = isBasicVideoMode,
                    recordingSeconds = basicVideoRecordingSeconds,
                    onSelectVideoMode = { isBasicVideoMode = it },
                    onUpdateControls = onUpdateControls,
                    onShutterPhoto = triggerShutter,
                    onToggleVideoRecord = {
                        if (basicVideoRecordingSeconds == null) onStartBasicVideo() else onFinishBasicVideo()
                    },
                    viewfinder = viewfinderSlot
                )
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
        }
    }
}
