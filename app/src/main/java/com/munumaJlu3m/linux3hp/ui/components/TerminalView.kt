package com.munumaJlu3m.linux3hp.ui.components

import android.content.Context
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets as ComposeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.munumaJlu3m.linux3hp.core.TerminalBuffer
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import java.nio.charset.StandardCharsets

class PtyInputHostView(
    context: Context,
    var onSendBytes: (ByteArray) -> Unit,
    var ctrlProvider: () -> Boolean,
    var altProvider: () -> Boolean,
    var onConsumeModifiers: () -> Unit
) : View(context) {
    private val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun showKeyboard() {
        requestFocus()
        imm.showSoftInput(this, 0)
    }

    fun toggleKeyboard() {
        requestFocus()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val visible = rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
            if (visible) {
                imm.hideSoftInputFromWindow(windowToken, 0)
            } else {
                imm.showSoftInput(this, 0)
            }
        } else {
            imm.showSoftInput(this, 0)
        }
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val str = text?.toString().orEmpty()
                if (str.isNotEmpty()) {
                    forwardText(str)
                }
                return true
            }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val str = text?.toString().orEmpty()
                if (str.isNotEmpty()) {
                    forwardText(str)
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (beforeLength > 0) {
                    onSendBytes(ByteArray(beforeLength) { 0x7F })
                }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                return this@PtyInputHostView.dispatchKeyEvent(event)
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_MULTIPLE) {
            val chars = event.characters
            if (!chars.isNullOrEmpty()) {
                forwardText(chars)
                return true
            }
            val code = event.unicodeChar
            if (code != 0) {
                forwardText(String(Character.toChars(code)))
                return true
            }
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val handled = when (event.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                onSendBytes(byteArrayOf('\r'.code.toByte()))
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                onSendBytes(byteArrayOf(0x7F))
                true
            }
            KeyEvent.KEYCODE_TAB -> {
                onSendBytes(byteArrayOf('\t'.code.toByte()))
                true
            }
            KeyEvent.KEYCODE_ESCAPE -> {
                onSendBytes(byteArrayOf(0x1B))
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                onSendBytes("\u001b[A".toByteArray())
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                onSendBytes("\u001b[B".toByteArray())
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                onSendBytes("\u001b[C".toByteArray())
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                onSendBytes("\u001b[D".toByteArray())
                true
            }
            else -> {
                val ch = event.unicodeChar
                if (ch != 0) {
                    forwardText(String(Character.toChars(ch)), event.isCtrlPressed, event.isAltPressed)
                    true
                } else {
                    false
                }
            }
        }
        return if (handled) true else super.dispatchKeyEvent(event)
    }

    private fun forwardText(text: String, hwCtrl: Boolean = false, hwAlt: Boolean = false) {
        val ctrl = ctrlProvider() || hwCtrl
        val alt = altProvider() || hwAlt
        if (ctrl && text.length == 1) {
            val c = text[0].uppercaseChar()
            if (c in 'A'..'Z') {
                val code = (c.code - 'A'.code + 1).toByte()
                onSendBytes(if (alt) byteArrayOf(0x1B, code) else byteArrayOf(code))
                onConsumeModifiers()
                return
            }
        }
        val raw = text.toByteArray(StandardCharsets.UTF_8)
        if (alt) {
            onSendBytes(byteArrayOf(0x1B) + raw)
            onConsumeModifiers()
        } else {
            onSendBytes(raw)
        }
    }
}

@Composable
fun TerminalView(
    buffer: TerminalBuffer,
    version: Long,
    onSendBytes: (ByteArray) -> Unit,
    ctrlActive: Boolean,
    altActive: Boolean,
    onConsumeModifiers: () -> Unit,
    onHostViewReady: (PtyInputHostView) -> Unit,
    fontSizeSp: Float = 13f,
    fullscreenMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    val listState = rememberLazyListState()
    val lines = remember(version) { buffer.snapshotLines() }
    val hostRef = remember { mutableListOf<PtyInputHostView>() }

    LaunchedEffect(lines.size, version) {
        if (lines.isNotEmpty()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .pointerInput(Unit) {
                detectTapGestures {
                    hostRef.firstOrNull()?.showKeyboard()
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PtyInputHostView(
                    context = ctx,
                    onSendBytes = onSendBytes,
                    ctrlProvider = { ctrlActive },
                    altProvider = { altActive },
                    onConsumeModifiers = onConsumeModifiers
                ).also { view ->
                    hostRef.clear()
                    hostRef.add(view)
                    onHostViewReady(view)
                    view.post { view.requestFocus() }
                }
            },
            update = { view ->
                view.onSendBytes = onSendBytes
                view.ctrlProvider = { ctrlActive }
                view.altProvider = { altActive }
                view.onConsumeModifiers = onConsumeModifiers
            },
            modifier = Modifier.size(1.dp)
        )

        val insetModifier = if (fullscreenMode) {
            Modifier.windowInsetsPadding(ComposeWindowInsets.displayCutout)
        } else {
            Modifier.statusBarsPadding()
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(insetModifier)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 68.dp, bottom = 120.dp)
        ) {
            itemsIndexed(lines) { index, line ->
                Text(
                    text = if (index == lines.lastIndex) "$line▌" else line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.38f).sp,
                    color = palette.textPrimary
                )
            }
        }
    }
}
