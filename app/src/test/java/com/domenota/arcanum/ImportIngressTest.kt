package com.domenota.arcanum

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ImportIngressTest {
    private val a = Uri.parse("content://test/a")
    private val b = Uri.parse("content://test/b")

    @Test fun shareSingleExtractsStreamWithoutImportingText() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_STREAM, a)
            putExtra(Intent.EXTRA_TEXT, "https://example.invalid/a")
            clipData = ClipData.newRawUri("a", a)
        }
        assertEquals(listOf(a), shareResultUris(intent))
        val text = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "content://test/a")
        assertTrue(shareResultUris(text).isEmpty())
    }

    @Test fun shareMultipleDeduplicatesAcrossExtrasAndClipData() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(a, b, a))
            clipData = ClipData.newRawUri("a", a)
        }
        assertEquals(listOf(a, b), shareResultUris(intent))
    }

    @Test fun ambiguousSingleShareAndUnsupportedActionFailClosed() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_STREAM, a)
            clipData = ClipData.newRawUri("b", b)
        }
        assertTrue(runCatching { shareResultUris(intent) }.isFailure)
        assertTrue(runCatching { shareResultUris(Intent(Intent.ACTION_VIEW, a)) }.isFailure)
    }

    @Test fun inboxRetainsOneOpaqueRequestUntilAuthorizedAndConsumed() {
        val inbox = ImportInbox()
        assertFalse(inbox.offerShare(Intent(Intent.ACTION_VIEW, a)))
        assertTrue(inbox.offerShare(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, a)))
        assertTrue(inbox.hasPending)
        assertNull(inbox.authorizedRequest { false })
        assertFalse(inbox.offerDocuments(Intent().setData(b)))
        val request = inbox.authorizedRequest { true }!!
        assertEquals(IncomingImportKind.SHARE, request.kind)
        assertFalse(inbox.consume("wrong-id"))
        assertTrue(inbox.consume(request.id))
        assertFalse(inbox.consume(request.id))
        assertFalse(inbox.hasPending)
        assertTrue(inbox.offerDocuments(Intent().setData(b)))
        assertEquals(IncomingImportKind.DOCUMENTS, inbox.authorizedRequest { true }!!.kind)
    }

    @Test fun lockedRequestCannotResolveProviderMetadata() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inbox = ImportInbox()
        inbox.offerShare(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, a))
        val request = inbox.authorizedRequest { true }!!
        assertTrue(runCatching { request.resolve(DocumentSources(context) { false }) }
            .exceptionOrNull() is ImportAccessDenied)
    }
}
