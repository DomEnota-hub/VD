package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Additive upgrade. No replacement of originals, existing rows or schema identity. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE categories ADD COLUMN normalizedName TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE categories ADD COLUMN icon TEXT NOT NULL DEFAULT 'Folder'")
        db.execSQL("ALTER TABLE categories ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        db.query("SELECT id,name FROM categories").use { c ->
            while (c.moveToNext()) db.execSQL("UPDATE categories SET normalizedName=? WHERE id=?",
                arrayOf(catalogKey(c.getString(1)),c.getString(0)))
        }
        createFeatureTables(db)
        installCatalogSearch(db, rebuild = true)
    }
}

private fun createFeatureTables(db: SupportSQLiteDatabase) {
    val definitions = listOf(
        "selection_entries" to "`sessionId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `expectedTrashAt` INTEGER, PRIMARY KEY(`sessionId`,`mediaId`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "trash_clock" to "`id` INTEGER NOT NULL, `lastTime` INTEGER NOT NULL, PRIMARY KEY(`id`)",
        "collections" to "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `description` TEXT NOT NULL, `parentId` TEXT, `coverMediaId` TEXT, `sortOrder` INTEGER NOT NULL, `normalizedName` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`parentId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL",
        "media_collections" to "`mediaId` TEXT NOT NULL, `collectionId` TEXT NOT NULL, `ordinal` INTEGER NOT NULL, `season` INTEGER, `episode` INTEGER, PRIMARY KEY(`mediaId`,`collectionId`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "collection_people" to "`collectionId` TEXT NOT NULL, `personId` TEXT NOT NULL, PRIMARY KEY(`collectionId`,`personId`), FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`personId`) REFERENCES `people`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "people" to "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `normalizedName` TEXT NOT NULL, `description` TEXT NOT NULL, `portraitStorageName` TEXT, PRIMARY KEY(`id`)",
        "media_people" to "`mediaId` TEXT NOT NULL, `personId` TEXT NOT NULL, PRIMARY KEY(`mediaId`,`personId`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`personId`) REFERENCES `people`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "tag_aliases" to "`tagId` TEXT NOT NULL, `normalizedName` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`tagId`,`normalizedName`), FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "person_aliases" to "`personId` TEXT NOT NULL, `normalizedName` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`personId`,`normalizedName`), FOREIGN KEY(`personId`) REFERENCES `people`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "video_markers" to "`id` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `name` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `endMs` INTEGER, `description` TEXT NOT NULL, `favorite` INTEGER NOT NULL, `searchText` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "marker_tags" to "`markerId` TEXT NOT NULL, `tagId` TEXT NOT NULL, PRIMARY KEY(`markerId`,`tagId`), FOREIGN KEY(`markerId`) REFERENCES `video_markers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "marker_people" to "`markerId` TEXT NOT NULL, `personId` TEXT NOT NULL, PRIMARY KEY(`markerId`,`personId`), FOREIGN KEY(`markerId`) REFERENCES `video_markers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`personId`) REFERENCES `people`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "pdf_bookmarks" to "`id` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `name` TEXT NOT NULL, `page` INTEGER NOT NULL, `offset` REAL NOT NULL, `zoom` REAL NOT NULL, `description` TEXT NOT NULL, `favorite` INTEGER NOT NULL, `panX` REAL NOT NULL, `panY` REAL NOT NULL, `searchText` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "bookmark_tags" to "`bookmarkId` TEXT NOT NULL, `tagId` TEXT NOT NULL, PRIMARY KEY(`bookmarkId`,`tagId`), FOREIGN KEY(`bookmarkId`) REFERENCES `pdf_bookmarks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "view_states" to "`mediaId` TEXT NOT NULL, `watched` INTEGER NOT NULL, `viewedMillis` INTEGER NOT NULL, `lastViewedAt` INTEGER NOT NULL, `modifiedAt` INTEGER NOT NULL, `pdfPage` INTEGER NOT NULL, `pdfOffset` REAL NOT NULL, `pdfZoom` REAL NOT NULL, `pdfPanX` REAL NOT NULL, `pdfPanY` REAL NOT NULL, PRIMARY KEY(`mediaId`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "viewed_intervals" to "`mediaId` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `endMs` INTEGER NOT NULL, PRIMARY KEY(`mediaId`,`startMs`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE",
        "export_batches" to "`id` TEXT NOT NULL, `treeUri` TEXT NOT NULL, `mode` TEXT NOT NULL, `naming` TEXT NOT NULL, `layout` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `state` TEXT NOT NULL, PRIMARY KEY(`id`)",
        "export_items" to "`id` TEXT NOT NULL, `batchId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `ordinal` INTEGER NOT NULL, `name` TEXT NOT NULL, `state` TEXT NOT NULL, `destinationUri` TEXT, `verifiedSize` INTEGER, `verifiedSha256` TEXT, `copiedBytes` INTEGER NOT NULL, `errorCode` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`batchId`) REFERENCES `export_batches`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT"
    )
    definitions.forEach { (table, sql) -> db.execSQL("CREATE TABLE IF NOT EXISTS `$table` ($sql)") }
    val indexes = mapOf(
        "selection_entries" to listOf("mediaId","createdAt"),"collections" to listOf("parentId"), "media_collections" to listOf("collectionId"),
        "collection_people" to listOf("personId"),"people" to listOf("normalizedName"), "media_people" to listOf("personId"),
        "tag_aliases" to listOf("normalizedName"), "person_aliases" to listOf("normalizedName"),
        "video_markers" to listOf("mediaId"), "marker_tags" to listOf("tagId"), "marker_people" to listOf("personId"),
        "pdf_bookmarks" to listOf("mediaId"), "bookmark_tags" to listOf("tagId"),
        "export_batches" to listOf("state"), "export_items" to listOf("mediaId", "state")
    )
    indexes.forEach { (table, columns) -> columns.forEach { column ->
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_${table}_$column` ON `$table` (`$column`)")
    } }
    db.execSQL("CREATE INDEX IF NOT EXISTS `index_viewed_intervals_mediaId_endMs` ON `viewed_intervals` (`mediaId`,`endMs`)")
    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_export_items_batchId_ordinal` ON `export_items` (`batchId`,`ordinal`)")
    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_export_items_batchId_mediaId` ON `export_items` (`batchId`,`mediaId`)")
    db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `media_search` USING FTS4(`mediaId` TEXT NOT NULL, `body` TEXT NOT NULL, tokenize=unicode61, notindexed=`mediaId`)")
    db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `annotation_search` USING FTS4(`annotationId` TEXT NOT NULL, `kind` TEXT NOT NULL, `body` TEXT NOT NULL, tokenize=unicode61, notindexed=`annotationId`, notindexed=`kind`)")
}

/** FTS rowid is the stable SQLite media rowid; updates touch only affected items. */
fun installCatalogSearch(db: SupportSQLiteDatabase, rebuild: Boolean = false) {
    val fields = listOf("m.title", "m.originalName", "m.description",
        "(SELECT name FROM categories WHERE id=m.categoryId)",
        "(SELECT group_concat(c.name || ' ' || c.description,' ') FROM collections c JOIN media_collections l ON l.collectionId=c.id WHERE l.mediaId=m.id)",
        "(SELECT group_concat(t.name,' ') FROM tags t JOIN media_tags l ON l.tagId=t.id WHERE l.mediaId=m.id)",
        "(SELECT group_concat(a.name,' ') FROM tag_aliases a JOIN media_tags l ON l.tagId=a.tagId WHERE l.mediaId=m.id)",
        "(SELECT group_concat(p.name || ' ' || p.description,' ') FROM people p JOIN media_people l ON l.personId=p.id WHERE l.mediaId=m.id)",
        "(SELECT group_concat(a.name,' ') FROM person_aliases a JOIN media_people l ON l.personId=a.personId WHERE l.mediaId=m.id)",
        "(SELECT group_concat(v.name || ' ' || v.description,' ') FROM video_markers v WHERE v.mediaId=m.id)",
        "(SELECT group_concat(p.name,' ') FROM marker_people l JOIN people p ON p.id=l.personId JOIN video_markers v ON v.id=l.markerId WHERE v.mediaId=m.id)",
        "(SELECT group_concat(t.name,' ') FROM marker_tags l JOIN tags t ON t.id=l.tagId JOIN video_markers v ON v.id=l.markerId WHERE v.mediaId=m.id)",
        "(SELECT group_concat(b.name || ' ' || b.description,' ') FROM pdf_bookmarks b WHERE b.mediaId=m.id)",
        "(SELECT group_concat(t.name,' ') FROM bookmark_tags l JOIN tags t ON t.id=l.tagId JOIN pdf_bookmarks b ON b.id=l.bookmarkId WHERE b.mediaId=m.id)",
        "(SELECT group_concat(a.name,' ') FROM tag_aliases a JOIN marker_tags l ON l.tagId=a.tagId JOIN video_markers v ON v.id=l.markerId WHERE v.mediaId=m.id)",
        "(SELECT group_concat(a.name,' ') FROM tag_aliases a JOIN bookmark_tags l ON l.tagId=a.tagId JOIN pdf_bookmarks b ON b.id=l.bookmarkId WHERE b.mediaId=m.id)",
        "(SELECT group_concat(a.name,' ') FROM person_aliases a JOIN marker_people l ON l.personId=a.personId JOIN video_markers v ON v.id=l.markerId WHERE v.mediaId=m.id)",
        "(SELECT group_concat(p.name,' ') FROM collection_people l JOIN people p ON p.id=l.personId JOIN media_collections c ON c.collectionId=l.collectionId WHERE c.mediaId=m.id)",
        "(SELECT group_concat(p.name,' ') FROM collection_people l JOIN person_aliases p ON p.personId=l.personId JOIN media_collections c ON c.collectionId=l.collectionId WHERE c.mediaId=m.id)")
    val body = "replace(replace(" + fields.joinToString(" || ' ' || ") { "coalesce($it,'')" } + ", 'ё','е'), 'Ё','Е')"
    fun insert(where: String) = "INSERT INTO media_search(rowid,mediaId,body) SELECT m.rowid,m.id,$body FROM media m WHERE $where;"
    fun touch(ids: String): String {
        val now="(CAST(strftime('%s','now') AS INTEGER)*1000)"
        return "INSERT OR IGNORE INTO view_states(mediaId,watched,viewedMillis,lastViewedAt,modifiedAt,pdfPage,pdfOffset,pdfZoom,pdfPanX,pdfPanY) SELECT id,0,0,0,$now,0,0,1,0,0 FROM media WHERE id IN ($ids) AND NOT EXISTS(SELECT 1 FROM view_states vs WHERE vs.mediaId=media.id);" +
            "UPDATE view_states SET modifiedAt=MAX(modifiedAt+1,$now) WHERE mediaId IN ($ids);"
    }
    fun annotationInsert(ids: String): String {
        fun part(kind: String,table: String,key: String): String {
            val links=if(kind=="VIDEO")listOf(
                "(SELECT group_concat(t.name,' ') FROM marker_tags l JOIN tags t ON t.id=l.tagId WHERE l.markerId=a.id)",
                "(SELECT group_concat(t.name,' ') FROM marker_tags l JOIN tag_aliases t ON t.tagId=l.tagId WHERE l.markerId=a.id)",
                "(SELECT group_concat(p.name,' ') FROM marker_people l JOIN people p ON p.id=l.personId WHERE l.markerId=a.id)",
                "(SELECT group_concat(p.name,' ') FROM marker_people l JOIN person_aliases p ON p.personId=l.personId WHERE l.markerId=a.id)") else listOf(
                "(SELECT group_concat(t.name,' ') FROM bookmark_tags l JOIN tags t ON t.id=l.tagId WHERE l.bookmarkId=a.id)",
                "(SELECT group_concat(t.name,' ') FROM bookmark_tags l JOIN tag_aliases t ON t.tagId=l.tagId WHERE l.bookmarkId=a.id)")
            val fields=listOf("a.name","a.description","m.title","m.originalName")+links
            val body="replace(replace("+fields.joinToString(" || ' ' || "){"coalesce($it,'')"}+",'ё','е'),'Ё','Е')"
            return "INSERT INTO annotation_search(rowid,annotationId,kind,body) SELECT $key,a.id,'$kind',$body FROM $table a JOIN media m ON m.id=a.mediaId WHERE a.mediaId IN ($ids);"
        }
        return part("VIDEO","video_markers","a.rowid*2")+part("PDF","pdf_bookmarks","a.rowid*2+1")
    }
    fun annotationRefresh(ids: String) = "DELETE FROM annotation_search WHERE (kind='VIDEO' AND annotationId IN (SELECT id FROM video_markers WHERE mediaId IN ($ids))) OR (kind='PDF' AND annotationId IN (SELECT id FROM pdf_bookmarks WHERE mediaId IN ($ids)));" + annotationInsert(ids)
    fun refresh(ids: String) = "DELETE FROM media_search WHERE rowid IN (SELECT rowid FROM media WHERE id IN ($ids));" + insert("m.id IN ($ids)") + touch(ids) + annotationRefresh(ids)
    db.execSQL("CREATE TRIGGER IF NOT EXISTS catalog_search_media_insert AFTER INSERT ON media BEGIN " + insert("m.rowid=NEW.rowid") + " END")
    db.execSQL("CREATE TRIGGER IF NOT EXISTS catalog_search_media_update AFTER UPDATE OF title,originalName,description,categoryId ON media BEGIN DELETE FROM media_search WHERE rowid=OLD.rowid;" + insert("m.rowid=NEW.rowid") + touch("SELECT NEW.id") + annotationRefresh("SELECT NEW.id") + " END")
    db.execSQL("CREATE TRIGGER IF NOT EXISTS catalog_search_media_delete AFTER DELETE ON media BEGIN DELETE FROM media_search WHERE rowid=OLD.rowid; END")
    val sources = mapOf(
        "media_tags" to "SELECT @.mediaId", "media_people" to "SELECT @.mediaId", "media_collections" to "SELECT @.mediaId",
        "categories" to "SELECT id FROM media WHERE categoryId=@.id",
        "collections" to "SELECT mediaId FROM media_collections WHERE collectionId=@.id",
        "tags" to "SELECT mediaId FROM media_tags WHERE tagId=@.id UNION SELECT v.mediaId FROM marker_tags l JOIN video_markers v ON v.id=l.markerId WHERE l.tagId=@.id UNION SELECT b.mediaId FROM bookmark_tags l JOIN pdf_bookmarks b ON b.id=l.bookmarkId WHERE l.tagId=@.id",
        "people" to "SELECT mediaId FROM media_people WHERE personId=@.id UNION SELECT v.mediaId FROM marker_people l JOIN video_markers v ON v.id=l.markerId WHERE l.personId=@.id UNION SELECT c.mediaId FROM collection_people l JOIN media_collections c ON c.collectionId=l.collectionId WHERE l.personId=@.id",
        "tag_aliases" to "SELECT mediaId FROM media_tags WHERE tagId=@.tagId UNION SELECT v.mediaId FROM marker_tags l JOIN video_markers v ON v.id=l.markerId WHERE l.tagId=@.tagId UNION SELECT b.mediaId FROM bookmark_tags l JOIN pdf_bookmarks b ON b.id=l.bookmarkId WHERE l.tagId=@.tagId",
        "person_aliases" to "SELECT mediaId FROM media_people WHERE personId=@.personId UNION SELECT v.mediaId FROM marker_people l JOIN video_markers v ON v.id=l.markerId WHERE l.personId=@.personId UNION SELECT c.mediaId FROM collection_people l JOIN media_collections c ON c.collectionId=l.collectionId WHERE l.personId=@.personId",
        "video_markers" to "SELECT @.mediaId", "pdf_bookmarks" to "SELECT @.mediaId",
        "marker_tags" to "SELECT mediaId FROM video_markers WHERE id=@.markerId",
        "collection_people" to "SELECT mediaId FROM media_collections WHERE collectionId=@.collectionId",
        "marker_people" to "SELECT mediaId FROM video_markers WHERE id=@.markerId",
        "bookmark_tags" to "SELECT mediaId FROM pdf_bookmarks WHERE id=@.bookmarkId")
    sources.forEach { (table, ids) ->
        for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            val targets = when (operation) {
                "INSERT" -> ids.replace("@", "NEW")
                "DELETE" -> ids.replace("@", "OLD")
                else -> ids.replace("@", "OLD") + " UNION " + ids.replace("@", "NEW")
            }
            db.execSQL("CREATE TRIGGER IF NOT EXISTS catalog_search_${table}_${operation.lowercase()} AFTER $operation ON `$table` BEGIN " + refresh(targets) + " END")
        }
    }
    db.execSQL("CREATE TRIGGER IF NOT EXISTS annotation_search_video_delete AFTER DELETE ON video_markers BEGIN DELETE FROM annotation_search WHERE rowid=OLD.rowid*2; END")
    db.execSQL("CREATE TRIGGER IF NOT EXISTS annotation_search_pdf_delete AFTER DELETE ON pdf_bookmarks BEGIN DELETE FROM annotation_search WHERE rowid=OLD.rowid*2+1; END")
    if (rebuild) {
        db.execSQL("DELETE FROM media_search");db.execSQL(insert("1"))
        db.execSQL("DELETE FROM annotation_search");annotationInsert("SELECT id FROM media").split(';').filter {it.isNotBlank()}.forEach(db::execSQL)
    }
}

/** Repair installed trigger bodies atomically, without rebuilding or dropping user tables. */
fun repairCatalogSearchTriggers(db:SupportSQLiteDatabase) {
    val obsolete=db.query("SELECT name,sql FROM sqlite_master WHERE type='trigger' AND name LIKE 'catalog_search_%'").use {cursor->
        buildList {while(cursor.moveToNext()) {
            val name=cursor.getString(0);val sql=cursor.getString(1).orEmpty()
            if(name.matches(Regex("catalog_search_[a-z_]+_(insert|update|delete)")) &&
                sql.contains("INSERT OR IGNORE INTO view_states") && !sql.contains("NOT EXISTS(SELECT 1 FROM view_states vs"))add(name)
        }}
    }
    if(obsolete.isEmpty())return
    db.beginTransaction()
    try {
        obsolete.forEach{db.execSQL("DROP TRIGGER IF EXISTS `$it`")}
        installCatalogSearch(db)
        db.setTransactionSuccessful()
    }finally{db.endTransaction()}
}
