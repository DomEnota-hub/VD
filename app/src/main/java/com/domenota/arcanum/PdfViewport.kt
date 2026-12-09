package com.domenota.arcanum

import kotlin.math.min
import kotlin.math.max

/** Session-only rectangular crop in displayed page coordinates, after rotation.
 * A minimum of 20% of each original dimension stays available. */
internal data class PdfCrop(val left:Float=0f,val right:Float=1f,val top:Float=0f,val bottom:Float=1f){
    init {require(left.isFinite() && right.isFinite() && left>=0f && right<=1f && right-left>=.19999f)}
    init {require(top.isFinite() && bottom.isFinite() && top>=0f && bottom<=1f && bottom-top>=.19999f)}
    val height get()=bottom-top
    val centerY get()=(top+bottom)/2f
    val width get()=right-left
    val center get()=(left+right)/2f
    fun withLeft(value:Float)=copy(left=value.coerceIn(0f,(right-.2f).coerceAtLeast(0f)))
    fun withRight(value:Float)=copy(right=value.coerceIn((left+.2f).coerceAtMost(1f),1f))
    fun withTop(value:Float)=copy(top=value.coerceIn(0f,(bottom-.2f).coerceAtLeast(0f)))
    fun withBottom(value:Float)=copy(bottom=value.coerceIn((top+.2f).coerceAtMost(1f),1f))
}
internal data class PdfPageGeometry(val width:Float,val height:Float,val left:Float,val top:Float,
    val rangeX:Float,val rangeY:Float,val cropLeft:Float,val cropRight:Float,val cropTop:Float,val cropBottom:Float)

/** Full page geometry; the chosen crop stays inside the clip even when panning.
 * Vertical reading grows the list item; single-page horizontal mode fits it. */
internal fun pdfPageGeometry(w:Float,h:Float,aspect:Float,zoom:Float,crop:PdfCrop,
    panX:Float,panY:Float,vertical:Boolean):PdfPageGeometry {
    val a=aspect.coerceIn(.05f,20f)
    val z=zoom.coerceIn(1f,5f)
    val fullW=if(vertical) min(w*z/crop.width,h*a/crop.height) else min(w/crop.width,h*a/crop.height)*z
    val fullH=fullW/a
    val rx=max(0f,(fullW*crop.width-w)/2f)
    val ry=if(vertical)0f else max(0f,(fullH*crop.height-h)/2f)
    val x=w/2f-fullW*crop.center+panX.coerceIn(-1f,1f)*rx
    val y=h/2f-fullH*crop.centerY+panY.coerceIn(-1f,1f)*ry
    return PdfPageGeometry(fullW,fullH,x,y,rx,ry,x+fullW*crop.left,x+fullW*crop.right,y+fullH*crop.top,y+fullH*crop.bottom)
}
internal fun pdfPanX(current:Float,delta:Float,before:Float,after:Float,locked:Boolean):Float =
    if(locked) current.coerceIn(-1f,1f) else if(after>0f)((current*before+delta)/after).coerceIn(-1f,1f) else 0f

internal fun pdfReadingAspect(aspect:Float,zoom:Float,crop:PdfCrop):Float =
    (aspect.coerceIn(.05f,20f)*crop.width/(zoom.coerceIn(1f,5f)*crop.height)).coerceAtLeast(.08f)

/** Map visible list indices to immutable original page numbers. */
internal fun pdfVisiblePages(count:Int,hidden:Set<Int>):List<Int>{
    if(count<=0)return emptyList()
    val shown=(0 until count).filterNot{it in hidden}
    return shown.ifEmpty{(0 until count).toList()}
}
internal fun pdfVisibleIndex(shown:List<Int>,page:Int):Int{
    if(shown.isEmpty())return 0
    val index=shown.binarySearch(page)
    return if(index>=0)index else (-index-1).coerceIn(0,shown.lastIndex)
}

internal fun PdfCrop.rotated(degrees:Int):PdfCrop=when((degrees%360+360)%360){
    0->this
    90->PdfCrop(1f-bottom,1f-top,left,right)
    180->PdfCrop(1f-right,1f-left,1f-bottom,1f-top)
    270->PdfCrop(top,bottom,1f-right,1f-left)
    else->error("Unsupported rotation")
}
internal data class PdfCoverSpec(val page:Int,val crop:PdfCrop=PdfCrop()){
    init{require(page>=0)}
    fun encode()=listOf(page,crop.left,crop.right,crop.top,crop.bottom).joinToString(":")
    companion object{
        fun decode(value:String?):PdfCoverSpec?=value?.let{raw->runCatching{
            val p=raw.split(':');require(p.size==5)
            PdfCoverSpec(p[0].toInt(),PdfCrop(p[1].toFloat(),p[2].toFloat(),p[3].toFloat(),p[4].toFloat()))
        }.getOrNull()}
    }
}
internal enum class PdfCropHandle(val x:Int,val y:Int){
    TOP_LEFT(-1,-1),TOP_RIGHT(1,-1),BOTTOM_LEFT(-1,1),BOTTOM_RIGHT(1,1),
    LEFT(-1,0),RIGHT(1,0),TOP(0,-1),BOTTOM(0,1)
}
/** Identical fitted bounds for rendering and input, using the current measured canvas. */
internal data class PdfCropPreviewBounds(val x:Float,val y:Float,val width:Float,val height:Float){
    fun handle(crop:PdfCrop,px:Float,py:Float,radius:Float)=
        pdfCropHandle(crop,width,height,px-x,py-y,radius)
}
internal fun pdfCropPreviewBounds(canvasWidth:Float,canvasHeight:Float,aspect:Float,padding:Float):PdfCropPreviewBounds?{
    if(!canvasWidth.isFinite() || !canvasHeight.isFinite() || !aspect.isFinite() ||
        aspect<=0f || padding<0f || canvasWidth<=2*padding || canvasHeight<=2*padding)return null
    val w=min(canvasWidth-2*padding,(canvasHeight-2*padding)*aspect)
    val h=w/aspect
    return PdfCropPreviewBounds((canvasWidth-w)/2f,(canvasHeight-h)/2f,w,h)
}

