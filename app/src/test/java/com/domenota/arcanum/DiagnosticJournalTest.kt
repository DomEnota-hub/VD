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
}
