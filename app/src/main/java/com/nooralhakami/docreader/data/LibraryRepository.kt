package com.nooralhakami.docreader.data

import android.net.Uri
import com.nooralhakami.docreader.core.reading.ReadingPositionMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Single source of truth coordinating Room persistence and SAF document references.
 */
class LibraryRepository(
    private val dao: ReaderDao,
    private val saf: SafDocumentHelper,
) {
    val allDocuments: Flow<List<DocumentEntity>> = dao.observeAllDocuments()
    val continueReading: Flow<List<DocumentEntity>> = dao.observeContinueReading()
    val favorites: Flow<List<DocumentEntity>> = dao.observeFavorites()
    val collections: Flow<List<CollectionEntity>> = dao.observeCollections()
    val folders: Flow<List<WatchedFolderEntity>> = dao.observeFolders()

    fun searchByName(query: String): Flow<List<DocumentEntity>> = dao.searchDocumentsByName(query)

    fun observeDocumentsInCollection(collectionId: Long): Flow<List<DocumentEntity>> =
        dao.observeDocumentsInCollection(collectionId)

    fun observeBookmarks(documentUri: String): Flow<List<BookmarkEntity>> =
        dao.observeBookmarks(documentUri)

    suspend fun getDocument(uri: String): DocumentEntity? = withContext(Dispatchers.IO) {
        dao.getDocument(uri)
    }

    suspend fun registerPickedFile(uri: Uri, hintMimeType: String? = null): DocumentEntity? =
        withContext(Dispatchers.IO) {
            saf.tryTakePersistablePermission(uri)
            val meta = saf.inspectUri(uri, hintMimeType) ?: return@withContext null
            val entity = DocumentEntity(
                uri = meta.uri.toString(),
                displayName = meta.displayName,
                format = meta.format.name,
                sizeBytes = meta.sizeBytes,
                folderUri = meta.folderUri,
                lastOpenedAt = System.currentTimeMillis(),
            )
            val inserted = dao.insertDocumentIgnore(entity)
            if (inserted == -1L) {
                dao.updateDocumentMetadata(entity.uri, entity.displayName, entity.sizeBytes, entity.format)
                dao.touchLastOpened(entity.uri, entity.lastOpenedAt)
            }
            dao.getDocument(entity.uri)
        }

    suspend fun addWatchedFolder(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        saf.tryTakePersistablePermission(treeUri)
        val name = saf.getFolderDisplayName(treeUri)
        dao.upsertFolder(WatchedFolderEntity(treeUri = treeUri.toString(), displayName = name))
        indexFolder(treeUri)
    }

    suspend fun rescanAllFolders(): Int = withContext(Dispatchers.IO) {
        var total = 0
        for (folder in dao.getAllFolders()) {
            total += indexFolder(Uri.parse(folder.treeUri))
        }
        total
    }

    private suspend fun indexFolder(treeUri: Uri): Int {
        val docs = saf.scanFolder(treeUri)
        for (meta in docs) {
            val entity = DocumentEntity(
                uri = meta.uri.toString(),
                displayName = meta.displayName,
                format = meta.format.name,
                sizeBytes = meta.sizeBytes,
                folderUri = treeUri.toString(),
                lastOpenedAt = 0L,
            )
            val inserted = dao.insertDocumentIgnore(entity)
            if (inserted == -1L) {
                dao.updateDocumentMetadata(entity.uri, entity.displayName, entity.sizeBytes, entity.format)
            }
        }
        return docs.size
    }

    suspend fun removeFolder(treeUri: String) = withContext(Dispatchers.IO) {
        dao.deleteFolder(treeUri)
    }

    suspend fun removeFromLibrary(uri: String) = withContext(Dispatchers.IO) {
        dao.deleteDocument(uri)
    }

    suspend fun saveProgress(uri: String, position: Int, totalUnits: Int) = withContext(Dispatchers.IO) {
        val safePos = ReadingPositionMath.clampIndex(position, totalUnits)
        val percent = ReadingPositionMath.progressIntPercent(safePos, totalUnits)
        dao.updateReadingProgress(
            uri = uri,
            timestamp = System.currentTimeMillis(),
            position = safePos,
            totalUnits = totalUnits,
            progressPercent = percent,
        )
    }

    suspend fun toggleFavorite(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        dao.setFavorite(doc.uri, !doc.isFavorite)
    }

    suspend fun setEncodingOverride(uri: String, charsetName: String?) = withContext(Dispatchers.IO) {
        dao.setEncodingOverride(uri, charsetName)
    }

    suspend fun toggleBookmark(documentUri: String, position: Int, label: String, snippet: String = ""): Boolean =
        withContext(Dispatchers.IO) {
            val existing = dao.getBookmarkAt(documentUri, position)
            if (existing != null) {
                dao.deleteBookmark(existing.id)
                false
            } else {
                dao.insertBookmark(
                    BookmarkEntity(
                        documentUri = documentUri,
                        position = position,
                        label = label,
                        snippet = snippet.take(120),
                    )
                )
                true
            }
        }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteBookmark(id)
    }

    suspend fun createCollection(name: String): Long = withContext(Dispatchers.IO) {
        dao.insertCollection(CollectionEntity(name = name.trim()))
    }

    suspend fun deleteCollection(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteCollection(id)
    }

    suspend fun getCollectionIdsForDocument(uri: String): Set<Long> = withContext(Dispatchers.IO) {
        dao.getCollectionIdsForDocument(uri).toSet()
    }

    suspend fun setDocumentInCollection(uri: String, collectionId: Long, member: Boolean) =
        withContext(Dispatchers.IO) {
            if (member) {
                dao.addDocumentToCollection(DocumentCollectionCrossRef(uri, collectionId))
            } else {
                dao.removeDocumentFromCollection(uri, collectionId)
            }
        }
}
