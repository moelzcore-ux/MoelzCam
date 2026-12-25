package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader as AndroidShader
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.film.FilmEffects
import com.example.film.FilmRollCatalog
import com.example.film.FilmStockProfiles
import com.example.film.Fr2DisposableTone
import com.example.film.GrDPositiveTone
import com.example.film.HappinessVintageTone
import com.example.film.InsAPolaroidTone
import com.example.film.Portra67Tone
import com.example.film.SpecialEdgeStyle
import com.example.film.Vision500TTone
import com.example.film.Wide17OpticalTone
import com.example.model.AspectRatioOption
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.model.CustomCameraProfile
import com.example.ui.theme.CormorantGaramondFamily
import com.example.ui.theme.DarkroomBlack
import com.example.ui.theme.DarkroomTextMuted
import com.example.ui.theme.DarkroomTextPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ShutterRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

class CameraCaptureBridge(
    private val onCaptureFullRes: ((Bitmap) -> Unit) -> Unit,
    private val onGrabPreviewFrame: () -> Bitmap?
) {
    fun capturePhoto(onResult: (Bitmap) -> Unit) = onCaptureFullRes(onResult)
    fun grabFrame(): Bitmap? = onGrabPreviewFrame()
}

@Composable
fun rememberCameraCaptureBridge(
    cameraController: LifecycleCameraController?,
    previewViewRef: PreviewView?,
    isFrontCamera: Boolean,
    hasPermission: Boolean,
    sampleFallback: () -> Bitmap
): CameraCaptureBridge {
    val context = LocalContext.current
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    return remember(cameraController, previewViewRef, isFrontCamera, hasPermission) {
        CameraCaptureBridge(
            onCaptureFullRes = { onResult ->
                if (hasPermission && cameraController != null) {
                    runCatching {
                        cameraController.takePicture(
                            executor,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val bmp = imageProxyToBitmap(image, isFrontCamera)
                                    image.close()
                                    ContextCompat.getMainExecutor(context).execute {
                                        onResult(bmp ?: previewViewRef?.bitmap ?: sampleFallback())
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    ContextCompat.getMainExecutor(context).execute {
                                        onResult(previewViewRef?.bitmap ?: sampleFallback())
                                    }
                                }
                            }
                        )
                    }.onFailure {
                        onResult(previewViewRef?.bitmap ?: sampleFallback())
                    }
                } else {
                    onResult(sampleFallback())
                }
            },
            onGrabPreviewFrame = {
                if (hasPermission) previewViewRef?.bitmap ?: sampleFallback() else sampleFallback()
            }
        )
    }
}

private fun imageProxyToBitmap(image: ImageProxy, mirrorX: Boolean): Bitmap? {
    return runCatching {
        val raw = image.toBitmap()
        val rot = image.imageInfo.rotationDegrees.toFloat()
        if (rot == 0f && !mirrorX) return raw
        val matrix = Matrix().apply {
            if (rot != 0f) postRotate(rot)
            if (mirrorX) postScale(-1f, 1f, raw.width / 2f, raw.height / 2f)
        }
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    }.getOrNull()
}

