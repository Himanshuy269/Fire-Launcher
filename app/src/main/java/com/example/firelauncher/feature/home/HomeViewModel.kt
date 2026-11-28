package com.example.firelauncher.feature.home

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.data.PreferencesRepository
import com.example.firelauncher.core.data.WallpaperRepository
import com.example.firelauncher.core.model.AppTile
import com.example.firelauncher.core.model.LauncherDestination
import com.example.firelauncher.core.model.LauncherPreferences
import com.example.firelauncher.core.model.ThemeStyle
import com.example.firelauncher.core.model.WallpaperStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val favorites: List<AppTile> = emptyList(),
    val allApps: List<AppTile> = emptyList(),
    val preferences: LauncherPreferences = LauncherPreferences(),
    val customWallpaper: ImageBitmap? = null,
    val destination: LauncherDestination = LauncherDestination.Home,
    val statusMessage: String? = null,
)

class HomeViewModel(
    private val appRepository: AppRepository,
    private val preferencesRepository: PreferencesRepository,
    private val wallpaperRepository: WallpaperRepository,
) : ViewModel() {

    private val destination = MutableStateFlow<LauncherDestination>(LauncherDestination.Home)
    private val customWallpaper = MutableStateFlow<ImageBitmap?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        appRepository.apps,
        preferencesRepository.preferences,
        customWallpaper,
        destination,
        statusMessage,
    ) { allApps, prefs, wallpaper, dest, status ->
        val appByPkg = allApps.associateBy { it.packageName }
        val resolvedFavorites = prefs.favoritePackages
            .mapNotNull { pkg -> appByPkg[pkg] }
            .ifEmpty { allApps.take(5) }
            .take(prefs.maxFavorites)

        HomeUiState(
            favorites = resolvedFavorites,
            allApps = allApps,
            preferences = prefs,
            customWallpaper = wallpaper,
            destination = dest,
            statusMessage = status,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                customWallpaper.value = if (prefs.wallpaperStyle == WallpaperStyle.CUSTOM_IMAGE) {
                    wallpaperRepository.loadWallpaper(prefs.customWallpaperPath)
                } else {
                    null
                }
            }
        }
    }

    fun navigateHome() {
        destination.value = LauncherDestination.Home
    }

    fun openAllApps(pickForHome: Boolean = false) {
        destination.value = LauncherDestination.AllApps(pickForHome = pickForHome)
    }

    fun openSettings() {
        destination.value = LauncherDestination.Settings
    }

    fun launchApp(packageName: String) {
        if (!appRepository.launchApp(packageName)) {
            statusMessage.value = "Unable to launch application"
        }
    }

    fun openAppInfo(packageName: String) {
        if (!appRepository.openAppInfo(packageName)) {
            statusMessage.value = "Unable to open App Info"
        }
    }

    fun openSystemSettings() {
        if (!appRepository.openSystemSettings()) {
            statusMessage.value = "Unable to open Fire TV Settings"
        }
    }

    fun addFavorite(packageName: String) {
        viewModelScope.launch {
            preferencesRepository.addFavorite(packageName)
            if (destination.value is LauncherDestination.AllApps) {
                destination.value = LauncherDestination.Home
            }
        }
    }

    fun removeFavorite(packageName: String) {
        viewModelScope.launch {
            preferencesRepository.removeFavorite(packageName)
        }
    }

    fun moveFavorite(index: Int, delta: Int) {
        viewModelScope.launch {
            preferencesRepository.moveFavorite(index, delta)
        }
    }

    fun setThemeStyle(style: ThemeStyle) {
        viewModelScope.launch {
            preferencesRepository.setThemeStyle(style)
        }
    }

    fun toggleTheme() {
        val next = when (uiState.value.preferences.themeStyle) {
            ThemeStyle.HOLO_RING -> ThemeStyle.LIQUID_GLASS
            ThemeStyle.LIQUID_GLASS -> ThemeStyle.HOLO_RING
        }
        setThemeStyle(next)
    }

    fun setWallpaperStyle(style: WallpaperStyle) {
        viewModelScope.launch {
            preferencesRepository.setWallpaperStyle(style)
        }
    }

    fun setUse24HourClock(use24h: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setUse24HourClock(use24h)
        }
    }

    fun setShowGreeting(show: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setShowGreeting(show)
        }
    }

    fun setHomeRedirectEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHomeRedirectEnabled(enabled)
        }
    }

    fun setLaunchOnBootEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setLaunchOnBootEnabled(enabled)
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(
        private val appRepository: AppRepository,
        private val preferencesRepository: PreferencesRepository,
        private val wallpaperRepository: WallpaperRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(appRepository, preferencesRepository, wallpaperRepository) as T
        }
    }
}
