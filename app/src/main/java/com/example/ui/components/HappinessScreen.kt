package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CameraControlState
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val HappyVintageGold = Color(0xFFB89F5D)
private val HappySilverLight = Color(0xFFD5D3CC)
private val HappySilverMid = Color(0xFFAFAEA6)
private val HappySilverDark = Color(0xFF777770)
private val HappyIronEdgeLight = Color(0xFF5A5B58)
private val HappyIronEdgeDark = Color(0xFF1A1B1A)
private val HappyIronCollar = Color(0xFF2B2C2A)
private val HappyEngravedDark = Color(0xFF1F201E)
private val HappyEngravedHighlight = Color(0x99F3F1EA)
private val HappyKeycapTop = Color(0xFF393A37)
private val HappyKeycapBottom = Color(0xFF1E1F1D)
private val HappyKeycapActiveTop = Color(0xFF292720)
private val HappyKeycapActiveBottom = Color(0xFF171612)
private val HappyRecessedTrack = Color(0xEE111211)
private val HappyTextLight = Color(0xFFF0EEE6)
private val HappyTextMuted = Color(0xFFA8A69E)
private val HappyCrimsonPulse = Color(0xFFE03131)

/**
 * Skeuomorphic vintage 1956 camera screen for "HAPPINESS" (Square 1:1 Toy Camera)
 * designed full-bleed for 19.5:9 displays (Samsung Galaxy S25 Ultra).
 *
 * Uses sliced assets in `res/drawable-nodpi/`:
 * - `bg_happiness_body.jpg`: hammered iron-gray & pebbled leather vintage body (full bleed)
 * - `btn_happiness_shutter.png`: concave crimson vintage shutter with knurled chrome ring
 */
