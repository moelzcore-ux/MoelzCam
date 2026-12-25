package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.film.FilmRollCatalog
import com.example.model.AspectRatioOption
import com.example.model.CameraControlState
import com.example.model.CameraSpec
import com.example.model.CustomCameraMode
import com.example.model.CustomCameraProfile
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ShutterRed
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val GrPhosphorGreen = Color(0xFF4ADE80)
private val GrBevelMetal = Color(0xFF242629)
private val GrMetalEdgeHighlight = Color(0xFF3E4248)
private val GrRecessedBg = Color(0xE0101113)
private val GrRecessedDeep = Color(0xFF090A0B)
private val GrChipIdle = Color(0xFF191B1E)
private val GrChipActiveGreenBg = Color(0xFF122319)
private val GrTextPrimary = Color(0xFFF3F3EF)
private val GrTextMuted = Color(0xFFA0A3A8)
private val GrTextDim = Color(0xFF606469)

private enum class GrAdjDialMode { EV, ZOOM, SAT, CON, SHD }

private fun formatGrTuneLabel(prefix: String, value: Int, disabled: Boolean = false): String = when {
    disabled -> "$prefix --"
    value > 0 -> "$prefix +$value"
    value < 0 -> "$prefix $value"
    else -> "$prefix 0"
}

