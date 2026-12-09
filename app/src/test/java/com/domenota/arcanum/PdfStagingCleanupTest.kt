package com.domenota.arcanum

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfStagingCleanupTest {
    @get:Rule val folder=TemporaryFolder()

    @Test fun onlyKnownGeneratedWorkspaceContentsAreRemoved(){
        val root=folder.newFolder("pdf-edit-stage").canonicalFile
        val abandoned=File(root,"edit-123").apply{check(mkdir())}
        listOf("source-0.pdf","candidate.pdf","PDFBox12345.tmp").forEach{File(abandoned,it).writeText("temporary")}
        val unknown=File(root,"edit-456").apply{check(mkdir())}
        val unknownFile=File(unknown,"unrecognized").apply{writeText("keep")}
        val unknownSnapshot=File(unknown,"source-0.pdf").apply{writeText("keep")}
        val outside=folder.newFile("original.bin").apply{writeText("original")}
        val unexpected=File(root,"unexpected").apply{writeText("keep")}
        cleanupPdfEditStages(root)
        assertFalse(abandoned.exists())
        assertTrue(unknownFile.isFile)
        assertTrue(unknownSnapshot.isFile)
        assertTrue(unexpected.isFile)
        assertEquals("original",outside.readText())
        cleanupPdfEditStages(root)
        assertTrue(unknownFile.isFile)
    }
}
