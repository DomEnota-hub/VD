package com.domenota.arcanum

import android.text.format.Formatter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
    onAssignedBatchConfirm:(suspend (List<ImportSource>,ImportMode,Set<String>,ImportSeriesPlan?,ImportDuplicatePolicy,ImportAssignments)->Unit)?=null,
    onAddFiles: (() -> Boolean)? = null
) {
    var selection by remember(request.id) { mutableStateOf<DocumentSelection?>(null) }
    var loading by remember(request.id) { mutableStateOf(true) }
    var failure by remember(request.id) { mutableStateOf(false) }
    var confirming by request.draft::confirming
    var busy by remember(request.id) { mutableStateOf(false) }
    var submitted by remember(request.id) { mutableStateOf(false) }
    var revision by remember(request.id) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val notices = LocalArcanumNotices.current
    val sourceRevision = request.revision
    var resolvedRevision by remember(request.id) { mutableIntStateOf(-1) }
    val editable = request.kind == IncomingImportKind.DOCUMENTS && onAddFiles != null
    val thumbnails=remember(request.id){GalleryThumbnailLoader(context,isAuthorized)}
    DisposableEffect(thumbnails){onDispose{thumbnails.clear()}}
    LaunchedEffect(request.id, revision, sourceRevision, documents) {
        loading = true
        failure = false
        selection = null
        try {
            if (!isAuthorized()) throw ImportAccessDenied()
            val resolved = request.resolve(documents)
            if (!isAuthorized()) throw ImportAccessDenied()
            val previous=request.draft.sourceIdentity
            if(previous!=null && previous!=resolved.accepted){request.draft.closeConfirmation();failure=true}
            if (request.revision == sourceRevision) {
                selection = resolved
                resolvedRevision = sourceRevision
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failure = true }
        finally { loading = false }
    }
    BackHandler(enabled = !busy) {
        if (confirming) request.draft.closeConfirmation() else onCancel()
    }
    val result = selection.takeIf { resolvedRevision == sourceRevision }
    val canEdit = !busy && !submitted && !loading && !confirming && isAuthorized()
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
        if (editable) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val summary = summarizeSources(result?.accepted.orEmpty())
                    Text(pluralStringResource(R.plurals.import_selected_count, summary.count, summary.count),
                        style = MaterialTheme.typography.titleMedium)
                    if (result != null) Text(
                        Formatter.formatFileSize(context, summary.knownBytes) +
                            (if (summary.unknownCount > 0) " + ${summary.unknownCount} без размера" else "") +
                            (if (summary.overflow) " (минимум)" else ""),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = {
                    if (canEdit && onAddFiles?.invoke() != true)
                        notices?.show(context.getString(R.string.import_picker_failed), true)
                }, enabled = canEdit, shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier.testTag("import_add_files")) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить")
                }
            }
        }
        if (result != null) {
            val count = result.accepted.size
            if (!editable) Text(pluralStringResource(R.plurals.import_selected_count, count, count))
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
            LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(result.accepted, key = { it.uri }) { source ->
                    if (editable) {
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
                                    Box(Modifier.width(72.dp).height(48.dp), contentAlignment = Alignment.Center) {
                                        var preview by remember(source.uri,source.size){mutableStateOf<android.graphics.Bitmap?>(null)}
                                        LaunchedEffect(source,confirming,sourceRevision){if(!confirming && source.kind!=SourceKind.PDF && isAuthorized() && preview==null){
                                            for(attempt in 0 until 3){
                                                if(!isAuthorized() || preview!=null) break
                                                if(attempt>0)kotlinx.coroutines.delay(250L*attempt)
                                                if(isAuthorized())preview=thumbnails.load(source,192)
                                            }
                                        }}
                                        val bitmap=preview
                                        if(bitmap!=null && isAuthorized())Image(bitmap.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
                                        else Icon(when (source.kind) {
                                            SourceKind.IMAGE -> Icons.Outlined.PhotoLibrary
                                            SourceKind.VIDEO -> Icons.Outlined.PlayCircleOutline
                                            SourceKind.PDF -> Icons.Outlined.Description
                                        }, null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(source.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium)
                                    val kind = when (source.kind) {
                                        SourceKind.IMAGE -> "Фото"
                                        SourceKind.VIDEO -> "Видео"
                                        SourceKind.PDF -> "PDF"
                                    }
                                    Text(kind + " · " + (source.size?.let { Formatter.formatFileSize(context, it) } ?: "Размер неизвестен"),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { if (canEdit) request.excludeDocument(source.uri, isAuthorized) },
                                    enabled = canEdit, modifier = Modifier.testTag("import_remove_file")) {
                                    Icon(Icons.Outlined.Close, "Исключить ${source.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        Text(source.name, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        HorizontalDivider()
                    }
                }
            }
            Button(onClick = {
                if (isAuthorized() && request.revision == sourceRevision) {
                    request.draft.sourceIdentity=result.accepted
                    confirming = true
                }
            }, enabled = !busy && !submitted && !loading && count > 0 && isAuthorized(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (editable) "Настроить импорт" else stringResource(R.string.import_continue))
            }
        }
    }

    if (confirming && result != null) {
        fun submit(mode: ImportMode,plan: ImportSeriesPlan?,policy:ImportDuplicatePolicy=ImportDuplicatePolicy.ASK,assignments:ImportAssignments=ImportAssignments()) {
            if (!busy && !submitted) {
                busy = true
                scope.launch {
                    try {
                        if (!isAuthorized() || request.revision != sourceRevision) throw ImportAccessDenied()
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
