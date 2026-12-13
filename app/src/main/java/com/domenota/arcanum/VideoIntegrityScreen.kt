package com.domenota.arcanum

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.MediaEntity
import kotlinx.coroutines.*

private enum class IntegrityFilter(val label:String){
    ALL("Все"),DAMAGED("Нарушена целостность"),REVIEW("Подозрительные"),OK("Без ошибок"),UNCHECKED("Не проверены")
}
private fun IntegrityCode.label()=when(this){
    IntegrityCode.OK->"Ошибок не обнаружено"
    IntegrityCode.MISSING->"Файл отсутствует"
    IntegrityCode.EMPTY->"Пустой файл"
    IntegrityCode.SIZE_MISMATCH->"Размер отличается от исходного"
    IntegrityCode.HASH_MISMATCH->"Контрольная сумма не совпадает"
    IntegrityCode.NO_HASH->"Нет исходной контрольной суммы"
    IntegrityCode.NO_VIDEO->"Видеодорожка не распознана"
    IntegrityCode.NO_SAMPLES->"Нет доступных кадров или пакетов"
    IntegrityCode.ENCRYPTED->"Зашифрованная дорожка"
    IntegrityCode.CONTAINER->"Ошибка чтения структуры"
    IntegrityCode.DECODER->"Декодер сообщил об ошибке"
    IntegrityCode.NO_OUTPUT->"Нет декодированных кадров или звука"
    IntegrityCode.EARLY_END->"Возможный преждевременный обрыв"
    IntegrityCode.STALLED->"Декодирование остановилось"
    IntegrityCode.CHANGED->"Файл изменился во время проверки"
    IntegrityCode.UNREADABLE->"Не удалось прочитать файл"
}
private fun IntegrityLevel.label()=if(this==IntegrityLevel.DEEP)"Глубокая" else "Быстрая"
private fun integrityTime(ms:Long):String{
    val seconds=ms.coerceAtLeast(0)/1000
    return if(seconds>=3600)"%d:%02d:%02d".format(seconds/3600,seconds/60%60,seconds%60)
    else "%02d:%02d".format(seconds/60,seconds%60)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoIntegrityScreen(catalog:CatalogDatabase,authorized:()->Boolean,modifier:Modifier=Modifier,
    onClose:()->Unit){
    if(!authorized())return
    val context=LocalContext.current
    val app=context.applicationContext as ArcanumApplication
    val runtime=app.integrityRuntime
    val state by runtime.state.collectAsState()
    val store=remember(app){IntegrityStore(app)}
    val scope=rememberCoroutineScope()
    val photos=remember(catalog){PrivatePhotos(context,authorized)}
    var rows by remember(catalog){mutableStateOf(emptyList<MediaEntity>())}
    var results by remember(catalog){mutableStateOf(emptyMap<String,IntegrityResult>())}
    var savedPlan by remember(catalog){mutableStateOf<IntegrityPlan?>(null)}
    var selected by remember{mutableStateOf<Set<String>?>(null)}
    var filter by remember{mutableStateOf(IntegrityFilter.ALL)}
    var term by remember{mutableStateOf("")}
    var level by remember{mutableStateOf(IntegrityLevel.DEEP)}
    var force by remember{mutableStateOf(false)}
    var ready by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    var clearing by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    var viewer by remember{mutableStateOf<MediaEntity?>(null)}
    val busy=state.running || state.starting || clearing
    LaunchedEffect(catalog,refresh){
        ready=false
        try{
            if(!authorized())return@LaunchedEffect
            val loaded=catalog.mediaDao().integrityCandidates()
            val (plan,found)=withContext(Dispatchers.IO){
                val scanner=VideoIntegrityScanner(app)
                val byId=loaded.associateBy{it.id}
                store.plan() to store.results(loaded).filter{(id,r)->
                    byId[id]?.let{scanner.stamp(it)==r.stamp}==true
                }
            }
            if(authorized()){rows=loaded;results=found;savedPlan=plan;ready=true;error=null}
        }catch(c:CancellationException){throw c}catch(_:Exception){error="Не удалось загрузить список видео или очередь"}
    }
    LaunchedEffect(rows,ready,state.revision){
        if(!ready)return@LaunchedEffect
        val current=rows
        val previous=results
        try{
            val (plan,found)=withContext(Dispatchers.IO){
                val scanner=VideoIntegrityScanner(app)
                val byId=current.associateBy{it.id}
                store.plan() to store.results(current).filter{(id,r)->
                    previous[id]==r || byId[id]?.let{scanner.stamp(it)==r.stamp}==true
                }
            }
            if(authorized()){savedPlan=plan;results=found}
        }catch(c:CancellationException){throw c}catch(_:Exception){error="Не удалось прочитать сохранённую очередь";ready=false}
    }
    LaunchedEffect(state.starting){if(state.starting){delay(61_000);runtime.expirePending()}}
    BackHandler(viewer==null,onBack=onClose)
    val ids=rows.map{it.id}.toSet()
    val chosen=selected?.intersect(ids) ?: ids
    val visible=rows.filter{row->
        val r=results[row.id]
        (term.isBlank() || row.title.contains(term,true) || row.originalName.contains(term,true)) && when(filter){
            IntegrityFilter.ALL->true
            IntegrityFilter.OK->r?.status==IntegrityStatus.OK
            IntegrityFilter.DAMAGED->r?.status==IntegrityStatus.DAMAGED
            IntegrityFilter.REVIEW->r?.status==IntegrityStatus.REVIEW
            IntegrityFilter.UNCHECKED->r==null
        }
    }
    fun start(plan:IntegrityPlan,resume:Boolean){
        if(!authorized() || busy)return
        val token=runtime.issue(plan,resume,authorized) ?: return
        try{
            ContextCompat.startForegroundService(context,Intent(context,IntegrityService::class.java)
                .setAction(IntegrityService.ACTION_RUN).putExtra(IntegrityService.EXTRA_TOKEN,token))
        }catch(_:Exception){runtime.startFailed(token)}
    }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick=onClose){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
            Text("Целостность видео",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
            IconButton(enabled=!busy,onClick={refresh++}){Icon(Icons.Outlined.Refresh,"Обновить")}
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp),
            contentPadding=PaddingValues(bottom=12.dp)){
            item(key="summary"){
                Card{
                    Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        val ok=results.values.count{it.status==IntegrityStatus.OK}
                        val damaged=results.values.count{it.status==IntegrityStatus.DAMAGED}
                        val review=results.values.count{it.status==IntegrityStatus.REVIEW}
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Icon(Icons.Outlined.VerifiedUser,null,tint=MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text("Проверено "+results.size+" из "+rows.size,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                        }
                        LinearProgressIndicator(progress={if(rows.isEmpty())0f else results.size.toFloat()/rows.size},
                            modifier=Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                            IntegrityCount("Без ошибок",ok,Modifier.weight(1f))
                            IntegrityCount("Нарушена",damaged,Modifier.weight(1f),true)
                            IntegrityCount("Подозрение",review,Modifier.weight(1f))
                        }
                        if(state.running || state.starting || savedPlan!=null){
                            val total=if(busy)state.total else savedPlan?.total ?: 0
                            val done=if(busy)state.completed else savedPlan?.completed ?: 0
                            Text("Очередь · "+done+" / "+total,style=MaterialTheme.typography.titleSmall)
                            LinearProgressIndicator(progress={if(total<=0)0f else
                                ((done+state.percent/100f)/total).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                            if(state.running)Text("Текущий файл: "+state.percent+"%",style=MaterialTheme.typography.bodySmall)
                        }
                        state.message?.let{Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                        if(state.running || state.starting){
                            OutlinedButton(onClick={runtime.pause()},modifier=Modifier.fillMaxWidth()){
                                Icon(Icons.Outlined.Pause,null);Spacer(Modifier.width(8.dp));Text("Пауза")
                            }
                        }else if(savedPlan!=null){
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                Button(onClick={savedPlan?.let{start(it,true)}},enabled=ready && !clearing,modifier=Modifier.weight(1f)){
                                    Icon(Icons.Outlined.PlayArrow,null);Spacer(Modifier.width(6.dp));Text("Продолжить")
                                }
                                OutlinedButton(onClick={
                                    if(!authorized() || runtime.busy())return@OutlinedButton
                                    clearing=true
                                    scope.launch{try{withContext(Dispatchers.IO){store.clear()};savedPlan=null}
                                        catch(c:CancellationException){throw c}catch(_:Exception){error="Не удалось отменить очередь"}finally{clearing=false}}
                                },enabled=!clearing){Text("Отменить")}
                            }
                        }else{
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                IntegrityLevel.entries.forEach{option->
                                    FilterChip(selected=level==option,onClick={level=option},label={Text(option.label())},enabled=!busy)
                                }
                            }
                            Text(if(level==IntegrityLevel.DEEP)"Все видео- и аудиодорожки декодируются без вывода кадров."
                                else "Контрольная сумма, структура и несколько участков каждой дорожки.",
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Checkbox(checked=force,onCheckedChange={force=it},enabled=!busy)
                                Text("Перепроверить уже проверенные",style=MaterialTheme.typography.bodySmall)
                            }
                            Text("Проверка продолжится в фоне и при блокировке. Оригиналы не изменяются.",
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick={start(IntegrityPlan.create(level,rows.filter{it.id in chosen}.map{it.id},force),false)},
                                enabled=ready && chosen.isNotEmpty() && !busy,modifier=Modifier.fillMaxWidth().testTag("integrity_start")){
                                Icon(Icons.Outlined.PlayArrow,null);Spacer(Modifier.width(8.dp));Text("Проверить · "+chosen.size)
                            }
                        }
                    }
                }
            }
            error?.let{message->item(key="error"){ErrorNotice(message)}}
            if(!ready)item(key="loading"){LinearProgressIndicator(Modifier.fillMaxWidth())}
            item(key="filters"){
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                    OutlinedTextField(term,{term=it.take(200)},singleLine=true,modifier=Modifier.fillMaxWidth(),
                        leadingIcon={Icon(Icons.Outlined.Search,null)},placeholder={Text("Поиск видео")})
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        IntegrityFilter.entries.forEach{option->
                            FilterChip(selected=filter==option,onClick={filter=option},label={Text(option.label)})
                        }
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Выбрано "+chosen.size,Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                        TextButton(enabled=!busy,onClick={selected=visible.map{it.id}.toSet()}){Text("Видимые")}
                        TextButton(enabled=!busy,onClick={selected=emptySet()}){Text("Снять")}
                    }
                }
            }
            items(visible,key={it.id}){row->
                val result=results[row.id]
                Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                    Row(Modifier.fillMaxWidth().padding(vertical=4.dp,horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
                        Checkbox(checked=row.id in chosen,enabled=!busy,onCheckedChange={check->
                            selected=if(check)chosen+row.id else chosen-row.id
                        })
                        Column(Modifier.weight(1f)){
                            Text(row.title,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium)
                            val text=if(result==null)"Не проверено" else result.code.label()+
                                (result.positionMs?.let{" · "+integrityTime(it)} ?: "")+" · "+result.level.label()
                            Text(text,maxLines=3,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,
                                color=if(result?.status==IntegrityStatus.DAMAGED)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if(result?.status!=IntegrityStatus.OK && result!=null){
                            IconButton(onClick={
                                if(authorized()){
                                    runtime.pause("Пауза: просмотр видео")
                                    scope.launch{
                                        val current=catalog.mediaDao().integrityCandidate(row.id)
                                        if(authorized() && current!=null){
                                            val position=(result.positionMs ?: 0L).coerceAtLeast(0L)
                                            viewer=current.copy(positionMs=current.durationMs?.let{position.coerceAtMost(it)} ?: position)
                                        }
                                    }
                                }
                            }){Icon(Icons.Outlined.PlayCircleOutline,"Открыть проблемный участок")}
                        }else Icon(if(result==null)Icons.Outlined.Schedule else Icons.Outlined.CheckCircle,null,
                            tint=if(result==null)MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            modifier=Modifier.padding(12.dp))
                    }
                }
            }
            if(ready && visible.isEmpty())item(key="empty"){Text("Нет видео в этом разделе",style=MaterialTheme.typography.bodyMedium)}
        }
    }
    viewer?.takeIf{authorized()}?.let{item->
        RootViewerPortal{
            key(item.id){
                ArcanumMediaViewer(item,listOf(item),photos,catalog,authorized,
                    onBack={viewer=null},onShare=null,onFavorite=null,onTrash=null,onMetadata=null,
                    onSelect={},onPosition={_,_->},playOnOpen=false)
            }
        }
    }
}

@Composable
private fun IntegrityCount(label:String,count:Int,modifier:Modifier=Modifier,error:Boolean=false){
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally){
        Text(count.toString(),style=MaterialTheme.typography.titleLarge,
            color=if(error && count>0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        Text(label,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
