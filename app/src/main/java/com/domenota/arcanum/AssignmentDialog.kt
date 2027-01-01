package com.domenota.arcanum

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.first
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.domenota.arcanum.database.DirectoryRow

/** Search updates cannot change the measured window, its title or its footer.
 * Only actual viewport changes (IME, rotation) may resize the surface.
 */
@Composable
internal fun AssignmentDialog(onDismissRequest:()->Unit,title:@Composable ()->Unit,
    text:@Composable ()->Unit,confirmButton:@Composable ()->Unit,
    dismissButton:(@Composable ()->Unit)?=null, compact:Boolean=false,expanded:Boolean=false,fullEditor:Boolean=false) {
    ProtectedFullscreenWindow(onDismissRequest=onDismissRequest,fullEditor=fullEditor) {
        BoxWithConstraints(Modifier.fillMaxSize().then(if(fullEditor)Modifier else Modifier.padding(12.dp)),
            contentAlignment=Alignment.Center) {
            val shortWide = compactLandscapeViewport() && maxWidth >= 480.dp
            Surface(modifier=Modifier.width(if(fullEditor)maxWidth else minOf(maxWidth,if(shortWide)720.dp else if(expanded)600.dp else 420.dp)).then(
                if(expanded || fullEditor)Modifier.height(maxHeight)
                else if(compact) Modifier.heightIn(max=minOf(maxHeight,560.dp)) else Modifier.height(minOf(maxHeight,560.dp)))
                .testTag("assignment_dialog"),shape=RoundedCornerShape(if(fullEditor)0.dp else 20.dp),
                color=if(fullEditor)MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface,
                border=if(fullEditor)null else androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
                DialogViewport(
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = if (expanded) 12.dp else 20.dp,
                        vertical = if (shortWide || maxHeight < 200.dp) 4.dp else if (expanded) 8.dp else 12.dp,
                    ),
                    fillBody = expanded || !compact,
                    header = {
                        Box(Modifier.fillMaxWidth().testTag("assignment_title")) {
                            ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                        }
                    },
                    body = {
                        val scroll = if (expanded) Modifier else Modifier.verticalScroll(rememberScrollState())
                        Column(Modifier.fillMaxWidth().then(scroll)) { text() }
                    },
                    footer = {
                        Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DialogActions(Modifier.testTag("assignment_footer")) {
                                dismissButton?.invoke()
                                confirmButton()
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun AssignmentSearchField(term:String,onTerm:(String)->Unit,kind:String,enabled:Boolean,
    hint:String="Поиск") {
    OutlinedTextField(term,onTerm,singleLine=true,enabled=enabled,
        placeholder={Text(hint)},leadingIcon={Icon(directoryIcon(kind),null)},
        trailingIcon={if(term.isNotEmpty())IconButton(onClick={onTerm("")},enabled=enabled){Icon(Icons.Default.Close,"Очистить")}},
        modifier=Modifier.fillMaxWidth().testTag("assignment_search"))
}

/** Fixed search-results viewport, independently scrollable. Create occupies a
 * row of the list, never a new dialog or a new variable-height footer.
 */
@Composable
internal fun AssignmentResults(kind:String,rows:List<DirectoryRow>,enabled:Boolean,
    onSelect:(DirectoryRow)->Unit,createLabel:String?=null,onCreate:(()->Unit)?=null,
    more:(()->Unit)?=null,emptyLabel:String?=null,compact:Boolean=false,loading:Boolean=false,failed:Boolean=false,dense:Boolean=false,portraitCatalog:com.domenota.arcanum.database.CatalogDatabase?=null,authorized:()->Boolean={false},
    expandedModifier:Modifier?=null,selectedRows:List<Pair<String,String>> = emptyList(),
    onRemove:((String)->Unit)?=null,searchKey:String="",listHeader:(@Composable ()->Unit)?=null,listSearch:(@Composable ()->Unit)?=null,pageCount:Int=rows.size,
    selectedProvenance:Map<String,String> = emptyMap(),protectedSelected:Set<String> = emptySet(),
    selectedWarningTags:Set<String> = emptySet()) {
    if(expandedModifier!=null){
        val state=rememberLazyListState()
        LaunchedEffect(searchKey){state.scrollToItem(if(listSearch!=null && listHeader!=null && searchKey.isNotEmpty())1 else 0)}
        AutoLoadAssignmentTail(state,pageCount,enabled && authorized() && !failed && !loading,more,searchKey)
        LazyColumn(expandedModifier.fillMaxWidth().testTag("assignment_results"),state=state,
            verticalArrangement=Arrangement.spacedBy(3.dp),contentPadding=PaddingValues(bottom=4.dp)){
            if(listHeader!=null)item(key="header"){listHeader()}
            if(listSearch!=null)item(key="search"){listSearch()}
            items(selectedRows,key={"selected:"+it.first}){(id,name)->
                ExpandedAssignmentRow(kind,id,name,true,enabled,portraitCatalog,authorized,selectedProvenance[id],id in protectedSelected,warning=id in selectedWarningTags){onRemove?.invoke(id)}
            }
            if(createLabel!=null && onCreate!=null)item(key="create"){
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=enabled && authorized(),onClick=onCreate).padding(horizontal=10.dp,vertical=6.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Icon(Icons.Default.Add,null,tint=MaterialTheme.colorScheme.primary)
                    Text(createLabel,color=MaterialTheme.colorScheme.primary,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
            }
            items(rows,key={"row:"+it.id}){row->
                ExpandedAssignmentRow(kind,row.id,row.name,false,enabled,portraitCatalog,authorized,warning=row.warning){onSelect(row)}
            }

            if(more!=null && !failed)item(key="loading_tail"){Spacer(Modifier.height(1.dp))}
            if(failed)item(key="error"){ErrorNotice("Не удалось загрузить записи")}
            else if(loading && rows.isEmpty())item(key="loading"){Text("Поиск…",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(8.dp))}
            else if(rows.isEmpty() && selectedRows.isEmpty() && createLabel==null)item(key="empty"){
                Text(emptyLabel ?: "Нет доступных записей",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(8.dp))
            }
        }
        return
    }
    // Keep a small, constant results viewport across debounce, empty and create states.
    // In a short IME viewport the parent body scrolls; never resize the window per result.
    val state=rememberLazyListState()
    AutoLoadAssignmentTail(state,pageCount,enabled && !failed && !loading,more,searchKey)
    LazyColumn(Modifier.fillMaxWidth().height(if(dense)76.dp else if(compact)128.dp else 180.dp).testTag("assignment_results"),state=state) {
        if(createLabel!=null && onCreate!=null)item(key="create") {
            ListItem(headlineContent={Text(createLabel,maxLines=2,overflow=TextOverflow.Ellipsis)},
                leadingContent={Icon(Icons.Default.Add,null,tint=MaterialTheme.colorScheme.primary)},
                modifier=Modifier.clickable(enabled=enabled,onClick=onCreate))
        }
        items(rows,key={"row:"+it.id}) {row ->
            ListItem(headlineContent={Text(row.name,maxLines=2,overflow=TextOverflow.Ellipsis)},
                leadingContent={if(kind=="PERSON" && portraitCatalog!=null)PersonPortrait(portraitCatalog,row.id,authorized,Modifier.size(36.dp)) else Icon(directoryIcon(kind),null)},
                trailingContent={Icon(Icons.Default.Add,null)},
                modifier=Modifier.warningTagIdentity(row.id, row.warning)
                    .then(warningTagBorder(row.warning)?.let { Modifier.border(it, RoundedCornerShape(10.dp)) } ?: Modifier)
                    .clickable(enabled=enabled){onSelect(row)})
        }

        if(more!=null && !failed)item(key="loading_tail"){Spacer(Modifier.height(1.dp))}
        if(failed)item(key="error"){ErrorNotice("Не удалось загрузить записи")}
        else if(loading && rows.isEmpty())item(key="loading"){Text("Поиск…",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(8.dp))}
        else if(rows.isEmpty() && createLabel==null)item(key="empty"){Text(emptyLabel ?: "Нет доступных записей",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(8.dp))}
    }
}


/** One compact, accessible row for both assigned and available records. */
@Composable
private fun ExpandedAssignmentRow(kind:String,id:String,name:String,selected:Boolean,enabled:Boolean,
    catalog:com.domenota.arcanum.database.CatalogDatabase?,authorized:()->Boolean,provenance:String?=null,fixedSelection:Boolean=false,warning:Boolean=false,onClick:()->Unit){
    val colors=MaterialTheme.colorScheme
    val accent=colors.primary
    Surface(color=if(selected)accent.copy(alpha=.09f) else colors.surfaceVariant.copy(alpha=.42f),
        shape=RoundedCornerShape(10.dp),border=warningTagBorder(warning),modifier=Modifier.warningTagIdentity(id,warning)){
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
            .selectable(selected=selected,enabled=enabled && authorized() && !fixedSelection,role=Role.Checkbox,onClick={if(authorized() && !fixedSelection)onClick()})
            .padding(horizontal=10.dp,vertical=6.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            if(kind=="PERSON" && catalog!=null)PersonPortrait(catalog,id,authorized,Modifier.size(32.dp))
            else Icon(directoryIcon(kind),null,Modifier.size(22.dp),tint=if(selected || kind=="TAG")accent else colors.onSurfaceVariant)
            Column(Modifier.weight(1f)){
                Text(name,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium,color=if(selected)accent else colors.onSurface)
                provenance?.let{Text(it,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)}
            }
            Icon(if(selected)Icons.Default.Check else Icons.Default.Add,
                if(fixedSelection)"Автоматически выбран" else if(selected)"Убрать" else "Добавить",Modifier.size(20.dp),tint=if(selected)accent else colors.onSurfaceVariant)
        }
    }
}

/** One request per observed page size; effects re-arm only when results advance. */
@Composable
internal fun AutoLoadAssignmentTail(state:androidx.compose.foundation.lazy.LazyListState,
    count:Int,enabled:Boolean,more:(()->Unit)?,searchKey:String){
    val latest by androidx.compose.runtime.rememberUpdatedState(more)
    LaunchedEffect(state,count,enabled,more!=null,searchKey){
        if(!enabled || more==null)return@LaunchedEffect
        snapshotFlow{
            val info=state.layoutInfo
            info.totalItemsCount>0 && info.visibleItemsInfo.lastOrNull()?.index?.let{it>=info.totalItemsCount-4}==true
        }.first{it}
        latest?.invoke()
    }
}
