package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CameraControlState
import com.example.ui.theme.BrassGold
import com.example.ui.theme.BrushedSilver
import com.example.ui.theme.BrushedSilverDark
import com.example.ui.theme.BrushedSilverLight
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LeatherBlack
import com.example.ui.theme.LeatherBrown
import com.example.ui.theme.ShutterRed
import kotlin.math.roundToInt

@Composable
fun Camera135ABody(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(LeatherBrown, Modifier.fillMaxSize())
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
                    Text("135 A", style = MaterialTheme.typography.titleLarge, color = BrassGold)
                    Text("LEICA I (TYPE A) • 1925", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFFD0C3A4))
                }
                CameraPhysicalButton(
                    label = "WINDER ${controls.filmAdvanceCount}",
                    active = false,
                    onClick = { onUpdateControls { it.copy(filmAdvanceCount = it.filmAdvanceCount + 1) } }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF1B1612))
                    .border(3.dp, BrassGold, RoundedCornerShape(18.dp))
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
                Text("50mm FIXED • 1925 WARM", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFFD0C3A4))
                RedCameraShutterButton(onClick = onShutter)
            }
        }
    }
}

@Composable
fun MiniluxBody(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BrushedSilverLight, BrushedSilver, BrushedSilverDark)))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Titanium Row: LCD (REAR STREET OFF/ON, EV 0.0) + Red Shutter + Optical Window
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MonochromeLcdPanel(
                    topLine = if (controls.rearStreetMode) "REAR STREET ON" else "REAR STREET OFF",
                    bottomLine = "EV ${if (controls.evStep > 0f) "+" else ""}${String.format("%.1f", controls.evStep)}",
                    showFlashIcon = controls.flashEnabled || controls.rearStreetMode
                )
                RedCameraShutterButton(onClick = onShutter, size = 56.dp)
            }

            Column(horizontalAlignment = Alignment.End) {
                Text("NOMO", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFF232320), fontWeight = FontWeight.Bold)
                Text("minilux", style = MaterialTheme.typography.titleMedium, color = Color(0xFF232320))
            }
        }

        // Center Lens Barrel (NOMO SUMMART 1:2.4/35mm) + Leather Grip Left
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp)
        ) {
            LeatherTextureBackground(
                LeatherBlack,
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.38f)
                    .align(Alignment.CenterStart)
                    .clip(RoundedCornerShape(10.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF151514))
                    .border(4.dp, Color(0xFF3E3E3B), RoundedCornerShape(24.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }
        }

        // Bottom Titanium Physical Buttons: FLASH, EV, MODE (PRD 8B.2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CameraPhysicalButton(
                    label = "FLASH",
                    active = controls.flashEnabled,
                    onClick = { onUpdateControls { it.copy(flashEnabled = !it.flashEnabled) } }
                )
                CameraPhysicalButton(
                    label = "EV",
                    active = controls.evStep != 0f,
                    activeColor = Color(0xFF474742),
                    onClick = {
                        val steps = listOf(-1f, -0.5f, 0f, 0.5f, 1f)
                        val next = steps[(steps.indexOfFirst { it == controls.evStep }.takeIf { it >= 0 } ?: 2).plus(1) % steps.size]
                        onUpdateControls { it.copy(evStep = next) }
                    }
                )
                CameraPhysicalButton(
                    label = if (controls.rearStreetMode) "MODE: STREET" else "MODE",
                    active = controls.rearStreetMode,
                    onClick = { onUpdateControls { it.copy(rearStreetMode = !it.rearStreetMode) } },
                    modifier = Modifier.testTag("minilux_mode_btn")
                )
            }
            Text(
                text = "1:2.4/35mm",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = Color(0xFF282825)
            )
        }
    }
}

@Composable
fun Camera135M6Body(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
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
                CameraPhysicalButton(
                    label = if (controls.isSelfieFrontCamera) "SELFIE ON" else "SELFIE",
                    active = controls.isSelfieFrontCamera,
                    onClick = { onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) } }
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NOMO 135 M6", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("KODAK SMOOTH COLOR", fontFamily = JetBrainsMonoFamily, fontSize = 9.sp, color = Color(0xFF9C9A92))
                }
                CameraPhysicalButton(
                    label = if (controls.is52mmLens) "52mm" else "28mm",
                    active = controls.is52mmLens,
                    activeColor = Color(0xFF3E3E3A),
                    onClick = { onUpdateControls { it.copy(is52mmLens = !it.is52mmLens) } },
                    modifier = Modifier.testTag("m6_lens_switch")
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0E0E0D))
                    .border(3.dp, Color(0xFF3A3A36), RoundedCornerShape(18.dp))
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
                RotaryEvDial(
                    evStep = controls.evStep,
                    onCycleEv = {
                        val steps = listOf(-2f, -1f, 0f, 1f, 2f)
                        val next = steps[(steps.indexOfFirst { it == controls.evStep }.takeIf { it >= 0 } ?: 2).plus(1) % steps.size]
                        onUpdateControls { it.copy(evStep = next) }
                    }
                )
                RedCameraShutterButton(onClick = onShutter)
            }
        }
    }
}

