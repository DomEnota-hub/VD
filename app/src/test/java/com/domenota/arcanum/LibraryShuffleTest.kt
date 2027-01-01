package com.domenota.arcanum

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.*
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryShuffleTest {
    @Test fun shuffleAppliesActorCollectionTagsAndRejectsUnavailableFiles() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context,CatalogDatabase::class.java).build()
        val created = mutableListOf<File>()
        try {
            val relations = database.relationsDao()
            relations.savePerson(PersonEntity("actor","Актёр","актер"),emptyList(),emptyList()) { true }
            val collection = CollectionEntity("group","Коллекция",normalizedName="коллекция")
            relations.saveCollection(collection) { true }
            database.organizationDao().insertTag(TagEntity("tag","Подходящий","подходящий"))
            suspend fun fixture(kind:String="VIDEO",stored:Boolean=true,actor:Boolean=true,
                                collected:Boolean=true,tagged:Boolean=true,trashed:Boolean=false): MediaEntity {
                val id=UUID.randomUUID().toString()
                val entry=MediaEntity(id,kind,"$id.bin","Материал","fixture.bin",
                    if(kind=="VIDEO")"video/mp4" else "image/jpeg",1,1,trashedAt=2L.takeIf{trashed})
                if (stored) {
                    val file=PrivateFileStore(context).fileByStorageName(entry.storageName)
                    file.parentFile?.mkdirs()
                    file.writeBytes(byteArrayOf(42))
                    created+=file
                }
                database.mediaDao().insert(entry)
                if(actor) relations.addPerson(MediaPersonEntity(id,"actor"))
                if(collected) relations.addCollection(MediaCollectionEntity(id,"group"))
                if(tagged) database.organizationDao().addTag(MediaTagEntity(id,"tag"))
                return entry
            }
            fixture(stored=false)
            fixture(kind="IMAGE")
            fixture(actor=false)
            fixture(collected=false)
            fixture(tagged=false)
            fixture(trashed=true)
            val matching=fixture()
            val filtered=LibraryQuery(personId="actor",collectionId="group",actorTags=setOf("tag"))
            for(seed in 1..10) assertEquals(matching.id,
                findRandomLibraryVideo(context,database,filtered,{true},Random(seed))?.id)
            assertEquals(LibraryKind.ALL,filtered.kind)
            assertNull(findRandomLibraryVideo(context,database,filtered.copy(collectionId="missing"),{true},Random(1)))
        } finally {
            created.forEach { it.delete() }
            database.close()
        }
    }
}
