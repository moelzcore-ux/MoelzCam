package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@Composable
fun Wide17Body(
    spec: CameraSpec,
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(LeatherBlack, Modifier.fillMaxSize())

        // Iconic dual vertical red stripes (PRD 8A.1)
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 42.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(modifier = Modifier.width(10.dp).fillMaxSize().background(ShutterRed))
            Box(modifier = Modifier.width(10.dp).fillMaxSize().background(ShutterRed))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top nameplate + MX & Format switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Wide 17",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Text(
                        text = "NOMOGON 17mm 1:4.5",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = Color(0xFFA8A69E)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CameraPhysicalButton(
                        label = if (controls.mxDoubleExposure) "MX ON" else "MX",
                        active = controls.mxDoubleExposure,
                        onClick = { onUpdateControls { it.copy(mxDoubleExposure = !it.mxDoubleExposure) } },
                        modifier = Modifier.testTag("wide17_mx_btn")
                    )
                    val ratioLabel = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }.label
                    CameraPhysicalButton(
                        label = ratioLabel,
                        active = true,
                        activeColor = Color(0xFF343431),
                        onClick = {
                            onUpdateControls {
                                it.copy(selectedRatioIndex = (it.selectedRatioIndex + 1) % spec.ratios.size)
                            }
                        },
                        modifier = Modifier.testTag("wide17_format_btn")
                    )
                }
            }

            // Center square lens housing with live viewfinder
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF222220))
                    .border(3.dp, Color(0xFF3E3E3A), RoundedCornerShape(22.dp))
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }

            // Bottom controls: Flash left, Shutter right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { onUpdateControls { it.copy(flashEnabled = !it.flashEnabled) } },
                    shape = CircleShape,
                    color = if (controls.flashEnabled) ShutterRed else Color(0xFF2B2B28),
                    border = BorderStroke(2.dp, BrushedSilverDark),
                    modifier = Modifier.size(50.dp).minimumInteractiveComponentSize()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.FlashOn,
                            contentDescription = "Flash",
                            tint = Color.White
                        )
                    }
                }

                Text(
                    text = "X-PRO SLIDE • ${spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }.label}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = Color(0xFFA09E97)
                )

                RedCameraShutterButton(onClick = onShutter)
            }
        }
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(ChampagneSilver, BrushedSilverDark, ChampagneSilver))
            )
    ) {
        // Top champagne rangefinder plate
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "NOMO Range 67",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF1F1E1B)
                )
                Text(
                    text = "マミヤ 6×7 • VISION3 500T",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = Color(0xFF4A4842)
                )
            }
            RotaryEvDial(
                evStep = controls.evStep,
                onCycleEv = {
                    val steps = listOf(-2f, -1f, 0f, 1f, 2f)
                    val next = steps[(steps.indexOfFirst { it == controls.evStep }.takeIf { it >= 0 } ?: 2).plus(1) % steps.size]
                    onUpdateControls { it.copy(evStep = next) }
                }
            )
        }

        // Leather middle wrap + square 6x7 lens barrel + Portrait/Landscape & Swirly Bokeh switches
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LeatherTextureBackground(LeatherBlack, Modifier.fillMaxSize())
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF151514))
                        .border(3.dp, ChampagneSilver, RoundedCornerShape(16.dp))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }

                // Tactile optical toggles on leather grip: Portrait/Landscape + Helios Swirly Bokeh ON/OFF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isLandscape = controls.selectedRatioIndex == 1
                    CameraPhysicalButton(
                        label = if (isLandscape) "LANDSCAPE 7:6" else "PORTRAIT 6:7",
                        active = isLandscape,
                        activeColor = Color(0xFF285060),
                        onClick = {
                            onUpdateControls {
                                val nextIdx = if (it.selectedRatioIndex == 0) 1 else 0
                                it.copy(selectedRatioIndex = nextIdx)
                            }
                        },
                        modifier = Modifier.testTag("m7_orientation_btn")
                    )

                    CameraPhysicalButton(
                        label = if (controls.swirlyBokehEnabled) "SWIRLY ON • f/2" else "SWIRLY OFF",
                        active = controls.swirlyBokehEnabled,
                        activeColor = BrassGoldDark,
                        onClick = {
                            onUpdateControls { it.copy(swirlyBokehEnabled = !it.swirlyBokehEnabled) }
                        },
                        modifier = Modifier.testTag("m7_swirly_btn")
                    )
                }
            }
        }

        // Bottom champagne plate: Film advance lever + mode readout + Shutter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CameraPhysicalButton(
                label = "WIND (${controls.filmAdvanceCount})",
                active = false,
                onClick = { onUpdateControls { it.copy(filmAdvanceCount = it.filmAdvanceCount + 1) } }
            )
            Text(
                text = if (controls.swirlyBokehEnabled) "HELIOS 44-2 • 500T" else "6×7 • VISION3 500T",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = Color(0xFF3E3C37)
            )
            RedCameraShutterButton(onClick = onShutter)
        }
    }
}

@Composable
fun Camera67Body(
    spec: CameraSpec,
    controls: CameraControlState,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutter: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LeatherTextureBackground(Color(0xFF181817), Modifier.fillMaxSize())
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
                    Text("67", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text("6×7 MEDIUM FORMAT", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = Color(0xFF9E9C94))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CameraPhysicalButton(
                        label = if (controls.portraitMode) "PORTRAIT ON" else "PORTRAIT",
                        active = controls.portraitMode,
                        onClick = { onUpdateControls { it.copy(portraitMode = !it.portraitMode) } }
                    )
                    CameraPhysicalButton(
                        label = if (controls.quadStitchMode) "4-IN-1 ON" else "4-IN-1",
                        active = controls.quadStitchMode,
                        onClick = { onUpdateControls { it.copy(quadStitchMode = !it.quadStitchMode) } }
                    )
                }
            }

            // Big circular lens housing
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF10100F))
                    .border(4.dp, Color(0xFF42423E), RoundedCornerShape(24.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                viewfinder(Modifier.fillMaxSize())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (controls.quadStitchMode) "4 EXPOSURES → 1 FRAME" else "SINGLE 6×7 FRAME",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = Color(0xFFA8A69E)
                )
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