@Composable
fun AnalogViewfinderBox(
    spec: CameraSpec,
    controls: CameraControlState,
    modifier: Modifier = Modifier,
    isCircularFisheye: Boolean = false,
    isGroundGlass: Boolean = false,
    isWaistFinder: Boolean = false,
    isOpticalRangefinder: Boolean = false,
    enableTapToFocus: Boolean = false,
    showEvSlider: Boolean = false,
    enableHardwareEv: Boolean = showEvSlider,
    evValue: Float = controls.evStep,
    onEvChange: ((Float) -> Unit)? = null,
    onExposureRangeChanged: ((Float, Float, Float) -> Unit)? = null,
    showScanFramePreview: Boolean = false,
    applyLiveFilterPreview: Boolean = false,
    onWaistFinderToggle: (() -> Unit)? = null,
    onZoomRangeChanged: ((Float, Float) -> Unit)? = null,
    enableBokehExtension: Boolean = false,
    maxZoomCap: Float = 4.0f,
    zoomOverride: Float? = null,
    onBokehStateChanged: ((Boolean) -> Unit)? = null,
    grSatLevel: Int = controls.grSatLevel,
    grConLevel: Int = controls.grConLevel,
    grShdLevel: Int = controls.grShdLevel,
    cornerRadiusDp: Float = 8f,
    focusAccentColor: Color = Color(0xFF4ADE80),
    onBridgeReady: (CameraCaptureBridge) -> Unit,
    sampleFallback: () -> Bitmap
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
    }

    var lastBoundSelectorTag by remember { mutableStateOf<String?>(null) }
    var bindVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(hasCameraPermission, controls.isSelfieFrontCamera, enableBokehExtension, lifecycleOwner) {
        if (!hasCameraPermission) {
            lastBoundSelectorTag = null
            onBokehStateChanged?.invoke(false)
            return@LaunchedEffect
        }
        val baseSelector = if (controls.isSelfieFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        val baseTag = if (controls.isSelfieFrontCamera) "front" else "back"
        val mainExecutor = ContextCompat.getMainExecutor(context)

        // Strictly bind only Preview (built into LifecycleCameraController) + ImageCapture.
        // Never bind ImageAnalysis or VideoCapture so Samsung Bokeh Extension can activate cleanly.
        cameraController.setEnabledUseCases(CameraController.IMAGE_CAPTURE)

        if (!enableBokehExtension) {
            if (lastBoundSelectorTag != baseTag) {
                runCatching {
                    if (lastBoundSelectorTag != null) {
                        cameraController.unbind()
                    }
                    cameraController.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                    cameraController.cameraSelector = baseSelector
                    cameraController.bindToLifecycle(lifecycleOwner)
                    lastBoundSelectorTag = baseTag
                    bindVersion++
                    Log.d("moelzCam_GRD", "Bound normal selector=$baseTag (enableBokehExtension=false)")
                }.onFailure { err ->
                    Log.e("moelzCam_GRD", "Failed binding normal selector=$baseTag: ${err.message}", err)
                }
            }
            onBokehStateChanged?.invoke(false)
            return@LaunchedEffect
        }

        Log.d(
            "moelzCam_GRD",
            "Requesting ExtensionMode.BOKEH for base=$baseTag zoomOverride=$zoomOverride"
        )

        val bokehSelector = suspendCancellableCoroutine<CameraSelector?> { cont ->
            runCatching {
                val providerFuture = ProcessCameraProvider.getInstance(context)
                providerFuture.addListener({
                    runCatching {
                        val provider = providerFuture.get()
                        val extFuture = ExtensionsManager.getInstanceAsync(context, provider)
                        extFuture.addListener({
                            val resolved = runCatching {
                                val manager = extFuture.get()
                                val available = manager.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH)
                                Log.d(
                                    "moelzCam_GRD",
                                    "isExtensionAvailable(base=$baseTag, BOKEH)=$available"
                                )
                                if (available) {
                                    manager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.BOKEH)
                                } else {
                                    null
                                }
                            }.onFailure { err ->
                                Log.e("moelzCam_GRD", "ExtensionsManager query error: ${err.message}", err)
                            }.getOrNull()
                            if (cont.isActive) cont.resume(resolved)
                        }, mainExecutor)
                    }.onFailure { err ->
                        Log.e("moelzCam_GRD", "ExtensionsManager.getInstanceAsync error: ${err.message}", err)
                        if (cont.isActive) cont.resume(null)
                    }
                }, mainExecutor)
            }.onFailure { err ->
                Log.e("moelzCam_GRD", "ProcessCameraProvider.getInstance error: ${err.message}", err)
                if (cont.isActive) cont.resume(null)
            }
        }

        val targetTag = if (bokehSelector != null) "${baseTag}_bokeh" else baseTag
        var activeBokeh = false
        if (lastBoundSelectorTag != targetTag) {
            if (bokehSelector != null) {
                activeBokeh = runCatching {
                    if (lastBoundSelectorTag != null) {
                        cameraController.unbind()
                    }
                    // Ensure ONLY Preview + ImageCapture are enabled for ExtensionMode.BOKEH
                    cameraController.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                    cameraController.cameraSelector = bokehSelector
                    cameraController.bindToLifecycle(lifecycleOwner)
                    lastBoundSelectorTag = targetTag
                    bindVersion++
                    Log.d("moelzCam_GRD", "bindToLifecycle SUCCESS with bokehSelector ($targetTag)")
                    cameraController.initializationFuture.addListener({
                        runCatching {
                            val zs = cameraController.cameraInfo?.zoomState?.value
                            Log.d(
                                "moelzCam_GRD",
                                "Bokeh initialized: zoomRatio=${zs?.zoomRatio}, min=${zs?.minZoomRatio}, max=${zs?.maxZoomRatio}"
                            )
                            val targetZ = if (zs != null) 1.0f.coerceIn(zs.minZoomRatio, zs.maxZoomRatio) else 1.0f
                            val currentZoom = zoomOverride ?: 1.0f
                            if (currentZoom < 1.0f) {
                                cameraController.setZoomRatio(targetZ)
                                Log.d("moelzCam_GRD", "Reset incompatible zoom $currentZoom -> $targetZ for BOKEH lens")
                            }
                        }
                    }, mainExecutor)
                    true
                }.getOrElse { err ->
                    Log.e(
                        "moelzCam_GRD",
                        "bindToLifecycle FAILED with bokehSelector, falling back to normal: ${err.message}",
                        err
                    )
                    runCatching {
                        cameraController.unbind()
                        cameraController.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                        cameraController.cameraSelector = baseSelector
                        cameraController.bindToLifecycle(lifecycleOwner)
                        lastBoundSelectorTag = baseTag
                        bindVersion++
                    }
                    false
                }
            } else {
                Log.d("moelzCam_GRD", "BOKEH extension unavailable on $baseTag; binding normal selector")
                runCatching {
                    if (lastBoundSelectorTag != null) {
                        cameraController.unbind()
                    }
                    cameraController.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                    cameraController.cameraSelector = baseSelector
                    cameraController.bindToLifecycle(lifecycleOwner)
                    lastBoundSelectorTag = baseTag
                    bindVersion++
                }.onFailure { err ->
                    Log.e("moelzCam_GRD", "Fallback bindToLifecycle failed: ${err.message}", err)
                }
                activeBokeh = false
            }
        } else {
            activeBokeh = lastBoundSelectorTag == "${baseTag}_bokeh"
            Log.d("moelzCam_GRD", "Keeping existing binding=$lastBoundSelectorTag (activeBokeh=$activeBokeh)")
        }
        onBokehStateChanged?.invoke(activeBokeh)
    }

    val isSmoothZoomCamera = spec.id == "gr-d" ||
        spec.id == "67" ||
        spec.id == "happiness" ||
        CustomCameraProfile.isCustomCameraId(spec.id)
    val rawDesiredZoom = when {
        zoomOverride != null -> zoomOverride
        spec.id == "135-m6" -> if (controls.is52mmLens) 1.75f else 1.0f
        spec.id == "135-zoom" || spec.id == "vid-8" || isSmoothZoomCamera -> controls.zoomFactor
        else -> 1.0f
    }
    val smoothZoomRatio by animateFloatAsState(
        targetValue = rawDesiredZoom,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "camera_smooth_zoom"
    )
    val effectiveDesiredZoom = if (isSmoothZoomCamera || zoomOverride != null) smoothZoomRatio else rawDesiredZoom

    LaunchedEffect(effectiveDesiredZoom, hasCameraPermission, bindVersion, enableBokehExtension) {
        if (hasCameraPermission) {
            runCatching {
                val range = cameraController.cameraInfo?.zoomState?.value
                val bokehBound = enableBokehExtension && lastBoundSelectorTag?.endsWith("_bokeh") == true
                val clamped = if (range != null) {
                    val safeMin = if (bokehBound) maxOf(1.0f, range.minZoomRatio) else range.minZoomRatio
                    effectiveDesiredZoom.coerceIn(safeMin, maxOf(safeMin, range.maxZoomRatio))
                } else {
                    if (bokehBound) maxOf(1.0f, effectiveDesiredZoom) else effectiveDesiredZoom
                }
                cameraController.setZoomRatio(clamped)
                if (enableBokehExtension || spec.id == "gr-d") {
                    Log.d(
                        "moelzCam_GRD",
                        "setZoomRatio applied=$clamped (raw=$effectiveDesiredZoom, bokehBound=$bokehBound, min=${range?.minZoomRatio}, max=${range?.maxZoomRatio})"
                    )
                }
            }.onFailure { err ->
                if (enableBokehExtension || spec.id == "gr-d") {
                    Log.e("moelzCam_GRD", "setZoomRatio failed: ${err.message}", err)
                }
            }
        }
    }

    // Sync CameraX physical flash mode (rear camera); front camera uses warm-white screen flash
    LaunchedEffect(hasCameraPermission, cameraController, controls.flashEnabled, controls.isSelfieFrontCamera, bindVersion) {
        if (hasCameraPermission) {
            runCatching {
                cameraController.imageCaptureFlashMode = if (!controls.isSelfieFrontCamera && controls.flashEnabled) {
                    ImageCapture.FLASH_MODE_ON
                } else {
                    ImageCapture.FLASH_MODE_OFF
                }
            }
        }
    }

    DisposableEffect(
        cameraController,
        lifecycleOwner,
        hasCameraPermission,
        controls.isSelfieFrontCamera,
        bindVersion,
        maxZoomCap,
        onZoomRangeChanged
    ) {
        val callback = onZoomRangeChanged
        val zoomLiveData = if (hasCameraPermission && callback != null) {
            cameraController.cameraInfo?.zoomState
        } else null
        val observer = androidx.lifecycle.Observer<androidx.camera.core.ZoomState> { zs ->
            val minZ = zs.minZoomRatio.coerceAtLeast(0.5f)
            val maxZ = zs.maxZoomRatio.coerceAtMost(maxZoomCap).coerceAtLeast(minZ + 0.5f)
            callback?.invoke(minZ, maxZ)
        }
        zoomLiveData?.observe(lifecycleOwner, observer)
        onDispose {
            zoomLiveData?.removeObserver(observer)
        }
    }

    var hardwareEvApplied by remember { mutableStateOf(false) }
    LaunchedEffect(hasCameraPermission, cameraController, bindVersion, onExposureRangeChanged) {
        if (hasCameraPermission && onExposureRangeChanged != null) {
            runCatching {
                val expState = cameraController.cameraInfo?.exposureState
                if (expState != null && expState.isExposureCompensationSupported) {
                    val step = expState.exposureCompensationStep.toFloat()
                    if (step > 0f) {
                        val range = expState.exposureCompensationRange
                        val minEv = (range.lower * step).coerceAtLeast(-2.0f)
                        val maxEv = (range.upper * step).coerceAtMost(2.0f)
                        onExposureRangeChanged(minEv, maxEv, step)
                    }
                }
            }
        }
    }
    LaunchedEffect(evValue, enableHardwareEv, hasCameraPermission, cameraController, bindVersion) {
        if (hasCameraPermission && enableHardwareEv) {
            runCatching {
                val expState = cameraController.cameraInfo?.exposureState
                if (expState != null && expState.isExposureCompensationSupported) {
                    val step = expState.exposureCompensationStep.toFloat()
                    if (step > 0f) {
                        val range = expState.exposureCompensationRange
                        val targetIndex = (evValue / step).roundToInt().coerceIn(range.lower, range.upper)
                        cameraController.cameraControl?.setExposureCompensationIndex(targetIndex)
                        hardwareEvApplied = true
                    } else {
                        hardwareEvApplied = false
                    }
                } else {
                    hardwareEvApplied = false
                }
            }.onFailure {
                hardwareEvApplied = false
            }
        } else {
            hardwareEvApplied = false
        }
    }

    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var focusTapSeq by remember { mutableLongStateOf(0L) }
    var evDragHeartbeat by remember { mutableLongStateOf(0L) }
    val reticleScale = remember { Animatable(1.0f) }
    val reticleAlpha = remember { Animatable(0f) }

    LaunchedEffect(focusTapSeq, evDragHeartbeat) {
        if (focusTapOffset != null) {
            if (evDragHeartbeat == 0L || focusTapSeq > evDragHeartbeat) {
                reticleScale.snapTo(1.25f)
                reticleAlpha.snapTo(1f)
                reticleScale.animateTo(1.0f, animationSpec = tween(durationMillis = 180))
            } else {
                reticleAlpha.snapTo(1f)
            }
            delay(2800L)
            reticleAlpha.animateTo(0f, animationSpec = tween(durationMillis = 420))
            focusTapOffset = null
        }
    }

    val bridge = rememberCameraCaptureBridge(
        cameraController = cameraController,
        previewViewRef = previewViewRef,
        isFrontCamera = controls.isSelfieFrontCamera,
        hasPermission = hasCameraPermission,
        sampleFallback = sampleFallback
    )
    LaunchedEffect(bridge) { onBridgeReady(bridge) }

    val profile = remember(spec.id, spec.filterPreset, controls.filmRollId) {
        FilmRollCatalog.resolveProfile(spec, controls.filmRollId)
    }
    val effectivePreviewEv = if (hardwareEvApplied) 0f else evValue
    val previewAndroidColorMatrix = remember(profile, effectivePreviewEv, grSatLevel, grConLevel, grShdLevel) {
        FilmEffects.buildPreviewColorMatrix(
            profile = profile,
            evStep = effectivePreviewEv,
            grSatLevel = grSatLevel,
            grConLevel = grConLevel,
            grShdLevel = grShdLevel
        )
    }
    val previewMatrix = remember(previewAndroidColorMatrix) {
        ColorMatrix(previewAndroidColorMatrix.array)
    }

    val ratioOption = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
    val rawEffectiveAspect = when {
        isCircularFisheye -> 1f
        spec.id == "135-zoom" && controls.panoramaEnabled -> AspectRatioOption.RATIO_PANO.ratio
        spec.id == "pen" -> 0.72f
        spec.id == "1234" -> 0.78f
        spec.id == "vid-8" -> 16f / 9f
        else -> ratioOption.ratio
    }
    val effectiveAspect by animateFloatAsState(
        targetValue = rawEffectiveAspect,
        label = "viewfinder_aspect"
    )

    val shape = if (isCircularFisheye) CircleShape else RoundedCornerShape(cornerRadiusDp.dp)

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val targetModifier = if (maxWidth / maxHeight > effectiveAspect) {
            Modifier.fillMaxHeight().aspectRatio(effectiveAspect)
        } else {
            Modifier.fillMaxWidth().aspectRatio(effectiveAspect)
        }

        BoxWithConstraints(
            modifier = targetModifier
                .clip(shape)
                .background(Color(0xFF0A0A0A))
                .border(1.5.dp, Color(0xFF2D2D2B), shape)
                .then(
                    if (isWaistFinder && onWaistFinderToggle != null) {
                        Modifier.clickable { onWaistFinderToggle() }
                    } else if (enableTapToFocus) {
                        Modifier.pointerInput(hasCameraPermission, previewViewRef) {
                            detectTapGestures { offset ->
                                focusTapOffset = offset
                                focusTapSeq = System.nanoTime()
                                if (hasCameraPermission) {
                                    previewViewRef?.let { pv ->
                                        runCatching {
                                            val factory = pv.meteringPointFactory
                                            val point = factory.createPoint(offset.x, offset.y)
                                            val action = FocusMeteringAction.Builder(
                                                point,
                                                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                                            )
                                                .setAutoCancelDuration(4, TimeUnit.SECONDS)
                                                .build()
                                            cameraController.cameraControl?.startFocusAndMetering(action)
                                        }
                                    }
                                }
                            }
                        }
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            val viewWidthPx = with(density) { maxWidth.toPx() }
            val viewHeightPx = with(density) { maxHeight.toPx() }

            if (hasCameraPermission) {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            controller = cameraController
                            previewViewRef = this
                        }
                    },
                    update = { pv ->
                        if (profile.insAPolaroidScan && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = InsAPolaroidTone.createRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = controls.evStep,
                                    flashStrength = if (controls.flashEnabled) 0.55f else 0f,
                                    colorFlashGel = controls.colorFlashGel
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (profile.grPositiveFilm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = GrDPositiveTone.createRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = effectivePreviewEv,
                                    flashStrength = if (controls.flashEnabled) 0.55f else 0f,
                                    satLevel = grSatLevel,
                                    conLevel = grConLevel,
                                    shdLevel = grShdLevel
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (profile.grHighContrastBw && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = GrDPositiveTone.createHcbwRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = effectivePreviewEv,
                                    contrast = profile.contrast,
                                    conLevel = grConLevel,
                                    shdLevel = grShdLevel
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (profile.portra400PastelDaylight && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = Portra67Tone.createRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = effectivePreviewEv,
                                    flashStrength = if (controls.flashEnabled) 0.55f else 0f
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (profile.cinemaVision500T && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = Vision500TTone.createRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = effectivePreviewEv,
                                    flashStrength = if (controls.flashEnabled) 0.55f else 0f
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (profile.happinessVintagePrint && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = HappinessVintageTone.createRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = effectivePreviewEv,
                                    flashStrength = if (controls.flashEnabled) 0.55f else 0f
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (profile.fr2DisposableIso800 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = Fr2DisposableTone.createRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = effectivePreviewEv,
                                    isFlashShot = controls.flashEnabled
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (profile.wide17OpticalPipeline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runCatching {
                                val shader = Wide17OpticalTone.createRuntimeShader(
                                    width = viewWidthPx.coerceAtLeast(1f),
                                    height = viewHeightPx.coerceAtLeast(1f),
                                    evStep = effectivePreviewEv,
                                    isSun400 = profile.sun400DaylightNegative,
                                    isFlashShot = controls.flashEnabled
                                )
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                                )
                            }.onFailure {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            }
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            if (applyLiveFilterPreview || profile.insAPolaroidScan) {
                                pv.setRenderEffect(
                                    AndroidRenderEffect.createColorFilterEffect(
                                        ColorMatrixColorFilter(previewAndroidColorMatrix)
                                    )
                                )
                            } else {
                                pv.setRenderEffect(null)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Permission prompt + simulated analog scene preview
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1F2A38), Color(0xFF3E2B24), Color(0xFF1A1918))
                            )
                        )
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoCamera,
                        contentDescription = null,
                        tint = DarkroomTextMuted,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Camera preview standby",
                        style = MaterialTheme.typography.labelMedium,
                        color = DarkroomTextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = ShutterRed),
                        modifier = Modifier.testTag("grant_camera_permission_btn")
                    ) {
                        Text("Enable Camera", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Real-time film color & vignette overlay inside viewfinder
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Subtle monochrome / Vision3 500T / INS A / warmth / cool film cast preview overlay
                val hasAgslToneShader = (
                    profile.insAPolaroidScan ||
                        profile.grPositiveFilm ||
                        profile.grHighContrastBw ||
                        profile.portra400PastelDaylight ||
                        profile.cinemaVision500T ||
                        profile.happinessVintagePrint ||
                        profile.fr2DisposableIso800 ||
                        profile.wide17OpticalPipeline
                    ) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                val skipCanvasTint = hasCameraPermission && (
                    (applyLiveFilterPreview && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ||
                        hasAgslToneShader
                    )
                if (!skipCanvasTint) {
                    if (profile.insAPolaroidScan) {
                        // Delicate API < 33 fallback cast matching top teal-cyan / bottom warm pink-cream
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color(0x14B8D8D4), Color(0x0EECE0CA), Color(0x16EACFC8))
                            )
                        )
                    } else if (profile.cinemaVision500T) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color(0x18FFE0A8), Color(0x1F0C4B5E))
                            )
                        )
                    } else {
                        val tintColor = when {
                            profile.isMonochrome -> Color(0x66181818)
                            profile.warmth > 0.1f -> Color(0x22FF9E40)
                            profile.warmth < -0.05f -> Color(0x2238B6CC)
                            else -> Color.Transparent
                        }
                        if (tintColor != Color.Transparent) {
                            drawRect(tintColor)
                        }
                    }
                }

                // Vignette overlay in viewfinder (skip when AGSL shader already applies vignette)
                if (!(hasAgslToneShader && hasCameraPermission)) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = profile.vignetteStrength * 0.55f)),
                            center = Offset(size.width / 2f, size.height / 2f),
                            radius = maxOf(size.width, size.height) * 0.65f
                        )
                    )
                }

                // LF Ground Glass Grid + Crosshair + Bottom Millimeter Ruler (PRD Section 8A.7)
                if (isGroundGlass) {
                    val gridColor = Color.White.copy(alpha = 0.28f)
                    val cols = 6
                    val rows = 8
                    for (c in 1 until cols) {
                        val x = size.width * c / cols
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                    for (r in 1 until rows) {
                        val y = size.height * r / rows
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    // Center crosshair
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawLine(Color.White.copy(alpha = 0.6f), Offset(cx - 14f, cy), Offset(cx + 14f, cy), 1.5f)
                    drawLine(Color.White.copy(alpha = 0.6f), Offset(cx, cy - 14f), Offset(cx, cy + 14f), 1.5f)

                    // Beveled glass corners
                    val corner = 20f
                    drawLine(Color.Black, Offset(0f, corner), Offset(corner, 0f), 4f)
                    drawLine(Color.Black, Offset(size.width - corner, 0f), Offset(size.width, corner), 4f)
                    drawLine(Color.Black, Offset(0f, size.height - corner), Offset(corner, size.height), 4f)
                    drawLine(Color.Black, Offset(size.width - corner, size.height), Offset(size.width, size.height - corner), 4f)
                }

                // 135 TC Optical Rangefinder brightlines
                if (isOpticalRangefinder) {
                    val pad = size.minDimension * 0.14f
                    drawRect(
                        color = Color(0x99F2EFE6),
                        topLeft = Offset(pad, pad),
                        size = Size(size.width - pad * 2, size.height - pad * 2),
                        style = Stroke(width = 1.5f)
                    )
                    drawCircle(
                        color = Color(0x88F5B800),
                        radius = 16f,
                        center = Offset(size.width / 2f, size.height / 2f),
                        style = Stroke(width = 1.5f)
                    )
                }

                // Helios 44-2 / Petzval Swirly Bokeh center sweet-spot ring indicator
                if (controls.swirlyBokehEnabled) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val sweetRadius = size.minDimension * 0.28f
                    drawCircle(
                        color = Color(0x88E0B85A),
                        radius = sweetRadius,
                        center = center,
                        style = Stroke(width = 1.6f)
                    )
                    drawCircle(
                        color = Color(0x36E0B85A),
                        radius = size.minDimension * 0.42f,
                        center = center,
                        style = Stroke(width = 1.2f)
                    )
                }

                // Camera 67 clean flat 6x7 scan border preview (matte charcoal inner + paper-white outer)
                if (showScanFramePreview) {
                    val outerW = (size.width * Portra67Tone.OUTER_MARGIN_RATIO).coerceAtLeast(3f)
                    val innerW = (size.width * Portra67Tone.INNER_BORDER_RATIO).coerceAtLeast(2f)
                    val paperWhite = Color(0xFFFAF9F7)
                    val matteCharcoal = Color(0xFF151514)

                    // Outer paper-white scanner margin
                    drawRect(color = paperWhite, topLeft = Offset.Zero, size = Size(size.width, outerW))
                    drawRect(color = paperWhite, topLeft = Offset(0f, size.height - outerW), size = Size(size.width, outerW))
                    drawRect(color = paperWhite, topLeft = Offset(0f, outerW), size = Size(outerW, (size.height - outerW * 2f).coerceAtLeast(0f)))
                    drawRect(color = paperWhite, topLeft = Offset(size.width - outerW, outerW), size = Size(outerW, (size.height - outerW * 2f).coerceAtLeast(0f)))

                    // Inner matte charcoal-black film rebate
                    val innerSpanW = (size.width - outerW * 2f).coerceAtLeast(0f)
                    val innerSpanH = (size.height - (outerW + innerW) * 2f).coerceAtLeast(0f)
                    drawRect(color = matteCharcoal, topLeft = Offset(outerW, outerW), size = Size(innerSpanW, innerW))
                    drawRect(color = matteCharcoal, topLeft = Offset(outerW, size.height - outerW - innerW), size = Size(innerSpanW, innerW))
                    drawRect(color = matteCharcoal, topLeft = Offset(outerW, outerW + innerW), size = Size(innerW, innerSpanH))
                    drawRect(color = matteCharcoal, topLeft = Offset(size.width - outerW - innerW, outerW + innerW), size = Size(innerW, innerSpanH))
                }

                // Camera HAPPINESS matte black film rebate border preview with crisp golden-yellow edge markings
                if (profile.specialEdge == SpecialEdgeStyle.HAPPINESS_REBATE_BORDER) {
                    val mx = (size.width * HappinessVintageTone.BORDER_RATIO_X).coerceAtLeast(4f)
                    val my = (size.width * HappinessVintageTone.BORDER_RATIO_Y).coerceAtLeast(6f)
                    val matteBlack = Color(0xFF11100F)
                    val innerSpanH = (size.height - my * 2f).coerceAtLeast(0f)

                    drawRect(color = matteBlack, topLeft = Offset.Zero, size = Size(size.width, my))
                    drawRect(color = matteBlack, topLeft = Offset(0f, size.height - my), size = Size(size.width, my))
                    drawRect(color = matteBlack, topLeft = Offset(0f, my), size = Size(mx, innerSpanH))
                    drawRect(color = matteBlack, topLeft = Offset(size.width - mx, my), size = Size(mx, innerSpanH))

                    val textSizePx = (my * 0.48f).coerceAtLeast(6f)
                    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.argb(217, 0xB8, 0x9F, 0x5D)
                        textSize = textSizePx
                        typeface = android.graphics.Typeface.create(
                            android.graphics.Typeface.MONOSPACE,
                            android.graphics.Typeface.BOLD
                        )
                        letterSpacing = 0.14f
                    }
                    val fm = labelPaint.fontMetrics
                    val baselineOffset = -(fm.ascent + fm.descent) * 0.5f
                    val insetX = mx + size.width * 0.008f
                    val edgeLabel = "MOELZ >> HAPPINESS"

                    labelPaint.textAlign = android.graphics.Paint.Align.LEFT
                    drawContext.canvas.nativeCanvas.drawText(
                        edgeLabel,
                        insetX,
                        my * 0.5f + baselineOffset,
                        labelPaint
                    )
                    labelPaint.textAlign = android.graphics.Paint.Align.RIGHT
                    drawContext.canvas.nativeCanvas.drawText(
                        edgeLabel,
                        size.width - insetX,
                        size.height - my * 0.5f + baselineOffset,
                        labelPaint
                    )
                }

            }

            // 503CW Waist-level Finder Idle State: shows Peter Adams quote until tapped/shot (PRD 8A.4)
            if (isWaistFinder) {
                val hoodAlpha by animateFloatAsState(
                    targetValue = if (controls.waistFinderOpen) 0f else 0.94f,
                    label = "waist_finder_alpha"
                )
                if (hoodAlpha > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(hoodAlpha)
                            .background(Color(0xFF0B0B0A))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "“Great photography is about\ndepth of feeling,\nnot depth of field.”",
                                fontFamily = CormorantGaramondFamily,
                                fontStyle = FontStyle.Italic,
                                fontSize = 18.sp,
                                lineHeight = 23.sp,
                                color = Color(0xFF7B7A74),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "- Peter Adams",
                                fontFamily = CormorantGaramondFamily,
                                fontSize = 13.sp,
                                color = Color(0xFF5D5C57)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "TAP FINDER TO OPEN",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF565550)
                            )
                        }
                    }
                }
            }

            // Ricoh GR Tap-to-Focus Reticle + Vertical Mini EV Compensation Slider
            val tapPos = focusTapOffset
            if (enableTapToFocus && tapPos != null && reticleAlpha.value > 0.01f) {
                val boxSizeDp = 68.dp
                val boxSizePx = with(density) { boxSizeDp.toPx() }
                val halfBoxPx = boxSizePx / 2f
                val sliderHeightDp = 112.dp
                val sliderHeightPx = with(density) { sliderHeightDp.toPx() }
                val clampedX = (tapPos.x - halfBoxPx).coerceIn(8f, (viewWidthPx - boxSizePx - 8f).coerceAtLeast(8f))
                val clampedY = (tapPos.y - halfBoxPx).coerceIn(8f, (viewHeightPx - boxSizePx - 8f).coerceAtLeast(8f))

                // Focus box (thin green/white Ricoh GR reticle)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                        .size(boxSizeDp)
                        .graphicsLayer {
                            scaleX = reticleScale.value
                            scaleY = reticleScale.value
                            alpha = reticleAlpha.value
                        }
                        .testTag("grd_focus_reticle")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val accent = focusAccentColor
                        val stroke = 2.dp.toPx()
                        val corner = size.minDimension * 0.24f
                        val w = size.width
                        val h = size.height
                        drawRect(color = accent.copy(alpha = 0.22f), style = Stroke(width = 1.dp.toPx()))
                        // Top-left
                        drawLine(accent, Offset(0f, 0f), Offset(corner, 0f), stroke)
                        drawLine(accent, Offset(0f, 0f), Offset(0f, corner), stroke)
                        // Top-right
                        drawLine(accent, Offset(w, 0f), Offset(w - corner, 0f), stroke)
                        drawLine(accent, Offset(w, 0f), Offset(w, corner), stroke)
                        // Bottom-left
                        drawLine(accent, Offset(0f, h), Offset(corner, h), stroke)
                        drawLine(accent, Offset(0f, h), Offset(0f, h - corner), stroke)
                        // Bottom-right
                        drawLine(accent, Offset(w, h), Offset(w - corner, h), stroke)
                        drawLine(accent, Offset(w, h), Offset(w, h - corner), stroke)
                        // Center subtle crosshair dot
                        drawCircle(Color.White.copy(alpha = 0.85f), radius = 1.8.dp.toPx(), center = Offset(w / 2f, h / 2f))
                    }
                }

                // Vertical Mini EV Slider positioned to the right of the focus box (flips left near right edge)
                if (showEvSlider && onEvChange != null) {
                    val evPanelWidthDp = 52.dp
                    val evPanelWidthPx = with(density) { evPanelWidthDp.toPx() }
                    val showOnLeft = clampedX + boxSizePx + evPanelWidthPx + 12f > viewWidthPx
                    val evX = if (showOnLeft) {
                        (clampedX - evPanelWidthPx - 8f).coerceAtLeast(6f)
                    } else {
                        (clampedX + boxSizePx + 8f).coerceAtMost((viewWidthPx - evPanelWidthPx - 6f).coerceAtLeast(6f))
                    }
                    val evY = (clampedY + halfBoxPx - sliderHeightPx / 2f)
                        .coerceIn(8f, (viewHeightPx - sliderHeightPx - 8f).coerceAtLeast(8f))
                    val evFraction = ((evValue + 2f) / 4f).coerceIn(0f, 1f)
                    val evFormatted = String.format(Locale.US, "%+.1f", evValue)

                    Surface(
                        color = Color(0xCC111110),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(evX.roundToInt(), evY.roundToInt()) }
                            .width(evPanelWidthDp)
                            .height(sliderHeightDp)
                            .graphicsLayer { alpha = reticleAlpha.value }
                            .pointerInput(evValue) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val deltaEv = -(dragAmount / (size.height * 0.65f)) * 4f
                                    val next = (evValue + deltaEv).coerceIn(-2f, 2f)
                                    val rounded = (next * 10f).roundToInt() / 10f
                                    evDragHeartbeat = System.nanoTime()
                                    onEvChange(rounded)
                                }
                            }
                            .testTag("grd_ev_slider")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WbSunny,
                                contentDescription = "Exposure compensation",
                                tint = Color(0xFFF2F2EE),
                                modifier = Modifier.size(14.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .width(24.dp)
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val cx = size.width / 2f
                                    drawLine(
                                        color = Color(0x66FFFFFF),
                                        start = Offset(cx, 0f),
                                        end = Offset(cx, size.height),
                                        strokeWidth = 2.dp.toPx()
                                    )
                                    val knobY = size.height * (1f - evFraction)
                                    drawCircle(
                                        color = focusAccentColor,
                                        radius = 5.dp.toPx(),
                                        center = Offset(cx, knobY)
                                    )
                                    drawCircle(
                                        color = Color.White,
                                        radius = 2.dp.toPx(),
                                        center = Offset(cx, knobY)
                                    )
                                }
                            }
                            Text(
                                text = "${evFormatted}EV",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 8.sp,
                                color = focusAccentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
