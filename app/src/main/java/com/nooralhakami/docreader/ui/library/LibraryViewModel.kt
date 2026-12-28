package com.nooralhakami.docreader.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nooralhakami.docreader.data.CollectionEntity
import com.nooralhakami.docreader.data.DocumentEntity
import com.nooralhakami.docreader.data.LibraryRepository
import com.nooralhakami.docreader.data.ReaderPreferences
import com.nooralhakami.docreader.data.ReaderPreferencesRepository
import com.nooralhakami.docreader.data.WatchedFolderEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab {
    RECENTS,
    FOLDERS,
    FAVORITES,
    COLLECTIONS,
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.RECENTS,
    val searchQuery: String = "",
    val selectedCollectionId: Long? = null,
    val allDocuments: List<DocumentEntity> = emptyList(),
    val continueReading: List<DocumentEntity> = emptyList(),
    val favorites: List<DocumentEntity> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val folders: List<WatchedFolderEntity> = emptyList(),
    val collectionDocuments: List<DocumentEntity> = emptyList(),
    val isScanningFolders: Boolean = false,
    val prefs: ReaderPreferences = ReaderPreferences(),
    val statusMessage: String? = null,
)

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val prefsRepo: ReaderPreferencesRepository,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(LibraryTab.RECENTS)
    private val searchQuery = MutableStateFlow("")
    private val selectedCollectionId = MutableStateFlow<Long?>(null)
    private val isScanning = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val collectionDocs = MutableStateFlow<List<DocumentEntity>>(emptyList())

    private var collectionJob: kotlinx.coroutines.Job? = null

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(
            repository.allDocuments,
            repository.continueReading,
            repository.favorites,
            repository.collections,
            repository.folders,
        ) { all, cont, favs, cols, folders ->
            LibraryLists(all, cont, favs, cols, folders)
        },
        combine(
            selectedTab,
            searchQuery,
            selectedCollectionId,
            isScanning,
            statusMessage,
        ) { tab, query, colId, scanning, msg ->
            LibraryControls(tab, query, colId, scanning, msg)
        },
        collectionDocs,
        prefsRepo.preferences,
    ) { lists, controls, colDocs, prefs ->
        val filteredAll = if (controls.query.isBlank()) {
            lists.all
        } else {
            lists.all.filter { it.displayName.contains(controls.query, ignoreCase = true) }
        }
        val filteredFavs = if (controls.query.isBlank()) {
            lists.favorites
        } else {
            lists.favorites.filter { it.displayName.contains(controls.query, ignoreCase = true) }
        }
        LibraryUiState(
            selectedTab = controls.tab,
            searchQuery = controls.query,
            selectedCollectionId = controls.selectedCollectionId,
            allDocuments = filteredAll,
            continueReading = lists.continueReading,
            favorites = filteredFavs,
            collections = lists.collections,
            folders = lists.folders,
            collectionDocuments = colDocs,
            isScanningFolders = controls.isScanning,
            prefs = prefs,
            statusMessage = controls.statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    fun selectTab(tab: LibraryTab) {
        selectedTab.value = tab
    }

    fun updateSearch(query: String) {
        searchQuery.value = query
    }

    fun selectCollection(collectionId: Long?) {
        selectedCollectionId.value = collectionId
        collectionJob?.cancel()
        if (collectionId == null) {
            collectionDocs.value = emptyList()
        } else {
            collectionJob = viewModelScope.launch {
                repository.observeDocumentsInCollection(collectionId).collect { list ->
                    collectionDocs.value = list
                }
            }
        }
    }

    fun onFilePicked(uri: Uri, hintMimeType: String? = null, onOpened: (DocumentEntity) -> Unit) {
        viewModelScope.launch {
            val doc = repository.registerPickedFile(uri, hintMimeType)
            if (doc != null) {
                onOpened(doc)
            } else {
                statusMessage.value = "UNSUPPORTED"
            }
        }
    }

    fun clearStatus() {
        statusMessage.value = null
    }

    fun onFolderPicked(treeUri: Uri) {
        viewModelScope.launch {
            isScanning.value = true
            try {
                repository.addWatchedFolder(treeUri)
            } finally {
                isScanning.value = false
            }
        }
    }

    fun rescanFolders() {
        viewModelScope.launch {
            isScanning.value = true
            try {
                repository.rescanAllFolders()
            } finally {
                isScanning.value = false
            }
        }
    }

    fun removeFolder(treeUri: String) {
        viewModelScope.launch {
            repository.removeFolder(treeUri)
        }
    }

    fun removeFromLibrary(uri: String) {
        viewModelScope.launch {
            repository.removeFromLibrary(uri)
        }
    }

    fun toggleFavorite(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(doc)
        }
    }

    fun createCollection(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createCollection(name)
        }
    }

    fun deleteCollection(id: Long) {
        viewModelScope.launch {
            if (selectedCollectionId.value == id) selectCollection(null)
            repository.deleteCollection(id)
        }
    }

    suspend fun getCollectionIdsForDocument(uri: String): Set<Long> =
        repository.getCollectionIdsForDocument(uri)

    fun setDocumentInCollection(uri: String, collectionId: Long, member: Boolean) {
        viewModelScope.launch {
            repository.setDocumentInCollection(uri, collectionId, member)
        }
    }

    fun updatePrefs(transform: (ReaderPreferences) -> ReaderPreferences) {
        viewModelScope.launch {
            prefsRepo.update(transform)
        }
    }

    private data class LibraryLists(
        val all: List<DocumentEntity>,
        val continueReading: List<DocumentEntity>,
        val favorites: List<DocumentEntity>,
        val collections: List<CollectionEntity>,
        val folders: List<WatchedFolderEntity>,
    )

    private data class LibraryControls(
        val tab: LibraryTab,
        val query: String,
        val selectedCollectionId: Long?,
        val isScanning: Boolean,
        val statusMessage: String?,
    )
}
