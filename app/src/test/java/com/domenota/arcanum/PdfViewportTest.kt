package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test

class PdfViewportTest {
    @Test fun hiddenPagesKeepOriginalNumbersAndNeverLeaveEmptyDocument(){
        assertEquals(listOf(0,2,4),pdfVisiblePages(5,setOf(1,3)))
        assertEquals(1,pdfVisibleIndex(listOf(0,2,4),1))
        assertEquals(2,pdfVisibleIndex(listOf(0,2,4),4))
        assertEquals(0,pdfVisibleIndex(listOf(1,2),0))
        assertEquals(1,pdfVisibleIndex(listOf(1,2),9))
        assertEquals(listOf(0,1),pdfVisiblePages(2,setOf(0,1)))
        assertEquals(.495f,PdfCrop(.5f,1f).withLeft(.495f).left,.0001f)
        assertEquals(.505f,PdfCrop(0f,.5f).withRight(.505f).right,.0001f)
    }
    @Test fun verticalCropReallyReducesScrollHeightAndPreservesOriginalCoordinates(){
        val crop=PdfCrop(top=.1f,bottom=.4f)
        val aspect=pdfReadingAspect(.5f,1f,crop)
        val h=400f/aspect
        assertEquals(240f,h,.01f)
        val g=pdfPageGeometry(400f,h,.5f,1f,crop,0f,0f,true)
        assertEquals(800f,g.height,.01f)
        assertEquals(-80f,g.top,.01f)
        assertEquals(0f,g.cropTop,.01f)
        assertEquals(240f,g.cropBottom,.01f)
        assertEquals(.2f,PdfCrop().withBottom(.01f).bottom,.001f)
    }
    @Test fun batchCropPreservesUnselectedAndResetsOnlyTargets(){
        val old=PdfCrop(.1f,.8f)
        val next=PdfCrop(.2f,.9f)
        assertEquals(mapOf(0 to old,1 to next,3 to next),applyPdfCrop(mapOf(0 to old,1 to old),setOf(1,3),next,4))
        assertEquals(mapOf(0 to old),applyPdfCrop(mapOf(0 to old,1 to old),setOf(1),PdfCrop(),4))
        assertEquals(setOf(0,2,3,4),pdfPageRange("1,3-5",5))
        assertNull(pdfPageRange("1-6",5))
    }
    @Test fun handleAndCoverCoordinates(){
        val c=PdfCrop(.25f,.75f,.25f,.75f)
        assertEquals(PdfCropHandle.TOP_LEFT,pdfCropHandle(c,400f,600f,88f,140f,24f))
        assertEquals(PdfCropHandle.RIGHT,pdfCropHandle(c,400f,600f,319f,300f,24f))
        assertNull(pdfCropHandle(c,400f,600f,200f,300f,24f))
        val moved=c.drag(PdfCropHandle.TOP_LEFT,-.1f,-.1f)
        assertEquals(.15f,moved.left,.0001f);assertEquals(.15f,moved.top,.0001f)
        val rotated=moved.rotated(90).rotated(-90)
        assertEquals(moved.left,rotated.left,.0001f);assertEquals(moved.top,rotated.top,.0001f)
        assertEquals(PdfCoverSpec(2,c),PdfCoverSpec.decode(PdfCoverSpec(2,c).encode()))
    }
    @Test fun bottomMidpointUsesCurrentPreviewBoundsAndRetainsOtherEdges(){
        for(height in listOf(180f,280f,460f,700f)){
            for(aspect in listOf(.5f,1f,2f)){
                val bounds=requireNotNull(pdfCropPreviewBounds(340f,height,aspect,24f))
                for(crop in listOf(PdfCrop(),PdfCrop(.4f,.6f,.2f,.8f))){
                    val x=bounds.x+bounds.width*crop.center
                    val y=bounds.y+bounds.height*crop.bottom
                    assertEquals(PdfCropHandle.BOTTOM,bounds.handle(crop,x,y,40f))
                    val moved=crop.drag(PdfCropHandle.BOTTOM,0f,-.1f)
                    assertEquals(crop.bottom-.1f,moved.bottom,.0001f)
                    assertEquals(crop.top,moved.top,.0001f)
                    assertEquals(crop.left,moved.left,.0001f)
                    assertEquals(crop.right,moved.right,.0001f)
                }
            }
        }
        val wide=requireNotNull(pdfCropPreviewBounds(400f,600f,.7f,24f))
        val crop=PdfCrop()
        assertEquals(PdfCropHandle.BOTTOM,wide.handle(crop,wide.x+wide.width/2f,wide.y+wide.height+20f,40f))
        assertEquals(PdfCropHandle.BOTTOM,wide.handle(crop,wide.x+wide.width*.7f,wide.y+wide.height-10f,40f))
        assertNull(pdfCropPreviewBounds(40f,40f,1f,24f))
    }
    @Test fun cropAndCoverOnSamePageNeverShareEditsOrAcceptStaleEvents(){
        val reading=PdfEditorCropTarget(PdfEditorCropKind.READING,0,0,0)
        val cover=PdfEditorCropTarget(PdfEditorCropKind.COVER,0,0,1)
        val original=PdfEditorCropDraft(mapOf(0 to PdfCrop(.1f,.9f)),null)
        val area=PdfCrop(top=.1f,bottom=.7f)
        assertEquals(original,original.apply(cover,reading,area,3))
        val edited=original.apply(cover,cover,area,3)
        assertEquals(original.crops,edited.crops)
        assertEquals(PdfCoverSpec(0,area),edited.cover)
        assertEquals(area,edited.area(cover))
        assertEquals(original.area(reading),edited.area(reading))
        val back=reading.copy(epoch=2)
        assertEquals(edited,edited.apply(back,cover,PdfCrop(),3))
        assertEquals(edited,edited.apply(back,reading,PdfCrop(),3))
        val next=edited.apply(back,back,PdfCrop(),3)
        assertTrue(next.crops.isEmpty())
        assertEquals(edited.cover,next.cover)
        assertEquals(edited,edited.apply(null,cover,PdfCrop(),3))
    }
    @Test fun rightHalfFitsViewportWithoutShowingLeft(){
        val g=pdfPageGeometry(400f,1200f,2f/3f,1f,PdfCrop(.5f,1f),0f,0f,true)
        assertEquals(800f,g.width,.01f);assertEquals(-400f,g.left,.01f)
        assertEquals(0f,g.cropLeft,.01f);assertEquals(400f,g.cropRight,.01f)
    }
    @Test fun verticalZoomGrowsPageAndHorizontalPanStaysInsideCrop(){
        val crop=PdfCrop(.25f,.75f)
        val a=pdfReadingAspect(.7f,2f,crop)
        for(p in listOf(-1f,0f,1f)){
            val g=pdfPageGeometry(400f,400f/a,.7f,2f,crop,p,1f,true)
            assertTrue(g.cropLeft<=.01f);assertTrue(g.cropRight>=399.99f)
            assertEquals(0f,g.rangeY,.01f)
        }
    }
    @Test fun lockKeepsLateralAlignmentAndBoundsClamp(){
        assertEquals(.5f,pdfPanX(.5f,300f,100f,200f,true),.001f)
        assertEquals(1f,pdfPanX(.5f,300f,100f,200f,false),.001f)
        assertEquals(0f,pdfPanX(.5f,300f,100f,0f,false),.001f)
        assertEquals(.8f,PdfCrop().withLeft(.95f).left,.001f)
        assertEquals(.2f,PdfCrop().withRight(.01f).right,.001f)
    }
    @Test fun singlePageFitsTheMeasuredViewportWithoutChangingItsProportions() {
        val width=812f
        val height=226f
        val crop=PdfCrop(.1f,.9f,.15f,.85f).rotated(90)
        val aspect=1.42f
        val fit=pdfPageGeometry(width,height,aspect,1f,crop,0f,0f,false)
        assertEquals(aspect,fit.width/fit.height,.001f)
        assertTrue(fit.cropLeft>=-.01f && fit.cropRight<=width+.01f)
        assertTrue(fit.cropTop>=-.01f && fit.cropBottom<=height+.01f)
        val zoomed=pdfPageGeometry(width,height,aspect,2f,crop,0f,0f,false)
        assertEquals(fit.width*2f,zoomed.width,.01f)
        assertEquals(fit.height*2f,zoomed.height,.01f)
    }
}
