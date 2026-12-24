package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CameraControlState
import com.example.model.ColorFlashGel
import com.example.model.InsALensAttachment
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.BrassGold
import com.example.ui.theme.BrassGoldDark
import com.example.ui.theme.BrushedSilver
import com.example.ui.theme.BrushedSilverDark
import com.example.ui.theme.BrushedSilverLight
import com.example.ui.theme.ChampagneSilver
import com.example.ui.theme.Fr2Yellow
import com.example.ui.theme.InkBlack
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LeatherBlack
import com.example.ui.theme.LomoBlue
import com.example.ui.theme.LomoBlueLight
import com.example.ui.theme.LomoRed
import com.example.ui.theme.ShutterRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Brownie620BBody(
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF281D16))
            .padding(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .border(3.dp, ChampagneSilver, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "TARGET SIX-20 • 620 B",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                color = ChampagneSilver,
                letterSpacing = 1.5.sp
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF120E0B))
                    .border(2.dp, ChampagneSilver, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("SOFT FOCUS • BOX 620", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = ChampagneSilver)
                RedCameraShutterButton(onClick = onShutter)
            }
        }
    }
}

@Composable
fun InsABody(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF3F1EA))
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top white plate: multi-lens + color flash gel + MX + EV
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CameraPhysicalButton(
                label = "LENS: ${controls.insALens.label}",
                active = true,
                activeColor = LomoRed,
                onClick = {
                    val vals = InsALensAttachment.entries
                    onUpdateControls { it.copy(insALens = vals[(it.insALens.ordinal + 1) % vals.size]) }
                }
            )
            CameraPhysicalButton(
                label = "GEL: ${controls.colorFlashGel.label}",
                active = controls.colorFlashGel != ColorFlashGel.NONE,
                activeColor = controls.colorFlashGel.color ?: Color(0xFF3A3A38),
                onClick = {
                    val vals = ColorFlashGel.entries
                    onUpdateControls { it.copy(colorFlashGel = vals[(it.colorFlashGel.ordinal + 1) % vals.size]) }
                }
            )
            CameraPhysicalButton(
                label = "MX",
                active = controls.mxDoubleExposure,
                onClick = { onUpdateControls { it.copy(mxDoubleExposure = !it.mxDoubleExposure) } }
            )
        }

        // Red Lomo'Instant Automat body center
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(LomoRed)
                .border(3.dp, Color(0xFF9E1F1F), RoundedCornerShape(22.dp))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            viewfinder(Modifier.fillMaxSize())
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RotaryEvDial(
                evStep = controls.evStep,
                onCycleEv = {
                    val steps = listOf(-1f, 0f, 1f)
                    val next = steps[(steps.indexOfFirst { it == controls.evStep }.takeIf { it >= 0 } ?: 1).plus(1) % steps.size]
                    onUpdateControls { it.copy(evStep = next) }
                }
            )
            Text("INSTANT AUTOMAT", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = InkBlack, fontWeight = FontWeight.Bold)
            RedCameraShutterButton(onClick = onShutter)
        }
    }
}

@Composable
fun Supersampler1234Body(
    isBusy: Boolean,
    captureBridge: CameraCaptureBridge?,
    onBurstComplete: (List<Bitmap>) -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val scope = rememberCoroutineScope()
    val collectedFrames = remember { mutableListOf<Bitmap>() }
    var activeStepIndex by remember { mutableIntStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(LomoBlueLight, LomoBlue, Color(0xFF1A3A6E))))
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("1234", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text("SUPERSAMPLER • 4-LENS STRIP", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFFD0E2FF))
                }

                // Mode 1: NOW 1-second 4-frame burst button (PRD 8C.3)
                Surface(
                    onClick = {
                        if (!isBusy) {
                            scope.launch {
                                val frames = mutableListOf<Bitmap>()
                                repeat(4) { idx ->
                                    activeStepIndex = idx + 1
                                    captureBridge?.grabFrame()?.let { frames.add(it) }
                                    delay(230L)
                                }
                                activeStepIndex = 0
                                if (frames.isNotEmpty()) onBurstComplete(frames)
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = ShutterRed,
                    border = BorderStroke(2.dp, Color.White),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("supersampler_now_btn")
                ) {
                    Text(
                        text = "NOW",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            // Middle: Vertical Viewfinder (left) + Pull Ring (center) + 4 Frame Slots (right)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0C182B))
                        .border(2.dp, Color(0xFF6B9AE0), RoundedCornerShape(12.dp))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }

                // Mode 2: Physical Drag & Release Pull Ring
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    SupersamplerPullRing(
                        isBusy = isBusy,
                        onFrameStepTrigger = { idx ->
                            activeStepIndex = idx + 1
                            captureBridge?.grabFrame()?.let { collectedFrames.add(it) }
                        },
                        onCompletedStrip = {
                            val out = collectedFrames.toList()
                            collectedFrames.clear()
                            activeStepIndex = 0
                            if (out.isNotEmpty()) onBurstComplete(out)
                        }
                    )
                }

                // 4-frame vertical lens/strip status indicators
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    for (i in 1..4) {
                        val lit = i <= activeStepIndex
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 46.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (lit) ShutterRed else Color(0xFF102444))
                                .border(1.5.dp, Color(0xFF8BB4F0), RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$i",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Text(
                text = "TAP 'NOW' FOR 1s BURST • OR DRAG & RELEASE RING SLOWLY",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.5.sp,
                color = Color(0xFFD6E4FF)
            )
        }
    }
}

