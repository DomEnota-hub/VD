package com.domenota.arcanum

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.Os
import android.system.OsConstants
import com.domenota.arcanum.database.catalogKey
import com.domenota.arcanum.storage.ExportCopyTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Offline SAF adapter. Only the exact, explicitly selected persisted local tree.
 * Unknown providers cannot supply the durability needed by this route. */
internal class SafExportFolder(context: Context, val tree: Uri) {
    private val app=context.applicationContext
    private val resolver=app.contentResolver
    private val treeId: String
    init {
        require(tree.scheme=="content" && tree.authority=="com.android.externalstorage.documents" &&
            DocumentsContract.isTreeUri(tree) && tree.query==null && tree.fragment==null)
        treeId=DocumentsContract.getTreeDocumentId(tree)
        require(treeId.isNotBlank() && treeId.split('/').none { it=="." || it==".." })
        requireWrite()
    }
    fun requireWrite() {
        check(resolver.persistedUriPermissions.any { it.uri==tree && it.isReadPermission && it.isWritePermission }) {
            "EXPORT_TREE_PERMISSION"
        }
    }
    val root: Uri get()=DocumentsContract.buildDocumentUriUsingTree(tree,treeId)
    fun owned(uri: Uri) {
        requireWrite()
        contained(uri)
    }
    private fun contained(uri: Uri) {
        require(uri.scheme=="content" && uri.authority==tree.authority && uri.query==null && uri.fragment==null)
        val id=DocumentsContract.getDocumentId(uri)
        val prefix=if(treeId.endsWith(':')) treeId else "$treeId/"
        require(id==treeId || id.startsWith(prefix)) { "EXPORT_OUTSIDE_SELECTED_TREE" }
        require(id.split('/').none { it=="." || it==".." })
    }
    data class Document(val uri: Uri,val name: String,val mime: String,val size: Long,val flags: Int)
    fun inspect(uri: Uri): Document {
        owned(uri)
        return resolver.query(uri,arrayOf("document_id","_display_name","mime_type","_size","flags"),null,null,null)?.use { c ->
            check(c.moveToFirst() && (0..4).none { c.isNull(it) })
            check(c.getString(0)==DocumentsContract.getDocumentId(uri))
            val row=Document(uri,c.getString(1),c.getString(2),c.getLong(3),c.getInt(4))
            check(!c.moveToNext()); row
        } ?: throw IOException("EXPORT_DESTINATION_UNAVAILABLE")
    }
    private fun children(parent: Uri,visit: (Document)->Unit) {
        owned(parent)
        val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getDocumentId(parent))
        resolver.query(children,arrayOf("document_id","_display_name","mime_type","_size","flags"),null,null,null)?.use { c ->
            var count=0
            while(c.moveToNext()) {
                check(++count<=100_000) { "EXPORT_DIRECTORY_TOO_LARGE" }
                check(!c.isNull(0) && !c.isNull(1) && !c.isNull(2))
                val uri=DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0));contained(uri)
                visit(Document(uri,c.getString(1),c.getString(2),if(c.isNull(3)) -1 else c.getLong(3),if(c.isNull(4)) 0 else c.getInt(4)))
            }
        } ?: throw IOException("EXPORT_DIRECTORY_UNAVAILABLE")
    }
    fun subfolder(name: String,parent: Uri=root): Uri {
        val safe=exportFileName(name)
        var found: Uri?=null
        children(parent) { if(catalogKey(it.name)==catalogKey(safe)) {
            check(it.mime==DocumentsContract.Document.MIME_TYPE_DIR && found==null) { "EXPORT_FOLDER_CONFLICT" };found=it.uri
        } }
        return found ?: requireNotNull(DocumentsContract.createDocument(resolver,parent,DocumentsContract.Document.MIME_TYPE_DIR,safe)).also(::owned)
    }
    fun createStage(parent: Uri,itemId: String,mime: String): Uri {
        owned(parent);require(itemId.matches(Regex("[a-zA-Z0-9-]{1,80}")))
        val name=".Arcanum-$itemId.partial"
        children(parent) { check(it.name!=name) { "EXPORT_STAGE_ALREADY_EXISTS" } }
        val uri=requireNotNull(DocumentsContract.createDocument(resolver,parent,mime,name))
        owned(uri)
        val info=inspect(uri);check(info.size==0L && info.mime==mime)
        return uri
    }
    /** One bounded bitset; never reads an entire directory into application memory. */
    fun availableName(parent: Uri,requested: String): String {
        val clean=exportFileName(requested)
        val dot=clean.lastIndexOf('.').takeIf { it>0 } ?: clean.length
        val stem=clean.substring(0,dot);val ext=clean.substring(dot)
        val used=BooleanArray(1001)
        children(parent) { doc ->
            val key=catalogKey(doc.name)
            if(key==catalogKey(clean)) used[0]=true
            else if(key.endsWith(catalogKey(ext))) {
                val base=doc.name.dropLast(ext.length)
                val normalized=catalogKey(base);val prefix=catalogKey(stem)+" ("
                if(normalized.startsWith(prefix) && normalized.endsWith(')')) {
                    normalized.substring(prefix.length,normalized.length-1).toIntOrNull()?.takeIf { it in 1..1000 }?.let { used[it]=true }
                }
            }
        }
        val free=used.indexOfFirst { !it };check(free>=0) { "EXPORT_NAME_CONFLICT_LIMIT" }
        return if(free==0) clean else "$stem ($free)$ext"
    }
    fun conflict(parent: Uri,name: String): Document? {
        val key=catalogKey(exportFileName(name))
        var match: Document?=null
        children(parent) { if(catalogKey(it.name)==key) {
            check(match==null) {"EXPORT_AMBIGUOUS_CONFLICT"}
            match=it
        }}
        return match
    }
    /** Preserve conflicting bytes under a distinct name; no delete or overwrite.
     * Caller has already committed PUBLISHING and verified its own staging file. */
    fun preserveConflict(expected: Document): Uri {
        check(expected.mime!=DocumentsContract.Document.MIME_TYPE_DIR)
        val current=inspect(expected.uri)
        check(current==expected && current.flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME != 0)
        val dot=expected.name.lastIndexOf('.').takeIf {it>0} ?: expected.name.length
        val stem=expected.name.substring(0,dot).take(100)
        val ext=expected.name.substring(dot).take(24)
        val backup=availableName(parent(expected.uri),"$stem (резерв)$ext")
        val moved=publish(expected.uri,backup)
        val actual=inspect(moved)
        check(actual.name==backup && actual.size==expected.size && actual.mime==expected.mime) {"EXPORT_BACKUP_REVIEW"}
        return moved
    }
    fun publish(stage: Uri,name: String): Uri {
        val info=inspect(stage)
        check(info.flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME != 0) { "EXPORT_RENAME_UNSUPPORTED" }
        return requireNotNull(DocumentsContract.renameDocument(resolver,stage,exportFileName(name))).also(::owned)
    }
    fun parent(uri: Uri): Uri {
        owned(uri)
        val id=DocumentsContract.getDocumentId(uri)
        val split=id.lastIndexOf('/')
        val parentId=if(split>=0) id.substring(0,split) else id.substringBefore(':')+":"
        return DocumentsContract.buildDocumentUriUsingTree(tree,parentId).also(::owned)
    }
    fun target(uri: Uri,expectedSize: Long,checkAccess: () -> Unit)=SafExportTarget(resolver,this,uri,expectedSize,checkAccess)
}

