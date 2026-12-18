package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.film.FilmEffects
import com.example.model.AspectRatioOption
import com.example.model.CustomCameraMode
import com.example.model.CustomCameraProfile
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale
import kotlin.random.Random

private val CcBg = Color(0xFF10100F)
private val CcSurface = Color(0xFF181816)
private val CcBorder = Color(0xFF2B2B28)
private val CcText = Color(0xFFF2F2EE)
private val CcMuted = Color(0xFF8C8B84)
private val CcAccent = Color(0xFF7BE89A)
private val CcError = Color(0xFFFF6B5E)

@Composable
fun CreateCameraScreen(
    onSaveCamera: (CustomCameraProfile) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var name by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var defaultMode by remember { mutableStateOf(CustomCameraMode.BOTH) }
    var defaultRatio by remember { mutableStateOf(AspectRatioOption.RATIO_3_2) }
    var isMonochrome by remember { mutableStateOf(false) }
    var contrast by remember { mutableFloatStateOf(0.15f) }
    var saturation by remember { mutableFloatStateOf(0.05f) }
    var warmth by remember { mutableFloatStateOf(0.05f) }
    var tint by remember { mutableFloatStateOf(0.0f) }
    var shadowLift by remember { mutableFloatStateOf(0.02f) }
    var highlightRolloff by remember { mutableFloatStateOf(0.10f) }
    var grain by remember { mutableFloatStateOf(0.20f) }
    var vignette by remember { mutableFloatStateOf(0.25f) }
    var showNameError by remember { mutableStateOf(false) }

    val draftProfile = remember(
        name, subtitle, defaultMode, defaultRatio, isMonochrome,
        contrast, saturation, warmth, tint, shadowLift, highlightRolloff, grain, vignette
    ) {
        CustomCameraProfile(
            name = name,
            subtitle = subtitle,
            defaultMode = defaultMode,
            defaultRatio = defaultRatio,
            isMonochrome = isMonochrome,
            contrast = contrast,
            saturation = saturation,
            warmth = warmth,
            tint = tint,
            shadowLift = shadowLift,
            highlightRolloff = highlightRolloff,
            grain = grain,
            vignette = vignette
        )
    }

    val previewFilmProfile = remember(draftProfile) { draftProfile.toFilmStockProfile() }
    val previewColorMatrix = remember(previewFilmProfile) {
        ColorMatrix(FilmEffects.buildPreviewColorMatrix(previewFilmProfile, 0f).array)
    }
    val samplePreviewBitmap = remember { createPreviewSceneBitmap() }
    val grainOffsets = remember {
        val rng = Random(2026)
        List(260) {
            Triple(rng.nextFloat(), rng.nextFloat(), rng.nextBoolean())
        }
    }

    fun resetSliders() {
        isMonochrome = false
        contrast = 0.0f
        saturation = 0.0f
        warmth = 0.0f
        tint = 0.0f
        shadowLift = 0.02f
        highlightRolloff = 0.0f
        grain = 0.15f
        vignette = 0.20f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CcBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CcSurface)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("create_camera_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = CcText
                        )
                    }
                    Column {
                        Text(
                            text = "Create Camera",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CcText
                        )
                        Text(
                            text = "Custom identity & color character",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = CcMuted
                        )
                    }
                }

                IconButton(
                    onClick = ::resetSliders,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("create_camera_reset_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.RestartAlt,
                        contentDescription = "Reset sliders",
                        tint = CcMuted
                    )
                }
            }

            HorizontalDivider(color = CcBorder)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Real-time grading preview
                Surface(
                    color = CcSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CcBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LIVE CHARACTER PREVIEW",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = CcMuted
                            )
                            Text(
                                text = "${if (isMonochrome) "B&W" else "COLOR"} • ${defaultRatio.label}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = CcAccent
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(defaultRatio.ratio.coerceIn(0.6f, 2.0f), matchHeightConstraintsFirst = true)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, CcBorder, RoundedCornerShape(8.dp))
                            ) {
                                Image(
                                    bitmap = samplePreviewBitmap.asImageBitmap(),
                                    contentDescription = "Custom camera live preview",
                                    contentScale = ContentScale.Crop,
                                    colorFilter = ColorFilter.colorMatrix(previewColorMatrix),
                                    modifier = Modifier.fillMaxSize()
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    // Highlight rolloff / lift subtle feedback
                                    if (highlightRolloff > 0.05f) {
                                        drawRect(Color(0xFF1A1816).copy(alpha = highlightRolloff * 0.14f))
                                    } else if (highlightRolloff < -0.05f) {
                                        drawRect(Color.White.copy(alpha = (-highlightRolloff) * 0.10f))
                                    }
                                    // Live vignette preview
                                    if (vignette > 0.02f) {
                                        drawRect(
                                            brush = Brush.radialGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.Black.copy(alpha = (vignette * 0.72f).coerceIn(0f, 0.85f))
                                                ),
                                                center = Offset(size.width / 2f, size.height / 2f),
                                                radius = maxOf(size.width, size.height) * 0.65f
                                            )
                                        )
                                    }
                                    // Live grain preview
                                    if (grain > 0.02f) {
                                        val gAlpha = (grain * 0.24f).coerceIn(0f, 0.28f)
                                        grainOffsets.forEach { (gx, gy, light) ->
                                            drawCircle(
                                                color = if (light) Color.White.copy(alpha = gAlpha) else Color.Black.copy(alpha = gAlpha),
                                                radius = 1.dp.toPx() * (0.6f + grain * 0.8f),
                                                center = Offset(gx * size.width, gy * size.height)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Section 1: Camera Identity
                SectionCard(title = "CAMERA IDENTITY") {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it.take(24)
                            if (showNameError && it.isNotBlank()) showNameError = false
                        },
                        label = { Text("Camera Name", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                        placeholder = { Text("MY GR, STREET 400", color = CcMuted) },
                        singleLine = true,
                        isError = showNameError,
                        supportingText = if (showNameError) {
                            { Text("Enter a camera name", color = CcError, fontSize = 11.sp) }
                        } else null,
                        colors = textFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_camera_name_input")
                    )

                    OutlinedTextField(
                        value = subtitle,
                        onValueChange = { subtitle = it.take(40) },
                        label = { Text("Subtitle / Description", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                        placeholder = { Text("28mm Street Compact", color = CcMuted) },
                        singleLine = true,
                        colors = textFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_camera_subtitle_input")
                    )

                    Text(
                        text = "Default Mode",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = CcMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomCameraMode.entries.forEach { mode ->
                            SelectablePill(
                                label = mode.label,
                                selected = defaultMode == mode,
                                onClick = { defaultMode = mode },
                                testTag = "create_mode_${mode.name.lowercase()}"
                            )
                        }
                    }

                    Text(
                        text = "Default Aspect Ratio",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = CcMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomCameraProfile.SUPPORTED_RATIOS.forEach { ratio ->
                            SelectablePill(
                                label = ratio.label,
                                selected = defaultRatio == ratio,
                                onClick = { defaultRatio = ratio },
                                testTag = "create_ratio_${ratio.label}"
                            )
                        }
                    }
                }

                // Section 2: Custom Character
                SectionCard(title = "CUSTOM CHARACTER") {
                    Text(
                        text = "Tone Base",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = CcMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectablePill(
                            label = "Color",
                            selected = !isMonochrome,
                            onClick = { isMonochrome = false },
                            testTag = "create_tone_color"
                        )
                        SelectablePill(
                            label = "B&W",
                            selected = isMonochrome,
                            onClick = { isMonochrome = true },
                            testTag = "create_tone_bw"
                        )
                    }

                    CharacterSlider("Contrast", contrast, -1f..1f, "%+.2f", onValueChange = { contrast = it }, tag = "slider_contrast")
                    CharacterSlider(
                        label = "Saturation",
                        value = if (isMonochrome) 0f else saturation,
                        range = -1f..1f,
                        format = "%+.2f",
                        enabled = !isMonochrome,
                        onValueChange = { saturation = it },
                        tag = "slider_saturation"
                    )
                    CharacterSlider("Warmth / Temp", warmth, -1f..1f, "%+.2f", onValueChange = { warmth = it }, tag = "slider_warmth")
                    CharacterSlider("Tint (G / M)", tint, -1f..1f, "%+.2f", onValueChange = { tint = it }, tag = "slider_tint")
                    CharacterSlider("Shadows / Lift", shadowLift, 0f..0.2f, "%.2f", onValueChange = { shadowLift = it }, tag = "slider_shadows")
                    CharacterSlider("Highlights Roll-off", highlightRolloff, -1f..1f, "%+.2f", onValueChange = { highlightRolloff = it }, tag = "slider_highlights")
                    CharacterSlider("Film Grain", grain, 0f..1f, "%.2f", onValueChange = { grain = it }, tag = "slider_grain")
                    CharacterSlider("Vignette", vignette, 0f..1f, "%.2f", onValueChange = { vignette = it }, tag = "slider_vignette")
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            // Bottom Save CTA
            Surface(
                color = CcSurface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    HorizontalDivider(color = CcBorder)
                    Button(
                        onClick = {
                            if (name.isBlank()) {
                                showNameError = true
                            } else {
                                onSaveCamera(draftProfile.normalized())
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CcText,
                            contentColor = CcBg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(50.dp)
                            .testTag("save_custom_camera_btn")
                    ) {
                        Text(
                            text = "Save Camera",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = CcSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CcBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = CcAccent,
                letterSpacing = 1.2.sp
            )
            content()
        }
    }
}

@Composable
private fun SelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) CcText else CcBg,
        border = BorderStroke(1.dp, if (selected) CcText else CcBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) CcBg else CcMuted,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun CharacterSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    tag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = if (enabled) CcText else CcMuted.copy(alpha = 0.45f)
            )
            Text(
                text = String.format(Locale.US, format, value),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = if (enabled) CcAccent else CcMuted.copy(alpha = 0.45f)
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = CcAccent,
                activeTrackColor = CcAccent,
                inactiveTrackColor = CcBorder,
                disabledThumbColor = CcMuted,
                disabledActiveTrackColor = CcBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}

@Composable
private fun textFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = CcText,
    unfocusedTextColor = CcText,
    focusedBorderColor = CcAccent,
    unfocusedBorderColor = CcBorder,
    focusedLabelColor = CcAccent,
    unfocusedLabelColor = CcMuted,
    cursorColor = CcAccent,
    focusedContainerColor = CcBg,
    unfocusedContainerColor = CcBg,
    errorBorderColor = CcError
)

private fun createPreviewSceneBitmap(): Bitmap {
    val w = 640
    val h = 420
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)

    // Vibrant street daylight-to-golden sky
    val sky = Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, h * 0.62f,
            intArrayOf(
                AndroidColor.rgb(38, 102, 168),
                AndroidColor.rgb(112, 168, 212),
                AndroidColor.rgb(245, 208, 146)
            ),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sky)

    // Buildings
    c.drawRect(0f, h * 0.44f, w * 0.24f, h.toFloat(), Paint().apply { color = AndroidColor.rgb(42, 46, 52) })
    c.drawRect(w * 0.72f, h * 0.38f, w.toFloat(), h.toFloat(), Paint().apply { color = AndroidColor.rgb(54, 52, 48) })

    // Greenery
    c.drawCircle(w * 0.34f, h * 0.62f, 58f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(58, 118, 66) })
    c.drawCircle(w * 0.62f, h * 0.64f, 52f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(46, 98, 56) })

    // Street & crosswalk
    c.drawRect(0f, h * 0.70f, w.toFloat(), h.toFloat(), Paint().apply { color = AndroidColor.rgb(36, 36, 38) })
    val stripePaint = Paint().apply { color = AndroidColor.rgb(232, 228, 218) }
    for (i in 0..4) {
        c.drawRect(w * (0.14f + i * 0.16f), h * 0.80f, w * (0.24f + i * 0.16f), h * 0.86f, stripePaint)
    }

    // Warm subject accent (red/yellow sign + skin tone)
    c.drawRoundRect(w * 0.41f, h * 0.42f, w * 0.59f, h * 0.72f, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(206, 58, 48) })
    c.drawCircle(w * 0.50f, h * 0.33f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(232, 186, 152) })
    c.drawCircle(w * 0.84f, h * 0.24f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(255, 220, 88) })

    return bmp
}
