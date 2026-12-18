package com.example.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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

private val GrMatteBlack = Color(0xFF10100F)
private val GrPanelDark = Color(0xFF181816)
private val GrHairline = Color(0xFF2B2B28)
private val GrTextPrimary = Color(0xFFF2F2EE)
private val GrTextMuted = Color(0xFF8C8B84)
private val GrFocusGreen = Color(0xFF7BE89A)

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
    onSelectVideoMode: (Boolean) -> Unit,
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
    val evFormatted = String.format(Locale.US, "%+.1f EV", controls.evStep)
    val activeRatio = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
    val isRecording = recordingSeconds != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GrMatteBlack)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Minimalist status strip above viewfinder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = activeRatio.label,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = GrTextMuted
                )
                Text(
                    text = evFormatted,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = if (controls.evStep != 0f) GrFocusGreen else GrTextMuted
                )
            }
        }

        // Viewfinder area (with tap-to-focus + vertical EV slider injected by CameraShootingScreen)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            viewfinder(Modifier.fillMaxSize())
        }

        // Control strip: Tone toggle (POS / HC-BW for GR D) + aspect ratio pills
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = chipFg,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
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
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }

                // Aspect ratio quick selector
                spec.ratios.forEachIndexed { idx, ratio ->
                    val selected = idx == controls.selectedRatioIndex
                    Surface(
                        onClick = { onUpdateControls { it.copy(selectedRatioIndex = idx) } },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selected) Color(0xFF232623) else GrPanelDark,
                        border = BorderStroke(1.dp, if (selected) GrFocusGreen else GrHairline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("grd_ratio_${ratio.label}")
                    ) {
                        Text(
                            text = ratio.label,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = if (selected) GrFocusGreen else GrTextMuted,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp)
                        )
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
                    .padding(bottom = 6.dp),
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
                        .size(74.dp)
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
                                    .size(56.dp)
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
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(GrTextPrimary)
                        )
                    }
                }

                // Right readout hint
                Text(
                    text = if (controls.evStep == 0f) "AE AUTO" else "AE $evFormatted",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = if (controls.evStep != 0f) GrFocusGreen else GrTextMuted,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}
