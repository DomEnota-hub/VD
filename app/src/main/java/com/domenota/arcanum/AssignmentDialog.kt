package com.domenota.arcanum

import androidx.compose.foundation.clickable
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
    dismissButton:(@Composable ()->Unit)?=null, compact:Boolean=false) {
    ProtectedFullscreenWindow(onDismissRequest=onDismissRequest) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(12.dp),
            contentAlignment=Alignment.Center) {
            Surface(modifier=Modifier.width(minOf(maxWidth,420.dp)).then(if(compact) Modifier.heightIn(max=minOf(maxHeight,560.dp)) else Modifier.height(minOf(maxHeight,560.dp)))
                .testTag("assignment_dialog"),shape=RoundedCornerShape(20.dp),
                color=MaterialTheme.colorScheme.surface,border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
                Column((if(compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize()).padding(horizontal=20.dp,vertical=12.dp),
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth().testTag("assignment_title")) {
                        ProvideTextStyle(MaterialTheme.typography.titleLarge){title()}
                    }
                    Column(Modifier.weight(1f,fill=!compact).fillMaxWidth().verticalScroll(rememberScrollState())){text()}
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().testTag("assignment_footer"),
                        horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End),verticalAlignment=Alignment.CenterVertically) {
                        dismissButton?.invoke();confirmButton()
                    }
                }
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
    more:(()->Unit)?=null,emptyLabel:String?=null,compact:Boolean=false,loading:Boolean=false,failed:Boolean=false,dense:Boolean=false,portraitCatalog:com.domenota.arcanum.database.CatalogDatabase?=null,authorized:()->Boolean={false}) {
    // Keep a small, constant results viewport across debounce, empty and create states.
    // In a short IME viewport the parent body scrolls; never resize the window per result.
    LazyColumn(Modifier.fillMaxWidth().height(if(dense)76.dp else if(compact)128.dp else 180.dp).testTag("assignment_results")) {
        if(createLabel!=null && onCreate!=null)item(key="create") {
            ListItem(headlineContent={Text(createLabel,maxLines=2,overflow=TextOverflow.Ellipsis)},
                leadingContent={Icon(Icons.Default.Add,null,tint=MaterialTheme.colorScheme.primary)},
                modifier=Modifier.clickable(enabled=enabled,onClick=onCreate))
        }
        items(rows,key={"row:"+it.id}) {row ->
            ListItem(headlineContent={Text(row.name,maxLines=2,overflow=TextOverflow.Ellipsis)},
                leadingContent={if(kind=="PERSON" && portraitCatalog!=null)PersonPortrait(portraitCatalog,row.id,authorized,Modifier.size(36.dp)) else Icon(directoryIcon(kind),null)},
                trailingContent={Icon(Icons.Default.Add,null)},
                modifier=Modifier.clickable(enabled=enabled){onSelect(row)})
        }
        if(more!=null)item(key="more"){TextButton(enabled=enabled,onClick=more){Text("Показать ещё")}}
        if(failed)item(key="error"){ErrorNotice("Не удалось загрузить записи")}
        else if(loading && rows.isEmpty())item(key="loading"){Text("Поиск…",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(8.dp))}
        else if(rows.isEmpty() && createLabel==null)item(key="empty"){Text(emptyLabel ?: "Нет доступных записей",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(8.dp))}
    }
}
