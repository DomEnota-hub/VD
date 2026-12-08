package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test

class PdfViewportTest {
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
