package com.domenota.arcanum.database

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName="pdf_hidden_pages",primaryKeys=["mediaId","page"],foreignKeys=[
    ForeignKey(entity=MediaEntity::class,parentColumns=["id"],childColumns=["mediaId"],onDelete=ForeignKey.CASCADE)
])
data class PdfHiddenPageEntity(val mediaId:String,val page:Int)

val MIGRATION_10_11=object:Migration(10,11){
    override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("""CREATE TABLE IF NOT EXISTS pdf_hidden_pages (
            mediaId TEXT NOT NULL,page INTEGER NOT NULL,PRIMARY KEY(mediaId,page),
            FOREIGN KEY(mediaId) REFERENCES media(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
    }
}

@Dao
abstract class PdfReadingDao {
    @Query("SELECT page FROM pdf_hidden_pages WHERE mediaId=:id ORDER BY page")
    protected abstract suspend fun rows(id:String):List<Int>
    @Query("SELECT kind FROM media WHERE id=:id AND trashedAt IS NULL")
    protected abstract suspend fun activeKind(id:String):String?
    @Query("DELETE FROM pdf_hidden_pages WHERE mediaId=:id")
    protected abstract suspend fun clear(id:String)
    @Insert protected abstract suspend fun insert(rows:List<PdfHiddenPageEntity>)
    @Query("SELECT * FROM pdf_page_crops WHERE mediaId=:id ORDER BY page")
    protected abstract suspend fun cropRows(id:String):List<PdfPageCropEntity>
    @Query("DELETE FROM pdf_page_crops WHERE mediaId=:id AND page IN (:pages)")
    protected abstract suspend fun clearCrops(id:String,pages:List<Int>)
    @Insert(onConflict=OnConflictStrategy.REPLACE)
    protected abstract suspend fun putCrops(rows:List<PdfPageCropEntity>)

    @Transaction
    open suspend fun pageCrops(id:String,pageCount:Int,authorized:()->Boolean):List<PdfPageCropEntity>{
        requireCatalogAccess(authorized);require(pageCount>0)
        val rows=cropRows(id).filter{it.page in 0 until pageCount && it.valid()}
        requireCatalogAccess(authorized);return rows
    }

    @Transaction
    open suspend fun savePageCrops(id:String,pageCount:Int,changes:List<PdfPageCropEntity>,authorized:()->Boolean){
        requireCatalogAccess(authorized);require(activeKind(id)=="PDF")
        require(pageCount>0 && changes.isNotEmpty() && changes.distinctBy{it.page}.size==changes.size &&
            changes.all{it.mediaId==id && it.page in 0 until pageCount && it.valid()})
        for(part in changes.chunked(400)){
            requireCatalogAccess(authorized)
            clearCrops(id,part.map{it.page})
            val edits=part.filterNot{it.leftEdge==0f && it.topEdge==0f && it.rightEdge==1f && it.bottomEdge==1f}
            if(edits.isNotEmpty())putCrops(edits)
        }
        requireCatalogAccess(authorized)
    }

    @Transaction
    open suspend fun hiddenPages(id:String,pageCount:Int,authorized:()->Boolean):Set<Int>{
        requireCatalogAccess(authorized);require(pageCount>0)
        val result=rows(id).filter{it in 0 until pageCount}.toSet()
        requireCatalogAccess(authorized)
        return if(result.size<pageCount)result else emptySet()
    }
    @Transaction
    open suspend fun saveHiddenPages(id:String,pageCount:Int,hidden:Set<Int>,authorized:()->Boolean){
        requireCatalogAccess(authorized);require(activeKind(id)=="PDF")
        require(pageCount>0 && hidden.size<pageCount && hidden.all{it in 0 until pageCount})
        clear(id)
        for(part in hidden.sorted().chunked(500)){
            requireCatalogAccess(authorized);insert(part.map{PdfHiddenPageEntity(id,it)})
        }
        requireCatalogAccess(authorized)
    }
}
