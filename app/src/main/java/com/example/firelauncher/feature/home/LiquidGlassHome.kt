package com.example.firelauncher.feature.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.example.firelauncher.core.model.AppTile
import com.example.firelauncher.core.ui.LiveFormattedTime
import com.example.firelauncher.core.ui.onTvLongPress
import com.example.firelauncher.feature.themes.FireThemeTokens
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

private sealed interface DockItem {
    data class App(val tile: AppTile, val favIndex: Int) : DockItem
    data object Add : DockItem
    data object Menu : DockItem
}

@Composable
fun LiquidGlassHome(
    state: HomeUiState,
    onFocusedAccentChanged: (Color) -> Unit,
    onLaunchApp: (AppTile) -> Unit,
    onOpenContextMenu: (AppTile, Int) -> Unit,
    onAddApp: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockItems = remember(state.favorites, state.preferences.maxFavorites) {
        buildList {
            state.favorites.forEachIndexed { idx, app -> add(DockItem.App(app, idx)) }
            if (state.favorites.size < state.preferences.maxFavorites) add(DockItem.Add)
            add(DockItem.Menu)
        }
    }

    var focusedIndex by remember { mutableIntStateOf(0) }
    val slotCentersX = remember { mutableStateMapOf<Int, Float>() }
    var labelWidthPx by remember { mutableFloatStateOf(0f) }
    val firstItemRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        firstItemRequester.requestFocus()
    }

    val focusedItem = dockItems.getOrNull(focusedIndex)
    val focusedLabel = when (focusedItem) {
        is DockItem.App -> focusedItem.tile.label
        DockItem.Add -> "Add"
        DockItem.Menu -> "Menu"
        null -> ""
    }

    LaunchedEffect(focusedItem) {
        val accent = when (focusedItem) {
            is DockItem.App -> focusedItem.tile.accentColor
            else -> FireThemeTokens.GlassNeutral
        }
        onFocusedAccentChanged(accent)
    }

    val targetLabelCenterX = slotCentersX[focusedIndex] ?: 0f
    val animatedCenterX by animateFloatAsState(
        targetValue = targetLabelCenterX,
        animationSpec = tween(220),
        label = "pillCenter",
    )
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 36.dp),
    ) {
        // Top Clock & Greeting (matching glass.xml)
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.preferences.showGreeting) {
                Text(
                    text = greetingForCurrentHour().uppercase(),
                    style = FireThemeTokens.GlassGreetingStyle,
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            LiveFormattedTime(
                pattern = if (state.preferences.use24HourClock) "HH:mm" else "h:mm",
                style = FireThemeTokens.GlassClockStyle,
            )
            LiveFormattedTime(
                pattern = "EEEE, d MMMM",
                style = FireThemeTokens.GlassGreetingStyle.copy(
                    fontSize = 14.sp,
                    letterSpacing = 0.5.sp,
                    fontWeight = FontWeight.Light,
                    color = Color(0xBFFFFFFF),
                ),
            )
        }

        // Floating pill label positioned directly above the active dock icon
        if (focusedLabel.isNotEmpty() && targetLabelCenterX > 0f) {
            val pillOffsetY = with(density) { 148.dp.toPx() }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset {
                        IntOffset(
                            x = (animatedCenterX - labelWidthPx / 2f).roundToInt(),
                            y = -pillOffsetY.roundToInt(),
                        )
                    }
                    .onGloballyPositioned { labelWidthPx = it.size.width.toFloat() }
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x42FFFFFF), Color(0x1CFFFFFF)),
                        ),
                    )
                    .border(1.dp, FireThemeTokens.GlassBorder, RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 5.dp),
            ) {
                Text(
                    text = focusedLabel,
                    color = FireThemeTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // Bottom Magnifying Glass Dock
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 2.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // Translucent glass dock pill backdrop
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x2EFFFFFF), Color(0x12FFFFFF)),
                        ),
                    )
                    .border(1.dp, FireThemeTokens.GlassBorder, RoundedCornerShape(24.dp)),
            )

            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dockItems.forEachIndexed { index, item ->
                    if (item is DockItem.Menu) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .width(1.dp)
                                .height(46.dp)
                                .background(Color(0x40FFFFFF)),
                        )
                    }

                    GlassDockTile(
                        item = item,
                        distance = abs(index - focusedIndex),
                        isFocused = index == focusedIndex,
                        modifier = (if (index == 0) Modifier.focusRequester(firstItemRequester) else Modifier)
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInRoot()
                                slotCentersX[index] = pos.x + coords.size.width / 2f
                            },
                        onFocused = { focusedIndex = index },
                        onClick = {
                            when (item) {
                                is DockItem.App -> onLaunchApp(item.tile)
                                DockItem.Add -> onAddApp()
                                DockItem.Menu -> onOpenMoreMenu()
                            }
                        },
                        onLongPress = {
                            if (item is DockItem.App) {
                                onOpenContextMenu(item.tile, item.favIndex)
                            }
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassDockTile(
    item: DockItem,
    distance: Int,
    isFocused: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetScale = when (distance) {
        0 -> 1.4f
        1 -> 1.12f
        else -> 1f
    }
    val density = LocalDensity.current
    val targetTy = when (distance) {
        0 -> with(density) { -14.dp.toPx() }
        1 -> with(density) { -4.dp.toPx() }
        else -> 0f
    }

    val animSpec = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
    val scale by animateFloatAsState(targetScale, animSpec, label = "dockScale")
    val ty by animateFloatAsState(targetTy, animSpec, label = "dockTy")

    val tileColor = when (item) {
        is DockItem.App -> item.tile.accentColor
        else -> FireThemeTokens.GlassNeutral
    }

    Box(
        modifier = modifier
            .zIndex(if (isFocused) 5f else 1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = ty
            }
            .size(64.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(
                if (item is DockItem.App) {
                    Brush.linearGradient(
                        listOf(tileColor.copy(alpha = 0.90f), tileColor.copy(alpha = 0.45f)),
                    )
                } else {
                    Brush.linearGradient(
                        listOf(FireThemeTokens.GlassFillTop, FireThemeTokens.GlassFillBottom),
                    )
                },
            )
            .border(
                width = 1.dp,
                color = if (isFocused) FireThemeTokens.GlassFocusedBorder else FireThemeTokens.GlassBorder,
                shape = RoundedCornerShape(17.dp),
            )
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onTvLongPress(onLongPress)
            .focusable()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when (item) {
            is DockItem.App -> {
                val bmp = item.tile.icon ?: item.tile.banner
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = item.tile.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = item.tile.label.take(2).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                }
            }
            DockItem.Add -> {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            DockItem.Menu -> {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = "Menu",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

private fun greetingForCurrentHour(): String {
    return when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Good night"
    }
}
