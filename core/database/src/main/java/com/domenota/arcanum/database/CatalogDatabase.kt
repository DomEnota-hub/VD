package com.domenota.arcanum.database

import android.content.Context
import com.domenota.arcanum.storage.PdfFileIdentity
import com.domenota.arcanum.storage.PdfReplacementJournal
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

@Database(entities = [MediaEntity::class, CategoryEntity::class, TagEntity::class, MediaTagEntity::class,
    ImportBatchEntity::class, ImportItemEntity::class, SourceRemovalAttemptEntity::class, CollectionEntity::class, MediaCollectionEntity::class,
    PersonEntity::class, MediaPersonEntity::class, CollectionPersonEntity::class, TagAliasEntity::class, PersonAliasEntity::class,
    VideoMarkerEntity::class, MarkerTagEntity::class, MarkerPersonEntity::class, PdfBookmarkEntity::class,
    BookmarkTagEntity::class, ViewStateEntity::class, MediaSearchEntity::class, AnnotationSearchEntity::class, ViewedIntervalEntity::class, SelectionEntryEntity::class, TrashClockEntity::class, ExportBatchEntity::class, ExportItemEntity::class, PrivateRemovalEntity::class, MetadataJobEntity::class,
    PersonSourceEntity::class, PersonAutoTagEntity::class, PdfHiddenPageEntity::class, PdfPageCropEntity::class, SmartCollectionEntity::class, MaterialSourceLinkEntity::class, ImportBatchLinkEntity::class, MaterialLinkRuleEntity::class, MaterialLinkUndoEntity::class],
    version = 17, exportSchema = true, autoMigrations = [AutoMigration(from = 16, to = 17)])
abstract class CatalogDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun trashDao(): TrashDao
    abstract fun organizationDao(): OrganizationDao
    abstract fun importDao(): ImportDao
    abstract fun sourceRemovalDao(): SourceRemovalDao
    abstract fun relationsDao(): CatalogRelationsDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun selectionDao(): SelectionDao
    abstract fun exportDao(): ExportDao
    abstract fun privateRemovalDao(): PrivateRemovalDao
    abstract fun operationJournalDao(): OperationJournalDao
    abstract fun metadataDao(): MetadataDao
    abstract fun personExtrasDao(): PersonExtrasDao
    abstract fun pdfReadingDao(): PdfReadingDao
    abstract fun smartCollections(): SmartCollectionDao
    abstract fun pdfRewriteDao(): PdfRewriteDao
    abstract fun materialLinks(): MaterialLinkDao

    companion object {
        private const val DATABASE_NAME = "arcanum-catalog.db"

        fun open(context: Context): CatalogDatabase {
            val app = context.applicationContext
            return Room.databaseBuilder(app, CatalogDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)
                // One connection makes synchronous policy apply to every reader/writer.
                // EXTRA also syncs rollback-journal directory changes on supported storage.
                // Durability is preferred over concurrent reads during short writes.
                .setJournalMode(JournalMode.TRUNCATE)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        installCatalogSearch(db)
                        installPersonAutoTags(db)
                    }
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        installPersonAutoTags(db)
                        repairCatalogSearchTriggers(db)
                        installCatalogSearch(db)
                        db.execSQL("PRAGMA synchronous = EXTRA")
                        val sync = db.query("PRAGMA synchronous").use {
                            check(it.moveToFirst()) { "Missing SQLite synchronous setting" }
                            it.getInt(0)
                        }
                        val journal = db.query("PRAGMA journal_mode").use {
                            check(it.moveToFirst()) { "Missing SQLite journal mode" }
                            it.getString(0).lowercase(java.util.Locale.ROOT)
                        }
                        check(sync == 3 && !db.isWriteAheadLoggingEnabled &&
                            journal in setOf("delete", "truncate", "persist")) {
                            "Durable catalog configuration unavailable: synchronous=$sync, journal=$journal, wal=${db.isWriteAheadLoggingEnabled}"
                        }
                        // Resolve a prior interrupted PDF rewrite against the
                        // durable catalog before any normal DAO reads/writes.
                        PdfReplacementJournal(app).recover { id ->
                            db.query("SELECT sizeBytes,sha256,kind,storageName,trashedAt FROM media WHERE id=?",
                                arrayOf(id)).use { cursor ->
                                if (!cursor.moveToFirst()) null else {
                                    check(!cursor.isNull(1) && cursor.getString(2)=="PDF" &&
                                        cursor.getString(3)=="$id.bin" && cursor.isNull(4)){"PDF_REWRITE_CATALOG_CONFLICT"}
                                    PdfFileIdentity(cursor.getLong(0),cursor.getString(1))
                                }
                            }
                        }
                        // SQLite synchronizes database/journal contents. Also
                        // persist the owned databases/ directory entry itself.
                        val databaseDirectory = requireNotNull(app.getDatabasePath(DATABASE_NAME).parentFile).canonicalFile
                        val appData = requireNotNull(databaseDirectory.parentFile)
                        for (directory in listOf(databaseDirectory, appData)) {
                            FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
                        }
                    }
                })
                .build() // Never add fallbackToDestructiveMigration: user data must survive upgrades.
        }
    }
}
