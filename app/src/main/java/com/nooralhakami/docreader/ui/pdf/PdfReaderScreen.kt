package com.nooralhakami.docreader.ui.pdf

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nooralhakami.docreader.R
import com.nooralhakami.docreader.core.reading.ReadingPositionMath
import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.nooralhakami.docreader.core.text.DirectionPreference
import com.nooralhakami.docreader.data.DocumentFormat
import com.nooralhakami.docreader.data.PdfFitMode
import com.nooralhakami.docreader.data.PdfLayoutMode
import com.nooralhakami.docreader.data.ReaderTheme
import com.nooralhakami.docreader.ui.components.BookmarksSheet
import com.nooralhakami.docreader.ui.components.BrightnessGestureOverlay
import com.nooralhakami.docreader.ui.components.EmptyOrErrorState
import com.nooralhakami.docreader.ui.components.JumpNumberDialog
import com.nooralhakami.docreader.ui.components.KeepScreenOnEffect
import com.nooralhakami.docreader.ui.components.OutlineSheet
import com.nooralhakami.docreader.ui.components.ReaderSettingsSheet
import com.nooralhakami.docreader.ui.components.ReaderTopBar
import com.nooralhakami.docreader.ui.components.StatusBanner
import com.nooralhakami.docreader.ui.components.TocRow
import com.nooralhakami.docreader.ui.components.WindowBrightnessEffect
import com.nooralhakami.docreader.ui.components.copyTextToClipboard
import com.nooralhakami.docreader.ui.components.sharePlainText
import com.nooralhakami.docreader.ui.theme.LocalReaderPalette
import com.nooralhakami.docreader.ui.theme.imageSafeNightModeColorMatrix
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun PdfReaderScreen(
    viewModel: PdfReaderViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }

    val useArabicDigits = state.prefs.useArabicIndicDigits
    val isDarkTheme = palette.isDark
    val nightFilter = remember(state.prefs.pdfNightInvert, isDarkTheme, state.prefs.theme) {
        if (state.prefs.pdfNightInvert || isDarkTheme) {
            ColorFilter.colorMatrix(
                imageSafeNightModeColorMatrix(isTrueBlack = state.prefs.theme == ReaderTheme.TRUE_BLACK)
            )
        } else {
            null
        }
    }

    var showChrome by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showToc by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }

    // Pinch zoom up to 500% (5.0f) & pan state
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPage by remember { mutableStateOf(0) }
    var scrubThumb by remember { mutableStateOf<Bitmap?>(null) }

    val listState = rememberLazyListState()
    val pagerState = rememberPagerState(
        initialPage = state.currentPage,
        pageCount = { state.pageCount.coerceAtLeast(1) },
    )

    KeepScreenOnEffect(state.prefs.keepScreenOn)
    WindowBrightnessEffect(state.prefs.windowBrightness)

    // Sync restored initial page once loaded
    LaunchedEffect(state.pageCount, state.prefs.pdfLayoutMode) {
        if (state.pageCount > 0) {
            if (state.prefs.pdfLayoutMode == PdfLayoutMode.CONTINUOUS) {
                listState.scrollToItem(state.currentPage.coerceIn(0, state.pageCount - 1))
            } else {
                pagerState.scrollToPage(state.currentPage.coerceIn(0, state.pageCount - 1))
            }
        }
    }

    // Track scroll position cleanly without blocking main thread
    LaunchedEffect(listState, state.prefs.pdfLayoutMode, state.pageCount) {
        if (state.prefs.pdfLayoutMode == PdfLayoutMode.CONTINUOUS && state.pageCount > 0) {
            snapshotFlow { listState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { idx -> viewModel.onPageChanged(idx, screenWidthPx) }
        }
    }

    LaunchedEffect(pagerState, state.prefs.pdfLayoutMode, state.pageCount) {
        if (state.prefs.pdfLayoutMode == PdfLayoutMode.SINGLE_PAGE && state.pageCount > 0) {
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect { idx -> viewModel.onPageChanged(idx, screenWidthPx) }
        }
    }

    fun jumpToPage(pageIdx: Int) {
        val target = ReadingPositionMath.clampIndex(pageIdx, state.pageCount)
        zoomScale = 1f
        panOffset = Offset.Zero
        viewModel.onPageChanged(target, screenWidthPx)
        scope.launch {
            if (state.prefs.pdfLayoutMode == PdfLayoutMode.CONTINUOUS) {
                listState.scrollToItem(target)
            } else if (state.prefs.pageTurnAnimation) {
                pagerState.animateScrollToPage(target)
            } else {
                pagerState.scrollToPage(target)
            }
        }
    }

    val pdfDir = when (state.prefs.directionPreference) {
        DirectionPreference.RTL -> LayoutDirection.Rtl
        DirectionPreference.LTR -> LayoutDirection.Ltr
        DirectionPreference.AUTO -> LocalLayoutDirection.current
    }

    Scaffold(containerColor = palette.background) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(palette.background),
        ) {
            when {
                state.isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = palette.accent)
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.loading), color = palette.onSurfaceVariant)
                        }
                    }
                }

                state.errorKind != PdfErrorKind.NONE -> {
                    val (titleRes, bodyRes) = when (state.errorKind) {
                        PdfErrorKind.EMPTY_FILE -> R.string.empty_file_title to R.string.empty_file_body
                        PdfErrorKind.PERMISSION_EXPIRED -> R.string.error_open_title to R.string.error_permission_expired
                        PdfErrorKind.PASSWORD_PROTECTED -> R.string.error_open_title to R.string.pdf_password_protected
                        else -> R.string.error_open_title to R.string.pdf_corrupt
                    }
                    EmptyOrErrorState(
                        title = stringResource(titleRes),
                        body = stringResource(bodyRes),
                        actionLabel = stringResource(R.string.back),
                        onAction = onBack,
                    )
                }

                else -> {
                    // Main zoomable PDF canvas
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(state.prefs.pdfLayoutMode) {
                                detectTapGestures(
                                    onTap = { showChrome = !showChrome },
                                    onDoubleTap = {
                                        if (zoomScale > 1.2f) {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            zoomScale = 2.5f
                                        }
                                    },
                                )
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (zoomScale * zoom).coerceIn(1f, 5f)
                                    zoomScale = nextScale
                                    panOffset = if (nextScale > 1f) {
                                        val maxPanX = (size.width * (nextScale - 1f)) / 2f
                                        val maxPanY = (size.height * (nextScale - 1f)) / 2f
                                        Offset(
                                            x = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY),
                                        )
                                    } else {
                                        Offset.Zero
                                    }
                                }
                            }
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = panOffset.x
                                translationY = panOffset.y
                            },
                    ) {
                        val renderWidth = remember(screenWidthPx, zoomScale) {
                            // Keep resolution bounded for weak devices even at 500% zoom
                            (screenWidthPx * zoomScale.coerceAtMost(1.8f)).roundToInt().coerceIn(480, 1920)
                        }

                        if (state.prefs.pdfLayoutMode == PdfLayoutMode.CONTINUOUS) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                userScrollEnabled = zoomScale <= 1.05f,
                            ) {
                                items(
                                    count = state.pageCount,
                                    key = { it },
                                ) { pageIdx ->
                                    val aspect = state.pageSizes.getOrNull(pageIdx)?.aspectRatio ?: 0.707f
                                    PdfPageItem(
                                        pageIndex = pageIdx,
                                        aspectRatio = aspect,
                                        targetWidthPx = renderWidth,
                                        fitPage = state.prefs.pdfFitMode == PdfFitMode.FIT_PAGE,
                                        isSearchHit = pageIdx in state.activeHitPageSet,
                                        nightColorFilter = nightFilter,
                                        getCached = viewModel::getCachedPage,
                                        render = viewModel::renderPage,
                                    )
                                }
                            }
                        } else {
                            CompositionLocalProvider(LocalLayoutDirection provides pdfDir) {
                                HorizontalPager(
                                    state = pagerState,
                                    userScrollEnabled = zoomScale <= 1.05f,
                                    modifier = Modifier.fillMaxSize(),
                                ) { pageIdx ->
                                    val aspect = state.pageSizes.getOrNull(pageIdx)?.aspectRatio ?: 0.707f
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PdfPageItem(
                                            pageIndex = pageIdx,
                                            aspectRatio = aspect,
                                            targetWidthPx = renderWidth,
                                            fitPage = state.prefs.pdfFitMode == PdfFitMode.FIT_PAGE,
                                            isSearchHit = pageIdx in state.activeHitPageSet,
                                            nightColorFilter = nightFilter,
                                            getCached = viewModel::getCachedPage,
                                            render = viewModel::renderPage,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Brightness edge gesture overlay
                    BrightnessGestureOverlay(
                        currentBrightness = state.prefs.windowBrightness,
                        useArabicIndicDigits = useArabicDigits,
                        onBrightnessChange = { b -> viewModel.updatePrefs { it.copy(windowBrightness = b) } },
                    )

                    // Top chrome & search bar
                    AnimatedVisibility(
                        visible = showChrome,
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        Column {
                            val pageStr = ArabicTextUtils.formatNumber(state.currentPage + 1, useArabicDigits)
                            val totalStr = ArabicTextUtils.formatNumber(state.pageCount, useArabicDigits)
                            ReaderTopBar(
                                title = state.title,
                                subtitle = stringResource(R.string.page_of, pageStr, totalStr),
                                isBookmarked = state.isCurrentPageBookmarked,
                                hasToc = state.outline.isNotEmpty(),
                                onBack = onBack,
                                onSearch = { showSearch = !showSearch },
                                onToggleBookmark = {
                                    viewModel.toggleBookmark(
                                        context.getString(R.string.bookmark_label_page, pageStr)
                                    )
                                },
                                onOpenBookmarks = { showBookmarks = true },
                                onOpenToc = { showToc = true },
                                onOpenSettings = { showSettings = true },
                            )
                            if (state.isRenderOnly) {
                                StatusBanner(message = stringResource(R.string.pdf_render_only_banner))
                            }
                            if (showSearch) {
                                PdfSearchOverlay(
                                    query = state.searchQuery,
                                    isSearching = state.isSearching,
                                    hits = state.searchHits,
                                    useArabicDigits = useArabicDigits,
                                    onQueryChange = viewModel::updateSearchQuery,
                                    onSelectHit = { hit ->
                                        jumpToPage(hit.pageIndex)
                                    },
                                    onClose = {
                                        showSearch = false
                                        viewModel.clearSearch()
                                    },
                                )
                            }
                        }
                    }

                    // Thumbnail preview bubble while scrubbing page slider
                    if (isScrubbing) {
                        Surface(
                            color = palette.surface.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 8.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 112.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                val thumb = scrubThumb
                                if (thumb != null && !thumb.isRecycled) {
                                    Image(
                                        bitmap = thumb.asImageBitmap(),
                                        contentDescription = null,
                                        colorFilter = nightFilter,
                                        modifier = Modifier
                                            .width(96.dp)
                                            .height(128.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                        contentScale = ContentScale.Fit,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = ArabicTextUtils.formatNumber(scrubPage + 1, useArabicDigits),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    // Bottom slider & quick controls bar
                    AnimatedVisibility(
                        visible = showChrome && state.pageCount > 0,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Surface(
                            color = palette.surface.copy(alpha = 0.96f),
                            tonalElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                if (state.pageCount > 1) {
                                    Slider(
                                        value = if (isScrubbing) scrubPage.toFloat() else state.currentPage.toFloat(),
                                        onValueChange = { value ->
                                            val p = value.roundToInt().coerceIn(0, state.pageCount - 1)
                                            isScrubbing = true
                                            scrubPage = p
                                            scope.launch {
                                                scrubThumb = viewModel.renderPage(p, 140, isThumbnail = true)
                                            }
                                        },
                                        onValueChangeFinished = {
                                            isScrubbing = false
                                            jumpToPage(scrubPage)
                                        },
                                        valueRange = 0f..(state.pageCount - 1).toFloat(),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    val pStr = ArabicTextUtils.formatNumber(state.currentPage + 1, useArabicDigits)
                                    val tStr = ArabicTextUtils.formatNumber(state.pageCount, useArabicDigits)
                                    TextButton(
                                        onClick = { showJumpDialog = true },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text("$pStr / $tStr", fontWeight = FontWeight.SemiBold)
                                    }
                                    if (zoomScale > 1.05f) {
                                        val zStr = ArabicTextUtils.formatNumber((zoomScale * 100f).roundToInt(), useArabicDigits)
                                        TextButton(
                                            onClick = {
                                                zoomScale = 1f
                                                panOffset = Offset.Zero
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.zoom_level, zStr))
                                        }
                                    }
                                    Row {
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
                                        if (!state.isRenderOnly) {
                                            IconButton(
                                                onClick = { viewModel.extractCurrentPageText() },
                                                modifier = Modifier.size(48.dp),
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_copy),
                                                    contentDescription = stringResource(R.string.select_text),
                                                    tint = palette.onBackground,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        ReaderSettingsSheet(
            format = DocumentFormat.PDF,
            prefs = state.prefs,
            onUpdatePrefs = viewModel::updatePrefs,
            onOpenBookmarks = { showBookmarks = true },
            onDismiss = { showSettings = false },
        )
    }

    if (showBookmarks) {
        BookmarksSheet(
            bookmarks = state.bookmarks,
            onSelect = { bm -> jumpToPage(bm.position) },
            onDelete = { bm -> viewModel.deleteBookmark(bm.id) },
            onDismiss = { showBookmarks = false },
        )
    }

    if (showToc) {
        OutlineSheet(
            entries = state.outline.map {
                TocRow(
                    title = it.title,
                    level = it.level,
                    targetIndex = it.pageIndex,
                    displayNumber = ArabicTextUtils.formatNumber(it.pageIndex + 1, useArabicDigits),
                )
            },
            onSelect = { pageIdx -> jumpToPage(pageIdx) },
            onDismiss = { showToc = false },
        )
    }

    if (showJumpDialog && state.pageCount > 0) {
        JumpNumberDialog(
            title = stringResource(R.string.jump_to_page),
            maxNumber = state.pageCount,
            currentNumber = state.currentPage + 1,
            onDismiss = { showJumpDialog = false },
            onJumpToOneBased = { oneBased ->
                jumpToPage(ReadingPositionMath.oneBasedToZeroBased(oneBased, state.pageCount))
            },
        )
    }

    if (state.isExtractingText || state.extractedText != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissExtractedText,
            title = { Text(stringResource(R.string.select_text)) },
            text = {
                if (state.isExtractingText) {
                    Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    val txt = state.extractedText.orEmpty()
                    if (txt.isBlank()) {
                        Text(stringResource(R.string.extracted_text_empty))
                    } else {
                        SelectionContainer {
                            Text(
                                text = txt,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .heightIn(max = 360.dp)
                                    .verticalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                val txt = state.extractedText.orEmpty()
                if (txt.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { sharePlainText(context, txt, state.title) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.share))
                        }
                        Button(
                            onClick = {
                                copyTextToClipboard(context, txt)
                                viewModel.dismissExtractedText()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.copy))
                        }
                    }
                } else {
                    Button(
                        onClick = viewModel::dismissExtractedText,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.close))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissExtractedText,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

@Composable
private fun PdfPageItem(
    pageIndex: Int,
    aspectRatio: Float,
    targetWidthPx: Int,
    fitPage: Boolean,
    isSearchHit: Boolean,
    nightColorFilter: ColorFilter?,
    getCached: (Int, Int, Boolean) -> Bitmap?,
    render: suspend (Int, Int, Boolean) -> Bitmap?,
) {
    val palette = LocalReaderPalette.current
    var bitmap by remember(pageIndex, targetWidthPx) {
        mutableStateOf(getCached(pageIndex, targetWidthPx, false))
    }

    LaunchedEffect(pageIndex, targetWidthPx) {
        if (bitmap == null || bitmap?.isRecycled == true) {
            bitmap = render(pageIndex, targetWidthPx, false)
        }
    }

    val pageMod = if (fitPage) {
        Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp, vertical = 2.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio.coerceIn(0.3f, 2.5f))
    }

    Box(
        modifier = pageMod
            .background(if (palette.isDark) palette.background else Color.White)
            .then(
                if (isSearchHit) Modifier.border(3.dp, palette.accent) else Modifier
            )
            .semantics { contentDescription = "PDF page ${pageIndex + 1}" },
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap
        if (current != null && !current.isRecycled) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                colorFilter = nightColorFilter,
                contentScale = if (fitPage) ContentScale.Fit else ContentScale.FillWidth,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = palette.accent,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun PdfSearchOverlay(
    query: String,
    isSearching: Boolean,
    hits: List<com.nooralhakami.docreader.reader.pdf.PdfSearchHit>,
    useArabicDigits: Boolean,
    onQueryChange: (String) -> Unit,
    onSelectHit: (com.nooralhakami.docreader.reader.pdf.PdfSearchHit) -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    Surface(color = palette.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text(stringResource(R.string.search_in_doc)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.close),
                    )
                }
            }
            if (isSearching) {
                Text(
                    text = stringResource(R.string.pdf_text_indexing),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else if (query.isNotBlank() && hits.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_matches),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else if (hits.isNotEmpty()) {
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp).padding(top = 4.dp)) {
                    items(hits) { hit ->
                        val pStr = ArabicTextUtils.formatNumber(hit.pageIndex + 1, useArabicDigits)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelectHit(hit) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = pStr,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent,
                                modifier = Modifier.width(42.dp),
                            )
                            Text(
                                text = hit.snippet,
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
