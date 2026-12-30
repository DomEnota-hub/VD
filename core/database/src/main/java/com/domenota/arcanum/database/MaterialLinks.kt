package com.domenota.arcanum.database

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Optional user-entered provenance, separate from owned paths and original bytes. */
/** Store literal user text, with or without a protocol. Never dispatch non-web schemes.
 * An unqualified value can be saved even if no real web page exists. */
fun validMaterialSourceUrl(raw:String):String?{
    val text=raw.trim()
    if(text.length !in 1..2048 || text.any(Char::isISOControl))return null
    return text
}

/** Only at the explicit external-open action, normalize to an HTTP(S) URL.
 * IDN hosts are encoded, invalid addresses simply remain stored text. */
fun materialSourceOpenUrl(raw:String):String?{
    val text=raw.trim()
    if(text.isEmpty() || text.any{it.isWhitespace() || it.isISOControl()} || text.startsWith("//"))return null
    val scheme=Regex("^[A-Za-z][A-Za-z0-9+.-]*:").find(text)?.value
    if(scheme!=null && !scheme.equals("http:",true) && !scheme.equals("https:",true))return null
    val full=if(scheme==null)"https://"+text else text
    validPersonSourceUrl(full)?.let{return it}
    val parsed=runCatching{java.net.URI(full)}.getOrNull() ?: return null
    val host=parsed.rawAuthority ?: return null
    if(host.isBlank() || host.any{it in "@:%[]\\\\"})return null
    val ascii=runCatching{java.net.IDN.toASCII(host,java.net.IDN.USE_STD3_ASCII_RULES)}.getOrNull() ?: return null
    val rebuilt=parsed.scheme+"://"+ascii+(parsed.rawPath ?: "")+
        (parsed.rawQuery?.let{"?"+it} ?: "")+(parsed.rawFragment?.let{"#"+it} ?: "")
    return validPersonSourceUrl(rebuilt)
}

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
    @Query("DELETE FROM material_link_undo WHERE mediaId=:id")
    protected abstract suspend fun forgetUndo(id:String):Int
    @Query("SELECT COUNT(*) FROM media m WHERE m.trashedAt IS NULL AND NOT EXISTS(SELECT 1 FROM material_source_links l WHERE l.mediaId=m.id)")
    abstract fun observeMissingCount():kotlinx.coroutines.flow.Flow<Int?>
    @Query("SELECT * FROM material_link_rules ORDER BY name COLLATE NOCASE,id")
    abstract suspend fun rules():List<MaterialLinkRuleEntity>
    @Query("SELECT * FROM material_link_rules ORDER BY name COLLATE NOCASE,id")
    abstract fun observeRules():kotlinx.coroutines.flow.Flow<List<MaterialLinkRuleEntity>>
    @Query("SELECT COUNT(*) FROM material_link_rules")
    protected abstract suspend fun ruleCount():Int
    @Query("SELECT * FROM material_link_rules WHERE id=:id")
    protected abstract suspend fun rule(id:String):MaterialLinkRuleEntity?
    @Upsert protected abstract suspend fun putRule(row:MaterialLinkRuleEntity)
    @Query("DELETE FROM material_link_rules WHERE id=:id")
    protected abstract suspend fun removeRule(id:String):Int
    @Transaction
    open suspend fun saveRule(row:MaterialLinkRuleEntity,authorized:()->Boolean){
        requireCatalogAccess(authorized);row.validate()
        check(rule(row.id)!=null || ruleCount()<64){"LINK_RULE_LIMIT"}
        putRule(row);requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun deleteRule(id:String,authorized:()->Boolean){
        requireCatalogAccess(authorized);removeRule(id);requireCatalogAccess(authorized)
    }
    @Query("""SELECT m.id,m.title,m.originalName,m.kind,l.url FROM media m
        LEFT JOIN material_source_links l ON l.mediaId=m.id
        WHERE m.trashedAt IS NULL AND (:kind='ALL' OR m.kind=:kind)
        AND (:collectionId IS NULL OR EXISTS(SELECT 1 FROM media_collections c WHERE c.mediaId=m.id AND c.collectionId=:collectionId))
        ORDER BY m.title COLLATE NOCASE,m.id LIMIT 10001""")
    protected abstract suspend fun candidateRows(kind:String,collectionId:String?):List<MaterialLinkCandidate>
    @Query("""SELECT m.id,m.title,m.originalName,m.kind,l.url FROM media m
        LEFT JOIN material_source_links l ON l.mediaId=m.id WHERE m.id=:id AND m.trashedAt IS NULL
        AND (:collectionId IS NULL OR EXISTS(SELECT 1 FROM media_collections c WHERE c.mediaId=m.id AND c.collectionId=:collectionId))""")
    protected abstract suspend fun candidate(id:String,collectionId:String?):MaterialLinkCandidate?
    @Transaction
    open suspend fun candidates(kind:String,collectionId:String?,authorized:()->Boolean):List<MaterialLinkCandidate>{
        requireCatalogAccess(authorized);require(kind in setOf("ALL","VIDEO","IMAGE","PDF"))
        val rows=candidateRows(kind,collectionId)
        requireCatalogAccess(authorized)
        check(rows.size<=10000){"LINK_SCOPE_TOO_LARGE"}
        return rows
    }
    @Insert protected abstract suspend fun insertMissing(row:MaterialSourceLinkEntity)
    @Insert protected abstract suspend fun rememberUndo(row:MaterialLinkUndoEntity)
    @Query("DELETE FROM material_link_undo")
    protected abstract suspend fun clearUndo()
    @Query("SELECT * FROM material_link_undo")
    protected abstract suspend fun undoRows():List<MaterialLinkUndoEntity>
    @Query("SELECT COUNT(*) FROM material_link_undo")
    abstract fun undoCount():kotlinx.coroutines.flow.Flow<Int>
    @Query("DELETE FROM material_source_links WHERE mediaId=:id AND url=:url")
    protected abstract suspend fun removeIfSame(id:String,url:String):Int

    /** All-or-nothing, re-evaluate the preview against current names, rules, scope and links.
     * Existing URLs can never be overwritten by the wizard. */
    @Transaction
    open suspend fun applyPreview(rows:List<MaterialLinkProposal>,expectedRules:List<MaterialLinkRuleEntity>,
        originalName:Boolean,collectionId:String?,authorized:()->Boolean):Int{
        requireCatalogAccess(authorized)
        require(rows.size in 1..10000 && rows.map{it.candidate.id}.distinct().size==rows.size)
        check(rules()==expectedRules){"LINK_PREVIEW_STALE"}
        for(row in rows){
            requireCatalogAccess(authorized)
            check(candidate(row.candidate.id,collectionId)==row.candidate && row.candidate.url==null){"LINK_PREVIEW_STALE"}
            check(evaluateMaterialLink(row.candidate,expectedRules,originalName).url==row.url){"LINK_PREVIEW_STALE"}
            check(validMaterialSourceUrl(row.url)==row.url)
        }
        clearUndo()
        for(row in rows){
            requireCatalogAccess(authorized)
            insertMissing(MaterialSourceLinkEntity(row.candidate.id,row.url))
            rememberUndo(MaterialLinkUndoEntity(row.candidate.id,row.url))
        }
        requireCatalogAccess(authorized);return rows.size
    }
    @Transaction
    open suspend fun saveException(expected:MaterialLinkCandidate,collectionId:String?,raw:String,authorized:()->Boolean){
        requireCatalogAccess(authorized)
        check(expected.url==null && candidate(expected.id,collectionId)==expected){"LINK_PREVIEW_STALE"}
        insertMissing(MaterialSourceLinkEntity(expected.id,requireNotNull(validMaterialSourceUrl(raw))))
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun undoLast(authorized:()->Boolean):Int{
        requireCatalogAccess(authorized)
        var removed=0
        for(row in undoRows()){
            requireCatalogAccess(authorized)
            removed+=removeIfSame(row.mediaId,row.url)
        }
        clearUndo();requireCatalogAccess(authorized);return removed
    }
    @Query("""UPDATE material_source_links SET url=:newUrl WHERE mediaId=:id AND url=:oldUrl
        AND EXISTS(SELECT 1 FROM media WHERE media.id=:id AND trashedAt IS NULL)""")
    protected abstract suspend fun updateExisting(id: String, oldUrl: String, newUrl: String): Int

    @Query("SELECT * FROM material_source_links WHERE url IN (:urls) LIMIT 1")
    protected abstract suspend fun existingDestination(urls: List<String>): MaterialSourceLinkEntity?

    /** Recheck every previewed row before a single transactional update. */
    @Transaction
    open suspend fun replaceExisting(
        rows: List<MaterialUrlChange>,
        replacement: MaterialUrlReplacement,
        collectionId: String?,
        kind: String,
        authorized: () -> Boolean,
    ) {
        requireCatalogAccess(authorized)
        require(rows.size in 1..10000 && rows.distinctBy { it.id }.size == rows.size)
        require(rows.distinctBy { it.after }.size == rows.size) { "LINK_REPLACEMENT_DUPLICATE" }
        for (row in rows) {
            requireCatalogAccess(authorized)
            val current = candidate(row.id, collectionId)
            check(current != null && current.url == row.before && (kind == "ALL" || current.kind == kind)) { "LINK_PREVIEW_STALE" }
            check(replacement.replace(row.before) == row.after) { "LINK_PREVIEW_STALE" }
        }
        for (targets in rows.map { it.after }.chunked(500)) {
            requireCatalogAccess(authorized)
            check(existingDestination(targets) == null) { "LINK_REPLACEMENT_DUPLICATE" }
        }
        for (row in rows) {
            requireCatalogAccess(authorized)
            check(updateExisting(row.id, row.before, row.after) == 1) { "LINK_PREVIEW_STALE" }
        }
        requireCatalogAccess(authorized)
    }

    /** The open replacement dialog holds an undo snapshot. Never overwrite later edits. */
    @Transaction
    open suspend fun undoReplacement(rows: List<MaterialUrlChange>, authorized: () -> Boolean) {
        requireCatalogAccess(authorized)
        require(rows.size in 1..10000 && rows.distinctBy { it.id }.size == rows.size)
        for (row in rows) {
            requireCatalogAccess(authorized)
            check(updateExisting(row.id, row.after, row.before) == 1) { "LINK_PREVIEW_STALE" }
        }
        requireCatalogAccess(authorized)
    }

    @Transaction
    open suspend fun save(id:String,raw:String,authorized:()->Boolean){
        requireCatalogAccess(authorized)
        check(active(id)==1){"Material unavailable"}
        if(raw.isBlank())remove(id) else put(MaterialSourceLinkEntity(id,requireNotNull(validMaterialSourceUrl(raw))))
        forgetUndo(id)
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
        db.execSQL("""CREATE TABLE IF NOT EXISTS material_link_rules (
            id TEXT NOT NULL PRIMARY KEY,name TEXT NOT NULL,template TEXT NOT NULL,matchMode TEXT NOT NULL,
            digits TEXT NOT NULL,minDigits INTEGER,maxDigits INTEGER,letters TEXT NOT NULL,minLetters INTEGER,maxLetters INTEGER,
            symbols TEXT NOT NULL,allowedSymbols TEXT NOT NULL,minLength INTEGER,maxLength INTEGER,
            containsText TEXT NOT NULL,prefix TEXT NOT NULL,suffix TEXT NOT NULL,caseSensitive INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS material_link_undo (
            mediaId TEXT NOT NULL PRIMARY KEY,url TEXT NOT NULL,
            FOREIGN KEY(mediaId) REFERENCES media(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
    }
}

/** Both columns are additive. The guard also supports legacy migration fixtures
 * whose synthetic downgrade retained a newer rule table. */
val MIGRATION_15_16=object:Migration(15,16){
    override fun migrate(db:SupportSQLiteDatabase){
        val columns=db.query("PRAGMA table_info(material_link_rules)").use{cursor->
            val result=mutableSetOf<String>()
            while(cursor.moveToNext())result+=cursor.getString(cursor.getColumnIndexOrThrow("name"))
            result
        }
        if("separator" !in columns)db.execSQL("ALTER TABLE material_link_rules ADD COLUMN separator TEXT NOT NULL DEFAULT '/'")
        if("excludedMediaIds" !in columns)db.execSQL("ALTER TABLE material_link_rules ADD COLUMN excludedMediaIds TEXT NOT NULL DEFAULT ''")
    }
}
