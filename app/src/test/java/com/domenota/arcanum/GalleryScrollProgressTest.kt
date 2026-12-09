package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test

class GalleryScrollProgressTest {
    @Test fun followsFingerWithinRowWithoutDatabaseRank(){
        val values=(0..100 step 10).map{galleryScrollProgress(1000,120,it,100,3,true,true)}
        assertTrue(values.zipWithNext().all{(a,b)->b>a})
        assertEquals(120f/999f,values.first(),.00001f)
        assertEquals(123f/999f,values.last(),.00001f)
    }
    @Test fun absoluteRankSurvivesDroppedPagingWindows(){
        assertEquals(700f/999f,galleryScrollProgress(1000,700,0,100,2,true,true),.00001f)
        assertEquals(0f,galleryScrollProgress(1000,0,0,100,2,true,false),0f)
        assertEquals(1f,galleryScrollProgress(1000,990,0,100,2,false,true),0f)
        assertEquals(0f,galleryScrollProgress(1,0,0,100,2,false,false),0f)
    }
}
