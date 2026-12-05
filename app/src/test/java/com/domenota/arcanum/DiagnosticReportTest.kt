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
}
