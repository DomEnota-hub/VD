package com.domenota.arcanum.database

import androidx.room.*

/** Normalized coordinates in the original, unrotated displayed PDF page. */
@Entity(tableName="pdf_page_crops",primaryKeys=["mediaId","page"],foreignKeys=[
    ForeignKey(entity=MediaEntity::class,parentColumns=["id"],childColumns=["mediaId"],onDelete=ForeignKey.CASCADE)
])
data class PdfPageCropEntity(val mediaId:String,val page:Int,val leftEdge:Float,val topEdge:Float,val rightEdge:Float,val bottomEdge:Float){
    fun valid()=listOf(leftEdge,topEdge,rightEdge,bottomEdge).all{it.isFinite() && it in 0f..1f} &&
        rightEdge-leftEdge>=.19999f && bottomEdge-topEdge>=.19999f
}
