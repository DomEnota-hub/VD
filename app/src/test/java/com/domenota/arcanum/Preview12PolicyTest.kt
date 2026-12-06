package com.domenota.arcanum

import com.domenota.arcanum.database.MediaEntity
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class Preview12PolicyTest {
    @Test fun fragmentLengthsAndBounds(){
        for((duration,count,length) in listOf(
            Triple(4000L,1,4000L),Triple(4001L,2,2000L),Triple(15000L,2,2000L),
            Triple(15001L,3,2000L),Triple(60000L,3,2000L),Triple(60001L,4,3000L),
            Triple(300000L,4,3000L),Triple(300001L,5,3000L),Triple(1800000L,5,3000L),
            Triple(1800001L,6,3000L))){
            val intervals=sampleVideoIntervals(duration,Random(9))
            assertEquals(count,intervals.size)
            assertTrue(intervals.all{it.lengthMs==length && it.startMs>=0 && it.startMs+it.lengthMs<=duration})
            assertTrue(intervals.zipWithNext().all{(a,b)->a.startMs+a.lengthMs<=b.startMs})
        }
    }
    @Test fun savedPlanReusedAndBoundToSource(){
        val item=MediaEntity("v","VIDEO","v.bin","Video","v.mp4","video/mp4",100,1,sha256="a".repeat(64))
        val plan=sampleVideoIntervals(120000L,Random(2))
        val encoded=encodeVideoPlan(item,120000L,plan)
        assertEquals(plan,decodeVideoPlan(item,120000L,encoded))
        assertNull(decodeVideoPlan(item.copy(sha256="b".repeat(64)),120000L,encoded))
        assertNull(decodeVideoPlan(item,1L,encoded))
    }
    @Test fun swipeRequiresHorizontalIntent(){
        assertFalse(videoPreviewSwipe(20f,0f,300f,24f))
        assertFalse(videoPreviewSwipe(100f,100f,300f,24f))
        assertTrue(videoPreviewSwipe(-60f,10f,300f,24f))
        assertEquals(GalleryHorizontalMode.SEEK,VideoGesturePolicy.galleryHorizontalMode(230f,400f,true))
        assertEquals(GalleryHorizontalMode.SWITCH_VIDEO,VideoGesturePolicy.galleryHorizontalMode(100f,400f,true))
        assertEquals(GalleryHorizontalMode.NONE,VideoGesturePolicy.galleryHorizontalMode(100f,400f,false))
        assertNull(VideoGesturePolicy.gallerySwipeDirection(35f,300f,24f))
        assertEquals(1,VideoGesturePolicy.gallerySwipeDirection(-80f,300f,24f))
    }
    @Test fun navigationAndThumbnailBounds(){
        assertEquals(0,galleryRank(0f,1000))
        assertEquals(999,galleryRank(1f,1000))
        assertEquals(500,galleryRank(.5f,1000))
        assertEquals(0,galleryRank(1f,0))
        assertEquals(384,galleryThumbnailBucket(350))
        assertEquals(640,galleryThumbnailBucket(1200))
    }
}
