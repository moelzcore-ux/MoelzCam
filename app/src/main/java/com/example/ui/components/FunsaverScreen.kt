package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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

private val FsYellowMatte = Color(0xFFF2C94C)
private val FsYellowWarm = Color(0xFFE5B93A)
private val FsYellowMuted = Color(0xFFD9B650)
private val FsYellowDeep = Color(0xFFB58612)
private val FsAbsBlack = Color(0xFF1A1B1C)
private val FsAbsCharcoal = Color(0xFF282A2C)
private val FsAbsHighlight = Color(0xFF474A4E)
private val FsAbsShadow = Color(0xFF0E0F10)
private val FsCounterCream = Color(0xFFF4EFE0)
private val FsCounterInk = Color(0xFF191917)
private val FsTextWhite = Color(0xFFF2F1EC)

/**
 * Skeuomorphic yellow-and-black ABS plastic camera screen for "Funsaver" (formerly "#FR2",
 * Disposable 35mm ISO 800) designed full-bleed for 19.5:9 displays (Samsung Galaxy S25 Ultra).
 *
 * Uses sliced assets in `res/drawable-nodpi/`:
 * - `bg_fr2_body.jpg`: matte black ABS body with molded yellow bumpers (full bleed)
 * - `btn_fr2_shutter.png`: matte yellow concave shutter button with textured black bezel ring
 */
@Composable
fun FunsaverScreen(
    controls: CameraControlState,
    developingCount: Int = 0,
    shotCounter: Int = 0,
    onBack: () -> Unit = {},
    onImportMedia: () -> Unit = {},
    onSwitchCamera: () -> Unit = {},
    onOpenGallery: () -> Unit = {},
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit = {},
    onShutterPhoto: () -> Unit = {},
    viewfinder: @Composable (Modifier) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val flashOn = controls.flashEnabled

    // Local 27-exposure disposable film counter (no Room DB schema change)
    var remainingFrames by remember { mutableIntStateOf(27) }
    var wheelOffset by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shotCounter) {
        if (shotCounter > 0) {
            remainingFrames = if (remainingFrames <= 1) 27 else remainingFrames - 1
            wheelOffset += 1f
        }
    }

    val animatedWheelOffset by animateFloatAsState(
        targetValue = wheelOffset,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "funsaver_wind_wheel_offset"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed matte black ABS plastic back body with molded yellow bumpers
        Image(
            painter = painterResource(id = R.drawable.bg_fr2_body),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle vertical readability shade on upper housing
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.28f),
                        0.18f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.16f)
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
            // 1A. Top Bar
            FunsaverTopBar(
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

            // 1B. Embossed dark label strip: FUNSAVER • 800 ISO • 3:2
            FunsaverEmbossedStrip(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .padding(top = 6.dp)
            )

            Spacer(modifier = Modifier.weight(0.65f))

            // 2. Centered 3:2 Viewfinder with thick molded matte black ABS bezel
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                val frameWidth = minOf(maxWidth, 430.dp)
                FunsaverViewfinderFrame(
                    modifier = Modifier
                        .width(frameWidth)
                        .aspectRatio(3f / 2f),
                    viewfinder = viewfinder
                )
            }

            Spacer(modifier = Modifier.weight(0.45f))

            // 3. Control Row below Viewfinder: Physical FLASH Slide Switch (Left) + Film Counter (Right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 26.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FunsaverFlashSlideSwitch(
                    flashOn = flashOn,
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUpdateControls { it.copy(flashEnabled = !it.flashEnabled) }
                    }
                )

                FunsaverFilmCounterWindow(
                    framesLeft = remainingFrames,
                    modifier = Modifier.testTag("funsaver_film_counter")
                )
            }

            Spacer(modifier = Modifier.weight(0.65f))

            // 4. Bottom Shutter Deck: Concave Yellow Shutter + Animated Serrated "WIND" Thumb Wheel
            FunsaverShutterDeck(
                wheelProgress = animatedWheelOffset,
                onTrigger = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onShutterPhoto()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 26.dp)
            )
        }
    }
}

