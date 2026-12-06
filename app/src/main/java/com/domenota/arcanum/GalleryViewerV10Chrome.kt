package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Approved MediaLoader photo/video viewer v10. Geometries follow the HTML reference exactly. */
private val v10MenuSurface = Color(0xFF2C2C2D)
private val v10Muted = Color(0xFF8F8F90)
/** Both control strips float over media instead of occupying the media viewport. */
internal val viewerOverlayColor = Color.Black.copy(alpha = .58f)
internal val viewerHeaderOverlayColor = viewerOverlayColor
internal val viewerBottomOverlayColor = viewerOverlayColor
internal val viewerActionBarHeight = 80.dp

@Composable
internal fun GalleryV10Header(date: String, time: String, onBack: () -> Unit, onRotate: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(77.dp).testTag("viewer_header").padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", modifier = Modifier.size(29.dp), tint = Color.White)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(date, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(time, color = v10Muted, fontSize = 12.sp, maxLines = 1)
        }
        IconButton(onClick = onRotate, modifier = Modifier.size(38.dp).semantics { contentDescription = "Повернуть" }) {
            GalleryV10Icon("rotate", Modifier.size(27.dp))
        }
    }
}

@Composable
internal fun GalleryV10Bottom(
    isFavorite: Boolean, onShare: (() -> Unit)?, onTags: (() -> Unit)?,
    onFavorite: (() -> Unit)?, onDelete: (() -> Unit)?, onMenu: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(viewerActionBarHeight).testTag("viewer_action_bar").padding(horizontal=6.dp),
        horizontalArrangement=Arrangement.SpaceAround,verticalAlignment=Alignment.CenterVertically) {
        listOf(Triple("share","Поделиться",onShare),Triple("tags","Теги",onTags),
            Triple("heart",if(isFavorite)"Из избранного" else "В избранное",onFavorite),
            Triple("trash","В корзину",onDelete),Triple("more","Ещё",onMenu))
            .forEach { (key,label,click) ->
                IconButton(onClick={click?.invoke()},enabled=click!=null,
                    modifier=Modifier.size(width=59.dp,height=58.dp).semantics {contentDescription=label}) {
                    when(key) {
                        "tags" -> Icon(ArcanumTagIcon,null,Modifier.size(30.dp),tint=Color.White)
                        "heart" -> Icon(if(isFavorite)Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            null,Modifier.size(30.dp),tint=if(isFavorite)Color(0xFFF04452) else Color.White)
                        "share" -> GalleryShareIcon(Modifier.size(26.dp).testTag("gallery-share-glyph"))
                        else -> GalleryV10Icon(key,Modifier.size(30.dp))
                    }
                }
            }
    }
}

/** Shared donor-style overlays, independent from pager measurement.
 * Portrait: original 80dp lower actions. Landscape video: actions move into header,
 * leaving only the timeline below, as in ML. No external/PiP routes are introduced.
 */
@Composable
internal fun BoxScope.ViewerActionOverlay(
    visible:Boolean,video:Boolean,landscape:Boolean,date:String,time:String,favorite:Boolean,
    onBack:()->Unit,onRotate:()->Unit,onShare:(()->Unit)?,onTags:(()->Unit)?,
    onFavorite:(()->Unit)?,onDelete:(()->Unit)?,onMenu:()->Unit,
    opacity:Float=1f
) {
    if(!visible)return
    Box(Modifier.align(Alignment.TopCenter).zIndex(1f).fillMaxWidth().alpha(opacity).background(viewerOverlayColor)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Top))) {
        if(video)GalleryVideoHeader(date,time,landscape,favorite,onBack,onRotate,onShare,onTags,onFavorite,onDelete,onMenu)
        else GalleryV10Header(date,time,onBack,onRotate)
    }
    if(!video || !landscape)Box(Modifier.align(Alignment.BottomCenter).zIndex(5f).fillMaxWidth().alpha(opacity)
        .background(viewerOverlayColor)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Bottom))) {
        GalleryV10Bottom(favorite,onShare,onTags,onFavorite,onDelete,onMenu)
    }
}