@Composable
fun HappinessScreen(
    controls: CameraControlState,
    isVideoMode: Boolean,
    recordingSeconds: Float?,
    evValue: Float = controls.evStep,
    zoomValue: Float = controls.zoomFactor,
    minZoomRatio: Float = 1.0f,
    maxZoomRatio: Float = 4.0f,
    developingCount: Int = 0,
    onBack: () -> Unit = {},
    onImportMedia: () -> Unit = {},
    onSwitchCamera: () -> Unit = {},
    onOpenGallery: () -> Unit = {},
    onSelectVideoMode: (Boolean) -> Unit = {},
    onEvChange: (Float) -> Unit = {},
    onZoomChange: (Float) -> Unit = {},
    onShutterPhoto: () -> Unit = {},
    onToggleVideoRecord: () -> Unit = {},
    viewfinder: @Composable (Modifier) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isRecording = recordingSeconds != null
    val safeMinZoom = minZoomRatio.coerceAtLeast(0.5f)
    val safeMaxZoom = maxZoomRatio.coerceAtLeast(safeMinZoom + 0.5f)

    val evNormalized = if (abs(evValue) < 0.05f) 0f else evValue.coerceIn(-2.0f, 2.0f)
    val evFormatted = String.format(Locale.US, "%+.1f EV", evNormalized)
    val zoom2xActive = zoomValue >= 1.5f

    val stepEv: (Float) -> Unit = { delta ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val raw = (evValue + delta).coerceIn(-2.0f, 2.0f)
        val rounded = (raw * 10f).roundToInt() / 10f
        onEvChange(if (abs(rounded) < 0.05f) 0f else rounded)
    }

    val resetEv = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onEvChange(0f)
    }

    val selectZoomPreset: (Float) -> Unit = { target ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onZoomChange(target.coerceIn(safeMinZoom, safeMaxZoom))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed hammered iron-gray & pebbled leather vintage 1956 camera body
        Image(
            painter = painterResource(id = R.drawable.bg_happiness_body),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Soft edge vignette shadow so controls & brushed metal plate pop cleanly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.28f),
                        0.16f to Color.Transparent,
                        0.76f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.34f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1A. Top Bar on Upper Iron Plate
            HappinessTopBar(
                developingCount = developingCount,
                onBack = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onBack()
                },
                onImportMedia = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onImportMedia()
                },
                onSwitchCamera = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSwitchCamera()
                },
                onOpenGallery = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenGallery()
                }
            )

            // 1B. Brushed Silver Vintage Nameplate with Corner Screws
            HappinessVintageNameplate(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .padding(horizontal = 24.dp)
                    .padding(top = 6.dp)
            )

            Spacer(modifier = Modifier.weight(0.55f))

            // 2. Centered 1:1 Square Viewfinder framed in Beveled Dark Iron Collar
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center
            ) {
                val frameSide = minOf(maxWidth, 420.dp)
                HappinessIronViewfinderFrame(
                    isVideoMode = isVideoMode,
                    isRecording = isRecording,
                    recordingSeconds = recordingSeconds ?: 0f,
                    modifier = Modifier
                        .width(frameSide)
                        .aspectRatio(1f),
                    viewfinder = viewfinder
                )
            }

            Spacer(modifier = Modifier.weight(0.5f))

            // 3. Compact Antique Keycap Control Deck (EV Stepper, Zoom 1x/2x, PHOTO/VIDEO)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Row 1: EV Stepper ("−"  "+0.0 EV"  "+") + Zoom Presets ("1x" / "2x")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HappinessEvStepper(
                        evFormatted = evFormatted,
                        isZero = abs(evNormalized) < 0.05f,
                        onDecrement = { stepEv(-0.3f) },
                        onIncrement = { stepEv(0.3f) },
                        onReset = resetEv,
                        modifier = Modifier.weight(1f)
                    )

                    HappinessZoomToggle(
                        is2xActive = zoom2xActive,
                        onSelect1x = { selectZoomPreset(1.0f) },
                        onSelect2x = { selectZoomPreset(2.0f) }
                    )
                }

                // Row 2: Vintage Sliding Capsule Toggle ("PHOTO" / "VIDEO")
                HappinessModeToggle(
                    isVideoMode = isVideoMode,
                    enabled = !isRecording,
                    onSelectMode = { video ->
                        if (video != isVideoMode) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectVideoMode(video)
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.weight(0.6f))

            // 4. Bottom Shutter Deck (Dominant 86.dp Vintage Crimson Button)
            HappinessShutterDeck(
                isVideoMode = isVideoMode,
                isRecording = isRecording,
                onTrigger = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (isVideoMode) onToggleVideoRecord() else onShutterPhoto()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 18.dp)
            )
        }
    }
}

