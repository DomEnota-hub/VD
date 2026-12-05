package com.domenota.arcanum

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import com.domenota.arcanum.model.TrashRetention
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun retentionPrefs(context: Context)=context.getSharedPreferences("trash_options",Context.MODE_PRIVATE)
internal fun readTrashRetention(context: Context): TrashRetention =
    runCatching {TrashRetention.valueOf(retentionPrefs(context).getString("retention",TrashRetention.DEFAULT.name)!!)}
        .getOrDefault(TrashRetention.DEFAULT)

private fun retentionLabel(value: TrashRetention): String=when(value) {
    TrashRetention.DAYS_7->"7 дней"
    TrashRetention.DAYS_14->"14 дней"
    TrashRetention.DAYS_30->"30 дней"
    TrashRetention.DAYS_60->"60 дней"
    TrashRetention.DAYS_90->"90 дней"
    TrashRetention.MANUAL->"Вручную"
}

internal fun trashDeadlineLabel(retention: TrashRetention,stamp: Long,now: Long): String? {
    if(stamp<0 || now<0)return null
    val left=retention.remainingMillis(stamp,now) ?: return null
    if(left==0L)return "Срок хранения истёк"
    if(left>3*TrashRetention.DAY_MS)return null
    val days=(left+TrashRetention.DAY_MS-1)/TrashRetention.DAY_MS
    return "До окончания срока: $days дн."
}

@Composable
internal fun TrashOptions(catalog: CatalogDatabase,authorized: ()->Boolean) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var current by remember {mutableStateOf(readTrashRetention(context))}
    var pending by remember {mutableStateOf<TrashRetention?>(null)}
    var preview by remember {mutableStateOf<TrashTotals?>(null)}
    var error by remember {mutableStateOf(false)}
    fun save(value: TrashRetention) {
        if(!authorized())return
        if(retentionPrefs(context).edit().putString("retention",value.name).commit()) {
            current=value;pending=null;preview=null;error=false
        }else error=true
    }
    val totals by remember(catalog){catalog.trashDao().observeTotals()}.collectAsState(TrashTotals(0,0))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.DeleteOutline,null,Modifier.size(32.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Formatter.formatFileSize(context,totals.bytes),style=MaterialTheme.typography.headlineMedium)
                Text("${totals.count} материалов",color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingsChoiceRow("Срок хранения",current.name,TrashRetention.entries.map{it.name to retentionLabel(it)},authorized()) {key->
            val value=TrashRetention.valueOf(key)
            if(authorized() && current!=value) {
                val shorter=(value.days ?: Int.MAX_VALUE)<(current.days ?: Int.MAX_VALUE)
                if(shorter) {
                    pending=value;preview=null;error=false
                    scope.launch {
                        try {
                            val result=catalog.trashDao().expiredTotals(value.expiredThrough(System.currentTimeMillis()))
                            if(authorized() && pending==value)preview=result
                        }catch(c:CancellationException){throw c}
                        catch(_:Exception){error=true}
                    }
                }else save(value)
            }
        }
        if(error)Text("Не удалось сохранить настройку",color=MaterialTheme.colorScheme.error)
    }
    pending?.let {value->
        AlertDialog(onDismissRequest={pending=null},title={Text("Сократить срок хранения?")},
            text={Column {
                Text("Новый срок: ${retentionLabel(value)}.")
                preview?.let {Text("Уже просрочено: ${it.count} · ${Formatter.formatFileSize(context,it.bytes)}")}
                    ?: Text(if(error)"Не удалось рассчитать размер." else "Подсчёт материалов…")
                Text("Смена настройки ничего не удаляет.")
            }},
            confirmButton={PrimaryAction(enabled=preview!=null,onClick={save(value)}) {Text("Сохранить")}},
            dismissButton={SecondaryAction(onClick={pending=null}) {Text("Отмена")}})
    }
}

@Composable
internal fun TrashExpiryPanel(catalog: CatalogDatabase,authorized: ()->Boolean,retention: TrashRetention) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val totals by remember(catalog) {catalog.trashDao().observeTotals()}.collectAsState(TrashTotals(0,0))
    var expired by remember {mutableStateOf(TrashTotals(0,0))}
    var cutoff by remember {mutableStateOf<Long?>(null)}
    var confirmation by remember {mutableStateOf<Long?>(null)}
    var confirmedTotals by remember {mutableStateOf<TrashTotals?>(null)}
    var busy by remember {mutableStateOf(false)}
    var message by remember {mutableStateOf<String?>(null)}
    LaunchedEffect(catalog,retention,totals) {
        while(authorized()) {
            try {
                val through=retention.expiredThrough(System.currentTimeMillis())
                val result=catalog.trashDao().expiredTotals(through)
                requireCatalogAccess(authorized);expired=result;cutoff=through
            }catch(c: CancellationException){throw c}
            catch(_: Exception){message="Не удалось проверить сроки хранения."}
            delay(30000)
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.DeleteOutline,null,Modifier.size(28.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(Formatter.formatFileSize(context,totals.bytes),style=MaterialTheme.typography.headlineSmall)
                Text("${totals.count} материалов",style=MaterialTheme.typography.bodySmall)
            }
            Text(retentionLabel(retention),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val through=cutoff
    if(expired.count>0 && through!=null) {
        Text("Срок истёк: ${expired.count} · ${Formatter.formatFileSize(context,expired.bytes)}",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        if(TransferAcceptance.PERMANENT_TRASH_PURGE)TextButton(enabled=!busy && authorized(),onClick={
            confirmedTotals=expired;confirmation=through
        }) {Text("Очистить просроченные")}
    }
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    message?.let {Text(it,style=MaterialTheme.typography.bodySmall)}
    confirmation?.let {stamp->
        AlertDialog(onDismissRequest={if(!busy)confirmation=null},title={Text("Удалить просроченные материалы?")},
            text={Text("Без восстановления: ${confirmedTotals?.count ?: 0} · ${Formatter.formatFileSize(context,confirmedTotals?.bytes ?: 0L)}. Остальные файлы не затрагиваются.")},
            confirmButton={TextButton(enabled=!busy && authorized(),onClick={
                confirmation=null;busy=true
                scope.launch {
                    try {
                        val currentCutoff=readTrashRetention(context).expiredThrough(System.currentTimeMillis())
                        check(currentCutoff!=null && currentCutoff>=stamp)
                        val result=PrivateRemovalCoordinator(context,catalog,authorized).purgeExpired(stamp)
                        message="Удалено: ${result.first}, не завершено: ${result.second}"
                    }catch(c: CancellationException){throw c}
                    catch(_: Exception){message="Очистка не завершена. Проверьте оставшиеся материалы."}
                    finally{busy=false}
                }
            }) {Text("Удалить",color=MaterialTheme.colorScheme.error)}},
            dismissButton={TextButton(enabled=!busy,onClick={confirmation=null}) {Text("Отмена")}})
    }
}
