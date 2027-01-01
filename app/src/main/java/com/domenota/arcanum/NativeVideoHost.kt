package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.TextureView
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/**
 * Compose measures one stable, empty native container. Creating the PlayerView,
 * attaching its surface, changing native layout and preparing playback happen
 * on a posted callback AFTER the first layout, not inside AndroidView.update.
 * All callbacks are main-thread, canceled before the associated player is released.
 */
@OptIn(UnstableApi::class)
internal class NativeVideoHost(context:Context,private val gallery:Boolean,
    private val authorized:()->Boolean,private val diagnostics:DiagnosticJournal?,
    private val onPreviewInvisible: (() -> Unit)? = null):FrameLayout(context) {
    private var child:PlayerView?=null
    private var desiredPlayer:ExoPlayer?=null
    private var prepared:ExoPlayer?=null
    private var desiredResize=AspectRatioFrameLayout.RESIZE_MODE_FIT
    private var desiredRatio=0f
    private var appliedRatio=Float.NaN
    private var disposed=false
    private var scheduled=false
    private var measured=false
    private val reconcile=Runnable {scheduled=false;applyDesired()}

    init {setBackgroundColor(Color.BLACK)}

    fun configure(player:ExoPlayer,resize:Int,ratio:Float) {
        if(disposed)return
        desiredPlayer=player
        desiredResize=resize
        desiredRatio=ratio
        schedule()
    }
    private fun schedule() {
        if(!disposed && isAttachedToWindow && !scheduled) {
            scheduled=true
            if(!post(reconcile))scheduled=false
        }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        schedule()
    }
    override fun onLayout(changed:Boolean,left:Int,top:Int,right:Int,bottom:Int) {
        super.onLayout(changed,left,top,right,bottom)
        if(!measured && width>0 && height>0) {
            measured=true
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_HOST_LAYOUT,
                value=width.toLong(),total=height.toLong(),verbose=true)
        }
        schedule()
    }
    private fun applyDesired() {
        if(disposed || !isAttachedToWindow || width<=0 || height<=0 || !isLaidOut)return
        if(!authorized()) {
            detachPlayer()
            desiredPlayer=null
            return
        }
        val target=desiredPlayer ?: return
        val view=child ?: run {
            val created=(if(gallery)LayoutInflater.from(context)
                .inflate(R.layout.ml_gallery_player_view,this,false) as PlayerView else PlayerView(context)).apply {
                useController = false
                resizeMode=desiredResize
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setBackgroundColor(Color.BLACK)
            }
            child=created
            addView(created,FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,FrameLayout.LayoutParams.MATCH_PARENT))
            // A second native layout must finish before touching the decoder surface.
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_HOST_CREATED)
            return
        }
        if(!view.isAttachedToWindow || !view.isLaidOut || view.width<=0 || view.height<=0)return
        if(!authorized()){detachPlayer();desiredPlayer=null;return}
        if (view.player !== target) {
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_ATTACH)
            view.player=target
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_BOUND)
        }
        if(view.resizeMode!=desiredResize)view.resizeMode=desiredResize
        if(appliedRatio!=desiredRatio) {
            appliedRatio=desiredRatio
            if(desiredRatio>0f && desiredRatio.isFinite())view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
                ?.setAspectRatio(desiredRatio)
        }
        if(prepared!==target && authorized()) {
            prepared=target
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_PREPARE)
            target.prepare()
        }
    }
    /** Copies the app-owned video texture only. System window protection is retained. */
    fun currentFrame(player: ExoPlayer): Bitmap? {
        val host = child ?: return null
        if (disposed || !authorized() || host.player !== player || !isShown) return null
        val texture = host.videoSurfaceView as? TextureView ?: return null
        if (!texture.isAvailable || texture.width <= 0 || texture.height <= 0 ||
            (texture.surfaceTexture?.timestamp ?: 0L) == 0L) return null
        val (width, height) = viewerRenderSize(texture.width, texture.height, 1024)
        val bitmap = try { texture.getBitmap(width, height) }
            catch (_: IllegalStateException) { null }
            catch (_: OutOfMemoryError) { null } ?: return null
        if (authorized() && Color.alpha(bitmap.getPixel(width / 2, height / 2)) != 0) return bitmap
        bitmap.recycle()
        return null
    }

    private fun detachPlayer() {
        child?.player?.let {player->player.pause();child?.player=null}
    }
    private fun cancelPending(){removeCallbacks(reconcile);scheduled=false}
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE && !disposed) onPreviewInvisible?.invoke()
    }

    override fun onDetachedFromWindow() {
        cancelPending()
        detachPlayer()
        super.onDetachedFromWindow()
        if (!disposed) onPreviewInvisible?.invoke()
    }
    fun dispose() {
        if(disposed)return
        disposed=true
        cancelPending()
        detachPlayer()
        desiredPlayer=null
        prepared=null
        diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_VIEW_RELEASE)
    }
}
