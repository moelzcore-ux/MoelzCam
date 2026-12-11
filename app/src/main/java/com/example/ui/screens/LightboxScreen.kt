package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CapturedPhoto
import com.example.ui.theme.BrassGold
import com.example.ui.theme.DarkroomBlack
import com.example.ui.theme.DarkroomSurface
import com.example.ui.theme.DarkroomTextMuted
import com.example.ui.theme.DarkroomTextPrimary
import com.example.ui.theme.InkBlack
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay

/**
 * Swirly 2 Post-Capture Aperture Lightbox (PRD Section 7 & 8D.2).
 * Adjusts Petzval swirly bokeh strength live and saves as a brand new copy without overwriting original.
 */
@Composable
fun LightboxScreen(
    photo: CapturedPhoto,
    previewBitmap: Bitmap?,
    isSaving: Boolean,
    onRenderPreview: (Float) -> Unit,
    onSaveNewCopy: (Float) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var aperture by remember(photo.id) { mutableFloatStateOf(photo.swirlyAperture) }

    LaunchedEffect(aperture) {
        delay(90L) // smooth debounce while dragging
        onRenderPreview(aperture)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomBlack)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
    ) {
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
                    onClick = onBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = DarkroomTextPrimary
                    )
                }
                Column {
                    Text(
                        text = "Swirly 2 Lightbox",
                        style = MaterialTheme.typography.titleLarge,
                        color = DarkroomTextPrimary
                    )
                    Text(
                        text = "NOKTON 50mm • Original preserved",
                        style = MaterialTheme.typography.bodySmall,
                        color = DarkroomTextMuted
                    )
                }
            }

            Surface(shape = RoundedCornerShape(10.dp), color = BrassGold) {
                Text(
                    text = "f/${String.format("%.1f", aperture)}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    color = InkBlack,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Live Petzval Swirly Bokeh preview
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Swirly 2 Lightbox preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(color = BrassGold)
            }
        }

        // Aperture control + Save Copy
        Surface(
            color = DarkroomSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "APERTURE SWIRL",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = DarkroomTextMuted
                    )
                    Text(
                        text = "f/1.5 (Max Swirl)  →  f/8.0 (Sharp)",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = BrassGold
                    )
                }

                Slider(
                    value = aperture,
                    onValueChange = { aperture = it },
                    valueRange = 1.5f..8.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = BrassGold,
                        activeTrackColor = BrassGold
                    ),
                    modifier = Modifier.testTag("lightbox_aperture_slider")
                )

                Button(
                    onClick = { onSaveNewCopy(aperture) },
                    enabled = !isSaving,
                    colors = ButtonDefaults.buttonColors(containerColor = BrassGold, contentColor = InkBlack),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("lightbox_save_copy_btn")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = InkBlack, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Save as New Copy", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
