package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CameraCategory
import com.example.model.CameraSpec
import com.example.ui.components.CameraBodyThumbnail
import com.example.ui.components.getCameraDrawableRes
import com.example.ui.theme.InkBlack
import com.example.ui.theme.InkMuted
import com.example.ui.theme.LomoRed
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.PaperCardBorder
import com.example.ui.theme.PaperSurface
import com.example.ui.theme.ShutterRed
import kotlin.random.Random

@Composable
fun CameraLibraryScreen(
    cameras: List<CameraSpec>,
    activeCameraId: String,
    searchQuery: String,
    selectedCategory: CameraCategory,
    developingCount: Int,
    photoCount: Int,
    favoriteCameraIds: Set<String> = emptySet(),
    onSearchChange: (String) -> Unit,
    onCategorySelect: (CameraCategory) -> Unit,
    onToggleFavorite: (String) -> Unit = {},
    onDeleteCustomCamera: (String) -> Unit = {},
    onCreateCamera: () -> Unit = {},
    onUseCamera: (CameraSpec) -> Unit,
    onOpenActiveCamera: () -> Unit,
    onOpenGallery: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PaperBackground)
    ) {
        // Subtle textured warm analog paper fibers in background (PRD Section 5)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rng = Random(1925)
            repeat(420) {
                val x = rng.nextFloat() * size.width
                val y = rng.nextFloat() * size.height
                val len = 3f + rng.nextFloat() * 9f
                val dark = rng.nextBoolean()
                drawLine(
                    color = if (dark) Color(0x0D000000) else Color(0x18FFFFFF),
                    start = Offset(x, y),
                    end = Offset(x + len, y + (rng.nextFloat() - 0.5f) * 4f),
                    strokeWidth = 1f
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar: Camera branding + Quick Camera + Gallery
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "moelzCam",
                        style = MaterialTheme.typography.headlineMedium,
                        color = InkBlack
                    )
                    Text(
                        text = "${cameras.size} analog cameras unlocked",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onCreateCamera,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.25.dp, InkBlack),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = InkBlack),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("library_create_camera_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Create custom camera",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Create",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Surface(
                        onClick = onOpenActiveCamera,
                        shape = RoundedCornerShape(24.dp),
                        color = InkBlack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_active_camera_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = stringResource(R.string.cd_camera_library),
                                tint = PaperSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Shoot",
                                style = MaterialTheme.typography.labelLarge,
                                color = PaperSurface
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenGallery,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(PaperSurface)
                            .testTag("library_gallery_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (developingCount > 0 || photoCount > 0) {
                                    Badge(
                                        containerColor = if (developingCount > 0) ShutterRed else InkBlack,
                                        contentColor = PaperSurface
                                    ) {
                                        Text(
                                            text = if (developingCount > 0) developingCount.toString() else photoCount.toString(),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoLibrary,
                                contentDescription = stringResource(R.string.cd_gallery),
                                tint = InkBlack
                            )
                        }
                    }
                }
            }

            // Search bar (search by camera name or inspiration e.g. Leica, Hasselblad, Supersampler)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = PaperSurface,
                border = BorderStroke(1.dp, PaperCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search Leica, Hasselblad, Supersampler...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkMuted
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkBlack),
                            cursorBrush = SolidColor(InkBlack),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear search",
                            tint = InkMuted,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { onSearchChange("") }
                        )
                    }
                }
            }

            // Filter Chips: All, Favorites, Medium Format, 35mm, Instant, Special, Video
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CameraCategory.entries.forEach { cat ->
                    val selected = cat == selectedCategory
                    Surface(
                        onClick = { onCategorySelect(cat) },
                        shape = RoundedCornerShape(20.dp),
                        color = if (selected) InkBlack else PaperSurface,
                        border = BorderStroke(1.dp, if (selected) InkBlack else PaperCardBorder),
                        modifier = Modifier.testTag("filter_chip_${cat.name.lowercase()}")
                    ) {
                        if (cat == CameraCategory.FAVORITES) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (selected) PaperSurface else LomoRed,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = cat.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) PaperSurface else InkBlack
                                )
                            }
                        } else {
                            Text(
                                text = cat.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) PaperSurface else InkBlack,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = PaperCardBorder.copy(alpha = 0.7f))

            if (cameras.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (selectedCategory == CameraCategory.FAVORITES && favoriteCameraIds.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("favorites_empty_state")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = InkMuted,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "No favorite cameras yet. Tap the heart icon to save your favorites.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = InkMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        Text(
                            text = "No cameras match \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = InkMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(cameras, key = { it.id }) { camera ->
                        val isActive = camera.id == activeCameraId
                        val isFavorite = camera.id in favoriteCameraIds
                        val isCustom = camera.id.startsWith("custom_")
                        CameraLibraryRow(
                            camera = camera,
                            isActive = isActive,
                            isFavorite = isFavorite,
                            isCustom = isCustom,
                            onToggleFavorite = { onToggleFavorite(camera.id) },
                            onDeleteCustom = { onDeleteCustomCamera(camera.id) },
                            onSelect = { onUseCamera(camera) }
                        )
                        HorizontalDivider(
                            color = PaperCardBorder.copy(alpha = 0.55f),
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraLibraryRow(
    camera: CameraSpec,
    isActive: Boolean,
    isFavorite: Boolean,
    isCustom: Boolean,
    onToggleFavorite: () -> Unit,
    onDeleteCustom: () -> Unit,
    onSelect: () -> Unit
) {
    val displayName = if (camera.name.equals("#FR2", ignoreCase = true) || camera.id == "fr2") {
        "Funsaver"
    } else {
        camera.name
    }
    val drawableRes = getCameraDrawableRes(camera.id) ?: getCameraDrawableRes(displayName)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("camera_card_${camera.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: 1:1 skeuomorphic camera body icon (or procedural Canvas fallback)
        Box(
            modifier = Modifier
                .size(74.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(PaperCardBorder.copy(alpha = 0.40f)),
            contentAlignment = Alignment.Center
        ) {
            if (drawableRes != null) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                )
            } else {
                CameraBodyThumbnail(cameraId = camera.id, size = 68.dp)
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Center: In Use dot + Camera Name + Inspiration + 2-3 line description
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (isActive) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(ShutterRed)
                    )
                    Text(
                        text = "IN USE",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShutterRed
                    )
                }
            }

            Text(
                text = displayName,
                style = MaterialTheme.typography.titleLarge,
                color = InkBlack,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${camera.inspiration} • ${camera.filmLabel}",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = camera.description,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF4F4E49),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Right: Favorite heart toggle (+ Delete for custom cameras) stacked above Use / Selected button
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCustom) {
                    IconButton(
                        onClick = onDeleteCustom,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_custom_${camera.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete custom camera $displayName",
                            tint = InkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("favorite_btn_${camera.id}")
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (isFavorite) {
                            "Remove $displayName from favorites"
                        } else {
                            "Add $displayName to favorites"
                        },
                        tint = if (isFavorite) LomoRed else InkMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (isActive) {
                Surface(
                    onClick = onSelect,
                    shape = RoundedCornerShape(22.dp),
                    color = InkBlack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("use_button_${camera.id}")
                ) {
                    Text(
                        text = "Selected",
                        style = MaterialTheme.typography.labelLarge,
                        color = PaperSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onSelect,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.25.dp, InkBlack),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = InkBlack),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("use_button_${camera.id}")
                ) {
                    Text(
                        text = "Use",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
