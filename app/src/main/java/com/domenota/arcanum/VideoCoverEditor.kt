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
import androidx.compose.ui.platform.testTag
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

@Composable internal fun VideoCoverEditor(item:MediaEntity,initialPosition:Long?,catalog:CatalogDatabase,authorized:()->Boolean,initialFrame:Bitmap?=null,onClose:()->Unit,onSaved:(MediaEntity)->Unit) {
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
    var frame by remember(item.id) { mutableStateOf(initialFrame) }
    var providedFrame by remember(item.id) {
        mutableStateOf(initialFrame?.let { VideoCoverFrame(position, it) })
    }
    var localImage by remember(item.id) { mutableStateOf(initialFrame?.takeIf { duration == 0L }) }
    var readyAt by remember(item.id) { mutableStateOf<Pair<Long,Boolean>?>(null) }
    var decodeError by remember(item.id) { mutableStateOf(false) }
    var saveError by remember(item.id) { mutableStateOf(false) }
    var loading by remember(item.id) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var coverMenu by remember(item.id) { mutableStateOf(false) }
    var choosingImage by remember(item.id) { mutableStateOf(false) }
    var request by remember(item.id) { mutableIntStateOf(0) }
    var regenerate by remember(item.id) { mutableStateOf(false) }
    var samplesFinished by remember(item.id) { mutableStateOf(false) }
    val samples = remember(item.id,duration) {
        if (duration > 0) List(6) { last / 5 * it + (last % 5 * it) / 5 }.distinct() else emptyList()
    }
    val sampleImages = remember(item.id) { mutableStateMapOf<Long,Bitmap>() }

    LaunchedEffect(item.id,position,automatic,localImage,request) {
        val requestedPosition = position
        val requestedAutomatic = automatic
        val retryAcrossVideo = regenerate
        readyAt = null
        decodeError = false
        saveError = false
        loading = true
        try {
            requireCatalogAccess(authorized)
            val direct = localImage ?: providedFrame?.takeIf { it.position == requestedPosition && !requestedAutomatic }?.bitmap
            if (direct != null) {
                frame = direct
                readyAt = requestedPosition to requestedAutomatic
                return@LaunchedEffect
            }
            delay(150)
            val useSaved = !dirty && item.coverRevision > 0
            val decoded = VideoCoverDecode.load { stillWanted ->
                val saved = if (useSaved && authorized()) VideoPresentationStore.read(context, item, 1024) else null
                if (saved != null) VideoCoverFrame(requestedPosition, saved, fromSavedCover = true)
                else {
                    val positions = when {
                        requestedAutomatic -> automaticThumbnailTimes(item.durationMs, item.id.hashCode())
                        retryAcrossVideo -> coverRetryPositions(requestedPosition, duration)
                        else -> listOf(requestedPosition)
                    }
                    photos.editorFrame(item, positions, 1024, syncFirst = requestedAutomatic,
                        preferNonBlack = requestedAutomatic, stillWanted = stillWanted)
                }
            }
            requireCatalogAccess(authorized)
            if (decoded == null) {
                frame = null
                decodeError = true
            } else {
                frame = decoded.bitmap
                // A saved image has a cover revision and a file, but no playback position.
                if (decoded.fromSavedCover && item.coverTimeMs == null) localImage = decoded.bitmap
                if (retryAcrossVideo && decoded.position != requestedPosition) {
                    providedFrame = decoded
                    position = decoded.position
                }
                readyAt = position to requestedAutomatic
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            frame = null
            decodeError = true
        } catch (_: OutOfMemoryError) {
            frame = null
            decodeError = true
        } finally {
            loading = false
        }
    }
    LaunchedEffect(item.id,samples,loading,request) {
        if (loading || samples.isEmpty()) return@LaunchedEffect
        samplesFinished = false
        for (time in samples) {
            if (time in sampleImages) continue
            try {
                val sample = VideoCoverDecode.load(timeoutMs = 1_500L) { stillWanted ->
                    photos.editorFrame(item, listOf(time), 160, syncFirst = true, stillWanted = stillWanted)
                }
                requireCatalogAccess(authorized)
                if (sample != null) sampleImages[time] = sample.bitmap
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A single missing sample does not block the editor.
            } catch (_: OutOfMemoryError) {
                break
            }
        }
        samplesFinished = true
    }

    fun choose(time: Long) {
        position = time.coerceIn(0,last)
        localImage = null
        providedFrame = null
        automatic = false
        regenerate = false
        dirty = true
        request++
    }
    fun retry() {
        choose(position)
        regenerate = true
    }
    fun useAutomatic() {
        choose(0)
        automatic = true
    }
    fun close(){if(!busy && !closing){if(dirty)discard=true else{closing=true;onClose()}}}
    if(!closing && !discard && !choosingImage)ProtectedFullscreenWindow(onDismissRequest=::close,fullEditor=true){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Column(Modifier.fillMaxSize().padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=::close,enabled=!busy){Icon(Icons.Outlined.ArrowBack,"Назад")}
                    Text("Миниатюра видео",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                    Box {
                        IconButton(onClick={coverMenu=true},enabled=!busy){Icon(Icons.Outlined.MoreVert,"Действия")}
                        ArcanumMenu(coverMenu,{coverMenu=false}){
                            ArcanumMenuAction("Пересоздать миниатюру",{coverMenu=false;retry()},{Icon(Icons.Outlined.MoreVert,null)})
                            ArcanumMenuAction("Выбрать фото из медиатеки",{coverMenu=false;choosingImage=true},{Icon(Icons.Outlined.MoreVert,null)})
                            ArcanumMenuAction("Автоматическая миниатюра",{coverMenu=false;useAutomatic()},{Icon(Icons.Outlined.MoreVert,null)})
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.Black),contentAlignment=Alignment.Center){
                    frame?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}
                    if(loading)CircularProgressIndicator(Modifier.testTag("video_cover_loading"))
                }
                if (decodeError) {
                    ErrorNotice("Кадр недоступен. Прежняя миниатюра сохранена.")
                    DialogActions {
                        TextButton(onClick=::retry, enabled=!busy) { Text("Повторить") }
                        TextButton(onClick={choosingImage=true}, enabled=!busy) { Text("Выбрать фото") }
                    }
                }
                if (saveError) ErrorNotice("Не удалось сохранить. Прежняя миниатюра сохранена.")
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    samples.forEach{t->Surface(Modifier.weight(1f).heightIn(max=if(compactLandscapeViewport())48.dp else 64.dp).aspectRatio(1.3f).clickable(enabled=!busy){choose(t)},shape=RoundedCornerShape(6.dp),
                        border=if(!automatic && localImage==null && kotlin.math.abs(position-t)<=duration/12)androidx.compose.foundation.BorderStroke(2.dp,MaterialTheme.colorScheme.primary)else null){
                        sampleImages[t]?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
                    }}
                }
                if(samplesFinished && sampleImages.size<samples.size && !decodeError)TextButton(onClick={request++},enabled=!busy){Text("Повторить загрузку кадров")}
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
                            try {
                                val image = localImage
                                val time = if (automatic || image != null) null else position
                                val bitmap = image ?: frame?.takeUnless { automatic }
                                val result = VideoPresentationStore.save(context,catalog,item,time,bitmap,authorized)
                                closing=true
                                onSaved(result)
                            } catch(c:CancellationException){throw c}
                            catch(_:Exception){saveError=true}
                            finally{busy=false}
                        }
                    },enabled=!busy && !loading && !decodeError && readyAt==(position to automatic) &&
                        (automatic || localImage!=null || duration>0)){Text("Сохранить")}
                }
            }
        }
    }
    if (choosingImage && !closing && authorized()) VideoCoverPhotoPicker(catalog, photos, authorized,
        onClose = { choosingImage = false }, onChoose = { image ->
            if (authorized()) {
                localImage = image
                frame = image
                automatic = false
                regenerate = false
                dirty = true
                choosingImage = false
            }
        })
    if(discard && !closing)DiscardChangesDialog(onDiscard={closing=true;onClose()},onContinue={if(!closing)discard=false})
}