/**
 * Skeuomorphic minimalist matte-magnesium body for Ricoh GR Digital ("GR D")
 * and user-created custom cameras on full-bleed 19.5:9 displays (Samsung Galaxy S25 Ultra).
 *
 * Uses sliced assets in `res/drawable-nodpi/`:
 * - `bg_grd_body.jpg`: textured matte black magnesium body (full bleed)
 * - `btn_grd_shutter.png`: machined gunmetal concave shutter button
 * - `btn_grd_slider_knob.png`: knurled metal dial thumb for the ADJ EV/ZOOM track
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
    satValue: Int = controls.grSatLevel,
    conValue: Int = controls.grConLevel,
    shdValue: Int = controls.grShdLevel,
    minZoomRatio: Float = 1.0f,
    maxZoomRatio: Float = 5.0f,
    isBokehActive: Boolean = false,
    developingCount: Int = 0,
    onBack: () -> Unit = {},
    onImportMedia: () -> Unit = {},
    onSwitchCamera: () -> Unit = {},
    onOpenGallery: () -> Unit = {},
    showTopBar: Boolean = true,
    onSelectVideoMode: (Boolean) -> Unit,
    onEvPreviewChange: (Float) -> Unit = {},
    onEvCommit: ((Float) -> Unit)? = null,
    onZoomPreviewChange: (Float) -> Unit = {},
    onZoomCommit: ((Float) -> Unit)? = null,
    onSatPreviewChange: (Int) -> Unit = {},
    onSatCommit: ((Int) -> Unit)? = null,
    onConPreviewChange: (Int) -> Unit = {},
    onConCommit: ((Int) -> Unit)? = null,
    onShdPreviewChange: (Int) -> Unit = {},
    onShdCommit: ((Int) -> Unit)? = null,
    onUpdateControls: ((CameraControlState) -> CameraControlState) -> Unit,
    onShutterPhoto: () -> Unit,
    onToggleVideoRecord: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isCustom = customProfile != null
    val allowedMode = customProfile?.defaultMode ?: CustomCameraMode.BOTH
    val canSwitchMode = allowedMode == CustomCameraMode.BOTH
    val effectiveVideoMode = when (allowedMode) {
        CustomCameraMode.PHOTO -> false
        CustomCameraMode.VIDEO -> true
        CustomCameraMode.BOTH -> isVideoMode
    }
    val rolls = remember(spec.id) { FilmRollCatalog.rollsForCamera(spec.id) }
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

    val evNormalized = if (abs(evValue) < 0.05f) 0f else evValue.coerceIn(-2.0f, 2.0f)
    val evFormatted = String.format(Locale.US, "%+.1f EV", evNormalized)
    val zoomFormatted = String.format(Locale.US, "%.1fx", animatedZoomReadout)
    val activeRatio = spec.ratios.getOrElse(controls.selectedRatioIndex) { spec.ratios.first() }
    val isRecording = recordingSeconds != null
    var adjMode by remember(spec.id) { mutableStateOf(GrAdjDialMode.EV) }

    val commitEv: (Float) -> Unit = { next ->
        val clamped = ((next * 10f).roundToInt() / 10f).coerceIn(-2.0f, 2.0f)
        if (onEvCommit != null) onEvCommit(clamped) else onUpdateControls { it.copy(evStep = clamped) }
    }
    val commitZoom: (Float) -> Unit = { next ->
        val clamped = ((next * 10f).roundToInt() / 10f).coerceIn(safeMinZoom, safeMaxZoom)
        if (onZoomCommit != null) onZoomCommit(clamped) else onUpdateControls { it.copy(zoomFactor = clamped) }
    }

    val resetEv = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onEvPreviewChange(0f)
        commitEv(0f)
    }

    val enableGrTuning = !isCustom && spec.id == "gr-d"
    val isHcbwMode = enableGrTuning && controls.filmRollId == "hcbw"
    val clampedSat = satValue.coerceIn(-5, 5)
    val clampedCon = conValue.coerceIn(-5, 5)
    val clampedShd = shdValue.coerceIn(-5, 5)

    val commitSat: (Int) -> Unit = { next ->
        val clamped = next.coerceIn(-5, 5)
        if (onSatCommit != null) onSatCommit(clamped) else onUpdateControls { it.copy(grSatLevel = clamped) }
    }
    val commitCon: (Int) -> Unit = { next ->
        val clamped = next.coerceIn(-5, 5)
        if (onConCommit != null) onConCommit(clamped) else onUpdateControls { it.copy(grConLevel = clamped) }
    }
    val commitShd: (Int) -> Unit = { next ->
        val clamped = next.coerceIn(-5, 5)
        if (onShdCommit != null) onShdCommit(clamped) else onUpdateControls { it.copy(grShdLevel = clamped) }
    }
    val resetSat = {
        if (!isHcbwMode) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSatPreviewChange(0)
            commitSat(0)
        }
    }
    val resetCon = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onConPreviewChange(0)
        commitCon(0)
    }
    val resetShd = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onShdPreviewChange(0)
        commitShd(0)
    }
    val tabScrollState = rememberScrollState()

    val activeRoll = remember(spec.id, controls.filmRollId) {
        FilmRollCatalog.resolveRoll(spec.id, controls.filmRollId)
    }
    val toneShortLabel = when {
        isCustom -> if (customProfile!!.isMonochrome) "CUSTOM B&W" else "CUSTOM CLR"
        controls.filmRollId == "hcbw" -> "HC-BW"
        else -> "POS"
    }
    val toneSubLabel = when {
        isCustom -> customProfile!!.subtitle
        controls.filmRollId == "hcbw" -> "Hi-Contrast B&W"
        else -> activeRoll?.name ?: "Positive Film"
    }
    val bokehActive = !effectiveVideoMode && controls.portraitMode && isBokehActive

    // Ratio choices for Baris 1 (strictly 3:2, 4:3, 4:5, 1:1 per GR D spec, mapped to spec.ratios indices)
    val desiredRatioLabels = listOf(
        AspectRatioOption.RATIO_3_2.label,
        AspectRatioOption.RATIO_4_3.label,
        AspectRatioOption.RATIO_4_5.label,
        AspectRatioOption.RATIO_1_1.label
    )
    val ratioEntries = remember(spec.ratios) {
        val matched = spec.ratios.mapIndexedNotNull { idx, opt ->
            if (opt.label in desiredRatioLabels) idx to opt else null
        }
        if (matched.isNotEmpty()) matched else spec.ratios.take(4).mapIndexed { idx, opt -> idx to opt }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed textured matte black magnesium body (19.5:9 S25 Ultra)
        Image(
            painter = painterResource(id = R.drawable.bg_grd_body),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle vertical vignette scrim so typography and fine hairlines stay crisp over leather grain
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xA6070809),
                        0.18f to Color(0x4D08090A),
                        0.68f to Color(0x3D08090A),
                        1.0f to Color(0xCC060708)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (showTopBar) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. TOP BAR + THIN HUD STATUS STRIP
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showTopBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onBack()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("camera_top_library_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_camera_library),
                                    tint = GrTextPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = if (isCustom) customProfile!!.name.uppercase() else "GR D",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.6.sp,
                                    color = GrTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = toneSubLabel,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = GrTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            IconButton(
                                onClick = onImportMedia,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("import_photo_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddPhotoAlternate,
                                    contentDescription = stringResource(R.string.cd_import_photo),
                                    tint = GrTextPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSwitchCamera()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("flip_camera_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FlipCameraAndroid,
                                    contentDescription = stringResource(R.string.cd_flip_camera),
                                    tint = GrTextPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = onOpenGallery,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("camera_top_gallery_btn")
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (developingCount > 0) {
                                            Badge(containerColor = ShutterRed, contentColor = Color.White) {
                                                Text(
                                                    text = developingCount.toString(),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PhotoLibrary,
                                        contentDescription = stringResource(R.string.cd_gallery),
                                        tint = GrTextPrimary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Thin HUD Status Strip directly above viewfinder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Compact Tone Keycap Pill (tappable for POS / HC-BW quick toggle)
                        Surface(
                            onClick = {
                                if (!isCustom && rolls.size >= 2) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val nextRollId = if (controls.filmRollId == "hcbw") "pos" else "hcbw"
                                    onUpdateControls { it.copy(filmRollId = nextRollId) }
                                }
                            },
                            enabled = !isCustom && rolls.size >= 2,
                            shape = RoundedCornerShape(5.dp),
                            color = GrRecessedBg,
                            border = BorderStroke(
                                1.dp,
                                if (controls.filmRollId == "hcbw" && !isCustom) GrMetalEdgeHighlight else GrBevelMetal
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .semantics { contentDescription = "Toggle GR D film tone" }
                                .testTag("grd_tone_hud_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(if (controls.filmRollId == "hcbw" && !isCustom) GrTextPrimary else GrPhosphorGreen)
                                )
                                Text(
                                    text = toneShortLabel,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                    color = GrTextPrimary
                                )
                            }
                        }

                        // Compact Hardware BOKEH Status Pill (no software bokeh fallback)
                        val pillBg = if (bokehActive) GrChipActiveGreenBg else GrRecessedBg
                        val pillBorder = if (bokehActive) GrPhosphorGreen.copy(alpha = 0.85f) else GrBevelMetal
                        val pillDot = if (bokehActive) GrPhosphorGreen else GrTextDim.copy(alpha = 0.6f)
                        val pillTextColor = if (bokehActive) GrPhosphorGreen else GrTextMuted
                        val pillLabel = if (bokehActive) "HW BOKEH" else "BOKEH"
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = pillBg,
                            border = BorderStroke(1.dp, pillBorder),
                            modifier = Modifier.testTag("grd_bokeh_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(pillDot)
                                )
                                Text(
                                    text = pillLabel,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    fontWeight = if (bokehActive) FontWeight.Bold else FontWeight.Medium,
                                    letterSpacing = 0.6.sp,
                                    color = pillTextColor
                                )
                            }
                        }
                    }

                    // Dynamic monospace status readout: "4:5 • 1.0x • +0.0 EV"
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(5.dp))
                            .clickable { resetEv() }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .semantics { contentDescription = "HUD readout. Tap to reset EV to 0.0" }
                            .testTag("grd_ev_top_reset"),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            text = "${activeRatio.label} • $zoomFormatted • $evFormatted",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp,
                            color = if (evNormalized != 0f) GrPhosphorGreen else GrTextPrimary.copy(alpha = 0.90f),
                            maxLines = 1
                        )
                    }
                }
            }

            // 2. SPACIOUS VIEWFINDER (Default 4:5 portrait street format, machined 1.5.dp metal bezel)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(elevation = 10.dp, shape = RoundedCornerShape(8.dp), clip = false)
                        .clip(RoundedCornerShape(8.dp))
                        .background(GrRecessedDeep)
                        .border(1.5.dp, GrBevelMetal, RoundedCornerShape(8.dp))
                        .drawWithContent {
                            drawContent()
                            // Subtle inner shadow + top metallic rim highlight for machined frame depth
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.42f),
                                    0.03f to Color.Transparent,
                                    0.97f to Color.Transparent,
                                    1.0f to Color.Black.copy(alpha = 0.36f)
                                )
                            )
                            drawLine(
                                color = Color.White.copy(alpha = 0.09f),
                                start = Offset(10f, 1.5f),
                                end = Offset(size.width - 10f, 1.5f),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                        .padding(2.dp)
                ) {
                    viewfinder(Modifier.fillMaxSize())
                }
            }

            // 3. COMPACT CONTROL DECK (STRICTLY MAX 2 ROWS BELOW VIEWFINDER)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // ROW 1: Unified Recessed Metal Strip -> PORT / LAND | 3:2  4:3  4:5  1:1
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GrRecessedBg,
                    border = BorderStroke(1.dp, GrBevelMetal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(4.dp, RoundedCornerShape(10.dp), clip = false)
                        .testTag("grd_row1_strip")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF0A0B0C), Color(0xFF15171A))
                                )
                            )
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Left: PORT / LAND toggle switch
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf(true to "PORT", false to "LAND").forEach { (isPortrait, label) ->
                                val selected = controls.portraitMode == isPortrait
                                val bgColor by animateColorAsState(
                                    targetValue = when {
                                        selected && isPortrait -> GrChipActiveGreenBg
                                        selected -> Color(0xFF23262B)
                                        else -> Color.Transparent
                                    },
                                    label = "grd_port_land_bg"
                                )
                                val borderColor by animateColorAsState(
                                    targetValue = when {
                                        selected && isPortrait -> GrPhosphorGreen
                                        selected -> GrMetalEdgeHighlight
                                        else -> Color.Transparent
                                    },
                                    label = "grd_port_land_border"
                                )
                                val textColor by animateColorAsState(
                                    targetValue = when {
                                        selected && isPortrait -> GrPhosphorGreen
                                        selected -> GrTextPrimary
                                        else -> GrTextMuted
                                    },
                                    label = "grd_port_land_fg"
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(bgColor)
                                        .border(1.dp, borderColor, RoundedCornerShape(7.dp))
                                        .clickable(
                                            enabled = !isRecording,
                                            role = Role.RadioButton
                                        ) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateControls { it.copy(portraitMode = isPortrait) }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                        .testTag("grd_orient_${if (isPortrait) "portrait" else "landscape"}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        letterSpacing = 0.5.sp,
                                        color = textColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Subtle vertical machined separator
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(GrBevelMetal)
                        )

                        // Right: Segmented Ratio Selector (3:2, 4:3, 4:5, 1:1)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            ratioEntries.forEach { (idx, ratio) ->
                                val selected = idx == controls.selectedRatioIndex
                                val bgColor by animateColorAsState(
                                    targetValue = if (selected) GrChipActiveGreenBg else Color.Transparent,
                                    label = "grd_ratio_bg"
                                )
                                val borderColor by animateColorAsState(
                                    targetValue = if (selected) GrPhosphorGreen else Color.Transparent,
                                    label = "grd_ratio_border"
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(bgColor)
                                        .border(1.dp, borderColor, RoundedCornerShape(7.dp))
                                        .clickable(role = Role.RadioButton) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateControls { it.copy(selectedRatioIndex = idx) }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 7.dp)
                                        .testTag("grd_ratio_${ratio.label}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ratio.label,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) GrPhosphorGreen else GrTextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // ROW 2: ADJ Dial / Analog Track (EV | ZOOM | SAT | CON | SHD tabs + machined slider knob + readout)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GrRecessedBg,
                    border = BorderStroke(1.dp, GrBevelMetal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(4.dp, RoundedCornerShape(10.dp), clip = false)
                        .testTag("grd_sliders_panel")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF0A0B0C), Color(0xFF15171A))
                                )
                            )
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val dialTabs = if (enableGrTuning) {
                            listOf(
                                GrAdjDialMode.EV to "EV",
                                GrAdjDialMode.ZOOM to "ZOOM",
                                GrAdjDialMode.SAT to "SAT",
                                GrAdjDialMode.CON to "CON",
                                GrAdjDialMode.SHD to "SHD"
                            )
                        } else {
                            listOf(
                                GrAdjDialMode.EV to "EV",
                                GrAdjDialMode.ZOOM to "ZOOM"
                            )
                        }

                        // Compact horizontally scrollable ADJ pill selector
                        Row(
                            modifier = (if (enableGrTuning) {
                                Modifier
                                    .weight(0.38f)
                                    .horizontalScroll(tabScrollState)
                            } else {
                                Modifier
                            }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            dialTabs.forEach { (mode, label) ->
                                val selected = adjMode == mode
                                val isDisabledSat = mode == GrAdjDialMode.SAT && isHcbwMode
                                val isModified = when (mode) {
                                    GrAdjDialMode.EV -> evNormalized != 0f
                                    GrAdjDialMode.ZOOM -> clampedZoomTarget > 1.05f
                                    GrAdjDialMode.SAT -> !isHcbwMode && clampedSat != 0
                                    GrAdjDialMode.CON -> clampedCon != 0
                                    GrAdjDialMode.SHD -> clampedShd != 0
                                }
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .alpha(if (isDisabledSat) 0.40f else 1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (selected) Color(0xFF23262B) else Color.Transparent)
                                        .border(
                                            1.dp,
                                            if (selected) GrMetalEdgeHighlight else Color.Transparent,
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clickable(role = Role.Tab) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            adjMode = mode
                                        }
                                        .padding(horizontal = 6.dp, vertical = 7.dp)
                                        .semantics {
                                            contentDescription = if (isDisabledSat) {
                                                "$label tab (disabled in HC-BW monochrome mode)"
                                            } else {
                                                "$label control tab"
                                            }
                                        }
                                        .testTag("grd_adj_tab_${label.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 8.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            letterSpacing = 0.4.sp,
                                            color = when {
                                                isDisabledSat -> GrTextDim
                                                selected -> GrTextPrimary
                                                isModified -> GrPhosphorGreen.copy(alpha = 0.85f)
                                                else -> GrTextDim
                                            },
                                            maxLines = 1
                                        )
                                        if (isModified && !selected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(GrPhosphorGreen)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Subtle vertical machined separator
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(GrBevelMetal)
                        )

                        // Slider + live readout area (fluid width for S25 Ultra 19.5:9 & larger screens)
                        Row(
                            modifier = Modifier.weight(if (enableGrTuning) 0.62f else 1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            when (adjMode) {
                                GrAdjDialMode.EV -> {
                                    GrAnalogDialSlider(
                                        value = evNormalized,
                                        valueRange = -2.0f..2.0f,
                                        centerTickFraction = 0.5f,
                                        tickCount = 17,
                                        highlightActive = evNormalized != 0f,
                                        testTag = "grd_ev_horiz_slider",
                                        contentDescription = "Exposure compensation dial",
                                        onValueChange = { raw ->
                                            val snapped = ((raw * 10f).roundToInt() / 10f).coerceIn(-2.0f, 2.0f)
                                            onEvPreviewChange(snapped)
                                        },
                                        onValueChangeFinished = { finalVal ->
                                            commitEv(finalVal)
                                        },
                                        onDoubleTap = { resetEv() },
                                        modifier = Modifier.weight(1f)
                                    )

                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (evNormalized != 0f) GrChipActiveGreenBg else GrChipIdle)
                                            .border(
                                                1.dp,
                                                if (evNormalized != 0f) GrPhosphorGreen else GrBevelMetal,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .clickable { resetEv() }
                                            .padding(horizontal = 7.dp, vertical = 7.dp)
                                            .semantics { contentDescription = "Reset exposure compensation to 0.0 EV" }
                                            .testTag("grd_ev_reset_btn"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = evFormatted,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (evNormalized != 0f) GrPhosphorGreen else GrTextMuted,
                                            maxLines = 1
                                        )
                                    }
                                }

                                GrAdjDialMode.ZOOM -> {
                                    GrAnalogDialSlider(
                                        value = clampedZoomTarget,
                                        valueRange = safeMinZoom..safeMaxZoom,
                                        centerTickFraction = null,
                                        tickCount = 13,
                                        highlightActive = clampedZoomTarget > 1.02f,
                                        testTag = "grd_zoom_slider",
                                        contentDescription = "Zoom dial",
                                        onValueChange = { raw ->
                                            val snapped = ((raw * 10f).roundToInt() / 10f).coerceIn(safeMinZoom, safeMaxZoom)
                                            onZoomPreviewChange(snapped)
                                        },
                                        onValueChangeFinished = { finalVal ->
                                            commitZoom(finalVal)
                                        },
                                        onDoubleTap = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val base = 1.0f.coerceIn(safeMinZoom, safeMaxZoom)
                                            onZoomPreviewChange(base)
                                            commitZoom(base)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (enableGrTuning) {
                                        // Compact zoom chip: tap cycles 1x -> 2x -> 3x -> 1x
                                        val isZoomActive = clampedZoomTarget > 1.05f
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (isZoomActive) GrChipActiveGreenBg else GrChipIdle)
                                                .border(
                                                    1.dp,
                                                    if (isZoomActive) GrPhosphorGreen else GrBevelMetal,
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    val nextPreset = when {
                                                        clampedZoomTarget < 1.8f && safeMaxZoom >= 2.0f -> 2.0f
                                                        clampedZoomTarget < 2.8f && safeMaxZoom >= 3.0f -> 3.0f
                                                        else -> 1.0f
                                                    }.coerceIn(safeMinZoom, safeMaxZoom)
                                                    onZoomPreviewChange(nextPreset)
                                                    commitZoom(nextPreset)
                                                }
                                                .padding(horizontal = 8.dp, vertical = 7.dp)
                                                .semantics { contentDescription = "Cycle zoom preset" }
                                                .testTag("grd_zoom_cycle_btn"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = zoomFormatted,
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isZoomActive) GrPhosphorGreen else GrTextMuted,
                                                maxLines = 1
                                            )
                                        }
                                    } else {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            listOf(1f, 2f, 3f).forEach { preset ->
                                                val supported = preset <= safeMaxZoom + 0.05f && preset >= safeMinZoom - 0.05f
                                                val isPresetActive = abs(clampedZoomTarget - preset) < 0.14f
                                                val label = "${preset.toInt()}x"
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(
                                                            when {
                                                                !supported -> Color.Transparent
                                                                isPresetActive -> GrChipActiveGreenBg
                                                                else -> GrChipIdle
                                                            }
                                                        )
                                                        .border(
                                                            1.dp,
                                                            when {
                                                                !supported -> GrBevelMetal.copy(alpha = 0.4f)
                                                                isPresetActive -> GrPhosphorGreen
                                                                else -> GrBevelMetal
                                                            },
                                                            RoundedCornerShape(6.dp)
                                                        )
                                                        .clickable(enabled = supported) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            val target = preset.coerceIn(safeMinZoom, safeMaxZoom)
                                                            onZoomPreviewChange(target)
                                                            commitZoom(target)
                                                        }
                                                        .padding(horizontal = 7.dp, vertical = 7.dp)
                                                        .testTag("grd_zoom_preset_$label"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = label,
                                                        fontFamily = JetBrainsMonoFamily,
                                                        fontSize = 9.sp,
                                                        fontWeight = if (isPresetActive) FontWeight.Bold else FontWeight.Medium,
                                                        color = when {
                                                            !supported -> GrTextDim
                                                            isPresetActive -> GrPhosphorGreen
                                                            else -> GrTextMuted
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                GrAdjDialMode.SAT, GrAdjDialMode.CON, GrAdjDialMode.SHD -> {
                                    val prefix = when (adjMode) {
                                        GrAdjDialMode.SAT -> "SAT"
                                        GrAdjDialMode.CON -> "CON"
                                        else -> "SHD"
                                    }
                                    val currentVal = when (adjMode) {
                                        GrAdjDialMode.SAT -> clampedSat
                                        GrAdjDialMode.CON -> clampedCon
                                        else -> clampedShd
                                    }
                                    val sliderEnabled = !(adjMode == GrAdjDialMode.SAT && isHcbwMode)
                                    val onPreviewInt: (Int) -> Unit = when (adjMode) {
                                        GrAdjDialMode.SAT -> onSatPreviewChange
                                        GrAdjDialMode.CON -> onConPreviewChange
                                        else -> onShdPreviewChange
                                    }
                                    val onCommitInt: (Int) -> Unit = when (adjMode) {
                                        GrAdjDialMode.SAT -> commitSat
                                        GrAdjDialMode.CON -> commitCon
                                        else -> commitShd
                                    }
                                    val onResetInt: () -> Unit = when (adjMode) {
                                        GrAdjDialMode.SAT -> resetSat
                                        GrAdjDialMode.CON -> resetCon
                                        else -> resetShd
                                    }
                                    val displayVal = if (sliderEnabled) currentVal else 0
                                    val readoutText = formatGrTuneLabel(prefix, displayVal, disabled = !sliderEnabled)
                                    val isActive = sliderEnabled && currentVal != 0

                                    GrAnalogDialSlider(
                                        value = displayVal.toFloat(),
                                        valueRange = -5.0f..5.0f,
                                        centerTickFraction = 0.5f,
                                        tickCount = 11,
                                        highlightActive = isActive,
                                        enabled = sliderEnabled,
                                        testTag = "grd_${prefix.lowercase()}_slider",
                                        contentDescription = if (sliderEnabled) {
                                            "$prefix dial from minus 5 to plus 5. Double-tap to reset to 0."
                                        } else {
                                            "Saturation disabled in HC-BW monochrome mode"
                                        },
                                        onValueChange = { raw ->
                                            val snapped = raw.roundToInt().coerceIn(-5, 5)
                                            onPreviewInt(snapped)
                                        },
                                        onValueChangeFinished = { finalVal ->
                                            onCommitInt(finalVal.roundToInt().coerceIn(-5, 5))
                                        },
                                        onDoubleTap = if (sliderEnabled) onResetInt else null,
                                        modifier = Modifier.weight(1f)
                                    )

                                    // Clean readout chip with double-tap reset to 0
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .alpha(if (sliderEnabled) 1f else 0.45f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isActive) GrChipActiveGreenBg else GrChipIdle)
                                            .border(
                                                1.dp,
                                                if (isActive) GrPhosphorGreen else GrBevelMetal,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .pointerInput(adjMode, sliderEnabled) {
                                                if (sliderEnabled) {
                                                    detectTapGestures(
                                                        onDoubleTap = { onResetInt() }
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 7.dp, vertical = 7.dp)
                                            .semantics {
                                                contentDescription = if (sliderEnabled) {
                                                    "$readoutText. Double-tap to reset to 0"
                                                } else {
                                                    "Saturation inactive in monochrome mode"
                                                }
                                            }
                                            .testTag("grd_${prefix.lowercase()}_readout"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (isActive) "$readoutText ↺" else readoutText,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                !sliderEnabled -> GrTextDim
                                                isActive -> GrPhosphorGreen
                                                else -> GrTextMuted
                                            },
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. SHUTTER DECK (BOTTOM): Sliding PHOTO/VIDEO capsule | 84.dp Physical Shutter | Status / Timer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Mechanical sliding capsule PHOTO / VIDEO toggle
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (canSwitchMode) {
                        GrModeCapsuleSwitch(
                            isVideoMode = effectiveVideoMode,
                            enabled = !isRecording,
                            onSelectVideoMode = { nextVideo ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectVideoMode(nextVideo)
                            }
                        )
                    } else {
                        Surface(
                            color = GrRecessedBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, GrBevelMetal)
                        ) {
                            Text(
                                text = if (effectiveVideoMode) "VIDEO" else "PHOTO",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = GrTextMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Center: Physical concave gunmetal shutter (`btn_grd_shutter.png`, ~84.dp, press scale 0.92f)
                GrPhysicalShutterButton(
                    isVideoMode = effectiveVideoMode,
                    isRecording = isRecording,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (effectiveVideoMode) onToggleVideoRecord() else onShutterPhoto()
                    }
                )

                // Right: Small crisp monospace status ("AE AUTO" / "TAP FOCUS" or blinking video timer)
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    if (effectiveVideoMode) {
                        val totalSecs = (recordingSeconds ?: 0f).toInt()
                        val elapsedText = String.format(Locale.US, "%02d:%02d / 00:20", totalSecs / 60, totalSecs % 60)
                        val blinkTransition = rememberInfiniteTransition(label = "grd_timer_blink")
                        val blinkAlpha by blinkTransition.animateFloat(
                            initialValue = 1.0f,
                            targetValue = if (isRecording) 0.25f else 1.0f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 550, easing = LinearEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "grd_timer_alpha"
                        )
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .alpha(if (isRecording) blinkAlpha else 0.55f)
                                        .clip(CircleShape)
                                        .background(ShutterRed)
                                )
                                Text(
                                    text = if (isRecording) "REC" else "STBY",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRecording) ShutterRed else GrTextMuted
                                )
                            }
                            Text(
                                text = elapsedText,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isRecording) GrTextPrimary else GrTextMuted,
                                modifier = Modifier
                                    .alpha(if (isRecording) blinkAlpha else 1f)
                                    .testTag("grd_video_timer")
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { resetEv() }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .semantics { contentDescription = "AE status. Tap to reset EV" }
                                .testTag("grd_ae_reset_btn")
                        ) {
                            Text(
                                text = if (evNormalized == 0f) "AE AUTO" else "AE $evFormatted",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                color = if (evNormalized != 0f) GrPhosphorGreen else GrTextPrimary.copy(alpha = 0.88f)
                            )
                            Text(
                                text = "TAP FOCUS",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 8.sp,
                                letterSpacing = 0.5.sp,
                                color = GrTextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Custom mechanical analog track slider featuring crisp tick marks and the sliced
 * `btn_grd_slider_knob.png` machined metal thumb dial with smooth haptic tick feedback.
 */