@Composable
fun Swirly2Body(
    onOpenLibrary: () -> Unit,
    onOpenGallery: () -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(LeatherBlack, Modifier.fillMaxSize())
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Swirly 2", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("NOKTON 50mm f/1.5 • PETZVAL SWIRL", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = BrassGold)
                }

                // Gold Lightbox Knob (opens Gallery where Swirly 2 Lightbox lives)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFFE7CE8F), BrassGold, BrassGoldDark)))
                            .border(2.dp, Color(0xFF23221F), CircleShape)
                            .clickable { onOpenGallery() }
                            .testTag("swirly_lightbox_knob"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("LBX", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = InkBlack, fontWeight = FontWeight.Bold)
                    }
                    Text("LIGHTBOX", fontFamily = JetBrainsMonoFamily, fontSize = 8.sp, color = BrassGold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF10100F))
                    .border(4.dp, BrushedSilverDark, RoundedCornerShape(22.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                YellowCamerasButton(onClick = onOpenLibrary)
                Text("EDIT APERTURE IN LIGHTBOX", fontFamily = JetBrainsMonoFamily, fontSize = 9.sp, color = Color(0xFFA09E97))
                RedCameraShutterButton(onClick = onShutter)
            }
        }
    }
}

@Composable
fun Fr2DisposableBody(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val flashOn = controls.flashEnabled
    val flashAmber = Color(0xFFFFC107)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Fr2Yellow)
            .padding(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Funsaver",
                        style = MaterialTheme.typography.displaySmall,
                        color = InkBlack,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Disposable 35mm",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = InkBlack.copy(alpha = 0.72f)
                    )
                }

                // Interactive FLASH ON / OFF toggle (hardware flash on rear, warm screen flash on selfie)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (flashOn) InkBlack else Color(0xFF332D10).copy(alpha = 0.22f),
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = if (flashOn) flashAmber else InkBlack.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Switch) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateControls { it.copy(flashEnabled = !it.flashEnabled) }
                        }
                        .testTag("fr2_flash_toggle_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (flashOn) flashAmber else InkBlack.copy(alpha = 0.35f))
                        )
                        Icon(
                            imageVector = if (flashOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            contentDescription = if (flashOn) "Flash On" else "Flash Off",
                            tint = if (flashOn) flashAmber else InkBlack,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (flashOn) "FLASH ON" else "FLASH OFF",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = if (flashOn) Fr2Yellow else InkBlack,
                            maxLines = 1
                        )
                    }
                }
            }

            // Rabbit silhouette + bold black 3:2 lens housing
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawOval(Color.White, Offset(size.width * 0.04f, size.height * 0.36f), androidx.compose.ui.geometry.Size(44f, 92f))
                    drawOval(Color.White, Offset(size.width * 0.05f, size.height * 0.20f), androidx.compose.ui.geometry.Size(14f, 44f))
                    drawOval(Color.White, Offset(size.width * 0.11f, size.height * 0.20f), androidx.compose.ui.geometry.Size(14f, 44f))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(InkBlack)
                        .border(4.dp, Color(0xFF2B2B28), RoundedCornerShape(18.dp))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "FUNSAVER • 800 ISO • 3:2",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = InkBlack,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (flashOn) "XENON FLASH READY • 30mm f/10" else "AMBIENT • 30mm f/10 PLASTIC",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = InkBlack.copy(alpha = 0.72f)
                    )
                }
                RedCameraShutterButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShutter()
                    }
                )
            }
        }
    }
}

