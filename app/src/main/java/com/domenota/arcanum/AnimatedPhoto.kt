package com.domenota.arcanum

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Animatable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

internal data class PhotoAnimation(val isAnimated: Boolean=false,val drawable: Drawable?=null,val warning: String?=null)

internal fun decodePhotoAnimation(file: File): PhotoAnimation {
    val header=ByteArray(21)
    val size=file.inputStream().use {input->
        var count=0
        while(count<header.size) {
            val read=input.read(header,count,header.size-count)
            if(read<=0)break
            count+=read
        }
        count
    }
    fun ascii(offset: Int,value: String)=size>=offset+value.length &&
        value.indices.all {header[offset+it].toInt()==value[it].code}
    val candidate=ascii(0,"GIF87a") || ascii(0,"GIF89a") ||
        (ascii(0,"RIFF") && ascii(8,"WEBP") && ascii(12,"VP8X") && size>=21 && (header[20].toInt() and 2)!=0)
    if(!candidate)return PhotoAnimation()
    if(Build.VERSION.SDK_INT<28)return PhotoAnimation(true,warning="Анимация доступна с Android 9. Показан первый кадр.")
    if(file.length()>32L*1024*1024)return PhotoAnimation(true,warning="Большая анимация: показан первый кадр.")
    return try {decodeAnimatedApi28(file)}
    catch(_: Exception){PhotoAnimation(true,warning="Не удалось воспроизвести анимацию. Показан первый кадр.")}
    catch(_: OutOfMemoryError){PhotoAnimation(true,warning="Недостаточно памяти для анимации. Показан первый кадр.")}
}

@RequiresApi(28)
private fun decodeAnimatedApi28(file: File): PhotoAnimation {
    val drawable=ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) {decoder,info,_->
        val width=info.size.width;val height=info.size.height
        require(width>0 && height>0)
        val sample=photoSampleSize(width,height,1280)
        decoder.setTargetSampleSize(sample)
        decoder.setOnPartialImageListener {false}
    }
    if(drawable !is AnimatedImageDrawable)return PhotoAnimation()
    drawable.repeatCount=AnimatedImageDrawable.REPEAT_INFINITE
    return PhotoAnimation(true,drawable)
}

/** The platform drawable is attached only to the current authorized viewer. */
@Composable
internal fun AnimatedPhotoView(drawable: Drawable,description: String,photos: PrivatePhotos,modifier: Modifier) {
    val owner=LocalLifecycleOwner.current
    val animation=drawable as? Animatable
    DisposableEffect(drawable,owner,photos) {
        fun start() {if(photos.canView() && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))animation?.start()}
        val observer=LifecycleEventObserver {_,event->
            when(event) {
                Lifecycle.Event.ON_START->start()
                Lifecycle.Event.ON_STOP,Lifecycle.Event.ON_DESTROY->animation?.stop()
                else->Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        start()
        onDispose {owner.lifecycle.removeObserver(observer);animation?.stop()}
    }
    AndroidView(factory={context->ImageView(context).apply {
        scaleType=ImageView.ScaleType.FIT_CENTER
        contentDescription=description
        setImageDrawable(drawable)
        if(photos.canView() && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))animation?.start()
    }},modifier=modifier,update={view->
        if(!photos.canView()){animation?.stop();view.setImageDrawable(null)}
        else if(view.drawable!==drawable){view.setImageDrawable(drawable)
            if(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))animation?.start()}
    })
}
