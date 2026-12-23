package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.film.FilmRollCatalog
import com.example.model.AspectRatioOption
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.ui.theme.BrassGold
import com.example.ui.theme.BrassGoldDark
import com.example.ui.theme.BrushedSilver
import com.example.ui.theme.BrushedSilverDark
import com.example.ui.theme.BrushedSilverLight
import com.example.ui.theme.ChampagneSilver
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LeatherBlack
import com.example.ui.theme.ShutterRed
import java.util.Locale
import kotlin.math.abs

@Composable
fun GunmetalKeycapButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    activeTopAccentColor: Color = Color(0xFFD32F2F),
    content: @Composable RowScope.() -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "keycap_scale"
    )
    val keycapShape = RoundedCornerShape(6.dp)
    val fillBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF2E2E32), Color(0xFF18181A)))
    }
    val bevelBorderBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF626268), Color(0xFF0F0F10)))
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .minimumInteractiveComponentSize()
            .clip(keycapShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(keycapShape)
                .background(fillBrush)
                .border(1.dp, bevelBorderBrush, keycapShape)
                .drawBehind {
                    if (isActive) {
                        drawLine(
                            color = activeTopAccentColor,
                            start = Offset(4.dp.toPx(), 1.2.dp.toPx()),
                            end = Offset(size.width - 4.dp.toPx(), 1.2.dp.toPx()),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

private fun DrawScope.drawGunmetalScrew(center: Offset, radiusPx: Float) {
    drawCircle(
        color = Color(0xFF0C0C0E),
        radius = radiusPx + 1.2f,
        center = center
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF7B7B82), Color(0xFF3E3E43), Color(0xFF1B1B1E)),
            center = Offset(center.x - radiusPx * 0.28f, center.y - radiusPx * 0.28f),
            radius = radiusPx * 1.4f
        ),
        radius = radiusPx,
        center = center
    )
    val slotOffset = radiusPx * 0.58f
    drawLine(
        color = Color(0xFF121214),
        start = Offset(center.x - slotOffset, center.y - slotOffset),
        end = Offset(center.x + slotOffset, center.y + slotOffset),
        strokeWidth = (radiusPx * 0.34f).coerceAtLeast(1.4f)
    )
}

@Composable
fun Wide17Body(
    spec: CameraSpec,
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val wide17Rolls = remember { FilmRollCatalog.rollsForCamera("wide-17") }
    val activeRoll = remember(controls.filmRollId, wide17Rolls) {
        wide17Rolls.firstOrNull { it.id == controls.filmRollId } ?: wide17Rolls.first()
    }
    val selectedRatio = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
    val ratioLabel = when (selectedRatio) {
        AspectRatioOption.RATIO_1_2 -> "Half"
        else -> selectedRatio.label
    }
    val animatedAspectRatio by animateFloatAsState(
        targetValue = selectedRatio.ratio,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "wide17_viewfinder_aspect"
    )
    var rollMenuExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Full-bleed skeuomorphic camera body asset (contains leather, dual red stripes, and Wide 17 header plate)
        Image(
            painter = painterResource(id = R.drawable.bg_wide17_body),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )

        val headerTop = maxHeight * 0.040f
        val headerHeight = maxHeight * 0.104f
        val headerRightInset = maxWidth * 0.095f
        val bodyContentTop = maxHeight * 0.144f

        // Top-right gunmetal keycap row aligned cleanly with the Wide 17 header plate
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = headerTop, end = headerRightInset)
                .height(headerHeight),
            contentAlignment = Alignment.CenterEnd
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Film Roll Dropdown Select
                Box {
                    GunmetalKeycapButton(
                        onClick = { rollMenuExpanded = true },
                        modifier = Modifier.testTag("wide17_film_dropdown_btn")
                    ) {
                        Text(
                            text = activeRoll.shortLabel,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFEAEAEA),
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = "Select film roll",
                            tint = Color(0xFFD0D0D5),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = rollMenuExpanded,
                        onDismissRequest = { rollMenuExpanded = false },
                        containerColor = Color(0xFF1E1E20),
                        modifier = Modifier
                            .border(1.dp, Color(0xFF424248), RoundedCornerShape(8.dp))
                            .testTag("wide17_film_dropdown_menu")
                    ) {
                        wide17Rolls.forEach { roll ->
                            val isSelected = roll.id == activeRoll.id
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = roll.name,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = Color.White
                                        )
                                        Text(
                                            text = roll.shortLabel,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = Color(0xFF9E9EA6)
                                        )
                                    }
                                },
                                trailingIcon = {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Active film roll",
                                            tint = Color(0xFFD32F2F),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    rollMenuExpanded = false
                                    onUpdateControls { it.copy(filmRollId = roll.id) }
                                },
                                modifier = Modifier.testTag("wide17_roll_${roll.id}")
                            )
                        }
                    }
                }

                // 2. MX Multi-Exposure button with glowing red active accent
                GunmetalKeycapButton(
                    onClick = { onUpdateControls { it.copy(mxDoubleExposure = !it.mxDoubleExposure) } },
                    isActive = controls.mxDoubleExposure,
                    activeTopAccentColor = Color(0xFFD32F2F),
                    modifier = Modifier.testTag("wide17_mx_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (controls.mxDoubleExposure) Color(0xFFD32F2F) else Color(0xFF4A4A50)
                                )
                        )
                        Text(
                            text = "MX",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (controls.mxDoubleExposure) Color.White else Color(0xFFDCDCE0),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // 3. Frame Size / Aspect Ratio button (3:2 / 1:1 / Half)
                GunmetalKeycapButton(
                    onClick = {
                        onUpdateControls {
                            it.copy(selectedRatioIndex = (it.selectedRatioIndex + 1) % spec.ratios.size)
                        }
                    },
                    modifier = Modifier.testTag("wide17_format_btn")
                ) {
                    Text(
                        text = ratioLabel,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEAEAEA),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Main body below gunmetal header plate: Dynamic Viewfinder + Bottom Control Deck
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = bodyContentTop),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Dynamic Center Viewfinder with Canvas Gunmetal Bezel + 4 Corner Screws
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                val bezelFrameWidth = 14.dp
                val availW = (maxWidth - bezelFrameWidth * 2).coerceAtLeast(80.dp)
                val availH = (maxHeight - bezelFrameWidth * 2).coerceAtLeast(80.dp)
                val (innerW, innerH) = if (availW / availH > animatedAspectRatio) {
                    (availH * animatedAspectRatio) to availH
                } else {
                    availW to (availW / animatedAspectRatio)
                }

                Box(
                    modifier = Modifier
                        .size(width = innerW + bezelFrameWidth * 2, height = innerH + bezelFrameWidth * 2)
                        .drawBehind {
                            val outerCorner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                            val innerCorner = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                            val framePx = bezelFrameWidth.toPx()

                            // Soft shadow beneath bezel
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.55f),
                                topLeft = Offset(0f, 3.dp.toPx()),
                                size = size,
                                cornerRadius = outerCorner
                            )

                            // Brushed gunmetal metal housing
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF4B4B52),
                                        Color(0xFF28282D),
                                        Color(0xFF19191C),
                                        Color(0xFF39393F)
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height)
                                ),
                                cornerRadius = outerCorner
                            )

                            // Outer beveled metal highlight stroke
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    listOf(Color(0xFF707078), Color(0xFF0E0E10))
                                ),
                                cornerRadius = outerCorner,
                                style = Stroke(width = 1.4.dp.toPx())
                            )

                            // Recessed inner bevel / shadow rim around aperture
                            val innerOrigin = Offset(framePx - 2.dp.toPx(), framePx - 2.dp.toPx())
                            val innerSize = Size(
                                (size.width - (framePx - 2.dp.toPx()) * 2f).coerceAtLeast(0f),
                                (size.height - (framePx - 2.dp.toPx()) * 2f).coerceAtLeast(0f)
                            )
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    listOf(Color(0xFF09090B), Color(0xFF3A3A40))
                                ),
                                topLeft = innerOrigin,
                                size = innerSize,
                                cornerRadius = innerCorner,
                                style = Stroke(width = 2.5.dp.toPx())
                            )

                            // 4 corner slotted gunmetal screws
                            val screwInset = 7.5.dp.toPx()
                            val screwRadius = 3.2.dp.toPx()
                            drawGunmetalScrew(Offset(screwInset, screwInset), screwRadius)
                            drawGunmetalScrew(Offset(size.width - screwInset, screwInset), screwRadius)
                            drawGunmetalScrew(Offset(screwInset, size.height - screwInset), screwRadius)
                            drawGunmetalScrew(Offset(size.width - screwInset, size.height - screwInset), screwRadius)
                        }
                        .padding(bezelFrameWidth),
                    contentAlignment = Alignment.Center
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }
            }

            // Bottom Control Deck (Flash left, Pill indicator center, Shutter right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Flash button (56.dp) with active ring indicator
                val flashInteraction = remember { MutableInteractionSource() }
                val flashPressed by flashInteraction.collectIsPressedAsState()
                val flashScale by animateFloatAsState(
                    targetValue = if (flashPressed) 0.93f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessHigh),
                    label = "wide17_flash_scale"
                )
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer {
                            scaleX = flashScale
                            scaleY = flashScale
                        }
                        .drawBehind {
                            if (controls.flashEnabled) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0x66FFB300), Color.Transparent),
                                        center = center,
                                        radius = size.minDimension * 0.68f
                                    ),
                                    radius = size.minDimension * 0.68f
                                )
                            }
                        }
                        .clip(CircleShape)
                        .then(
                            if (controls.flashEnabled) {
                                Modifier.border(2.dp, Color(0xFFFFB300), CircleShape)
                            } else Modifier
                        )
                        .clickable(
                            interactionSource = flashInteraction,
                            indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                            role = Role.Button,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateControls { it.copy(flashEnabled = !it.flashEnabled) }
                            }
                        )
                        .testTag("wide17_flash_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.btn_wide17_flash),
                        contentDescription = if (controls.flashEnabled) "Flash On" else "Flash Off",
                        contentScale = ContentScale.Fit,
                        colorFilter = if (controls.flashEnabled) {
                            ColorFilter.tint(Color(0x28FFB300), BlendMode.SrcAtop)
                        } else null,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (controls.flashEnabled) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(7.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFFC107))
                                .border(1.dp, Color(0xFF1A1A1C), CircleShape)
                        )
                    }
                }

                // Dynamic Pill Indicator (bg_wide17_pill + active film roll & format)
                Box(
                    modifier = Modifier
                        .width(172.dp)
                        .height(58.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.bg_wide17_pill),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = "${activeRoll.shortLabel} • $ratioLabel",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFEAEAEA),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }

                // Tactile Red Shutter Button (76.dp)
                val shutterInteraction = remember { MutableInteractionSource() }
                val shutterPressed by shutterInteraction.collectIsPressedAsState()
                val shutterScale by animateFloatAsState(
                    targetValue = if (shutterPressed) 0.93f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessHigh),
                    label = "wide17_shutter_scale"
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .graphicsLayer {
                            scaleX = shutterScale
                            scaleY = shutterScale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = shutterInteraction,
                            indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                            role = Role.Button,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onShutter()
                            }
                        )
                        .testTag("shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.btn_wide17_shutter),
                        contentDescription = "Shutter",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
fun M7KeycapButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isAmberActive: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "m7_keycap_scale"
    )
    val keycapShape = RoundedCornerShape(8.dp)
    val fillBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF2E2E32), Color(0xFF1A1A1C)))
    }
    val bevelBorderBrush = remember(isAmberActive) {
        if (isAmberActive) {
            Brush.verticalGradient(listOf(Color(0xFFB89254), Color(0xFF2A2112)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFF5C5C62), Color(0xFF0E0E10)))
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .minimumInteractiveComponentSize()
            .clip(keycapShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(keycapShape)
                .background(fillBrush)
                .border(1.dp, bevelBorderBrush, keycapShape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

@Composable
fun M7Body(
    spec: CameraSpec,
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val isLandscape = controls.selectedRatioIndex == 1
    val targetAspectRatio = if (isLandscape) 7f / 6f else 6f / 7f
    val animatedAspectRatio by animateFloatAsState(
        targetValue = targetAspectRatio,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "m7_viewfinder_aspect"
    )

    val evSteps = remember { listOf(-2.0f, -1.0f, -0.7f, 0.0f, 0.7f, 1.0f, 2.0f) }
    val animatedEvAngle by animateFloatAsState(
        targetValue = controls.evStep * 45f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "m7_ev_dial_angle"
    )
    val evSign = if (controls.evStep > 0.05f) "+" else ""
    val evText = "${evSign}${String.format(Locale.US, "%.1f", controls.evStep)}"

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Full-bleed Mamiya 7 II champagne titanium & black vulcanite leather body
        Image(
            painter = painterResource(id = R.drawable.bg_m7_body),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )

        val topPlateHeight = maxHeight * 0.128f
        val bottomPlateHeight = maxHeight * 0.132f
        val plateHorizontalInset = maxWidth * 0.058f

        // 2. Top-right Rotating EV Dial aligned cleanly inside upper titanium plate
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topPlateHeight)
                .padding(end = plateHorizontalInset),
            contentAlignment = Alignment.CenterEnd
        ) {
            val evInteraction = remember { MutableInteractionSource() }
            val evPressed by evInteraction.collectIsPressedAsState()
            val evScale by animateFloatAsState(
                targetValue = if (evPressed) 0.94f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessHigh),
                label = "m7_ev_press_scale"
            )
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        scaleX = evScale
                        scaleY = evScale
                    }
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = evInteraction,
                        indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                        role = Role.Button,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val curIdx = evSteps.indexOfFirst { abs(it - controls.evStep) < 0.05f }
                                .takeIf { it >= 0 } ?: 3
                            val nextEv = evSteps[(curIdx + 1) % evSteps.size]
                            onUpdateControls { it.copy(evStep = nextEv) }
                        }
                    )
                    .testTag("m7_ev_dial_btn"),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.btn_m7_ev_dial),
                    contentDescription = "EV compensation dial $evText",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.28f
                            scaleY = 1.28f
                            rotationZ = animatedEvAngle
                        }
                )
                Text(
                    text = evText,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF0F0EC),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Middle Vulcanite Leather Area: Dynamic 6:7 / 7:6 Viewfinder + Dual Optical Keycaps
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topPlateHeight, bottom = bottomPlateHeight),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 3. Dynamic Center Viewfinder (6:7 Portrait / 7:6 Landscape) with chamfered gunmetal + champagne bezel
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                val bezelWall = 13.dp
                val availW = (maxWidth - bezelWall * 2).coerceAtLeast(80.dp)
                val availH = (maxHeight - bezelWall * 2).coerceAtLeast(80.dp)
                val (innerW, innerH) = if (availW / availH > animatedAspectRatio) {
                    (availH * animatedAspectRatio) to availH
                } else {
                    availW to (availW / animatedAspectRatio)
                }

                Box(
                    modifier = Modifier
                        .size(width = innerW + bezelWall * 2, height = innerH + bezelWall * 2)
                        .drawBehind {
                            val outerCorner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                            val trimCorner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                            val innerCorner = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                            val wallPx = bezelWall.toPx()

                            // Grounded shadow beneath metal bezel
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.58f),
                                topLeft = Offset(0f, 3.dp.toPx()),
                                size = size,
                                cornerRadius = outerCorner
                            )

                            // Chamfered dark gunmetal housing
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF47474D),
                                        Color(0xFF232327),
                                        Color(0xFF151518),
                                        Color(0xFF34343A)
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height)
                                ),
                                cornerRadius = outerCorner
                            )

                            // Thin champagne titanium trim ring (#C9BFAC)
                            val trimInset = 2.5.dp.toPx()
                            drawRoundRect(
                                color = Color(0xFFC9BFAC),
                                topLeft = Offset(trimInset, trimInset),
                                size = Size(
                                    (size.width - trimInset * 2f).coerceAtLeast(0f),
                                    (size.height - trimInset * 2f).coerceAtLeast(0f)
                                ),
                                cornerRadius = trimCorner,
                                style = Stroke(width = 1.4.dp.toPx())
                            )

                            // Recessed inner bevel shadow around preview aperture
                            val innerOrigin = Offset(wallPx - 2.dp.toPx(), wallPx - 2.dp.toPx())
                            val innerSize = Size(
                                (size.width - (wallPx - 2.dp.toPx()) * 2f).coerceAtLeast(0f),
                                (size.height - (wallPx - 2.dp.toPx()) * 2f).coerceAtLeast(0f)
                            )
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    listOf(Color(0xFF070709), Color(0xFF36363B))
                                ),
                                topLeft = innerOrigin,
                                size = innerSize,
                                cornerRadius = innerCorner,
                                style = Stroke(width = 2.2.dp.toPx())
                            )
                        }
                        .padding(bezelWall),
                    contentAlignment = Alignment.Center
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }
            }

            // 4. Two Control Buttons below viewfinder (Portrait/Landscape + Swirly Bokeh)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                M7KeycapButton(
                    onClick = {
                        onUpdateControls {
                            val nextIdx = if (it.selectedRatioIndex == 0) 1 else 0
                            it.copy(selectedRatioIndex = nextIdx)
                        }
                    },
                    modifier = Modifier.testTag("m7_orientation_btn")
                ) {
                    Text(
                        text = if (isLandscape) "LANDSCAPE 7:6" else "PORTRAIT 6:7",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFECEAE4),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                M7KeycapButton(
                    onClick = {
                        onUpdateControls { it.copy(swirlyBokehEnabled = !it.swirlyBokehEnabled) }
                    },
                    isAmberActive = controls.swirlyBokehEnabled,
                    modifier = Modifier.testTag("m7_swirly_btn")
                ) {
                    if (controls.swirlyBokehEnabled) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE6B86A))
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = if (controls.swirlyBokehEnabled) "SWIRLY ON" else "SWIRLY OFF",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (controls.swirlyBokehEnabled) Color(0xFFF3D79B) else Color(0xFFD8D6D0),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 5. Bottom Control Deck aligned with lower champagne titanium plate
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(bottomPlateHeight)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            // Left: Knurled WIND button with dynamic count overlay
            val windInteraction = remember { MutableInteractionSource() }
            val windPressed by windInteraction.collectIsPressedAsState()
            val windScale by animateFloatAsState(
                targetValue = if (windPressed) 0.95f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessHigh),
                label = "m7_wind_scale"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .graphicsLayer {
                        scaleX = windScale
                        scaleY = windScale
                    }
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        interactionSource = windInteraction,
                        indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                        role = Role.Button,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateControls { it.copy(filmAdvanceCount = it.filmAdvanceCount + 1) }
                        }
                    )
                    .testTag("m7_wind_btn"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .height(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.btn_m7_wind),
                        contentDescription = "Wind film frame ${controls.filmAdvanceCount}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.32f
                                scaleY = 1.32f
                            }
                    )
                    Text(
                        text = "WIND (${controls.filmAdvanceCount})",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEAE6DC),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Center area intentionally left open so "6×7 • VISION3 500T" on bg_m7_body stays crisp & visible

            // Right: Tactile Red Shutter Button (72.dp)
            val shutterInteraction = remember { MutableInteractionSource() }
            val shutterPressed by shutterInteraction.collectIsPressedAsState()
            val shutterScale by animateFloatAsState(
                targetValue = if (shutterPressed) 0.93f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessHigh),
                label = "m7_shutter_scale"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(72.dp)
                    .graphicsLayer {
                        scaleX = shutterScale
                        scaleY = shutterScale
                    }
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = shutterInteraction,
                        indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                        role = Role.Button,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onShutter()
                        }
                    )
                    .testTag("shutter_button"),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.btn_m7_shutter),
                    contentDescription = "Shutter",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
