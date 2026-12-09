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
}
