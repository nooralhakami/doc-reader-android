package com.nooralhakami.docreader.ui.markdown

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nooralhakami.docreader.R
import com.nooralhakami.docreader.core.markdown.MarkdownBlock
import com.nooralhakami.docreader.core.markdown.SpanStyleType
import com.nooralhakami.docreader.core.markdown.StyledText
import com.nooralhakami.docreader.core.markdown.TableAlignment
import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.nooralhakami.docreader.core.text.TextDirectionHint
import com.nooralhakami.docreader.data.DocumentFormat
import com.nooralhakami.docreader.data.MarkdownViewMode
import com.nooralhakami.docreader.ui.components.BookmarksSheet
import com.nooralhakami.docreader.ui.components.BrightnessGestureOverlay
import com.nooralhakami.docreader.ui.components.EmptyOrErrorState
import com.nooralhakami.docreader.ui.components.KeepScreenOnEffect
import com.nooralhakami.docreader.ui.components.OutlineSheet
import com.nooralhakami.docreader.ui.components.ReaderSettingsSheet
import com.nooralhakami.docreader.ui.components.ReaderTopBar
import com.nooralhakami.docreader.ui.components.StatusBanner
import com.nooralhakami.docreader.ui.components.TocRow
import com.nooralhakami.docreader.ui.components.WindowBrightnessEffect
import com.nooralhakami.docreader.ui.components.copyTextToClipboard
import com.nooralhakami.docreader.ui.theme.LocalReaderPalette
import com.nooralhakami.docreader.ui.theme.toComposeFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun MarkdownReaderScreen(
    viewModel: MarkdownReaderViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val useArabicDigits = state.prefs.useArabicIndicDigits
    val isRtlDoc = ArabicTextUtils.resolveIsRtl(
        preference = state.prefs.directionPreference,
        hint = state.dominantDirection,
    )
    val layoutDir = if (isRtlDoc) LayoutDirection.Rtl else LayoutDirection.Ltr

    val renderedListState = rememberLazyListState()
    val rawListState = rememberLazyListState()

    var showSettings by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showToc by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }

    KeepScreenOnEffect(state.prefs.keepScreenOn)
    WindowBrightnessEffect(state.prefs.windowBrightness)

    LaunchedEffect(state.blocks.size) {
        if (state.blocks.isNotEmpty()) {
            renderedListState.scrollToItem(state.currentBlockIndex.coerceIn(0, state.blocks.size - 1))
        }
    }

    LaunchedEffect(renderedListState, state.blocks.size) {
        if (state.blocks.isNotEmpty()) {
            snapshotFlow { renderedListState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { idx -> viewModel.onBlockChanged(idx) }
        }
    }

    fun openExternalLink(url: String) {
        if (url.isBlank()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.md_open_link_failed), Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(containerColor = palette.background) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(palette.background),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val secStr = ArabicTextUtils.formatNumber(state.currentBlockIndex + 1, useArabicDigits)
                val totStr = ArabicTextUtils.formatNumber(state.blocks.size.coerceAtLeast(1), useArabicDigits)
                ReaderTopBar(
                    title = state.title,
                    subtitle = if (state.blocks.isNotEmpty()) "$secStr / $totStr" else null,
                    isBookmarked = state.isCurrentBookmarked,
                    hasToc = state.toc.isNotEmpty(),
                    onBack = onBack,
                    onSearch = { showSearch = !showSearch },
                    onToggleBookmark = {
                        viewModel.toggleBookmark(context.getString(R.string.bookmark_label_section, secStr))
                    },
                    onOpenBookmarks = { showBookmarks = true },
                    onOpenToc = { showToc = true },
                    onOpenSettings = { showSettings = true },
                )

                // Quick Rendered / Raw / Split mode switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        MarkdownViewMode.RENDERED to R.string.md_rendered,
                        MarkdownViewMode.RAW to R.string.md_raw,
                        MarkdownViewMode.SPLIT to R.string.md_split,
                    ).forEach { (mode, res) ->
                        FilterChip(
                            selected = state.prefs.markdownViewMode == mode,
                            onClick = { viewModel.updatePrefs { it.copy(markdownViewMode = mode) } },
                            label = { Text(stringResource(res)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                if (state.isLargeFile) {
                    StatusBanner(message = stringResource(R.string.md_large_notice))
                }
                if (state.hadDecodeErrors) {
                    StatusBanner(message = stringResource(R.string.encoding_broken_banner))
                }

                if (showSearch) {
                    Surface(color = palette.surface, tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = viewModel::updateSearch,
                                placeholder = { Text(stringResource(R.string.search_in_doc)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.searchMatches.isNotEmpty()) {
                                val mStr = ArabicTextUtils.formatNumber(state.activeMatchPos + 1, useArabicDigits)
                                val totM = ArabicTextUtils.formatNumber(state.searchMatches.size, useArabicDigits)
                                TextButton(
                                    onClick = {
                                        viewModel.stepSearchMatch(1)?.let { target ->
                                            scope.launch { renderedListState.scrollToItem(target) }
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.match_count, mStr, totM))
                                }
                            }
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
                    }
                }

                when {
                    state.isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.accent)
                        }
                    }

                    state.errorKind != MdErrorKind.NONE -> {
                        val (tRes, bRes) = when (state.errorKind) {
                            MdErrorKind.EMPTY_FILE -> R.string.empty_file_title to R.string.empty_file_body
                            MdErrorKind.PERMISSION_EXPIRED -> R.string.error_open_title to R.string.error_permission_expired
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
                        val matchSet = remember(state.searchMatches) { state.searchMatches.toHashSet() }
                        when (state.prefs.markdownViewMode) {
                            MarkdownViewMode.RENDERED -> {
                                RenderedMarkdownList(
                                    blocks = state.blocks,
                                    baseDir = state.baseDir,
                                    layoutDirection = layoutDir,
                                    listState = renderedListState,
                                    matchSet = matchSet,
                                    prefs = state.prefs,
                                    onLinkClick = ::openExternalLink,
                                    onCopyCode = { code ->
                                        copyTextToClipboard(context, code)
                                        Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            MarkdownViewMode.RAW -> {
                                RawMarkdownList(
                                    lines = state.rawLines,
                                    wrapLines = state.prefs.markdownWrapRaw,
                                    layoutDirection = layoutDir,
                                    listState = rawListState,
                                    prefs = state.prefs,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            MarkdownViewMode.SPLIT -> {
                                Column(modifier = Modifier.weight(1f)) {
                                    RenderedMarkdownList(
                                        blocks = state.blocks,
                                        baseDir = state.baseDir,
                                        layoutDirection = layoutDir,
                                        listState = renderedListState,
                                        matchSet = matchSet,
                                        prefs = state.prefs,
                                        onLinkClick = ::openExternalLink,
                                        onCopyCode = { code ->
                                            copyTextToClipboard(context, code)
                                            Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    HorizontalDivider(thickness = 2.dp, color = palette.accent.copy(alpha = 0.5f))
                                    RawMarkdownList(
                                        lines = state.rawLines,
                                        wrapLines = state.prefs.markdownWrapRaw,
                                        layoutDirection = layoutDir,
                                        listState = rawListState,
                                        prefs = state.prefs,
                                        modifier = Modifier.weight(1f),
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
            format = DocumentFormat.MARKDOWN,
            prefs = state.prefs,
            onUpdatePrefs = viewModel::updatePrefs,
            onOpenBookmarks = { showBookmarks = true },
            onDismiss = { showSettings = false },
        )
    }
    if (showBookmarks) {
        BookmarksSheet(
            bookmarks = state.bookmarks,
            onSelect = { bm -> scope.launch { renderedListState.scrollToItem(bm.position.coerceIn(0, (state.blocks.size - 1).coerceAtLeast(0))) } },
            onDelete = { bm -> viewModel.deleteBookmark(bm.id) },
            onDismiss = { showBookmarks = false },
        )
    }
    if (showToc) {
        OutlineSheet(
            entries = state.toc.map {
                TocRow(
                    title = it.title,
                    level = it.level,
                    targetIndex = it.blockIndex,
                    displayNumber = "H${it.level}",
                )
            },
            onSelect = { idx -> scope.launch { renderedListState.scrollToItem(idx.coerceIn(0, (state.blocks.size - 1).coerceAtLeast(0))) } },
            onDismiss = { showToc = false },
        )
    }
}

@Composable
private fun RenderedMarkdownList(
    blocks: List<MarkdownBlock>,
    baseDir: File?,
    layoutDirection: LayoutDirection,
    listState: androidx.compose.foundation.lazy.LazyListState,
    matchSet: Set<Int>,
    prefs: com.nooralhakami.docreader.data.ReaderPreferences,
    onLinkClick: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val fontFamily = prefs.fontChoice.toComposeFontFamily()
    val align = if (prefs.justifyText) TextAlign.Justify else TextAlign.Start

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        SelectionContainer(modifier = modifier.fillMaxWidth()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    horizontal = prefs.horizontalMarginDp.dp,
                    vertical = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(blocks, key = { _, block -> block.id }) { index, block ->
                    val highlightedBg = if (index in matchSet) palette.accent.copy(alpha = 0.14f) else palette.background
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(highlightedBg),
                    ) {
                        when (block) {
                            is MarkdownBlock.HeadingBlock -> {
                                val mult = when (block.level) {
                                    1 -> 1.55f
                                    2 -> 1.35f
                                    3 -> 1.2f
                                    else -> 1.08f
                                }
                                StyledClickableBlock(
                                    styled = block.content,
                                    textStyle = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = (prefs.fontSizeSp * mult).sp,
                                        lineHeight = (prefs.fontSizeSp * mult * 1.28f).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.onBackground,
                                        textAlign = TextAlign.Start,
                                    ),
                                    blockDir = block.direction,
                                    fallbackDir = layoutDirection,
                                    onLinkClick = onLinkClick,
                                )
                            }

                            is MarkdownBlock.ParagraphBlock -> {
                                StyledClickableBlock(
                                    styled = block.content,
                                    textStyle = TextStyle(
                                        fontFamily = fontFamily,
                                        fontSize = prefs.fontSizeSp.sp,
                                        lineHeight = (prefs.fontSizeSp * prefs.lineSpacingMultiplier).sp,
                                        color = palette.onBackground,
                                        textAlign = align,
                                    ),
                                    blockDir = block.direction,
                                    fallbackDir = layoutDirection,
                                    onLinkClick = onLinkClick,
                                )
                            }

                            is MarkdownBlock.QuoteBlock -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.surface.copy(alpha = 0.65f))
                                        .padding(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .heightIn(min = 24.dp)
                                            .background(palette.accent, RoundedCornerShape(2.dp)),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    StyledClickableBlock(
                                        styled = block.content,
                                        textStyle = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = prefs.fontSizeSp.sp,
                                            lineHeight = (prefs.fontSizeSp * prefs.lineSpacingMultiplier).sp,
                                            fontStyle = FontStyle.Italic,
                                            color = palette.onSurfaceVariant,
                                            textAlign = align,
                                        ),
                                        blockDir = block.direction,
                                        fallbackDir = layoutDirection,
                                        onLinkClick = onLinkClick,
                                    )
                                }
                            }

                            is MarkdownBlock.ListItemBlock -> {
                                val marker = when {
                                    block.isTask && block.isChecked -> "☑"
                                    block.isTask -> "☐"
                                    block.ordered -> "${ArabicTextUtils.formatNumber(block.orderNumber, prefs.useArabicIndicDigits)}."
                                    else -> "•"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (block.depth * 18).dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        text = marker,
                                        style = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = prefs.fontSizeSp.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.accent,
                                        ),
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                    StyledClickableBlock(
                                        styled = block.content,
                                        textStyle = TextStyle(
                                            fontFamily = fontFamily,
                                            fontSize = prefs.fontSizeSp.sp,
                                            lineHeight = (prefs.fontSizeSp * prefs.lineSpacingMultiplier).sp,
                                            color = palette.onBackground,
                                            textDecoration = if (block.isTask && block.isChecked) TextDecoration.LineThrough else null,
                                            textAlign = align,
                                        ),
                                        blockDir = block.direction,
                                        fallbackDir = layoutDirection,
                                        onLinkClick = onLinkClick,
                                    )
                                }
                            }

                            is MarkdownBlock.CodeBlock -> {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.codeBackground)
                                            .border(1.dp, palette.divider, RoundedCornerShape(10.dp)),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = block.language.ifBlank { "code" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.onSurfaceVariant,
                                            )
                                            TextButton(
                                                onClick = { onCopyCode(block.code) },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) {
                                                Text(stringResource(R.string.md_copy_code))
                                            }
                                        }
                                        HorizontalDivider(color = palette.divider)
                                        Text(
                                            text = block.code,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = (prefs.fontSizeSp * 0.85f).sp,
                                            lineHeight = (prefs.fontSizeSp * 1.25f).sp,
                                            color = palette.onBackground,
                                            softWrap = false,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(12.dp),
                                        )
                                    }
                                }
                            }

                            is MarkdownBlock.TableBlockModel -> {
                                MarkdownTableView(
                                    headers = block.headers,
                                    rows = block.rows,
                                    alignments = block.alignments,
                                    fontFamily = fontFamily,
                                    fontSizeSp = prefs.fontSizeSp,
                                    onLinkClick = onLinkClick,
                                )
                            }

                            is MarkdownBlock.ImageBlock -> {
                                LocalMarkdownImage(
                                    alt = block.alt,
                                    source = block.source,
                                    baseDir = baseDir,
                                )
                            }

                            is MarkdownBlock.RuleBlock -> {
                                HorizontalDivider(
                                    color = palette.divider,
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyledClickableBlock(
    styled: StyledText,
    textStyle: TextStyle,
    blockDir: TextDirectionHint,
    fallbackDir: LayoutDirection,
    onLinkClick: (String) -> Unit,
) {
    val palette = LocalReaderPalette.current
    val resolvedDir = when (blockDir) {
        TextDirectionHint.RTL -> LayoutDirection.Rtl
        TextDirectionHint.LTR -> LayoutDirection.Ltr
        TextDirectionHint.NEUTRAL -> fallbackDir
    }
    val annotated = remember(styled, palette) {
        buildAnnotatedString {
            append(styled.text)
            for (span in styled.spans) {
                val s = span.start.coerceIn(0, styled.text.length)
                val e = span.end.coerceIn(s, styled.text.length)
                if (s == e) continue
                when (span.style) {
                    SpanStyleType.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), s, e)
                    SpanStyleType.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, e)
                    SpanStyleType.CODE -> addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = palette.codeBackground,
                        ),
                        s,
                        e,
                    )
                    SpanStyleType.STRIKETHROUGH -> addStyle(
                        SpanStyle(textDecoration = TextDecoration.LineThrough),
                        s,
                        e,
                    )
                    SpanStyleType.LINK -> {
                        addStyle(
                            SpanStyle(
                                color = palette.accent,
                                textDecoration = TextDecoration.Underline,
                            ),
                            s,
                            e,
                        )
                        val targetUrl = span.target
                        if (!targetUrl.isNullOrBlank()) {
                            addStringAnnotation(tag = "URL", annotation = targetUrl, start = s, end = e)
                        }
                    }
                }
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides resolvedDir) {
        if (styled.spans.any { it.style == SpanStyleType.LINK }) {
            @Suppress("DEPRECATION")
            ClickableText(
                text = annotated,
                style = textStyle,
                onClick = { offset ->
                    annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                        .firstOrNull()?.let { onLinkClick(it.item) }
                },
            )
        } else {
            Text(text = annotated, style = textStyle)
        }
    }
}

@Composable
private fun MarkdownTableView(
    headers: List<StyledText>,
    rows: List<List<StyledText>>,
    alignments: List<TableAlignment>,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    onLinkClick: (String) -> Unit,
) {
    val palette = LocalReaderPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, palette.divider, RoundedCornerShape(8.dp)),
    ) {
        if (headers.isNotEmpty()) {
            Row(modifier = Modifier.background(palette.surfaceVariant)) {
                headers.forEachIndexed { idx, cell ->
                    TableCellView(
                        text = cell,
                        bold = true,
                        alignment = alignments.getOrNull(idx) ?: TableAlignment.START,
                        fontFamily = fontFamily,
                        fontSizeSp = fontSizeSp * 0.9f,
                        onLinkClick = onLinkClick,
                    )
                }
            }
            HorizontalDivider(color = palette.divider)
        }
        rows.forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier.background(
                    if (rIdx % 2 == 0) palette.background else palette.surface.copy(alpha = 0.5f)
                )
            ) {
                val cols = maxOf(headers.size, row.size)
                for (cIdx in 0 until cols) {
                    TableCellView(
                        text = row.getOrNull(cIdx) ?: StyledText(""),
                        bold = false,
                        alignment = alignments.getOrNull(cIdx) ?: TableAlignment.START,
                        fontFamily = fontFamily,
                        fontSizeSp = fontSizeSp * 0.88f,
                        onLinkClick = onLinkClick,
                    )
                }
            }
            if (rIdx < rows.lastIndex) {
                HorizontalDivider(color = palette.divider.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun TableCellView(
    text: StyledText,
    bold: Boolean,
    alignment: TableAlignment,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    onLinkClick: (String) -> Unit,
) {
    val palette = LocalReaderPalette.current
    val textAlign = when (alignment) {
        TableAlignment.CENTER -> TextAlign.Center
        TableAlignment.END -> TextAlign.End
        TableAlignment.START -> TextAlign.Start
    }
    Box(
        modifier = Modifier
            .width(140.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        StyledClickableBlock(
            styled = text,
            textStyle = TextStyle(
                fontFamily = fontFamily,
                fontSize = fontSizeSp.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                color = palette.onBackground,
                textAlign = textAlign,
            ),
            blockDir = ArabicTextUtils.detectDirection(text.text),
            fallbackDir = LocalLayoutDirection.current,
            onLinkClick = onLinkClick,
        )
    }
}

@Composable
private fun LocalMarkdownImage(
    alt: String,
    source: String,
    baseDir: File?,
) {
    val palette = LocalReaderPalette.current
    val isRemote = source.startsWith("http://", true) || source.startsWith("https://", true)

    if (isRemote) {
        Surface(
            color = palette.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "${stringResource(R.string.md_remote_image_offline)}${if (alt.isNotBlank()) ": $alt" else ""}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        }
        return
    }

    val bitmap by produceState<Bitmap?>(initialValue = null, source, baseDir) {
        value = withContext(Dispatchers.IO) {
            val file = when {
                source.startsWith("file://") -> Uri.parse(source).path?.let { File(it) }
                baseDir != null -> File(baseDir, source)
                else -> File(source)
            }
            if (file == null || !file.exists() || !file.canRead()) return@withContext null
            decodeDownsampledBitmap(file, maxDimension = 1080)
        }
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = alt.ifBlank { source },
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
    } else if (alt.isNotBlank()) {
        Text(
            text = "[$alt]",
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant,
        )
    }
}

/**
 * Downsamples local images with `inSampleSize` so huge images never blow RAM on weak devices.
 */
private fun decodeDownsampledBitmap(file: File, maxDimension: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun RawMarkdownList(
    lines: List<String>,
    wrapLines: Boolean,
    layoutDirection: LayoutDirection,
    listState: androidx.compose.foundation.lazy.LazyListState,
    prefs: com.nooralhakami.docreader.data.ReaderPreferences,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val horizontalScroll = rememberScrollState()
    val contentMod = if (wrapLines) {
        Modifier.fillMaxSize()
    } else {
        Modifier.fillMaxSize().horizontalScroll(horizontalScroll)
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        SelectionContainer(modifier = modifier.fillMaxWidth().background(palette.codeBackground)) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    horizontal = prefs.horizontalMarginDp.dp,
                    vertical = 12.dp,
                ),
                modifier = contentMod,
            ) {
                itemsIndexed(lines, key = { idx, _ -> idx }) { idx, line ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = ArabicTextUtils.formatNumber(idx + 1, prefs.useArabicIndicDigits),
                            fontFamily = FontFamily.Monospace,
                            fontSize = (prefs.fontSizeSp * 0.72f).sp,
                            color = palette.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.width(40.dp).padding(end = 6.dp),
                        )
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = (prefs.fontSizeSp * 0.85f).sp,
                            lineHeight = (prefs.fontSizeSp * prefs.lineSpacingMultiplier * 0.9f).sp,
                            color = palette.onBackground,
                            softWrap = wrapLines,
                        )
                    }
                }
            }
        }
    }
}
