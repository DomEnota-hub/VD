package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*

@Composable
internal fun MaterialLinkRuleEditor(initial:MaterialLinkRuleEntity,results:List<MaterialLinkResult>,ready:Boolean,
    catalog:CatalogDatabase,photos:PrivatePhotos,busy:Boolean,authorized:()->Boolean,
    onDraftChanged:(MaterialLinkRuleEntity)->Boolean,onClose:()->Unit,onSave:(MaterialLinkRuleEntity)->Unit){
    var draft by remember(initial.id){mutableStateOf(initial)}
    var discard by remember{mutableStateOf(false)}
    var showMatches by remember{mutableStateOf(false)}
    var viewing by remember{mutableStateOf<MediaEntity?>(null)}
    var draftError by remember{mutableStateOf(false)}
    val enabled=!busy && authorized()
    val valid=remember(draft){runCatching{draft.validate()}.isSuccess}
    val matches=remember(draft,results){results.filter{draft.matches(it.identifier)}}
    val eligible=remember(matches){matches.filter{it.candidate.url==null}}
    val excluded=remember(draft.excludedMediaIds){draft.excludedIds()}
    val selected=remember(eligible,excluded){eligible.count{it.candidate.id !in excluded}}
    fun update(next:MaterialLinkRuleEntity){
        if(!enabled)return
        if(onDraftChanged(next)){draft=next;draftError=false}else draftError=true
    }
    fun close(){if(!busy)discard=true}
    if(discard){DiscardChangesDialog(onDiscard=onClose,onContinue={discard=false});return}
    viewing?.let{item->LinkMaterialPreview(item,catalog,photos,authorized){viewing=null};return}
    if(showMatches){
        RuleMatchList(matches,excluded,draft,catalog,photos,authorized,ready,enabled,draftError,
            onExcluded={update(draft.withExclusions(it))},onOpen={viewing=it},onClose={showMatches=false})
        return
    }
    AssignmentDialog(onDismissRequest=::close,expanded=true,title={Text("Редактор правила")},text={
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(draft.name,{update(draft.copy(name=it.take(120)))},label={Text("Название")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("Совпадение",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                FilterChip(draft.matchMode=="ALL",{update(draft.copy(matchMode="ALL"))},{Text("Все")},enabled=enabled)
                Spacer(Modifier.width(4.dp))
                FilterChip(draft.matchMode=="ANY",{update(draft.copy(matchMode="ANY"))},{Text("Любое")},enabled=enabled)
            }
            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    LinkPresence("Цифры",draft.digits,enabled){v->update(draft.copy(digits=v,minDigits=if(v=="NO")null else draft.minDigits,maxDigits=if(v=="NO")null else draft.maxDigits))}
                    if(draft.digits!="NO")LinkBounds(draft.minDigits,draft.maxDigits,enabled){a,b->update(draft.copy(minDigits=a,maxDigits=b))}
                    HorizontalDivider()
                    LinkPresence("Буквы",draft.letters,enabled){v->update(draft.copy(letters=v,minLetters=if(v=="NO")null else draft.minLetters,maxLetters=if(v=="NO")null else draft.maxLetters))}
                    if(draft.letters!="NO")LinkBounds(draft.minLetters,draft.maxLetters,enabled){a,b->update(draft.copy(minLetters=a,maxLetters=b))}
                    HorizontalDivider()
                    LinkPresence("Спецсимволы",draft.symbols,enabled,anyLabel="Разрешить"){update(draft.copy(symbols=it))}
                    if(draft.matchMode=="ANY")Text("Ограничения спецсимволов действуют всегда.",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(draft.symbols!="NO")OutlinedTextField(draft.allowedSymbols,{update(draft.copy(allowedSymbols=it.take(80)))},
                        label={Text("Допустимые символы")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    HorizontalDivider()
                    Text("Общая длина",style=MaterialTheme.typography.labelLarge)
                    LinkBounds(draft.minLength,draft.maxLength,enabled){a,b->update(draft.copy(minLength=a,maxLength=b))}
                }
            }
            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    OutlinedTextField(draft.containsText,{update(draft.copy(containsText=it.take(120)))},label={Text("Содержит")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(draft.prefix,{update(draft.copy(prefix=it.take(120)))},label={Text("Начинается с")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(draft.suffix,{update(draft.copy(suffix=it.take(120)))},label={Text("Заканчивается на")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Учитывать регистр",Modifier.weight(1f))
                        ArcanumSwitch(draft.caseSensitive,{update(draft.copy(caseSensitive=it))},enabled=enabled)
                    }
                }
            }
            LinkAddressEditor(draft.template,draft.separator,enabled,
                onAddress={update(draft.copy(template=it.take(2048)))},
                onSeparator={update(draft.copy(separator=it))},
                sample=eligible.firstOrNull()?.identifier ?: "49824")
            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant,
                modifier=Modifier.fillMaxWidth().clickable(enabled=enabled && ready){showMatches=true}.testTag("link_rule_matches")){
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=12.dp,vertical=8.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Icon(Icons.Outlined.VideoLibrary,null,tint=MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)){
                        Text("Совпадения",style=MaterialTheme.typography.titleSmall)
                        if(ready)Text("Выбрано $selected из ${eligible.size}",style=MaterialTheme.typography.bodySmall)
                    }
                    CatalogCountBadge(if(ready)matches.size else null)
                    Icon(Icons.Outlined.ChevronRight,null)
                }
            }
            if(draftError)ErrorNotice("Не удалось сохранить черновик")
            if(!valid)Text("Проверьте диапазоны, условия и адрес.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={PrimaryAction(enabled=enabled && valid && !draftError,onClick={onSave(draft.copy(name=draft.name.trim(),template=draft.template.trim()))}){Text("Сохранить")}},
        dismissButton={SecondaryAction(enabled=!busy,onClick=::close){Text("Отмена")}})
}

@Composable
internal fun LinkPresence(label:String,state:String,enabled:Boolean,anyLabel:String="Неважно",onChange:(String)->Unit){
    Text(label,style=MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        for((value,title) in listOf("YES" to "Есть","ANY" to anyLabel,"NO" to "Нет")){
            FilterChip(state==value,{onChange(value)},{Text(title,maxLines=1)},enabled=enabled)
        }
    }
}

@Composable
internal fun LinkBounds(min:Int?,max:Int?,enabled:Boolean,onChange:(Int?,Int?)->Unit){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedTextField(min?.toString().orEmpty(),{onChange(it.filter{c->c in '0'..'9'}.take(3).toIntOrNull(),max)},
            label={Text("Минимум")},singleLine=true,enabled=enabled,modifier=Modifier.weight(1f).testTag("link_rule_min"),
            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Number),
            isError=min!=null && (min>250 || (max!=null && min>max)))
        OutlinedTextField(max?.toString().orEmpty(),{onChange(min,it.filter{c->c in '0'..'9'}.take(3).toIntOrNull())},
            label={Text("Максимум")},singleLine=true,enabled=enabled,modifier=Modifier.weight(1f).testTag("link_rule_max"),
            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Number),
            isError=max!=null && (max>250 || (min!=null && min>max)))
    }
}
