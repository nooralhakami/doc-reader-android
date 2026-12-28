package com.nooralhakami.docreader.ui.text

import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nooralhakami.docreader.core.reading.ReadingPositionMath
import com.nooralhakami.docreader.core.text.ChunkedTextIndex
import com.nooralhakami.docreader.core.text.TextDirectionHint
import com.nooralhakami.docreader.core.text.TextSearchMatch
import com.nooralhakami.docreader.data.BookmarkEntity
import com.nooralhakami.docreader.data.LibraryRepository
import com.nooralhakami.docreader.data.ReaderPreferences
import com.nooralhakami.docreader.data.ReaderPreferencesRepository
import com.nooralhakami.docreader.data.SafDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class TxtErrorKind {
    NONE,
    EMPTY_FILE,
    PERMISSION_EXPIRED,
    READ_ERROR,
}

data class TextReaderUiState(
    val uriString: String = "",
    val title: String = "",
    val isLoading: Boolean = true,
    val errorKind: TxtErrorKind = TxtErrorKind.NONE,
    val totalLines: Int = 0,
    val currentLine: Int = 0,
    val detectedEncodingLabel: String = "",
    val encodingOverride: String? = null,
    val hadDecodeErrors: Boolean = false,
    val dominantDirection: TextDirectionHint = TextDirectionHint.NEUTRAL,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val searchQuery: String = "",
    val searchMatches: List<TextSearchMatch> = emptyList(),
    val isSearching: Boolean = false,
    val activeMatchPos: Int = -1,
    val prefs: ReaderPreferences = ReaderPreferences(),
    val cacheVersion: Int = 0,
) {
    val isCurrentBookmarked: Boolean
        get() = bookmarks.any { it.position == currentLine }
}

class TextReaderViewModel(
    private val uriString: String,
    private val libraryRepo: LibraryRepository,
    private val prefsRepo: ReaderPreferencesRepository,
    private val safHelper: SafDocumentHelper,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TextReaderUiState(uriString = uriString))
    val uiState: StateFlow<TextReaderUiState> = _uiState.asStateFlow()

    private var index: ChunkedTextIndex? = null
    private var localFile: File? = null
    private var searchJob: Job? = null

    // Bounded LRU cache of decoded line blocks (max 2000 lines in RAM -> tiny footprint)
    private val pageLineCache = object : LruCache<Int, List<String>>(32) {}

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
        loadDocument(overrideCharset = null, readSavedOverride = true)
    }

    fun loadDocument(overrideCharset: String? = null, readSavedOverride: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorKind = TxtErrorKind.NONE) }
            closeIndex()

            val uri = Uri.parse(uriString)
            val savedDoc = libraryRepo.getDocument(uriString)
            val displayName = savedDoc?.displayName
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "document.txt"
            val effectiveOverride = if (readSavedOverride) savedDoc?.encodingOverride else overrideCharset

            _uiState.update { it.copy(title = displayName, encodingOverride = effectiveOverride) }

            val file = localFile ?: try {
                withContext(Dispatchers.IO) { safHelper.openSeekableTempFile(uri, "txt") }
            } catch (_: SecurityException) {
                _uiState.update { it.copy(isLoading = false, errorKind = TxtErrorKind.PERMISSION_EXPIRED) }
                return@launch
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, errorKind = TxtErrorKind.READ_ERROR) }
                return@launch
            }
            localFile = file

            if (file.length() == 0L) {
                _uiState.update { it.copy(isLoading = false, errorKind = TxtErrorKind.EMPTY_FILE) }
                return@launch
            }

            val built = try {
                withContext(Dispatchers.IO) {
                    ChunkedTextIndex.build(file = file, manualCharsetName = effectiveOverride)
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, errorKind = TxtErrorKind.READ_ERROR) }
                return@launch
            }

            index = built
            pageLineCache.evictAll()

            val restoredLine = ReadingPositionMath.clampIndex(savedDoc?.lastPosition ?: 0, built.totalLines)
            val encLabel = if (effectiveOverride == null) {
                built.detectedEncoding.displayName
            } else {
                effectiveOverride
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    totalLines = built.totalLines,
                    currentLine = restoredLine,
                    detectedEncodingLabel = encLabel,
                    encodingOverride = effectiveOverride,
                    hadDecodeErrors = built.hadDecodeErrors,
                    dominantDirection = built.dominantDirection,
                    cacheVersion = it.cacheVersion + 1,
                )
            }
            libraryRepo.saveProgress(uriString, restoredLine, built.totalLines)
        }
    }

    fun selectEncoding(charsetName: String?) {
        viewModelScope.launch {
            libraryRepo.setEncodingOverride(uriString, charsetName)
            loadDocument(overrideCharset = charsetName, readSavedOverride = false)
        }
    }

    suspend fun loadLineBlock(blockIndex: Int): List<String> = withContext(Dispatchers.IO) {
        pageLineCache.get(blockIndex)?.let { return@withContext it }
        val activeIndex = index ?: return@withContext emptyList()
        val start = blockIndex * LINES_PER_CHUNK
        val lines = activeIndex.readLines(start, LINES_PER_CHUNK)
        pageLineCache.put(blockIndex, lines)
        lines
    }

    fun getCachedLine(lineIndex: Int): String? {
        val blockIdx = lineIndex / LINES_PER_CHUNK
        val offset = lineIndex % LINES_PER_CHUNK
        return pageLineCache.get(blockIdx)?.getOrNull(offset)
    }

    suspend fun loadLine(lineIndex: Int): String = withContext(Dispatchers.IO) {
        getCachedLine(lineIndex)?.let { return@withContext it }
        val blockIdx = lineIndex / LINES_PER_CHUNK
        val lines = loadLineBlock(blockIdx)
        lines.getOrNull(lineIndex % LINES_PER_CHUNK).orEmpty()
    }

    fun onLineChanged(lineIndex: Int) {
        val total = _uiState.value.totalLines
        if (total <= 0) return
        val clamped = ReadingPositionMath.clampIndex(lineIndex, total)
        if (clamped == _uiState.value.currentLine) return
        _uiState.update { it.copy(currentLine = clamped) }
        viewModelScope.launch {
            libraryRepo.saveProgress(uriString, clamped, total)
        }
    }

    fun toggleBookmark(label: String) {
        val line = _uiState.value.currentLine
        viewModelScope.launch {
            val snippet = loadLine(line).take(100)
            libraryRepo.toggleBookmark(uriString, line, label, snippet)
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            libraryRepo.deleteBookmark(id)
        }
    }

    fun updateSearch(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchMatches = emptyList(), isSearching = false, activeMatchPos = -1) }
            return
        }
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSearching = true) }
            val activeIndex = index
            val matches = activeIndex?.search(
                query = query,
                normalizeArabic = true,
                maxResults = 200,
                isCancelled = { searchJob?.isActive == false },
            ).orEmpty()
            _uiState.update {
                it.copy(
                    isSearching = false,
                    searchMatches = matches,
                    activeMatchPos = if (matches.isNotEmpty()) 0 else -1,
                )
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = "", searchMatches = emptyList(), isSearching = false, activeMatchPos = -1) }
    }

    fun updatePrefs(transform: (ReaderPreferences) -> ReaderPreferences) {
        viewModelScope.launch {
            prefsRepo.update(transform)
        }
    }

    private fun closeIndex() {
        searchJob?.cancel()
        pageLineCache.evictAll()
        index?.close()
        index = null
    }

    override fun onCleared() {
        closeIndex()
        super.onCleared()
    }

    companion object {
        const val LINES_PER_CHUNK = 64
    }
}
