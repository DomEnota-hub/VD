package com.domenota.arcanum

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Selected metadata only; never holds decoded media. Confined to the UI/main thread. */
internal class GallerySelection {
    private val selected = mutableStateMapOf<String, ImportSource>()
    val count: Int get() = selected.size
    fun contains(source: ImportSource) = selected.containsKey(source.uri)
    fun summary() = summarizeSources(selected.values)
    fun snapshot(): List<ImportSource> = selected.values.sortedBy { it.uri }
    fun clear() = selected.clear()
    fun toggle(source: ImportSource) {
        if (selected.containsKey(source.uri)) selected.remove(source.uri)
        else selected[source.uri] = source
    }
    fun addAll(sources: Collection<ImportSource>) {
        Snapshot.withMutableSnapshot { sources.forEach { selected[it.uri] = it } }
    }
    fun togglePage(sources: List<ImportSource>) {
        if (sources.isEmpty()) return
        val remove = sources.all(::contains)
        Snapshot.withMutableSnapshot {
            sources.forEach { if (remove) selected.remove(it.uri) else selected[it.uri] = it }
        }
    }
}

/**
 * Enumerate one explicit type/volume/album. Selection updates only after all pages
 * succeed. Cursor advancement is checked even when an entire page is filtered out.
 * Keeps metadata, never reads or decodes original media bytes.
 */
internal suspend fun collectGalleryScope(
    data: GalleryPickerData,
    scope: GalleryScope,
    isAuthorized: () -> Boolean,
    onScanned: (Int) -> Unit = {}
): List<ImportSource> {
    val result = LinkedHashMap<String, ImportSource>()
    var before: Long? = null
    while (true) {
        currentCoroutineContext().ensureActive()
        if (!isAuthorized()) throw ImportAccessDenied()
        val page = data.page(scope, before, 200)
        for (item in page.items) {
            require(item.kind == scope.kind)
            result[item.uri] = item
        }
        onScanned(result.size)
        val next = page.nextBeforeId ?: break
        check(next >= 0L && (before == null || next < before)) { "Gallery cursor did not advance" }
        before = next
    }
    currentCoroutineContext().ensureActive()
    if (!isAuthorized()) throw ImportAccessDenied()
    return result.values.toList()
}
