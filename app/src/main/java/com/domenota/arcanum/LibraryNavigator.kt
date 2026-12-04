package com.domenota.arcanum

import com.domenota.arcanum.database.*

/** Keyset navigation over the actual bound query, independent of Paging's loaded window. */
internal class LibraryNavigator(private val catalog: CatalogDatabase,private val authorized: ()->Boolean) {
    private suspend fun cursor(query: LibraryQuery,item: MediaEntity): LibraryCursor {
        requireCatalogAccess(authorized)
        val current=requireNotNull(catalog.mediaDao().find(item.id))
        val state=if(query.sort in setOf(LibrarySort.MODIFIED,LibrarySort.LAST_VIEWED))catalog.annotationDao().viewState(item.id) else null
        val membership=if(query.sort in setOf(LibrarySort.SEASON,LibrarySort.EPISODE))
            catalog.relationsDao().memberships(item.id).firstOrNull {it.collectionId==query.collectionId} else null
        val value: Any?=when(query.sort) {
            LibrarySort.NEWEST,LibrarySort.OLDEST->if(query.scope==LibraryScope.TRASH)current.trashedAt else current.addedAt
            LibrarySort.TITLE->current.title;LibrarySort.SIZE->current.sizeBytes
            LibrarySort.CREATED->current.createdAt;LibrarySort.DURATION->current.durationMs
            LibrarySort.LAST_VIEWED->state?.lastViewedAt?.takeIf {it>0}
            LibrarySort.MODIFIED->state?.modifiedAt?.takeIf {it>0}
            LibrarySort.SEASON->seriesOrderKey(membership?.season,membership?.episode);LibrarySort.EPISODE->membership?.episode
        }
        requireCatalogAccess(authorized);return LibraryCursor(item.id,value)
    }
    suspend fun neighbor(query: LibraryQuery,item: MediaEntity,delta: Int): MediaEntity? {
        val row=catalog.mediaDao().libraryRows(query.neighbor(cursor(query,item),delta)).firstOrNull()
        requireCatalogAccess(authorized);return row
    }
    suspend fun position(query: LibraryQuery,item: MediaEntity): Pair<Int,Int> {
        requireCatalogAccess(authorized)
        val total=catalog.mediaDao().libraryCount(query.build(count=true))
        val present=catalog.mediaDao().libraryCount(query.contains(item.id))>0
        val rank=if(present)catalog.mediaDao().libraryCount(query.preceding(cursor(query,item)))+1 else 0
        requireCatalogAccess(authorized);return rank to total
    }
    suspend fun at(query: LibraryQuery,index: Int): MediaEntity? {
        require(index>=0);requireCatalogAccess(authorized)
        val row=catalog.mediaDao().libraryRows(query.page(1,index)).firstOrNull()
        requireCatalogAccess(authorized);return row
    }
    suspend fun window(query: LibraryQuery,item: MediaEntity): List<MediaEntity> {
        val position=position(query,item).first
        if(position<=0)return emptyList()
        val rows=catalog.mediaDao().libraryRows(query.page(9,(position-5).coerceAtLeast(0)))
        requireCatalogAccess(authorized);return rows
    }
}
