package com.domenota.arcanum

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal data class CatalogDiskUsage(
    val mediaBytes: Long,
    val stagingBytes: Long,
    val serviceBytes: Long,
    val cacheBytes: Long,
    val freeBytes: Long
)

/** Read-only snapshot of file lengths; never follows child symlinks or removes files. */
internal suspend fun measureCatalogDiskUsage(context: Context,authorized: ()->Boolean): CatalogDiskUsage =
    withContext(Dispatchers.IO) {
        val app=context.applicationContext
        val files=app.filesDir.canonicalFile
        val media=File(files,"private-media")
        val coroutine=currentCoroutineContext()
        fun access() {
            coroutine.ensureActive()
            if(!authorized())throw ImportAccessDenied()
        }
        fun bytes(root: File): Long {
            access()
            if(Files.notExists(root.toPath(),NOFOLLOW_LINKS))return 0
            if(Files.isRegularFile(root.toPath(),NOFOLLOW_LINKS))return root.length()
            if(!Files.isDirectory(root.toPath(),NOFOLLOW_LINKS))return 0
            return Files.walk(root.toPath()).use { paths ->
                var total=0L
                val iterator=paths.iterator()
                while(iterator.hasNext()) {
                    access()
                    val path=iterator.next()
                    if(Files.isRegularFile(path,NOFOLLOW_LINKS))
                        total=Math.addExact(total,Files.size(path))
                }
                total
            }
        }
        access()
        var originals=0L
        var staging=0L
        if(Files.isDirectory(media.toPath(),NOFOLLOW_LINKS)) {
            val entries=media.listFiles() ?: throw java.io.IOException("Cannot read media storage")
            for(entry in entries) {
                access()
                if(Files.isRegularFile(entry.toPath(),NOFOLLOW_LINKS)) {
                    if(entry.name.startsWith(".import-") && entry.name.endsWith(".tmp"))
                        staging=Math.addExact(staging,entry.length())
                    else originals=Math.addExact(originals,entry.length())
                }
            }
        }
        var service=0L
        val root=app.dataDir.canonicalFile
        for(entry in files.listFiles() ?: throw java.io.IOException("Cannot read files directory"))
            if(entry.name!="private-media")service=Math.addExact(service,bytes(entry))
        for(name in listOf("databases","shared_prefs","no_backup"))
            service=Math.addExact(service,bytes(File(root,name)))
        val cache=bytes(app.cacheDir.canonicalFile)
        access()
        CatalogDiskUsage(originals,staging,service,cache,files.usableSpace)
    }
