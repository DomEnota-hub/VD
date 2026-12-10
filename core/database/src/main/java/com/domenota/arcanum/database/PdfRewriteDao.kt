package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

/** The replacement uses the same media ID and storage name. Import/export
 * histories are not rewritten to claim that they transferred the new bytes. */
data class PdfCatalogRewrite(
    val mediaId:String, val oldSha:String, val oldSize:Long, val oldCount:Int,
    val newSha:String, val newSize:Long, val newCount:Int,
    /** old page index -> new index; -1 means physically removed. */
    val pageMap:List<Int>
) {
    init {
        require(mediaId.matches(Regex("[A-Za-z0-9_-]{1,100}")))
        require(oldSha.matches(Regex("[a-f0-9]{64}")) && newSha.matches(Regex("[a-f0-9]{64}")))
        require(oldSha!=newSha || oldSize!=newSize)
        require(oldSize>0 && newSize>0 && oldCount in 1..20000 && newCount in 1..20000)
        require(pageMap.size==oldCount && pageMap.all{it==-1 || it in 0 until newCount})
        val retained=pageMap.filter{it>=0}
        require(retained.isNotEmpty() && retained.distinct().size==retained.size)
    }
}

data class PdfCatalogCopy(val sourceId:String,val sourceSha:String,val sourceSize:Long,val sourceCount:Int,
    val newId:String,val newSha:String,val newSize:Long,val pageMap:List<Int>,val title:String) {
    val newCount:Int get()=pageMap.count{it>=0}
    init{
        require(sourceId!=newId && newId.matches(Regex("[A-Za-z0-9_-]{1,100}")))
        require(sourceSha.matches(Regex("[a-f0-9]{64}")) && newSha.matches(Regex("[a-f0-9]{64}")))
        require(sourceSize>0 && newSize>0 && sourceCount in 1..20000 && pageMap.size==sourceCount)
        require(newCount>0 && pageMap.all{it>=-1} && pageMap.filter{it>=0}.sorted()==(0 until newCount).toList())
        require(catalogName(title).length in 1..250)
    }
}

@Dao
abstract class PdfRewriteDao {
    @Query("SELECT * FROM media WHERE id=:id") protected abstract suspend fun media(id:String):MediaEntity?
    @Query("SELECT COUNT(*) FROM media WHERE id!=:id AND storageName=:storage")
    protected abstract suspend fun otherOwners(id:String,storage:String):Int
    @Query("SELECT COUNT(*) FROM private_removals WHERE mediaId=:id AND state='PENDING'")
    protected abstract suspend fun removals(id:String):Int
    @Query("""SELECT COUNT(*) FROM import_items WHERE id=:id AND
        (state NOT IN ('COMPLETED','SOURCE_RETAINED') OR
        (state='SOURCE_RETAINED' AND COALESCE(errorCode,'') NOT IN
        ('DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','MOVE_SOURCE_SKIPPED')))""")
    protected abstract suspend fun unfinishedImport(id:String):Int
    @Query("SELECT COUNT(*) FROM source_removal_attempts WHERE itemId=:id AND state IN ('REQUESTED','EXECUTING','UNKNOWN')")
    protected abstract suspend fun uncertainSource(id:String):Int
    @Query("""SELECT COUNT(*) FROM export_items i JOIN export_batches b ON i.batchId=b.id
        WHERE i.mediaId=:id AND b.state!='CANCELLED'
        AND i.state NOT IN ('COPIED','MOVED','SKIPPED')""")
    protected abstract suspend fun unfinishedExport(id:String):Int
    @Query("SELECT * FROM pdf_bookmarks WHERE mediaId=:id ORDER BY id")
    protected abstract suspend fun bookmarks(id:String):List<PdfBookmarkEntity>
    @Query("UPDATE pdf_bookmarks SET page=:next WHERE id=:bookmark AND mediaId=:id AND page=:old")
    protected abstract suspend fun moveBookmark(id:String,bookmark:String,old:Int,next:Int):Int
    @Query("SELECT * FROM pdf_page_crops WHERE mediaId=:id")
    protected abstract suspend fun crops(id:String):List<PdfPageCropEntity>
    @Query("DELETE FROM pdf_page_crops WHERE mediaId=:id") protected abstract suspend fun clearCrops(id:String)
    @Insert protected abstract suspend fun insertCrops(rows:List<PdfPageCropEntity>)
    @Query("SELECT page FROM pdf_hidden_pages WHERE mediaId=:id")
    protected abstract suspend fun hidden(id:String):List<Int>
    @Query("DELETE FROM pdf_hidden_pages WHERE mediaId=:id") protected abstract suspend fun clearHidden(id:String)
    @Insert protected abstract suspend fun insertHidden(rows:List<PdfHiddenPageEntity>)
    @Query("SELECT * FROM view_states WHERE mediaId=:id") protected abstract suspend fun view(id:String):ViewStateEntity?
    @Query("""UPDATE view_states SET pdfPage=:page,pdfOffset=:offset,modifiedAt=:now WHERE mediaId=:id""")
    protected abstract suspend fun moveView(id:String,page:Int,offset:Float,now:Long):Int
    @Query("DELETE FROM metadata_jobs WHERE mediaId=:id") protected abstract suspend fun clearMetadata(id:String)
    @Query("""UPDATE media SET sha256=:newSha,sizeBytes=:newSize,pageCount=:newCount,
        pdfCoverSpec=:cover,coverRevision=coverRevision+1
        WHERE id=:id AND kind='PDF' AND trashedAt IS NULL AND storageName=:storage
        AND sha256=:oldSha AND sizeBytes=:oldSize AND pageCount=:oldCount""")
    protected abstract suspend fun updateFile(id:String,storage:String,oldSha:String,oldSize:Long,oldCount:Int,
        newSha:String,newSize:Long,newCount:Int,cover:String?):Int

