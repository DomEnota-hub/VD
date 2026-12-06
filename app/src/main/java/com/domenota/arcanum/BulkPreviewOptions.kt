package com.domenota.arcanum

import android.content.Context
import android.os.PowerManager
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

internal data class BulkPreviewProgress(val total:Int=0,val ready:Int=0,val errors:Int=0)
private suspend fun scanPreviews(catalog:CatalogDatabase,authorized:()->Boolean,visit:suspend (MediaEntity)->Unit){
    var after:String?=null
    while(true){
        requireCatalogAccess(authorized)
        val rows=catalog.mediaDao().previewCandidates(after)
        if(rows.isEmpty())return
        for(row in rows){currentCoroutineContext().ensureActive();requireCatalogAccess(authorized);visit(row)}
        after=rows.last().id
    }
}

@Composable
internal fun BulkPreviewOptions(catalog:CatalogDatabase,authorized:()->Boolean,enabled:Boolean){
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val latestGate by rememberUpdatedState(authorized)
    val latestEnabled by rememberUpdatedState(enabled)
    val scope=rememberCoroutineScope()
    var progress by remember{mutableStateOf<BulkPreviewProgress?>(null)}
    var bytes by remember{mutableStateOf(0L)}
    var status by remember{mutableStateOf<String?>(null)}
    var confirm by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<Job?>(null)}
    val running=job?.isActive==true
    fun access()=latestGate() && latestEnabled && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    fun powerLimited():Boolean {
        val power=context.getSystemService(PowerManager::class.java)
        return power?.isPowerSaveMode==true || (android.os.Build.VERSION.SDK_INT>=29 && (power?.currentThermalStatus ?: 0)>=PowerManager.THERMAL_STATUS_SEVERE)
    }
    suspend fun refresh(){
        var total=0;var ready=0
        scanPreviews(catalog,{latestGate()}){row->total++;if(VideoPreviewStore.prepared(context,row){latestGate()})ready++}
        progress=BulkPreviewProgress(total,ready)
        bytes=VideoPreviewStore.preparedBytes(context){latestGate()}
    }
    LaunchedEffect(catalog){try{refresh()}catch(c:CancellationException){throw c}catch(_:Exception){status="Не удалось проверить видеопревью"}}
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE)job?.cancel()}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer);job?.cancel()}
    }
    LaunchedEffect(enabled){if(!enabled)job?.cancel()}
    fun start(){
        if(!access() || job?.isActive==true)return
        job=scope.launch {
            status=null
            try {
                refresh()
                val initial=progress ?: return@launch
                var ready=initial.ready;var errors=0
                scanPreviews(catalog,::access){row->
                    if(VideoPreviewStore.prepared(context,row,::access))return@scanPreviews
                    if(powerLimited()){
                        status="Подготовка приостановлена: энергосбережение или нагрев"
                        throw CancellationException("PREVIEW_POWER")
                    }
                    try {
                        VideoPreviewStore.prepare(context,catalog,row,{access() && !powerLimited()},persistent=true)
                        ready++
                    }catch(e:TimeoutCancellationException){errors++}
                    catch(e:CancellationException){throw e}
                    catch(e:VideoPreviewPreparationFailure){
                        if(e.stage in setOf(VideoPreviewStage.SPACE,VideoPreviewStage.POWER,VideoPreviewStage.TRANSFER)){
                            status=when(e.stage){VideoPreviewStage.SPACE->"Недостаточно свободного места";VideoPreviewStage.POWER->"Включено энергосбережение";else->"Выполняется перенос файлов"}
                            throw CancellationException("PREVIEW_PAUSED")
                        }
                        errors++
                    }catch(_:Exception){errors++}
                    progress=BulkPreviewProgress(initial.total,ready.coerceAtMost(initial.total),errors)
                }
                refresh()
                progress=progress?.copy(errors=errors)
                status=if(errors==0 && progress?.let{it.ready==it.total}==true)"Подготовка завершена" else if(errors>0)"Не удалось подготовить: $errors" else "Есть неподготовленные видео"
            }catch(e:CancellationException){if(status==null)status=if(powerLimited())"Подготовка приостановлена: энергосбережение или нагрев" else "Подготовка остановлена";throw e}
            catch(_:Exception){status="Не удалось завершить подготовку"}
            finally{job=null}
        }
    }
    Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface,
        border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Outlined.VideoLibrary,null,tint=MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)){
                    Text("Видеопревью",style=MaterialTheme.typography.titleSmall)
                    Text(progress?.let{"Подготовлено ${it.ready} из ${it.total}"} ?: "Проверка…",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            progress?.let{p->if(p.total>0)LinearProgressIndicator(progress={p.ready.toFloat()/p.total},modifier=Modifier.fillMaxWidth())}
            if(bytes>0)Text("Занято: "+Formatter.formatFileSize(context,bytes),style=MaterialTheme.typography.bodySmall)
            status?.let{Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            if(running)OutlinedButton(onClick={job?.cancel()},modifier=Modifier.fillMaxWidth()){Text("Остановить")}
            else OutlinedButton(onClick={confirm=true},enabled=enabled && authorized() && progress?.let{it.ready<it.total}==true,
                modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,MaterialTheme.colorScheme.primary.copy(alpha=.65f)),shape=RoundedCornerShape(12.dp)){
                Text(if(progress?.ready==0)"Подготовить все видеопревью" else "Продолжить подготовку")
            }
        }
    }
    if(confirm)ArcanumAlertDialog(onDismissRequest={confirm=false},title={Text("Подготовить видеопревью?")},
        text={Text("Фрагменты будут сохранены в приватном хранилище. Дополнительное место: не более "+Formatter.formatFileSize(context,MAX_PREVIEW_BYTES*((progress?.total ?: 0)-(progress?.ready ?: 0)).coerceAtLeast(0))+". Можно остановить и продолжить позже.")},
        confirmButton={PrimaryAction(onClick={confirm=false;start()}){Text("Подготовить")}},dismissButton={SecondaryAction(onClick={confirm=false}){Text("Отмена")}})
}
