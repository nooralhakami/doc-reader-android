package com.nooralhakami.docreader.ui.pdf

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nooralhakami.docreader.core.reading.ReadingPositionMath
import com.nooralhakami.docreader.data.BookmarkEntity
import com.nooralhakami.docreader.data.LibraryRepository
import com.nooralhakami.docreader.data.ReaderPreferences
import com.nooralhakami.docreader.data.ReaderPreferencesRepository
import com.nooralhakami.docreader.data.SafDocumentHelper
import com.nooralhakami.docreader.reader.pdf.PdfOutlineEntry
import com.nooralhakami.docreader.reader.pdf.PdfPageSize
import com.nooralhakami.docreader.reader.pdf.PdfRenderEngine
import com.nooralhakami.docreader.reader.pdf.PdfSearchHit
import com.nooralhakami.docreader.reader.pdf.PdfTextSearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

enum class PdfErrorKind {
    NONE,
    EMPTY_FILE,
    PERMISSION_EXPIRED,
    PASSWORD_PROTECTED,
    CORRUPT,
}

data class PdfReaderUiState(
    val uriString: String = "",
    val title: String = "",
    val isLoading: Boolean = true,
    val errorKind: PdfErrorKind = PdfErrorKind.NONE,
    val pageCount: Int = 0,
    val pageSizes: List<PdfPageSize> = emptyList(),
    val currentPage: Int = 0,
    val isRenderOnly: Boolean = false,
    val outline: List<PdfOutlineEntry> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val searchQuery: String = "",
    val searchHits: List<PdfSearchHit> = emptyList(),
    val isSearching: Boolean = false,
    val activeHitPageSet: Set<Int> = emptySet(),
    val activeHitIndex: Int = -1,
    val extractedText: String? = null,
    val isExtractingText: Boolean = false,
    val prefs: ReaderPreferences = ReaderPreferences(),
) {
    val isCurrentPageBookmarked: Boolean
        get() = bookmarks.any { it.position == currentPage }
}

