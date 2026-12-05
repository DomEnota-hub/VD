package com.domenota.arcanum

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal fun transferPrefs(context: Context)=context.getSharedPreferences("transfer_options",Context.MODE_PRIVATE)
internal fun photoPrefs(context: Context)=context.getSharedPreferences("photo_options",Context.MODE_PRIVATE)

@Composable
internal fun SettingsChoiceRow(title: String,value: String,values: List<Pair<String,String>>,
    enabled: Boolean=true,onChange: (String)->Unit) {
    var open by remember { mutableStateOf(false) }
    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface,
        modifier=Modifier.fillMaxWidth()) {
        Box {
            Row(Modifier.fillMaxWidth().clickable(enabled=enabled){open=true}.padding(14.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(title,style=MaterialTheme.typography.bodyMedium)
                    Text(values.firstOrNull{it.first==value}?.second ?: value,
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Outlined.ExpandMore,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded=open,onDismissRequest={open=false}) {
                values.forEach {(id,label)->
                    DropdownMenuItem(text={Text(label)},onClick={open=false;if(enabled)onChange(id)},
                        trailingIcon={if(value==id)Icon(Icons.Outlined.Check,null,tint=MaterialTheme.colorScheme.primary)})
                }
            }
        }
    }
}

@Composable private fun ChoiceSetting(title: String,prefs: android.content.SharedPreferences,key: String,default: String,
    values: List<Pair<String,String>>,authorized: ()->Boolean) {
    var selected by remember(prefs,key){mutableStateOf(prefs.getString(key,default) ?: default)}
    SettingsChoiceRow(title,selected,values,authorized()) { value ->
        if(authorized()){selected=value;prefs.edit().putString(key,value).apply()}
    }
}
@Composable private fun BooleanSetting(title: String,prefs: android.content.SharedPreferences,key: String,default: Boolean,authorized: ()->Boolean) {
    var value by remember(prefs,key){mutableStateOf(prefs.getBoolean(key,default))}
    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(when(key){"prefetch"->Icons.Outlined.PhotoLibrary;"animation"->Icons.Outlined.PlayCircleOutline;"night"->Icons.Outlined.DarkMode;else->Icons.Outlined.Settings},null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text(title,Modifier.weight(1f))
            Switch(value,{if(authorized()){value=it;prefs.edit().putBoolean(key,it).apply()}},enabled=authorized())
        }
    }
}
@Composable internal fun TransferOptions(authorized: ()->Boolean) {
    val context=LocalContext.current
    val prefs=remember(context){transferPrefs(context)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        ChoiceSetting("Импорт по умолчанию",prefs,"import_mode","MOVE",listOf("MOVE" to "Переместить","COPY" to "Копировать"),authorized)
        ChoiceSetting("Экспорт по умолчанию",prefs,"export_mode","COPY",listOf("MOVE" to "Переместить","COPY" to "Копировать"),authorized)
        ChoiceSetting("Имена файлов",prefs,"export_naming","ORIGINAL",listOf("ORIGINAL" to "Исходное","CATALOG" to "Каталожное"),authorized)
        ChoiceSetting("Структура экспорта",prefs,"export_layout","FLAT",listOf("FLAT" to "Одна папка","KIND" to "По типу",
            "CATEGORY" to "По категории","COLLECTION" to "По коллекции","SERIES" to "По циклу и сезону"),authorized)
        ChoiceSetting("При конфликте",prefs,"export_conflict","KEEP_BOTH",listOf("KEEP_BOTH" to "Переименовать","SKIP" to "Пропустить"),authorized)
    }
}
@Composable internal fun PhotoOptions(authorized: ()->Boolean) {
    val context=LocalContext.current;val prefs=remember(context){photoPrefs(context)}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        BooleanSetting("Предзагрузка",prefs,"prefetch",true,authorized)
        BooleanSetting("GIF и WebP",prefs,"animation",true,authorized)
    }
}
@Composable internal fun PdfOptions(authorized: ()->Boolean) {
    val context=LocalContext.current;val prefs=remember(context){context.getSharedPreferences("pdf_display",Context.MODE_PRIVATE)}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        var horizontal by remember {mutableStateOf(prefs.getBoolean("horizontal",false))}
        Text("Прокрутка",style=MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(false to "Вертикальная",true to "Горизонтальная").forEach {(value,label)->
                val active=horizontal==value
                Surface(Modifier.weight(1f).clickable(enabled=authorized()) {
                    if(authorized()){horizontal=value;prefs.edit().putBoolean("horizontal",value).apply()}
                },shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface,
                    border=androidx.compose.foundation.BorderStroke(1.dp,if(active)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                    Column(Modifier.padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        if(value) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            repeat(2){Surface(Modifier.width(28.dp).height(42.dp),shape=MaterialTheme.shapes.extraSmall,color=MaterialTheme.colorScheme.onSurfaceVariant){}}
                        } else Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            repeat(2){Surface(Modifier.width(42.dp).height(20.dp),shape=MaterialTheme.shapes.extraSmall,color=MaterialTheme.colorScheme.onSurfaceVariant){}}
                        }
                        Text(label,style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        BooleanSetting("Ночной режим",prefs,"night",false,authorized)
        // The sample is redrawn immediately from the same persisted preference.
        var night by remember {mutableStateOf(prefs.getBoolean("night",false))}
        DisposableEffect(prefs) {
            val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener {p,key->if(key=="night")night=p.getBoolean("night",false)}
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                val page=if(night)androidx.compose.ui.graphics.Color(0xFF171717) else androidx.compose.ui.graphics.Color(0xFFE5E5E5)
                val ink=if(night)androidx.compose.ui.graphics.Color(0xFFAAAAAA) else androidx.compose.ui.graphics.Color(0xFF555555)
                Surface(Modifier.fillMaxWidth().height(112.dp),shape=MaterialTheme.shapes.small,color=page) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                        Text("Документ",color=ink,style=MaterialTheme.typography.titleMedium)
                        listOf(.9f,1f,.85f,.6f).forEach{width->Surface(Modifier.fillMaxWidth(width).height(3.dp),shape=MaterialTheme.shapes.extraSmall,color=ink){}}
                    }
                }
            }
        }
    }
}
@Composable internal fun PermissionOptions(authorized: ()->Boolean,onRequest: (() -> Unit)?=null) {
    val context=LocalContext.current;val owner=LocalLifecycleOwner.current
    var revision by remember {mutableIntStateOf(0)}
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver {_,event->if(event==Lifecycle.Event.ON_RESUME)revision++}
        owner.lifecycle.addObserver(observer);onDispose{owner.lifecycle.removeObserver(observer)}
    }
    val permissions=remember {
        buildList {
            if(Build.VERSION.SDK_INT>=33) {
                add(Manifest.permission.READ_MEDIA_IMAGES to "Фото")
                add(Manifest.permission.READ_MEDIA_VIDEO to "Видео")
                add(Manifest.permission.POST_NOTIFICATIONS to "Уведомления")
                if(Build.VERSION.SDK_INT>=34)add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED to "Выбранные фото и видео")
            }else add(Manifest.permission.READ_EXTERNAL_STORAGE to "Чтение файлов")
            if(Build.VERSION.SDK_INT>=29)add(Manifest.permission.ACCESS_MEDIA_LOCATION to "Исходные метаданные")
        }
    }
    val rows=remember(revision){
        val gallery=GallerySources(context,authorized).permissions()
        permissions.filterNot{it.first==Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}.map {(permission,label)->
            val access=when(permission) {
                Manifest.permission.READ_MEDIA_IMAGES->gallery.images
                Manifest.permission.READ_MEDIA_VIDEO->gallery.videos
                else->if(ContextCompat.checkSelfPermission(context,permission)==PackageManager.PERMISSION_GRANTED)GalleryAccess.FULL else GalleryAccess.NONE
            }
            label to access
        }
    }
    val manageMedia=remember(revision) {
        Build.VERSION.SDK_INT>=31 && android.provider.MediaStore.canManageMedia(context)
    }
    val batteryUnrestricted=remember(revision) {
        context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
    fun openSystem(action: String, packageSpecific: Boolean) {
        if(!authorized())return
        try {
            context.startActivity(Intent(action).apply {
                if(packageSpecific)data=Uri.parse("package:"+context.packageName)
            })
        }catch(_:Exception) {
            runCatching {context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:"+context.packageName)))}
        }
    }
    var help by remember { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Surface(shape=MaterialTheme.shapes.large,color=palette.surface) {
            Column {
                rows.forEachIndexed { index,(label,access) ->
                    val icon=when(label) {
                        "Фото" -> Icons.Outlined.Image
                        "Видео" -> Icons.Outlined.Videocam
                        "Уведомления" -> Icons.Outlined.Notifications
                        "Выбранные фото и видео" -> Icons.Outlined.PhotoLibrary
                        "Исходные метаданные" -> Icons.Outlined.Info
                        else -> Icons.Outlined.FolderOpen
                    }
                    if(index>0)HorizontalDivider(Modifier.padding(start=52.dp),color=palette.outlineVariant)
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=14.dp,vertical=8.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Icon(icon,null,tint=palette.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(label,style=MaterialTheme.typography.bodyMedium)
                            Text(when(access){GalleryAccess.FULL->"Полный доступ";GalleryAccess.SELECTED->"Только выбранные";GalleryAccess.NONE->"Нет доступа"},style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
                        }
                        Icon(when(access){GalleryAccess.FULL->Icons.Outlined.CheckCircle;GalleryAccess.SELECTED->Icons.Outlined.Info;GalleryAccess.NONE->Icons.Outlined.ErrorOutline},
                            when(access){GalleryAccess.FULL->"Предоставлено";GalleryAccess.SELECTED->"Частичный доступ";GalleryAccess.NONE->"Не предоставлено"},
                            tint=if(access==GalleryAccess.FULL)androidx.compose.ui.graphics.Color(0xFF83BA9A) else palette.primary)
                    }
                }
            }
        }
        if(onRequest!=null) Button(onClick={if(authorized())onRequest()},enabled=authorized(),modifier=Modifier.fillMaxWidth()) { Text("Настроить все разрешения") }
        Surface(shape=MaterialTheme.shapes.medium,color=palette.surface) {
            Row(Modifier.fillMaxWidth().clickable {
                if(authorized())context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.packageName)))
            }.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Settings,null,tint=palette.onSurfaceVariant)
                Text("Разрешения Android",Modifier.weight(1f))
                Icon(Icons.Outlined.OpenInNew,null,tint=palette.onSurfaceVariant)
            }
        }
        if(Build.VERSION.SDK_INT>=31) Surface(shape=MaterialTheme.shapes.medium,color=palette.surface) {
            Row(Modifier.fillMaxWidth().clickable(enabled=authorized()) {
                openSystem(Settings.ACTION_REQUEST_MANAGE_MEDIA,true)
            }.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.PhotoLibrary,null,tint=palette.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text("Управление медиаданными")
                    Text(if(manageMedia)"Разрешено" else "Настроить",style=MaterialTheme.typography.bodySmall,
                        color=if(manageMedia)androidx.compose.ui.graphics.Color(0xFF83BA9A) else palette.primary)
                }
                Icon(Icons.Outlined.OpenInNew,null,tint=palette.onSurfaceVariant)
            }
        }
        Surface(shape=MaterialTheme.shapes.medium,color=palette.surface) {
            Row(Modifier.fillMaxWidth().clickable(enabled=authorized()) {
                openSystem(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,false)
            }.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Settings,null,tint=palette.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text("Фоновая работа")
                    Text(if(batteryUnrestricted)"Без оптимизации" else "Ограничения Android",
                        style=MaterialTheme.typography.bodySmall,color=if(batteryUnrestricted)androidx.compose.ui.graphics.Color(0xFF83BA9A) else palette.primary)
                }
                Icon(Icons.Outlined.OpenInNew,null,tint=palette.onSurfaceVariant)
            }
        }
        TextButton(onClick={help=true},modifier=Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.Info,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Подробнее")
        }
    }
    if(help)AlertDialog(onDismissRequest={help=false},title={Text("Разрешения")},text={
        Text("Доступ к отдельным документам и папкам выдаётся при их выборе. Галерея может быть ограничена выбранными фото и видео. Доступ к исходным байтам зависит от разрешения на метаданные. Управление медиаданными сокращает системные подтверждения, но не отменяет проверку каждого исходника. При отказе используйте системный выбор файлов.")
    },confirmButton={TextButton(onClick={help=false}){Text("Закрыть")}})
}
@Composable internal fun ComponentVersions() {
    val context=LocalContext.current
    val entries=remember(context){runCatching{context.assets.list("licenses")?.sorted().orEmpty()}.getOrDefault(emptyList())}
    var selected by remember {mutableStateOf<String?>(null)}
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("Компоненты",style=MaterialTheme.typography.titleMedium)
        Text("PDFiumAndroid 1.0.32 · PDFium")
        Text("AndroidX Room, Compose, Media3, Kotlin")
        HorizontalDivider()
        Text("Лицензии открытого ПО",style=MaterialTheme.typography.titleMedium)
        entries.forEach {name->
            val label=when(name) {
                "Apache-2.0.txt"->"Apache License 2.0"
                "PdfiumAndroid-1.0.32.txt"->"PDFiumAndroid и PDFium"
                "dependencies.txt"->"Версии используемых библиотек"
                "archive-notices.txt"->"Уведомления сторонних библиотек"
                else->name
            }
            TextButton(onClick={selected=name}){Text(label)}
        }
        if(entries.isEmpty())Text("Уведомления не найдены в этой сборке.",color=MaterialTheme.colorScheme.error)
    }
    selected?.let {name->
        var lines by remember(name){mutableStateOf<List<String>?>(null)}
        LaunchedEffect(name) {
            lines=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {context.assets.open("licenses/$name").bufferedReader().use {it.readLines()}
                    .chunked(20).map {it.joinToString("\n")}}.getOrElse {listOf("Не удалось открыть уведомление.")}
            }
        }
        AlertDialog(onDismissRequest={selected=null},title={Text(name)},text={
            val blocks=lines
            if(blocks==null)CircularProgressIndicator()
            else androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=480.dp)){
                items(blocks.size){index->Text(blocks[index],style=MaterialTheme.typography.bodySmall)}
            }
        },confirmButton={TextButton(onClick={selected=null}){Text("Закрыть")}})
    }
}
