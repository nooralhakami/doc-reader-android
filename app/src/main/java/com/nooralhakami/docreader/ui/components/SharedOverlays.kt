package com.nooralhakami.docreader.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nooralhakami.docreader.R
import com.nooralhakami.docreader.core.encoding.SupportedEncoding
import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.nooralhakami.docreader.core.text.DirectionPreference
import com.nooralhakami.docreader.data.BookmarkEntity
import com.nooralhakami.docreader.data.DocumentFormat
import com.nooralhakami.docreader.data.FontChoice
import com.nooralhakami.docreader.data.MarkdownViewMode
import com.nooralhakami.docreader.data.PdfFitMode
import com.nooralhakami.docreader.data.PdfLayoutMode
import com.nooralhakami.docreader.data.ReaderPreferences
import com.nooralhakami.docreader.data.ReaderTheme
import com.nooralhakami.docreader.ui.theme.LocalReaderPalette
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Keeps the screen awake while the reader composable is active when [enabled] is true.
 */
@Composable
fun KeepScreenOnEffect(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(enabled, context) {
        val window = (context as? Activity)?.window
        if (enabled) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

/**
 * Applies persisted window brightness (-1f = follow system brightness).
 */
@Composable
fun WindowBrightnessEffect(brightness: Float) {
    val context = LocalContext.current
    DisposableEffect(brightness, context) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val params = window.attributes
            params.screenBrightness = if (brightness in 0.01f..1f) brightness else -1f
            window.attributes = params
        }
        onDispose { }
    }
}

/**
 * Edge vertical-drag gesture overlay for instant reading brightness adjustment.
 * Uses a narrow 28 dp touch strip along the start edge so it never steals normal page scrolls.
 */
@Composable
fun BrightnessGestureOverlay(
    currentBrightness: Float,
    useArabicIndicDigits: Boolean,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showHud by remember { mutableStateOf(false) }
    var hudLevel by remember { mutableFloatStateOf(if (currentBrightness in 0.01f..1f) currentBrightness else 0.5f) }
    var interactionTick by remember { mutableStateOf(0) }

    LaunchedEffect(interactionTick) {
        if (interactionTick > 0) {
            showHud = true
            delay(1100)
            showHud = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(26.dp)
                .fillMaxHeight(0.7f)
                .semantics { contentDescription = context.getString(R.string.brightness) }
                .pointerInput(currentBrightness) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            if (currentBrightness !in 0.01f..1f) {
                                val sys = (context as? Activity)?.window?.attributes?.screenBrightness ?: 0.5f
                                hudLevel = if (sys in 0.01f..1f) sys else 0.5f
                            } else {
                                hudLevel = currentBrightness
                            }
                            interactionTick++
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val delta = -dragAmount / (size.height.coerceAtLeast(1) * 0.9f)
                            hudLevel = (hudLevel + delta).coerceIn(0.05f, 1.0f)
                            onBrightnessChange(hudLevel)
                            interactionTick++
                        },
                    )
                },
        )

        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val pct = ArabicTextUtils.formatNumber((hudLevel * 100f).roundToInt(), useArabicIndicDigits)
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_brightness),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "${stringResource(R.string.brightness)} $pct%",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/**
 * Shared compact top bar for all three readers (48 dp minimum touch targets).
 */
@Composable
fun ReaderTopBar(
    title: String,
    subtitle: String?,
    isBookmarked: Boolean,
    hasToc: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenToc: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    Surface(
        color = palette.surface.copy(alpha = 0.96f),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.back),
                    tint = palette.onBackground,
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onSearch, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.search),
                    tint = palette.onBackground,
                )
            }
            if (hasToc) {
                IconButton(onClick = onOpenToc, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_toc),
                        contentDescription = stringResource(R.string.table_of_contents),
                        tint = palette.onBackground,
                    )
                }
            }
            IconButton(onClick = onToggleBookmark, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(
                        if (isBookmarked) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark_outline
                    ),
                    contentDescription = stringResource(
                        if (isBookmarked) R.string.bookmark_remove else R.string.bookmark_add
                    ),
                    tint = if (isBookmarked) palette.accent else palette.onBackground,
                )
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_tune),
                    contentDescription = stringResource(R.string.settings),
                    tint = palette.onBackground,
                )
            }
        }
    }
    // Note: onOpenBookmarks is accessible inside ReaderSettingsSheet & reader bottom bar.
    val _unused = onOpenBookmarks
}

@Composable
fun StatusBanner(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    Surface(
        color = palette.surfaceVariant,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = palette.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(actionLabel, color = palette.accent)
                }
            }
        }
    }
}

