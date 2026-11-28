package com.example.firelauncher.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import com.example.firelauncher.core.model.ThemeStyle
import com.example.firelauncher.core.model.WallpaperStyle
import com.example.firelauncher.feature.themes.FireThemeTokens
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun LauncherBackground(
    themeStyle: ThemeStyle,
    wallpaperStyle: WallpaperStyle,
    customWallpaper: ImageBitmap?,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(durationMillis = 600),
        label = "bgAccent",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FireThemeTokens.DeepSpaceBg),
    ) {
        when {
            wallpaperStyle == WallpaperStyle.CUSTOM_IMAGE && customWallpaper != null -> {
                Image(
                    bitmap = customWallpaper,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x8802040B), Color(0xB302040B)),
                            ),
                        ),
                )
            }
            wallpaperStyle == WallpaperStyle.MIDNIGHT_SLATE -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF141B2D), Color(0xFF05070D)),
                                radius = 1400f,
                            ),
                        ),
                )
            }
            wallpaperStyle == WallpaperStyle.DEEP_AURORA -> {
                AuroraCanvas(accentColor = animatedAccent)
            }
            themeStyle == ThemeStyle.HOLO_RING -> {
                StarfieldCanvas(accentColor = animatedAccent)
            }
            else -> {
                AuroraCanvas(accentColor = animatedAccent)
            }
        }
    }
}

private data class Star(val x: Float, val y: Float, val radius: Float, val speed: Float, val alpha: Float)

@Composable
fun StarfieldCanvas(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val stars = remember {
        val rng = Random(42)
        List(85) {
            Star(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                radius = 1f + rng.nextFloat() * 2.2f,
                speed = 0.008f + rng.nextFloat() * 0.022f,
                alpha = 0.25f + rng.nextFloat() * 0.65f,
            )
        }
    }

    val transition = rememberInfiniteTransition(label = "starfield")
    val tick by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "starTick",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.36f), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.42f),
                radius = size.width * 0.55f,
            ),
        )

        stars.forEach { star ->
            val sx = ((star.x + tick * star.speed * 10f) % 1f) * size.width
            val sy = star.y * size.height
            drawCircle(
                color = Color.White.copy(alpha = star.alpha),
                radius = star.radius,
                center = Offset(sx, sy),
            )
        }
    }
}

@Composable
fun AuroraCanvas(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "aurora")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "auroraPhase",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val cx1 = size.width * (0.28f + 0.12f * cos(phase))
        val cy1 = size.height * (0.32f + 0.10f * sin(phase))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.42f), Color.Transparent),
                center = Offset(cx1, cy1),
                radius = size.width * 0.62f,
            ),
        )

        val cx2 = size.width * (0.72f + 0.10f * sin(phase * 0.8f))
        val cy2 = size.height * (0.64f + 0.10f * cos(phase * 0.8f))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF2855B8).copy(alpha = 0.36f), Color.Transparent),
                center = Offset(cx2, cy2),
                radius = size.width * 0.56f,
            ),
        )
    }
}

@Composable
fun ShineSweepOverlay(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!active) return
    val transition = rememberInfiniteTransition(label = "shine")
    val progress by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shineProgress",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val bandWidth = size.width * 0.35f
        val startX = size.width * progress
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, Color(0x40FFFFFF), Color.Transparent),
                start = Offset(startX, 0f),
                end = Offset(startX + bandWidth, size.height * 0.5f),
            ),
        )
    }
}

@Composable
fun LiveFormattedTime(
    pattern: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    uppercase: Boolean = false,
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            val delayToNextMinute = 60_000L - (nowMillis % 60_000L)
            delay(delayToNextMinute.coerceIn(1_000L, 60_000L))
        }
    }

    val formatted = remember(nowMillis, pattern, uppercase) {
        val text = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(nowMillis))
        if (uppercase) text.uppercase(Locale.getDefault()) else text
    }

    Text(
        text = formatted,
        style = style,
        modifier = modifier,
    )
}