@Composable
private fun HappinessTopBar(
    developingCount: Int,
    onBack: () -> Unit,
    onImportMedia: () -> Unit,
    onSwitchCamera: () -> Unit,
    onOpenGallery: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("happiness_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = HappyTextLight,
                modifier = Modifier.size(22.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = "Happiness",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = HappyTextLight,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Vintage Iron Tone",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 10.sp,
                color = HappyVintageGold,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onImportMedia,
            modifier = Modifier.testTag("happiness_import_btn")
        ) {
            Icon(
                imageVector = Icons.Filled.AddPhotoAlternate,
                contentDescription = stringResource(R.string.cd_import_photo),
                tint = HappyTextLight,
                modifier = Modifier.size(21.dp)
            )
        }

        IconButton(
            onClick = onSwitchCamera,
            modifier = Modifier.testTag("happiness_switch_camera_btn")
        ) {
            Icon(
                imageVector = Icons.Filled.FlipCameraAndroid,
                contentDescription = stringResource(R.string.cd_flip_camera),
                tint = HappyTextLight,
                modifier = Modifier.size(21.dp)
            )
        }

        IconButton(
            onClick = onOpenGallery,
            modifier = Modifier.testTag("happiness_gallery_btn")
        ) {
            BadgedBox(
                badge = {
                    if (developingCount > 0) {
                        Badge(
                            containerColor = HappyVintageGold,
                            contentColor = HappyEngravedDark
                        ) {
                            Text(
                                text = developingCount.toString(),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.Filled.PhotoLibrary,
                    contentDescription = stringResource(R.string.cd_gallery),
                    tint = HappyTextLight,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
private fun HappinessVintageNameplate(modifier: Modifier = Modifier) {
    val plateShape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .shadow(elevation = 6.dp, shape = plateShape, clip = false)
            .clip(plateShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        HappySilverLight,
                        HappySilverMid,
                        Color(0xFFC2C0B8),
                        HappySilverDark
                    )
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFF3F2EC), Color(0xFF3E3F3B))
                ),
                shape = plateShape
            )
            .height(34.dp)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        // Subtle brushed-metal horizontal hairline texture
        Canvas(modifier = Modifier.fillMaxSize()) {
            for (y in 2 until size.height.toInt() step 3) {
                drawLine(
                    color = if (y % 6 == 0) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.04f),
                    start = Offset(0f, y.toFloat()),
                    end = Offset(size.width, y.toFloat()),
                    strokeWidth = 0.8f
                )
            }
        }

        // Four corner slotted screws
        SlottedScrew(modifier = Modifier.align(Alignment.TopStart).padding(top = 4.dp), angleDeg = 28f)
        SlottedScrew(modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp), angleDeg = -42f)
        SlottedScrew(modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp), angleDeg = -18f)
        SlottedScrew(modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 4.dp), angleDeg = 54f)

        // Engraved dark monospace nameplate text with faint lower highlight bevel
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "HAPPINESS TYPE 1 • 1956",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.6.sp,
                color = HappyEngravedHighlight,
                maxLines = 1,
                modifier = Modifier.offset(y = 0.8.dp)
            )
            Text(
                text = "HAPPINESS TYPE 1 • 1956",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.6.sp,
                color = HappyEngravedDark,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SlottedScrew(
    angleDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(6.dp)) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFEAE8E0), Color(0xFF7B7B74), Color(0xFF2E2F2C)),
                center = Offset(c.x - r * 0.25f, c.y - r * 0.25f),
                radius = r * 1.4f
            ),
            radius = r,
            center = c
        )
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = (kotlin.math.cos(rad) * r * 0.78f).toFloat()
        val dy = (kotlin.math.sin(rad) * r * 0.78f).toFloat()
        drawLine(
            color = Color(0xFF1F201D),
            start = Offset(c.x - dx, c.y - dy),
            end = Offset(c.x + dx, c.y + dy),
            strokeWidth = 1.1.dp.toPx()
        )
    }
}

