package com.domenota.arcanum

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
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

// Conservative floor independent of the reported gesture/three-button mode.
// The visible dialog must end before the system touch region, not at its edge.
internal val ProtectedDialogNavigationFloor=64.dp
internal val ProtectedDialogNavigationGap=12.dp

/** Reserve the larger of the reported navigation touch region and our floor,
 * plus a separate visual/touch clearance. IME is a separate obstruction: do
 * not stack the navigation reserve on top of a full keyboard inset. */
internal fun resolveProtectedDialogInsets(reported:Insets,navigation:Insets,
    minimum:Int,clearance:Int,landscape:Boolean,imeBottom:Int=0):Insets {
    val unknownSide=landscape && navigation.left==0 && navigation.right==0
    fun side(reportedSide:Int,navSide:Int):Int =
        if(unknownSide || navSide>0)
            maxOf(reportedSide,navSide,minimum)+clearance
        else reportedSide
    return Insets.of(
        side(reported.left,navigation.left),
        reported.top,
        side(reported.right,navigation.right),
        maxOf(maxOf(reported.bottom,navigation.bottom,minimum)+clearance,imeBottom))
}

private fun rootInsets(view:View):WindowInsetsCompat?=ViewCompat.getRootWindowInsets(view)
private fun stableInsets(value:WindowInsetsCompat?,types:Int):Insets =
    value?.getInsetsIgnoringVisibility(types) ?: Insets.NONE

@Composable
private fun protectedDialogSafeModifier(hostViewport: HostViewport, owner: View, fullEditor: Boolean): Modifier {
    val dialog=LocalView.current
    val density=LocalDensity.current
    val direction=LocalLayoutDirection.current
    val safe=WindowInsets.safeDrawing
    val nav=WindowInsets.navigationBars
    val touch=WindowInsets.tappableElement
    val mandatory=WindowInsets.mandatorySystemGestures
    val ime=WindowInsets.ime
    fun raw(insets:WindowInsets)=Insets.of(insets.getLeft(density,direction),insets.getTop(density),
        insets.getRight(density,direction),insets.getBottom(density))
    val navType=WindowInsetsCompat.Type.navigationBars() or
        WindowInsetsCompat.Type.tappableElement() or WindowInsetsCompat.Type.mandatorySystemGestures()
    val safeTypes=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    val host=rootInsets(hostViewport.root)
    val parent=rootInsets(owner)
    val local=rootInsets(dialog)
    // Window metrics are independent of Compose's consumed-inset hierarchy.
    val metrics=if(Build.VERSION.SDK_INT>=30)runCatching{
        val wm=hostViewport.root.context.getSystemService(WindowManager::class.java)
        wm?.currentWindowMetrics?.windowInsets?.let{WindowInsetsCompat.toWindowInsetsCompat(it)}
    }.getOrNull() else null
    val navigation=listOf(host,parent,local,metrics).fold(mergeInsets(mergeInsets(raw(nav),raw(touch)),raw(mandatory))){a,b->mergeInsets(a,stableInsets(b,navType))}
    val reported=listOf(host,parent,local,metrics).fold(raw(safe)){a,b->
        mergeInsets(a,stableInsets(b,safeTypes))
    }
    val minimum=if (fullEditor) 0 else with(density){ProtectedDialogNavigationFloor.roundToPx()}
    val clearance=if (fullEditor) 0 else with(density){ProtectedDialogNavigationGap.roundToPx()}
    // A fullscreen editor uses the actual cutout, system bars and IME.
    // A nested editor must not inherit the previous viewer's top obstruction.
    val editorTopTypes=WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
    val editorTop=maxOf(raw(WindowInsets.statusBars).top,raw(WindowInsets.displayCutout).top,
        stableInsets(local,editorTopTypes).top,stableInsets(metrics,editorTopTypes).top)
    val editorReported=if(fullEditor)Insets.of(reported.left,editorTop,reported.right,reported.bottom) else reported
    val bounds=resolveProtectedDialogInsets(editorReported,navigation,minimum,clearance,
        isWideViewport(hostViewport.size.width, hostViewport.size.height),raw(ime).bottom)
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
internal val LocalArcanumWindowSecure = compositionLocalOf<Boolean?> { null }

@Composable
internal fun ProtectedFullscreenWindow(
    onDismissRequest: () -> Unit,
    immersive: Boolean = false,
    fullEditor: Boolean = false,
    dismissOnClickOutside: Boolean = true,
    content: @Composable () -> Unit
) {
    val owner=LocalView.current
    val hostViewport = currentHostViewport()
    val securePolicy = when (LocalArcanumWindowSecure.current) {
        true -> SecureFlagPolicy.SecureOn
        false -> SecureFlagPolicy.SecureOff
        null -> SecureFlagPolicy.Inherit
    }
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(
        // Compose 1.7 replaces native measure specs with resource display
        // dimensions when this flag is false. Keep native measurement and
        // explicitly make the underlying Window fill its current parent.
        usePlatformDefaultWidth = true,
        decorFitsSystemWindows = false,
        securePolicy = securePolicy,
        dismissOnClickOutside = dismissOnClickOutside,
    )) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.let {
                val fill = WindowManager.LayoutParams.MATCH_PARENT
                if (it.attributes.gravity != Gravity.CENTER) it.setGravity(Gravity.CENTER)
                if (it.attributes.width != fill || it.attributes.height != fill) it.setLayout(fill, fill)
            }
        }
        val diagnostics=(LocalContext.current.applicationContext as? ArcanumApplication)?.diagnostics
        val editorBackground=MaterialTheme.colorScheme.background
        DisposableEffect(window,immersive,fullEditor,editorBackground) {
            if(immersive) window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            else if(fullEditor) window?.setBackgroundDrawable(ColorDrawable(editorBackground.toArgb()))
            onDispose { }
        }
        CompositionLocalProvider(LocalHostViewport provides hostViewport) {
        Box(Modifier.fillMaxSize().then(if(fullEditor && !immersive)Modifier.background(editorBackground) else Modifier).testTag("protected_window_viewport").onSizeChanged { size ->
            diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.WINDOW_BOUNDS,value=size.width.toLong(),total=size.height.toLong(),verbose=true)
        }) {
            val safeModifier=if (immersive) Modifier else protectedDialogSafeModifier(hostViewport,owner,fullEditor)
            Box(Modifier.fillMaxSize().then(safeModifier).testTag("protected_window_safe_content")) { content() }
        }
        }
    }
}