fun Camera67Body(
    spec: CameraSpec,
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit,
    minZoomRatio: Float = 1.0f,
    maxZoomRatio: Float = 5.0f,
    minEv: Float = -2.0f,
    maxEv: Float = 2.0f,
    evStepSize: Float = 0.3f
) {
    val haptics = LocalHapticFeedback.current
    val safeMinZoom = minZoomRatio.coerceAtLeast(0.5f)
    val safeMaxZoom = maxZoomRatio.coerceAtLeast(safeMinZoom + 0.5f)
    val safeMinEv = minEv.coerceIn(-2.0f, 0.0f)
    val safeMaxEv = maxEv.coerceIn(0.0f, 2.0f)
    val safeEvStep = evStepSize.coerceIn(0.25f, 0.5f)

    val zoomPresets = remember(safeMinZoom, safeMaxZoom) {
        buildList {
            if (safeMinZoom < 0.9f) add(0.6f)
            add(1.0f)
            if (safeMaxZoom >= 1.95f) add(2.0f)
            if (safeMaxZoom >= 2.95f) add(3.0f)
        }
    }
    val activeZoomClamped = controls.zoomFactor.coerceIn(safeMinZoom, safeMaxZoom)
    val animatedZoomReadout by animateFloatAsState(
        targetValue = activeZoomClamped,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "cam67_zoom_readout"
    )
    val evDisplayVal = if (abs(controls.evStep) < 0.05f) 0f else controls.evStep.coerceIn(safeMinEv, safeMaxEv)
    val evText = String.format(Locale.US, "%+.1f EV", evDisplayVal)
    val zoomText = if (abs(animatedZoomReadout - animatedZoomReadout.toInt().toFloat()) < 0.05f) {
        "${animatedZoomReadout.toInt()}x"
    } else {
        String.format(Locale.US, "%.1fx", animatedZoomReadout)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(Color(0xFF181817), Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: Camera 67 identity + PORTRAIT / 4-IN-1 gunmetal keycaps
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = spec.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color(0xFFF2F0EA)
                    )
                    Text(
                        text = "6×7 MEDIUM FORMAT • PORTRA 400",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = Color(0xFF9E9C94)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    M7KeycapButton(
                        onClick = { onUpdateControls { it.copy(portraitMode = !it.portraitMode) } },
                        isAmberActive = controls.portraitMode,
                        modifier = Modifier.testTag("cam67_portrait_btn")
                    ) {
                        if (controls.portraitMode) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE6B86A))
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            text = if (controls.portraitMode) "PRT ON" else "PORTRAIT",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (controls.portraitMode) Color(0xFFF3D79B) else Color(0xFFD8D6D0),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    M7KeycapButton(
                        onClick = { onUpdateControls { it.copy(quadStitchMode = !it.quadStitchMode) } },
                        isAmberActive = controls.quadStitchMode,
                        modifier = Modifier.testTag("cam67_quad_btn")
                    ) {
                        if (controls.quadStitchMode) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE6B86A))
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            text = if (controls.quadStitchMode) "4-IN-1 ON" else "4-IN-1",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (controls.quadStitchMode) Color(0xFFF3D79B) else Color(0xFFD8D6D0),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Center 6×7 viewfinder housing (clean generous frame)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF10100F))
                    .border(3.dp, Color(0xFF42423E), RoundedCornerShape(20.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }

            // Compact tactile keycap control deck matching 120 M7 gunmetal + amber language
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Row 1: FRAME ON/OFF + EV Stepper (- / 0.0 EV / +)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    M7KeycapButton(
                        onClick = { onUpdateControls { it.copy(isFrameEnabled = !it.isFrameEnabled) } },
                        isAmberActive = controls.isFrameEnabled,
                        modifier = Modifier.testTag("cam67_frame_toggle_btn")
                    ) {
                        if (controls.isFrameEnabled) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE6B86A))
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = if (controls.isFrameEnabled) "FRAME ON" else "FRAME OFF",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (controls.isFrameEnabled) Color(0xFFF3D79B) else Color(0xFFD8D6D0),
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // EV Stepper: [ - ]  [ +0.0 EV ]  [ + ]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        M7KeycapButton(
                            onClick = {
                                val next = ((evDisplayVal - safeEvStep) * 10f).toInt() / 10f
                                val clamped = next.coerceIn(safeMinEv, safeMaxEv)
                                onUpdateControls { it.copy(evStep = if (abs(clamped) < 0.05f) 0f else clamped) }
                            },
                            modifier = Modifier.testTag("cam67_ev_minus_btn")
                        ) {
                            Text(
                                text = "−",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFECEAE4),
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF1A1A1C))
                                .border(
                                    1.dp,
                                    if (evDisplayVal != 0f) Color(0xFFB89254) else Color(0xFF3E3E42),
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateControls { it.copy(evStep = 0f) }
                                }
                                .padding(horizontal = 8.dp, vertical = 9.dp)
                                .testTag("cam67_ev_reset_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = evText,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (evDisplayVal != 0f) Color(0xFFF3D79B) else Color(0xFFD8D6D0),
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        M7KeycapButton(
                            onClick = {
                                val next = ((evDisplayVal + safeEvStep) * 10f).toInt() / 10f
                                val clamped = next.coerceIn(safeMinEv, safeMaxEv)
                                onUpdateControls { it.copy(evStep = if (abs(clamped) < 0.05f) 0f else clamped) }
                            },
                            modifier = Modifier.testTag("cam67_ev_plus_btn")
                        ) {
                            Text(
                                text = "+",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFECEAE4),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Row 2: Zoom Presets (0.6x if supported, 1x, 2x, 3x adapted to hardware zoom range)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LENS",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = Color(0xFF9E9C94),
                        modifier = Modifier.padding(end = 2.dp)
                    )
                    zoomPresets.forEach { preset ->
                        val isActive = abs(activeZoomClamped - preset) < 0.14f
                        val label = if (preset < 1f) {
                            String.format(Locale.US, "%.1fx", preset)
                        } else {
                            "${preset.toInt()}x"
                        }
                        M7KeycapButton(
                            onClick = {
                                val target = preset.coerceIn(safeMinZoom, safeMaxZoom)
                                onUpdateControls { it.copy(zoomFactor = target) }
                            },
                            isAmberActive = isActive,
                            modifier = Modifier.testTag("cam67_zoom_preset_$label")
                        ) {
                            if (isActive) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFE6B86A))
                                )
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(
                                text = label,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isActive) Color(0xFFF3D79B) else Color(0xFFD8D6D0),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Bottom shutter row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (controls.quadStitchMode) "4 EXPOSURES → 1 FRAME" else "SINGLE 6×7 FRAME",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = Color(0xFFA8A69E)
                    )
                    Text(
                        text = "$zoomText • ${if (controls.isFrameEnabled) "SCAN FRAME" else "FULL BLEED"}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = Color(0xFF8C8A82)
                    )
                }
                RedCameraShutterButton(onClick = onShutter)
            }
        }
    }
}

