package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.DarkroomTextPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ShutterRed
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

private const val VID8_BODY_IMG_W = 1512f
private const val VID8_BODY_IMG_H = 2688f

// Normalized landmark bounds measured directly on bg_vid8_body.jpg (1512 x 2688)
private const val VID8_PLAQUE_LEFT = 0.1190f
private const val VID8_PLAQUE_RIGHT = 0.3980f
private const val VID8_PLAQUE_TOP = 0.0417f
private const val VID8_PLAQUE_BOTTOM = 0.1235f

private const val VID8_VF_LEFT = 0.1647f
private const val VID8_VF_RIGHT = 0.8347f
private const val VID8_VF_TOP = 0.3832f
private const val VID8_VF_BOTTOM = 0.5967f

private const val VID8_ZOOM_SLOT_LEFT = 0.1450f
private const val VID8_ZOOM_SLOT_RIGHT = 0.8545f
private const val VID8_ZOOM_SLOT_CENTER_Y = 0.6865f
private const val VID8_ZOOM_BEZEL_TOP = 0.6641f
private const val VID8_ZOOM_BEZEL_BOTTOM = 0.7087f

private const val VID8_BOTTOM_PLATE_TOP = 0.9254f
private const val VID8_MAX_DURATION_SEC = 15

@Composable
fun Vid8Super8ScreenBody(
    isRecording: Boolean,
    recordingDurationSec: Float,
    selectedFps: Int,
    zoomRatio: Float,
    minZoomRatio: Float,
    maxZoomRatio: Float,
    isFrontCamera: Boolean,
    developingCount: Int,
    onBack: () -> Unit,
    onImportMedia: () -> Unit,
    onSwitchCamera: () -> Unit,
    onOpenGallery: () -> Unit,
    onSelectFps: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleRecord: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeFps = if (selectedFps == 24) 24 else 18
    val safeMinZoom = minZoomRatio.coerceAtLeast(0.5f)
    val safeMaxZoom = maxZoomRatio.coerceAtLeast(safeMinZoom + 0.5f)
    val clampedZoom = zoomRatio.coerceIn(safeMinZoom, safeMaxZoom)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1A1B1D))
    ) {
        // Top Bar styled as machined dark gunmetal plate with edge-to-edge status bar inset
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF2B2D30),
                            Color(0xFF1E1F22),
                            Color(0xFF161719)
                        )
                    )
                )
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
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
                        Text(
                            text = "VID 8",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            ),
                            color = DarkroomTextPrimary
                        )
                        Text(
                            text = "Super 8 Warm Grain",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = Color(0xFFA7A6A0)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onImportMedia,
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
                        onClick = onSwitchCamera,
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
                                    Badge(
                                        containerColor = ShutterRed,
                                        contentColor = Color.White
                                    ) {
                                        Text(
                                            text = developingCount.toString(),
                                            style = MaterialTheme.typography.labelSmall
                                        )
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
            // Subtle machined top-bar bottom seam
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF0A0A0B))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.08f))
            )
        }

        // Full-bleed vulcanite & gunmetal body (no rounded screen corners)
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF121213))
        ) {
            val density = LocalDensity.current
            val boxWidthPx = constraints.maxWidth.toFloat()
            val boxHeightPx = constraints.maxHeight.toFloat()

            // Exact ContentScale.Crop transform so overlays lock onto bg_vid8_body.jpg landmarks
            val cropScale = maxOf(boxWidthPx / VID8_BODY_IMG_W, boxHeightPx / VID8_BODY_IMG_H)
            val drawnW = VID8_BODY_IMG_W * cropScale
            val drawnH = VID8_BODY_IMG_H * cropScale
            val offsetX = (boxWidthPx - drawnW) / 2f
            val offsetY = (boxHeightPx - drawnH) / 2f

            fun mapXDp(normX: Float): Dp = with(density) { (offsetX + normX * drawnW).toDp() }
            fun mapYDp(normY: Float): Dp = with(density) { (offsetY + normY * drawnH).toDp() }

            Image(
                painter = painterResource(id = R.drawable.bg_vid8_body),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Mapped landmark coordinates
            val plaqueLeft = mapXDp(VID8_PLAQUE_LEFT).coerceAtLeast(8.dp)
            val plaqueRight = mapXDp(VID8_PLAQUE_RIGHT)
            val plaqueTop = mapYDp(VID8_PLAQUE_TOP)
            val plaqueBottom = mapYDp(VID8_PLAQUE_BOTTOM)
            val plaqueWidth = (plaqueRight - plaqueLeft).coerceAtLeast(96.dp)
            val plaqueHeight = (plaqueBottom - plaqueTop).coerceAtLeast(44.dp)

            val vfLeft = mapXDp(VID8_VF_LEFT)
            val vfRight = mapXDp(VID8_VF_RIGHT)
            val vfTop = mapYDp(VID8_VF_TOP)
            val vfBottom = mapYDp(VID8_VF_BOTTOM)
            val vfWidth = (vfRight - vfLeft).coerceAtLeast(180.dp)
            val vfHeight = (vfBottom - vfTop).coerceAtLeast(100.dp)

            val slotLeft = mapXDp(VID8_ZOOM_SLOT_LEFT).coerceAtLeast(28.dp)
            val slotRight = mapXDp(VID8_ZOOM_SLOT_RIGHT).coerceAtMost(maxWidth - 28.dp)
            val slotCenterY = mapYDp(VID8_ZOOM_SLOT_CENTER_Y)
            val slotBezelTop = mapYDp(VID8_ZOOM_BEZEL_TOP)
            val slotBezelBottom = mapYDp(VID8_ZOOM_BEZEL_BOTTOM)
            val slotWidth = (slotRight - slotLeft).coerceAtLeast(160.dp)

            val bottomPlateTop = mapYDp(VID8_BOTTOM_PLATE_TOP)

            // Sub-header Left: etched "NOMO VID 8" centered inside the top-left brushed metal plaque
            Box(
                modifier = Modifier
                    .offset(x = plaqueLeft, y = plaqueTop)
                    .size(width = plaqueWidth, height = plaqueHeight),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "NOMO",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.8.sp,
                        color = Color(0xFF28292B),
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.White.copy(alpha = 0.52f),
                                offset = Offset(0f, 1.2f),
                                blurRadius = 0.5f
                            )
                        )
                    )
                    Text(
                        text = "VID 8",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.2.sp,
                        color = Color(0xFF191A1C),
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.White.copy(alpha = 0.58f),
                                offset = Offset(0f, 1.4f),
                                blurRadius = 0.5f
                            )
                        )
                    )
                }
            }

            // Sub-header amber monospace spec label directly below the brushed metal plaque
            Text(
                text = "SUPER 8 • MAX 15s • $activeFps FPS",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.8.sp,
                color = AccentAmber,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 3f
                    )
                ),
                modifier = Modifier
                    .offset(x = plaqueLeft.coerceAtLeast(16.dp), y = plaqueBottom + 10.dp)
            )

            // Sub-header Right: gunmetal keycap button for SELFIE / FRONT camera toggle
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 18.dp)
                    .offset(y = (plaqueTop + (plaqueHeight - 48.dp) / 2f).coerceAtLeast(8.dp))
            ) {
                Vid8KeycapButton(
                    label = if (isFrontCamera) "FRONT" else "SELFIE",
                    active = isFrontCamera,
                    enabled = true,
                    onClick = onSwitchCamera,
                    modifier = Modifier.testTag("vid8_selfie_btn")
                )
            }

            // Center Viewfinder: 16:9 landscape live preview locked inside recessed black window
            Box(
                modifier = Modifier
                    .offset(x = vfLeft, y = vfTop)
                    .size(width = vfWidth, height = vfHeight)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    contentAlignment = Alignment.Center
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }

                // Top-right viewfinder readout badge: standby FPS or blinking recording timer
                Vid8ViewfinderBadge(
                    isRecording = isRecording,
                    recordingDurationSec = recordingDurationSec,
                    selectedFps = activeFps,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                )
            }

            // Dynamic amber zoom ratio readout right above the right end of the zoom slot bezel
            Text(
                text = String.format(Locale.US, "%.1fx", clampedZoom),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = AccentAmber,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.9f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 3f
                    )
                ),
                modifier = Modifier
                    .offset(x = (slotRight - 42.dp).coerceAtLeast(16.dp), y = slotBezelTop - 20.dp)
            )

            // Flanking "W" (wide) and "T" (tele) labels outside the zoom slot
            Text(
                text = "W",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFEAE8E1),
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 3f
                    )
                ),
                modifier = Modifier.offset(
                    x = (slotLeft - 20.dp).coerceAtLeast(6.dp),
                    y = slotCenterY - 9.dp
                )
            )

            Text(
                text = "T",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = AccentAmber,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 3f
                    )
                ),
                modifier = Modifier.offset(
                    x = (slotRight + 9.dp).coerceAtMost(maxWidth - 18.dp),
                    y = slotCenterY - 9.dp
                )
            )

            // Smooth horizontal Power Zoom slider locked inside the recessed groove
            Vid8HorizontalPowerZoomSlider(
                zoomRatio = clampedZoom,
                minZoomRatio = safeMinZoom,
                maxZoomRatio = safeMaxZoom,
                onZoomChange = onZoomChange,
                modifier = Modifier
                    .offset(x = slotLeft, y = slotCenterY - 28.dp)
                    .size(width = slotWidth, height = 56.dp)
            )

            // Small "POWER ZOOM" engraving centered below the zoom slot bezel
            Text(
                text = "POWER ZOOM",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 2.2.sp,
                color = Color(0xFFCBC9C0),
                textAlign = TextAlign.Center,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.9f),
                        offset = Offset(0f, 1.2f),
                        blurRadius = 2.5f
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = slotBezelBottom + 8.dp)
            )

            // Bottom Control Area above the lower gunmetal plate with navigation bar safe padding
            val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val controlsBottomMargin = maxOf((maxHeight - bottomPlateTop) + 14.dp, navBarBottom + 16.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 22.dp, bottom = controlsBottomMargin)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: Label + 18 FPS / 24 FPS gunmetal keycaps
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isRecording) {
                                "RECORDING • $activeFps FPS"
                            } else {
                                "TAP REC (MAX 15s)"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.8.sp,
                            color = if (isRecording) ShutterRed else Color(0xFFD5D3CA),
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.85f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 3f
                                )
                            )
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Vid8KeycapButton(
                                label = "18 FPS",
                                active = activeFps == 18,
                                enabled = !isRecording,
                                onClick = { onSelectFps(18) },
                                modifier = Modifier.testTag("vid8_fps_18_btn")
                            )
                            Vid8KeycapButton(
                                label = "24 FPS",
                                active = activeFps == 24,
                                enabled = !isRecording,
                                onClick = { onSelectFps(24) },
                                modifier = Modifier.testTag("vid8_fps_24_btn")
                            )
                        }
                    }

                    // Right: Physical recessed red REC button (btn_vid8_rec.png)
                    Vid8RecordButton(
                        isRecording = isRecording,
                        onClick = onToggleRecord,
                        modifier = Modifier.testTag("vid8_record_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun Vid8ViewfinderBadge(
    isRecording: Boolean,
    recordingDurationSec: Float,
    selectedFps: Int,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "vid8_rec_dot_blink")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vid8_rec_dot_alpha"
    )

    val elapsedWholeSec = recordingDurationSec.toInt().coerceIn(0, VID8_MAX_DURATION_SEC)
    val timerText = String.format(Locale.US, "00:%02d / 00:%02d", elapsedWholeSec, VID8_MAX_DURATION_SEC)

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xBD0D0D0D),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isRecording) ShutterRed.copy(alpha = 0.55f) else AccentAmber.copy(alpha = 0.35f)
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isRecording) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer { alpha = dotAlpha }
                        .clip(CircleShape)
                        .background(ShutterRed)
                )
                Text(
                    text = timerText,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    letterSpacing = 0.4.sp
                )
            } else {
                Text(
                    text = "$selectedFps FPS",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentAmber,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

@Composable
private fun Vid8HorizontalPowerZoomSlider(
    zoomRatio: Float,
    minZoomRatio: Float,
    maxZoomRatio: Float,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val range = (maxZoomRatio - minZoomRatio).coerceAtLeast(0.01f)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var lastHapticStep by remember { mutableIntStateOf(floor(zoomRatio).toInt()) }
    var hitMinHaptic by remember { mutableStateOf(zoomRatio <= minZoomRatio + 0.01f) }
    var hitMaxHaptic by remember { mutableStateOf(zoomRatio >= maxZoomRatio - 0.01f) }

    val knobWidthDp = 34.dp
    val knobHeightDp = 48.dp
    val knobWidthPx = with(density) { knobWidthDp.toPx() }

    val rawFraction = ((zoomRatio - minZoomRatio) / range).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "vid8_zoom_knob_fraction"
    )

    LaunchedEffect(minZoomRatio, maxZoomRatio) {
        hitMinHaptic = zoomRatio <= minZoomRatio + 0.01f
        hitMaxHaptic = zoomRatio >= maxZoomRatio - 0.01f
        lastHapticStep = floor(zoomRatio).toInt()
    }

    fun updateZoomFromLocalX(localX: Float) {
        val usableW = (trackWidthPx.toFloat() - knobWidthPx).coerceAtLeast(1f)
        val halfKnob = knobWidthPx / 2f
        val fraction = ((localX - halfKnob) / usableW).coerceIn(0f, 1f)
        val nextZoom = (minZoomRatio + fraction * range).coerceIn(minZoomRatio, maxZoomRatio)

        val nowAtMin = fraction <= 0.005f
        val nowAtMax = fraction >= 0.995f
        val currentIntStep = floor(nextZoom + 0.001f).toInt()

        val crossedMin = nowAtMin && !hitMinHaptic
        val crossedMax = nowAtMax && !hitMaxHaptic
        val crossedIntegerStep = currentIntStep != lastHapticStep && !nowAtMin && !nowAtMax

        if (crossedMin || crossedMax || crossedIntegerStep) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }

        hitMinHaptic = nowAtMin
        hitMaxHaptic = nowAtMax
        lastHapticStep = currentIntStep
        onZoomChange(nextZoom)
    }

    Box(
        modifier = modifier
            .onSizeChanged { trackWidthPx = it.width }
            .pointerInput(minZoomRatio, maxZoomRatio, knobWidthPx) {
                detectTapGestures { offset ->
                    updateZoomFromLocalX(offset.x)
                }
            }
            .pointerInput(minZoomRatio, maxZoomRatio, knobWidthPx) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    updateZoomFromLocalX(change.position.x)
                }
            }
            .testTag("vid8_zoom_slider"),
        contentAlignment = Alignment.CenterStart
    ) {
        // Subtle recessed amber indicator trace inside the horizontal groove up to the knob
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val padX = knobWidthPx / 2f
            val usableW = (size.width - knobWidthPx).coerceAtLeast(1f)
            val activeEndX = padX + animatedFraction * usableW
            val grooveH = 3.dp.toPx()

            drawRoundRect(
                color = Color(0x55FFFFFF),
                topLeft = Offset(padX, cy - grooveH / 2f),
                size = Size(usableW, grooveH),
                cornerRadius = CornerRadius(grooveH / 2f, grooveH / 2f)
            )
            if (activeEndX > padX + 1f) {
                drawRoundRect(
                    color = AccentAmber.copy(alpha = 0.85f),
                    topLeft = Offset(padX, cy - grooveH / 2f),
                    size = Size((activeEndX - padX).coerceAtLeast(0f), grooveH),
                    cornerRadius = CornerRadius(grooveH / 2f, grooveH / 2f)
                )
            }
        }

        // Physical metallic zoom slider knob (NEVER rotated: rotationZ = 0f)
        val maxTravelPx = (trackWidthPx.toFloat() - knobWidthPx).coerceAtLeast(0f)
        val knobOffsetXPx = (animatedFraction * maxTravelPx).roundToInt()

        Image(
            painter = painterResource(id = R.drawable.btn_vid8_zoom_knob),
            contentDescription = "Power zoom slider ${String.format(Locale.US, "%.1fx", zoomRatio)}",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .offset { IntOffset(knobOffsetXPx, 0) }
                .size(width = knobWidthDp, height = knobHeightDp)
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(6.dp),
                    ambientColor = Color.Black,
                    spotColor = Color.Black
                )
                .graphicsLayer {
                    rotationZ = 0f
                }
        )
    }
}

