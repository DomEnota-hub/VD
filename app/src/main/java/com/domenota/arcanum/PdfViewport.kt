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
