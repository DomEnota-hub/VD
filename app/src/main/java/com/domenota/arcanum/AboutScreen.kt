package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

private enum class AboutPage(val label:String) {
    HOME("О приложении"), BUILD("Сведения о сборке"), DIAGNOSTICS("Диагностика"),
    COMPONENTS("Компоненты и библиотеки"), LICENSES("Лицензии открытого ПО")
}

@Composable
internal fun AboutScreen(authorized:()->Boolean,journal:DiagnosticJournal?,onExport:((DiagnosticFormat)->Unit)?) {
    if(!authorized())return
    val context=LocalContext.current
    var page by remember{mutableStateOf(AboutPage.HOME)}
    var asset by remember{mutableStateOf<String?>(null)}
    fun back(){if(asset!=null)asset=null else page=AboutPage.HOME}
    BackHandler(page!=AboutPage.HOME){back()}
    HideRootChrome(page!=AboutPage.HOME)
    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(page!=AboutPage.HOME)Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=::back){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
            Text(asset?.let(::noticeLabel) ?: page.label,style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
        }
        when(page) {
            AboutPage.HOME -> {
                Column(Modifier.fillMaxWidth().padding(top=24.dp,bottom=12.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Image(painterResource(R.drawable.arcanum_logo),null,Modifier.size(84.dp).clip(androidx.compose.foundation.shape.CircleShape))
                    Text("Arcanum",style=MaterialTheme.typography.headlineSmall)
                    Text(BuildConfig.VERSION_NAME,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surface) {
                    Column {
                        val pages=listOf(AboutPage.BUILD to Icons.Outlined.Info,AboutPage.DIAGNOSTICS to Icons.Outlined.MonitorHeart,
                            AboutPage.COMPONENTS to Icons.Outlined.Layers,AboutPage.LICENSES to Icons.Outlined.Description)
                        pages.forEachIndexed{index,(target,icon)->
                            if(index>0)HorizontalDivider(Modifier.padding(start=56.dp))
                            AboutRow(target.label,icon,enabled=target!=AboutPage.DIAGNOSTICS || journal!=null){if(authorized())page=target}
                        }
                    }
                }
            }
            AboutPage.BUILD -> {
                val clipboard=LocalClipboardManager.current
                val buildInfo=listOf("Версия" to BuildConfig.VERSION_NAME,"Код версии" to BuildConfig.VERSION_CODE.toString(),
                    "SHA" to BuildConfig.SOURCE_COMMIT,"Тип сборки" to BuildConfig.BUILD_TYPE,
                    "Пакет" to BuildConfig.APPLICATION_ID)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        buildInfo.forEach{(label,value)->Column {
                            Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value,style=MaterialTheme.typography.bodyMedium)
                        }}
                        OutlinedButton(onClick={if(authorized())clipboard.setText(AnnotatedString(
                            buildInfo.joinToString("\n"){(label,value)->"$label: $value"}))},modifier=Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.ContentCopy,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Копировать сведения")
                        }
                    }
                }
                TextButton(onClick={if(authorized() && journal!=null)page=AboutPage.DIAGNOSTICS},enabled=journal!=null){Text("Открыть диагностику")}
            }
            AboutPage.DIAGNOSTICS -> if(journal!=null)DiagnosticScreen(journal,authorized,onExport)
            AboutPage.COMPONENTS,AboutPage.LICENSES -> {
                val current=asset
                if(current!=null)NoticeContent(current,authorized)
                else {
                    val entries=remember(context){runCatching{context.assets.list("licenses")?.sorted().orEmpty()}.getOrDefault(emptyList())}
                    val names=if(page==AboutPage.COMPONENTS)entries.filter{it=="dependencies.txt"} else entries
                    LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        if(page==AboutPage.COMPONENTS)item {
                            Card(Modifier.fillMaxWidth()){
                                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                    Text("PDFiumAndroid 1.0.32 · PDFium")
                                    Text("AndroidX Room, Compose, Media3, Kotlin",color=MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        items(names,key={it}){name->
                            Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surface){
                                AboutRow(noticeLabel(name),Icons.Outlined.Description){if(authorized())asset=name}
                            }
                        }
                        if(names.isEmpty())item {Text("Сведения не найдены в этой сборке.",color=MaterialTheme.colorScheme.error)}
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutRow(label:String,icon:ImageVector,enabled:Boolean=true,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled=enabled,onClick=onClick).padding(horizontal=14.dp,vertical=14.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Surface(shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
            Box(Modifier.size(36.dp),contentAlignment=Alignment.Center){Icon(icon,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(21.dp))}
        }
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
    }
}
private fun noticeLabel(name:String)=when(name) {
    "Apache-2.0.txt"->"Apache License 2.0"
    "PdfiumAndroid-1.0.32.txt"->"PDFiumAndroid и PDFium"
    "dependencies.txt"->"Версии используемых библиотек"
    "archive-notices.txt"->"Уведомления сторонних библиотек"
    else->name
}
@Composable
private fun NoticeContent(name:String,authorized:()->Boolean) {
    val context=LocalContext.current
    var blocks by remember(name){mutableStateOf<List<String>?>(null)}
    LaunchedEffect(name){
        if(!authorized())return@LaunchedEffect
        val content=withContext(Dispatchers.IO){
            try {context.assets.open("licenses/"+name).bufferedReader().use{it.readLines()}
                .chunked(20).map{it.joinToString("\n")}}
            catch(c:CancellationException){throw c}
            catch(_:Exception){listOf("Не удалось открыть уведомление.")}
        }
        if(authorized())blocks=content
    }
    val lines=blocks
    if(lines==null)Text("Загрузка…")
    else LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(4.dp)){
        items(lines.size){index->Text(lines[index],style=MaterialTheme.typography.bodySmall)}
    }
}
