package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class DiagnosticReportTest {
    @Test fun formatsContainBuildAndTypedEventsOnly() {
        val build=DiagnosticBuild("0.1.0",9,"a".repeat(40),35,"Model \"A\"")
        val events=listOf(DiagnosticEntry(123,DiagnosticArea.MOVE,DiagnosticEvent.MOVE_RESULT,
            value=1,total=21,durationMs=1000))
        val json=diagnosticReport(DiagnosticFormat.JSON,build,events,2)
        assertTrue(json.contains("\"versionCode\":9"))
        assertTrue(json.contains("\"model\":\"Model \\\"A\\\"\""))
        assertTrue(json.contains("\"event\":\"MOVE_RESULT\""))
        assertTrue(json.contains("\"operation\":null"))
        val md=diagnosticReport(DiagnosticFormat.MARKDOWN,build,events,2)
        assertTrue(md.contains("| 123 | MOVE | MOVE_RESULT | INFO | - | 1 | 21 | 1000 |"))
        assertFalse(md.contains("content://"))
    }
    @Test fun exportNamesAndRowsDistinguishRecordingBuildFromExportBuild(){
        val build=DiagnosticBuild("1.1.11",34,"b".repeat(40),36,"Model")
        val version=DiagnosticVersion("1.1.10",33,"a".repeat(40))
        val row=DiagnosticEntry(123,DiagnosticArea.IMPORT,DiagnosticEvent.COPY_VERIFIED,version=version)
        val rows=listOf(row,row.copy(time=124,version=null))
        val json=diagnosticReport(DiagnosticFormat.JSON,build,rows,0)
        assertTrue(json.contains("\"schema\":3"))
        assertTrue(json.contains("\"version\":\"1.1.10\",\"versionCode\":33"))
        assertTrue(json.contains("\"version\":null,\"versionCode\":null"))
        val md=diagnosticReport(DiagnosticFormat.MARKDOWN,build,rows,0)
        assertTrue(md.contains("Версия при экспорте: 1.1.11 (34)"))
        assertTrue(md.contains("1.1.10 | 33 |"))
        assertTrue(md.contains("Неизвестна | - | - |"))
        for(format in DiagnosticFormat.entries){
            val name=diagnosticFileName(format,"1.1.10",123)
            assertTrue(name.startsWith("Arcanum_1.1.10_"))
            assertTrue(name.endsWith("."+format.extension))
            assertFalse(name.contains("/"))
            assertNotEquals(name,diagnosticFileName(format,"1.1.11",123))
        }
    }

}
