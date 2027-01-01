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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.*

/** Full-width continuous reading with bounded native viewport detail.
 * Zoom never disables vertical list scrolling. Only pinch and horizontal drag
 * claim gestures; the document remains unchanged. */
@Composable
internal fun PdfNativePage(pdf: NativePdfSession,index: Int,zoom: Float,pan: Offset,night: Boolean,rotation: Int,
    modifier: Modifier,onTap: ()->Unit,onTransform: (Float,Offset)->Unit,matches: List<RectF>,
    visibleOffset: Int,viewportHeight: Int,vertical: Boolean,
    selectingText: Boolean=false,onTextPoint: (Float,Float)->Unit={_,_->},
    crop:PdfCrop=PdfCrop(),horizontalLocked:Boolean=false) {
    var bitmap by remember(pdf,index){mutableStateOf<Bitmap?>(null)}
    var aspect by remember(pdf,index){mutableFloatStateOf(.7071f)}
    var failed by remember(pdf,index){mutableStateOf(false)}
    var retry by remember{mutableIntStateOf(0)}
    var box by remember{mutableStateOf(IntSize.Zero)}
    var detail by remember(pdf,index){mutableStateOf<Bitmap?>(null)}
    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(pan)
    val transform by rememberUpdatedState(onTransform)
    val latestTap by rememberUpdatedState(onTap)
    val latestTextPoint by rememberUpdatedState(onTextPoint)
    val latestLock by rememberUpdatedState(horizontalLocked)
    val latestCrop by rememberUpdatedState(crop)
    val latestBox by rememberUpdatedState(box)
    LaunchedEffect(pdf,index,retry){
        failed=false
        try{val size=pdf.size(index);aspect=size.width.toFloat()/size.height;bitmap=pdf.page(index)}
        catch(c:CancellationException){throw c}catch(_:Throwable){failed=true}
    }
    val rotated=rotation%180!=0
    val displayedAspect=(if(rotated)1f/aspect else aspect).coerceIn(.05f,20f)
    val image=bitmap
    val density=LocalDensity.current
    fun geometry(z:Float,position:Offset):PdfPageGeometry {
        val b=latestBox
        val h=if(vertical)b.width/pdfReadingAspect(displayedAspect,z,latestCrop) else b.height.toFloat()
        return pdfPageGeometry(b.width.toFloat(),h,displayedAspect,z,latestCrop,position.x,position.y,vertical)
    }
    val g=pdfPageGeometry(box.width.toFloat(),box.height.toFloat(),displayedAspect,zoom,crop,pan.x,pan.y,vertical)
    val color=if(night)ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f,0f,0f,0f,255f,0f,-1f,0f,0f,255f,0f,0f,-1f,0f,255f,0f,0f,0f,1f,0f))) else null
    LaunchedEffect(pdf,index,zoom,pan,box,visibleOffset,viewportHeight,rotation,vertical,image,crop){
        detail=null
        if((zoom>1.3f || crop.width<.99f || crop.height<.99f) && rotation%360==0 && vertical && image!=null && box.width>0 && box.height>0){
            delay(180)
            val fullW=g.width.roundToInt().coerceIn(1,1_000_000)
            val fullH=g.height.roundToInt().coerceIn(1,1_000_000)
            val width=box.width.coerceIn(1,2048)
            val height=min(viewportHeight,(box.height-visibleOffset).coerceAtLeast(1)).coerceIn(1,2048)
            try{detail=pdf.tile(index,width,height,fullW,fullH,(-g.left).roundToInt(),(visibleOffset-g.top).roundToInt())}
            catch(c:CancellationException){throw c}catch(_:Throwable){}
        }
    }
    val latestGeometry by rememberUpdatedState(g)
    Box((if(vertical)modifier.aspectRatio(pdfReadingAspect(displayedAspect,zoom,crop)) else modifier)
        .clipToBounds().onSizeChanged{box=it}
        .pointerInput(pdf,index,selectingText,rotation,image){
            detectTapGestures(onTap={point->
                if(!selectingText)latestTap()
                else {
                    val geo=latestGeometry
                    if(geo.width>0 && geo.height>0 && point.x>=geo.cropLeft && point.x<=geo.cropRight && point.y>=geo.cropTop && point.y<=geo.cropBottom){
                        val angle=rotation*Math.PI/180.0
                        val dx=point.x-(geo.left+geo.width/2f)
                        val dy=point.y-(geo.top+geo.height/2f)
                        val w=if(rotated)geo.height else geo.width
                        val h=if(rotated)geo.width else geo.height
                        val x=((cos(angle)*dx+sin(angle)*dy)/w+.5).toFloat()
                        val y=((-sin(angle)*dx+cos(angle)*dy)/h+.5).toFloat()
                        if(x in 0f..1f && y in 0f..1f)latestTextPoint(x,y)
                    }
                }
            },onDoubleTap=if(selectingText)null else { _ ->
                val next=if(latestZoom>1.01f)1f else 2.5f
                transform(next,Offset(if(latestLock)latestPan.x else 0f,0f))
            })
        }
        .pointerInput(pdf,index,rotation,image,selectingText,vertical,displayedAspect){
            if(selectingText)return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed=false)
                var mode=0 // 0 pending, 1 horizontal/page pan, 2 pinch, 3 list scroll
                var z=latestZoom;var position=latestPan
                var accumulated=Offset.Zero
                while(true){
                    val event=awaitPointerEvent(PointerEventPass.Main)
                    val pressed=event.changes.count{it.pressed}
                    if(pressed==0)break
                    if(pressed>=2 && mode!=3)mode=2
                    val movement=event.calculatePan()
                    if(mode==0){
                        accumulated+=movement
                        if(accumulated.getDistance()>viewConfiguration.touchSlop){
                            mode=if(vertical){
                                if(!latestLock && z>1.01f && abs(accumulated.x)>abs(accumulated.y))1 else 3
                            }else if(z>1.01f)1 else 3
                        }
                    }
                    if(mode!=1 && mode!=2)continue
                    val before=geometry(z,position)
                    val next=if(mode==2)(z*event.calculateZoom()).coerceIn(1f,5f)else z
                    val after=geometry(next,position)
                    val x=pdfPanX(position.x,movement.x,before.rangeX,after.rangeX,latestLock)
                    val y=if(!vertical && after.rangeY>0f)((position.y*before.rangeY+movement.y)/after.rangeY).coerceIn(-1f,1f)else 0f
                    z=next;position=Offset(x,y);transform(z,position)
                    event.changes.forEach{it.consume()}
                }
            }
        },contentAlignment=Alignment.Center){
        if(image==null){
            if(failed)TextButton(onClick={retry++}){Text("Повторить страницу ${index+1}")}
            else Text("Страница ${index+1}")
        }else{
            val baseImage=remember(image){image.asImageBitmap()}
            Canvas(Modifier.fillMaxSize()){
                val geo=g
                val w=if(rotated)geo.height else geo.width
                val h=if(rotated)geo.width else geo.height
                if(w>0f && h>0f){
                    val cx=geo.left+geo.width/2f;val cy=geo.top+geo.height/2f
                    val left=cx-w/2f;val top=cy-h/2f
                    clipRect(left=geo.cropLeft.coerceIn(0f,size.width),right=geo.cropRight.coerceIn(0f,size.width),top=geo.cropTop.coerceIn(0f,size.height),bottom=geo.cropBottom.coerceIn(0f,size.height)){
                        rotate(rotation.toFloat(),pivot=Offset(cx,cy)){
                            drawImage(baseImage,dstOffset=IntOffset(left.roundToInt(),top.roundToInt()),
                                dstSize=IntSize(w.roundToInt().coerceAtLeast(1),h.roundToInt().coerceAtLeast(1)),colorFilter=color)
                        }
                        detail?.let{tile->
                            drawImage(tile.asImageBitmap(),dstOffset=IntOffset(0,visibleOffset),dstSize=IntSize(tile.width,tile.height),colorFilter=color)
                        }
                        if(matches.isNotEmpty())rotate(rotation.toFloat(),pivot=Offset(cx,cy)){
                            matches.forEach{r->drawRect(Color(0xFFFFC000).copy(alpha=.35f),Offset(left+r.left*w,top+r.top*h),Size((r.right-r.left)*w,(r.bottom-r.top)*h))}
                        }
                    }
                }
            }
        }
    }
}
