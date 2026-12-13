package com.domenota.arcanum

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy

/** ML EditorWindow normal measure path: never derive window height from screenHeightDp.
 * Keep inherited capture policy; immersive viewers own their system bar visibility separately.
 */
@Composable
internal fun ProtectedFullscreenWindow(
    onDismissRequest: () -> Unit,
    immersive: Boolean = false,
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = !immersive,
        securePolicy = SecureFlagPolicy.Inherit
    )) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val diagnostics=(LocalContext.current.applicationContext as? ArcanumApplication)?.diagnostics
        DisposableEffect(window,immersive) {
            if(immersive) window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            onDispose { }
        }
        // Compose is the sole owner of window measurement. Do not call setLayout
        // from recomposition: the IME and the dialog previously fought over height.
        Box(Modifier.fillMaxSize().onSizeChanged { size ->
            diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.WINDOW_BOUNDS,value=size.width.toLong(),total=size.height.toLong(),verbose=true)
        }) { content() }
    }
}
