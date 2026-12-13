package com.domenota.arcanum

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.imePadding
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
        // Always use the same edge-to-edge coordinate space. Android must not
        // fit the dialog decor while Compose separately lays out its safe area.
        decorFitsSystemWindows = false,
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
        }) {
            // Non-immersive dialogs consume the real window insets once here.
            // Existing child inset modifiers see the consumed insets; immersive
            // viewers retain control over their own overlays and system bars.
            Box(Modifier.fillMaxSize().then(if (immersive) Modifier else
                Modifier.safeDrawingPadding().imePadding())) { content() }
        }
    }
}