@Composable
fun Hasselblad503CWBody(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onOpenLibrary: () -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(LeatherBlack, Modifier.fillMaxSize())

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: NOMO 503CW plaque + silver folding waist-level hood bar (PRD 8A.4)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color(0xFF20201E),
                    border = BorderStroke(1.dp, Color(0xFF55544E))
                ) {
                    Text(
                        text = "N O M O   5 0 3 C W",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = BrushedSilverLight,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                // Silver hinge bar (tapping opens/closes waist-level finder)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.verticalGradient(listOf(BrushedSilverLight, BrushedSilver, BrushedSilverDark))
                        )
                        .clickable { onUpdateControls { it.copy(waistFinderOpen = !it.waistFinderOpen) } }
                )
            }

            // Square Waist-level Finder (idle shows Peter Adams quote, open shows live preview)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0A0A09))
                    .border(4.dp, Color(0xFF2B2B28), RoundedCornerShape(10.dp))
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }

            // Bottom control deck matching 503CW screenshot:
            // LENS dial (left) + Silver shutter (center) + Exposure dial (right)
            // Bottom row: Gold CAMERAS (left) + Black shutter/release (right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Brush.radialGradient(listOf(Color(0xFF3E3E3A), Color(0xFF141413))))
                            .border(2.dp, BrushedSilverDark, CircleShape)
                            .clickable { onUpdateControls { it.copy(portraitMode = !it.portraitMode) } }
                            .testTag("503cw_lens_dial"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (controls.portraitMode) "PRT" else "STD",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = Color.White
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text("LENS", fontFamily = JetBrainsMonoFamily, fontSize = 9.sp, color = BrushedSilver)
                }

                // Center silver shutter release
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(BrushedSilverLight, BrushedSilverDark)))
                        .border(4.dp, Color(0xFF232320), CircleShape)
                        .clickable {
                            if (!controls.waistFinderOpen) {
                                onUpdateControls { it.copy(waistFinderOpen = true) }
                            } else {
                                onShutter()
                            }
                        }
                        .testTag("shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF151514))
                    )
                }

                RotaryEvDial(
                    evStep = controls.evStep,
                    onCycleEv = {
                        val steps = listOf(-1f, 0f, 1f)
                        val next = steps[(steps.indexOfFirst { it == controls.evStep }.takeIf { it >= 0 } ?: 1).plus(1) % steps.size]
                        onUpdateControls { it.copy(evStep = next) }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                YellowCamerasButton(onClick = onOpenLibrary)
                CameraPhysicalButton(
                    label = if (controls.waistFinderOpen) "CLOSE FINDER" else "OPEN FINDER",
                    active = controls.waistFinderOpen,
                    activeColor = Color(0xFF3A3A36),
                    onClick = { onUpdateControls { it.copy(waistFinderOpen = !it.waistFinderOpen) } }
                )
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color(0xFF151514))
                        .border(2.dp, BrushedSilverDark, CircleShape)
                        .clickable {
                            if (!controls.waistFinderOpen) {
                                onUpdateControls { it.copy(waistFinderOpen = true) }
                            } else {
                                onShutter()
                            }
                        }
                )
            }
        }
    }
}

