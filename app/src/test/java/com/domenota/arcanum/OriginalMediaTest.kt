package com.domenota.arcanum

import android.net.Uri
import android.provider.MediaStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class OriginalMediaTest {
    @Test fun onlyExactMediaItemWithOptionalConsentUsesOriginal() {
        val image="content://media/external_primary/images/media/17"
        val video="content://media/external_primary/video/media/18"
        for(source in listOf(image,video)) {
            assertEquals(source,originalReadUri(source,28,true))
            assertEquals(source,originalReadUri(source,35,false))
            assertEquals(MediaStore.setRequireOriginal(Uri.parse(source)).toString(),originalReadUri(source,35,true))
            assertNotEquals(source,originalReadUri(source,35,true))
        }
        for(source in listOf("content://fixture/images/media/17","content://media/external_primary/images/media",
            "content://media/external_primary/images/media/-1","content://media/external_primary/images/media/17?other=1",
            "content://com.android.externalstorage.documents/document/primary%3Aa.jpg")) {
            assertEquals(source,originalReadUri(source,35,true))
        }
    }
}