@Composable
private fun GrAnalogDialSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    centerTickFraction: Float?,
    tickCount: Int,
    highlightActive: Boolean,
    testTag: String,
    contentDescription: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    enabled: Boolean = true,
    onDoubleTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val knobSizeDp = 30.dp
    val knobSizePx = with(density) { knobSizeDp.toPx() }
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.01f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    var trackWidthPx by remember { mutableIntStateOf(0) }
    var lastHapticTick by remember { mutableIntStateOf(-1) }
    val currentValueRange by rememberUpdatedState(valueRange)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    val latestValue by rememberUpdatedState(value)

    fun mapXToValue(x: Float): Float {
        val usable = (trackWidthPx - knobSizePx).coerceAtLeast(1f)
        val frac = ((x - knobSizePx * 0.5f) / usable).coerceIn(0f, 1f)
        val range = currentValueRange
        val tickIdx = (frac * (tickCount - 1)).roundToInt()
        if (tickIdx != lastHapticTick) {
            lastHapticTick = tickIdx
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        return range.start + frac * (range.endInclusive - range.start)
    }

    Box(
        modifier = modifier
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .onSizeChanged { trackWidthPx = it.width }
            .pointerInput(tickCount, enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onDoubleTap = {
                        val cb = currentOnDoubleTap
                        if (cb != null) cb()
                    },
                    onTap = { offset ->
                        val next = mapXToValue(offset.x)
                        currentOnChange(next)
                        currentOnFinished(next)
                    }
                )
            }
            .pointerInput(tickCount, enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val next = mapXToValue(offset.x)
                        currentOnChange(next)
                    },
                    onDragEnd = {
                        currentOnFinished(latestValue)
                    },
                    onDragCancel = {
                        currentOnFinished(latestValue)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val next = mapXToValue(change.position.x)
                        currentOnChange(next)
                    }
                )
            }
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
        contentAlignment = Alignment.CenterStart
    ) {
        // Recessed mechanical groove + fine graduated scale tick marks
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
        ) {
            val left = knobSizePx * 0.5f
            val right = (size.width - knobSizePx * 0.5f).coerceAtLeast(left + 1f)
            val usableW = right - left
            val cy = size.height * 0.5f

            // Deep dark groove slot
            drawLine(
                color = Color(0xFF050607),
                start = Offset(left, cy),
                end = Offset(right, cy),
                strokeWidth = 3.5.dp.toPx()
            )
            // Subtle bottom metallic catchlight on slot
            drawLine(
                color = Color.White.copy(alpha = 0.08f),
                start = Offset(left, cy + 2.dp.toPx()),
                end = Offset(right, cy + 2.dp.toPx()),
                strokeWidth = 0.8.dp.toPx()
            )

            // Active hairline progress
            val activeX = left + usableW * fraction
            if (centerTickFraction != null) {
                val centerX = left + usableW * centerTickFraction
                drawLine(
                    color = if (highlightActive) GrPhosphorGreen.copy(alpha = 0.85f) else Color(0xFF45494F),
                    start = Offset(centerX, cy),
                    end = Offset(activeX, cy),
                    strokeWidth = 1.6.dp.toPx()
                )
            } else {
                drawLine(
                    color = if (highlightActive) GrPhosphorGreen.copy(alpha = 0.85f) else Color(0xFF45494F),
                    start = Offset(left, cy),
                    end = Offset(activeX, cy),
                    strokeWidth = 1.6.dp.toPx()
                )
            }

            // Graduated analog scale ticks above & below slot
            for (i in 0 until tickCount) {
                val t = i.toFloat() / (tickCount - 1).coerceAtLeast(1)
                val x = left + usableW * t
                val isMajor = i == 0 || i == tickCount - 1 || i % 4 == 0
                val isCenter = centerTickFraction != null && abs(t - centerTickFraction) < 0.01f
                val tickH = when {
                    isCenter -> 8.dp.toPx()
                    isMajor -> 6.dp.toPx()
                    else -> 3.5.dp.toPx()
                }
                val tickColor = when {
                    isCenter -> GrPhosphorGreen.copy(alpha = 0.72f)
                    isMajor -> Color(0xFFB4B7BC).copy(alpha = 0.55f)
                    else -> Color(0xFF6B7076).copy(alpha = 0.40f)
                }
                drawLine(
                    color = tickColor,
                    start = Offset(x, cy - 6.dp.toPx() - tickH * 0.5f),
                    end = Offset(x, cy - 6.dp.toPx() + tickH * 0.5f),
                    strokeWidth = if (isCenter || isMajor) 1.2.dp.toPx() else 0.8.dp.toPx()
                )
            }
        }

        // Physical machined dial thumb (`btn_grd_slider_knob.png`)
        val knobOffsetX = ((trackWidthPx - knobSizePx).coerceAtLeast(0f) * fraction).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(knobOffsetX, 0) }
                .size(knobSizeDp)
                .shadow(elevation = 4.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .border(
                    width = 0.8.dp,
                    color = if (highlightActive) GrPhosphorGreen.copy(alpha = 0.65f) else GrMetalEdgeHighlight,
                    shape = CircleShape
                )
        ) {
            Image(
                painter = painterResource(id = R.drawable.btn_grd_slider_knob),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Compact mechanical PHOTO / VIDEO sliding capsule toggle with smooth spring pill thumb.
 */
@Composable
private fun GrModeCapsuleSwitch(
    isVideoMode: Boolean,
    enabled: Boolean,
    onSelectVideoMode: (Boolean) -> Unit
) {
    val capsuleWidth = 104.dp
    val capsuleHeight = 36.dp
    val pad = 3.dp
    val thumbWidth = (capsuleWidth - pad * 2) / 2
    val thumbOffset by animateDpAsState(
        targetValue = if (isVideoMode) thumbWidth else 0.dp,
        animationSpec = spring(
            stiffness = Spring.StiffnessMedium,
            dampingRatio = Spring.DampingRatioLowBouncy
        ),
        label = "grd_mode_thumb_offset"
    )

    BoxWithConstraints(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(capsuleWidth)
            .height(capsuleHeight)
            .clip(RoundedCornerShape(18.dp))
            .background(GrRecessedBg)
            .border(1.dp, GrBevelMetal, RoundedCornerShape(18.dp))
            .padding(pad)
            .testTag("grd_mode_capsule")
    ) {
        // Sliding pill thumb
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(thumbWidth)
                .fillMaxHeight()
                .shadow(elevation = 2.dp, shape = RoundedCornerShape(15.dp))
                .clip(RoundedCornerShape(15.dp))
                .background(
                    Brush.verticalGradient(
                        if (isVideoMode) {
                            listOf(Color(0xFF332022), Color(0xFF1F1314))
                        } else {
                            listOf(Color(0xFF2B2F34), Color(0xFF1C1F23))
                        }
                    )
                )
                .border(
                    width = 0.8.dp,
                    color = if (isVideoMode) ShutterRed.copy(alpha = 0.72f) else GrMetalEdgeHighlight,
                    shape = RoundedCornerShape(15.dp)
                )
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(enabled = enabled, role = Role.RadioButton) {
                        if (isVideoMode) onSelectVideoMode(false)
                    }
                    .testTag("grd_mode_photo"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "PHOTO",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 8.5.sp,
                    fontWeight = if (!isVideoMode) FontWeight.Bold else FontWeight.Medium,
                    color = if (!isVideoMode) GrTextPrimary else GrTextDim,
                    textAlign = TextAlign.Center
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(enabled = enabled, role = Role.RadioButton) {
                        if (!isVideoMode) onSelectVideoMode(true)
                    }
                    .testTag("grd_mode_video"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "VIDEO",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 8.5.sp,
                    fontWeight = if (isVideoMode) FontWeight.Bold else FontWeight.Medium,
                    color = if (isVideoMode) ShutterRed else GrTextDim,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Physical gunmetal shutter button (`btn_grd_shutter.png`, ~84.dp) with 0.92f spring press
 * scale and a blinking centered red dot / stop indicator when in VIDEO mode.
 */
@Composable
private fun GrPhysicalShutterButton(
    isVideoMode: Boolean,
    isRecording: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1.0f,
        animationSpec = spring(
            stiffness = Spring.StiffnessHigh,
            dampingRatio = Spring.DampingRatioMediumBouncy
        ),
        label = "grd_shutter_scale"
    )
    val blinkTransition = rememberInfiniteTransition(label = "grd_rec_dot_blink")
    val recDotAlpha by blinkTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isRecording) 0.25f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "grd_rec_dot_alpha"
    )

    Box(
        modifier = Modifier
            .size(84.dp)
            .scale(scale)
            .shadow(elevation = 10.dp, shape = CircleShape, clip = false)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = if (isVideoMode) {
                    if (isRecording) "Stop Video Recording" else "Start Video Recording"
                } else {
                    "Take Photo"
                }
            }
            .testTag("grd_shutter_btn"),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.btn_grd_shutter),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (isVideoMode) {
            if (isRecording) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .alpha(recDotAlpha)
                        .shadow(4.dp, RoundedCornerShape(4.dp))
                        .clip(RoundedCornerShape(4.dp))
                        .background(ShutterRed)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .shadow(3.dp, CircleShape)
                        .clip(CircleShape)
                        .background(ShutterRed)
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                )
            }
        }
    }
}
