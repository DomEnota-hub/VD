package com.domenota.arcanum

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.ImportAssignments
import com.domenota.arcanum.database.requireCatalogAccess
import kotlinx.coroutines.CancellationException

private fun assignmentTitle(kind:String)=when(kind){"TAG"->"Теги";"PERSON"->"Люди";else->"Коллекция"}
private fun ImportAssignments.ids(kind:String)=when(kind){"TAG"->tagIds;"PERSON"->personIds;else->setOfNotNull(collectionId)}
private fun ImportAssignments.withIds(kind:String,ids:Set<String>)=when(kind){"TAG"->copy(tagIds=ids);"PERSON"->copy(personIds=ids);else->copy(collectionId=ids.singleOrNull())}

@Composable
internal fun ImportAssignmentSummary(catalog:CatalogDatabase,assignments:ImportAssignments,hasPdf:Boolean,
    enabled:Boolean,authorized:()->Boolean,onChoose:(String)->Unit) {
    var collectionName by remember(assignments.collectionId){mutableStateOf<String?>(null)}
    LaunchedEffect(catalog,assignments.collectionId){
        val id=assignments.collectionId ?: return@LaunchedEffect
        try{requireCatalogAccess(authorized);val name=catalog.relationsDao().collection(id)?.name;requireCatalogAccess(authorized);collectionName=name}
        catch(e:CancellationException){throw e}catch(_:Exception){}
    }
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text("Для всех материалов",style=MaterialTheme.typography.labelLarge)
        Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant,
            border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
            Column {
                val kinds=if(hasPdf)listOf("TAG") else listOf("PERSON","TAG","COLLECTION")
                kinds.forEachIndexed {index,kind->
                    val count=assignments.ids(kind).size
                    val tint=if(count>0)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Row(Modifier.fillMaxWidth().clickable(enabled=enabled){onChoose(kind)}.heightIn(min=48.dp)
                        .padding(horizontal=12.dp,vertical=8.dp).testTag("import_assign_"+kind),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Icon(directoryIcon(kind),null,tint=tint,modifier=Modifier.size(20.dp))
                        Text(assignmentTitle(kind),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                        Text(if(count==0)"Не выбрано" else if(kind=="COLLECTION")collectionName ?: "Выбрана" else count.toString(),
                            Modifier.widthIn(max=112.dp),maxLines=1,overflow=TextOverflow.Ellipsis,color=tint,style=MaterialTheme.typography.bodySmall)
                        Icon(Icons.Outlined.ChevronRight,null,tint=tint,modifier=Modifier.size(18.dp))
                    }
                    if(index<kinds.lastIndex)HorizontalDivider(Modifier.padding(horizontal=12.dp),color=MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        if(hasPdf)Text("Для группы с PDF доступны теги.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ImportAssignmentPicker(catalog:CatalogDatabase,kind:String,assignments:ImportAssignments,authorized:()->Boolean,
    onClose:()->Unit,onApply:(ImportAssignments)->Unit,draft:ImportDraft?=null) {
    var local by remember(kind,assignments){mutableStateOf(assignments.ids(kind))}
    val selected=draft?.pendingIds ?: local
    AssignmentDialog(onDismissRequest=onClose,expanded=true,title={
        GroupAssignmentTitle(assignmentTitle(kind),selected.size)
    },text={
        GroupAssignmentBody(catalog,kind,selected,authorized,authorized(),allowCreate=false,single=kind=="COLLECTION"){ids->
            if(ids.size<=100){if(draft!=null)draft.pendingIds=ids else local=ids}
        }
    },confirmButton={PrimaryAction(enabled=authorized(),onClick={if(authorized())onApply(assignments.withIds(kind,selected))}){Text("Готово")}},
        dismissButton={SecondaryAction(onClick=onClose){Text("Отмена")}})
}
