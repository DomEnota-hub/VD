package com.domenota.arcanum

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.outlined.MoreVert
import kotlin.random.Random
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import com.domenota.arcanum.designsystem.AppSlider
import kotlinx.coroutines.*

internal fun randomCoverPosition(duration:Long,current:Long,random:Random=Random.Default):Long? {
    if(duration<=0)return null
    if(duration==1L)return 0L
    val previous=current.coerceIn(0,duration-1)
    val sample=random.nextLong(duration-1)
    return if(sample>=previous)sample+1 else sample
}

@Composable internal fun VideoCoverEditor(item:MediaEntity,initialPosition:Long?,catalog:CatalogDatabase,authorized:()->Boolean,onClose:()->Unit,onSaved:(MediaEntity)->Unit) {
    if(!authorized())return
    val context=LocalContext.current
    val photos=remember(item.id){PrivatePhotos(context,authorized)}
    DisposableEffect(photos){onDispose{photos.clearMemory()}}
    val scope=rememberCoroutineScope()
    val duration=(item.durationMs ?: 0L).coerceAtLeast(0)
    val last=(duration-1).coerceAtLeast(0)
    var position by remember(item.id){mutableLongStateOf((initialPosition ?: item.coverTimeMs ?: 0L).coerceIn(0,last))}
    var automatic by remember(item.id){mutableStateOf(initialPosition==null && item.coverTimeMs==null)}
    var dirty by remember(item.id){mutableStateOf(initialPosition!=null)}
    var frame by remember(item.id){mutableStateOf<Bitmap?>(null)}
    var readyAt by remember(item.id){mutableStateOf<Pair<Long,Boolean>?>(null)}
    var error by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var discard by remember{mutableStateOf(false)}
    var closing by remember{mutableStateOf(false)}
    var coverMenu by remember(item.id){mutableStateOf(false)}
    var retry by remember(item.id){mutableIntStateOf(0)}
    var firstLoadFinished by remember(item.id){mutableStateOf(false)}
    var samplesFinished by remember(item.id){mutableStateOf(false)}
    val samples=remember(item.id,duration){if(duration>0)List(6){last/5*it+(last%5*it)/5}.distinct() else emptyList()}
    val sampleImages=remember(item.id){mutableStateMapOf<Long,Bitmap>()}
    LaunchedEffect(item.id,samples,firstLoadFinished,retry){
        if(!firstLoadFinished)return@LaunchedEffect
        samplesFinished=false
        for(t in samples){if(t !in sampleImages)try{requireCatalogAccess(authorized);sampleImages[t]=photos.frame(item,t,160)}catch(c:CancellationException){throw c}catch(_:Exception){};yield()}
        samplesFinished=true
    }
    LaunchedEffect(position,automatic,retry){
        readyAt=null;error=false;delay(150)
        try{
            requireCatalogAccess(authorized)
            val decoded=if(!dirty && item.coverTimeMs!=null)photos.thumbnail(item,1024)
                else if(automatic)photos.thumbnail(item.copy(coverTimeMs=null,coverRevision=0L),1024) else photos.frame(item,position,1024)
            requireCatalogAccess(authorized);frame=decoded;readyAt=position to automatic
        }catch(c:CancellationException){throw c}catch(_:Exception){error=true}
        finally{firstLoadFinished=true}
    }
    fun choose(t:Long){position=t.coerceIn(0,last);automatic=false;dirty=true}
    fun close(){if(!busy && !closing){if(dirty)discard=true else{closing=true;onClose()}}}
    if(!closing && !discard)ProtectedFullscreenWindow(onDismissRequest=::close,fullEditor=true){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Column(Modifier.fillMaxSize().padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=::close,enabled=!busy){Icon(Icons.Outlined.ArrowBack,"Назад")}
                    Text("Миниатюра видео",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                    Box {
                        IconButton(onClick={coverMenu=true},enabled=!busy){Icon(Icons.Outlined.MoreVert,"Действия")}
                        ArcanumMenu(coverMenu,{coverMenu=false}){
                            ArcanumMenuAction("Автоматическая миниатюра",{coverMenu=false;automatic=true;position=0L;dirty=true},{Icon(Icons.Outlined.MoreVert,null)})
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.Black),contentAlignment=Alignment.Center){
                    frame?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}
                    if(readyAt==null && !error)CircularProgressIndicator()
                }
                if(error){ErrorNotice("Не удалось подготовить кадр. Прежняя миниатюра сохранена.")
                    TextButton(onClick={retry++},enabled=!busy){Text("Повторить")}}
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    samples.forEach{t->Surface(Modifier.weight(1f).aspectRatio(1.3f).clickable(enabled=!busy){choose(t)},shape=RoundedCornerShape(6.dp),
                        border=if(!automatic && kotlin.math.abs(position-t)<=duration/12)androidx.compose.foundation.BorderStroke(2.dp,MaterialTheme.colorScheme.primary)else null){
                        sampleImages[t]?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
                    }}
                }
                if(samplesFinished && sampleImages.size<samples.size && !error)TextButton(onClick={retry++},enabled=!busy){Text("Повторить загрузку кадров")}
                if(duration>0)AppSlider(position.toFloat(),{choose(it.toLong())},Modifier.fillMaxWidth(),enabled=!busy,valueRange=0f..last.coerceAtLeast(1).toFloat())
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(galleryVideoClock(position));Spacer(Modifier.weight(1f))
                    val border=BorderStroke(1.dp,MaterialTheme.colorScheme.primary.copy(alpha=if(!busy && duration>0) .55f else .2f))
                    OutlinedButton(onClick={choose(position-1000)},enabled=!busy && duration>0,modifier=Modifier.heightIn(min=48.dp),shape=RoundedCornerShape(12.dp),border=border,contentPadding=PaddingValues(horizontal=10.dp)){Text("−1 с")}
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick={choose(position+1000)},enabled=!busy && duration>0,modifier=Modifier.heightIn(min=48.dp),shape=RoundedCornerShape(12.dp),border=border,contentPadding=PaddingValues(horizontal=10.dp)){Text("+1 с")}
                    Spacer(Modifier.weight(1f));Text(galleryVideoClock(duration))
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    SecondaryAction(onClick={randomCoverPosition(duration,position)?.let(::choose)},enabled=!busy && duration>0){Text("Случайно")}
                    PrimaryAction(onClick={
                        busy=true;scope.launch{
                            try{val result=VideoPresentationStore.save(context,catalog,item,if(automatic)null else position,if(automatic)null else frame,authorized);closing=true;onSaved(result)}
                            catch(c:CancellationException){throw c}catch(_:Exception){error=true}finally{busy=false}
                        }
                    },enabled=!busy && !error && readyAt==(position to automatic) && (automatic || duration>0)){Text("Сохранить")}
                }
            }
        }
    }
    if(discard && !closing)DiscardChangesDialog(onDiscard={closing=true;onClose()},onContinue={if(!closing)discard=false})
}
