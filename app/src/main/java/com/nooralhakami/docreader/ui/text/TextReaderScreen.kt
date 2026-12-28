package com.nooralhakami.docreader.ui.text

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nooralhakami.docreader.R
import com.nooralhakami.docreader.core.reading.ReadingPositionMath
import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.nooralhakami.docreader.data.DocumentFormat
import com.nooralhakami.docreader.ui.components.BookmarksSheet
import com.nooralhakami.docreader.ui.components.BrightnessGestureOverlay
import com.nooralhakami.docreader.ui.components.EmptyOrErrorState
import com.nooralhakami.docreader.ui.components.JumpNumberDialog
import com.nooralhakami.docreader.ui.components.KeepScreenOnEffect
import com.nooralhakami.docreader.ui.components.ReaderSettingsSheet
import com.nooralhakami.docreader.ui.components.ReaderTopBar
import com.nooralhakami.docreader.ui.components.StatusBanner
import com.nooralhakami.docreader.ui.components.WindowBrightnessEffect
import com.nooralhakami.docreader.ui.theme.LocalReaderPalette
import com.nooralhakami.docreader.ui.theme.toComposeFontFamily
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun TextReaderScreen(
    viewModel: TextReaderViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val useArabicDigits = state.prefs.useArabicIndicDigits
    val isRtl = ArabicTextUtils.resolveIsRtl(
        preference = state.prefs.directionPreference,
        hint = state.dominantDirection,
    )
    val layoutDir = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val fontFamily = state.prefs.fontChoice.toComposeFontFamily()
    val textAlign = if (state.prefs.justifyText) TextAlign.Justify else TextAlign.Start

    var showSettings by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }

    KeepScreenOnEffect(state.prefs.keepScreenOn)
    WindowBrightnessEffect(state.prefs.windowBrightness)

    LaunchedEffect(state.totalLines, state.cacheVersion) {
        if (state.totalLines > 0) {
            listState.scrollToItem(state.currentLine.coerceIn(0, state.totalLines - 1))
        }
    }

    LaunchedEffect(listState, state.totalLines) {
        if (state.totalLines > 0) {
            snapshotFlow { listState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { idx -> viewModel.onLineChanged(idx) }
        }
    }

    fun jumpToLine(zeroBasedLine: Int) {
        val target = ReadingPositionMath.clampIndex(zeroBasedLine, state.totalLines)
        viewModel.onLineChanged(target)
        scope.launch { listState.scrollToItem(target) }
    }

    Scaffold(containerColor = palette.background) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(palette.background),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val curLineStr = ArabicTextUtils.formatNumber(state.currentLine + 1, useArabicDigits)
                val totLineStr = ArabicTextUtils.formatNumber(state.totalLines.coerceAtLeast(1), useArabicDigits)
                val encSub = if (state.detectedEncodingLabel.isNotBlank()) {
                    stringResource(R.string.encoding_detected, state.detectedEncodingLabel)
                } else null

                ReaderTopBar(
                    title = state.title,
                    subtitle = if (state.totalLines > 0) {
                        listOfNotNull(stringResource(R.string.line_of, curLineStr, totLineStr), encSub)
                            .joinToString(" · ")
                    } else null,
                    isBookmarked = state.isCurrentBookmarked,
                    hasToc = false,
                    onBack = onBack,
                    onSearch = { showSearch = !showSearch },
                    onToggleBookmark = {
                        viewModel.toggleBookmark(context.getString(R.string.bookmark_label_line, curLineStr))
                    },
                    onOpenBookmarks = { showBookmarks = true },
                    onOpenToc = {},
                    onOpenSettings = { showSettings = true },
                )

                if (state.hadDecodeErrors) {
                    StatusBanner(
                        message = stringResource(R.string.encoding_broken_banner),
                        actionLabel = stringResource(R.string.encoding_label),
                        onAction = { showSettings = true },
                    )
                }

                if (showSearch) {
                    Surface(color = palette.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = state.searchQuery,
                                    onValueChange = viewModel::updateSearch,
                                    placeholder = { Text(stringResource(R.string.search_in_doc)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        showSearch = false
                                        viewModel.clearSearch()
                                    },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
                                }
                            }
                            if (state.searchQuery.isNotBlank() && !state.isSearching && state.searchMatches.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.no_matches),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            } else if (state.searchMatches.isNotEmpty()) {
                                LazyColumn(modifier = Modifier.heightIn(max = 180.dp).padding(top = 4.dp)) {
                                    items(state.searchMatches) { hit ->
                                        val lnStr = ArabicTextUtils.formatNumber(hit.lineIndex + 1, useArabicDigits)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clickable { jumpToLine(hit.lineIndex) }
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = lnStr,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.accent,
                                                modifier = Modifier.width(56.dp),
                                            )
                                            Text(
                                                text = hit.preview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.onBackground,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }

                when {
                    state.isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.accent)
                        }
                    }

                    state.errorKind != TxtErrorKind.NONE -> {
                        val (tRes, bRes) = when (state.errorKind) {
                            TxtErrorKind.EMPTY_FILE -> R.string.empty_file_title to R.string.empty_file_body
                            TxtErrorKind.PERMISSION_EXPIRED -> R.string.error_open_title to R.string.error_permission_expired
                            else -> R.string.error_open_title to R.string.unsupported_format
                        }
                        EmptyOrErrorState(
                            title = stringResource(tRes),
                            body = stringResource(bRes),
                            actionLabel = stringResource(R.string.back),
                            onAction = onBack,
                        )
                    }

                    else -> {
                        val matchLineSet = remember(state.searchMatches) {
                            state.searchMatches.map { it.lineIndex }.toHashSet()
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                            SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(
                                    state = listState,
                                    contentPadding = PaddingValues(
                                        horizontal = state.prefs.horizontalMarginDp.dp,
                                        vertical = 14.dp,
                                    ),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(
                                        count = state.totalLines,
                                        key = { it },
                                    ) { lineIdx ->
                                        val lineText by produceState(
                                            initialValue = viewModel.getCachedLine(lineIdx) ?: "",
                                            lineIdx,
                                            state.cacheVersion,
                                        ) {
                                            value = viewModel.loadLine(lineIdx)
                                        }
                                        val isHit = lineIdx in matchLineSet
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (isHit) palette.accent.copy(alpha = 0.16f)
                                                    else palette.background
                                                )
                                                .padding(vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = lineText.ifEmpty { " " },
                                                style = TextStyle(
                                                    fontFamily = fontFamily,
                                                    fontSize = state.prefs.fontSizeSp.sp,
                                                    lineHeight = (state.prefs.fontSizeSp * state.prefs.lineSpacingMultiplier).sp,
                                                    color = palette.onBackground,
                                                    textAlign = textAlign,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Compact bottom bar with Jump to Line + Bookmarks
                        Surface(
                            color = palette.surface.copy(alpha = 0.96f),
                            tonalElevation = 3.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                TextButton(
                                    onClick = { showJumpDialog = true },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.jump_to_line) + " ($curLineStr / $totLineStr)")
                                }
                                IconButton(
                                    onClick = { showBookmarks = true },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_bookmark_outline),
                                        contentDescription = stringResource(R.string.bookmarks),
                                        tint = palette.onBackground,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            BrightnessGestureOverlay(
                currentBrightness = state.prefs.windowBrightness,
                useArabicIndicDigits = useArabicDigits,
                onBrightnessChange = { b -> viewModel.updatePrefs { it.copy(windowBrightness = b) } },
            )
        }
    }

    if (showSettings) {
        ReaderSettingsSheet(
            format = DocumentFormat.TEXT,
            prefs = state.prefs,
            currentEncodingCharset = state.encodingOverride,
            onUpdatePrefs = viewModel::updatePrefs,
            onOpenBookmarks = { showBookmarks = true },
            onSelectEncoding = { charset ->
                viewModel.selectEncoding(charset)
            },
            onDismiss = { showSettings = false },
        )
    }

    if (showBookmarks) {
        BookmarksSheet(
            bookmarks = state.bookmarks,
            onSelect = { bm -> jumpToLine(bm.position) },
            onDelete = { bm -> viewModel.deleteBookmark(bm.id) },
            onDismiss = { showBookmarks = false },
        )
    }

    if (showJumpDialog && state.totalLines > 0) {
        JumpNumberDialog(
            title = stringResource(R.string.jump_to_line),
            maxNumber = state.totalLines,
            currentNumber = state.currentLine + 1,
            onDismiss = { showJumpDialog = false },
            onJumpToOneBased = { oneBased ->
                jumpToLine(ReadingPositionMath.oneBasedToZeroBased(oneBased, state.totalLines))
            },
        )
    }
}
