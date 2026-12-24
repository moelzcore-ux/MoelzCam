package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.BrassGold
import com.example.ui.theme.BrushedSilver
import com.example.ui.theme.BrushedSilverDark
import com.example.ui.theme.BrushedSilverLight
import com.example.ui.theme.ChampagneSilver
import com.example.ui.theme.CreamButton
import com.example.ui.theme.Fr2Yellow
import com.example.ui.theme.LcdGreenBg
import com.example.ui.theme.LeatherBlack
import com.example.ui.theme.LeatherBrown
import com.example.ui.theme.LomoBlue
import com.example.ui.theme.LomoBlueLight
import com.example.ui.theme.LomoRed
import com.example.ui.theme.ShutterRed

/**
 * Maps a camera ID or display name (case-insensitive) to its high-resolution
 * transparent skeuomorphic drawable resource, or null if it should fall back
 * to the procedural Canvas [CameraBodyThumbnail].
 */
@DrawableRes
fun getCameraDrawableRes(cameraIdOrName: String): Int? {
    val normalized = cameraIdOrName.trim().lowercase()
    return when (normalized) {
        "wide-17", "wide17", "wide 17", "lomo lc-wide" -> R.drawable.ic_cam_wide17
        "120-m7", "120m7", "120 m7", "mamiya 7 ii" -> R.drawable.ic_cam_120m7
        "67", "medium format 6x7", "classic 6x7 medium format" -> R.drawable.ic_cam_67
        "fr2", "#fr2", "funsaver", "disposable 35mm" -> R.drawable.ic_cam_funsaver
        "vid-8", "vid8", "vid 8", "canon super 8", "canon super 8 310xl" -> R.drawable.ic_cam_vid8
        "gr-d", "grd", "gr d", "ricoh gr digital" -> R.drawable.ic_cam_grd
        "happiness", "vintage iron 1956", "happiness type 1 (1956)" -> R.drawable.ic_cam_happiness
        else -> null
    }
}

/**
 * Custom 1:1 physical camera body miniature icon for each of the 21 cameras in Camera Library.
 * Serves as a fallback when no skeuomorphic PNG asset is available via [getCameraDrawableRes].
 */
