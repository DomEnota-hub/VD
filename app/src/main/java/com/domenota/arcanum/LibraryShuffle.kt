package com.domenota.arcanum

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.random.Random

@Composable
internal fun LibraryShuffleButton(action: RootShuffleAction) {
    IconButton(enabled=action.enabled,onClick=action.open) {
        Icon(Icons.Outlined.Shuffle,"Случайное видео",Modifier.size(22.dp))
    }
}

/** Walk the row-id index from a random point, wrapping once and validating only candidates. */
internal suspend fun findRandomLibraryVideo(
    context: Context,
    catalog: CatalogDatabase,
    query: LibraryQuery,
    authorized: () -> Boolean,
    random: Random = Random.Default,
): MediaEntity? {
    requireCatalogAccess(authorized)
    val dao=catalog.mediaDao()
    val bounds=dao.catalogRowBounds()
    val first=bounds.firstId ?: return null
    val last=bounds.lastId ?: return null
    val pivot=if (first==last) first else if (last==Long.MAX_VALUE) random.nextLong(first,last)
        else random.nextLong(first,last+1)
    val rejected=linkedSetOf<String>()
    for (range in listOf(pivot..last,first until pivot)) {
        if (range.isEmpty()) continue
        while (rejected.size<8) {
            requireCatalogAccess(authorized)
            val candidate=dao.libraryRows(query.videoFromRowId(range,rejected)).firstOrNull() ?: break
            val exists=withContext(Dispatchers.IO) {
                requireCatalogAccess(authorized)
                try { ownedViewerFile(context,candidate,"VIDEO"); true } catch (_: IOException) { false }
            }
            requireCatalogAccess(authorized)
            if (exists) return candidate
            rejected += candidate.id
        }
    }
    return null
}
