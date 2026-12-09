package com.domenota.arcanum

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.domenota.arcanum.database.PersonTemplateLabel
import com.domenota.arcanum.database.TagEntity
import kotlinx.coroutines.flow.collect
import com.domenota.arcanum.database.requireCatalogAccess
import kotlinx.coroutines.CancellationException

private fun assignmentTitle(kind:String)=when(kind){"TAG"->"Теги";"PERSON"->"Люди";else->"Коллекция"}
private fun ImportAssignments.ids(kind:String)=when(kind){"TAG"->tagIds;"PERSON"->personIds;else->setOfNotNull(collectionId)}
private fun ImportAssignments.withIds(kind:String,ids:Set<String>)=when(kind){"TAG"->copy(tagIds=ids);"PERSON"->copy(personIds=ids);else->copy(collectionId=ids.singleOrNull())}

internal fun effectiveImportTags(manual:Set<String>,automatic:List<PersonTemplateLabel>):Set<String> =
    manual+automatic.map{it.tagId}

internal fun manualImportTagSelection(previous:Set<String>,requested:Set<String>,automatic:Set<String>):Set<String> =
    (requested-automatic)+(previous intersect automatic)

@Composable
internal fun importTemplateLabels(catalog:CatalogDatabase?,people:Set<String>,authorized:()->Boolean):List<PersonTemplateLabel>? {
    var rows by remember(catalog,people){mutableStateOf<List<PersonTemplateLabel>?>(if(people.isEmpty())emptyList() else null)}
    LaunchedEffect(catalog,people){
        if(catalog!=null && people.isNotEmpty())try{
            requireCatalogAccess(authorized)
            catalog.personExtrasDao().templateLabels(people.toList()).collect{
                requireCatalogAccess(authorized);rows=it
            }
        }catch(c:CancellationException){throw c}catch(_:Exception){rows=null}
    }
    return if(authorized())rows else null
}

@Composable
private fun ImportTemplateDetails(rows:List<PersonTemplateLabel>?,manual:Set<String> = emptySet()) {
    if(rows==null){Text("Проверяем автотеги…",style=MaterialTheme.typography.bodySmall);return}
    if(rows.isEmpty())return
    Column(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
        Text("Автотеги · "+rows.map{it.tagId}.distinct().size,color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
        rows.groupBy{it.personId}.values.forEach{group->
            Text(group.first().personName+": "+group.joinToString(" · "){it.tagName+(if(it.tagId in manual)" (вручную)" else "")},
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ImportAssignmentSummary(catalog:CatalogDatabase,assignments:ImportAssignments,hasPdf:Boolean,
    enabled:Boolean,authorized:()->Boolean,automatic:List<PersonTemplateLabel>?=emptyList(),onChoose:(String)->Unit) {
    var collectionName by remember(assignments.collectionId){mutableStateOf<String?>(null)}
    LaunchedEffect(catalog,assignments.collectionId){
        val id=assignments.collectionId ?: return@LaunchedEffect
        try{requireCatalogAccess(authorized);val name=catalog.relationsDao().collection(id)?.name;requireCatalogAccess(authorized);collectionName=name}
        catch(e:CancellationException){throw e}catch(_:Exception){}
    }
    var manualLabels by remember(catalog,assignments.tagIds){mutableStateOf<List<TagEntity>>(emptyList())}
    LaunchedEffect(catalog,assignments.tagIds){
        if(assignments.tagIds.isNotEmpty())try{
            requireCatalogAccess(authorized)
            catalog.personExtrasDao().selectedTagLabels(assignments.tagIds.toList()).collect{
                requireCatalogAccess(authorized);manualLabels=it
            }
        }catch(c:CancellationException){throw c}catch(_:Exception){manualLabels=emptyList()}
    }
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text("Для всех материалов",style=MaterialTheme.typography.labelLarge)
        Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant,
            border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
            Column {
                val kinds=if(hasPdf)listOf("TAG") else listOf("PERSON","TAG","COLLECTION")
                kinds.forEachIndexed {index,kind->
                    val count=if(kind=="TAG")effectiveImportTags(assignments.tagIds,automatic.orEmpty()).size else assignments.ids(kind).size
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
        if(manualLabels.isNotEmpty())Text("Вручную: "+manualLabels.joinToString(" · "){it.name},style=MaterialTheme.typography.bodySmall)
        if(!hasPdf)ImportTemplateDetails(automatic,assignments.tagIds)
        if(hasPdf)Text("Для группы с PDF доступны теги.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ImportAssignmentPicker(catalog:CatalogDatabase,kind:String,assignments:ImportAssignments,authorized:()->Boolean,
    onClose:()->Unit,onApply:(ImportAssignments)->Unit,draft:ImportDraft?=null) {
    var local by remember(kind,assignments){mutableStateOf(assignments.ids(kind))}
    val selected=draft?.pendingIds ?: local
    val preview=importTemplateLabels(catalog,if(kind=="PERSON")selected else assignments.personIds,authorized)
    val automatic=if(kind=="TAG")preview.orEmpty() else emptyList()
    val automaticIds=automatic.map{it.tagId}.toSet()
    val effective=selected+automaticIds
    val provenance=automatic.groupBy{it.tagId}.mapValues{(_,rows)->"Автоматически · "+rows.map{it.personName}.distinct().joinToString(" · ")}
    AssignmentDialog(onDismissRequest=onClose,expanded=true,title={
        GroupAssignmentTitle(assignmentTitle(kind),effective.size)
    },text={
        GroupAssignmentBody(catalog,kind,effective,authorized,authorized() && (kind!="TAG" || preview!=null),allowCreate=false,single=kind=="COLLECTION",selectedProvenance=provenance,protectedSelected=automaticIds,header=if(kind=="PERSON"){{
            // Bound the preview so search and list remain usable with many selected people.
            Column(Modifier.heightIn(max=144.dp).then(Modifier.verticalScroll(rememberScrollState()))){ImportTemplateDetails(preview,if(kind=="TAG")selected else assignments.tagIds)}
        }}else if(kind=="TAG" && preview==null){{Text("Проверяем автотеги…",style=MaterialTheme.typography.bodySmall)}}else null){ids->
            val manual=if(kind=="TAG")manualImportTagSelection(selected,ids,automaticIds) else ids
            if((manual+automaticIds).size<=100){if(draft!=null)draft.pendingIds=manual else local=manual}
        }
    },confirmButton={PrimaryAction(enabled=authorized() && (kind!="TAG" || (preview!=null && effective.size<=100)),onClick={if(authorized())onApply(assignments.withIds(kind,selected))}){Text("Готово")}},
        dismissButton={SecondaryAction(onClick=onClose){Text("Отмена")}})
}
