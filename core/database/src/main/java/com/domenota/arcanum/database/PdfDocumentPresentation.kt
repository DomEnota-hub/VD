package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

data class PdfDocumentPresentation(val horizontal:Boolean?=null,val night:Boolean?=null,
    val rotation:Int?=null,val lockX:Boolean?=null){
    init {require(rotation==null || rotation in listOf(0,90,180,270))}
    fun encode():String=listOf("1",horizontal?.let{if(it)"1" else "0"} ?: "-",
        night?.let{if(it)"1" else "0"} ?: "-",rotation?.toString() ?: "-",
        lockX?.let{if(it)"1" else "0"} ?: "-").joinToString(":")
    companion object{
        fun decode(raw:String?):PdfDocumentPresentation?=runCatching{
            val p=requireNotNull(raw).split(':');require(p.size==5 && p[0]=="1")
            fun flag(s:String):Boolean?=when(s){"-"->null;"0"->false;"1"->true;else->error("Invalid flag")}
            PdfDocumentPresentation(flag(p[1]),flag(p[2]),if(p[3]=="-")null else p[3].toInt(),flag(p[4]))
        }.getOrNull()
    }
}
val MIGRATION_12_13=object:Migration(12,13){
    override fun migrate(db:SupportSQLiteDatabase){
        val exists=db.query("PRAGMA table_info(view_states)").use{c->
            val index=c.getColumnIndexOrThrow("name");var found=false
            while(c.moveToNext())if(c.getString(index)=="pdfPresentation")found=true
            found
        }
        if(!exists)db.execSQL("ALTER TABLE view_states ADD COLUMN pdfPresentation TEXT")
    }
}
