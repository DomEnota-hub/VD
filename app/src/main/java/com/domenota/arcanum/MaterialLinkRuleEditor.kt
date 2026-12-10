package com.domenota.arcanum

import androidx.compose.foundation.layout.*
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
internal fun MaterialLinkRuleEditor(initial:MaterialLinkRuleEntity,identifiers:List<String>,busy:Boolean,authorized:()->Boolean,
    onClose:()->Unit,onSave:(MaterialLinkRuleEntity)->Unit){
    var draft by remember(initial.id){mutableStateOf(initial)}
    var discard by remember{mutableStateOf(false)}
    val enabled=!busy && authorized()
    val valid=remember(draft){runCatching{draft.validate()}.isSuccess}
    val demo=remember(draft,identifiers){
        val examples=if(identifiers.isEmpty())listOf("49824","00082","1234","123","498246","df3217","321_987","12345_","ab1234567") else identifiers
        val matched=examples.filter(draft::matches)
        Triple(matched.size,(matched.take(3)+examples.filterNot(draft::matches).take(3)).distinct(),matched.firstOrNull())
    }
    fun close(){if(!busy){if(draft!=initial)discard=true else onClose()}}
    if(discard){DiscardChangesDialog(onDiscard=onClose,onContinue={discard=false});return}
    AssignmentDialog(onDismissRequest=::close,expanded=true,title={Text("Редактор правила")},text={
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(draft.name,{draft=draft.copy(name=it.take(120))},label={Text("Название")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("Совпадение",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                FilterChip(draft.matchMode=="ALL",{draft=draft.copy(matchMode="ALL")},{Text("Все")},enabled=enabled)
                Spacer(Modifier.width(4.dp))
                FilterChip(draft.matchMode=="ANY",{draft=draft.copy(matchMode="ANY")},{Text("Любое")},enabled=enabled)
            }
            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    LinkPresence("Цифры",draft.digits,enabled){v->draft=draft.copy(digits=v,minDigits=if(v=="NO")null else draft.minDigits,maxDigits=if(v=="NO")null else draft.maxDigits)}
                    if(draft.digits!="NO")LinkBounds(draft.minDigits,draft.maxDigits,enabled){a,b->draft=draft.copy(minDigits=a,maxDigits=b)}
                    HorizontalDivider()
                    LinkPresence("Буквы",draft.letters,enabled){v->draft=draft.copy(letters=v,minLetters=if(v=="NO")null else draft.minLetters,maxLetters=if(v=="NO")null else draft.maxLetters)}
                    if(draft.letters!="NO")LinkBounds(draft.minLetters,draft.maxLetters,enabled){a,b->draft=draft.copy(minLetters=a,maxLetters=b)}
                    HorizontalDivider()
                    LinkPresence("Спецсимволы",draft.symbols,enabled,anyLabel="Разрешить"){draft=draft.copy(symbols=it)}
                    if(draft.matchMode=="ANY")Text("Ограничения спецсимволов действуют всегда.",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(draft.symbols!="NO")OutlinedTextField(draft.allowedSymbols,{draft=draft.copy(allowedSymbols=it.take(80))},
                        label={Text("Допустимые символы")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    HorizontalDivider()
                    Text("Общая длина",style=MaterialTheme.typography.labelLarge)
                    LinkBounds(draft.minLength,draft.maxLength,enabled){a,b->draft=draft.copy(minLength=a,maxLength=b)}
                }
            }
            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    OutlinedTextField(draft.containsText,{draft=draft.copy(containsText=it.take(120))},label={Text("Содержит")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(draft.prefix,{draft=draft.copy(prefix=it.take(120))},label={Text("Начинается с")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(draft.suffix,{draft=draft.copy(suffix=it.take(120))},label={Text("Заканчивается на")},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Учитывать регистр",Modifier.weight(1f))
                        ArcanumSwitch(draft.caseSensitive,{draft=draft.copy(caseSensitive=it)},enabled=enabled)
                    }
                }
            }
            OutlinedTextField(draft.template,{draft=draft.copy(template=it.take(2048))},label={Text("Шаблон ссылки")},
                placeholder={Text("https://site.example/file/{id}")},leadingIcon={Icon(Icons.Outlined.Link,null)},
                singleLine=true,enabled=enabled,isError=renderMaterialLink(draft.template,"12345")==null,modifier=Modifier.fillMaxWidth())
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("Идентификатор: {id}",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                TextButton(enabled=enabled && !draft.template.contains("{id}"),onClick={draft=draft.copy(template=(draft.template+"{id}").take(2048))}){Text("Вставить")}
            }
            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Совпадения",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                        CatalogCountBadge(demo.first)
                    }
                    if(identifiers.isEmpty())Text("Примеры",style=MaterialTheme.typography.labelSmall)
                    demo.second.forEach{value->
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Icon(if(draft.matches(value))Icons.Outlined.CheckCircle else Icons.Outlined.Close,null,
                                tint=if(draft.matches(value))MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(18.dp))
                            Text(value,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                    demo.third?.let{value->renderMaterialLink(draft.template,value)?.let{url->
                        Text(url,color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.bodySmall)
                    }}
                }
            }
            if(!valid)Text("Проверьте диапазоны, условия и шаблон ссылки.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={PrimaryAction(enabled=enabled && valid,onClick={onSave(draft.copy(name=draft.name.trim(),template=draft.template.trim()))}){Text("Сохранить")}},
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