@Composable
private fun GalleryVideoHeader(date:String,time:String,landscape:Boolean,favorite:Boolean,
    onBack:()->Unit,onRotate:()->Unit,onShare:(()->Unit)?,onTags:(()->Unit)?,onFavorite:(()->Unit)?,
    onDelete:(()->Unit)?,onMenu:()->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("viewer_header")) {
        val compact=landscape && maxWidth<610.dp
        val veryCompact=landscape && maxWidth<520.dp
        Row(Modifier.fillMaxWidth().height(if(landscape)68.dp else 75.dp)
            .padding(horizontal=if(landscape)12.dp else 16.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            IconButton(onClick=onBack,modifier=Modifier.size(42.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack,"Назад",Modifier.size(28.dp),tint=Color.White)
            }
            if(veryCompact)Spacer(Modifier.weight(1f))
            else Column(Modifier.weight(1f),verticalArrangement=Arrangement.Center) {
                Text(date,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=if(landscape)16.sp else 17.sp,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(time,color=v10Muted,fontSize=12.sp,maxLines=1)
            }
            if(landscape) {
                listOf(Triple("share","Поделиться",onShare),Triple("tags","Теги",onTags),
                    Triple("heart",if(favorite)"Из избранного" else "В избранное",onFavorite),
                    Triple("trash","В корзину",onDelete),Triple("more","Ещё",onMenu)).forEach{(asset,label,action)->
                    IconButton(onClick={action?.invoke()},enabled=action!=null,
                        modifier=Modifier.size(if(asset=="share")48.dp else if(compact)36.dp else 43.dp)
                            .semantics{contentDescription=label}) {
                        when(asset) {
                            "share"->GalleryShareIcon(Modifier.size(if(compact)23.dp else 25.dp).testTag("gallery-share-glyph"))
                            "tags"->Icon(ArcanumTagIcon,null,Modifier.size(if(compact)24.dp else 28.dp),tint=Color.White)
                            "heart"->Icon(if(favorite)Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,null,
                                Modifier.size(if(compact)24.dp else 28.dp),tint=if(favorite)Color(0xFFF04452) else Color.White)
                            else->GalleryV10Icon(asset,Modifier.size(if(compact)24.dp else 28.dp))
                        }
                    }
                }
            }
            IconButton(onClick=onRotate,modifier=Modifier.size(43.dp).semantics{contentDescription="Повернуть экран"}) {
                GalleryV10Icon("rotate",Modifier.size(27.dp))
            }
        }
    }
}

private data class V10MenuRow(val id: String, val title: String, val icon: String, val hasSub: Boolean = false)
private val v10PhotoRows = listOf(
    V10MenuRow("album", "В коллекцию", "album"),
    V10MenuRow("info", "Сведения", "info"),
)
private val v10VideoRows = v10PhotoRows + listOf(
    V10MenuRow("divider1", "", ""),
    V10MenuRow("loop", "Зациклить одно видео", "loop"),
    V10MenuRow("speed", "Скорость воспроизведения", "speed", true),
    V10MenuRow("aspect", "Пропорции видео", "aspect"),
    V10MenuRow("tracks", "Звуковые дорожки", "music"),
    V10MenuRow("time", "Перейти ко времени", "time"),
)

/** Three separate vector glyphs, also used by the nested speed surface. */
internal fun galleryVideoMenuGlyph(id: String): ImageVector? = when (id) {
    "speed" -> Icons.Rounded.Speed
    "aspect" -> Icons.Rounded.AspectRatio
    "time" -> Icons.Rounded.AccessTime
    "cover" -> Icons.Rounded.Image
    "notes" -> Icons.Rounded.EditNote
    else -> null
}

@Composable
private fun GalleryVideoMenuIcon(id: String, fallback: String, modifier: Modifier = Modifier) {
    val glyph = galleryVideoMenuGlyph(id)
    if (glyph != null) Icon(glyph, contentDescription = null, tint = Color.White,
        modifier = modifier.testTag("gallery-menu-icon-$id"))
    else GalleryV10Icon(fallback, modifier)
}

/** Stable labels are verified against the approved photo/video action lists. */
internal fun galleryV10ActionLabels(isPhoto: Boolean, allowNotes: Boolean = true): List<String> =
    (if (isPhoto) v10PhotoRows else v10VideoRows)
        .filterNot { it.id.startsWith("divider") || (!allowNotes && it.id == "notes") }
        .map { it.title }

/** Keep nested action surfaces adjacent to their selected parent row, respecting short screens. */
internal fun galleryV10SubmenuTop(anchor: androidx.compose.ui.unit.Dp, viewport: androidx.compose.ui.unit.Dp, panel: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp {
    val freeEnd = (viewport - panel - 8.dp).coerceAtLeast(8.dp)
    return (anchor - 8.dp).coerceIn(8.dp, freeEnd)
}

/** A continuous loss has a visual grace period; this state never grants action access. */
internal data class GalleryMenuAvailability(
    val retained: Boolean,
    val lossStartedMs: Long? = null,
) {
    fun observe(available: Boolean, nowMs: Long): GalleryMenuAvailability = when {
        available -> GalleryMenuAvailability(true)
        !retained -> this
        lossStartedMs == null -> copy(lossStartedMs = nowMs)
        nowMs - lossStartedMs >= 1000L -> GalleryMenuAvailability(false)
        else -> this
    }

    fun remainingMs(nowMs: Long): Long =
        lossStartedMs?.let { (1000L - (nowMs - it)).coerceAtLeast(0L) } ?: 0L
}

@Composable
private fun rememberGalleryMenuVisualAvailability(available: Boolean): Boolean {
    var gate by remember { mutableStateOf(GalleryMenuAvailability(available)) }
    LaunchedEffect(available) {
        gate = gate.observe(available, android.os.SystemClock.elapsedRealtime())
        while (!available && gate.retained) {
            delay(gate.remainingMs(android.os.SystemClock.elapsedRealtime()).coerceAtLeast(1L))
            gate = gate.observe(false, android.os.SystemClock.elapsedRealtime())
        }
    }
    return available || gate.retained
}

/** Actual actions are supplied by the hosting screen; this popup never silently simulates them. */
@Composable
internal fun GalleryV10Popup(
    isPhoto: Boolean,
    repeatOne: Boolean,
    speed: Float,
    allowCollection: Boolean,
    audioTrackCount: Int = 0,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit,
    onSpeed: (Float) -> Unit,
    allowNotes: Boolean = false,
    showNotes: Boolean = allowNotes,
    allowCover:Boolean=false,
) {
    val trackAvailable = audioTrackCount >= 2
    val notesVisual = rememberGalleryMenuVisualAvailability(allowNotes && showNotes)
    val tracksVisual = rememberGalleryMenuVisualAvailability(trackAvailable)
    val liveNotes by rememberUpdatedState(allowNotes && showNotes)
    val liveTracks by rememberUpdatedState(trackAvailable)
    val liveAction by rememberUpdatedState(onAction)
    var secondary by remember(isPhoto) { mutableStateOf<String?>(null) }
    val anchorPositions = remember(isPhoto) { mutableStateMapOf<String, Float>() }
    var rootTopPx by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    BackHandler(secondary != null) { secondary = null }
    BackHandler(secondary == null) { onDismiss() }
    // Honor Android 3-button navigation (on the RIGHT in landscape) and cutouts.
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()
        .onGloballyPositioned { rootTopPx = it.positionInRoot().y }) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable(onClick = onDismiss))
        val menuWidth = minOf(287.dp, (maxWidth - 32.dp).coerceAtLeast(1.dp))
        val landscapeVideo=!isPhoto && maxWidth>maxHeight
        val menuBottom = if(landscapeVideo)56.dp else viewerActionBarHeight + 8.dp
        val bodyHeight = minOf(maxHeight * .65f,(maxHeight-menuBottom-8.dp).coerceAtLeast(1.dp))
        val menuRows = (if (isPhoto) v10PhotoRows else v10VideoRows + if(allowCover)listOf(V10MenuRow("cover","Изменить миниатюру","cover"))else emptyList()).filter { (allowCollection || it.id != "album") && (showNotes || it.id != "notes") }
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end=16.dp,bottom=menuBottom)
                .width(menuWidth).heightIn(max = bodyHeight).clip(RoundedCornerShape(17.dp))
                .background(v10MenuSurface).verticalScroll(rememberScrollState())
                .padding(top = 13.dp, bottom = 12.dp),
        ) {
            menuRows.forEach { row ->
                if (row.id.startsWith("divider")) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(Color(0x66666666)))
                    Spacer(Modifier.height(10.dp))
                } else {
                    val visualEnabled = when (row.id) {
                        "notes" -> notesVisual
                        "tracks" -> tracksVisual
                        else -> true
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 55.dp)
                            .alpha(if (visualEnabled) 1f else .38f)
                            .onGloballyPositioned { coordinates ->
                                if (row.hasSub) anchorPositions[row.id] = coordinates.positionInRoot().y - rootTopPx
                            }
                            .clickable(enabled = visualEnabled) {
                                when (row.id) {
                                    "extract", "speed" -> secondary = row.id
                                    "notes" -> if (liveNotes) liveAction(row.id)
                                    "tracks" -> if (liveTracks) liveAction(row.id)
                                    else -> liveAction(row.id)
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(Modifier.size(29.dp), contentAlignment = Alignment.Center) {
                            GalleryVideoMenuIcon(row.id, row.icon, Modifier.size(if (row.id == "open" || galleryVideoMenuGlyph(row.id) != null) 23.dp else 29.dp))
                        }
                        Text(row.title, modifier = Modifier.weight(1f), color = Color.White,
                            fontSize = if (row.id == "open") 13.3.sp else 14.sp,
                            fontWeight = FontWeight(if (row.id == "open") 570 else if (row.id == "private") 550 else 600),
                            letterSpacing = if (row.id == "open") (-.25).sp else 0.sp,
                            maxLines = if (row.id == "open") 1 else 2,
                            overflow = TextOverflow.Clip,
                            lineHeight = 17.5.sp)
                        if (row.id == "loop" && repeatOne) {
                            Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color(0xFF5993FF))
                        } else if (row.hasSub) {
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = Color(0xFF888888))
                        }
                    }
                }
            }
        }
        val activeSubmenu = secondary
        if (activeSubmenu != null) {
            val maxPanelHeight = maxHeight * .54f
            val expectedPanelHeight = if (secondary == "extract") 124.dp
                else (68 + 55 * listOf(.5f,.75f,1f,1.25f,1.5f,1.75f,2f).size).dp
            val panelHeight = minOf(maxPanelHeight, expectedPanelHeight)
            val anchorDp = with(density) {
                (anchorPositions[activeSubmenu] ?: (maxHeight * .23f).toPx()).toDp()
            }
            val popupY = galleryV10SubmenuTop(anchorDp, maxHeight, panelHeight)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .53f)).clickable { secondary = null })
            Column(
                modifier = Modifier.align(Alignment.TopEnd).offset(x = (-16).dp, y = popupY)
                    .width(menuWidth).heightIn(max = maxPanelHeight)
                    .clip(RoundedCornerShape(17.dp)).background(v10MenuSurface)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    GalleryVideoMenuIcon(if (secondary == "extract") "extract" else "speed",
                        if (secondary == "extract") "extract" else "speed", Modifier.size(22.dp))
                    Text(if (secondary == "extract") "Извлечь текст" else "Скорость воспроизведения",
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                        modifier = Modifier.weight(1f))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x55555555)))
                if (secondary == "extract") {
                    V10SecondaryRow("Распознать текст", selected = false) { onAction("ocr") }
                } else {
                    listOf(.5f,.75f,1f,1.25f,1.5f,1.75f,2f).forEach { value ->
                        V10SecondaryRow("${value}x", selected = value == speed) { onSpeed(value) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun V10SecondaryRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).clickable(onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) Color(0xFF5C92FF) else Color.White)
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color(0xFF5993FF))
    }
}
