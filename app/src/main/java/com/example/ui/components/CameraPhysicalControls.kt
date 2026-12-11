package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.BrassGold
import com.example.ui.theme.BrassGoldDark
import com.example.ui.theme.BrushedSilver
import com.example.ui.theme.BrushedSilverDark
import com.example.ui.theme.BrushedSilverLight
import com.example.ui.theme.CreamButton
import com.example.ui.theme.InkBlack
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LcdDarkText
import com.example.ui.theme.LcdGreenBg
import com.example.ui.theme.LeatherBlack
import com.example.ui.theme.ShutterRed
import com.example.ui.theme.ShutterRedDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws realistic pebbled black or brown leather camera wrap texture.
 */
@Composable
fun LeatherTextureBackground(
    baseColor: Color = LeatherBlack,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.background(baseColor)) {
        val rng = Random(707)
        val count = ((size.width * size.height) / 140f).toInt().coerceIn(400, 2600)
        repeat(count) {
            val x = rng.nextFloat() * size.width
            val y = rng.nextFloat() * size.height
            val r = 1.2f + rng.nextFloat() * 2.2f
            val highlight = rng.nextBoolean()
            drawCircle(
                color = if (highlight) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.24f),
                radius = r,
                center = Offset(x, y)
            )
        }
    }
}

/**
 * Iconic red circular shutter button with camera glyph (PRD Section 6 & 10).
 */
@Composable
fun RedCameraShutterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 66.dp,
    enabled: Boolean = true
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(size)
            .minimumInteractiveComponentSize()
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(ShutterRed, ShutterRedDark),
                    center = Offset(0.35f, 0.35f)
                )
            )
            .border(3.dp, Color(0xFF1F1F1D), CircleShape)
            .clickable(enabled = enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .testTag("shutter_button"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.CameraAlt,
            contentDescription = stringResource(R.string.cd_shutter),
            tint = Color.White,
            modifier = Modifier.size(size * 0.44f)
        )
    }
}

/**
 * Large cream mechanical shutter button for LF Wet Plate (PRD Section 6 & 8A.7).
 */
@Composable
fun CreamLargeShutterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 74.dp
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(size)
            .minimumInteractiveComponentSize()
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFFE7D8B6), CreamButton, Color(0xFF9E8A63))
                )
            )
            .border(3.dp, Color(0xFF282622), CircleShape)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .testTag("shutter_button")
    )
}

/**
 * Large brushed gold shutter button for WATCH (PRD Section 6 & 8D.3).
 */
@Composable
fun GoldWatchShutterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(size)
            .minimumInteractiveComponentSize()
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFE3C884), BrassGold, BrassGoldDark)
                )
            )
            .border(3.dp, Color(0xFF1A1916), CircleShape)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .testTag("shutter_button")
    )
}

/**
 * Small yellow/gold circular CAMERAS button matching LF, WATCH, 503CW, 135 TC screenshots.
 */
@Composable
fun YellowCamerasButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = AccentAmber,
        border = BorderStroke(2.dp, Color(0xFF23221F)),
        shadowElevation = 4.dp,
        modifier = modifier
            .size(50.dp)
            .minimumInteractiveComponentSize()
            .testTag("camera_body_cameras_btn")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CameraAlt,
                contentDescription = stringResource(R.string.cd_camera_library),
                tint = InkBlack,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "CAMERAS",
                fontSize = 6.5.sp,
                fontWeight = FontWeight.Bold,
                color = InkBlack
            )
        }
    }
}

/**
 * Tactile dark metallic physical button or toggle pill on camera body.
 */
