package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.domenota.arcanum.database.ImportItemEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Memory-only selection. No saved state, provider lookup, or implicit retry before gate. */
internal data class RegrantResult(val item: ImportItemEntity, val payload: Intent)
internal class ImportRegrantInbox : ViewModel() {
    private var target: ImportItemEntity? = null
    var ready by mutableStateOf<RegrantResult?>(null)
        private set
    fun begin(item: ImportItemEntity): Boolean {
        if (target != null || ready != null || item.state != "FAILED" ||
            item.errorCode !in setOf("SOURCE_PERMISSION", "SOURCE_UNAVAILABLE")) return false
        target = item
        return true
    }
    fun receive(payload: Intent?) {
        val expected = target ?: return
        target = null
        ready = payload?.let { RegrantResult(expected, Intent(it)) }
    }
    fun clear() { target = null; ready = null }
    override fun onCleared() { clear(); super.onCleared() }
}

internal fun regrantMatchesUri(item: ImportItemEntity, data: Intent): Boolean =
    documentResultUris(data).map { it.toString() } == listOf(item.sourceUri)

/** Match current metadata only; this is not proof of unchanged content. */
internal fun regrantMatchesMetadata(item: ImportItemEntity, source: ImportSource): Boolean =
    item.sourceUri == source.uri && item.kind == source.kind.name &&
        item.mimeType.equals(source.mime, ignoreCase = true) &&
        (item.expectedSize == null || item.expectedSize == source.size)

@Composable
internal fun RegrantImportScreen(pending: RegrantResult, isAuthorized: () -> Boolean,
                                 onCancel: () -> Unit, onConfirm: suspend () -> Unit) {
    var busy by remember(pending) { mutableStateOf(false) }
    var failed by remember(pending) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler(enabled = !busy) { onCancel() }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.import_regrant), style = MaterialTheme.typography.titleLarge)
        Text(pending.item.originalName)
        Text(stringResource(R.string.import_regrant_notice))
        if (failed) Text(stringResource(R.string.import_regrant_failed), color = MaterialTheme.colorScheme.error)
        Button(enabled = !busy, onClick = {
            if (!isAuthorized()) return@Button
            busy = true
            failed = false
            scope.launch {
                try { onConfirm() }
                catch (c: CancellationException) { throw c }
                catch (_: Exception) { failed = true }
                finally { busy = false }
            }
        }) { Text(stringResource(R.string.import_regrant_check)) }
        CatalogAction(Icons.Outlined.Close,stringResource(R.string.import_cancel),enabled=!busy,onClick=onCancel)
    }
}