@Composable
private fun Vid8RecordButton(
    isRecording: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = spring(
            stiffness = Spring.StiffnessHigh,
            dampingRatio = Spring.DampingRatioMediumBouncy
        ),
        label = "vid8_rec_press_scale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "vid8_rec_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vid8_rec_pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.80f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vid8_rec_pulse_alpha"
    )

    Box(
        modifier = modifier
            .size(94.dp)
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center
    ) {
        // Pulsing red ring when actively recording
        if (isRecording) {
            Canvas(
                modifier = Modifier
                    .size(84.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        alpha = pulseAlpha
                    }
            ) {
                drawCircle(
                    color = ShutterRed,
                    radius = size.minDimension / 2f,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx())
                )
            }
        }

        Box(
            modifier = Modifier
                .size(82.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .shadow(
                    elevation = 10.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black,
                    spotColor = Color.Black
                )
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.25f)),
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.btn_vid8_rec),
                contentDescription = if (isRecording) "Stop recording" else "Start recording",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            // Thin centered white stop square overlaid when recording
            if (isRecording) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(2.2.dp, Color.White.copy(alpha = 0.94f), RoundedCornerShape(3.dp))
                )
            }
        }
    }
}

@Composable
fun Vid8KeycapButton(
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "vid8_keycap_scale"
    )

    val bgBrush = if (active) {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF45464A), Color(0xFF2B2C30), Color(0xFF1F2023))
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF343538), Color(0xFF242528), Color(0xFF1A1B1D))
        )
    }

    val borderColor = when {
        !enabled -> Color(0xFF3A3B3E)
        active -> Color(0xFF7D7B73)
        else -> Color(0xFF55565B)
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.52f)
            .shadow(
                elevation = if (isPressed && enabled) 1.dp else 4.dp,
                shape = RoundedCornerShape(7.dp),
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
            .clip(RoundedCornerShape(7.dp))
            .background(bgBrush)
            .border(1.dp, borderColor, RoundedCornerShape(7.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = AccentAmber.copy(alpha = 0.25f)),
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Glowing amber hardware indicator LED dot
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .then(
                        if (active) {
                            Modifier.shadow(
                                elevation = 5.dp,
                                shape = CircleShape,
                                ambientColor = AccentAmber,
                                spotColor = AccentAmber
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(CircleShape)
                    .background(if (active) AccentAmber else Color(0xFF141415))
                    .border(
                        width = 0.75.dp,
                        color = if (active) Color(0xFFFFE07D) else Color(0xFF47484C),
                        shape = CircleShape
                    )
            )
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                letterSpacing = 0.6.sp,
                color = if (active) Color(0xFFF6F4EE) else Color(0xFFB8B6AE),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
