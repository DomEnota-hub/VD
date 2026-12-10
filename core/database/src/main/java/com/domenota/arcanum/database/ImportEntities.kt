package com.domenota.arcanum.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ImportMode { MOVE, COPY }
data class ImportSeriesPlan(val seriesId: String,val season: Int,val firstEpisode: Int)

/** Stable directory IDs, never display labels. Optional draft for the whole import batch. */
data class ImportAssignments(val tagIds:Set<String> = emptySet(),val personIds:Set<String> = emptySet(),
    val collectionId:String?=null,val sourceLink:String?=null) {
    fun isEmpty()=tagIds.isEmpty() && personIds.isEmpty() && collectionId==null
    fun validate() {
        require(tagIds.size<=100 && personIds.size<=100)
        require(sourceLink.isNullOrBlank() || validMaterialSourceUrl(sourceLink.orEmpty())!=null)
        require((tagIds+personIds+listOfNotNull(collectionId)).all{it.isNotBlank() && it.length<=200 && it.none{ch->ch.code==0}})
    }
    companion object {
        // Length-prefixed values, so arbitrary stable IDs cannot collide with a separator.
        fun encode(ids:Set<String>):String?=ids.takeIf{it.isNotEmpty()}?.sorted()?.joinToString(""){it.length.toString()+":"+it}
        fun decode(encoded:String?):Set<String> {
            if(encoded==null)return emptySet()
            val out=linkedSetOf<String>()
            var at=0
            while(at<encoded.length){
                val colon=encoded.indexOf(':',at)
                require(colon>at)
                val count=encoded.substring(at,colon).toInt()
                require(count in 1..200 && colon+1+count<=encoded.length)
                require(out.add(encoded.substring(colon+1,colon+1+count)))
                require(out.size<=100)
                at=colon+1+count
            }
            return out
        }
    }
}

/** Queue records contain source references, not source bytes or credentials. */
@Entity(tableName = "import_batches")
data class ImportBatchEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val createdAt: Long,
    val runState: String = "READY",
    val seriesId: String? = null,
    val season: Int? = null,
    val firstEpisode: Int? = null,
    val assignmentTagIds:String?=null,
    val assignmentPersonIds:String?=null,
    val assignmentCollectionId:String?=null
) {
    fun assignments()=ImportAssignments(ImportAssignments.decode(assignmentTagIds),ImportAssignments.decode(assignmentPersonIds),assignmentCollectionId)
}

@Entity(
    tableName = "import_items",
    foreignKeys = [ForeignKey(entity = ImportBatchEntity::class, parentColumns = ["id"],
        childColumns = ["batchId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["batchId", "ordinal"], unique = true), Index("state")]
)
data class ImportItemEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val ordinal: Int,
    val sourceUri: String,
    val originalName: String,
    val mimeType: String,
    val kind: String,
    val expectedSize: Long?,
    val state: String = "QUEUED",
    val verifiedSize: Long? = null,
    val verifiedSha256: String? = null,
    val errorCode: String? = null,
    val seriesIssue: String? = null
)
