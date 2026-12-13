package com.domenota.arcanum

import android.content.Context
import androidx.room.Room
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class VideoIntegrityTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun row(id:String="sample",size:Long=3L,sha:String?="a".repeat(64),kind:String="VIDEO")=
        MediaEntity(id,kind,id+".bin","Sample","sample.mp4","video/mp4",size,0L,sha256=sha)

    @Test fun fingerprintAndEarlyEndAreConservative(){
        assertEquals(IntegrityCode.EMPTY,integrityHashStatus(3,0,"a","a"))
        assertEquals(IntegrityCode.SIZE_MISMATCH,integrityHashStatus(3,2,"a","a"))
        assertEquals(IntegrityCode.HASH_MISMATCH,integrityHashStatus(3,3,"a","b"))
        assertEquals(IntegrityCode.NO_HASH,integrityHashStatus(3,3,null,"b"))
        assertEquals(IntegrityCode.OK,integrityHashStatus(3,3,"a","a"))
        assertTrue(integrityEarlyEnd(60_000_000,0,20_000_000))
        assertFalse(integrityEarlyEnd(60_000_000,0,59_000_000))
        assertFalse(integrityEarlyEnd(0,0,0))
    }
    @Test fun exactPermitAndPauseDoNotAllowOverlappingWorkers(){
        var now=100L
        val runtime=IntegrityRuntime{now}
        val plan=IntegrityPlan.create(IntegrityLevel.DEEP,listOf("a","b"),false)
        assertNull(runtime.issue(plan,false){false})
        val token=checkNotNull(runtime.issue(plan,false){true})
        assertNull(runtime.issue(plan,false){true})
        assertNull(runtime.take("unrelated"))
        assertEquals(plan,runtime.take(token)?.first)
        assertNull(runtime.take(token))
        assertTrue(runtime.allowed(token))
        runtime.pause()
        assertFalse(runtime.allowed(token))
        assertNull(runtime.issue(plan,true){true})
        runtime.finish(token)
        val next=checkNotNull(runtime.issue(plan,true){true})
        assertEquals(plan,runtime.take(next)?.first)
        runtime.finish(token)
        assertTrue(runtime.allowed(next))
        runtime.finish(next)
        val stale=checkNotNull(runtime.issue(plan,true){true})
        now+=61_000
        assertNull(runtime.take(stale))
        assertFalse(runtime.busy())
    }
    @Test fun checkpointRetainsCompletedResultAndRemainingSelection(){
        context.getSharedPreferences("video_integrity_v1",Context.MODE_PRIVATE).edit().clear().commit()
        val store=IntegrityStore(context)
        val plan=IntegrityPlan.create(IntegrityLevel.DEEP,listOf("a","b","a"),false)
        store.begin(plan)
        val a=row("a")
        val verdict=IntegrityResult(a.storageName,a.sha256,a.sizeBytes,IntegrityStamp(3,42),IntegrityLevel.DEEP,IntegrityStatus.OK,IntegrityCode.OK)
        val next=store.complete(plan,"a",verdict)
        val reopened=IntegrityStore(context)
        assertEquals(next,reopened.plan())
        assertEquals(listOf("b"),next.remaining)
        assertEquals(verdict,reopened.result("a"))
        assertTrue(verdict.matches(a,IntegrityStamp(3,42)))
        assertFalse(verdict.matches(a,IntegrityStamp(3,43)))
        assertFalse(verdict.matches(a.copy(sha256="b".repeat(64))))
        assertTrue(verdict.covers(IntegrityLevel.QUICK))
        reopened.complete(next,"b",null)
        assertNull(reopened.plan())
        assertEquals(verdict,reopened.result("a"))
    }
    @Test fun missingEmptyAndWrongHashNeverModifyBytes()=runBlocking {
        val scanner=VideoIntegrityScanner(context)
        val sample=row("integrity-test")
        val file=PrivateFileStore(context).fileByStorageName(sample.storageName)
        try{
            file.delete()
            assertEquals(IntegrityCode.MISSING,scanner.check(sample,IntegrityLevel.DEEP,{}).code)
            file.writeBytes(byteArrayOf())
            assertEquals(IntegrityCode.EMPTY,scanner.check(sample,IntegrityLevel.DEEP,{}).code)
            val bytes=byteArrayOf(1,2,3)
            file.writeBytes(bytes)
            assertEquals(IntegrityCode.HASH_MISMATCH,scanner.check(sample,IntegrityLevel.DEEP,{}).code)
            assertArrayEquals(bytes,file.readBytes())
            try{
                scanner.check(sample,IntegrityLevel.QUICK,{throw CancellationException("paused")})
                fail("Revoked scanner must not continue")
            }catch(_:CancellationException){}
        }finally{file.delete()}
    }
    @Test fun onlyActiveVideosIncludingLegacyRowsAreCandidates()=runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,CatalogDatabase::class.java).build()
        try{
            val dao=db.mediaDao()
            dao.insert(row("active"))
            dao.insert(row("legacy",sha=null))
            dao.insert(row("trash").copy(trashedAt=1L))
            dao.insert(row("image",kind="IMAGE"))
            assertEquals(listOf("active","legacy"),dao.integrityCandidates().map{it.id})
            assertNull(dao.integrityCandidate("trash"))
            assertNull(dao.integrityCandidate("image"))
        }finally{db.close()}
    }
}
