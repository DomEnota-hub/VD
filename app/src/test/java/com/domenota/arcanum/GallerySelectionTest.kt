package com.domenota.arcanum

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class GallerySelectionTest {
    private val scope = GalleryScope("external", SourceKind.IMAGE, "album")
    private fun source(id: String, size: Long? = 1L) =
        ImportSource("content://media/$id", "$id.jpg", "image/jpeg", size, SourceKind.IMAGE)

    @Test fun selectionSurvivesPageChangesAndVisibleTogglePreservesOtherPages() {
        val selection = GallerySelection()
        val a = source("a")
        val b = source("b")
        val c = source("c")
        selection.toggle(a)
        selection.togglePage(listOf(b, c))
        assertEquals(3, selection.count)
        selection.togglePage(listOf(b, c))
        assertEquals(listOf(a), selection.snapshot())
        selection.toggle(a)
        assertEquals(0, selection.count)
    }

    @Test fun repeatedUriDoesNotDuplicateSelectionAndLongSizeIsPreserved() {
        val selection = GallerySelection()
        val a = source("a", 5_000_000_000L)
        selection.addAll(listOf(a, a, source("b", null)))
        assertEquals(SourceSummary(2, 5_000_000_000L, 1, false), selection.summary())
        selection.clear()
        assertEquals(0, selection.count)
    }

    private fun data(pages: Map<Long?, GalleryPage>) = object : GalleryPickerData {
        override fun permissions() = GalleryPermissions(GalleryAccess.FULL, GalleryAccess.FULL)
        override suspend fun scopes() = listOf(scope)
        override suspend fun albums(scope: GalleryScope) = emptyList<GalleryAlbum>()
        override suspend fun page(scope: GalleryScope, beforeId: Long?, limit: Int): GalleryPage {
            assertEquals(200, limit)
            return requireNotNull(pages[beforeId])
        }
    }

    @Test fun wholeAlbumContinuesAcrossEmptyFilteredPageAndDeduplicates() = runBlocking<Unit> {
        val a = source("a")
        val b = source("b")
        val pages = mapOf(null to GalleryPage(listOf(a), 10L), 10L to GalleryPage(emptyList(), 5L),
            5L to GalleryPage(listOf(a, b), null))
        assertEquals(listOf(a, b), collectGalleryScope(data(pages), scope, { true }))
    }

    @Test fun nonAdvancingCursorFailsInsteadOfLooping() = runBlocking<Unit> {
        val pages = mapOf(null to GalleryPage(listOf(source("a")), 10L),
            10L to GalleryPage(emptyList(), 10L))
        assertTrue(runCatching { collectGalleryScope(data(pages), scope, { true }) }.isFailure)
    }

    @Test fun pagingSkipsEmptyFilteredPagesAndRetainsPreviousCursor() = runBlocking<Unit> {
        val pages = mapOf(null to GalleryPage(listOf(source("a")), 10L), 10L to GalleryPage(emptyList(), 5L),
            5L to GalleryPage(listOf(source("b")), null))
        val provider = object : GalleryPickerData {
            override fun permissions() = GalleryPermissions(GalleryAccess.FULL, GalleryAccess.FULL)
            override suspend fun scopes() = listOf(scope)
            override suspend fun albums(scope: GalleryScope) = emptyList<GalleryAlbum>()
            override suspend fun page(scope: GalleryScope, beforeId: Long?, limit: Int): GalleryPage {
                assertEquals(100, limit)
                return requireNotNull(pages[beforeId])
            }
        }
        val pager = GalleryPagingSource(provider, scope) { true }
        val first = pager.load(androidx.paging.PagingSource.LoadParams.Refresh(null,100,false))
            as androidx.paging.PagingSource.LoadResult.Page<Long, ImportSource>
        val second = pager.load(androidx.paging.PagingSource.LoadParams.Append(requireNotNull(first.nextKey),100,false))
            as androidx.paging.PagingSource.LoadResult.Page<Long, ImportSource>
        assertEquals(listOf(source("a")), first.data)
        assertEquals(listOf(source("b")), second.data)
        assertEquals(-1L, second.prevKey)
        assertNull(second.nextKey)
        val blocked = GalleryPagingSource(provider, scope) { false }
            .load(androidx.paging.PagingSource.LoadParams.Refresh(null,100,false))
        assertTrue(blocked is androidx.paging.PagingSource.LoadResult.Error)
    }

    @Test fun authorizationLossDoesNotReturnPartialAlbum() = runBlocking<Unit> {
        var allowed = true
        val pages = mapOf(null to GalleryPage(listOf(source("a")), 10L),
            10L to GalleryPage(listOf(source("b")), null))
        val failure = runCatching {
            collectGalleryScope(data(pages), scope, { allowed }) { allowed = false }
        }.exceptionOrNull()
        assertTrue(failure is ImportAccessDenied)
    }
}
