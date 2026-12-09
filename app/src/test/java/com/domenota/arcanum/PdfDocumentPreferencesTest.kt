package com.domenota.arcanum
import com.domenota.arcanum.database.PdfDocumentPresentation
import org.junit.Assert.*
import org.junit.Test
class PdfDocumentPreferencesTest{
    @Test fun overridesAreIndependent(){
        val defaults=PdfDocumentPresentation(false,false,0,false)
        val saved=PdfDocumentPresentation(true,true,90,true)
        assertEquals(defaults,PdfRememberPolicy().restore(null,defaults))
        assertEquals(saved,PdfRememberPolicy().restore(saved,defaults))
        assertEquals(defaults,PdfRememberPolicy(enabled=false).restore(saved,defaults))
        val policy=PdfRememberPolicy(direction=false,night=false)
        assertEquals(PdfDocumentPresentation(false,false,90,true),policy.restore(saved,defaults))
        assertEquals(PdfDocumentPresentation(true,true,0,false),policy.merge(saved,defaults))
        assertNull(PdfRememberPolicy(enabled=false).merge(saved,defaults))
        assertEquals(saved,PdfDocumentPresentation.decode(saved.encode()))
        assertNull(PdfDocumentPresentation.decode("1:0:1:45:0"))
    }
    @Test fun coverOnlyNeverReanchorsAndReadingEditsPreserveAnchor(){
        assertNull(pdfEditAnchor(70,20,.43f,setOf(2),setOf(2),PdfCrop(),PdfCrop()))
        assertEquals(PdfEditAnchor(20,.43f),pdfEditAnchor(70,20,.43f,emptySet(),setOf(2),PdfCrop(),PdfCrop()))
        assertEquals(PdfEditAnchor(21,0f),pdfEditAnchor(70,20,.43f,emptySet(),setOf(20),PdfCrop(),PdfCrop()))
        assertEquals(PdfEditAnchor(20,.43f),pdfEditAnchor(70,20,.43f,emptySet(),emptySet(),PdfCrop(),PdfCrop(left=.1f)))
    }
}
