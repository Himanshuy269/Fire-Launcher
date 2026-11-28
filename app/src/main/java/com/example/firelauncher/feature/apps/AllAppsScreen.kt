package com.example.firelauncher.feature.apps

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.firelauncher.core.model.AppTile
import com.example.firelauncher.core.ui.onTvLongPress
import com.example.firelauncher.feature.home.ContextAction
import com.example.firelauncher.feature.themes.FireThemeTokens

@Composable
fun AllAppsScreen(
    apps: List<AppTile>,
    favoritePackages: Set<String>,
    maxFavorites: Int,
    pickForHome: Boolean,
    onLaunchApp: (AppTile) -> Unit,
    onPinApp: (AppTile) -> Unit,
    onRemoveApp: (AppTile) -> Unit,
    onOpenAppInfo: (AppTile) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val displayedApps = remember(apps, favoritePackages, pickForHome) {
        if (pickForHome) apps.filter { it.packageName !in favoritePackages } else apps
    }

    var focusedApp by remember { mutableStateOf<AppTile?>(null) }
    var menuApp by remember { mutableStateOf<AppTile?>(null) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(displayedApps.size) {
        if (displayedApps.isNotEmpty()) {
            runCatching { firstFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FireThemeTokens.PanelScrim),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 52.dp, vertical = 36.dp),
        ) {
            Text(
                text = if (pickForHome) "Add to Home" else "All Apps",
                color = FireThemeTokens.TextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = focusedApp?.let {
                    if (pickForHome) "${it.label} · OK to pin"
                    else "${it.label} · OK to open · Hold OK for options"
                } ?: "${displayedApps.size} apps installed",
                color = FireThemeTokens.TextSecondary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(20.dp))

            if (displayedApps.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (pickForHome) "All installed apps are already pinned" else "No launchable apps found",
                        color = FireThemeTokens.TextSecondary,
                        fontSize = 16.sp,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(displayedApps, key = { _, app -> app.packageName }) { idx, app ->
                        AppGridCard(
                            app = app,
                            isPinned = app.packageName in favoritePackages,
                            modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            onFocused = { focusedApp = app },
                            onClick = {
                                if (pickForHome) onPinApp(app) else onLaunchApp(app)
                            },
                            onLongPress = {
                                if (!pickForHome) menuApp = app
                            },
                        )
                    }
                }
            }
        }

        menuApp?.let { app ->
            val isPinned = app.packageName in favoritePackages
            val canPin = !isPinned && favoritePackages.size < maxFavorites
            AppGridContextMenu(
                app = app,
                canPin = canPin,
                isPinned = isPinned,
                onPin = { onPinApp(app) },
                onUnpin = { onRemoveApp(app) },
                onAppInfo = { onOpenAppInfo(app) },
                onDismiss = { menuApp = null },
            )
        }
    }
}

@Composable
private fun AppGridCard(
    app: AppTile,
    isPinned: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.09f else 1f,
        animationSpec = tween(180),
        label = "gridScale",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (focused) 1f else 0.72f
            }
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    listOf(app.accentColor.copy(alpha = 0.25f), FireThemeTokens.TileSurface),
                ),
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else Color(0x33FFFFFF),
                shape = RoundedCornerShape(12.dp),
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onTvLongPress(onLongPress)
            .focusable()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = app.banner ?: app.icon
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = app.label,
                contentScale = if (app.hasBanner) ContentScale.Crop else ContentScale.Fit,
                modifier = if (app.hasBanner) Modifier.fillMaxSize() else Modifier.size(56.dp),
            )
        } else {
            Text(
                text = app.label.take(2).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
            )
        }

        if (isPinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "PINNED",
                    color = FireThemeTokens.HoloCyan,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}

@Composable
private fun AppGridContextMenu(
    app: AppTile,
    canPin: Boolean,
    isPinned: Boolean,
    onPin: () -> Unit,
    onUnpin: () -> Unit,
    onAppInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler { onDismiss() }

    val actions = remember(app.packageName, canPin, isPinned) {
        buildList {
            if (canPin) add(ContextAction("Add to Home", Icons.Rounded.Add, onPin))
            if (isPinned) add(ContextAction("Remove from Home", Icons.Rounded.DeleteOutline, onUnpin))
            add(ContextAction("App Info", Icons.Rounded.Info, onAppInfo))
        }
    }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .size(width = 320.dp, height = 220.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xF2101522))
                .border(1.dp, FireThemeTokens.GlassBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = app.label.uppercase(),
                color = FireThemeTokens.TextSecondary,
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            actions.forEachIndexed { idx, action ->
                var focused by remember { mutableStateOf(false) }
                Box(
                    modifier = (if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (focused) Color.White else Color(0x14FFFFFF))
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .clickable {
                            onDismiss()
                            action.onClick()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = action.label,
                        color = if (focused) Color(0xFF080C16) else Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
