package com.example.firelauncher.core.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Triggers [onLongPress] when the user holds OK/Enter or presses the Fire TV Menu key.
 * Swallows the subsequent key-up after a long press so it does not also fire click.
 */
fun Modifier.onTvLongPress(onLongPress: () -> Unit): Modifier = composed {
    var longPressTriggered by remember { mutableStateOf(false) }

    onPreviewKeyEvent { keyEvent ->
        val native = keyEvent.nativeKeyEvent
        val code = native.keyCode

        if (code == AndroidKeyEvent.KEYCODE_MENU && keyEvent.type == KeyEventType.KeyDown) {
            onLongPress()
            return@onPreviewKeyEvent true
        }

        val isOkKey = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
            code == AndroidKeyEvent.KEYCODE_ENTER ||
            code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER

        if (!isOkKey) return@onPreviewKeyEvent false

        when (keyEvent.type) {
            KeyEventType.KeyDown -> {
                if (native.repeatCount == 0) {
                    longPressTriggered = false
                    false
                } else {
                    if (!longPressTriggered) {
                        longPressTriggered = true
                        onLongPress()
                    }
                    true
                }
            }
            KeyEventType.KeyUp -> {
                if (longPressTriggered) {
                    longPressTriggered = false
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }
}
