package com.nooralhakami.docreader.ui.markdown

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nooralhakami.docreader.core.encoding.EncodingDetector
import com.nooralhakami.docreader.core.markdown.MarkdownBlock
import com.nooralhakami.docreader.core.markdown.MarkdownBlockParser
import com.nooralhakami.docreader.core.markdown.MarkdownTocEntry
import com.nooralhakami.docreader.core.reading.ReadingPositionMath
import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.nooralhakami.docreader.core.text.TextDirectionHint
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

enum class MdErrorKind {
    NONE,
    EMPTY_FILE,
    PERMISSION_EXPIRED,
    READ_ERROR,
}

data class MarkdownReaderUiState(
    val uriString: String = "",
    val title: String = "",
    val isLoading: Boolean = true,
    val errorKind: MdErrorKind = MdErrorKind.NONE,
    val isLargeFile: Boolean = false,
    val baseDir: File? = null,
    val blocks: List<MarkdownBlock> = emptyList(),
    val rawLines: List<String> = emptyList(),
    val toc: List<MarkdownTocEntry> = emptyList(),
    val dominantDirection: TextDirectionHint = TextDirectionHint.NEUTRAL,
    val currentBlockIndex: Int = 0,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val searchQuery: String = "",
    val searchMatches: List<Int> = emptyList(), // block indices
    val activeMatchPos: Int = -1,
    val hadDecodeErrors: Boolean = false,
    val prefs: ReaderPreferences = ReaderPreferences(),
) {
    val isCurrentBookmarked: Boolean
        get() = bookmarks.any { it.position == currentBlockIndex }
}

class MarkdownReaderViewModel(
    private val uriString: String,
    private val libraryRepo: LibraryRepository,
    private val prefsRepo: ReaderPreferencesRepository,
    private val safHelper: SafDocumentHelper,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MarkdownReaderUiState(uriString = uriString))
    val uiState: StateFlow<MarkdownReaderUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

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
            _uiState.update { it.copy(isLoading = true, errorKind = MdErrorKind.NONE) }
            val uri = Uri.parse(uriString)
            val savedDoc = libraryRepo.getDocument(uriString)
            val displayName = savedDoc?.displayName
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "document.md"
            _uiState.update { it.copy(title = displayName) }

            val result = withContext(Dispatchers.IO) {
                try {
                    val tempFile = safHelper.openSeekableTempFile(uri, "md")
                    if (tempFile.length() == 0L) {
                        return@withContext LoadOutcome.Empty
                    }
                    val bytes = tempFile.readBytes()
                    val enc = EncodingDetector.detect(bytes)
                    val (text, hadErr) = EncodingDetector.decodeBytes(bytes, enc.charsetName)
                    val parsed = MarkdownBlockParser.parse(text)
                    val rawLines = text.split('\n').map { it.trimEnd('\r') }
                    LoadOutcome.Success(
                        baseDir = if (uri.scheme == "file") uri.path?.let { File(it).parentFile } else null,
                        blocks = parsed.blocks,
                        rawLines = rawLines,
                        toc = parsed.toc,
                        direction = parsed.dominantDirection,
                        hadDecodeErrors = hadErr || enc.hadReplacementErrors,
                        isLarge = bytes.size > 512 * 1024,
                    )
                } catch (_: SecurityException) {
                    LoadOutcome.Error(MdErrorKind.PERMISSION_EXPIRED)
                } catch (_: Exception) {
                    LoadOutcome.Error(MdErrorKind.READ_ERROR)
                }
            }

            when (result) {
                is LoadOutcome.Empty -> {
                    _uiState.update { it.copy(isLoading = false, errorKind = MdErrorKind.EMPTY_FILE) }
                }
                is LoadOutcome.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorKind = result.kind) }
                }
                is LoadOutcome.Success -> {
                    val restored = ReadingPositionMath.clampIndex(
                        savedDoc?.lastPosition ?: 0,
                        result.blocks.size,
                    )
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isLargeFile = result.isLarge,
                            baseDir = result.baseDir,
                            blocks = result.blocks,
                            rawLines = result.rawLines,
                            toc = result.toc,
                            dominantDirection = result.direction,
                            currentBlockIndex = restored,
                            hadDecodeErrors = result.hadDecodeErrors,
                        )
                    }
                    libraryRepo.saveProgress(uriString, restored, result.blocks.size)
                }
            }
        }
    }

    fun onBlockChanged(index: Int) {
        val total = _uiState.value.blocks.size
        if (total <= 0) return
        val safe = ReadingPositionMath.clampIndex(index, total)
        if (safe == _uiState.value.currentBlockIndex) return
        _uiState.update { it.copy(currentBlockIndex = safe) }
        viewModelScope.launch {
            libraryRepo.saveProgress(uriString, safe, total)
        }
    }

    fun toggleBookmark(label: String) {
        val idx = _uiState.value.currentBlockIndex
        val snippet = _uiState.value.blocks.getOrNull(idx)?.plainText.orEmpty().take(100)
        viewModelScope.launch {
            libraryRepo.toggleBookmark(uriString, idx, label, snippet)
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
            _uiState.update { it.copy(searchMatches = emptyList(), activeMatchPos = -1) }
            return
        }
        searchJob = viewModelScope.launch(Dispatchers.Default) {
            val blocks = _uiState.value.blocks
            val matches = ArrayList<Int>()
            for (i in blocks.indices) {
                if (matches.size >= 300) break
                if (ArabicTextUtils.matchesSearch(blocks[i].plainText, query, normalizeArabic = true)) {
                    matches.add(i)
                }
            }
            _uiState.update {
                it.copy(searchMatches = matches, activeMatchPos = if (matches.isNotEmpty()) 0 else -1)
            }
        }
    }

    fun stepSearchMatch(delta: Int): Int? {
        val state = _uiState.value
        if (state.searchMatches.isEmpty()) return null
        val nextPos = (state.activeMatchPos + delta + state.searchMatches.size) % state.searchMatches.size
        _uiState.update { it.copy(activeMatchPos = nextPos) }
        return state.searchMatches[nextPos]
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = "", searchMatches = emptyList(), activeMatchPos = -1) }
    }

    fun updatePrefs(transform: (ReaderPreferences) -> ReaderPreferences) {
        viewModelScope.launch {
            prefsRepo.update(transform)
        }
    }

    private sealed class LoadOutcome {
        data object Empty : LoadOutcome()
        data class Error(val kind: MdErrorKind) : LoadOutcome()
        data class Success(
            val baseDir: File?,
            val blocks: List<MarkdownBlock>,
            val rawLines: List<String>,
            val toc: List<MarkdownTocEntry>,
            val direction: TextDirectionHint,
            val hadDecodeErrors: Boolean,
            val isLarge: Boolean,
        ) : LoadOutcome()
    }
}