@Composable
fun CameraPhysicalButton(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = ShutterRed
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shape = RoundedCornerShape(8.dp),
        color = if (active) activeColor else Color(0xFF262624),
        border = BorderStroke(1.2.dp, if (active) Color.White.copy(0.45f) else Color(0xFF474742)),
        shadowElevation = 3.dp,
        modifier = modifier.minimumInteractiveComponentSize()
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/**
 * Monochrome segmented green-gray LCD readout (minilux / 135 TC).
 */
@Composable
fun MonochromeLcdPanel(
    topLine: String,
    bottomLine: String,
    showFlashIcon: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = LcdGreenBg,
        border = BorderStroke(1.5.dp, Color(0xFF3A3E36)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = topLine,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = LcdDarkText,
                    fontWeight = FontWeight.Bold
                )
                if (showFlashIcon) {
                    Icon(
                        imageVector = Icons.Filled.FlashOn,
                        contentDescription = null,
                        tint = LcdDarkText,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
            Text(
                text = bottomLine,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 13.sp,
                color = LcdDarkText,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Interactive rotating Exposure Compensation dial (-2.0 .. +2.0).
 */
@Composable
fun RotaryEvDial(
    evStep: Float,
    onCycleEv: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCycleEv()
            }
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(Color(0xFF3A3A36), Color(0xFF191918)))
                )
                .border(2.dp, BrushedSilverDark, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            val evSign = if (evStep > 0f) "+" else ""
            Text(
                text = "${evSign}${String.format("%.1f", evStep)}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = Color.White
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "EV",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            color = Color(0xFFB5B3AC)
        )
    }
}

/**
 * Live ticking 330-component skeleton watch face with rotating gears & sweeping red second hand (PRD 8D.3).
 */
@Composable
fun LiveWatchDial(
    modifier: Modifier = Modifier,
    livePreviewContent: (@Composable () -> Unit)? = null
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(40L) // smooth sweeping second hand
        }
    }
    val infinite = rememberInfiniteTransition(label = "watch_gears")
    val gearAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Restart),
        label = "gear_rot"
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // Live fisheye preview inside the watch crystal!
        livePreviewContent?.invoke()

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension / 2f
            val innerR = outerR * 0.78f

            // Outer black octagonal/circular watch bezel
            drawCircle(
                color = Color(0xFF1B1B19).copy(alpha = 0.92f),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = outerR * 0.24f)
            )
            drawCircle(
                color = Color(0xFF42423D),
                radius = outerR * 0.89f,
                center = Offset(cx, cy),
                style = Stroke(width = 2.5f)
            )

            // Bezel screws
            for (deg in listOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f)) {
                val rad = Math.toRadians(deg.toDouble())
                val sx = cx + cos(rad).toFloat() * outerR * 0.90f
                val sy = cy + sin(rad).toFloat() * outerR * 0.90f
                drawCircle(BrushedSilverDark, radius = outerR * 0.045f, center = Offset(sx, sy))
            }

            // Skeleton movement gear rings (translucent so live fisheye lens remains visible!)
            rotate(gearAngle, pivot = Offset(cx - innerR * 0.25f, cy)) {
                drawCircle(
                    color = BrassGold.copy(alpha = 0.45f),
                    radius = innerR * 0.28f,
                    center = Offset(cx - innerR * 0.25f, cy),
                    style = Stroke(width = 3f)
                )
            }
            // Right subdial
            drawCircle(
                color = BrassGold.copy(alpha = 0.72f),
                radius = innerR * 0.25f,
                center = Offset(cx + innerR * 0.42f, cy),
                style = Stroke(width = 3.5f)
            )

            // Hour markers & classic 12 / 10 / 8 / 6 numerals
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.WHITE
                textSize = innerR * 0.22f
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            val numerals = mapOf(270f to "12", 210f to "10", 150f to "8", 90f to "6")
            numerals.forEach { (deg, label) ->
                val rad = Math.toRadians(deg.toDouble())
                val tx = cx + cos(rad).toFloat() * innerR * 0.76f
                val ty = cy + sin(rad).toFloat() * innerR * 0.76f + innerR * 0.08f
                drawContext.canvas.nativeCanvas.drawText(label, tx, ty, paint)
            }

            // Watch hands driven by real clock time!
            val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
            val min = cal.get(Calendar.MINUTE) + sec / 60f
            val hr = (cal.get(Calendar.HOUR) % 12) + min / 60f

            val hrAngle = Math.toRadians((hr * 30f - 90f).toDouble())
            val minAngle = Math.toRadians((min * 6f - 90f).toDouble())
            val secAngle = Math.toRadians((sec * 6f - 90f).toDouble())

            // Hour hand (gold)
            drawLine(
                color = BrassGold,
                start = Offset(cx, cy),
                end = Offset(
                    cx + cos(hrAngle).toFloat() * innerR * 0.50f,
                    cy + sin(hrAngle).toFloat() * innerR * 0.50f
                ),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )
            // Minute hand (gold)
            drawLine(
                color = Color(0xFFE7CE8F),
                start = Offset(cx, cy),
                end = Offset(
                    cx + cos(minAngle).toFloat() * innerR * 0.72f,
                    cy + sin(minAngle).toFloat() * innerR * 0.72f
                ),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
            // Sweeping red second hand
            drawLine(
                color = ShutterRed,
                start = Offset(cx - cos(secAngle).toFloat() * innerR * 0.16f, cy - sin(secAngle).toFloat() * innerR * 0.16f),
                end = Offset(
                    cx + cos(secAngle).toFloat() * innerR * 0.84f,
                    cy + sin(secAngle).toFloat() * innerR * 0.84f
                ),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )
            drawCircle(BrassGold, radius = 6f, center = Offset(cx, cy))
        }
    }
}

