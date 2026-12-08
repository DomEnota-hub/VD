package com.domenota.arcanum

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.designsystem.AppSlider
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

@Composable
internal fun PdfCropDialog(pdf:NativePdfSession,page:Int,rotation:Int,current:PdfCrop,authorized:()->Boolean,
    onClose:()->Unit,onApply:(PdfCrop)->Unit){
    var draft by remember{mutableStateOf(current)}
    var image by remember(pdf,page){mutableStateOf<Bitmap?>(null)}
    val latestDraft by rememberUpdatedState(draft)
    LaunchedEffect(pdf,page){
        try{if(authorized()){val frame=pdf.page(page,768);if(authorized())image=frame}}
        catch(c:CancellationException){throw c}catch(_:Exception){}
    }
    ArcanumAlertDialog(onDismissRequest=onClose,title={Text("Область чтения")},text={
        Column(Modifier.fillMaxWidth().heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            val accent=MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().height(210.dp).pointerInput(image,rotation){
                val b=image ?: return@pointerInput
                val turned=rotation%180!=0
                val a=if(turned)b.height.toFloat()/b.width else b.width.toFloat()/b.height
                val w=minOf(size.width.toFloat(),size.height*a)
                val x=(size.width-w)/2f
                var leftEdge=true
                detectDragGestures(onDragStart={point->
                    val f=((point.x-x)/w).coerceIn(0f,1f)
                    leftEdge=kotlin.math.abs(f-latestDraft.left)<=kotlin.math.abs(f-latestDraft.right)
                }){change,_->
                    change.consume()
                    val value=((change.position.x-x)/w).coerceIn(0f,1f)
                    draft=if(leftEdge)latestDraft.withLeft(value) else latestDraft.withRight(value)
                }
            }){
                val b=image
                if(b!=null){
                    val turned=rotation%180!=0
                    val a=if(turned)b.height.toFloat()/b.width else b.width.toFloat()/b.height
                    val w=minOf(size.width,size.height*a);val h=w/a
                    val x=(size.width-w)/2f;val y=(size.height-h)/2f
                    val bw=if(turned)h else w;val bh=if(turned)w else h
                    rotate(rotation.toFloat(),pivot=Offset(size.width/2f,size.height/2f)){
                        drawImage(b.asImageBitmap(),dstOffset=IntOffset(((size.width-bw)/2f).roundToInt(),((size.height-bh)/2f).roundToInt()),
                            dstSize=IntSize(bw.roundToInt().coerceAtLeast(1),bh.roundToInt().coerceAtLeast(1)))
                    }
                    drawRect(Color.Black.copy(alpha=.65f),Offset(x,y),Size(w*draft.left,h))
                    drawRect(Color.Black.copy(alpha=.65f),Offset(x+w*draft.right,y),Size(w*(1f-draft.right),h))
                    for(edge in listOf(draft.left,draft.right))drawLine(accent,Offset(x+w*edge,y),Offset(x+w*edge,y+h),strokeWidth=3.dp.toPx())
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                TextButton(onClick={draft=PdfCrop(0f,.5f)}){Text("Левая")}
                TextButton(onClick={draft=PdfCrop(.5f,1f)}){Text("Правая")}
                TextButton(onClick={draft=PdfCrop()}){Text("Вся")}
            }
            Text("Потяните золотую границу или уточните положение с шагом 0,5%.",style=MaterialTheme.typography.bodySmall)
            PdfCropBoundary("Левая граница",draft.left){draft=draft.withLeft(it)}
            PdfCropBoundary("Правая граница",draft.right){draft=draft.withRight(it)}
            Text("Для всех страниц текущего просмотра. Исходный PDF не меняется.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    },confirmButton={PrimaryAction(enabled=authorized(),onClick={if(authorized())onApply(draft)}){Text("Применить")}},
    dismissButton={SecondaryAction(onClick=onClose){Text("Отмена")}})
}

@Composable
private fun PdfCropBoundary(label:String,value:Float,onValue:(Float)->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text("$label: "+java.lang.String.format(java.util.Locale.forLanguageTag("ru"),"%.1f%%",value*100f),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        IconButton(onClick={onValue((value-.005f).coerceAtLeast(0f))}){Icon(Icons.Outlined.Remove,"$label: левее на 0,5%")}
        IconButton(onClick={onValue((value+.005f).coerceAtMost(1f))}){Icon(Icons.Outlined.Add,"$label: правее на 0,5%")}
    }
    AppSlider(value=value,onValueChange=onValue,valueRange=0f..1f,modifier=Modifier.fillMaxWidth())
}
