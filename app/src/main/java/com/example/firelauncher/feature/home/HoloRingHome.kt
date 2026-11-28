package com.example.firelauncher.feature.home

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.example.firelauncher.core.model.AppTile
import com.example.firelauncher.core.ui.LiveFormattedTime
import com.example.firelauncher.core.ui.ShineSweepOverlay
import com.example.firelauncher.core.ui.onTvLongPress
import com.example.firelauncher.feature.themes.FireThemeTokens
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private sealed interface HoloSlot {
    data class App(val tile: AppTile, val favIndex: Int) : HoloSlot
    data object Add : HoloSlot
}

@Composable
fun HoloRingHome(
    state: HomeUiState,
    onFocusedAccentChanged: (Color) -> Unit,
    onLaunchApp: (AppTile) -> Unit,
    onOpenContextMenu: (AppTile, Int) -> Unit,
    onAddApp: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val orbitron500 = FireThemeTokens.rememberOrbitron(500)
    val orbitron800 = FireThemeTokens.rememberOrbitron(800)
    val mono = FireThemeTokens.rememberMono()

    val slots = remember(state.favorites, state.preferences.maxFavorites) {
        buildList {
            state.favorites.forEachIndexed { i, app -> add(HoloSlot.App(app, i)) }
            if (state.favorites.size < state.preferences.maxFavorites) add(HoloSlot.Add)
        }
    }

    var selectedIdx by remember { mutableIntStateOf(0) }
    if (selectedIdx >= slots.size) selectedIdx = (slots.size - 1).coerceAtLeast(0)

    var ringFocused by remember { mutableStateOf(true) }
    val ringRequester = remember { FocusRequester() }
    val menuChipRequester = remember { FocusRequester() }

    val selectedSlot = slots.getOrNull(selectedIdx)
    val selectedAccent = when (selectedSlot) {
        is HoloSlot.App -> selectedSlot.tile.accentColor
        HoloSlot.Add, null -> FireThemeTokens.HoloCyan
    }
    val animatedAccent by animateColorAsState(
        targetValue = selectedAccent,
        animationSpec = tween(450),
        label = "holoAccent",
    )

    LaunchedEffect(selectedAccent) {
        onFocusedAccentChanged(selectedAccent)
    }

    LaunchedEffect(Unit) {
        ringRequester.requestFocus()
    }

    Box(modifier = modifier.fillMaxSize()) {
        HudCornerFrame(color = FireThemeTokens.HoloCyan.copy(alpha = 0.25f))

        // Elliptical floor glow + card-behind radial glow matching Lite Home's HoloUi
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (ringFocused) 1f else 0.35f },
        ) {
            val centerX = size.width * 0.5f
            val cardCenterY = size.height * 0.38f

            // Tight radial glow behind the focused card
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(animatedAccent.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(centerX, cardCenterY),
                    radius = 220.dp.toPx(),
                ),
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 265.dp)
                .size(width = 640.dp, height = 84.dp)
                .graphicsLayer { alpha = if (ringFocused) 0.50f else 0.25f },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(animatedAccent, Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = size.width * 0.48f,
                    ),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top HUD bar
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "FIRE//HOME · SYS ONLINE",
                    style = TextStyle(
                        fontFamily = mono,
                        fontSize = 10.sp,
                        letterSpacing = 1.8.sp,
                        color = FireThemeTokens.HoloCyanMuted,
                    ),
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                LiveFormattedTime(
                    pattern = if (state.preferences.use24HourClock) "HH:mm" else "h:mm",
                    style = TextStyle(
                        fontFamily = orbitron500,
                        fontSize = 27.sp,
                        letterSpacing = 2.2.sp,
                        color = FireThemeTokens.TextPrimary,
                        shadow = Shadow(
                            color = Color(0x9978DCFF),
                            blurRadius = 24f,
                        ),
                    ),
                    modifier = Modifier.align(Alignment.Center),
                )
                LiveFormattedTime(
                    pattern = "EEEE d MMMM",
                    style = TextStyle(
                        fontFamily = mono,
                        fontSize = 10.sp,
                        letterSpacing = 1.8.sp,
                        color = FireThemeTokens.HoloCyanMuted,
                    ),
                    uppercase = true,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }

            Spacer(modifier = Modifier.height(48.dp))

            // 3D Arc Carousel
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .focusRequester(ringRequester)
                    .focusProperties { down = menuChipRequester }
                    .onFocusChanged { ringFocused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.nativeKeyEvent.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (selectedIdx > 0) selectedIdx--
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                if (selectedIdx < slots.lastIndex) selectedIdx++
                                true
                            }
                            else -> false
                        }
                    }
                    .onTvLongPress {
                        if (selectedSlot is HoloSlot.App) {
                            onOpenContextMenu(selectedSlot.tile, selectedSlot.favIndex)
                        }
                    }
                    .focusable()
                    .clickable {
                        when (selectedSlot) {
                            is HoloSlot.App -> onLaunchApp(selectedSlot.tile)
                            HoloSlot.Add -> onAddApp()
                            null -> Unit
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                slots.forEachIndexed { index, slot ->
                    HoloArcCard(
                        slot = slot,
                        index = index,
                        distance = index - selectedIdx,
                        isRingFocused = ringFocused,
                        mono = mono,
                        orbitron800 = orbitron800,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Focused Title & Hint
            val titleText = when (selectedSlot) {
                is HoloSlot.App -> selectedSlot.tile.label.uppercase()
                HoloSlot.Add -> "ADD"
                null -> ""
            }
            val hintText = when (selectedSlot) {
                is HoloSlot.App -> "▸ PRESS OK TO LAUNCH ◂"
                HoloSlot.Add -> "▸ PIN AN APP TO HOME ◂"
                null -> ""
            }

            Text(
                text = titleText,
                style = TextStyle(
                    fontFamily = orbitron800,
                    fontSize = 40.sp,
                    letterSpacing = 8.8.sp,
                    color = FireThemeTokens.TextPrimary,
                    shadow = Shadow(
                        color = animatedAccent.copy(alpha = 0.8f),
                        blurRadius = 32f,
                    ),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = hintText,
                style = TextStyle(
                    fontFamily = mono,
                    fontSize = 10.sp,
                    letterSpacing = 3.5.sp,
                    color = FireThemeTokens.HoloCyanMuted,
                ),
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Single compact MENU HUD chip matching Lite Home
            HoloChip(
                label = "MENU",
                icon = Icons.Rounded.GridView,
                accent = FireThemeTokens.HoloCyan,
                mono = mono,
                modifier = Modifier
                    .focusRequester(menuChipRequester)
                    .focusProperties { up = ringRequester },
                onClick = onOpenMoreMenu,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HoloArcCard(
    slot: HoloSlot,
    index: Int,
    distance: Int,
    isRingFocused: Boolean,
    mono: FontFamily,
    orbitron800: FontFamily,
) {
    val absD = abs(distance)
    if (absD > 3) return

    val density = LocalDensity.current
    val radiusPx = with(density) { 560.dp.toPx() }
    val perspectivePx = with(density) { 950.dp.toPx() }
    val stepDeg = 28f
    val rad = Math.toRadians((distance * stepDeg).toDouble())
    val depth = (radiusPx * (1.0 - cos(rad))).toFloat()
    val proj = perspectivePx / (perspectivePx + depth)

    val targetScale = proj * if (distance == 0) 1.08f else 0.86f
    val targetTx = (radiusPx * sin(rad)).toFloat() * proj
    val targetRotY = -distance * stepDeg * 0.9f
    val targetAlpha = when (absD) {
        0 -> 1f
        1 -> 0.55f
        2 -> 0.22f
        else -> 0f
    }

    val animSpec = spring<Float>(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
    val scale by animateFloatAsState(targetScale, animSpec, label = "arcScale")
    val tx by animateFloatAsState(targetTx, animSpec, label = "arcTx")
    val rotY by animateFloatAsState(targetRotY, animSpec, label = "arcRotY")
    val alpha by animateFloatAsState(targetAlpha, tween(300), label = "arcAlpha")

    val accent = when (slot) {
        is HoloSlot.App -> slot.tile.accentColor
        HoloSlot.Add -> FireThemeTokens.HoloCyan
    }
    val isCenterFocused = distance == 0 && isRingFocused

    Column(
        horizontalAlignment = Alignment.Start,
        modifier = Modifier
            .zIndex((10 - absD).toFloat())
            .graphicsLayer {
                translationX = tx
                scaleX = scale
                scaleY = scale
                rotationY = rotY
                cameraDistance = 12f * density.density
                this.alpha = alpha
            },
    ) {
        Text(
            text = "%02d // %s".format(index + 1, if (slot is HoloSlot.Add) "NEW" else "APP"),
            style = TextStyle(
                fontFamily = mono,
                fontSize = 9.sp,
                letterSpacing = 2.2.sp,
                color = Color(
                    red = accent.red * 0.6f + 0.4f,
                    green = accent.green * 0.6f + 0.4f,
                    blue = accent.blue * 0.6f + 0.4f,
                ),
            ),
            modifier = Modifier
                .alpha(if (isCenterFocused) 1f else 0f)
                .padding(bottom = 5.dp),
        )

        Box(
            modifier = Modifier
                .size(width = 220.dp, height = 124.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(accent.copy(alpha = 0.34f), FireThemeTokens.HoloCardDark),
                    ),
                )
                .border(
                    width = 1.5.dp,
                    color = accent.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(10.dp),
                )
                .padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (slot) {
                is HoloSlot.App -> {
                    val bitmap = slot.tile.banner ?: slot.tile.icon
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = slot.tile.label,
                            contentScale = if (slot.tile.hasBanner) ContentScale.Crop else ContentScale.Fit,
                            modifier = if (slot.tile.hasBanner) {
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(8.dp))
                            } else {
                                Modifier.size(64.dp)
                            },
                        )
                    } else {
                        Text(
                            text = slot.tile.label.take(2).uppercase(),
                            style = TextStyle(
                                fontFamily = orbitron800,
                                fontSize = 28.sp,
                                color = Color.White,
                            ),
                        )
                    }
                }
                HoloSlot.Add -> {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add app",
                        tint = FireThemeTokens.HoloCyan,
                        modifier = Modifier.size(44.dp),
                    )
                }
            }

            // Subtle horizontal scanlines matching Textures.scanlines
            Canvas(modifier = Modifier.fillMaxSize()) {
                var y = 0f
                val step = 5f
                while (y < size.height) {
                    drawLine(
                        color = Color(0x0EFFFFFF),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 2f,
                    )
                    y += step
                }
            }

            ShineSweepOverlay(active = isCenterFocused)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HoloChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    mono: FontFamily,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val ty by animateFloatAsState(if (focused) -6f else 0f, tween(200), label = "chipTy")
    val shape = remember {
        GenericShape { size, _ ->
            val cut = 14f
            moveTo(cut, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - cut)
            lineTo(size.width - cut, size.height)
            lineTo(0f, size.height)
            lineTo(0f, cut)
            close()
        }
    }

    Row(
        modifier = modifier
            .graphicsLayer { translationY = ty }
            .clip(shape)
            .background(if (focused) accent else FireThemeTokens.HoloChipBg)
            .border(1.dp, if (focused) accent else accent.copy(alpha = 0.44f), shape)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val contentColor = if (focused) Color(0xFF02121C) else accent
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = mono,
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                color = contentColor,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

@Composable
private fun HudCornerFrame(color: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val m = 24.dp.toPx()
        val len = 28.dp.toPx()
        val w = 1.5.dp.toPx()
        drawLine(color, Offset(m, m), Offset(m + len, m), strokeWidth = w)
        drawLine(color, Offset(m, m), Offset(m, m + len), strokeWidth = w)
        drawLine(color, Offset(size.width - m, m), Offset(size.width - m - len, m), strokeWidth = w)
        drawLine(color, Offset(size.width - m, m), Offset(size.width - m, m + len), strokeWidth = w)
        drawLine(color, Offset(m, size.height - m), Offset(m + len, size.height - m), strokeWidth = w)
        drawLine(color, Offset(m, size.height - m), Offset(m, size.height - m - len), strokeWidth = w)
        drawLine(color, Offset(size.width - m, size.height - m), Offset(size.width - m - len, size.height - m), strokeWidth = w)
        drawLine(color, Offset(size.width - m, size.height - m), Offset(size.width - m, size.height - m - len), strokeWidth = w)
    }
}
