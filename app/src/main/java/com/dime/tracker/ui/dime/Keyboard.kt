package com.dime.tracker.ui.dime

import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.delay

/**
 * Inside a sheet: the keyboard is drawn over it, and nothing in it moves. The sheet's window never hears about the
 * keyboard, as Material's sheets otherwise always make room for it.
 */
@Composable
internal fun KeyboardOverSheet() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = generateSequence<Any>(view) { (it as? View)?.parent }
            .filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        val decor = window?.decorView
        if (window != null && decor != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            ViewCompat.setOnApplyWindowInsetsListener(decor) { v, insets ->
                val ime = WindowInsetsCompat.Type.ime()
                ViewCompat.onApplyWindowInsets(
                    v,
                    WindowInsetsCompat.Builder(insets).setInsets(ime, Insets.NONE).setVisible(ime, false).build()
                )
            }
            ViewCompat.setWindowInsetsAnimationCallback(decor, object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
                override fun onProgress(insets: WindowInsetsCompat, runningAnimations: MutableList<WindowInsetsAnimationCompat>) = insets
            })
            ViewCompat.requestApplyInsets(decor)
        }
        onDispose {
            if (decor != null) {
                ViewCompat.setOnApplyWindowInsetsListener(decor, null)
                ViewCompat.setWindowInsetsAnimationCallback(decor, null)
            }
        }
    }
}

/**
 * Keeps the keyboard up while any field in [content] is focused: moving between fields asks for it to be hidden and
 * shown again, so hiding is ignored here, and it comes back if it went anyway. It goes when the sheet closes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeepKeyboard(content: @Composable () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val staying = remember(keyboard) {
        object : SoftwareKeyboardController {
            override fun show() { keyboard?.show() }
            override fun hide() = Unit
        }
    }
    var editing by remember { mutableStateOf(false) }
    val visible = WindowInsets.isImeVisible
    val inFront = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(editing, visible, inFront) {
        if (editing && inFront && !visible) {
            // Long enough for a keyboard that is already on its way.
            delay(40)
            keyboard?.show()
        }
    }
    CompositionLocalProvider(LocalSoftwareKeyboardController provides staying) {
        Box(Modifier.onFocusChanged { editing = it.hasFocus }) { content() }
    }
}
