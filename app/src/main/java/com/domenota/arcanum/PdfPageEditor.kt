package com.domenota.arcanum

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PdfPageEditor(pdf:NativePdfSession,count:Int,hidden:Set<Int>,authorized:()->Boolean,persistent:Boolean,
    onClose:()->Unit,onApply:suspend(Set<Int>)->Unit){
    var draft by remember(pdf){mutableStateOf(hidden)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    if(!authorized())return
    AssignmentDialog(onDismissRequest={if(!busy)onClose()},expanded=true,fullEditor=true,
        title={Text("Редактировать страницы")},text={
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Text("Скрыто: ${draft.size} · Осталось: ${count-draft.size}",style=MaterialTheme.typography.titleSmall)
                Text(if(persistent)"Отметьте ненужные страницы. Оригинал не изменится, исключения сохранятся."
                    else "Исключения сохраняются только до закрытия документа.",style=MaterialTheme.typography.bodySmall)
                if(error)ErrorNotice("Не удалось сохранить изменения")
                TextButton(enabled=!busy && draft.isNotEmpty(),onClick={draft=emptySet()}){Text("Восстановить все")}
                LazyVerticalGrid(GridCells.Adaptive(108.dp),Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    items(count,key={it}){page->
                        val selected=page in draft
                        fun toggle(){if(!busy && authorized()){
                            if(selected)draft=draft-page else if(draft.size<count-1)draft=draft+page
                        }}
                        OutlinedCard(Modifier.fillMaxWidth().clickable(enabled=!busy && (selected || draft.size<count-1)){toggle()}){
                            Box(Modifier.fillMaxWidth().padding(4.dp)){
                                Box(Modifier.alpha(if(selected).35f else 1f)){PdfNativeThumbnail(pdf,page)}
                                Checkbox(checked=selected,onCheckedChange={toggle()},enabled=!busy && (selected || draft.size<count-1),
                                    modifier=Modifier.align(Alignment.TopEnd))
                            }
                            Text(if(selected)"${page+1} · скрыта" else "Страница ${page+1}",Modifier.padding(horizontal=6.dp,vertical=4.dp),style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },confirmButton={PrimaryAction(enabled=!busy && draft!=hidden && draft.size<count,onClick={
            busy=true;error=false
            scope.launch{try{onApply(draft)}catch(c:CancellationException){throw c}catch(_:Exception){error=true}finally{busy=false}}
        }){Text("Применить")}},dismissButton={SecondaryAction(enabled=!busy,onClick=onClose){Text("Отмена")}})
}
