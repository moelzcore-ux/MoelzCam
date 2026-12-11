package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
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
fun Anamorphic235Body(
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(LeatherBlack, Modifier.fillMaxSize())
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("2.35", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text("ANAMORPHIC 1.85x • BLUE FLARE", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFF64B5F6))
                }
                Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFF1B2B3A)) {
                    Text(
                        text = "2.35:1",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = Color(0xFF90CAF9),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0A0A0B))
                    .border(3.dp, Color(0xFF343C46), RoundedCornerShape(14.dp))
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
                Text("OVAL BOKEH • BARREL OPTIC", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFF9E9C94))
                RedCameraShutterButton(onClick = onShutter)
            }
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
fun WatchFisheyeBody(
    onOpenLibrary: () -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(Color(0xFF151514), Modifier.fillMaxSize())
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top-right silver pusher matching WATCH screenshot
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("WATCH • FISHEYE", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = BrassGold)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(BrushedSilverLight, BrushedSilverDark)))
                        .border(2.dp, Color(0xFF282825), CircleShape)
                )
            }

            // Center Live Ticking Skeleton Watch Dial with Fisheye Preview inside!
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                LiveWatchDial(
                    modifier = Modifier.size(290.dp),
                    livePreviewContent = {
                        Box(modifier = Modifier.size(220.dp)) {
                            viewfinder(Modifier.fillMaxSize())
                        }
                    }
                )
            }

            // Bottom deck matching WATCH screenshot:
            // Gold crown left + black button right above Gold Shutter + Yellow CAMERAS bottom-left
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFFE7CE8F), BrassGoldDark)))
                            .border(2.dp, Color(0xFF23221F), CircleShape)
                            .clickable { onShutter() }
                            .testTag("watch_crown_btn")
                    )
                    Text("CROWN", fontFamily = JetBrainsMonoFamily, fontSize = 8.sp, color = BrassGold)
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF10100F))
                        .border(2.dp, Color(0xFF3E3E3A), CircleShape)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                YellowCamerasButton(onClick = onOpenLibrary)
                GoldWatchShutterButton(onClick = onShutter)
                Spacer(modifier = Modifier.size(50.dp))
            }
        }
    }
}

@Composable
fun Fr2DisposableBody(
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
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
                Text(
                    text = "#FR2",
                    style = MaterialTheme.typography.displaySmall,
                    color = InkBlack,
                    fontWeight = FontWeight.Bold
                )
                Surface(shape = RoundedCornerShape(6.dp), color = InkBlack) {
                    Text(
                        text = "FLASH ON",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = Fr2Yellow,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            // Rabbit silhouette + bold R lens housing
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // White rabbit silhouette on left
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
                Text("DISPOSABLE 35mm • GRAIN+", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = InkBlack, fontWeight = FontWeight.Bold)
                RedCameraShutterButton(onClick = onShutter)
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
                    Text("SUPER 8 • MAX 10s", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = AccentAmber)
                }
                CameraPhysicalButton(
                    label = if (controls.isSelfieFrontCamera) "SELFIE ON" else "SELFIE",
                    active = controls.isSelfieFrontCamera,
                    onClick = { onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) } }
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // T / W Zoom control on left (PRD 8E.2)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(48.dp)
                ) {
                    Text("T", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    Slider(
                        value = controls.zoomFactor,
                        onValueChange = { z -> onUpdateControls { it.copy(zoomFactor = z) } },
                        valueRange = 1.0f..2.5f,
                        colors = SliderDefaults.colors(thumbColor = AccentAmber, activeTrackColor = AccentAmber),
                        modifier = Modifier.width(48.dp)
                    )
                    Text("W", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }

                // Super 8 lens + DEVELOPING / hourglass badge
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
                                text = if (isRecording) "REC ${String.format("%.1fs", recordingSeconds)}" else "18 FPS",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Record button (NOT photo shutter per PRD Section 6!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isRecording) "RECORDING SUPER 8..." else "TAP REC (MAX 10s)",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = if (isRecording) ShutterRed else Color(0xFFA09E97)
                )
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
