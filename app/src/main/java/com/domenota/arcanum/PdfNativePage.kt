package com.domenota.arcanum

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.*

/** ML-style bounded gestures; native detail is just the visible viewport tile. */
@Composable
internal fun PdfNativePage(pdf: NativePdfSession,index: Int,zoom: Float,pan: Offset,night: Boolean,rotation: Int,
    modifier: Modifier,onTap: ()->Unit,onTransform: (Float,Offset)->Unit,matches: List<RectF>,
    visibleOffset: Int,viewportHeight: Int,vertical: Boolean,
    selectingText: Boolean=false,onTextPoint: (Float,Float)->Unit={_,_->}) {
    var bitmap by remember(pdf,index) {mutableStateOf<Bitmap?>(null)}
    var aspect by remember(pdf,index) {mutableFloatStateOf(.7071f)}
    var failed by remember(pdf,index) {mutableStateOf(false)};var retry by remember {mutableIntStateOf(0)}
    var box by remember {mutableStateOf(IntSize.Zero)}
    var detail by remember(pdf,index) {mutableStateOf<Bitmap?>(null)}
    val latestZoom by rememberUpdatedState(zoom);val latestPan by rememberUpdatedState(pan)
    val transform by rememberUpdatedState(onTransform)
    val latestTap by rememberUpdatedState(onTap)
    val latestTextPoint by rememberUpdatedState(onTextPoint)
    LaunchedEffect(pdf,index,retry) {
        failed=false
        try {val size=pdf.size(index);aspect=size.width.toFloat()/size.height;bitmap=pdf.page(index)}
        catch(c: CancellationException){throw c}catch(_: Throwable){failed=true}
    }
    val displayedAspect=(if(rotation%180==0)aspect else 1f/aspect).coerceIn(.05f,20f)
    val density=LocalDensity.current
    val image=bitmap
    val rotated=rotation%180!=0
    fun fit(): Pair<Float,Float> {
        val w=if(rotated)box.height.toFloat() else box.width.toFloat()
        val h=if(rotated)box.width.toFloat() else box.height.toFloat()
        if(w<=0 || h<=0)return 0f to 0f
        val ratio=image?.let {it.width.toFloat()/it.height} ?: aspect
        val fitW=min(w,h*ratio);val fitH=fitW/ratio
        return if(rotated)fitH to fitW else fitW to fitH
    }
    fun limit(z: Float): Offset {val(w,h)=fit();return Offset(((w*z-box.width)/2).coerceAtLeast(0f),((h*z-box.height)/2).coerceAtLeast(0f))}
    val range=limit(zoom);val translation=Offset(pan.x*range.x,pan.y*range.y)
    LaunchedEffect(pdf,index,zoom,pan,box,visibleOffset,rotation,vertical,image) {
        detail=null
        if(zoom>1.3f && rotation%360==0 && vertical && image!=null && box.width>0 && box.height>0) {
            delay(180)
            val(w,h)=fit();val fullW=(w*zoom).roundToInt().coerceIn(1,1_000_000);val fullH=(h*zoom).roundToInt().coerceIn(1,1_000_000)
            val left=(box.width-fullW)/2f+translation.x;val top=(box.height-fullH)/2f+translation.y
            val width=box.width.coerceIn(1,2048)
            val height=min(viewportHeight,(box.height-visibleOffset).coerceAtLeast(1)).coerceIn(1,2048)
            try {detail=pdf.tile(index,width,height,fullW,fullH,(-left).roundToInt(),(visibleOffset-top).roundToInt())}
            catch(c: CancellationException){throw c}catch(_: Throwable){/* Base page remains usable. */}
        }
    }
    val color=if(night)ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f,0f,0f,0f,255f,0f,-1f,0f,0f,255f,0f,0f,-1f,0f,255f,0f,0f,0f,1f,0f))) else null
    Box((if(vertical)modifier.aspectRatio(displayedAspect) else modifier)
        .clipToBounds().onSizeChanged {box=it}
        .pointerInput(pdf,index,selectingText,box,rotation,image,zoom,pan) {
            detectTapGestures(onTap={point->
                if(!selectingText)latestTap()
                else if(image!=null && box.width>0 && box.height>0) {
                    // Inverse of the centered page graphicsLayer (translation, rotation, scale).
                    val angle=rotation*Math.PI/180.0
                    val dx=point.x-box.width/2f-translation.x
                    val dy=point.y-box.height/2f-translation.y
                    val localX=((cos(angle)*dx+sin(angle)*dy)/zoom).toFloat()
                    val localY=((-sin(angle)*dx+cos(angle)*dy)/zoom).toFloat()
                    val (displayW,displayH)=fit()
                    val w=if(rotated)displayH else displayW
                    val h=if(rotated)displayW else displayH
                    if(w>0f && h>0f) {
                        val x=localX/w+.5f;val y=localY/h+.5f
                        if(x in 0f..1f && y in 0f..1f)latestTextPoint(x,y)
                    }
                }
            },onDoubleTap=if(selectingText)null else { _ -> transform(if(latestZoom>1.01f)1f else 2.5f,Offset.Zero) })
        }
        .pointerInput(pdf,index,box,rotation,image,selectingText) {
            if(selectingText)return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed=false)
                var active=latestZoom>1.01f
                while(true) {
                    val event=awaitPointerEvent();val pressed=event.changes.filter {it.pressed}
                    if(pressed.isEmpty())break
                    if(pressed.size>=2)active=true
                    if(!active)continue
                    val before=limit(latestZoom);val next=(latestZoom*event.calculateZoom()).coerceIn(1f,5f);val after=limit(next)
                    val movement=event.calculatePan();val current=latestPan
                    val x=if(after.x>0)((current.x*before.x+movement.x)/after.x).coerceIn(-1f,1f) else 0f
                    val y=if(after.y>0)((current.y*before.y+movement.y)/after.y).coerceIn(-1f,1f) else 0f
                    transform(next,Offset(x,y));event.changes.forEach {it.consume()}
                }
            }
        },contentAlignment=Alignment.Center) {
        if(image==null) {
            if(failed)TextButton(onClick={retry++}) {Text("Повторить страницу ${index+1}")}
            else Text("Страница ${index+1}")
        } else {
            val groupWidth=with(density) {(if(rotated)box.height else box.width).toDp()}
            val groupHeight=with(density) {(if(rotated)box.width else box.height).toDp()}
            Box(Modifier.requiredSize(groupWidth,groupHeight).graphicsLayer {
                scaleX=zoom;scaleY=zoom;rotationZ=rotation.toFloat();translationX=translation.x;translationY=translation.y
            }) {
                Image(image.asImageBitmap(),"Страница ${index+1}",Modifier.fillMaxSize(),contentScale=ContentScale.Fit,colorFilter=color)
                if(matches.isNotEmpty())Canvas(Modifier.fillMaxSize()) {
                    val ratio=image.width.toFloat()/image.height
                    val w=min(size.width,size.height*ratio);val h=w/ratio;val left=(size.width-w)/2;val top=(size.height-h)/2
                    matches.forEach {r->drawRect(Color(0xFFFFC000).copy(alpha=.35f),Offset(left+r.left*w,top+r.top*h),Size((r.right-r.left)*w,(r.bottom-r.top)*h))}
                }
            }
            detail?.let {tile->
                Image(tile.asImageBitmap(),null,Modifier.align(Alignment.TopStart)
                    .offset(y=with(density){visibleOffset.toDp()})
                    .size(with(density){tile.width.toDp()},with(density){tile.height.toDp()}),colorFilter=color)
                // Keep search highlight visible above detail as well.
                if(matches.isNotEmpty())Canvas(Modifier.matchParentSize()) {
                    val(w,h)=fit();val left=(size.width-w*zoom)/2+translation.x;val top=(size.height-h*zoom)/2+translation.y
                    matches.forEach {r->drawRect(Color(0xFFFFC000).copy(alpha=.35f),Offset(left+r.left*w*zoom,top+r.top*h*zoom),Size((r.right-r.left)*w*zoom,(r.bottom-r.top)*h*zoom))}
                }
            }
        }
    }
}
