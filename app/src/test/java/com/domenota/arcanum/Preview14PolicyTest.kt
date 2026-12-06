package com.domenota.arcanum

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.MediaEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class Preview14PolicyTest {
    @Test fun navigationStateIsIndependentAndAnchorsFollowStableIdentity(){
        val memory=NavigationMemory()
        memory.state("TAGS/list"){ViewportAnchor("b",1,14)}.value=ViewportAnchor("c",2,18)
        assertEquals(ViewportAnchor("c",2,18),memory.state("TAGS/list"){ViewportAnchor()}.value)
        assertEquals(ViewportAnchor(),memory.state("PEOPLE/list"){ViewportAnchor()}.value)
        assertEquals(1,ViewportAnchor("c",2,18).resolve(listOf("a","c","b")))
        assertEquals(1,ViewportAnchor("missing",7,18).resolve(listOf("a","b")))
        assertEquals(0,ViewportAnchor("missing",7,18).resolve(emptyList()))
    }

    @Test fun preparedPreviewsArePrivateSeparateAndExplicitlyClearable()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val item=MediaEntity("prepared-test","VIDEO","v.bin","Video","v.mp4","video/mp4",100,1,sha256="a".repeat(64))
        val plan=encodeVideoPlan(item,120000L,sampleVideoIntervals(120000L,Random(2)))
        val planned=item.copy(previewPlan=plan)
        val name="${videoDigest(item.id)}-${videoDigest(plan)}.mp4"
        val durable=File(preparedPreviewDirectory(context),name)
        val cache=File(videoDerivedDirectory(context,true),name)
        val original=File(context.filesDir,"original-preview-test.bin")
        try{
            durable.writeBytes(byteArrayOf(1,2,3))
            cache.writeBytes(byteArrayOf(4,5))
            original.writeBytes(byteArrayOf(6,7))
            assertTrue(durable.canonicalPath.startsWith(context.filesDir.canonicalPath+"/"))
            assertTrue(VideoPreviewStore.prepared(context,planned){true})
            assertFalse(VideoPreviewStore.prepared(context,planned.copy(sha256="b".repeat(64))){true})
            VideoPreviewStore.clear(context){true}
            assertTrue(durable.exists())
            assertTrue(original.exists())
            assertEquals(3L,VideoPreviewStore.preparedBytes(context){true})
            VideoPreviewStore.clearPrepared(context){true}
            assertFalse(durable.exists())
            assertArrayEquals(byteArrayOf(6,7),original.readBytes())
            durable.writeBytes(byteArrayOf(9))
            VideoPresentationStore.remove(context,item.id){true}
            assertFalse(durable.exists())
            assertTrue(original.exists())
        }finally{durable.delete();cache.delete();original.delete()}
    }
}
