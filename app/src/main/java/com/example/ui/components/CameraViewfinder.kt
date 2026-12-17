package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.film.FilmEffects
import com.example.film.FilmRollCatalog
import com.example.film.FilmStockProfiles
import com.example.model.AspectRatioOption
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.ui.theme.CormorantGaramondFamily
import com.example.ui.theme.DarkroomBlack
import com.example.ui.theme.DarkroomTextMuted
import com.example.ui.theme.DarkroomTextPrimary
import com.example.ui.theme.ShutterRed
import java.util.concurrent.Executors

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
    onWaistFinderToggle: (() -> Unit)? = null,
    onBridgeReady: (CameraCaptureBridge) -> Unit,
    sampleFallback: () -> Bitmap
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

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

    LaunchedEffect(hasCameraPermission, controls.isSelfieFrontCamera) {
        if (hasCameraPermission) {
            runCatching {
                cameraController.cameraSelector = if (controls.isSelfieFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraController.bindToLifecycle(lifecycleOwner)
            }
        }
    }

    LaunchedEffect(controls.zoomFactor, controls.is52mmLens, spec.id, hasCameraPermission) {
        if (hasCameraPermission) {
            val desiredZoom = when (spec.id) {
                "135-m6" -> if (controls.is52mmLens) 1.75f else 1.0f
                "135-zoom", "vid-8" -> controls.zoomFactor
                else -> 1.0f
            }
            runCatching {
                val range = cameraController.cameraInfo?.zoomState?.value
                val clamped = if (range != null) {
                    desiredZoom.coerceIn(range.minZoomRatio, range.maxZoomRatio)
                } else desiredZoom
                cameraController.setZoomRatio(clamped)
            }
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
    val previewMatrix = remember(profile, controls.evStep) {
        val cm = FilmEffects.buildPreviewColorMatrix(profile, controls.evStep)
        ColorMatrix(cm.array)
    }

    val ratioOption = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
    val rawEffectiveAspect = when {
        isCircularFisheye -> 1f
        spec.id == "135-zoom" && controls.panoramaEnabled -> AspectRatioOption.RATIO_PANO.ratio
        spec.id == "pen" -> 0.72f
        spec.id == "1234" -> 0.78f
        else -> ratioOption.ratio
    }
    val effectiveAspect by animateFloatAsState(
        targetValue = rawEffectiveAspect,
        label = "viewfinder_aspect"
    )

    val shape = if (isCircularFisheye) CircleShape else RoundedCornerShape(8.dp)

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val targetModifier = if (maxWidth / maxHeight > effectiveAspect) {
            Modifier.fillMaxHeight().aspectRatio(effectiveAspect)
        } else {
            Modifier.fillMaxWidth().aspectRatio(effectiveAspect)
        }

        Box(
            modifier = targetModifier
                .clip(shape)
                .background(Color(0xFF0A0A0A))
                .border(1.5.dp, Color(0xFF2D2D2B), shape)
                .then(
                    if (isWaistFinder && onWaistFinderToggle != null) {
                        Modifier.clickable { onWaistFinderToggle() }
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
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
                // Subtle monochrome / Vision3 500T / warmth / cool film cast preview overlay
                if (profile.cinemaVision500T) {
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

                // Vignette overlay in viewfinder
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = profile.vignetteStrength * 0.55f)),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = maxOf(size.width, size.height) * 0.65f
                    )
                )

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

                // VID 8 live Super 8 gate & sprocket strip preview matching film output
                if (spec.id == "vid-8") {
                    val stripW = size.width * 0.155f
                    val filmBase = Color(0xD81D1511)
                    drawRect(filmBase, Offset.Zero, Size(stripW, size.height))
                    drawRect(filmBase, Offset(stripW, 0f), Size(size.width - stripW, size.height * 0.085f))
                    drawRect(filmBase, Offset(stripW, size.height * 0.915f), Size(size.width - stripW, size.height * 0.085f))

                    val holeTopLeft = Offset(stripW * 0.21f, size.height * 0.39f)
                    val holeSize = Size(stripW * 0.58f, size.height * 0.22f)
                    val holeCorner = CornerRadius(stripW * 0.16f, stripW * 0.16f)
                    drawRoundRect(Color(0xFF060504), holeTopLeft, holeSize, holeCorner)
                    drawRoundRect(
                        color = Color(0xFFB09068),
                        topLeft = holeTopLeft,
                        size = holeSize,
                        cornerRadius = holeCorner,
                        style = Stroke(width = 2.2f)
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
        }
    }
}