internal fun exportFileName(value: String): String {
    val clean=value.replace(Regex("[\\\\/\\p{Cntrl}]"),"_").trim().trimEnd('.')
    require(clean.isNotBlank() && clean!="." && clean!=".." && clean.length<=250) { "EXPORT_INVALID_NAME" }
    require(clean.toByteArray(Charsets.UTF_8).size<=240) { "EXPORT_NAME_TOO_LONG" }
    return clean
}

/** The object was freshly reserved by this journal entry. A resumed writer
 * compares every existing prefix byte before appending; never truncates it. */
internal class SafExportTarget(private val resolver: android.content.ContentResolver,
    private val folder: SafExportFolder,private val uri: Uri,private val expectedSize: Long,
    private val checkAccess: () -> Unit): ExportCopyTarget {
    override suspend fun availableBytes(): Long?=null // Provider free space is unknown.
    override suspend fun openReadBack(): InputStream {
        checkAccess();folder.owned(uri)
        return resolver.openInputStream(uri) ?: throw IOException("EXPORT_READBACK_UNAVAILABLE")
    }
    override suspend fun writeNewAndSync(write: suspend (OutputStream)->Unit)=withContext(Dispatchers.IO) {
        checkAccess();folder.owned(uri)
        val before=folder.inspect(uri);check(before.size in 0..expectedSize)
        val pfd=resolver.openFileDescriptor(uri,"rw") ?: throw IOException("EXPORT_WRITE_UNAVAILABLE")
        val size=pfd.statSize
        if(size!=before.size || size !in 0..expectedSize) { pfd.close();throw IOException("EXPORT_STAGE_CHANGED") }
        val input=resolver.openInputStream(uri) ?: run { pfd.close();throw IOException("EXPORT_PREFIX_UNAVAILABLE") }
        input.use { prefix ->
            Os.lseek(pfd.fileDescriptor,size,OsConstants.SEEK_SET)
            ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { output ->
                var position=0L
                val buffer=ByteArray(64*1024)
                val resumed=object: FilterOutputStream(output) {
                    override fun write(value: Int) { write(byteArrayOf(value.toByte()),0,1) }
                    override fun write(bytes: ByteArray,offset: Int,length: Int) {
                        checkAccess()
                        require(offset>=0 && length>=0 && offset<=bytes.size-length)
                        var consumed=0
                        while(consumed<length && position<size) {
                            checkAccess()
                            val count=minOf((length-consumed).toLong(),buffer.size.toLong(),size-position).toInt()
                            val n=prefix.read(buffer,0,count)
                            if(n<=0) throw IOException("EXPORT_PREFIX_CHANGED")
                            for(i in 0 until n) if(buffer[i]!=bytes[offset+consumed+i]) throw IOException("EXPORT_PREFIX_CHANGED")
                            consumed+=n;position+=n
                        }
                        if(consumed<length) { output.write(bytes,offset+consumed,length-consumed);position+=length-consumed }
                    }
                    override fun close() { flush() }
                }
                write(resumed)
                check(position==expectedSize);checkAccess();output.flush();output.fd.sync()
            }
        }
    }
    suspend fun verify(size: Long,sha: String): Boolean=withContext(Dispatchers.IO) {
        checkAccess();val info=folder.inspect(uri);if(info.size!=size) return@withContext false
        val digest=MessageDigest.getInstance("SHA-256");var count=0L
        openReadBack().use { input ->
            val buffer=ByteArray(64*1024)
            while(true) {
                checkAccess();val n=input.read(buffer);if(n<0) break
                if(n==0) continue
                count=Math.addExact(count,n.toLong());if(count>size) return@withContext false
                digest.update(buffer,0,n)
            }
        }
        checkAccess();count==size && digest.digest().joinToString("") { "%02x".format(it) }==sha
    }
}
