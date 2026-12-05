package com.domenota.arcanum

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
        usePlatformDefaultWidth = true,
        decorFitsSystemWindows = !immersive,
        securePolicy = SecureFlagPolicy.Inherit
    )) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (window != null) {
                if (window.attributes.width != WindowManager.LayoutParams.MATCH_PARENT ||
                    window.attributes.height != WindowManager.LayoutParams.MATCH_PARENT)
                    window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                if (immersive && window.decorView.background !is ColorDrawable)
                    window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            }
        }
        content()
    }
}