@Composable
fun CameraBodyThumbnail(
    cameraId: String,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        when (cameraId) {
            "wide-17" -> {
                // Black leather, vertical red stripes, center square-ish lens
                drawRoundRect(LeatherBlack, Offset(w * 0.08f, h * 0.20f), Size(w * 0.84f, h * 0.60f), CornerRadius(w * 0.07f))
                drawRect(ShutterRed, Offset(w * 0.25f, h * 0.20f), Size(w * 0.05f, h * 0.60f))
                drawRect(ShutterRed, Offset(w * 0.70f, h * 0.20f), Size(w * 0.05f, h * 0.60f))
                drawRoundRect(Color(0xFF2E2E2C), Offset(w * 0.34f, h * 0.25f), Size(w * 0.32f, h * 0.50f), CornerRadius(w * 0.06f))
                drawCircle(Color(0xFF0A0A0A), w * 0.12f, Offset(w * 0.50f, h * 0.52f))
                drawCircle(Color(0xFF284664), w * 0.06f, Offset(w * 0.50f, h * 0.52f))
                drawCircle(ShutterRed, w * 0.045f, Offset(w * 0.82f, h * 0.66f))
            }

            "120-m7" -> {
                // Champagne silver top/bottom + black grip + big rangefinder lens
                drawRoundRect(ChampagneSilver, Offset(w * 0.08f, h * 0.20f), Size(w * 0.84f, h * 0.60f), CornerRadius(w * 0.07f))
                drawRect(LeatherBlack, Offset(w * 0.08f, h * 0.34f), Size(w * 0.84f, h * 0.38f))
                drawRect(Color(0xFF2A2A28), Offset(w * 0.16f, h * 0.23f), Size(w * 0.14f, h * 0.08f))
                drawCircle(Color(0xFF151515), w * 0.20f, Offset(w * 0.50f, h * 0.52f))
                drawCircle(Color(0xFF2B4B69), w * 0.11f, Offset(w * 0.50f, h * 0.52f))
                drawCircle(Color(0xFFD0D0CC), w * 0.20f, Offset(w * 0.50f, h * 0.52f), style = Stroke(w * 0.025f))
            }

            "67" -> {
                // Classic black 6x7 rangefinder with big center lens
                drawRoundRect(Color(0xFF1E1E1D), Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.64f), CornerRadius(w * 0.08f))
                drawRect(Color(0xFF333330), Offset(w * 0.18f, h * 0.22f), Size(w * 0.14f, h * 0.09f))
                drawCircle(Color(0xFF101010), w * 0.22f, Offset(w * 0.50f, h * 0.54f))
                drawCircle(Color(0xFF4F5D75), w * 0.11f, Offset(w * 0.50f, h * 0.54f))
                drawCircle(Color(0xFF9E9E98), w * 0.22f, Offset(w * 0.50f, h * 0.54f), style = Stroke(w * 0.03f))
            }

            "503cw" -> {
                // Hasselblad square front cube + Carl Zeiss Planar lens
                drawRoundRect(Color(0xFF232321), Offset(w * 0.18f, h * 0.14f), Size(w * 0.64f, h * 0.72f), CornerRadius(w * 0.08f))
                drawRoundRect(BrushedSilver, Offset(w * 0.18f, h * 0.14f), Size(w * 0.64f, h * 0.72f), CornerRadius(w * 0.08f), style = Stroke(w * 0.04f))
                drawCircle(Color(0xFF0E0E0E), w * 0.24f, Offset(w * 0.50f, h * 0.52f))
                drawCircle(Color(0xFF254D70), w * 0.15f, Offset(w * 0.50f, h * 0.52f))
                drawCircle(BrushedSilverLight, w * 0.21f, Offset(w * 0.50f, h * 0.52f), style = Stroke(w * 0.025f))
            }

            "happiness" -> {
                // Vertical Art Deco steel box camera
                drawRoundRect(
                    Brush.linearGradient(listOf(BrushedSilverLight, BrushedSilverDark)),
                    Offset(w * 0.24f, h * 0.10f), Size(w * 0.52f, h * 0.80f), CornerRadius(w * 0.06f)
                )
                drawRect(Color(0xFF3E3E3B), Offset(w * 0.30f, h * 0.18f), Size(w * 0.40f, h * 0.64f))
                drawCircle(Color(0xFF141414), w * 0.13f, Offset(w * 0.50f, h * 0.52f))
                drawCircle(BrushedSilver, w * 0.13f, Offset(w * 0.50f, h * 0.52f), style = Stroke(w * 0.025f))
            }

            "lf" -> {
                // Large Format bellows + black box + brass button bottom right
                drawRoundRect(Color(0xFF3A3A38), Offset(w * 0.22f, h * 0.08f), Size(w * 0.56f, h * 0.14f), CornerRadius(w * 0.03f))
                drawRoundRect(Color(0xFF181817), Offset(w * 0.14f, h * 0.16f), Size(w * 0.72f, h * 0.74f), CornerRadius(w * 0.08f))
                drawRoundRect(Color(0xFF2A2A28), Offset(w * 0.20f, h * 0.22f), Size(w * 0.60f, h * 0.62f), CornerRadius(w * 0.04f), style = Stroke(w * 0.02f))
                drawCircle(Color(0xFF0E0E0E), w * 0.17f, Offset(w * 0.50f, h * 0.53f))
                drawCircle(Color(0xFF473E73), w * 0.11f, Offset(w * 0.50f, h * 0.53f))
                drawCircle(CreamButton, w * 0.055f, Offset(w * 0.73f, h * 0.74f))
            }

            "135-a" -> {
                // Leica I 1925 black/brown with brass dials & small silver lens
                drawRoundRect(LeatherBrown, Offset(w * 0.08f, h * 0.25f), Size(w * 0.84f, h * 0.52f), CornerRadius(w * 0.10f))
                drawRect(Color(0xFF1C1C1A), Offset(w * 0.08f, h * 0.25f), Size(w * 0.84f, h * 0.14f))
                drawRect(BrassGold, Offset(w * 0.20f, h * 0.17f), Size(w * 0.12f, h * 0.08f))
                drawRect(BrassGold, Offset(w * 0.66f, h * 0.17f), Size(w * 0.12f, h * 0.08f))
                drawCircle(BrushedSilver, w * 0.15f, Offset(w * 0.50f, h * 0.54f))
                drawCircle(Color(0xFF141414), w * 0.09f, Offset(w * 0.50f, h * 0.54f))
            }

            "minilux" -> {
                // Titanium silver compact with leather grip left, LCD top left, red shutter
                drawRoundRect(BrushedSilver, Offset(w * 0.08f, h * 0.22f), Size(w * 0.84f, h * 0.56f), CornerRadius(w * 0.06f))
                drawRect(LeatherBlack, Offset(w * 0.08f, h * 0.36f), Size(w * 0.34f, h * 0.36f))
                drawRect(LcdGreenBg, Offset(w * 0.13f, h * 0.25f), Size(w * 0.15f, h * 0.08f))
                drawCircle(ShutterRed, w * 0.045f, Offset(w * 0.33f, h * 0.29f))
                drawCircle(Color(0xFF151515), w * 0.17f, Offset(w * 0.55f, h * 0.53f))
                drawCircle(Color(0xFF2C4257), w * 0.09f, Offset(w * 0.55f, h * 0.53f))
            }

            "135-m6" -> {
                // All-black Leica M6 with small red dot
                drawRoundRect(LeatherBlack, Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.54f), CornerRadius(w * 0.08f))
                drawRect(Color(0xFF2C2C2A), Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.13f))
                drawCircle(ShutterRed, w * 0.035f, Offset(w * 0.66f, h * 0.40f))
                drawCircle(Color(0xFF0E0E0E), w * 0.18f, Offset(w * 0.50f, h * 0.54f))
                drawCircle(Color(0xFF3E3E3C), w * 0.18f, Offset(w * 0.50f, h * 0.54f), style = Stroke(w * 0.025f))
            }

            "135-tc" -> {
                // Charcoal TC-1 with leather grip & gold accent
                drawRoundRect(Color(0xFF282826), Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.54f), CornerRadius(w * 0.06f))
                drawRect(LeatherBlack, Offset(w * 0.08f, h * 0.34f), Size(w * 0.28f, h * 0.44f))
                drawRect(LcdGreenBg, Offset(w * 0.24f, h * 0.27f), Size(w * 0.11f, h * 0.07f))
                drawCircle(Color(0xFF111111), w * 0.16f, Offset(w * 0.50f, h * 0.54f))
                drawRect(BrassGold, Offset(w * 0.78f, h * 0.44f), Size(w * 0.06f, h * 0.22f))
            }

            "135-zoom" -> {
                // 90s silver & black Canon Autoboy Luna with top flash
                drawRoundRect(BrushedSilverLight, Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.54f), CornerRadius(w * 0.12f))
                drawRoundRect(Color(0xFF222220), Offset(w * 0.20f, h * 0.27f), Size(w * 0.26f, h * 0.08f), CornerRadius(w * 0.02f))
                drawCircle(Color(0xFF1A1A18), w * 0.18f, Offset(w * 0.52f, h * 0.54f))
                drawCircle(Color(0xFF2B4D66), w * 0.09f, Offset(w * 0.52f, h * 0.54f))
            }

            "pen" -> {
                // Olympus Pen compact black & silver
                drawRoundRect(LeatherBlack, Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.52f), CornerRadius(w * 0.08f))
                drawRect(BrushedSilverLight, Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.13f))
                drawCircle(BrushedSilver, w * 0.15f, Offset(w * 0.52f, h * 0.53f))
                drawCircle(Color(0xFF151515), w * 0.09f, Offset(w * 0.52f, h * 0.53f))
            }

            "620-b" -> {
                // Kodak Brownie Target Six-20 vertical box with silver art deco stripes
                drawRoundRect(Color(0xFF2D221B), Offset(w * 0.20f, h * 0.10f), Size(w * 0.60f, h * 0.80f), CornerRadius(w * 0.06f))
                drawRect(ChampagneSilver, Offset(w * 0.28f, h * 0.18f), Size(w * 0.44f, h * 0.64f), style = Stroke(w * 0.03f))
                drawCircle(Color(0xFF111111), w * 0.15f, Offset(w * 0.50f, h * 0.54f))
                drawCircle(ChampagneSilver, w * 0.15f, Offset(w * 0.50f, h * 0.54f), style = Stroke(w * 0.025f))
            }

            "ins-a" -> {
                // Lomo'Instant Automat red & white body
                drawRoundRect(Color(0xFFF3F1EA), Offset(w * 0.12f, h * 0.16f), Size(w * 0.76f, h * 0.68f), CornerRadius(w * 0.08f))
                drawRoundRect(LomoRed, Offset(w * 0.16f, h * 0.30f), Size(w * 0.68f, h * 0.50f), CornerRadius(w * 0.06f))
                drawCircle(Color(0xFF161616), w * 0.20f, Offset(w * 0.50f, h * 0.55f))
                drawCircle(Color(0xFF3E3E3C), w * 0.20f, Offset(w * 0.50f, h * 0.55f), style = Stroke(w * 0.03f))
            }

            "1234" -> {
                // Lomography Supersampler blue body + 4 stacked lenses + ring
                drawRoundRect(LomoBlue, Offset(w * 0.12f, h * 0.14f), Size(w * 0.76f, h * 0.72f), CornerRadius(w * 0.08f))
                drawRoundRect(LomoBlueLight, Offset(w * 0.16f, h * 0.18f), Size(w * 0.68f, h * 0.64f), CornerRadius(w * 0.06f), style = Stroke(w * 0.02f))
                // 4 lenses
                for (i in 0..3) {
                    val ly = h * (0.26f + i * 0.16f)
                    drawCircle(Color(0xFF111111), w * 0.055f, Offset(w * 0.34f, ly))
                }
                // Pull ring
                drawCircle(BrushedSilverLight, w * 0.11f, Offset(w * 0.66f, h * 0.50f), style = Stroke(w * 0.035f))
            }

            "swirly-2" -> {
                // Voigtlander silver & black rangefinder with brass/gold knob
                drawRoundRect(BrushedSilver, Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.54f), CornerRadius(w * 0.07f))
                drawRect(LeatherBlack, Offset(w * 0.08f, h * 0.37f), Size(w * 0.84f, h * 0.36f))
                drawCircle(Color(0xFF141414), w * 0.20f, Offset(w * 0.50f, h * 0.53f))
                drawCircle(Color(0xFF42315E), w * 0.12f, Offset(w * 0.50f, h * 0.53f))
                drawCircle(BrassGold, w * 0.055f, Offset(w * 0.78f, h * 0.30f))
            }

            "fr2" -> {
                // Bright yellow #FR2 disposable with rabbit/lens
                drawRoundRect(Fr2Yellow, Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.52f), CornerRadius(w * 0.06f))
                // White rabbit body
                drawOval(Color.White, Offset(w * 0.16f, h * 0.38f), Size(w * 0.16f, h * 0.32f))
                drawOval(Color.White, Offset(w * 0.18f, h * 0.26f), Size(w * 0.05f, h * 0.16f))
                drawOval(Color.White, Offset(w * 0.25f, h * 0.26f), Size(w * 0.05f, h * 0.16f))
                // Lens in center of 'R'
                drawCircle(Color(0xFF121212), w * 0.12f, Offset(w * 0.52f, h * 0.52f))
                drawCircle(Color(0xFF2E495C), w * 0.05f, Offset(w * 0.52f, h * 0.52f))
                drawRect(Color(0xFFE0E0DC), Offset(w * 0.72f, h * 0.28f), Size(w * 0.14f, h * 0.09f))
            }

            "gr-d" -> {
                // Ricoh GR Digital matte black compact with green focus indicator
                drawRoundRect(Color(0xFF141413), Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.52f), CornerRadius(w * 0.06f))
                drawRoundRect(Color(0xFF2B2B28), Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.52f), CornerRadius(w * 0.06f), style = Stroke(w * 0.025f))
                // Left hand grip seam
                drawLine(Color(0xFF2A2A27), Offset(w * 0.26f, h * 0.26f), Offset(w * 0.26f, h * 0.74f), strokeWidth = w * 0.025f)
                // Signature matte lens barrel
                drawCircle(Color(0xFF0A0A09), w * 0.20f, Offset(w * 0.54f, h * 0.51f))
                drawCircle(Color(0xFF3E3E3A), w * 0.20f, Offset(w * 0.54f, h * 0.51f), style = Stroke(w * 0.028f))
                drawCircle(Color(0xFF22352C), w * 0.11f, Offset(w * 0.54f, h * 0.51f))
                // Small green focus indicator dot
                drawCircle(Color(0xFF7BE89A), w * 0.036f, Offset(w * 0.79f, h * 0.34f))
            }

            else -> {
                if (cameraId.startsWith("custom_")) {
                    // User-created custom camera minimalist badge body
                    drawRoundRect(Color(0xFF191A18), Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.52f), CornerRadius(w * 0.08f))
                    drawRoundRect(Color(0xFF7BE89A).copy(alpha = 0.7f), Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.52f), CornerRadius(w * 0.08f), style = Stroke(w * 0.025f))
                    drawCircle(Color(0xFF0D0E0D), w * 0.18f, Offset(w * 0.50f, h * 0.50f))
                    drawCircle(Color(0xFF7BE89A), w * 0.18f, Offset(w * 0.50f, h * 0.50f), style = Stroke(w * 0.022f))
                    drawCircle(Color(0xFFF2F2EE), w * 0.055f, Offset(w * 0.50f, h * 0.50f))
                    drawRect(Color(0xFF7BE89A), Offset(w * 0.16f, h * 0.31f), Size(w * 0.11f, h * 0.06f))
                } else {
                    // "vid-8" Canon Super 8 310XL
                    drawRoundRect(LeatherBlack, Offset(w * 0.14f, h * 0.18f), Size(w * 0.72f, h * 0.52f), CornerRadius(w * 0.07f))
                    drawRoundRect(Color(0xFF282826), Offset(w * 0.42f, h * 0.66f), Size(w * 0.18f, h * 0.24f), CornerRadius(w * 0.04f))
                    drawCircle(Color(0xFF121212), w * 0.17f, Offset(w * 0.46f, h * 0.44f))
                    drawCircle(BrushedSilverDark, w * 0.17f, Offset(w * 0.46f, h * 0.44f), style = Stroke(w * 0.025f))
                    drawCircle(ShutterRed, w * 0.045f, Offset(w * 0.75f, h * 0.30f))
                }
            }
        }
    }
}