@Composable
fun Vid8Super8Body(
    controls: CameraControlState,
    recordingSeconds: Float?,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onToggleRecord: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val isRecording = recordingSeconds != null
    val activeFps = if (controls.super8Fps == 24) 24 else 18
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(LeatherBlack, Modifier.fillMaxSize())
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("NOMO VID 8", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("SUPER 8 • MAX 15s • $activeFps FPS", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = AccentAmber)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CameraPhysicalButton(
                        label = "${activeFps}FPS",
                        active = activeFps == 24,
                        activeColor = BrassGoldDark,
                        onClick = {
                            if (!isRecording) {
                                onUpdateControls {
                                    it.copy(super8Fps = if (it.super8Fps == 24) 18 else 24)
                                }
                            }
                        },
                        modifier = Modifier.testTag("vid8_fps_toggle_btn")
                    )
                    CameraPhysicalButton(
                        label = if (controls.isSelfieFrontCamera) "SELFIE ON" else "SELFIE",
                        active = controls.isSelfieFrontCamera,
                        onClick = { onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) } }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // True vertical T / W Power Zoom slider on the left side
                VerticalZoomSlider(
                    zoomFactor = controls.zoomFactor,
                    onZoomChange = { z -> onUpdateControls { it.copy(zoomFactor = z) } },
                    modifier = Modifier
                        .width(52.dp)
                        .fillMaxHeight()
                )

                // Super 8 lens + gate preview + REC timer badge
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0E0E0D))
                        .border(3.dp, Color(0xFF3E3E3A), RoundedCornerShape(16.dp))
                        .padding(8.dp)
                ) {
                    viewfinder(Modifier.fillMaxSize())
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = if (isRecording) ShutterRed else AccentAmber,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = if (isRecording) {
                                    "REC ${String.format("%.1fs", recordingSeconds)} / 15s"
                                } else {
                                    "$activeFps FPS"
                                },
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Record button + 18/24 FPS & 15s status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isRecording) "RECORDING SUPER 8 ($activeFps FPS)..." else "TAP REC (MAX 15s)",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = if (isRecording) ShutterRed else Color(0xFFA09E97)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CameraPhysicalButton(
                            label = "18 FPS",
                            active = activeFps == 18,
                            activeColor = Color(0xFF383631),
                            onClick = {
                                if (!isRecording) onUpdateControls { it.copy(super8Fps = 18) }
                            },
                            modifier = Modifier.testTag("vid8_fps_18_btn")
                        )
                        CameraPhysicalButton(
                            label = "24 FPS",
                            active = activeFps == 24,
                            activeColor = Color(0xFF383631),
                            onClick = {
                                if (!isRecording) onUpdateControls { it.copy(super8Fps = 24) }
                            },
                            modifier = Modifier.testTag("vid8_fps_24_btn")
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color(0xFF222220))
                        .border(3.dp, BrushedSilver, CircleShape)
                        .clickable { onToggleRecord() }
                        .testTag("vid8_record_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isRecording) 24.dp else 38.dp)
                            .clip(if (isRecording) RoundedCornerShape(6.dp) else CircleShape)
                            .background(ShutterRed)
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalZoomSlider(
    zoomFactor: Float,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val minZoom = 1.0f
    val maxZoom = 2.5f
    val fraction = ((zoomFactor - minZoom) / (maxZoom - minZoom)).coerceIn(0f, 1f)
    var trackHeightPx by remember { mutableIntStateOf(1) }

    fun updateFromY(y: Float) {
        val h = trackHeightPx.coerceAtLeast(1).toFloat()
        val f = (1f - (y / h)).coerceIn(0f, 1f)
        onZoomChange((minZoom + f * (maxZoom - minZoom)).coerceIn(minZoom, maxZoom))
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF191917))
            .border(1.5.dp, Color(0xFF3B3B36), RoundedCornerShape(14.dp))
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "T",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 12.sp,
            color = AccentAmber,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { trackHeightPx = it.height }
                .pointerInput(Unit) {
                    detectTapGestures { offset -> updateFromY(offset.y) }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        updateFromY(change.position.y)
                    }
                }
                .testTag("vid8_zoom_slider"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val topPad = 10f
                val botPad = size.height - 10f
                val usableH = (botPad - topPad).coerceAtLeast(1f)
                val thumbY = botPad - fraction * usableH

                // Millimeter tick marks along right side of track
                for (i in 0..8) {
                    val ty = topPad + usableH * (i / 8f)
                    val tickW = if (i % 2 == 0) 9f else 5f
                    drawLine(
                        color = Color(0xFF6B6960),
                        start = Offset(cx + 9f, ty),
                        end = Offset(cx + 9f + tickW, ty),
                        strokeWidth = 1.6f
                    )
                }

                // Track background
                drawRoundRect(
                    color = Color(0xFF2E2E2B),
                    topLeft = Offset(cx - 3.5f, topPad),
                    size = Size(7f, usableH),
                    cornerRadius = CornerRadius(4f, 4f)
                )

                // Active amber fill from bottom (W) up to thumb
                drawRoundRect(
                    color = AccentAmber,
                    topLeft = Offset(cx - 3.5f, thumbY),
                    size = Size(7f, (botPad - thumbY).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(4f, 4f)
                )

                // Tactile metallic Super 8 zoom thumb knob
                val knobW = 28f
                val knobH = 18f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(BrushedSilverLight, BrushedSilverDark)),
                    topLeft = Offset(cx - knobW / 2f, thumbY - knobH / 2f),
                    size = Size(knobW, knobH),
                    cornerRadius = CornerRadius(5f, 5f)
                )
                drawLine(
                    color = Color(0xFF1F1E1B),
                    start = Offset(cx - knobW * 0.3f, thumbY),
                    end = Offset(cx + knobW * 0.3f, thumbY),
                    strokeWidth = 2.2f
                )
            }
        }
        Text(
            text = "${String.format("%.1f", zoomFactor)}x",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            color = Color(0xFFB5B3AC)
        )
        Text(
            text = "W",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 12.sp,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}
