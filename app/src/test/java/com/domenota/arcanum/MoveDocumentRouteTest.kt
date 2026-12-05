package com.domenota.arcanum

import android.provider.DocumentsContract
import org.junit.Assert.*
import org.junit.Test

class MoveDocumentRouteTest {
    @Test fun onlyOriginalSystemAuthoritiesMayBatch() {
        assertTrue(automaticMoveDocumentAuthority("com.android.externalstorage.documents"))
        assertTrue(automaticMoveDocumentAuthority("com.android.providers.downloads.documents"))
        assertTrue(automaticMoveDocumentAuthority("com.android.providers.media.documents"))
        assertFalse(automaticMoveDocumentAuthority("com.example.cloud.documents"))
        assertFalse(automaticMoveDocumentAuthority("com.android.externalstorage.documents.fake"))
        assertFalse(automaticMoveDocumentAuthority(null))
    }

    @Test fun thirdPartyProviderRequiresCompletePlatformContract() {
        val p="android.permission.MANAGE_DOCUMENTS"
        assertTrue(documentProviderHasContract(true,true,p,p))
        assertFalse(documentProviderHasContract(false,true,p,p))
        assertFalse(documentProviderHasContract(true,false,p,p))
        assertFalse(documentProviderHasContract(true,true,p,null))
        assertFalse(documentProviderHasContract(true,true,"other",p))
    }

    @Test fun rejectUnverifiedDocumentMetadata() {
        val d=DocumentsContract.Document.FLAG_SUPPORTS_DELETE
        val v=DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT
        fun eligible(actual:String="id",size:Long=42,mime:String="image/jpeg",modified:Long=100,flags:Int=d)=
            documentMoveMetadataEligible("id",actual,size,mime,modified,flags)
        assertTrue(eligible())
        assertFalse(eligible(actual="another"))
        assertFalse(eligible(size=-1))
        assertFalse(eligible(modified=0))
        assertFalse(eligible(mime="vnd.android.document/directory"))
        assertFalse(eligible(flags=0))
        assertFalse(eligible(flags=d or v))
    }
}
