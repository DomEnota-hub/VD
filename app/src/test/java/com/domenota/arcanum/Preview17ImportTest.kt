package com.domenota.arcanum

import androidx.paging.PagingSource
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.domenota.arcanum.database.ImportAssignments
import com.domenota.arcanum.database.ImportMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class Preview17ImportTest{
    @Test fun continueImportUsesExplicitSourceOfSelectedBatch(){
        val owner=MoveOwner()
        owner.rememberImportSource("files",ContinueImportSource.FILES)
        owner.rememberImportSource("gallery",ContinueImportSource.GALLERY)
        owner.rememberImportSource("share",null)
        owner.queueBatch="gallery"
        assertEquals(ContinueImportSource.GALLERY,owner.continueImportSource(owner.queueBatch))
        owner.queueBatch="files"
        assertEquals(ContinueImportSource.FILES,owner.continueImportSource(owner.queueBatch))
        assertNull(owner.continueImportSource("share"))
        assertNull(owner.continueImportSource("old"))
        assertNull(owner.continueImportSource(null))
        owner.rememberImportSource("files",null)
        assertNull(owner.continueImportSource("files"))
        assertEquals(ContinueImportSource.GALLERY,owner.continueImportSource("gallery"))
    }

    @Test fun retainedDraftKeepsUnconfirmedValuesAndNewSessionClearsThem(){
        val owner=GalleryDraftOwner()
        owner.change("same")
        val draft=owner.draft
        val source=ImportSource("content://media/external/video/media/7","episode.mp4","video/mp4",100,SourceKind.VIDEO)
        draft.selection.addAll(listOf(source));draft.sourceIdentity=draft.selection.snapshot()
        draft.confirming=true;draft.mode=ImportMode.COPY;draft.policy=ImportDuplicatePolicy.KEEP_BOTH
        draft.assignments=ImportAssignments(tagIds=setOf("tag"),personIds=setOf("person"),collectionId="collection")
        draft.seriesId="series";draft.season="3";draft.episode="7";draft.editingAssignment="PERSON";draft.pendingIds=setOf("person","new")
        owner.change("same")
        assertSame(draft,owner.draft);assertEquals(1,draft.selection.count);assertTrue(draft.confirming)
        assertEquals(ImportMode.COPY,draft.mode);assertEquals("3",draft.season);assertEquals("7",draft.episode)
        assertEquals(setOf("tag"),draft.assignments.tagIds);assertEquals(setOf("person","new"),draft.pendingIds)
        owner.change("different")
        assertEquals(0,owner.draft.selection.count);assertNull(owner.draft.seriesId)
        assertTrue(owner.draft.assignments.personIds.isEmpty());assertFalse(owner.draft.confirming)
        assertEquals(0,draft.selection.count)
    }

    @Test fun sortedPageAndRevalidationFailClosedBeforeProviderAccess()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val sources=GallerySources(context){false}
        assertTrue(runCatching{sources.sortedPage(GalleryScope("external",SourceKind.IMAGE,sort=GallerySort.NAME),0,100)}.exceptionOrNull() is ImportAccessDenied)
        assertTrue(runCatching{sources.revalidate(emptyList())}.exceptionOrNull() is ImportAccessDenied)
    }

    @Test fun sortedPagingUsesBoundedRankPagesAndPreservesProviderOrder()=runBlocking<Unit>{
        val rows=(0..205).map{ImportSource("content://media/external/images/media/${it+1}","%03d.jpg".format(java.util.Locale.ROOT,205-it),"image/jpeg",it.toLong(),SourceKind.IMAGE)}
        val requested=mutableListOf<Int>()
        val scope=GalleryScope("external",SourceKind.IMAGE,sort=GallerySort.NAME,reverse=true)
        val data=object:GalleryPickerData{
            override val supportsSorting=true
            override fun permissions()=GalleryPermissions(GalleryAccess.FULL,GalleryAccess.FULL)
            override suspend fun scopes()=listOf(scope)
            override suspend fun page(scope:GalleryScope,beforeId:Long?,limit:Int):GalleryPage=error("Wrong ID paging path")
            override suspend fun albums(scope:GalleryScope)=emptyList<GalleryAlbum>()
            override suspend fun sortedPage(scope:GalleryScope,offset:Int,limit:Int):GallerySortedPage{
                assertEquals(GallerySort.NAME,scope.sort);assertTrue(scope.reverse);assertEquals(100,limit)
                requested+=offset;return GallerySortedPage(rows.drop(offset).take(limit),rows.size)
            }
        }
        val pager=GallerySortedPagingSource(data,scope){true}
        val first=pager.load(PagingSource.LoadParams.Refresh(null,100,false)) as PagingSource.LoadResult.Page<Long,ImportSource>
        val next=pager.load(PagingSource.LoadParams.Append(requireNotNull(first.nextKey),100,false)) as PagingSource.LoadResult.Page<Long,ImportSource>
        val last=pager.load(PagingSource.LoadParams.Append(requireNotNull(next.nextKey),100,false)) as PagingSource.LoadResult.Page<Long,ImportSource>
        assertEquals(listOf(0,100,200),requested);assertEquals(rows,first.data+next.data+last.data);assertNull(last.nextKey)
        assertEquals(100L,requireNotNull(last.prevKey))
    }
}