internal fun pdfCropHandle(c:PdfCrop,w:Float,h:Float,x:Float,y:Float,radius:Float):PdfCropHandle?{
    if(w<=0f || h<=0f || radius<=0f)return null
    val l=c.left*w;val r=c.right*w;val t=c.top*h;val b=c.bottom*h
    // Include all eight actual marker centers. A corner must never steal a
    // closer midpoint, especially when the selected rectangle is narrow.
    val closest=PdfCropHandle.entries.map{handle->
        val px=when(handle.x){-1->l;1->r;else->(l+r)/2f}
        val py=when(handle.y){-1->t;1->b;else->(t+b)/2f}
        val dx=x-px;val dy=y-py
        handle to (dx*dx+dy*dy)
    }.minByOrNull{it.second}
    if(closest!=null && closest.second<=radius*radius)return closest.first
    // Also allow grabbing any part of an edge, not only its visible marker.
    val edges=buildList{
        if(y in t..b){add(PdfCropHandle.LEFT to kotlin.math.abs(x-l));add(PdfCropHandle.RIGHT to kotlin.math.abs(x-r))}
        if(x in l..r){add(PdfCropHandle.TOP to kotlin.math.abs(y-t));add(PdfCropHandle.BOTTOM to kotlin.math.abs(y-b))}
    }
    return edges.minByOrNull{it.second}?.takeIf{it.second<=radius}?.first
}
internal fun PdfCrop.drag(handle:PdfCropHandle,dx:Float,dy:Float):PdfCrop{
    var next=this
    if(handle.x<0)next=next.withLeft(left+dx)
    if(handle.x>0)next=next.withRight(right+dx)
    if(handle.y<0)next=next.withTop(top+dy)
    if(handle.y>0)next=next.withBottom(bottom+dy)
    return next
}
internal fun applyPdfCrop(existing:Map<Int,PdfCrop>,targets:Set<Int>,crop:PdfCrop,count:Int):Map<Int,PdfCrop>{
    require(count>0 && targets.isNotEmpty() && targets.all{it in 0 until count})
    return if(crop==PdfCrop())existing-targets else existing+targets.associateWith{crop}
}
internal fun pdfPageRange(input:String,count:Int):Set<Int>?{
    val result=mutableSetOf<Int>()
    if(input.isBlank() || count<=0)return null
    for(segment in input.split(',')){
        val parts=segment.trim().split('-').map{it.trim().toIntOrNull() ?: return null}
        if(parts.size !in 1..2)return null
        val from=parts.first();val to=parts.last()
        if(from !in 1..count || to !in from..count)return null
        for(i in from..to)result+=i-1
    }
    return result
}

// Explicit, immutable destination. Page zero in COVER is not page zero in CROP.
internal enum class PdfEditorCropKind { READING,COVER }
internal data class PdfEditorCropTarget(val kind:PdfEditorCropKind,val page:Int,val rotation:Int,val epoch:Int){
    init{require(page>=0);require(rotation in setOf(0,90,180,270));require(kind!=PdfEditorCropKind.COVER || rotation==0)}
}
internal fun pdfEditorCropTarget(mode:String,readingPage:Int,cover:PdfCoverSpec?,rotation:Int,epoch:Int):PdfEditorCropTarget?=
    when(mode){
        "CROP"->PdfEditorCropTarget(PdfEditorCropKind.READING,readingPage,rotation,epoch)
        "COVER"->PdfEditorCropTarget(PdfEditorCropKind.COVER,cover?.page ?: 0,0,epoch)
        else->null
    }
internal data class PdfEditorCropDraft(val crops:Map<Int,PdfCrop>,val cover:PdfCoverSpec?){
    fun area(target:PdfEditorCropTarget):PdfCrop=when(target.kind){
        PdfEditorCropKind.READING->(crops[target.page] ?: PdfCrop()).rotated(target.rotation)
        PdfEditorCropKind.COVER->cover?.takeIf{it.page==target.page}?.crop ?: PdfCrop()
    }
    /** A delayed event from a former tab/page/rotation is a no-op, not a write
     * to whichever destination happens to be visible now. */
    fun apply(current:PdfEditorCropTarget?,event:PdfEditorCropTarget,next:PdfCrop,count:Int):PdfEditorCropDraft{
        if(current!=event)return this
        require(event.page in 0 until count)
        val original=next.rotated(-event.rotation)
        return when(event.kind){
            PdfEditorCropKind.READING->copy(crops=applyPdfCrop(crops,setOf(event.page),original,count))
            PdfEditorCropKind.COVER->copy(cover=PdfCoverSpec(event.page,original))
        }
    }
}
