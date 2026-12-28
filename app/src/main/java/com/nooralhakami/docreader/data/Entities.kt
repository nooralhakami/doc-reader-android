package com.nooralhakami.docreader.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persisted library entry referencing a document URI in place via SAF.
 * Files are NEVER copied or moved without the user asking.
 */
@Entity(
    tableName = "documents",
    indices = [Index(value = ["lastOpenedAt"]), Index(value = ["isFavorite"])],
)
data class DocumentEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val format: String, // DocumentFormat.name
    val sizeBytes: Long,
    val folderUri: String? = null,
    val lastOpenedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPosition: Int = 0, // PDF page index, MD block index, or TXT line index
    val totalUnits: Int = 0, // Total pages, blocks, or lines
    val progressPercent: Int = 0,
    val isFavorite: Boolean = false,
    val encodingOverride: String? = null, // null = AUTO
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["uri"],
            childColumns = ["documentUri"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["documentUri"])],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentUri: String,
    val position: Int,
    val label: String,
    val snippet: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "document_collection_cross_ref",
    primaryKeys = ["documentUri", "collectionId"],
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["uri"],
            childColumns = ["documentUri"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["collectionId"])],
)
data class DocumentCollectionCrossRef(
    val documentUri: String,
    val collectionId: Long,
)

@Entity(tableName = "watched_folders")
data class WatchedFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis(),
)
