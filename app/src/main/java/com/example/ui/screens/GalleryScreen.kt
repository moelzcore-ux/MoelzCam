package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LensBlur
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ShakeDetector
import com.example.model.CapturedPhoto
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.BrassGold
import com.example.ui.theme.DarkroomBlack
import com.example.ui.theme.DarkroomSurface
import com.example.ui.theme.DarkroomSurfaceElevated
import com.example.ui.theme.DarkroomTextMuted
import com.example.ui.theme.DarkroomTextPrimary
import com.example.ui.theme.InkBlack
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ShutterRed
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GalleryScreen(
    photos: List<CapturedPhoto>,
    toastMessage: String?,
    onBackToCamera: () -> Unit,
    onAgitateShake: () -> Unit,
    onSaveToDevice: (CapturedPhoto) -> Unit,
    onSharePhoto: (CapturedPhoto) -> Unit,
    onDeletePhoto: (CapturedPhoto) -> Unit,
    onOpenLightbox: (CapturedPhoto) -> Unit,
    onClearToast: () -> Unit
) {
    BackHandler { onBackToCamera() }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2300L)
            onClearToast()
        }
    }

    val context = LocalContext.current
    val hasDeveloping = photos.any { it.isDeveloping }

    // Physical accelerometer shake detector to accelerate developing!
    DisposableEffect(hasDeveloping) {
        val detector = ShakeDetector(context) {
            onAgitateShake()
        }
        if (hasDeveloping) detector.start()
        onDispose { detector.stop() }
    }

    var selectedPhoto by remember { mutableStateOf<CapturedPhoto?>(null) }

    // Keep selectedPhoto synced if developing completes while viewing
    val syncedSelected = selectedPhoto?.let { sel ->
        photos.firstOrNull { it.id == sel.id } ?: sel
    }

    val dateFormatter = remember { SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()) }
    val grouped = remember(photos) {
        photos.groupBy { photo ->
            "${photo.cameraName}  •  ${dateFormatter.format(Date(photo.createdAtMillis))}"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomBlack)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkroomSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBackToCamera,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("gallery_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = DarkroomTextPrimary
                        )
                    }
                    Column {
                        Text(
                            text = "Darkroom Album",
                            style = MaterialTheme.typography.titleLarge,
                            color = DarkroomTextPrimary
                        )
                        Text(
                            text = "${photos.size} analog frames",
                            style = MaterialTheme.typography.bodySmall,
                            color = DarkroomTextMuted
                        )
                    }
                }

                IconButton(
                    onClick = onBackToCamera,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = stringResource(R.string.cd_camera_library),
                        tint = DarkroomTextPrimary
                    )
                }
            }

            // Shake to speed up developing banner
            if (hasDeveloping) {
                Surface(
                    color = Color(0xFF28221A),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Vibration,
                                contentDescription = null,
                                tint = AccentAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Developing film... Shake phone to speed up",
                                style = MaterialTheme.typography.bodySmall,
                                color = DarkroomTextPrimary
                            )
                        }
                        Surface(
                            onClick = onAgitateShake,
                            shape = RoundedCornerShape(16.dp),
                            color = AccentAmber,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("agitate_film_btn")
                        ) {
                            Text(
                                text = "Shake",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkBlack,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (photos.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            tint = DarkroomTextMuted,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "No film frames developed yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = DarkroomTextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Pick any of the 18 cameras and press the shutter to expose your first roll.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DarkroomTextMuted,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = onBackToCamera,
                            colors = ButtonDefaults.buttonColors(containerColor = ShutterRed)
                        ) {
                            Text("Back to Camera")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    grouped.forEach { (groupHeader, groupPhotos) ->
                        item(key = groupHeader) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = groupHeader,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = DarkroomTextMuted
                                )
                                // 3-column analog contact sheet grid
                                val rows = groupPhotos.chunked(3)
                                rows.forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { photo ->
                                            GalleryPhotoTile(
                                                photo = photo,
                                                onClick = { selectedPhoto = photo },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (syncedSelected != null) {
            PhotoDetailOverlay(
                photo = syncedSelected,
                onDismiss = { selectedPhoto = null },
                onSave = { onSaveToDevice(syncedSelected) },
                onShare = { onSharePhoto(syncedSelected) },
                onDelete = {
                    onDeletePhoto(syncedSelected)
                    selectedPhoto = null
                },
                onOpenLightbox = {
                    selectedPhoto = null
                    onOpenLightbox(syncedSelected)
                }
            )
        }

        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 112.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xEE1F1F1D)
            ) {
                Text(
                    text = toastMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@Composable
private fun GalleryPhotoTile(
    photo: CapturedPhoto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val revealAlpha = if (photo.isDeveloping) (0.12f + photo.developProgress * 0.88f) else 1f
    val blurDp = if (photo.isDeveloping) ((1f - photo.developProgress) * 18f).dp else 0.dp

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(DarkroomSurfaceElevated)
            .border(1.dp, Color(0xFF2E2E2B), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("gallery_tile_${photo.id}")
    ) {
        AsyncImage(
            model = File(photo.filePath),
            contentDescription = "${photo.cameraName} photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(revealAlpha)
                .then(if (blurDp > 0.5.dp) Modifier.blur(blurDp) else Modifier)
        )

        if (photo.isDeveloping) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (1f - photo.developProgress) * 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.HourglassTop,
                        contentDescription = "Developing",
                        tint = AccentAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { photo.developProgress },
                        color = AccentAmber,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth(0.75f).height(4.dp).clip(CircleShape)
                    )
                }
            }
        } else {
            if (photo.isVideo) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
                ) {
                    Text(
                        text = if (photo.cameraId == "vid-8") "S8 • MP4" else "MP4",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = AccentAmber,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            if (photo.supportsLightbox) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = BrassGold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                ) {
                    Text(
                        text = "LBX",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 8.sp,
                        color = InkBlack,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoDetailOverlay(
    photo: CapturedPhoto,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onOpenLightbox: () -> Unit
) {
    BackHandler { onDismiss() }

    // Super 8 reel playback ticker at recorded 18 fps or 24 fps
    var frameIdx by remember(photo.id) { mutableIntStateOf(0) }
    val super8FrameDelayMs = remember(photo.ratioLabel) {
        if (photo.ratioLabel.contains("24")) 42L else 56L
    }
    LaunchedEffect(photo.isVideo, photo.videoFramePaths, photo.isDeveloping, super8FrameDelayMs) {
        if (photo.isVideo && photo.videoFramePaths.size > 1 && !photo.isDeveloping) {
            while (true) {
                delay(super8FrameDelayMs)
                frameIdx = (frameIdx + 1) % photo.videoFramePaths.size
            }
        }
    }

    val activeFramePath = if (photo.isVideo && photo.videoFramePaths.isNotEmpty() && !photo.isDeveloping) {
        photo.videoFramePaths[frameIdx % photo.videoFramePaths.size]
    } else {
        photo.filePath
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.97f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = photo.cameraName,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Text(
                    text = if (photo.isDeveloping) {
                        "Developing ${(photo.developProgress * 100).toInt()}%"
                    } else if (photo.savedToDeviceGallery) {
                        "${photo.ratioLabel} • Saved to Gallery"
                    } else {
                        "${photo.ratioLabel} • Developed"
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = if (photo.savedToDeviceGallery) AccentAmber else DarkroomTextMuted
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
            }
        }

        // Preview image or Super 8 frame reel
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = remember(activeFramePath) { BitmapFactory.decodeFile(activeFramePath) }
            if (bmp != null) {
                val blurDp = if (photo.isDeveloping) ((1f - photo.developProgress) * 20f).dp else 0.dp
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = photo.cameraName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (photo.isDeveloping) 0.15f + photo.developProgress * 0.85f else 1f)
                        .then(if (blurDp > 0.5.dp) Modifier.blur(blurDp) else Modifier)
                )
            }
        }

        // Elevated Action Pill Bar raised well above Android navigation bar
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = DarkroomSurfaceElevated,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (photo.supportsLightbox && !photo.isDeveloping) {
                    Button(
                        onClick = onOpenLightbox,
                        colors = ButtonDefaults.buttonColors(containerColor = BrassGold, contentColor = InkBlack),
                        modifier = Modifier.testTag("detail_open_lightbox_btn")
                    ) {
                        Icon(Icons.Filled.LensBlur, contentDescription = stringResource(R.string.cd_lightbox), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Lightbox")
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !photo.isDeveloping, onClick = onSave)
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("detail_save_btn")
                ) {
                    Icon(
                        imageVector = if (photo.savedToDeviceGallery) Icons.Filled.CheckCircle else Icons.Filled.Download,
                        contentDescription = stringResource(R.string.cd_save_photo),
                        tint = when {
                            photo.isDeveloping -> DarkroomTextMuted
                            photo.savedToDeviceGallery -> AccentAmber
                            else -> Color.White
                        }
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (photo.savedToDeviceGallery) "Saved" else "Save",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (photo.savedToDeviceGallery) AccentAmber else DarkroomTextPrimary
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !photo.isDeveloping, onClick = onShare)
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("detail_share_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = stringResource(R.string.cd_share_photo),
                        tint = if (photo.isDeveloping) DarkroomTextMuted else Color.White
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Share",
                        style = MaterialTheme.typography.labelSmall,
                        color = DarkroomTextPrimary
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDelete)
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("detail_delete_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.cd_delete_photo),
                        tint = ShutterRed
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Delete",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShutterRed
                    )
                }
            }
        }
    }
}
