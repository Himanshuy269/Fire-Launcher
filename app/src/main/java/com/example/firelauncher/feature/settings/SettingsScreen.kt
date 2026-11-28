package com.example.firelauncher.feature.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.firelauncher.core.model.LauncherPreferences
import com.example.firelauncher.core.model.ThemeStyle
import com.example.firelauncher.core.model.WallpaperStyle
import com.example.firelauncher.core.network.SyncServerStatus
import com.example.firelauncher.core.service.HomeRedirectAccessibilityService
import com.example.firelauncher.feature.themes.FireThemeTokens

@Composable
fun SettingsScreen(
    preferences: LauncherPreferences,
    syncStatus: SyncServerStatus,
    onSelectTheme: (ThemeStyle) -> Unit,
    onSelectWallpaper: (WallpaperStyle) -> Unit,
    onToggle24HourClock: (Boolean) -> Unit,
    onToggleGreeting: (Boolean) -> Unit,
    onToggleHomeRedirect: (Boolean) -> Unit,
    onToggleLaunchOnBoot: (Boolean) -> Unit,
    onOpenSystemSettings: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val serviceActive = remember(preferences.homeRedirectEnabled) {
        HomeRedirectAccessibilityService.isServiceEnabled(context)
    }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        firstFocus.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FireThemeTokens.PanelScrim),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 64.dp, vertical = 38.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Launcher Settings",
                color = FireThemeTokens.TextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
            )
            Text(
                text = "FireLauncher · Fire OS 7 Compatible",
                color = FireThemeTokens.TextSecondary,
                fontSize = 14.sp,
            )

            Spacer(modifier = Modifier.height(10.dp))

            SettingSectionHeader("APPEARANCE")

            SettingsRow(
                title = "Home Theme",
                subtitle = preferences.themeStyle.description,
                value = preferences.themeStyle.displayName,
                modifier = Modifier.focusRequester(firstFocus),
                onClick = {
                    val next = if (preferences.themeStyle == ThemeStyle.HOLO_RING) {
                        ThemeStyle.LIQUID_GLASS
                    } else {
                        ThemeStyle.HOLO_RING
                    }
                    onSelectTheme(next)
                },
            )

            SettingsRow(
                title = "Wallpaper Style",
                subtitle = "Cycle animated theme background, dark gradients, or synced custom image",
                value = preferences.wallpaperStyle.displayName,
                onClick = {
                    val available = if (preferences.customWallpaperPath != null) {
                        WallpaperStyle.entries
                    } else {
                        WallpaperStyle.entries.filter { it != WallpaperStyle.CUSTOM_IMAGE }
                    }
                    val nextIdx = (available.indexOf(preferences.wallpaperStyle) + 1) % available.size
                    onSelectWallpaper(available[nextIdx])
                },
            )

            SettingsRow(
                title = "24-Hour Clock",
                subtitle = "Format home screen clock as 24-hour or 12-hour",
                value = if (preferences.use24HourClock) "ON" else "OFF",
                onClick = { onToggle24HourClock(!preferences.use24HourClock) },
            )

            SettingsRow(
                title = "Time-of-Day Greeting",
                subtitle = "Show morning/afternoon/evening greeting on Liquid Glass",
                value = if (preferences.showGreeting) "ON" else "OFF",
                onClick = { onToggleGreeting(!preferences.showGreeting) },
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingSectionHeader("PHONE COMPANION SYNC (SAME WI-FI)")

            SettingsInfoCard(
                title = if (syncStatus.isRunning) {
                    "Sync Server Ready · ${syncStatus.hostAddress}:${syncStatus.port}"
                } else {
                    "Sync Server Starting..."
                },
                subtitle = "Pairing PIN: ${syncStatus.pairingPin}  ·  Service: FireLauncher TV",
            )

            Spacer(modifier = Modifier.height(8.dp))
            SettingSectionHeader("FIRE TV SYSTEM")

            SettingsRow(
                title = "Home Button Redirect",
                subtitle = if (serviceActive) {
                    "Accessibility service active · redirects from Amazon Home to FireLauncher"
                } else {
                    "Requires enabling Accessibility Service (via Fire TV Settings or ADB)"
                },
                value = if (preferences.homeRedirectEnabled) "ON" else "OFF",
                onClick = { onToggleHomeRedirect(!preferences.homeRedirectEnabled) },
            )

            SettingsRow(
                title = "Launch on Boot",
                subtitle = "Automatically open FireLauncher after the Fire TV finishes booting",
                value = if (preferences.launchOnBootEnabled) "ON" else "OFF",
                onClick = { onToggleLaunchOnBoot(!preferences.launchOnBootEnabled) },
            )

            SettingsRow(
                title = "Open Fire TV System Settings",
                subtitle = "Launch Android / Fire OS device settings",
                value = "OPEN",
                onClick = onOpenSystemSettings,
            )

            SettingsInfoCard(
                title = "Accessibility Service Status: ${if (serviceActive) "Active" else "Not Enabled"}",
                subtitle = "FireLauncher does not disable Amazon's launcher. Enable the service via ADB if Fire OS 7 hides Accessibility options.",
            )
        }
    }
}

@Composable
private fun SettingSectionHeader(title: String) {
    Text(
        text = title,
        color = FireThemeTokens.HoloCyan,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val bg = if (focused) Color(0x2EFFFFFF) else Color(0x12FFFFFF)
    val borderColor = if (focused) Color.White else FireThemeTokens.GlassBorder

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(if (focused) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = FireThemeTokens.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = FireThemeTokens.TextSecondary,
                fontSize = 12.sp,
            )
        }
        Box(
            modifier = Modifier
                .padding(start = 16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (focused) Color.White else Color(0x22FFFFFF))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = value,
                color = if (focused) Color(0xFF080C16) else FireThemeTokens.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SettingsInfoCard(
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x0DFFFFFF))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(
            text = title,
            color = FireThemeTokens.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            color = FireThemeTokens.TextSecondary,
            fontSize = 12.sp,
        )
    }
}
