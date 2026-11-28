package com.example.firelauncher.feature.home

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.example.firelauncher.core.model.AppTile
import com.example.firelauncher.core.model.ThemeStyle
import com.example.firelauncher.feature.themes.FireThemeTokens

data class ContextAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@Composable
fun CardContextMenu(
    app: AppTile,
    index: Int,
    totalFavorites: Int,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRemove: () -> Unit,
    onAppInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val actions = remember(app.packageName, index, totalFavorites) {
        buildList {
            if (index > 0) {
                add(ContextAction("Move Left", Icons.AutoMirrored.Rounded.ArrowBack, onMoveLeft))
            }
            if (index < totalFavorites - 1) {
                add(ContextAction("Move Right", Icons.AutoMirrored.Rounded.ArrowForward, onMoveRight))
            }
            add(ContextAction("Remove from Home", Icons.Rounded.DeleteOutline, onRemove))
            add(ContextAction("App Info", Icons.Rounded.Info, onAppInfo))
        }
    }

    ActionMenuOverlay(
        title = app.label.uppercase(),
        actions = actions,
        onDismiss = onDismiss,
    )
}

@Composable
fun LauncherMoreMenu(
    currentTheme: ThemeStyle,
    onAllApps: () -> Unit,
    onSettings: () -> Unit,
    onToggleTheme: () -> Unit,
    onDismiss: () -> Unit,
) {
    val nextThemeLabel = if (currentTheme == ThemeStyle.LIQUID_GLASS) {
        "Theme · Holo Ring"
    } else {
        "Theme · Liquid Glass"
    }

    val actions = remember(currentTheme) {
        listOf(
            ContextAction("All apps", Icons.Rounded.GridView, onAllApps),
            ContextAction("Settings", Icons.Rounded.Settings, onSettings),
            ContextAction(nextThemeLabel, Icons.Rounded.Palette, onToggleTheme),
        )
    }

    ActionMenuOverlay(
        title = "MENU",
        actions = actions,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ActionMenuOverlay(
    title: String,
    actions: List<ContextAction>,
    onDismiss: () -> Unit,
) {
    BackHandler { onDismiss() }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        firstFocus.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA6000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(300.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xF2101522))
                .border(1.dp, FireThemeTokens.GlassBorder, RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                color = FireThemeTokens.TextSecondary,
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )

            actions.forEachIndexed { idx, action ->
                ContextMenuItem(
                    action = action,
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    onSelect = {
                        onDismiss()
                        action.onClick()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ContextMenuItem(
    action: ContextAction,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val bg = if (focused) Color.White else Color.Transparent
    val fg = if (focused) Color(0xFF080C16) else FireThemeTokens.TextPrimary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = action.label,
            color = fg,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
