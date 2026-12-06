package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.ImportMode
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.ImportSeriesPlan
import com.domenota.arcanum.database.ImportAssignments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Shared SAF/Share surface. Caller must mount it only after the actual access gate. */
@Composable
internal fun IncomingImportScreen(
    request: IncomingImport,
    documents: DocumentSources,
    isAuthorized: () -> Boolean,
    onCancel: () -> Unit,
    onConfirm: suspend (List<ImportSource>, ImportMode, Set<String>) -> Unit,
    catalog: CatalogDatabase?=null,
    onConfirmSeries: (suspend (List<ImportSource>,ImportMode,Set<String>,ImportSeriesPlan)->Unit)?=null,
    onBatchConfirm: (suspend (List<ImportSource>,ImportMode,Set<String>,ImportSeriesPlan?,ImportDuplicatePolicy)->Unit)?=null,
    onAssignedBatchConfirm:(suspend (List<ImportSource>,ImportMode,Set<String>,ImportSeriesPlan?,ImportDuplicatePolicy,ImportAssignments)->Unit)?=null
) {
    var selection by remember(request.id) { mutableStateOf<DocumentSelection?>(null) }
    var loading by remember(request.id) { mutableStateOf(true) }
    var failure by remember(request.id) { mutableStateOf(false) }
    var confirming by request.draft::confirming
    var busy by remember(request.id) { mutableStateOf(false) }
    var submitted by remember(request.id) { mutableStateOf(false) }
    var revision by remember(request.id) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(request.id, revision, documents) {
        loading = true
        failure = false
        selection = null
        try {
            if (!isAuthorized()) throw ImportAccessDenied()
            val resolved = request.resolve(documents)
            if (!isAuthorized()) throw ImportAccessDenied()
            val previous=request.draft.sourceIdentity
            if(previous!=null && previous!=resolved.accepted){request.draft.closeConfirmation();failure=true}
            selection = resolved
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failure = true }
        finally { loading = false }
    }
    BackHandler(enabled = !busy) {
        if (confirming) request.draft.closeConfirmation() else onCancel()
    }
    val result = selection
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (request.kind == IncomingImportKind.DOCUMENTS)
                R.string.import_files else R.string.import_shared), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
            CatalogAction(Icons.Outlined.Close,stringResource(R.string.import_cancel),enabled=!busy,onClick=onCancel)
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failure) {
            ErrorNotice(stringResource(R.string.import_read_error))
            TextButton(onClick = { revision++ }, enabled = !busy && !loading && result == null) {
                Text(stringResource(R.string.import_retry))
            }
        }
        if (result != null) {
            val count = result.accepted.size
            Text(pluralStringResource(R.plurals.import_selected_count, count, count))
            if (result.temporaryUris.isNotEmpty())
                Text(stringResource(R.string.import_temporary_warning), style = MaterialTheme.typography.bodySmall)
            if (result.rejected.isNotEmpty()) {
                ErrorNotice(stringResource(R.string.import_rejected_count, result.rejected.size))
                result.rejected.groupingBy { it.reason }.eachCount().forEach { (reason, amount) ->
                    val label = when (reason) {
                        SourceRejection.INVALID_URI -> R.string.import_reject_uri
                        SourceRejection.UNSUPPORTED_TYPE -> R.string.import_reject_type
                        SourceRejection.METADATA_UNAVAILABLE -> R.string.import_reject_metadata
                        SourceRejection.READ_PERMISSION -> R.string.import_reject_permission
                        SourceRejection.TEMPORARY_GRANT -> R.string.import_reject_grant
                    }
                    Text(stringResource(R.string.import_reject_detail, stringResource(label), amount),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (count == 0) Text(stringResource(R.string.import_no_items))
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(result.accepted, key = { it.uri }) { source ->
                    Text(source.name, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    HorizontalDivider()
                }
            }
            Button(onClick = { request.draft.sourceIdentity=result?.accepted;confirming = true }, enabled = !busy && !submitted && count > 0,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_continue)) }
        }
    }

    if (confirming && result != null) {
        fun submit(mode: ImportMode,plan: ImportSeriesPlan?,policy:ImportDuplicatePolicy=ImportDuplicatePolicy.ASK,assignments:ImportAssignments=ImportAssignments()) {
            if (!busy && !submitted) {
                busy = true
                scope.launch {
                    try {
                        if (!isAuthorized()) throw ImportAccessDenied()
                        // The caller must consume request.id only after durable enqueue succeeds.
                        if(onAssignedBatchConfirm!=null)onAssignedBatchConfirm(result.accepted,mode,result.temporaryUris,plan,policy,assignments)
                        else if(onBatchConfirm!=null)onBatchConfirm(result.accepted,mode,result.temporaryUris,plan,policy)
                        else if(plan!=null)requireNotNull(onConfirmSeries).invoke(result.accepted,mode,result.temporaryUris,plan)
                        else onConfirm(result.accepted, mode, result.temporaryUris)
                        submitted = true
                        confirming = false
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { failure = true; confirming = false }
                    finally { busy = false }
                }
            }
        }
        ImportConfirmationDialog(summarizeSources(result.accepted), busy, onDismiss = {
            if (!busy) request.draft.closeConfirmation()
        }, onConfirm = {mode->submit(mode,null)},catalog=catalog,sources=result.accepted,draft=request.draft,
            authorized=isAuthorized,offeredMoveWrites=request.offeredMoveWrites(isAuthorized),onPlanConfirm=if(onConfirmSeries!=null){{mode,plan->submit(mode,plan)}} else null,
            onBatchConfirm=if(onBatchConfirm!=null){{mode,plan,policy->submit(mode,plan,policy)}} else null,
            onAssignedBatchConfirm=if(onAssignedBatchConfirm!=null){{mode,plan,policy,assignments->submit(mode,plan,policy,assignments)}} else null)
    }
}
