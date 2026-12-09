package com.domenota.arcanum

import android.content.Context
import com.domenota.arcanum.pdf.PdfObjectWriter
import java.io.File

/** Candidate only: no user action can publish these bytes. */
internal class PdfBoxPageObjectWriter(context: Context) : PdfPageObjectWriter {
    private val app = context.applicationContext
    override suspend fun write(plan: PdfPhysicalEditPlan, snapshots: Map<String, File>,
        output: File, checkAccess: () -> Unit) {
        val sources = plan.sources()
        val byId = sources.withIndex().associate { it.value.mediaId to it.index }
        val pages = plan.pages()
        PdfObjectWriter.write(app, sources.map { snapshots.getValue(it.mediaId) }.toTypedArray(),
            sources.map { it.pageCount }.toIntArray(),
            pages.map { byId.getValue(it.mediaId) }.toIntArray(),
            pages.map { it.originalIndex }.toIntArray(), output, Runnable { checkAccess() })
    }
}