@Composable
fun EmptyOrErrorState(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 360.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_doc),
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                Button(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun JumpNumberDialog(
    title: String,
    maxNumber: Int,
    currentNumber: Int,
    onDismiss: () -> Unit,
    onJumpToOneBased: (Int) -> Unit,
) {
    var input by remember { mutableStateOf(currentNumber.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { raw ->
                    input = ArabicTextUtils.formatDigits(raw, useArabicIndic = false).filter { it.isDigit() }
                },
                label = { Text("1 – $maxNumber") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = {
                    val parsed = input.toIntOrNull()
                    if (parsed != null && parsed in 1..maxNumber) {
                        onJumpToOneBased(parsed)
                        onDismiss()
                    }
                }),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = input.toIntOrNull()?.coerceIn(1, maxNumber)
                    if (parsed != null) onJumpToOneBased(parsed)
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    bookmarks: List<BookmarkEntity>,
    onSelect: (BookmarkEntity) -> Unit,
    onDelete: (BookmarkEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.bookmarks),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            HorizontalDivider()
            if (bookmarks.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_bookmarks),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable {
                                    onSelect(bm)
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bm.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                if (bm.snippet.isNotBlank()) {
                                    Text(
                                        text = bm.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(onClick = { onDelete(bm) }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete),
                                    contentDescription = stringResource(R.string.delete),
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

data class TocRow(
    val title: String,
    val level: Int,
    val targetIndex: Int,
    val displayNumber: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutlineSheet(
    entries: List<TocRow>,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.table_of_contents),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            HorizontalDivider()
            if (entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_toc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(entries.indices.toList()) { idx ->
                        val entry = entries[idx]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onSelect(entry.targetIndex)
                                    onDismiss()
                                }
                                .padding(
                                    start = (20 + (entry.level - 1).coerceAtLeast(0) * 16).dp,
                                    end = 20.dp,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = entry.title,
                                style = if (entry.level <= 1) MaterialTheme.typography.bodyLarge
                                else MaterialTheme.typography.bodyMedium,
                                fontWeight = if (entry.level <= 1) FontWeight.Medium else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = entry.displayNumber,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderSettingsSheet(
    format: DocumentFormat,
    prefs: ReaderPreferences,
    currentEncodingCharset: String? = null,
    onUpdatePrefs: ((ReaderPreferences) -> ReaderPreferences) -> Unit,
    onOpenBookmarks: () -> Unit,
    onSelectEncoding: ((String?) -> Unit)? = null,
    onOpenUpdates: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.settings),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenBookmarks()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.bookmarks))
                }
            }

            // Theme selector
            SectionLabel(stringResource(R.string.theme_label))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    ReaderTheme.PAPER to R.string.theme_paper,
                    ReaderTheme.SEPIA to R.string.theme_sepia,
                    ReaderTheme.NIGHT to R.string.theme_night,
                    ReaderTheme.TRUE_BLACK to R.string.theme_black,
                ).forEach { (theme, labelRes) ->
                    FilterChip(
                        selected = prefs.theme == theme,
                        onClick = { onUpdatePrefs { it.copy(theme = theme) } },
                        label = { Text(stringResource(labelRes)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            // Format-specific controls
            when (format) {
                DocumentFormat.PDF -> {
                    SectionLabel(stringResource(R.string.pdf_layout))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.pdfLayoutMode == PdfLayoutMode.CONTINUOUS,
                            onClick = { onUpdatePrefs { it.copy(pdfLayoutMode = PdfLayoutMode.CONTINUOUS) } },
                            label = { Text(stringResource(R.string.pdf_continuous)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        FilterChip(
                            selected = prefs.pdfLayoutMode == PdfLayoutMode.SINGLE_PAGE,
                            onClick = { onUpdatePrefs { it.copy(pdfLayoutMode = PdfLayoutMode.SINGLE_PAGE) } },
                            label = { Text(stringResource(R.string.pdf_single_page)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    SectionLabel(stringResource(R.string.pdf_fit))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.pdfFitMode == PdfFitMode.FIT_WIDTH,
                            onClick = { onUpdatePrefs { it.copy(pdfFitMode = PdfFitMode.FIT_WIDTH) } },
                            label = { Text(stringResource(R.string.pdf_fit_width)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        FilterChip(
                            selected = prefs.pdfFitMode == PdfFitMode.FIT_PAGE,
                            onClick = { onUpdatePrefs { it.copy(pdfFitMode = PdfFitMode.FIT_PAGE) } },
                            label = { Text(stringResource(R.string.pdf_fit_page)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    SwitchRow(
                        label = stringResource(R.string.pdf_night_invert),
                        checked = prefs.pdfNightInvert,
                        onCheckedChange = { v -> onUpdatePrefs { it.copy(pdfNightInvert = v) } },
                    )
                }

                DocumentFormat.MARKDOWN -> {
                    SectionLabel(stringResource(R.string.md_rendered))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            MarkdownViewMode.RENDERED to R.string.md_rendered,
                            MarkdownViewMode.RAW to R.string.md_raw,
                            MarkdownViewMode.SPLIT to R.string.md_split,
                        ).forEach { (mode, labelRes) ->
                            FilterChip(
                                selected = prefs.markdownViewMode == mode,
                                onClick = { onUpdatePrefs { it.copy(markdownViewMode = mode) } },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    SwitchRow(
                        label = stringResource(R.string.md_wrap_raw),
                        checked = prefs.markdownWrapRaw,
                        onCheckedChange = { v -> onUpdatePrefs { it.copy(markdownWrapRaw = v) } },
                    )
                }

                DocumentFormat.TEXT -> {
                    if (onSelectEncoding != null) {
                        SectionLabel(stringResource(R.string.encoding_label))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SupportedEncoding.entries.forEach { enc ->
                                val selected = (enc == SupportedEncoding.AUTO && currentEncodingCharset == null) ||
                                    enc.charsetName.equals(currentEncodingCharset, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onSelectEncoding(if (enc == SupportedEncoding.AUTO) null else enc.charsetName)
                                    },
                                    label = { Text(enc.displayName) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Typography (MD & TXT)
            if (format != DocumentFormat.PDF) {
                SectionLabel(stringResource(R.string.font_family))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        FontChoice.SYSTEM to R.string.font_system,
                        FontChoice.SERIF to R.string.font_serif,
                        FontChoice.MONO to R.string.font_mono,
                    ).forEach { (choice, res) ->
                        FilterChip(
                            selected = prefs.fontChoice == choice,
                            onClick = { onUpdatePrefs { it.copy(fontChoice = choice) } },
                            label = { Text(stringResource(res)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                val sizeText = ArabicTextUtils.formatNumber(prefs.fontSizeSp.roundToInt(), prefs.useArabicIndicDigits)
                SectionLabel("${stringResource(R.string.font_size)}: $sizeText sp")
                Slider(
                    value = prefs.fontSizeSp,
                    onValueChange = { v -> onUpdatePrefs { it.copy(fontSizeSp = v) } },
                    valueRange = 12f..32f,
                )

                val spacingPct = ArabicTextUtils.formatDigits(
                    String.format(java.util.Locale.US, "%.2f", prefs.lineSpacingMultiplier),
                    prefs.useArabicIndicDigits,
                )
                SectionLabel("${stringResource(R.string.line_spacing)}: $spacingPct×")
                Slider(
                    value = prefs.lineSpacingMultiplier,
                    onValueChange = { v -> onUpdatePrefs { it.copy(lineSpacingMultiplier = v) } },
                    valueRange = 1.1f..2.2f,
                )

                val marginText = ArabicTextUtils.formatNumber(prefs.horizontalMarginDp, prefs.useArabicIndicDigits)
                SectionLabel("${stringResource(R.string.margins)}: $marginText dp")
                Slider(
                    value = prefs.horizontalMarginDp.toFloat(),
                    onValueChange = { v -> onUpdatePrefs { it.copy(horizontalMarginDp = v.roundToInt()) } },
                    valueRange = 8f..44f,
                )

                SwitchRow(
                    label = stringResource(R.string.justify_text),
                    checked = prefs.justifyText,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(justifyText = v) } },
                )
            }

            HorizontalDivider()

            // Direction & Digits (Shared by all 3)
            SectionLabel(stringResource(R.string.direction_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    DirectionPreference.AUTO to R.string.dir_auto,
                    DirectionPreference.RTL to R.string.dir_rtl,
                    DirectionPreference.LTR to R.string.dir_ltr,
                ).forEach { (pref, res) ->
                    FilterChip(
                        selected = prefs.directionPreference == pref,
                        onClick = { onUpdatePrefs { it.copy(directionPreference = pref) } },
                        label = { Text(stringResource(res)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            SectionLabel(stringResource(R.string.digits_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !prefs.useArabicIndicDigits,
                    onClick = { onUpdatePrefs { it.copy(useArabicIndicDigits = false) } },
                    label = { Text(stringResource(R.string.digits_western)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = prefs.useArabicIndicDigits,
                    onClick = { onUpdatePrefs { it.copy(useArabicIndicDigits = true) } },
                    label = { Text(stringResource(R.string.digits_arabic_indic)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }

            SwitchRow(
                label = stringResource(R.string.keep_screen_on),
                checked = prefs.keepScreenOn,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(keepScreenOn = v) } },
            )
            SwitchRow(
                label = stringResource(R.string.page_turn_animation),
                checked = prefs.pageTurnAnimation,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(pageTurnAnimation = v) } },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchRow(
                    label = stringResource(R.string.dynamic_color),
                    checked = prefs.useDynamicColor,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(useDynamicColor = v) } },
                )
            }
            SwitchRow(
                label = stringResource(R.string.expressive_motion),
                checked = prefs.useExpressiveMotion,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(useExpressiveMotion = v) } },
            )
            if (onOpenUpdates != null) {
                HorizontalDivider()
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenUpdates()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.updates_and_about))
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("DocReader", text))
}

fun sharePlainText(context: Context, text: String, title: String = "DocReader") {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(Intent.createChooser(intent, title))
    } catch (_: Exception) {
        // No share handler installed
    }
}
