package com.domenota.arcanum

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

private fun mergeInsets(a:Insets,b:Insets):Insets=Insets.of(
    maxOf(a.left,b.left),maxOf(a.top,b.top),maxOf(a.right,b.right),maxOf(a.bottom,b.bottom))

/** Reserve physical navigation space even when an OEM dialog reports no insets
 * or reports them as already consumed by its parent composition. */
internal fun resolveProtectedDialogInsets(reported:Insets,navigation:Insets,
    minimum:Int,landscape:Boolean):Insets {
    val unknownSide=landscape && navigation.left==0 && navigation.right==0 && navigation.bottom==0
    return Insets.of(
        maxOf(reported.left,if(unknownSide || navigation.left>0)minimum else 0),
        reported.top,
        maxOf(reported.right,if(unknownSide || navigation.right>0)minimum else 0),
        maxOf(reported.bottom,minimum))
}

private fun rootInsets(view:View):WindowInsetsCompat?=ViewCompat.getRootWindowInsets(view)
private fun stableInsets(value:WindowInsetsCompat?,types:Int):Insets =
    value?.getInsetsIgnoringVisibility(types) ?: Insets.NONE

@Composable
private fun protectedDialogSafeModifier(owner:View):Modifier {
    val dialog=LocalView.current
    val density=LocalDensity.current
    val direction=LocalLayoutDirection.current
    val config=LocalConfiguration.current
    val resources=LocalContext.current.resources
    val safe=WindowInsets.safeDrawing
    val nav=WindowInsets.navigationBars
    val ime=WindowInsets.ime
    fun raw(insets:WindowInsets)=Insets.of(insets.getLeft(density,direction),insets.getTop(density),
        insets.getRight(density,direction),insets.getBottom(density))
    val navType=WindowInsetsCompat.Type.navigationBars()
    val safeTypes=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    val host=rootInsets(owner)
    val local=rootInsets(dialog)
    // Window metrics are independent of Compose's consumed-inset hierarchy.
    val metrics=if(Build.VERSION.SDK_INT>=30)runCatching{
        val wm=owner.context.getSystemService(WindowManager::class.java)
        wm?.currentWindowMetrics?.windowInsets?.let{WindowInsetsCompat.toWindowInsetsCompat(it)}
    }.getOrNull() else null
    val navigation=listOf(host,local,metrics).fold(raw(nav)){a,b->mergeInsets(a,stableInsets(b,navType))}
    val reported=listOf(host,local,metrics).fold(mergeInsets(raw(safe),raw(ime))){a,b->
        mergeInsets(a,stableInsets(b,safeTypes))
    }
    val modeId=resources.getIdentifier("config_navBarInteractionMode","integer","android")
    val gesture=modeId!=0 && runCatching{resources.getInteger(modeId)==2}.getOrDefault(false)
    val minimum=with(density){(if(gesture)24 else 48).dp.roundToPx()}
    val bounds=resolveProtectedDialogInsets(mergeInsets(reported,navigation),navigation,minimum,
        config.orientation==Configuration.ORIENTATION_LANDSCAPE)
    // Ordinary physical padding deliberately does not consult the inherited
    // consumed-insets modifier local. Consume only after reserving the space.
    return with(density){
        Modifier.absolutePadding(left=bounds.left.toDp(),top=bounds.top.toDp(),
            right=bounds.right.toDp(),bottom=bounds.bottom.toDp())
            .consumeWindowInsets(WindowInsets(bounds.left,bounds.top,bounds.right,bounds.bottom))
    }
}

/** Full-window Compose measurement; immersive viewers own their overlays.
 * Protected non-immersive windows own a physical safe viewport, regardless of
 * reported/consumed Compose insets. Never change inherited capture policy. */
@Composable
internal fun ProtectedFullscreenWindow(
    onDismissRequest: () -> Unit,
    immersive: Boolean = false,
    content: @Composable () -> Unit
) {
    val owner=LocalView.current
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false,
        securePolicy = SecureFlagPolicy.Inherit
    )) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val diagnostics=(LocalContext.current.applicationContext as? ArcanumApplication)?.diagnostics
        DisposableEffect(window,immersive) {
            if(immersive) window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            onDispose { }
        }
        Box(Modifier.fillMaxSize().testTag("protected_window_viewport").onSizeChanged { size ->
            diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.WINDOW_BOUNDS,value=size.width.toLong(),total=size.height.toLong(),verbose=true)
        }) {
            val safeModifier=if (immersive) Modifier else protectedDialogSafeModifier(owner)
            Box(Modifier.fillMaxSize().then(safeModifier)) { content() }
        }
    }
}
