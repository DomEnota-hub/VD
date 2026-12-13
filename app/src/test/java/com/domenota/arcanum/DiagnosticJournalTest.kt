package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiagnosticJournalTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun typedRoundTripAndMalformedRows() {
        val row = DiagnosticEntry(123, DiagnosticArea.MOVE, DiagnosticEvent.MOVE_RESULT,
            java.util.UUID.randomUUID(), 1, 21, 1000)
        assertEquals(row, DiagnosticEntry.decode(row.encode()))
        assertNull(DiagnosticEntry.decode("file:///private/secret.mp4"))
        assertNull(DiagnosticEntry.decode("123\tMOVE\tUNKNOWN\t-\t-\t-\t-"))
    }

    @Test fun rotationAndCrashSurviveReopen() {
        val dir = folder.newFolder()
        val disk = DiagnosticDisk(dir, 256)
        repeat(50) { disk.append(DiagnosticEntry(it.toLong(), DiagnosticArea.IMPORT, DiagnosticEvent.COPY_VERIFIED)) }
        disk.markCrash(99L)
        val restored = DiagnosticDisk(dir, 256).snapshot()
        assertTrue(restored.any { it.time == 49L })
        assertTrue(restored.any { it.event == DiagnosticEvent.PROCESS_CRASH })
        assertFalse(restored.any { it.time == 0L })
        assertTrue(dir.listFiles()!!.all { it.length() <= 256L })
        disk.clear()
        assertTrue(DiagnosticDisk(dir, 256).snapshot().isEmpty())
    }

    @Test fun verbosePreferencePersists() {
        val dir = folder.newFolder()
        val disk = DiagnosticDisk(dir)
        assertFalse(disk.readExtended())
        disk.writeExtended(true)
        assertTrue(DiagnosticDisk(dir).readExtended())
        disk.writeExtended(false)
        assertFalse(DiagnosticDisk(dir).readExtended())
    }
    @Test fun mixedVersionsAndLegacyRowsRemainDistinct(){
        val disk=DiagnosticDisk(folder.newFolder())
        val old=DiagnosticVersion("1.1.10",33,"a".repeat(40))
        val next=DiagnosticVersion("1.1.11",34,"b".repeat(40))
        assertNull(disk.noteVersion(old))
        assertEquals(old,disk.noteVersion(old))
        assertEquals(old,disk.noteVersion(next))
        val legacy=DiagnosticEntry.decode("123\tIMPORT\tCOPY_VERIFIED\t-\t1\t1\t10")!!
        assertNull(legacy.version)
        disk.append(legacy)
        disk.append(legacy.copy(time=124,version=old))
        disk.append(legacy.copy(time=125,version=next))
        disk.markCrash(126,next)
        assertEquals(listOf(null,old,next,next),disk.snapshot().map{it.version})
        assertEquals(next,disk.noteVersion(next))
        assertNull(DiagnosticEntry.decode("123\tIMPORT\tCOPY_VERIFIED\t-\t1\t1\t10\tfile:///private\t33\ta"))
    }

    @Test fun journalStampsEventsAndRecordsBuildTransition(){
        val disk=DiagnosticDisk(folder.newFolder())
        val old=DiagnosticVersion("1.1.10",33,"a".repeat(40))
        val next=DiagnosticVersion("1.1.11",34,"b".repeat(40))
        disk.noteVersion(old)
        val journal=DiagnosticJournal(disk,next)
        journal.startProcess()
        journal.record(DiagnosticArea.IMPORT,DiagnosticEvent.COPY_VERIFIED,value=123)
        val deadline=System.nanoTime()+5_000_000_000L
        while(disk.snapshot().none{it.event==DiagnosticEvent.COPY_VERIFIED} && System.nanoTime()<deadline)Thread.sleep(10)
        val rows=disk.snapshot()
        assertTrue(rows.any{it.event==DiagnosticEvent.APP_VERSION_CHANGED && it.value==33L && it.total==34L})
        assertTrue(rows.any{it.event==DiagnosticEvent.COPY_VERIFIED})
        assertTrue(rows.all{it.version==next})
    }

}