class PdfReaderViewModel(
    private val context: Context,
    private val uriString: String,
    private val libraryRepo: LibraryRepository,
    private val prefsRepo: ReaderPreferencesRepository,
    private val safHelper: SafDocumentHelper,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfReaderUiState(uriString = uriString))
    val uiState: StateFlow<PdfReaderUiState> = _uiState.asStateFlow()

    private var renderEngine: PdfRenderEngine? = null
    private var textEngine: PdfTextSearchEngine? = null
    private var searchJob: Job? = null
    private var preRenderJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepo.preferences.collect { prefs ->
                _uiState.update { it.copy(prefs = prefs) }
            }
        }
        viewModelScope.launch {
            libraryRepo.observeBookmarks(uriString).collect { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
        }
        loadDocument()
    }

    fun loadDocument() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorKind = PdfErrorKind.NONE) }
            closeEngines()

            val uri = Uri.parse(uriString)
            val savedDoc = libraryRepo.getDocument(uriString)
            val displayName = savedDoc?.displayName
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "document.pdf"
            _uiState.update { it.copy(title = displayName) }

            val tempFile = try {
                withContext(Dispatchers.IO) { safHelper.openSeekableTempFile(uri, "pdf") }
            } catch (_: SecurityException) {
                _uiState.update { it.copy(isLoading = false, errorKind = PdfErrorKind.PERMISSION_EXPIRED) }
                return@launch
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, errorKind = PdfErrorKind.CORRUPT) }
                return@launch
            }

            if (tempFile.length() == 0L) {
                _uiState.update { it.copy(isLoading = false, errorKind = PdfErrorKind.EMPTY_FILE) }
                return@launch
            }

            val engine = try {
                PdfRenderEngine.open(tempFile)
            } catch (_: SecurityException) {
                _uiState.update { it.copy(isLoading = false, errorKind = PdfErrorKind.PASSWORD_PROTECTED) }
                return@launch
            } catch (_: IOException) {
                _uiState.update { it.copy(isLoading = false, errorKind = PdfErrorKind.CORRUPT) }
                return@launch
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, errorKind = PdfErrorKind.CORRUPT) }
                return@launch
            }

            renderEngine = engine
            val restoredPage = ReadingPositionMath.clampIndex(savedDoc?.lastPosition ?: 0, engine.pageCount)

            val searchEngine = PdfTextSearchEngine(context, tempFile, engine.pageCount)
            textEngine = searchEngine

            _uiState.update {
                it.copy(
                    isLoading = false,
                    pageCount = engine.pageCount,
                    pageSizes = engine.pageSizes,
                    currentPage = restoredPage,
                    isRenderOnly = searchEngine.exceedsSafeLimits,
                )
            }

            libraryRepo.saveProgress(uriString, restoredPage, engine.pageCount)

            // Lazily load PDF outline off the main thread AFTER first page is ready to paint
            if (!searchEngine.exceedsSafeLimits) {
                launch {
                    val outline = searchEngine.extractOutline()
                    _uiState.update {
                        it.copy(outline = outline, isRenderOnly = searchEngine.isRenderOnly)
                    }
                }
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int, isThumbnail: Boolean = false): Bitmap? {
        return renderEngine?.renderPage(pageIndex, targetWidthPx, isThumbnail)
    }

    fun getCachedPage(pageIndex: Int, targetWidthPx: Int, isThumbnail: Boolean = false): Bitmap? {
        return renderEngine?.getCachedPage(pageIndex, targetWidthPx, isThumbnail)
    }

    fun onPageChanged(pageIndex: Int, targetWidthPx: Int = 1080) {
        val count = _uiState.value.pageCount
        if (count <= 0) return
        val clamped = ReadingPositionMath.clampIndex(pageIndex, count)
        if (clamped == _uiState.value.currentPage) return

        _uiState.update { it.copy(currentPage = clamped) }
        viewModelScope.launch {
            libraryRepo.saveProgress(uriString, clamped, count)
        }
        preRenderJob?.cancel()
        preRenderJob = viewModelScope.launch {
            renderEngine?.preRenderNeighbors(clamped, targetWidthPx)
        }
    }

    fun toggleBookmark(label: String) {
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            libraryRepo.toggleBookmark(uriString, page, label)
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            libraryRepo.deleteBookmark(id)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update {
                it.copy(searchHits = emptyList(), activeHitPageSet = emptySet(), activeHitIndex = -1, isSearching = false)
            }
            return
        }
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            val engine = textEngine
            val hits = engine?.search(
                query = query,
                isCancelled = { searchJob?.isActive == false },
            ).orEmpty()
            _uiState.update {
                it.copy(
                    isSearching = false,
                    isRenderOnly = engine?.isRenderOnly ?: it.isRenderOnly,
                    searchHits = hits,
                    activeHitPageSet = hits.map { h -> h.pageIndex }.toSet(),
                    activeHitIndex = if (hits.isNotEmpty()) 0 else -1,
                )
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchHits = emptyList(),
                activeHitPageSet = emptySet(),
                activeHitIndex = -1,
                isSearching = false,
            )
        }
    }

    fun extractCurrentPageText() {
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            _uiState.update { it.copy(isExtractingText = true, extractedText = null) }
            val text = textEngine?.extractPageText(page).orEmpty()
            _uiState.update {
                it.copy(
                    isExtractingText = false,
                    isRenderOnly = textEngine?.isRenderOnly ?: it.isRenderOnly,
                    extractedText = text,
                )
            }
        }
    }

    fun dismissExtractedText() {
        _uiState.update { it.copy(extractedText = null, isExtractingText = false) }
    }

    fun updatePrefs(transform: (ReaderPreferences) -> ReaderPreferences) {
        viewModelScope.launch {
            prefsRepo.update(transform)
        }
    }

    private fun closeEngines() {
        searchJob?.cancel()
        preRenderJob?.cancel()
        textEngine?.close()
        textEngine = null
        renderEngine?.close()
        renderEngine = null
    }

    override fun onCleared() {
        closeEngines()
        super.onCleared()
    }
}
