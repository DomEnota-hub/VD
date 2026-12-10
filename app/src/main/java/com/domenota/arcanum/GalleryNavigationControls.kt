package com.domenota.arcanum

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal fun galleryRank(fraction:Float,count:Int):Int=if(count<=1)0 else (fraction.coerceIn(0f,1f)*(count-1)).roundToInt()
/** Continuous progress from absolute Paging indices; no I/O, even during a fling. */
internal fun galleryScrollProgress(total:Int,first:Int,offset:Int,rowHeight:Int,columns:Int,
    canForward:Boolean,canBackward:Boolean):Float{
    if(total<=1 || !canBackward)return 0f
    if(!canForward)return 1f
    val within=if(rowHeight>0)offset.toFloat().div(rowHeight).coerceIn(0f,1f) else 0f
    return ((first.coerceIn(0,total-1)+within*columns.coerceAtLeast(1))/(total-1)).coerceIn(0f,1f)
}
internal fun galleryDay(ms:Long):LocalDate=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
internal fun galleryDateText(ms:Long):String=galleryDay(ms).format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale("ru")))
internal fun galleryDayBounds(day:LocalDate):Pair<Long,Long> {
    val zone=ZoneId.systemDefault()
    return day.atStartOfDay(zone).toInstant().toEpochMilli() to day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun GalleryCalendar(first:LocalDate,last:LocalDate,onClose:()->Unit,onPick:(LocalDate)->Unit) {
    val state=rememberDatePickerState(initialSelectedDateMillis=last.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange=first.year..last.year,selectableDates=object:SelectableDates {
            override fun isSelectableDate(utcTimeMillis:Long):Boolean {
                val day=Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                return day>=first && day<=last
            }
        })
    DatePickerDialog(onDismissRequest=onClose,confirmButton={PrimaryAction(onClick={
        state.selectedDateMillis?.let{onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())}
    },enabled=state.selectedDateMillis!=null){Text("Перейти")}},dismissButton={SecondaryAction(onClick=onClose){Text("Отмена")}}) {
        DatePicker(state, title={Text("Перейти к дате",Modifier.padding(16.dp))},showModeToggle=true)
    }
}
/** Absolute-index libraries follow the finger live; cursor-based import galleries retain release-only jumps. */
@Composable internal fun GalleryFastScrollLane(total:Int,rank:Int,scrolling:Boolean,enabled:Boolean,
    modifier:Modifier=Modifier,labelFor:suspend (Int)->String?,onCommit:(Int)->Unit,
    liveProgress:Float?=null,pendingRank:Int?=null,onDragRank:((Int)->Unit)?=null) {
    if(total<=1 || !enabled)return
    var dragging by remember {mutableStateOf(false)}
    var target by remember {mutableIntStateOf(0)}
    var label by remember {mutableStateOf<String?>(null)}
    var visible by remember {mutableStateOf(false)}
    val latestCommit by rememberUpdatedState(onCommit)
    val latestDrag by rememberUpdatedState(onDragRank)
    val latestLabel by rememberUpdatedState(labelFor)
    LaunchedEffect(scrolling,dragging,pendingRank){if(scrolling || dragging || pendingRank!=null)visible=true else {delay(900);visible=false}}
    LaunchedEffect(dragging,target){if(dragging){delay(100);label=try{latestLabel(target)}catch(c:kotlinx.coroutines.CancellationException){throw c}catch(_:Exception){null}}else label=null}
    BoxWithConstraints(modifier.width(18.dp).fillMaxHeight().semantics {
        contentDescription="Быстрая прокрутка"
        progressBarRangeInfo=ProgressBarRangeInfo((if(dragging)target else pendingRank ?: rank).coerceIn(0,total-1).toFloat(),0f..(total-1).toFloat())
        setProgress { latestCommit(it.roundToInt().coerceIn(0,total-1));true }
    }.pointerInput(total,enabled){
        awaitEachGesture {
            val down=awaitFirstDown();down.consume();dragging=true
            var delivered:Int?=null
            fun update(y:Float){
                target=galleryRank(y/size.height.coerceAtLeast(1),total)
                if(delivered!=target){delivered=target;latestDrag?.invoke(target)}
            }
            update(down.position.y)
            var released=false
            try {
                while(true) {
                    val event=awaitPointerEvent()
                    val change=event.changes.firstOrNull{it.id==down.id} ?: break
                    if(event.changes.any{it.id!=down.id && it.pressed})break
                    update(change.position.y);change.consume()
                    if(!change.pressed){released=true;break}
                }
                if(released)latestCommit(target)
            }finally{dragging=false}
        }
    },contentAlignment=Alignment.TopCenter) {
        val fraction=when{
            dragging->target.coerceIn(0,total-1).toFloat()/(total-1)
            pendingRank!=null->pendingRank.coerceIn(0,total-1).toFloat()/(total-1)
            else->liveProgress?.coerceIn(0f,1f) ?: rank.coerceIn(0,total-1).toFloat()/(total-1)
        }
        if(visible || dragging) {
            val thumb=40.dp.coerceAtMost(maxHeight)
            val travel=(maxHeight-thumb).coerceAtLeast(0.dp)
            Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary.copy(alpha=.18f),RoundedCornerShape(3.dp)))
            Box(Modifier.offset(y=travel*fraction).width(8.dp).height(thumb).background(MaterialTheme.colorScheme.primary,RoundedCornerShape(5.dp)))
            if(dragging && label!=null)Box(Modifier.align(Alignment.TopEnd).offset(x=(-26).dp,y=travel*fraction).wrapContentWidth(Alignment.End,unbounded=true).background(MaterialTheme.colorScheme.surfaceVariant,RoundedCornerShape(8.dp)).padding(8.dp)){Text(label.orEmpty(),color=MaterialTheme.colorScheme.primary,maxLines=1,style=MaterialTheme.typography.labelMedium)}
        }
    }
}