@Composable
fun Camera135TCBody(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onOpenLibrary: () -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(Color(0xFF242422), Modifier.fillMaxSize())

        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: AF LCD + SELFIE + EV dial (PRD 8B.4)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MonochromeLcdPanel(
                    topLine = if (controls.isLcdViewfinder) "AF  LCD" else "AF  OPT",
                    bottomLine = "EV ${if (controls.evStep > 0f) "+" else ""}${String.format("%.1f", controls.evStep)}",
                    showFlashIcon = true
                )
                CameraPhysicalButton(
                    label = "SELFIE",
                    active = controls.isSelfieFrontCamera,
                    onClick = { onUpdateControls { it.copy(isSelfieFrontCamera = !it.isSelfieFrontCamera) } }
                )
                RotaryEvDial(
                    evStep = controls.evStep,
                    onCycleEv = {
                        val steps = listOf(-1f, 0f, 1f)
                        val next = steps[(steps.indexOfFirst { it == controls.evStep }.takeIf { it >= 0 } ?: 1).plus(1) % steps.size]
                        onUpdateControls { it.copy(evStep = next) }
                    }
                )
            }

            // Middle: Lens Viewfinder + Exposed Kodachrome Film Canister on right
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF121210))
                        .border(3.dp, Color(0xFF42423D), RoundedCornerShape(16.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }

                // Exposed Kodachrome Film Canister Window matching 135 TC screenshot!
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF10100F),
                    border = BorderStroke(2.dp, Color(0xFF4A4943)),
                    modifier = Modifier.width(34.dp).fillMaxHeight(0.62f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFE5B818), Color(0xFFD63826), Color(0xFFE5B818)))),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "KR\n64",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            color = Color.Black,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Bottom: CAMERAS + ON/OFF Viewfinder toggle + Shutter + 135 TC gold badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                YellowCamerasButton(onClick = onOpenLibrary)
                CameraPhysicalButton(
                    label = if (controls.isLcdViewfinder) "ON/OFF: LCD" else "ON/OFF: OPTIC",
                    active = controls.isLcdViewfinder,
                    activeColor = Color(0xFF3E3E3A),
                    onClick = { onUpdateControls { it.copy(isLcdViewfinder = !it.isLcdViewfinder) } },
                    modifier = Modifier.testTag("135tc_vf_toggle")
                )
                RedCameraShutterButton(onClick = onShutter)
            }
        }
    }
}

@Composable
fun Camera135ZoomBody(
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BrushedSilverLight, BrushedSilver, Color(0xFF282826))))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top 90s Autoboy Luna Flash + Caption + Autodate + Pano
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CameraPhysicalButton(
                label = if (controls.panoramaEnabled) "PANO ON" else "3:2",
                active = controls.panoramaEnabled,
                onClick = { onUpdateControls { it.copy(panoramaEnabled = !it.panoramaEnabled) } }
            )
            CameraPhysicalButton(
                label = CameraControlState.ZOOM_CAPTIONS[controls.captionIndex].ifEmpty { "NO CAP" },
                active = controls.captionIndex > 0,
                activeColor = Color(0xFF3E5C76),
                onClick = {
                    onUpdateControls {
                        it.copy(captionIndex = (it.captionIndex + 1) % CameraControlState.ZOOM_CAPTIONS.size)
                    }
                }
            )
            CameraPhysicalButton(
                label = if (controls.autodateEnabled) "DATE ON" else "DATE OFF",
                active = controls.autodateEnabled,
                activeColor = Color(0xFF8C4A22),
                onClick = { onUpdateControls { it.copy(autodateEnabled = !it.autodateEnabled) } }
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF141413))
                .border(3.dp, BrushedSilverDark, RoundedCornerShape(16.dp))
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            viewfinder(Modifier.fillMaxSize())
        }

        // Bottom: Zoom slider (38-105mm) + Shutter
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val mm = (38 + (controls.zoomFactor - 1f) * 44f).roundToInt()
                Text(
                    text = "ZOOM ${mm}mm",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = Color.White
                )
                Slider(
                    value = controls.zoomFactor,
                    onValueChange = { z -> onUpdateControls { it.copy(zoomFactor = z) } },
                    valueRange = 1.0f..2.5f,
                    colors = SliderDefaults.colors(thumbColor = ShutterRed, activeTrackColor = ShutterRed)
                )
            }
            RedCameraShutterButton(onClick = onShutter)
        }
    }
}

@Composable
fun PenHalfFrameBody(
    frameProgressCount: Int,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF1C1C1B))
    ) {
        // Classic Olympus Pen silver top plate
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(BrushedSilverLight, BrushedSilver)))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("NOMO-PEN", style = MaterialTheme.typography.titleLarge, color = Color(0xFF181817))
            Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF181817)) {
                Text(
                    text = "HALF-FRAME ${frameProgressCount + 1}/2",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LeatherTextureBackground(LeatherBlack, Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF10100F))
                    .border(3.dp, BrushedSilver, RoundedCornerShape(16.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("KODAK B/W • VERTICAL DIPTYCH", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFFA09E97))
            RedCameraShutterButton(onClick = onShutter)
        }
    }
}