@Composable
fun HappinessBody(
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF7B7B76), Color(0xFF474744), Color(0xFF2B2B29)))
            )
    ) {
        // Art Deco vertical chrome ribs (PRD 8A.5)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 18.dp.toPx()
            var x = 24.dp.toPx()
            while (x < size.width - 24.dp.toPx()) {
                drawLine(Color.White.copy(alpha = 0.08f), Offset(x, 20f), Offset(x, size.height - 20f), 2f)
                x += step
            }
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "HAPPINESS TYPE 1 • 1956",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                color = BrushedSilverLight,
                letterSpacing = 2.sp
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1A1A18))
                    .border(3.dp, BrushedSilverLight, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }
            RedCameraShutterButton(onClick = onShutter)
        }
    }
}

@Composable
fun LargeFormatWetPlateBody(
    onOpenLibrary: () -> Unit,
    onOpenGallery: () -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(Color(0xFF141413), Modifier.fillMaxSize())
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top mechanical focus knob matching LF screenshot
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFF4A4A46), Color(0xFF161615))))
                    .border(2.dp, Color(0xFF66655E), CircleShape)
            )

            // Ground Glass Frame + Bottom Millimeter Ruler (PRD 8A.7)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1D1D1B))
                    .border(3.dp, Color(0xFF33332E), RoundedCornerShape(6.dp))
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    viewfinder(Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(6.dp))
                // Engraved white ground glass ruler: 5 4 3 2 1 0 1 2 3 4 5
                Canvas(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    val ticks = 40
                    for (i in 0..ticks) {
                        val x = size.width * (i / ticks.toFloat())
                        val major = i % 4 == 0
                        drawLine(
                            color = Color(0xFFBDBBB2),
                            start = Offset(x, 0f),
                            end = Offset(x, if (major) 16f else 8f),
                            strokeWidth = if (major) 2f else 1f
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("5", "4", "3", "2", "1", "0", "1", "2", "3", "4", "5").forEach { num ->
                        Text(
                            text = num,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            color = Color(0xFFBDBBB2)
                        )
                    }
                }
            }

            // Bottom deck matching LF screenshot: Yellow CAMERAS left, Large Cream Shutter center, Black plate right
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                YellowCamerasButton(onClick = onOpenLibrary)
                CreamLargeShutterButton(onClick = onShutter)
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(58.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF1A1A18))
                        .border(2.dp, Color(0xFF3F3F3A), RoundedCornerShape(4.dp))
                        .clickable { onOpenGallery() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "PLATE",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 8.sp,
                        color = Color(0xFF8C8A82),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
