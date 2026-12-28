package com.nooralhakami.docreader.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReaderDao {

    // Documents
    @Query("SELECT * FROM documents ORDER BY lastOpenedAt DESC, addedAt DESC")
    fun observeAllDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT 10")
    fun observeContinueReading(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isFavorite = 1 ORDER BY lastOpenedAt DESC, displayName ASC")
    fun observeFavorites(): Flow<List<DocumentEntity>>

    @Query(
        "SELECT * FROM documents WHERE displayName LIKE '%' || :query || '%' COLLATE NOCASE " +
            "ORDER BY lastOpenedAt DESC, displayName ASC",
    )
    fun searchDocumentsByName(query: String): Flow<List<DocumentEntity>>

    @Query(
        "SELECT d.* FROM documents d INNER JOIN document_collection_cross_ref r " +
            "ON d.uri = r.documentUri WHERE r.collectionId = :collectionId " +
            "ORDER BY d.lastOpenedAt DESC, d.displayName ASC",
    )
    fun observeDocumentsInCollection(collectionId: Long): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE uri = :uri LIMIT 1")
    suspend fun getDocument(uri: String): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDocumentIgnore(doc: DocumentEntity): Long

    @Query(
        "UPDATE documents SET displayName = :name, sizeBytes = :sizeBytes, format = :format " +
            "WHERE uri = :uri",
    )
    suspend fun updateDocumentMetadata(uri: String, name: String, sizeBytes: Long, format: String)

    @Query(
        "UPDATE documents SET lastOpenedAt = :timestamp, lastPosition = :position, " +
            "totalUnits = :totalUnits, progressPercent = :progressPercent WHERE uri = :uri",
    )
    suspend fun updateReadingProgress(
        uri: String,
        timestamp: Long,
        position: Int,
        totalUnits: Int,
        progressPercent: Int,
    )

    @Query("UPDATE documents SET lastOpenedAt = :timestamp WHERE uri = :uri")
    suspend fun touchLastOpened(uri: String, timestamp: Long)

    @Query("UPDATE documents SET isFavorite = :favorite WHERE uri = :uri")
    suspend fun setFavorite(uri: String, favorite: Boolean)

    @Query("UPDATE documents SET encodingOverride = :encoding WHERE uri = :uri")
    suspend fun setEncodingOverride(uri: String, encoding: String?)

    @Query("DELETE FROM documents WHERE uri = :uri")
    suspend fun deleteDocument(uri: String)

    // Bookmarks
    @Query("SELECT * FROM bookmarks WHERE documentUri = :uri ORDER BY position ASC")
    fun observeBookmarks(uri: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE documentUri = :uri AND position = :position LIMIT 1")
    suspend fun getBookmarkAt(uri: String, position: Int): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("DELETE FROM bookmarks WHERE documentUri = :uri AND position = :position")
    suspend fun deleteBookmarkAt(uri: String, position: Int)

    // Collections
    @Query("SELECT * FROM collections ORDER BY name ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("SELECT collectionId FROM document_collection_cross_ref WHERE documentUri = :uri")
    suspend fun getCollectionIdsForDocument(uri: String): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addDocumentToCollection(ref: DocumentCollectionCrossRef)

    @Query("DELETE FROM document_collection_cross_ref WHERE documentUri = :uri AND collectionId = :collectionId")
    suspend fun removeDocumentFromCollection(uri: String, collectionId: Long)

    // Watched folders
    @Query("SELECT * FROM watched_folders ORDER BY addedAt DESC")
    fun observeFolders(): Flow<List<WatchedFolderEntity>>

    @Query("SELECT * FROM watched_folders")
    suspend fun getAllFolders(): List<WatchedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: WatchedFolderEntity)

    @Query("DELETE FROM watched_folders WHERE treeUri = :treeUri")
    suspend fun deleteFolder(treeUri: String)
}
