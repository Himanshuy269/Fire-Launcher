package com.example.firelauncher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.example.firelauncher.core.model.AppTile
import com.example.firelauncher.core.model.LauncherDestination
import com.example.firelauncher.core.model.ThemeStyle
import com.example.firelauncher.core.network.SyncServerStatus
import com.example.firelauncher.core.ui.LauncherBackground
import com.example.firelauncher.feature.apps.AllAppsScreen
import com.example.firelauncher.feature.settings.SettingsScreen
import com.example.firelauncher.feature.themes.FireThemeTokens
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    syncStatus: SyncServerStatus,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var focusedAccent by remember { mutableStateOf(FireThemeTokens.HoloCyan) }
    var contextMenuTarget by remember { mutableStateOf<Pair<AppTile, Int>?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage != null) {
            delay(2500)
            viewModel.clearStatusMessage()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LauncherBackground(
            themeStyle = state.preferences.themeStyle,
            wallpaperStyle = state.preferences.wallpaperStyle,
            customWallpaper = state.customWallpaper,
            accentColor = focusedAccent,
        )

        when (val dest = state.destination) {
            LauncherDestination.Home -> {
                when (state.preferences.themeStyle) {
                    ThemeStyle.HOLO_RING -> HoloRingHome(
                        state = state,
                        onFocusedAccentChanged = { focusedAccent = it },
                        onLaunchApp = { viewModel.launchApp(it.packageName) },
                        onOpenContextMenu = { app, idx -> contextMenuTarget = app to idx },
                        onAddApp = { viewModel.openAllApps(pickForHome = true) },
                        onOpenMoreMenu = { showMoreMenu = true },
                    )
                    ThemeStyle.LIQUID_GLASS -> LiquidGlassHome(
                        state = state,
                        onFocusedAccentChanged = { focusedAccent = it },
                        onLaunchApp = { viewModel.launchApp(it.packageName) },
                        onOpenContextMenu = { app, idx -> contextMenuTarget = app to idx },
                        onAddApp = { viewModel.openAllApps(pickForHome = true) },
                        onOpenMoreMenu = { showMoreMenu = true },
                    )
                }

                contextMenuTarget?.let { (app, index) ->
                    CardContextMenu(
                        app = app,
                        index = index,
                        totalFavorites = state.favorites.size,
                        onMoveLeft = { viewModel.moveFavorite(index, -1) },
                        onMoveRight = { viewModel.moveFavorite(index, +1) },
                        onRemove = { viewModel.removeFavorite(app.packageName) },
                        onAppInfo = { viewModel.openAppInfo(app.packageName) },
                        onDismiss = { contextMenuTarget = null },
                    )
                }

                if (showMoreMenu) {
                    LauncherMoreMenu(
                        currentTheme = state.preferences.themeStyle,
                        onAllApps = { viewModel.openAllApps(pickForHome = false) },
                        onSettings = { viewModel.openSettings() },
                        onToggleTheme = { viewModel.toggleTheme() },
                        onDismiss = { showMoreMenu = false },
                    )
                }
            }

            is LauncherDestination.AllApps -> AllAppsScreen(
                apps = state.allApps,
                favoritePackages = state.favorites.map { it.packageName }.toSet(),
                maxFavorites = state.preferences.maxFavorites,
                pickForHome = dest.pickForHome,
                onLaunchApp = { viewModel.launchApp(it.packageName) },
                onPinApp = { viewModel.addFavorite(it.packageName) },
                onRemoveApp = { viewModel.removeFavorite(it.packageName) },
                onOpenAppInfo = { viewModel.openAppInfo(it.packageName) },
                onBack = { viewModel.navigateHome() },
            )

            LauncherDestination.Settings -> SettingsScreen(
                preferences = state.preferences,
                syncStatus = syncStatus,
                onSelectTheme = { viewModel.setThemeStyle(it) },
                onSelectWallpaper = { viewModel.setWallpaperStyle(it) },
                onToggle24HourClock = { viewModel.setUse24HourClock(it) },
                onToggleGreeting = { viewModel.setShowGreeting(it) },
                onToggleHomeRedirect = { viewModel.setHomeRedirectEnabled(it) },
                onToggleLaunchOnBoot = { viewModel.setLaunchOnBootEnabled(it) },
                onOpenSystemSettings = { viewModel.openSystemSettings() },
                onBack = { viewModel.navigateHome() },
            )
        }

        state.statusMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE6151B28))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(
                    text = msg,
                    color = Color.White,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
