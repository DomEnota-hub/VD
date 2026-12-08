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
