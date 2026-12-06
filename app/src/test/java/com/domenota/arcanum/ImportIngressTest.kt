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

    @Test fun additionalPickerIsBoundToCurrentDocumentDraftAndCancelKeepsIt() {
        val inbox = ImportInbox()
        assertTrue(inbox.offerDocuments(Intent().setData(a)))
        val request = inbox.authorizedRequest { true }!!
        assertFalse(inbox.beginAdditionalDocuments(request.id) { false })
        assertTrue(inbox.beginAdditionalDocuments(request.id) { true })
        assertFalse(inbox.beginAdditionalDocuments(request.id) { true })
        assertTrue(inbox.finishAdditionalDocuments(null))
        assertEquals(0, request.revision)
        assertTrue(inbox.beginAdditionalDocuments(request.id) { true })
        assertTrue(inbox.finishAdditionalDocuments(Intent().setData(b)))
        assertSame(request, inbox.authorizedRequest { true })
        assertEquals(1, request.revision)
        assertTrue(inbox.beginAdditionalDocuments(request.id) { true })
        assertTrue(inbox.consume(request.id))
        assertTrue(inbox.offerDocuments(Intent().setData(a)))
        assertFalse(inbox.finishAdditionalDocuments(Intent().setData(b)))
        assertEquals(0, inbox.authorizedRequest { true }!!.revision)
    }

    @Test fun documentExclusionAndReselectionKeepGrantFlagsScopedToEachPayload() {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        val request = IncomingImport(IncomingImportKind.DOCUMENTS, Intent().setData(a).addFlags(flags))
        request.appendDocuments(Intent().setData(b).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        assertEquals(setOf(a.toString()), request.offeredMoveWrites { true })
        request.excludeDocument(a.toString()) { false }
        assertEquals(setOf(a.toString()), request.offeredMoveWrites { true })
        request.excludeDocument(a.toString()) { true }
        assertTrue(request.offeredMoveWrites { true }.isEmpty())
        request.appendDocuments(Intent().setData(a).addFlags(flags))
        assertEquals(setOf(a.toString()), request.offeredMoveWrites { true })
        assertTrue(request.offeredMoveWrites { false }.isEmpty())
    }

    @Test fun documentSelectionsDeduplicateAndRetainValidFiles() {
        val first = ImportSource(a.toString(), "a.jpg", "image/jpeg", 10, SourceKind.IMAGE)
        val second = ImportSource(b.toString(), "b.mp4", "video/mp4", 20, SourceKind.VIDEO)
        val result = combineDocumentSelections(listOf(
            DocumentSelection(listOf(first), emptyList()),
            DocumentSelection(listOf(first, second), listOf(RejectedSource(a.toString(), SourceRejection.READ_PERMISSION)))
        ))
        assertEquals(listOf(first, second), result.accepted)
        assertTrue(result.rejected.isEmpty())
        assertEquals(30L, summarizeSources(result.accepted).knownBytes)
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