/**
 * Interactive draggable mechanical pull-ring for 1234 Supersampler (PRD Section 6 & 8C.3).
 * Drag down to tension cord, release slowly to shoot 4 frames sequentially as ring retracts!
 */
@Composable
fun SupersamplerPullRing(
    isBusy: Boolean,
    onFrameStepTrigger: (Int) -> Unit,
    onCompletedStrip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val dragY = remember { Animatable(0f) }
    val haptics = LocalHapticFeedback.current
    val maxPullPx = 150f

    Box(
        modifier = modifier
            .width(96.dp)
            .height(210.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        // Cord track
        Canvas(
            modifier = Modifier
                .width(12.dp)
                .height(175.dp)
                .align(Alignment.TopCenter)
        ) {
            drawLine(
                color = Color(0xFF152A4C),
                start = Offset(size.width / 2f, 10f),
                end = Offset(size.width / 2f, 24f + dragY.value),
                strokeWidth = 5f,
                cap = StrokeCap.Round
            )
        }

        // Physical metallic pull ring
        Box(
            modifier = Modifier
                .offset { IntOffset(0, (16f + dragY.value).roundToInt()) }
                .size(64.dp)
                .minimumInteractiveComponentSize()
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.Transparent)
                .border(7.dp, BrushedSilverLight, CircleShape)
                .border(2.dp, BrushedSilverDark, CircleShape)
                .pointerInput(isBusy) {
                    if (isBusy) return@pointerInput
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, dragAmount ->
                            scope.launch {
                                val next = (dragY.value + dragAmount).coerceIn(0f, maxPullPx)
                                dragY.snapTo(next)
                            }
                        },
                        onDragEnd = {
                            val pulled = dragY.value
                            scope.launch {
                                if (pulled >= 55f) {
                                    // Retract slowly & trigger 4 sequential frames as it passes thresholds!
                                    for (frameIdx in 0 until 4) {
                                        val targetY = maxPullPx * (1f - (frameIdx + 1) / 4f)
                                        dragY.animateTo(targetY, tween(210))
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onFrameStepTrigger(frameIdx)
                                    }
                                    onCompletedStrip()
                                } else {
                                    dragY.animateTo(0f, spring())
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragY.animateTo(0f, spring()) }
                        }
                    )
                }
                .testTag("supersampler_pull_ring"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "PULL",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
