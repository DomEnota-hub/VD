package com.domenota.arcanum

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*
import java.math.BigDecimal
import java.util.UUID
import kotlin.math.abs


internal class VideoAnnotationsState {
    var band by mutableStateOf(false);var list by mutableStateOf(false)
    var editor by mutableStateOf<VideoMarkerEntity?>(null)
    var fragment by mutableStateOf<VideoMarkerEntity?>(null)
    var mode by mutableStateOf("ONCE")
    var bins by mutableStateOf(emptyList<MarkerBin>())
    var focus by mutableStateOf<Long?>(null)
    var error by mutableStateOf<String?>(null)
    var epoch by mutableIntStateOf(0)
    var previousRepeat: Int?=null
    val blocking: Boolean get()=list || editor!=null
}

@OptIn(UnstableApi::class)
@Composable
internal fun rememberVideoAnnotations(catalog: CatalogDatabase,item: MediaEntity,player: ExoPlayer,
    authorized: ()->Boolean,initialMarker: VideoMarkerEntity?): VideoAnnotationsState {
    val state=remember(item.id,player) {VideoAnnotationsState()}
    var duration by remember {mutableLongStateOf(0)}
    DisposableEffect(player) {
        val listener=object: Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo,newPosition: Player.PositionInfo,reason: Int) {
                state.epoch++
                val fragment=state.fragment
                if(reason==Player.DISCONTINUITY_REASON_SEEK && fragment!=null &&
                    (newPosition.positionMs<fragment.startMs || newPosition.positionMs>(fragment.endMs ?: Long.MAX_VALUE)))state.fragment=null
            }
        }
        player.addListener(listener);onDispose {player.removeListener(listener)}
    }
    LaunchedEffect(player,state.fragment?.id) {
        if(state.fragment!=null) {
            if(state.previousRepeat==null)state.previousRepeat=player.repeatMode
            player.repeatMode=Player.REPEAT_MODE_OFF
        } else state.previousRepeat?.let {player.repeatMode=it;state.previousRepeat=null}
    }
    LaunchedEffect(player,initialMarker?.id) {
        if(initialMarker!=null && initialMarker.mediaId==item.id && authorized()) {player.seekTo(initialMarker.startMs);player.pause()}
    }
    LaunchedEffect(player) {
        var previous=player.currentPosition;var previousWall=SystemClock.elapsedRealtime()
        var previousEpoch=state.epoch;var wasPlaying=player.isPlaying
        var from: Long?=null;var to=0L;var lastWrite=previousWall
        while(authorized()) {
            delay(200)
            if(!authorized()){player.pause();break}
            duration=player.duration.coerceAtLeast(0)
            val now=player.currentPosition.coerceAtLeast(0).coerceAtMost(duration)
            val wall=SystemClock.elapsedRealtime();val delta=now-previous
            val expected=(wall-previousWall)*player.playbackParameters.speed
            val normal=wasPlaying && state.epoch==previousEpoch && state.fragment==null && duration>0 &&
                delta in 0..15000 && abs(delta-expected)<=maxOf(700f,expected*.5f) && item.trashedAt==null
            if(normal && delta>0) {if(from==null)from=previous;to=now}
            val ended=player.playbackState==Player.STATE_ENDED
            if(from!=null && (!normal || wall-lastWrite>=5000 || ended || !player.isPlaying)) {
                try {if(authorized())catalog.annotationDao().recordPlaybackRange(item.id,from!!,to,duration,System.currentTimeMillis(),true,authorized)}
                catch(c: CancellationException){throw c}catch(_: Exception){state.error="Не удалось сохранить прогресс"}
                from=null;lastWrite=wall
            }
            val fragment=state.fragment
            if(fragment?.endMs!=null && now>=fragment.endMs!!) {
                when(state.mode) {
                    "LOOP"->{player.seekTo(fragment.startMs);player.play()}
                    "CONTINUE"->state.fragment=null
                    else->{player.pause();player.seekTo(fragment.endMs!!);state.fragment=null}
                }
            }
            previous=now;previousWall=wall;previousEpoch=state.epoch;wasPlaying=player.isPlaying
        }
        player.pause()
    }
    LaunchedEffect(catalog,item.id,duration) {
        if(duration>0)try {catalog.annotationDao().markerBins(item.id,duration).collect {requireCatalogAccess(authorized);state.bins=it}}
        catch(c: CancellationException){throw c}catch(_: Exception){state.error="Не удалось загрузить шкалу меток"}
    }
    return state
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoMarkerToolbar(state: VideoAnnotationsState,catalog: CatalogDatabase,item: MediaEntity,
    player: ExoPlayer,authorized: ()->Boolean) {
    val scope=rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
        TextButton(onClick={state.band=!state.band}) {Text(if(state.band)"Скрыть метки" else "Шкала меток",color=Color.White)}
        TextButton(onClick={state.focus=null;state.list=true}) {Text("Все метки",color=Color.White)}
        if(item.trashedAt==null)TextButton(enabled=player.duration>0,onClick={
            if(!authorized())return@TextButton
            player.pause()
            scope.launch {try {
                val duration=player.duration.coerceAtLeast(0);val position=player.currentPosition.coerceIn(0,duration)
                catalog.mediaDao().saveVideoPosition(item.id,position,duration)
                requireCatalogAccess(authorized)
                state.editor=VideoMarkerEntity(UUID.randomUUID().toString(),item.id,"Метка ${timeLabel(position)}",position,createdAt=System.currentTimeMillis())
            }catch(c: CancellationException){throw c}catch(_: Exception){state.error="Не удалось подготовить метку"}}
        }) {Text("Добавить",color=Color.White)}
    }
    if(state.band && player.duration>0)Canvas(Modifier.fillMaxWidth().height(24.dp).pointerInput(state.bins,player.duration) {
        detectTapGestures {point->if(authorized()){state.focus=(point.x/size.width.coerceAtLeast(1)*player.duration).toLong().coerceIn(0,player.duration);state.list=true}}
    }) {
        state.bins.forEach {bin->
            val x=(bin.bin.coerceIn(0,1000)/1000f)*size.width
            drawCircle(if(bin.count>1)Color(0xFFFF435E) else Color.White,if(bin.count>1)4.dp.toPx() else 3.dp.toPx(),Offset(x,size.height/2))
        }
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoAnnotationDialogs(state: VideoAnnotationsState,catalog: CatalogDatabase,item: MediaEntity,
    player: ExoPlayer,authorized: ()->Boolean) {
    val scope=rememberCoroutineScope();val context=LocalContext.current
    val photos=remember {PrivatePhotos(context,authorized)}
    var offset by remember {mutableIntStateOf(0)};var rows by remember {mutableStateOf(emptyList<VideoMarkerEntity>())}
    var removal by remember {mutableStateOf<VideoMarkerEntity?>(null)}
    LaunchedEffect(state.list,state.focus,offset) {
        if(state.list)try {
            val focus=state.focus
            val flow=if(focus==null)catalog.annotationDao().markerPage(item.id,200,offset) else catalog.annotationDao().nearestMarkers(item.id,focus,200,offset)
            flow.collect {requireCatalogAccess(authorized);rows=it}
        }catch(c: CancellationException){throw c}catch(_: Exception){state.error="Не удалось загрузить метки"}
    }
    fun play(marker: VideoMarkerEntity,mode: String?,start: Boolean) {
        if(!authorized())return
        state.fragment=if(marker.endMs!=null && mode!=null)marker else null
        state.mode=mode ?: "ONCE";player.seekTo(marker.startMs)
        if(start)player.play()else player.pause()
        state.list=false
    }
    if(state.list)ModalBottomSheet(onDismissRequest={state.list=false},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(if(state.focus==null)"Метки видео" else "Метки рядом с ${timeLabel(state.focus!!)}",style=MaterialTheme.typography.titleLarge)
            if(state.focus!=null)TextButton(onClick={state.focus=null;offset=0}) {Text("Все метки")}
            if(rows.isEmpty())Text("Меток пока нет")
            LazyColumn(Modifier.heightIn(max=420.dp)) {items(rows,key={it.id}) {marker->
                Column(Modifier.fillMaxWidth().padding(vertical=6.dp)) {
                    Row(Modifier.clickable {play(marker,null,false)}) {
                        MarkerFrame(marker,item,photos)
                        Column(Modifier.weight(1f).padding(start=8.dp)) {
                            Text(marker.name);Text(timeLabel(marker.startMs)+(marker.endMs?.let {" — "+timeLabel(it)} ?: ""))
                            if(marker.description.isNotBlank())Text(marker.description,maxLines=2,style=MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row {
                        TextButton(onClick={play(marker,if(marker.endMs!=null)"ONCE" else null,true)}) {Text("Воспроизвести")}
                        if(marker.endMs!=null) {
                            TextButton(onClick={play(marker,"LOOP",true)}) {Text("Цикл")}
                            TextButton(onClick={play(marker,"CONTINUE",true)}) {Text("С продолжением")}
                        }
                    }
                    if(item.trashedAt==null)Row {
                        TextButton(onClick={player.pause();state.editor=marker}) {Text("Изменить")}
                        TextButton(onClick={scope.launch {try {catalog.annotationDao().saveMarker(marker.copy(favorite=!marker.favorite),authorized)}catch(c: CancellationException){throw c}catch(_: Exception){state.error="Не удалось сохранить"}}}) {Text(if(marker.favorite)"Убрать избранное" else "В избранное")}
                        TextButton(onClick={removal=marker}) {Text("Удалить")}
                    }
                    HorizontalDivider()
                }
            }}
            Row {TextButton(enabled=offset>0,onClick={offset-=200}) {Text("Предыдущие")};TextButton(enabled=rows.size==200,onClick={offset+=200}) {Text("Следующие")}}
        }
    }
    state.editor?.let {marker->VideoMarkerEditor(catalog,marker,player.duration,authorized) {state.editor=null}}
    removal?.let {marker->AlertDialog(onDismissRequest={removal=null},title={Text("Удалить метку?")},text={Text("Видео останется без изменений.")},
        confirmButton={TextButton(onClick={scope.launch {try {catalog.annotationDao().removeAnnotation("VIDEO",marker.id,item.id,authorized);removal=null}catch(c: CancellationException){throw c}catch(_: Exception){state.error="Не удалось удалить метку"}}}) {Text("Удалить")}},
        dismissButton={TextButton(onClick={removal=null}) {Text("Отмена")}})}
    state.error?.let {message->AlertDialog(onDismissRequest={state.error=null},title={Text("Видео")},text={Text(message)},confirmButton={TextButton(onClick={state.error=null}) {Text("Понятно")}})}
}

@Composable private fun MarkerFrame(marker: VideoMarkerEntity,item: MediaEntity,photos: PrivatePhotos) {
    var frame by remember(marker.id,marker.startMs) {mutableStateOf<android.graphics.Bitmap?>(null)}
    LaunchedEffect(marker.id,marker.startMs) {try {frame=photos.frame(item,marker.startMs)}catch(c: CancellationException){throw c}catch(_: Throwable){}}
    Box(Modifier.size(96.dp,64.dp),contentAlignment=Alignment.Center) {frame?.let {Image(it.asImageBitmap(),"Кадр метки",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)} ?: Text(timeLabel(marker.startMs))}
}

@Composable
internal fun VideoMarkerEditor(catalog: CatalogDatabase,marker: VideoMarkerEntity,duration: Long,
    authorized: ()->Boolean,onClose: ()->Unit) {
    var name by remember(marker.id) {mutableStateOf(marker.name)}
    var start by remember(marker.id) {mutableStateOf(secondsLabel(marker.startMs))}
    var end by remember(marker.id) {mutableStateOf(marker.endMs?.let(::secondsLabel).orEmpty())}
    var description by remember(marker.id) {mutableStateOf(marker.description)}
    var tags by remember(marker.id) {mutableStateOf("")};var oldTags by remember {mutableStateOf(emptySet<String>())}
    var people by remember {mutableStateOf(emptySet<String>())};var oldPeople by remember {mutableStateOf(emptySet<String>())}
    var ready by remember {mutableStateOf(false)};var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf(false)};val scope=rememberCoroutineScope()
    var dirty by remember(marker.id) {mutableStateOf(false)}
    var discard by remember(marker.id) {mutableStateOf(false)}
    fun close() {if(!busy){if(dirty)discard=true else onClose()}}
    LaunchedEffect(marker.id) {
        try {requireCatalogAccess(authorized);oldTags=catalog.annotationDao().markerTagIds(marker.id).toSet()
        tags=oldTags.mapNotNull {catalog.relationsDao().tag(it)?.name}.joinToString("\n")
        people=catalog.annotationDao().markerPersonIds(marker.id).toSet();oldPeople=people;ready=true
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}
    }
    val from=parseSeconds(start);val to=if(end.isBlank())null else parseSeconds(end)
    val valid=from!=null && from in 0..duration && (end.isBlank() || to!=null && to>from && to<=duration)
    AlertDialog(onDismissRequest=::close,title={Text("Метка видео")},text={
        Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(name,{name=it.take(250);dirty=true},label={Text("Название")},singleLine=true,enabled=!busy)
            OutlinedTextField(start,{start=it.take(24);dirty=true},label={Text("Начало, секунды · до 3 знаков после запятой")},singleLine=true,enabled=!busy)
            OutlinedTextField(end,{end=it.take(24);dirty=true},label={Text("Конец, секунды · пусто для момента")},singleLine=true,enabled=!busy)
            OutlinedTextField(description,{description=it.take(8000);dirty=true},label={Text("Описание метки")},minLines=2,maxLines=4,enabled=!busy)
            OutlinedTextField(tags,{tags=it.take(12100);dirty=true},label={Text("Теги, каждый с новой строки")},minLines=2,maxLines=4,enabled=ready && !busy)
            MaterialLinkChoices(catalog,"PERSON",people,authorized,!busy) {people=it;dirty=true}
            if(!valid)Text("Проверьте границы: конец фрагмента должен быть позже начала и не выходить за длительность.",color=MaterialTheme.colorScheme.error)
            if(error)Text("Не удалось сохранить метку",color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={TextButton(enabled=ready && !busy && valid && name.isNotBlank(),onClick={
        busy=true;scope.launch {try {catalog.withTransaction {
            requireCatalogAccess(authorized)
            catalog.annotationDao().saveMarker(marker.copy(name=name,startMs=from!!,endMs=to,description=description),authorized)
            val chosen=catalog.organizationDao().resolveTags(tags.lineSequence().map(::catalogName).filter {it.isNotEmpty()}.toList(),authorized)
            chosen.forEach {catalog.annotationDao().addMarkerTag(MarkerTagEntity(marker.id,it))}
            (oldTags-chosen).forEach {catalog.annotationDao().removeMarkerTag(marker.id,it)}
            (people-oldPeople).forEach {catalog.annotationDao().addMarkerPerson(MarkerPersonEntity(marker.id,it))}
            (oldPeople-people).forEach {catalog.annotationDao().removeMarkerPerson(marker.id,it)}
            requireCatalogAccess(authorized)
        };onClose()}catch(c: CancellationException){throw c}catch(_: Exception){error=true}finally{busy=false}}
    }) {Text("Сохранить")}},dismissButton={TextButton(enabled=!busy,onClick=::close) {Text("Отмена")}})
    if(discard)DiscardAnnotationDialog(onDiscard=onClose,onContinue={discard=false})
}
internal fun secondsLabel(ms: Long)=BigDecimal.valueOf(ms,3).stripTrailingZeros().toPlainString()
internal fun parseSeconds(text: String): Long?=runCatching {text.trim().replace(',','.').toBigDecimal().multiply(BigDecimal(1000)).longValueExact()}.getOrNull()
internal fun timeLabel(ms: Long): String {
    val seconds=ms.coerceAtLeast(0)/1000;val hours=seconds/3600
    return (if(hours>0)"$hours:" else "")+(seconds/60%60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
}
