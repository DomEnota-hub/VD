package com.domenota.arcanum

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import com.domenota.arcanum.database.ImportItemEntity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26,35])
class ImportRegrantTest {
    private val item = ImportItemEntity("i","b",0,"content://test/a","a.pdf",
        "application/pdf","PDF",9,state="FAILED",errorCode="SOURCE_PERMISSION")
    private val source = ImportSource(item.sourceUri,"a.pdf","application/pdf",9,SourceKind.PDF)

    @Test fun exactUriOnlyNotAnAliasOrAdditionalSelection() {
        val selected = Intent().apply { data = Uri.parse(item.sourceUri) }
        assertTrue(regrantMatchesUri(item, selected))
        assertFalse(regrantMatchesUri(item, Intent().apply { data = Uri.parse("content://other/a") }))
        selected.clipData = ClipData.newRawUri("other", Uri.parse("content://test/b"))
        assertFalse(regrantMatchesUri(item, selected))
        assertTrue(regrantMatchesMetadata(item, source))
        assertFalse(regrantMatchesMetadata(item, source.copy(size = 10)))
        assertFalse(regrantMatchesMetadata(item, source.copy(size = null)))
    }

    @Test fun inboxRetainsOneOpaqueResultWithoutRetryingOrReplacingIt() {
        val inbox = ImportRegrantInbox()
        assertFalse(inbox.begin(item.copy(state="COMPLETED")))
        assertTrue(inbox.begin(item))
        assertFalse(inbox.begin(item.copy(id="other")))
        assertNull(inbox.ready)
        inbox.receive(Intent().apply { data = Uri.parse(item.sourceUri) })
        assertEquals(item, inbox.ready!!.item)
        assertFalse(inbox.begin(item))
        inbox.clear()
        assertNull(inbox.ready)
        assertTrue(inbox.begin(item))
        inbox.receive(null)
        assertNull(inbox.ready)
    }
}
