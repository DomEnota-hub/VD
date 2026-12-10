package com.domenota.arcanum.database

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Optional user-entered provenance, separate from owned paths and original bytes. */
fun validMaterialSourceUrl(raw:String):String?=validPersonSourceUrl(raw)

@Entity(tableName="material_source_links",foreignKeys=[ForeignKey(entity=MediaEntity::class,
    parentColumns=["id"],childColumns=["mediaId"],onDelete=ForeignKey.CASCADE)])
data class MaterialSourceLinkEntity(@PrimaryKey val mediaId:String,val url:String)

@Entity(tableName="import_batch_links",foreignKeys=[ForeignKey(entity=ImportBatchEntity::class,
    parentColumns=["id"],childColumns=["batchId"],onDelete=ForeignKey.CASCADE)])
data class ImportBatchLinkEntity(@PrimaryKey val batchId:String,val url:String)

@Dao
abstract class MaterialLinkDao{
    @Query("SELECT url FROM material_source_links WHERE mediaId=:id")
    abstract suspend fun find(id:String):String?
    @Query("SELECT COUNT(*) FROM media WHERE id=:id AND trashedAt IS NULL")
    protected abstract suspend fun active(id:String):Int
    @Upsert protected abstract suspend fun put(row:MaterialSourceLinkEntity)
    @Query("DELETE FROM material_source_links WHERE mediaId=:id")
    protected abstract suspend fun remove(id:String):Int
    @Transaction
    open suspend fun save(id:String,raw:String,authorized:()->Boolean){
        requireCatalogAccess(authorized)
        check(active(id)==1){"Material unavailable"}
        if(raw.isBlank())remove(id) else put(MaterialSourceLinkEntity(id,requireNotNull(validMaterialSourceUrl(raw))))
        requireCatalogAccess(authorized)
    }
}

val MIGRATION_14_15=object:Migration(14,15){
    override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("""CREATE TABLE IF NOT EXISTS material_source_links (
            mediaId TEXT NOT NULL PRIMARY KEY,url TEXT NOT NULL,
            FOREIGN KEY(mediaId) REFERENCES media(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS import_batch_links (
            batchId TEXT NOT NULL PRIMARY KEY,url TEXT NOT NULL,
            FOREIGN KEY(batchId) REFERENCES import_batches(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
    }
}
