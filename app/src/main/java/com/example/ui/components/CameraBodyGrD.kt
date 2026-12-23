package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.film.FilmRollCatalog
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.model.CustomCameraMode
import com.example.model.CustomCameraProfile
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ShutterRed
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val GrMatteBlack = Color(0xFF10100F)
private val GrPanelDark = Color(0xFF181816)
private val GrPanelElevated = Color(0xFF20201E)
private val GrHairline = Color(0xFF2B2B28)
private val GrTextPrimary = Color(0xFFF2F2EE)
private val GrTextMuted = Color(0xFF8C8B84)
private val GrTextDisabled = Color(0xFF52524E)
private val GrFocusGreen = Color(0xFF7BE89A)
private val GrPortraitActiveBg = Color(0xFF1F2B23)

/**
 * Pure Jetpack Compose dark matte minimalist body for Ricoh GR Digital ("GR D")
 * and user-created custom cameras. Zero drawable image assets required.
 */
@Composable
fun CameraBodyGrD(
    spec: CameraSpec,
    controls: CameraControlState,
    customProfile: CustomCameraProfile?,
    isVideoMode: Boolean,
    recordingSeconds: Float?,
    evValue: Float = controls.evStep,
    zoomValue: Float = controls.zoomFactor,
    minZoomRatio: Float = 1.0f,
    maxZoomRatio: Float = 5.0f,
    isBokehActive: Boolean = false,
    onSelectVideoMode: (Boolean) -> Unit,
    onEvPreviewChange: (Float) -> Unit = {},
    onEvCommit: ((Float) -> Unit)? = null,
    onZoomPreviewChange: (Float) -> Unit = {},
    onZoomCommit: ((Float) -> Unit)? = null,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutterPhoto: () -> Unit,
    onToggleVideoRecord: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val isCustom = customProfile != null
    val allowedMode = customProfile?.defaultMode ?: CustomCameraMode.BOTH
    val canSwitchMode = allowedMode == CustomCameraMode.BOTH
    val effectiveVideoMode = when (allowedMode) {
        CustomCameraMode.PHOTO -> false
        CustomCameraMode.VIDEO -> true
        CustomCameraMode.BOTH -> isVideoMode
    }
    val rolls = FilmRollCatalog.rollsForCamera(spec.id)
    val safeMinZoom = minZoomRatio.coerceAtLeast(0.5f)
    val safeMaxZoom = maxZoomRatio.coerceAtLeast(safeMinZoom + 0.5f)
    val clampedZoomTarget = zoomValue.coerceIn(safeMinZoom, safeMaxZoom)
    val animatedZoomReadout by animateFloatAsState(
        targetValue = clampedZoomTarget,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "grd_zoom_readout"
    )

    val evNormalized = if (abs(evValue) < 0.05f) 0f else evValue
    val evFormatted = String.format(Locale.US, "%+.1f EV", evNormalized)
    val zoomFormatted = String.format(Locale.US, "%.1fx", animatedZoomReadout)
    val activeRatio = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
    val isRecording = recordingSeconds != null
    var showSlidersPanel by remember { mutableStateOf(true) }

    val commitEv: (Float) -> Unit = { next ->
        if (onEvCommit != null) onEvCommit(next) else onUpdateControls { it.copy(evStep = next) }
    }
    val commitZoom: (Float) -> Unit = { next ->
        if (onZoomCommit != null) onZoomCommit(next) else onUpdateControls { it.copy(zoomFactor = next) }
    }

    val resetEv = {
        onEvPreviewChange(0f)
        commitEv(0f)
    }

    val bokehBadgeText = when {
        effectiveVideoMode -> "STD"
        controls.portraitMode && isBokehActive -> "BOKEH ON"
        controls.portraitMode -> "STD"
        else -> "STD"
    }
    val bokehBadgeActive = !effectiveVideoMode && controls.portraitMode && isBokehActive

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GrMatteBlack)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Minimalist status strip above viewfinder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isCustom) customProfile!!.name.uppercase() else "GR D",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = GrTextPrimary,
                    letterSpacing = 1.4.sp
                )
                Surface(
                    color = GrPanelDark,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, GrHairline)
                ) {
                    Text(
                        text = if (isCustom) {
                            if (customProfile!!.isMonochrome) "CUSTOM B&W" else "CUSTOM CLR"
                        } else {
                            if (controls.filmRollId == "hcbw") "HC-BW" else "POS"
                        },
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = GrFocusGreen,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
                // Hardware bokeh status badge (BOKEH ON / STD)
                Surface(
                    color = if (bokehBadgeActive) GrPortraitActiveBg else GrPanelDark,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, if (bokehBadgeActive) GrFocusGreen else GrHairline),
                    modifier = Modifier.testTag("grd_bokeh_badge")
                ) {
                    Text(
                        text = bokehBadgeText,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 8.sp,
                        fontWeight = if (bokehBadgeActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (bokehBadgeActive) GrFocusGreen else GrTextMuted,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = activeRatio.label,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = GrTextMuted
                )
                Text(
                    text = zoomFormatted,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = if (clampedZoomTarget > 1.02f) GrFocusGreen else GrTextMuted,
                    modifier = Modifier.testTag("grd_top_zoom_readout")
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { resetEv() }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .semantics { contentDescription = "Reset exposure compensation to 0.0 EV" }
                        .testTag("grd_ev_top_reset"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = evFormatted,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = if (evNormalized != 0f) GrFocusGreen else GrTextMuted
                    )
                }
            }
        }

        // Viewfinder area (with tap-to-focus + vertical EV slider injected by CameraShootingScreen)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            viewfinder(Modifier.fillMaxSize())
        }

        // Control strip + collapsible EV/Zoom panel + Mode switch + Shutter
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Horizontal scrollable strip: Tone (POS/HC-BW) | Portrait/Landscape | Aspect Ratios | CTRL toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isCustom && rolls.isNotEmpty()) {
                    rolls.forEach { roll ->
                        val selected = controls.filmRollId == roll.id ||
                            (controls.filmRollId !in rolls.map { it.id } && roll.id == "pos")
                        val chipBg by animateColorAsState(
                            targetValue = if (selected) GrTextPrimary else GrPanelDark,
                            label = "grd_tone_bg"
                        )
                        val chipFg by animateColorAsState(
                            targetValue = if (selected) GrMatteBlack else GrTextMuted,
                            label = "grd_tone_fg"
                        )
                        Surface(
                            onClick = { onUpdateControls { it.copy(filmRollId = roll.id) } },
                            shape = RoundedCornerShape(6.dp),
                            color = chipBg,
                            border = BorderStroke(1.dp, if (selected) GrTextPrimary else GrHairline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("grd_tone_${roll.id}")
                        ) {
                            Text(
                                text = roll.shortLabel,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = chipFg,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(22.dp)
                            .background(GrHairline)
                    )
                } else if (isCustom) {
                    Surface(
                        color = GrPanelDark,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, GrHairline)
                    ) {
                        Text(
                            text = customProfile!!.subtitle,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = GrTextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                // PORTRAIT (Bokeh) / LANDSCAPE (Standard sharp) switch
                Surface(
                    color = GrPanelDark,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, GrHairline)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(2.dp)
                    ) {
                        val orientItems = listOf(true to "PORTRAIT", false to "LANDSCAPE")
                        orientItems.forEach { (isPortrait, label) ->
                            val selected = controls.portraitMode == isPortrait
                            val bg by animateColorAsState(
                                targetValue = when {
                                    selected && isPortrait -> GrPortraitActiveBg
                                    selected -> GrPanelElevated
                                    else -> Color.Transparent
                                },
                                label = "grd_orient_bg"
                            )
                            val fg by animateColorAsState(
                                targetValue = when {
                                    selected && isPortrait -> GrFocusGreen
                                    selected -> GrTextPrimary
                                    else -> GrTextMuted
                                },
                                label = "grd_orient_fg"
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(bg)
                                    .clickable(enabled = !isRecording) {
                                        onUpdateControls { it.copy(portraitMode = isPortrait) }
                                    }
                                    .padding(horizontal = 9.dp, vertical = 7.dp)
                                    .testTag("grd_orient_${label.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(GrHairline)
                )

                // Aspect ratio quick selector (3:2, 4:3, 4:5, 1:1, 16:9)
                spec.ratios.forEachIndexed { idx, ratio ->
                    val selected = idx == controls.selectedRatioIndex
                    Surface(
                        onClick = { onUpdateControls { it.copy(selectedRatioIndex = idx) } },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selected) GrPortraitActiveBg else GrPanelDark,
                        border = BorderStroke(1.dp, if (selected) GrFocusGreen else GrHairline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("grd_ratio_${ratio.label}")
                    ) {
                        Text(
                            text = ratio.label,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) GrFocusGreen else GrTextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(GrHairline)
                )

                // Compact toggle to hide/show EV & Zoom slider drawer for maximum viewfinder space
                Surface(
                    onClick = { showSlidersPanel = !showSlidersPanel },
                    shape = RoundedCornerShape(6.dp),
                    color = if (showSlidersPanel) GrPanelElevated else GrPanelDark,
                    border = BorderStroke(1.dp, if (showSlidersPanel) GrTextPrimary else GrHairline),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("grd_ctrl_toggle")
                ) {
                    Text(
                        text = if (showSlidersPanel) "CTRL−" else "CTRL+",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (showSlidersPanel) GrTextPrimary else GrTextMuted,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp)
                    )
                }
            }

            // Collapsible horizontal EV & Zoom slider panel
            AnimatedVisibility(
                visible = showSlidersPanel,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    color = GrPanelDark,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, GrHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grd_sliders_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // Row 1: Horizontal EV Slider (-2.0 to +2.0 EV) with tap-to-reset readout
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "EV",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = GrTextMuted,
                                modifier = Modifier.width(20.dp)
                            )
                            Slider(
                                value = evNormalized.coerceIn(-2.0f, 2.0f),
                                onValueChange = { raw ->
                                    val snapped = (raw * 10f).roundToInt() / 10f
                                    onEvPreviewChange(snapped.coerceIn(-2.0f, 2.0f))
                                },
                                onValueChangeFinished = {
                                    val snapped = (evNormalized * 10f).roundToInt() / 10f
                                    commitEv(snapped.coerceIn(-2.0f, 2.0f))
                                },
                                valueRange = -2.0f..2.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (evNormalized != 0f) GrFocusGreen else GrTextPrimary,
                                    activeTrackColor = GrFocusGreen,
                                    inactiveTrackColor = GrHairline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("grd_ev_horiz_slider")
                            )
                            Surface(
                                onClick = { resetEv() },
                                shape = RoundedCornerShape(5.dp),
                                color = if (evNormalized != 0f) GrPortraitActiveBg else GrPanelElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (evNormalized != 0f) GrFocusGreen else GrHairline
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .semantics { contentDescription = "Reset EV to 0.0" }
                                    .testTag("grd_ev_reset_btn")
                            ) {
                                Text(
                                    text = evFormatted,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (evNormalized != 0f) GrFocusGreen else GrTextMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .width(56.dp)
                                        .padding(vertical = 5.dp)
                                )
                            }
                        }

                        // Row 2: Horizontal Smooth Zoom Slider + preset chips (1x, 2x, 3x)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ZM",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = GrTextMuted,
                                modifier = Modifier.width(20.dp)
                            )
                            Slider(
                                value = clampedZoomTarget,
                                onValueChange = { raw ->
                                    val snapped = (raw * 10f).roundToInt() / 10f
                                    onZoomPreviewChange(snapped.coerceIn(safeMinZoom, safeMaxZoom))
                                },
                                onValueChangeFinished = {
                                    val snapped = (clampedZoomTarget * 10f).roundToInt() / 10f
                                    commitZoom(snapped.coerceIn(safeMinZoom, safeMaxZoom))
                                },
                                valueRange = safeMinZoom..safeMaxZoom,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (clampedZoomTarget > 1.02f) GrFocusGreen else GrTextPrimary,
                                    activeTrackColor = GrFocusGreen,
                                    inactiveTrackColor = GrHairline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("grd_zoom_slider")
                            )
                            Text(
                                text = zoomFormatted,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (clampedZoomTarget > 1.02f) GrFocusGreen else GrTextMuted,
                                textAlign = TextAlign.End,
                                modifier = Modifier
                                    .width(34.dp)
                                    .testTag("grd_zoom_readout")
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(1f, 2f, 3f).forEach { preset ->
                                    val supported = preset <= safeMaxZoom + 0.05f && preset >= safeMinZoom - 0.05f
                                    val isPresetActive = abs(clampedZoomTarget - preset) < 0.12f
                                    val presetLabel = "${preset.toInt()}x"
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(
                                                when {
                                                    !supported -> Color.Transparent
                                                    isPresetActive -> GrPortraitActiveBg
                                                    else -> GrPanelElevated
                                                }
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = when {
                                                    !supported -> GrHairline.copy(alpha = 0.4f)
                                                    isPresetActive -> GrFocusGreen
                                                    else -> GrHairline
                                                },
                                                shape = RoundedCornerShape(5.dp)
                                            )
                                            .clickable(enabled = supported) {
                                                val target = preset.coerceIn(safeMinZoom, safeMaxZoom)
                                                onZoomPreviewChange(target)
                                                commitZoom(target)
                                            }
                                            .padding(horizontal = 7.dp, vertical = 5.dp)
                                            .testTag("grd_zoom_preset_$presetLabel"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = presetLabel,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.sp,
                                            fontWeight = if (isPresetActive) FontWeight.Bold else FontWeight.Medium,
                                            color = when {
                                                !supported -> GrTextDisabled
                                                isPresetActive -> GrFocusGreen
                                                else -> GrTextMuted
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Compact PHOTO / VIDEO mode switch above shutter
            if (canSwitchMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = GrPanelDark,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, GrHairline)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(3.dp)
                        ) {
                            listOf(false to "PHOTO", true to "VIDEO").forEach { (videoTab, label) ->
                                val active = effectiveVideoMode == videoTab
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (active) GrTextPrimary else Color.Transparent)
                                        .clickable(enabled = !isRecording) { onSelectVideoMode(videoTab) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .testTag("grd_mode_${label.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) GrMatteBlack else GrTextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (effectiveVideoMode) "VIDEO MODE" else "PHOTO MODE",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = GrTextMuted,
                        letterSpacing = 1.2.sp
                    )
                }
            }

            // Shutter area (with red dot + 00:00 timer in VIDEO mode)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                if (effectiveVideoMode) {
                    val totalSecs = (recordingSeconds ?: 0f).toInt()
                    val mm = totalSecs / 60
                    val ss = totalSecs % 60
                    val timerText = String.format(Locale.US, "%02d:%02d", mm, ss)
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isRecording) ShutterRed else ShutterRed.copy(alpha = 0.45f))
                        )
                        Text(
                            text = timerText,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isRecording) GrTextPrimary else GrTextMuted,
                            modifier = Modifier.testTag("grd_video_timer")
                        )
                    }
                } else {
                    Text(
                        text = "TAP VF FOCUS",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = GrTextMuted,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp)
                    )
                }

                // Tactile minimalist shutter button
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(2.5.dp, if (effectiveVideoMode) Color(0xFF4A4A46) else GrTextPrimary, CircleShape)
                        .clickable {
                            if (effectiveVideoMode) onToggleVideoRecord() else onShutterPhoto()
                        }
                        .semantics {
                            contentDescription = if (effectiveVideoMode) {
                                if (isRecording) "Stop Video Recording" else "Start Video Recording"
                            } else {
                                "Take Photo"
                            }
                        }
                        .testTag("grd_shutter_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    if (effectiveVideoMode) {
                        if (isRecording) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(ShutterRed)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(GrPanelDark),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(ShutterRed)
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(GrTextPrimary)
                        )
                    }
                }

                // Right readout hint (tappable to quick-reset EV)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(5.dp))
                        .clickable { resetEv() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("grd_ae_reset_btn"),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = if (evNormalized == 0f) "AE AUTO" else "AE $evFormatted",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = if (evNormalized != 0f) GrFocusGreen else GrTextMuted
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}