    @Insert protected abstract suspend fun insertCopy(row:MediaEntity)
    @Query("INSERT INTO material_source_links(mediaId,url) SELECT :target,url FROM material_source_links WHERE mediaId=:source")
    protected abstract suspend fun copySourceLink(source:String,target:String)
    @Query("INSERT INTO media_tags(mediaId,tagId) SELECT :target,tagId FROM media_tags WHERE mediaId=:source")
    protected abstract suspend fun copyTags(source:String,target:String)
    @Query("INSERT INTO media_people(mediaId,personId) SELECT :target,personId FROM media_people WHERE mediaId=:source")
    protected abstract suspend fun copyPeople(source:String,target:String)
    @Query("""INSERT INTO media_collections(mediaId,collectionId,ordinal,season,episode)
        SELECT :target,l.collectionId,l.ordinal,NULL,NULL FROM media_collections l
        JOIN collections c ON c.id=l.collectionId WHERE l.mediaId=:source AND c.kind='PLAIN'""")
    protected abstract suspend fun copyCollections(source:String,target:String)
    @Insert protected abstract suspend fun insertBookmark(row:PdfBookmarkEntity)
    @Query("INSERT INTO bookmark_tags(bookmarkId,tagId) SELECT :target,tagId FROM bookmark_tags WHERE bookmarkId=:source")
    protected abstract suspend fun copyBookmarkTags(source:String,target:String)
    @Insert protected abstract suspend fun insertView(row:ViewStateEntity)
    @Query("SELECT COUNT(*) FROM import_items WHERE id=:id")
    protected abstract suspend fun importIdExists(id:String):Int
    @Query("SELECT COUNT(*) FROM private_removals WHERE mediaId=:id")
    protected abstract suspend fun removalIdExists(id:String):Int

    /** Extraction creates an independent document; all originals and their
     * bookmarks remain untouched. Only selected-page metadata is copied. */
    @Transaction
    open suspend fun createCopy(request:PdfCatalogCopy,now:Long,authorized:()->Boolean,install:()->Unit) {
        requireCatalogAccess(authorized);require(now>=0)
        val source=requireNotNull(media(request.sourceId))
        val id=request.newId
        val map=request.pageMap.toList()
        check(source.kind=="PDF" && source.trashedAt==null && source.storageName=="${source.id}.bin" &&
            source.sha256==request.sourceSha && source.sizeBytes==request.sourceSize && source.pageCount==request.sourceCount){"PDF_EDIT_SOURCE_CHANGED"}
        check(removals(source.id)==0 && media(id)==null && otherOwners(id,"$id.bin")==0 &&
            importIdExists(id)==0 && removalIdExists(id)==0){"PDF_COPY_TARGET_EXISTS"}
        val oldCrops=crops(source.id)
        val oldMarks=bookmarks(source.id)
        check(oldCrops.all{it.page in map.indices && it.valid()} && oldMarks.all{it.page in map.indices})
        val cover=source.pdfCoverSpec?.let{spec->
            val parts=spec.split(':')
            check(parts.size==5)
            val index=parts[0].toInt()
            check(index in map.indices)
            map[index].takeIf{it>=0}?.let{(listOf(it.toString())+parts.drop(1)).joinToString(":")}
        }
        val row=source.copy(id=id,storageName="$id.bin",title=catalogName(request.title),
            originalName="extracted-$id.pdf",sha256=request.newSha,sizeBytes=request.newSize,pageCount=request.newCount,
            addedAt=now,createdAt=now,positionMs=0,coverRevision=0,pdfCoverSpec=cover,continueHidden=false)
        requireCatalogAccess(authorized);install();requireCatalogAccess(authorized)
        insertCopy(row)
        copyTags(source.id,id);copyPeople(source.id,id);copyCollections(source.id,id);copySourceLink(source.id,id)
        for(mark in oldMarks){
            requireCatalogAccess(authorized)
            val next=map[mark.page]
            if(next>=0){
                val newMark=mark.copy(id=java.util.UUID.randomUUID().toString(),mediaId=id,page=next)
                insertBookmark(newMark);copyBookmarkTags(mark.id,newMark.id)
            }
        }
        val newCrops=oldCrops.mapNotNull{crop->map[crop.page].takeIf{it>=0}?.let{crop.copy(mediaId=id,page=it)}}
        for(part in newCrops.chunked(400)){requireCatalogAccess(authorized);insertCrops(part)}
        // A newly extracted document begins at its first page, with the
        // source's independent display settings, not its watched/progress state.
        view(source.id)?.let{insertView(ViewStateEntity(id,pdfZoom=it.pdfZoom,pdfPanX=it.pdfPanX,
            pdfPanY=it.pdfPanY,pdfPresentation=it.pdfPresentation,modifiedAt=now))}
        requireCatalogAccess(authorized)
    }