@Composable
private fun FunsaverTopBar(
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
            modifier = Modifier.testTag("funsaver_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = FsTextWhite,
                modifier = Modifier.size(22.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = "Funsaver",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = FsTextWhite,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Disposable 35mm",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                color = FsYellowMuted,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onImportMedia,
            modifier = Modifier.testTag("funsaver_import_btn")
        ) {
            Icon(
                imageVector = Icons.Filled.AddPhotoAlternate,
                contentDescription = stringResource(R.string.cd_import_photo),
                tint = FsTextWhite,
                modifier = Modifier.size(21.dp)
            )
        }

        IconButton(
            onClick = onSwitchCamera,
            modifier = Modifier.testTag("funsaver_switch_camera_btn")
        ) {
            Icon(
                imageVector = Icons.Filled.FlipCameraAndroid,
                contentDescription = stringResource(R.string.cd_flip_camera),
                tint = FsTextWhite,
                modifier = Modifier.size(21.dp)
            )
        }

        IconButton(
            onClick = onOpenGallery,
            modifier = Modifier.testTag("funsaver_gallery_btn")
        ) {
            BadgedBox(
                badge = {
                    if (developingCount > 0) {
                        Badge(
                            containerColor = FsYellowMatte,
                            contentColor = FsAbsBlack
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
                    tint = FsTextWhite,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
private fun FunsaverEmbossedStrip(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Surface(
        shape = shape,
        color = Color(0xE6141516),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(listOf(FsAbsHighlight, FsAbsShadow))
        ),
        shadowElevation = 4.dp,
        modifier = modifier
    ) {
        Text(
            text = "FUNSAVER • 800 ISO • 3:2",
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.5.sp,
            color = FsYellowMatte,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun FunsaverViewfinderFrame(
    modifier: Modifier = Modifier,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val outerShape = RoundedCornerShape(10.dp)
    val innerShape = RoundedCornerShape(6.dp)

    Box(
        modifier = modifier
            .shadow(elevation = 14.dp, shape = outerShape, clip = false)
            .clip(outerShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF33363A), FsAbsBlack, Color(0xFF101112))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(FsAbsHighlight, FsAbsShadow)),
                shape = outerShape
            )
            .padding(4.dp) // Thick molded ABS plastic bezel
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(innerShape)
                .background(Color(0xFF0A0A0B))
                .border(1.dp, Color(0xFF050506), innerShape)
                .drawWithContent {
                    drawContent()
                    // Subtle molded recess inner shadow
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.42f),
                            0.08f to Color.Transparent
                        )
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.92f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.40f)
                        )
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.30f),
                            0.05f to Color.Transparent
                        )
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.95f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.30f)
                        )
                    )
                }
        ) {
            viewfinder(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun FunsaverFlashSlideSwitch(
    flashOn: Boolean,
    onToggle: () -> Unit
) {
    val trackWidth = 132.dp
    val trackHeight = 42.dp
    val knobWidth = 52.dp
    val knobOffset by animateDpAsState(
        targetValue = if (flashOn) (trackWidth - knobWidth - 4.dp) else 4.dp,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "funsaver_flash_knob_offset"
    )
    val dotColor by animateColorAsState(
        targetValue = if (flashOn) FsYellowMatte else Color(0xFF47494B),
        label = "funsaver_flash_dot_color"
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(
                        width = 0.8.dp,
                        color = if (flashOn) Color(0xFFFFF1A8) else Color(0xFF1A1B1C),
                        shape = CircleShape
                    )
            )
            Text(
                text = if (flashOn) "FLASH ON" else "FLASH OFF",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
                color = if (flashOn) FsYellowMatte else FsTextWhite.copy(alpha = 0.72f),
                maxLines = 1
            )
        }

        // Physical molded dark-plastic slide switch with sliding matte yellow knob
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .width(trackWidth)
                .height(trackHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.verticalGradient(listOf(FsAbsShadow, Color(0xFF202224)))
                )
                .border(
                    width = 1.2.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            if (flashOn) FsYellowDeep else FsAbsShadow,
                            if (flashOn) FsYellowWarm else FsAbsHighlight
                        )
                    ),
                    shape = RoundedCornerShape(8.dp)
                )
                .clickable(
                    role = Role.Switch,
                    onClickLabel = if (flashOn) "Turn flash off" else "Turn flash on",
                    onClick = onToggle
                )
                .semantics {
                    contentDescription = if (flashOn) "Flash On" else "Flash Off"
                }
                .testTag("fr2_flash_toggle_btn"),
            contentAlignment = Alignment.CenterStart
        ) {
            // Track labels visible on the inactive side
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "OFF",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (flashOn) FsTextWhite.copy(alpha = 0.42f) else Color.Transparent
                )
                Text(
                    text = "ON",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (flashOn) Color.Transparent else FsTextWhite.copy(alpha = 0.42f)
                )
            }

            // Sliding ribbed yellow plastic knob
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .width(knobWidth)
                    .height(trackHeight - 8.dp)
                    .shadow(elevation = 4.dp, shape = RoundedCornerShape(6.dp), clip = false)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.verticalGradient(
                            if (flashOn) {
                                listOf(Color(0xFFFFDE6B), FsYellowMatte, FsYellowWarm)
                            } else {
                                listOf(Color(0xFF4F5256), Color(0xFF2B2D30))
                            }
                        )
                    )
                    .border(
                        width = 0.9.dp,
                        color = if (flashOn) Color(0xFFFFF2B8) else FsAbsHighlight,
                        shape = RoundedCornerShape(6.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = if (flashOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = null,
                        tint = if (flashOn) FsAbsBlack else FsYellowMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    // Tactile molded grip ridges
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(3.dp)
                                    .background(
                                        if (flashOn) FsAbsBlack.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.25f)
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FunsaverFilmCounterWindow(
    framesLeft: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = "EXP",
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = FsTextWhite.copy(alpha = 0.72f),
            maxLines = 1
        )
        // Recessed circular cream-white frame counter window
        Box(
            modifier = Modifier
                .size(44.dp)
                .shadow(elevation = 1.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(FsAbsShadow)
                .border(
                    width = 2.dp,
                    brush = Brush.verticalGradient(listOf(FsAbsShadow, FsAbsHighlight)),
                    shape = CircleShape
                )
                .padding(3.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFFFFCF0), FsCounterCream, Color(0xFFD5CEB8))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = String.format(Locale.US, "%02d", framesLeft),
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = FsCounterInk,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FunsaverShutterDeck(
    wheelProgress: Float,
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
        label = "funsaver_shutter_scale"
    )

    Box(
        modifier = modifier.height(94.dp),
        contentAlignment = Alignment.Center
    ) {
        // Concave Matte Yellow Shutter Button (btn_fr2_shutter.png)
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
                .semantics { contentDescription = "Take photo" }
                .testTag("funsaver_shutter_btn"),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.btn_fr2_shutter),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Right-side decorative serrated ABS "WIND" thumb wheel with animated advancement
        Column(
            modifier = Modifier.align(Alignment.CenterEnd),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "WIND",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                letterSpacing = 1.2.sp,
                color = FsYellowMuted,
                maxLines = 1
            )
            FunsaverWindThumbWheel(
                wheelProgress = wheelProgress,
                modifier = Modifier
                    .width(68.dp)
                    .height(22.dp)
            )
            Text(
                text = "▸▸▸",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                color = FsTextWhite.copy(alpha = 0.52f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FunsaverWindThumbWheel(
    wheelProgress: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())

        // Recessed plastic slot housing
        drawRoundRect(
            color = Color(0xFF0A0B0C),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = corner
        )

        val pad = 2.dp.toPx()
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        // Molded wheel base cylinder gradient
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF1A1C1E), Color(0xFF3E4145), Color(0xFF16181A))
            ),
            topLeft = Offset(pad, pad),
            size = Size(innerW, innerH),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )

        // Serrated ridges sliding rightward on every photo taken
        val ridgeSpacing = 7.dp.toPx()
        val phasePx = (wheelProgress * ridgeSpacing * 1.4f) % ridgeSpacing
        var x = pad + phasePx
        while (x < w - pad - 1.5.dp.toPx()) {
            drawLine(
                color = Color(0xFF08090A),
                start = Offset(x, pad + 1.dp.toPx()),
                end = Offset(x, h - pad - 1.dp.toPx()),
                strokeWidth = 2.2.dp.toPx()
            )
            drawLine(
                color = Color(0xFF63676C).copy(alpha = 0.65f),
                start = Offset(x + 1.6.dp.toPx(), pad + 1.dp.toPx()),
                end = Offset(x + 1.6.dp.toPx(), h - pad - 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            x += ridgeSpacing
        }
    }
}