@Composable
private fun HappinessIronViewfinderFrame(
    isVideoMode: Boolean,
    isRecording: Boolean,
    recordingSeconds: Float,
    modifier: Modifier = Modifier,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val outerShape = RoundedCornerShape(6.dp)
    val innerShape = RoundedCornerShape(3.dp)

    Box(
        modifier = modifier
            .shadow(elevation = 14.dp, shape = outerShape, clip = false)
            .clip(outerShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF474844),
                        HappyIronCollar,
                        Color(0xFF1B1C1B),
                        Color(0xFF3A3B38)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF7A7C76), HappyIronEdgeDark)
                ),
                shape = outerShape
            )
            .padding(2.5.dp) // ~2.5.dp beveled dark iron collar
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(innerShape)
                .background(Color(0xFF0E0E0D))
                .border(0.8.dp, Color(0xFF090908), innerShape)
                .drawWithContent {
                    drawContent()
                    // Subtle inner recess shadow along all four edges of the glass
                    val shade = size.minDimension * 0.055f
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.42f),
                            0.06f to Color.Transparent
                        )
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.94f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.42f)
                        )
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.30f),
                            (shade / size.width).coerceIn(0.02f, 0.1f) to Color.Transparent
                        )
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            (1f - (shade / size.width)).coerceIn(0.9f, 0.98f) to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.30f)
                        )
                    )
                }
        ) {
            viewfinder(Modifier.fillMaxSize())

            // Live video recording timer positioned inside the top-left of the 1:1 viewfinder
            if (isVideoMode && isRecording) {
                val pulseTransition = rememberInfiniteTransition(label = "happiness_vf_rec_pulse")
                val pulseAlpha by pulseTransition.animateFloat(
                    initialValue = 0.45f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 680, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "happiness_vf_pulse_alpha"
                )
                val clampedSec = recordingSeconds.toInt().coerceIn(0, 15)
                val timerText = String.format(Locale.US, "00:%02d / 00:15", clampedSec)

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xCC121110),
                    border = BorderStroke(1.dp, HappyVintageGold.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 14.dp, top = 16.dp)
                        .testTag("happiness_rec_timer")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(HappyCrimsonPulse.copy(alpha = pulseAlpha))
                        )
                        Text(
                            text = timerText,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = HappyTextLight,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HappinessEvStepper(
    evFormatted: String,
    isZero: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trayShape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .height(50.dp)
            .clip(trayShape)
            .background(HappyRecessedTrack)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(HappyIronEdgeDark, HappyIronEdgeLight)),
                shape = trayShape
            )
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AntiqueKeycapButton(
            label = "−",
            onClick = onDecrement,
            contentDescription = "Decrease exposure compensation",
            modifier = Modifier.testTag("happiness_ev_minus_btn"),
            keyWidth = 38.dp,
            keyHeight = 36.dp
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .height(38.dp)
                .clip(RoundedCornerShape(4.dp))
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Reset EV to zero",
                    onClick = onReset
                )
                .testTag("happiness_ev_value_btn"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = evFormatted,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp,
                color = if (isZero) HappyTextLight else HappyVintageGold,
                maxLines = 1
            )
        }

        AntiqueKeycapButton(
            label = "+",
            onClick = onIncrement,
            contentDescription = "Increase exposure compensation",
            modifier = Modifier.testTag("happiness_ev_plus_btn"),
            keyWidth = 38.dp,
            keyHeight = 36.dp
        )
    }
}

@Composable
private fun HappinessZoomToggle(
    is2xActive: Boolean,
    onSelect1x: () -> Unit,
    onSelect2x: () -> Unit
) {
    val trayShape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .height(50.dp)
            .clip(trayShape)
            .background(HappyRecessedTrack)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(HappyIronEdgeDark, HappyIronEdgeLight)),
                shape = trayShape
            )
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        AntiqueKeycapButton(
            label = "1x",
            isActive = !is2xActive,
            showIndicatorDot = true,
            onClick = onSelect1x,
            contentDescription = "Zoom 1x",
            modifier = Modifier.testTag("happiness_zoom_1x_btn"),
            keyWidth = 44.dp,
            keyHeight = 36.dp,
            fontSizeSp = 11f
        )
        AntiqueKeycapButton(
            label = "2x",
            isActive = is2xActive,
            showIndicatorDot = true,
            onClick = onSelect2x,
            contentDescription = "Zoom 2x",
            modifier = Modifier.testTag("happiness_zoom_2x_btn"),
            keyWidth = 44.dp,
            keyHeight = 36.dp,
            fontSizeSp = 11f
        )
    }
}

@Composable
private fun AntiqueKeycapButton(
    label: String,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    showIndicatorDot: Boolean = false,
    keyWidth: androidx.compose.ui.unit.Dp = 42.dp,
    keyHeight: androidx.compose.ui.unit.Dp = 36.dp,
    fontSizeSp: Float = 16f
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "happiness_keycap_scale"
    )
    val shape = RoundedCornerShape(5.dp)

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .scale(scale)
            .size(width = keyWidth, height = keyHeight)
            .shadow(elevation = if (pressed) 0.dp else 3.dp, shape = shape, clip = false)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    if (isActive) {
                        listOf(HappyKeycapActiveTop, HappyKeycapActiveBottom)
                    } else {
                        listOf(HappyKeycapTop, HappyKeycapBottom)
                    }
                )
            )
            .border(
                border = BorderStroke(
                    width = 0.9.dp,
                    brush = Brush.verticalGradient(
                        if (isActive) {
                            listOf(HappyVintageGold.copy(alpha = 0.85f), Color(0xFF473E26))
                        } else {
                            listOf(Color(0xFF666762), Color(0xFF161715))
                        }
                    )
                ),
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = fontSizeSp.sp,
                color = if (isActive) HappyVintageGold else HappyTextLight,
                maxLines = 1
            )
            if (showIndicatorDot) {
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) HappyVintageGold else Color(0xFF3E403C)
                        )
                )
            }
        }
    }
}

