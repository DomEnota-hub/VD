package com.domenota.arcanum
import android.content.SharedPreferences
import com.domenota.arcanum.database.PdfDocumentPresentation

internal data class PdfRememberPolicy(val enabled:Boolean=true,val scale:Boolean=true,
    val direction:Boolean=true,val rotation:Boolean=true,val night:Boolean=true,val lockX:Boolean=true){
    fun merge(previous:PdfDocumentPresentation,current:PdfDocumentPresentation):PdfDocumentPresentation?=
        if(!enabled)null else PdfDocumentPresentation(
            if(direction)current.horizontal else previous.horizontal,
            if(night)current.night else previous.night,
            if(rotation)current.rotation else previous.rotation,
            if(lockX)current.lockX else previous.lockX)
    fun restore(saved:PdfDocumentPresentation?,defaults:PdfDocumentPresentation)=PdfDocumentPresentation(
        saved?.horizontal?.takeIf{enabled && direction} ?: defaults.horizontal,
        saved?.night?.takeIf{enabled && night} ?: defaults.night,
        saved?.rotation?.takeIf{enabled && rotation} ?: defaults.rotation,
        saved?.lockX?.takeIf{enabled && lockX} ?: defaults.lockX)
    companion object{
        fun read(prefs:SharedPreferences)=PdfRememberPolicy(prefs.getBoolean("remember_document",true),
            prefs.getBoolean("remember_scale",true),prefs.getBoolean("remember_direction",true),
            prefs.getBoolean("remember_rotation",true),prefs.getBoolean("remember_night",true),
            prefs.getBoolean("remember_lock_x",true))
    }
}
internal fun pdfDefaults(prefs:SharedPreferences)=PdfDocumentPresentation(prefs.getBoolean("horizontal",false),prefs.getBoolean("night",false),0,false)
internal data class PdfEditAnchor(val page:Int,val offset:Float)
internal fun pdfEditAnchor(count:Int,page:Int,offset:Float,oldHidden:Set<Int>,newHidden:Set<Int>,oldCrop:PdfCrop,newCrop:PdfCrop):PdfEditAnchor?{
    if(oldHidden==newHidden && oldCrop==newCrop)return null
    val shown=pdfVisiblePages(count,newHidden)
    val next=shown.getOrNull(pdfVisibleIndex(shown,page)) ?: return null
    return PdfEditAnchor(next,if(next==page)offset.coerceIn(0f,1f) else 0f)
}
