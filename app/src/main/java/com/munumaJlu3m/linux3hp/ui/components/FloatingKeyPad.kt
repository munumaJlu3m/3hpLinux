package com.munumaJlu3m.linux3hp.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.munumaJlu3m.linux3hp.core.KeyboardLayoutProfile
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

data class SpecialKeyAction(
    val label: String,
    val keyCode: Int,
    val ptySequence: ByteArray
)

object SpecialKeyTable {
    val primary = listOf(
        SpecialKeyAction("ESC", KeyEvent.KEYCODE_ESCAPE, byteArrayOf(0x1B)),
        SpecialKeyAction("TAB", KeyEvent.KEYCODE_TAB, byteArrayOf(0x09)),
        SpecialKeyAction("←", KeyEvent.KEYCODE_DPAD_LEFT, "\u001b[D".toByteArray()),
        SpecialKeyAction("↓", KeyEvent.KEYCODE_DPAD_DOWN, "\u001b[B".toByteArray()),
        SpecialKeyAction("↑", KeyEvent.KEYCODE_DPAD_UP, "\u001b[A".toByteArray()),
        SpecialKeyAction("→", KeyEvent.KEYCODE_DPAD_RIGHT, "\u001b[C".toByteArray()),
        SpecialKeyAction("HOME", KeyEvent.KEYCODE_MOVE_HOME, "\u001b[H".toByteArray()),
        SpecialKeyAction("END", KeyEvent.KEYCODE_MOVE_END, "\u001b[F".toByteArray()),
        SpecialKeyAction("PGUP", KeyEvent.KEYCODE_PAGE_UP, "\u001b[5~".toByteArray()),
        SpecialKeyAction("PGDN", KeyEvent.KEYCODE_PAGE_DOWN, "\u001b[6~".toByteArray()),
        SpecialKeyAction("DEL", KeyEvent.KEYCODE_FORWARD_DEL, "\u001b[3~".toByteArray())
    )

    val fnKeys = listOf(
        SpecialKeyAction("F1", KeyEvent.KEYCODE_F1, "\u001bOP".toByteArray()),
        SpecialKeyAction("F2", KeyEvent.KEYCODE_F2, "\u001bOQ".toByteArray()),
        SpecialKeyAction("F3", KeyEvent.KEYCODE_F3, "\u001bOR".toByteArray()),
        SpecialKeyAction("F4", KeyEvent.KEYCODE_F4, "\u001bOS".toByteArray()),
        SpecialKeyAction("F5", KeyEvent.KEYCODE_F5, "\u001b[15~".toByteArray()),
        SpecialKeyAction("F6", KeyEvent.KEYCODE_F6, "\u001b[17~".toByteArray()),
        SpecialKeyAction("F7", KeyEvent.KEYCODE_F7, "\u001b[18~".toByteArray()),
        SpecialKeyAction("F8", KeyEvent.KEYCODE_F8, "\u001b[19~".toByteArray()),
        SpecialKeyAction("F9", KeyEvent.KEYCODE_F9, "\u001b[20~".toByteArray()),
        SpecialKeyAction("F10", KeyEvent.KEYCODE_F10, "\u001b[21~".toByteArray()),
        SpecialKeyAction("F11", KeyEvent.KEYCODE_F11, "\u001b[23~".toByteArray()),
        SpecialKeyAction("F12", KeyEvent.KEYCODE_F12, "\u001b[24~".toByteArray())
    )
}

@Composable
fun FloatingKeyPad(
    ctrlActive: Boolean,
    altActive: Boolean,
    shiftActive: Boolean,
    activeWorkspace: Int,
    workspaceCount: Int,
    showMousePadToggle: Boolean,
    mousePadOpen: Boolean,
    keyboardLayout: KeyboardLayoutProfile,
    onCycleKeyboardLayout: () -> Unit,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onToggleShift: () -> Unit,
    onSwitchWorkspace: (Int) -> Unit,
    onToggleMousePad: () -> Unit,
    onSendSpecialKey: (SpecialKeyAction) -> Unit,
    onToggleIme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    var showFnRow by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surface.copy(alpha = 0.94f))
            .border(1.dp, palette.border, RoundedCornerShape(20.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showFnRow) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (ws in 0 until workspaceCount.coerceIn(2, 4)) {
                    KeyPill(
                        label = "D${ws + 1}",
                        active = ws == activeWorkspace,
                        onClick = { onSwitchWorkspace(ws) }
                    )
                }
                SpecialKeyTable.fnKeys.forEach { action ->
                    KeyPill(
                        label = action.label,
                        active = false,
                        onClick = { onSendSpecialKey(action) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeyPill(label = "IME", active = false, onClick = onToggleIme)
            KeyPill(label = keyboardLayout.shortLabel, active = false, onClick = onCycleKeyboardLayout)
            if (showMousePadToggle) {
                KeyPill(label = "PTR", active = mousePadOpen, onClick = onToggleMousePad)
            }
            KeyPill(label = "CTRL", active = ctrlActive, onClick = onToggleCtrl)
            KeyPill(label = "ALT", active = altActive, onClick = onToggleAlt)
            KeyPill(label = "SHIFT", active = shiftActive, onClick = onToggleShift)
            KeyPill(label = "FN", active = showFnRow, onClick = { showFnRow = !showFnRow })

            SpecialKeyTable.primary.forEach { action ->
                KeyPill(
                    label = action.label,
                    active = false,
                    onClick = { onSendSpecialKey(action) }
                )
            }
        }
    }
}

@Composable
private fun KeyPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) palette.accentBg else palette.surfaceElevated)
            .border(1.dp, if (active) palette.accentBg else palette.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) palette.accentFg else palette.textPrimary
        )
    }
}