@Composable
private fun HappinessModeToggle(
    isVideoMode: Boolean,
    enabled: Boolean,
    onSelectMode: (Boolean) -> Unit
) {
    val capsuleWidth = 176.dp
    val capsuleHeight = 42.dp
    val pillWidth = 82.dp
    val pillOffset by animateDpAsState(
        targetValue = if (isVideoMode) (capsuleWidth - pillWidth - 4.dp) else 4.dp,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "happiness_mode_pill_offset"
    )
    val photoTextColor by animateColorAsState(
        targetValue = if (!isVideoMode) HappyVintageGold else HappyTextMuted,
        label = "happiness_photo_color"
    )
    val videoTextColor by animateColorAsState(
        targetValue = if (isVideoMode) HappyVintageGold else HappyTextMuted,
        label = "happiness_video_color"
    )

    Box(
        modifier = Modifier
            .width(capsuleWidth)
            .height(capsuleHeight)
            .clip(RoundedCornerShape(21.dp))
            .background(HappyRecessedTrack)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(HappyIronEdgeDark, HappyIronEdgeLight)),
                shape = RoundedCornerShape(21.dp)
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        // Sliding antique brushed-metal pill
        Box(
            modifier = Modifier
                .offset(x = pillOffset)
                .width(pillWidth)
                .height(capsuleHeight - 8.dp)
                .shadow(elevation = 3.dp, shape = RoundedCornerShape(17.dp), clip = false)
                .clip(RoundedCornerShape(17.dp))
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF42413C), Color(0xFF21201C)))
                )
                .border(
                    width = 0.8.dp,
                    color = HappyVintageGold.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(17.dp)
                )
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .fillMaxHeight()
                    .clickable(enabled = enabled, role = Role.Tab) { onSelectMode(false) }
                    .testTag("happiness_mode_photo_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "PHOTO",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = photoTextColor,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .fillMaxHeight()
                    .clickable(enabled = enabled, role = Role.Tab) { onSelectMode(true) }
                    .testTag("happiness_mode_video_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "VIDEO",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = videoTextColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun HappinessShutterDeck(
    isVideoMode: Boolean,
    isRecording: Boolean,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMedium,
            dampingRatio = Spring.DampingRatioMediumBouncy
        ),
        label = "happiness_shutter_scale"
    )

    val pulseTransition = rememberInfiniteTransition(label = "happiness_video_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "happiness_pulse_alpha"
    )

    Box(
        modifier = modifier.height(94.dp),
        contentAlignment = Alignment.Center
    ) {
        // Dominant 86.dp Vintage Crimson Shutter with Knurled Chrome Ring
        Box(
            modifier = Modifier
                .size(86.dp)
                .scale(scale)
                .shadow(
                    elevation = if (pressed) 3.dp else 10.dp,
                    shape = CircleShape,
                    clip = false
                )
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onTrigger
                )
                .semantics {
                    contentDescription = when {
                        isVideoMode && isRecording -> "Stop recording video"
                        isVideoMode -> "Start recording video"
                        else -> "Take photo"
                    }
                }
                .testTag("happiness_shutter_btn"),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.btn_happiness_shutter),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            // Video Mode center pulsing red dot / Stop square indicator
            if (isVideoMode) {
                if (isRecording) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.94f))
                            .border(1.dp, Color(0xFF420A0A), RoundedCornerShape(3.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(HappyCrimsonPulse.copy(alpha = pulseAlpha))
                            .border(1.dp, Color(0xFFFFCCCC).copy(alpha = 0.7f), CircleShape)
                    )
                }
            }
        }
    }
}
