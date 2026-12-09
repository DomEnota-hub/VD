package com.domenota.arcanum

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class PdfCropRoutingUiTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun sameBitmapSwitchingCoverAndReadingRoutesRealDragToCorrectDraft(){
        val bitmap=Bitmap.createBitmap(200,300,Bitmap.Config.ARGB_8888)
        val reading=PdfEditorCropTarget(PdfEditorCropKind.READING,0,0,0)
        val cover=PdfEditorCropTarget(PdfEditorCropKind.COVER,0,0,1)
        val initial=PdfEditorCropDraft(mapOf(0 to PdfCrop(top=.1f)),null)
        var current by mutableStateOf(reading)
        var draft by mutableStateOf(initial)
        compose.setContent {
            MaterialTheme {
                Column {
                    TextButton(onClick={current=cover}){Text("Обложка")}
                    TextButton(onClick={current=reading.copy(epoch=2)}){Text("Обрезка")}
                    // Deliberately keep the same Canvas composition and bitmap:
                    // its pointer input key must change with the destination.
                    PdfCropCanvas(bitmap,current,draft.area(current),true,
                        Modifier.size(300.dp,400.dp).testTag("crop_canvas"),
                        onChange={event,next->draft=draft.apply(current,event,next,3)})
                }
            }
        }
        compose.onNodeWithText("Обложка").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("crop_canvas").performTouchInput{
            val g=requireNotNull(pdfCropPreviewBounds(width.toFloat(),height.toFloat(),2f/3f,24.dp.toPx()))
            val bottom=Offset(g.x+g.width/2f,g.y+g.height)
            swipe(bottom,bottom-Offset(0f,g.height*.2f),250L)
        }
        compose.runOnIdle{
            assertEquals(initial.crops,draft.crops)
            assertNotNull(draft.cover)
            assertTrue(draft.cover!!.crop.bottom<.9f)
            assertEquals(draft.cover!!.crop,draft.area(current))
        }
        var savedCover:PdfCoverSpec?=null
        compose.runOnIdle{savedCover=draft.cover}
        compose.onNodeWithText("Обрезка").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("crop_canvas").performTouchInput{
            val g=requireNotNull(pdfCropPreviewBounds(width.toFloat(),height.toFloat(),2f/3f,24.dp.toPx()))
            val bottom=Offset(g.x+g.width/2f,g.y+g.height)
            swipe(bottom,bottom-Offset(0f,g.height*.15f),250L)
        }
        compose.runOnIdle{
            assertEquals(savedCover,draft.cover)
            assertTrue(draft.crops.getValue(0).bottom<.95f)
            assertEquals(.1f,draft.crops.getValue(0).top,.0001f)
        }
    }
}