    private suspend fun validated(change:PdfCatalogRewrite,authorized:()->Boolean):MediaEntity {
        requireCatalogAccess(authorized)
        val row=requireNotNull(media(change.mediaId))
        check(row.kind=="PDF" && row.trashedAt==null && row.storageName=="${row.id}.bin" &&
            row.sha256==change.oldSha && row.sizeBytes==change.oldSize && row.pageCount==change.oldCount &&
            row.coverRevision<Long.MAX_VALUE) { "PDF_EDIT_SOURCE_CHANGED" }
        check(otherOwners(row.id,row.storageName)==0 && removals(row.id)==0 &&
            unfinishedImport(row.id)==0 && uncertainSource(row.id)==0 && unfinishedExport(row.id)==0) {
            "PDF_EDIT_TRANSFER_PENDING"
        }
        check(bookmarks(row.id).all { it.page in change.pageMap.indices && change.pageMap[it.page]>=0 }) {
            "PDF_EDIT_BOOKMARK_WOULD_BE_REMOVED"
        }
        requireCatalogAccess(authorized)
        return row
    }

    /** Early check before making the durable filesystem journal. The same
     * conditions are repeated in the final Room write transaction. */
    @Transaction
    open suspend fun preflight(change:PdfCatalogRewrite,authorized:()->Boolean) { validated(change,authorized) }

    @Transaction
    open suspend fun commit(change:PdfCatalogRewrite,now:Long,authorized:()->Boolean,install:()->Unit) {
        require(now>=0)
        val row=validated(change,authorized)
        val map=change.pageMap.toList()
        val id=row.id
        val marks=bookmarks(id)
        val oldCrops=crops(id)
        val oldHidden=hidden(id)
        val oldView=view(id)
        check(oldCrops.all{it.page in map.indices && it.valid()} && oldHidden.all{it in map.indices}) {
            "PDF_EDIT_INVALID_PAGE_METADATA"
        }
        check(oldView==null || oldView.pdfPage in map.indices) { "PDF_EDIT_INVALID_READING_POSITION" }
        val cover=row.pdfCoverSpec?.let { spec ->
            val parts=spec.split(':')
            check(parts.size==5 && parts.drop(1).all { it.toFloatOrNull()?.let { v->v.isFinite() && v in 0f..1f }==true })
            val old=parts[0].toInt()
            check(old in map.indices)
            map[old].takeIf{it>=0}?.let { next -> (listOf(next.toString())+parts.drop(1)).joinToString(":") }
        }
        val retainedCrops=oldCrops.mapNotNull{ crop->map[crop.page].takeIf{it>=0}?.let{crop.copy(page=it)} }
        val remappedHidden=oldHidden.mapNotNull{map[it].takeIf{v->v>=0}}.toSet()
        val visibleHidden=if(remappedHidden.size==change.newCount)emptySet() else remappedHidden
        val anchor=oldView?.let{v->
            val old=v.pdfPage
            val exact=map[old]
            val next=if(exact>=0)exact else
                ((old+1 until map.size).firstOrNull{map[it]>=0} ?: (old-1 downTo 0).firstOrNull{map[it]>=0})
                    ?.let{map[it]} ?: 0
            next to if(exact>=0)v.pdfOffset else 0f
        }
        // Every mutation is transactional. The journal must be durable already;
        // if Room rolls back after the swap, startup recovery restores old bytes.
        requireCatalogAccess(authorized)
        install()
        requireCatalogAccess(authorized)
        for(mark in marks) {
            requireCatalogAccess(authorized)
            check(moveBookmark(id,mark.id,mark.page,map[mark.page])==1)
        }
        clearCrops(id)
        for(part in retainedCrops.chunked(400)){requireCatalogAccess(authorized);insertCrops(part)}
        clearHidden(id)
        for(part in visibleHidden.sorted().chunked(400)){
            requireCatalogAccess(authorized);insertHidden(part.map{PdfHiddenPageEntity(id,it)})
        }
        if(anchor!=null)check(moveView(id,anchor.first,anchor.second,now)==1)
        clearMetadata(id)
        check(updateFile(id,row.storageName,change.oldSha,change.oldSize,change.oldCount,
            change.newSha,change.newSize,change.newCount,cover)==1)
        requireCatalogAccess(authorized)
    }
}
