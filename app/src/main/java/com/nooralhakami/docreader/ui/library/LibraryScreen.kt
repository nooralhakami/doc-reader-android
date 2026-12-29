package com.nooralhakami.docreader.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nooralhakami.docreader.R
import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.nooralhakami.docreader.data.CollectionEntity
import com.nooralhakami.docreader.data.DocumentEntity
import com.nooralhakami.docreader.data.DocumentFormat
import com.nooralhakami.docreader.ui.components.EmptyOrErrorState
import com.nooralhakami.docreader.ui.components.StatusBanner
import com.nooralhakami.docreader.ui.theme.LocalReaderPalette
import com.nooralhakami.docreader.ui.update.UpdatesBottomSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenDocument: (DocumentEntity) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalReaderPalette.current
    val useArabicDigits = state.prefs.useArabicIndicDigits

    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var docForCollections by remember { mutableStateOf<DocumentEntity?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var showUpdatesSheet by remember { mutableStateOf(false) }
    val fontScale = LocalConfiguration.current.fontScale

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onFilePicked(uri) { doc -> onOpenDocument(doc) }
        }
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            viewModel.onFolderPicked(treeUri)
        }
    }

    Scaffold(
        containerColor = palette.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    openFileLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "text/markdown",
                            "text/x-markdown",
                            "text/plain",
                            "application/octet-stream",
                        )
                    )
                },
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                    )
                },
                text = { Text(stringResource(R.string.open_file)) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Clean Material 3 Expressive header
            Surface(color = palette.surface, tonalElevation = 1.dp) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.onBackground,
                                modifier = Modifier.semantics { heading() },
                            )
                            Spacer(Modifier.height(4.dp))
                            Surface(
                                color = palette.accent.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    text = stringResource(R.string.offline_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                showSearch = !showSearch
                                if (!showSearch) viewModel.updateSearch("")
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(if (showSearch) R.drawable.ic_close else R.drawable.ic_search),
                                contentDescription = stringResource(R.string.search_files),
                                tint = palette.onBackground,
                            )
                        }
                        IconButton(
                            onClick = { openFolderLauncher.launch(null) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_folder),
                                contentDescription = stringResource(R.string.add_folder),
                                tint = palette.onBackground,
                            )
                        }
                        IconButton(
                            onClick = { showUpdatesSheet = true },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_info),
                                contentDescription = stringResource(R.string.updates_and_about),
                                tint = palette.onBackground,
                            )
                        }
                    }

                    if (showSearch) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::updateSearch,
                            placeholder = { Text(stringResource(R.string.search_files)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (state.statusMessage == "UNSUPPORTED") {
                StatusBanner(
                    message = stringResource(R.string.unsupported_format),
                    actionLabel = stringResource(R.string.close),
                    onAction = viewModel::clearStatus,
                )
            }

            if (state.isScanningFolders) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(R.string.indexing_folders),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            // Library Tabs (Material 3 PrimaryTabRow / PrimaryScrollableTabRow at large fontScale)
            val tabs = listOf(
                LibraryTab.RECENTS to R.string.tab_recents,
                LibraryTab.FOLDERS to R.string.tab_folders,
                LibraryTab.FAVORITES to R.string.tab_favorites,
                LibraryTab.COLLECTIONS to R.string.tab_collections,
            )
            if (fontScale >= 1.4f) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = state.selectedTab.ordinal,
                    containerColor = palette.surface,
                    contentColor = palette.accent,
                    edgePadding = 12.dp,
                    indicator = {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(state.selectedTab.ordinal, matchContentSize = true),
                            color = palette.accent,
                            shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                        )
                    },
                ) {
                    tabs.forEach { (tab, labelRes) ->
                        Tab(
                            selected = state.selectedTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            text = {
                                Text(
                                    text = stringResource(labelRes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            } else {
                PrimaryTabRow(
                    selectedTabIndex = state.selectedTab.ordinal,
                    containerColor = palette.surface,
                    contentColor = palette.accent,
                    indicator = {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(state.selectedTab.ordinal, matchContentSize = true),
                            color = palette.accent,
                            shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                        )
                    },
                ) {
                    tabs.forEach { (tab, labelRes) ->
                        Tab(
                            selected = state.selectedTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            text = {
                                Text(
                                    text = stringResource(labelRes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }

            // Tab body with optional lightweight Material 3 Expressive transition
            if (state.prefs.useExpressiveMotion) {
                AnimatedContent(
                    targetState = state.selectedTab,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { w -> if (forward) w / 16 else -w / 16 })
                            .togetherWith(
                                fadeOut(tween(130)) + slideOutHorizontally(tween(130)) { w -> if (forward) -w / 20 else w / 20 }
                            )
                    },
                    label = "libraryTabTransition",
                    modifier = Modifier.weight(1f),
                ) { activeTab ->
                    LibraryTabBody(
                        tab = activeTab,
                        state = state,
                        useArabicDigits = useArabicDigits,
                        onOpenDocument = onOpenDocument,
                        onOpenFilePicker = {
                            openFileLauncher.launch(
                                arrayOf("application/pdf", "text/markdown", "text/x-markdown", "text/plain")
                            )
                        },
                        onOpenFolderPicker = { openFolderLauncher.launch(null) },
                        onShowNewCollection = { showNewCollectionDialog = true },
                        onManageCollections = { docForCollections = it },
                        viewModel = viewModel,
                    )
                }
            } else {
                Box(modifier = Modifier.weight(1f)) {
                    LibraryTabBody(
                        tab = state.selectedTab,
                        state = state,
                        useArabicDigits = useArabicDigits,
                        onOpenDocument = onOpenDocument,
                        onOpenFilePicker = {
                            openFileLauncher.launch(
                                arrayOf("application/pdf", "text/markdown", "text/x-markdown", "text/plain")
                            )
                        },
                        onOpenFolderPicker = { openFolderLauncher.launch(null) },
                        onShowNewCollection = { showNewCollectionDialog = true },
                        onManageCollections = { docForCollections = it },
                        viewModel = viewModel,
                    )
                }
            }
        }
    }

    if (showUpdatesSheet) {
        UpdatesBottomSheet(
            prefs = state.prefs,
            onUpdatePrefs = viewModel::updatePrefs,
            onDismiss = { showUpdatesSheet = false },
        )
    }
    if (showNewCollectionDialog) {
        NewCollectionDialog(
            onDismiss = { showNewCollectionDialog = false },
            onCreate = { name ->
                viewModel.createCollection(name)
                showNewCollectionDialog = false
            },
        )
    }

    val targetDoc = docForCollections
    if (targetDoc != null) {
        AssignCollectionsDialog(
            doc = targetDoc,
            collections = state.collections,
            loadAssigned = { viewModel.getCollectionIdsForDocument(targetDoc.uri) },
            onToggle = { colId, member -> viewModel.setDocumentInCollection(targetDoc.uri, colId, member) },
            onCreateCollection = viewModel::createCollection,
            onDismiss = { docForCollections = null },
        )
    }
}

@Composable
private fun LibraryTabBody(
    tab: LibraryTab,
    state: LibraryUiState,
    useArabicDigits: Boolean,
    onOpenDocument: (DocumentEntity) -> Unit,
    onOpenFilePicker: () -> Unit,
    onOpenFolderPicker: () -> Unit,
    onShowNewCollection: () -> Unit,
    onManageCollections: (DocumentEntity) -> Unit,
    viewModel: LibraryViewModel,
) {
    val palette = LocalReaderPalette.current
    when (tab) {
        LibraryTab.RECENTS -> {
            if (state.allDocuments.isEmpty()) {
                EmptyOrErrorState(
                    title = stringResource(R.string.empty_library_title),
                    body = stringResource(R.string.empty_library_body),
                    actionLabel = stringResource(R.string.open_file),
                    onAction = onOpenFilePicker,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    if (state.continueReading.isNotEmpty() && state.searchQuery.isBlank()) {
                        item(key = "continue_header") {
                            Text(
                                text = stringResource(R.string.continue_reading),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
                                    .semantics { heading() },
                            )
                        }
                        item(key = "continue_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(state.continueReading, key = { "c_${it.uri}" }) { doc ->
                                    ContinueReadingCard(
                                        doc = doc,
                                        useArabicDigits = useArabicDigits,
                                        onClick = { onOpenDocument(doc) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(color = palette.divider)
                        }
                    }

                    items(state.allDocuments, key = { it.uri }) { doc ->
                        DocumentListRow(
                            doc = doc,
                            useArabicDigits = useArabicDigits,
                            onOpen = { onOpenDocument(doc) },
                            onToggleFavorite = { viewModel.toggleFavorite(doc) },
                            onManageCollections = { onManageCollections(doc) },
                            onRemove = { viewModel.removeFromLibrary(doc.uri) },
                        )
                        HorizontalDivider(color = palette.divider.copy(alpha = 0.6f))
                    }
                }
            }
        }

        LibraryTab.FOLDERS -> {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onOpenFolderPicker,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.add_folder))
                    }
                    if (state.folders.isNotEmpty()) {
                        OutlinedButton(
                            onClick = viewModel::rescanFolders,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.rescan_folders))
                        }
                    }
                }
                if (state.folders.isEmpty()) {
                    EmptyOrErrorState(
                        title = stringResource(R.string.tab_folders),
                        body = stringResource(R.string.empty_folders),
                        actionLabel = stringResource(R.string.add_folder),
                        onAction = onOpenFolderPicker,
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                        items(state.folders, key = { it.treeUri }) { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_folder),
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(28.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = folder.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = palette.onBackground,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = { viewModel.removeFolder(folder.treeUri) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = stringResource(R.string.remove_folder),
                                        tint = palette.onSurfaceVariant,
                                    )
                                }
                            }
                            HorizontalDivider(color = palette.divider.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }

        LibraryTab.FAVORITES -> {
            if (state.favorites.isEmpty()) {
                EmptyOrErrorState(
                    title = stringResource(R.string.tab_favorites),
                    body = stringResource(R.string.empty_favorites),
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(state.favorites, key = { it.uri }) { doc ->
                        DocumentListRow(
                            doc = doc,
                            useArabicDigits = useArabicDigits,
                            onOpen = { onOpenDocument(doc) },
                            onToggleFavorite = { viewModel.toggleFavorite(doc) },
                            onManageCollections = { onManageCollections(doc) },
                            onRemove = { viewModel.removeFromLibrary(doc.uri) },
                        )
                        HorizontalDivider(color = palette.divider.copy(alpha = 0.6f))
                    }
                }
            }
        }

        LibraryTab.COLLECTIONS -> {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onShowNewCollection,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.new_collection))
                    }
                }
                if (state.collections.isEmpty()) {
                    EmptyOrErrorState(
                        title = stringResource(R.string.tab_collections),
                        body = stringResource(R.string.empty_collections),
                        actionLabel = stringResource(R.string.new_collection),
                        onAction = onShowNewCollection,
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.collections, key = { it.id }) { col ->
                            FilterChip(
                                selected = state.selectedCollectionId == col.id,
                                onClick = {
                                    viewModel.selectCollection(
                                        if (state.selectedCollectionId == col.id) null else col.id
                                    )
                                },
                                label = { Text(col.name) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val activeCol = state.collections.find { it.id == state.selectedCollectionId }
                    if (activeCol != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = activeCol.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.semantics { heading() },
                            )
                            TextButton(
                                onClick = { viewModel.deleteCollection(activeCol.id) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.delete))
                            }
                        }
                        LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                            items(state.collectionDocuments, key = { it.uri }) { doc ->
                                DocumentListRow(
                                    doc = doc,
                                    useArabicDigits = useArabicDigits,
                                    onOpen = { onOpenDocument(doc) },
                                    onToggleFavorite = { viewModel.toggleFavorite(doc) },
                                    onManageCollections = { onManageCollections(doc) },
                                    onRemove = { viewModel.setDocumentInCollection(doc.uri, activeCol.id, false) },
                                )
                                HorizontalDivider(color = palette.divider.copy(alpha = 0.6f))
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.manage_collections),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    doc: DocumentEntity,
    useArabicDigits: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val fmt = try {
        DocumentFormat.valueOf(doc.format)
    } catch (_: Exception) {
        DocumentFormat.TEXT
    }
    val pct = ArabicTextUtils.formatNumber(doc.progressPercent, useArabicDigits)
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(180.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FormatBadge(fmt)
                Text(
                    text = stringResource(R.string.progress_percent, pct),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onSurfaceVariant,
                )
            }
            Text(
                text = doc.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = palette.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = 40.dp),
            )
            LinearProgressIndicator(
                progress = { (doc.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = palette.accent,
                trackColor = palette.surfaceVariant,
            )
        }
    }
}

@Composable
private fun DocumentListRow(
    doc: DocumentEntity,
    useArabicDigits: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onManageCollections: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val fmt = try {
        DocumentFormat.valueOf(doc.format)
    } catch (_: Exception) {
        DocumentFormat.TEXT
    }
    val sizeText = formatFileSize(doc.sizeBytes, useArabicDigits)
    val pct = ArabicTextUtils.formatNumber(doc.progressPercent, useArabicDigits)
    val meta = if (doc.progressPercent > 0) "$sizeText · $pct%" else sizeText

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 52.dp)
                .clickable(onClick = onOpen)
                .semantics(mergeDescendants = true) {}
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FormatBadge(fmt)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = palette.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(if (doc.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline),
                contentDescription = stringResource(R.string.toggle_favorite),
                tint = if (doc.isFavorite) palette.accent else palette.onSurfaceVariant,
            )
        }
        IconButton(onClick = onManageCollections, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_toc),
                contentDescription = stringResource(R.string.manage_collections),
                tint = palette.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = stringResource(R.string.remove_from_library),
                tint = palette.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FormatBadge(format: DocumentFormat) {
    val palette = LocalReaderPalette.current
    val bgColor = when (format) {
        DocumentFormat.PDF -> palette.accent.copy(alpha = 0.16f)
        DocumentFormat.MARKDOWN -> palette.surfaceVariant
        DocumentFormat.TEXT -> palette.codeBackground
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .semantics { contentDescription = format.badge }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = format.badge,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = palette.accent,
        )
    }
}

@Composable
private fun NewCollectionDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_collection)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.collection_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name) },
                enabled = name.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun AssignCollectionsDialog(
    doc: DocumentEntity,
    collections: List<CollectionEntity>,
    loadAssigned: suspend () -> Set<Long>,
    onToggle: (Long, Boolean) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var assigned by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var newName by remember { mutableStateOf("") }

    LaunchedEffect(doc.uri) {
        assigned = loadAssigned()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manage_collections)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (collections.isEmpty()) {
                    Text(
                        text = stringResource(R.string.empty_collections),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    collections.forEach { col ->
                        val isChecked = col.id in assigned
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    val next = !isChecked
                                    assigned = if (next) assigned + col.id else assigned - col.id
                                    onToggle(col.id, next)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { next ->
                                    assigned = if (next) assigned + col.id else assigned - col.id
                                    onToggle(col.id, next)
                                },
                            )
                            Text(col.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text(stringResource(R.string.collection_name)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    TextButton(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreateCollection(newName)
                                newName = ""
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.create))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.done))
            }
        },
    )
}

private fun formatFileSize(bytes: Long, useArabicDigits: Boolean): String {
    val raw = when {
        bytes <= 0L -> "0 B"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }
    return ArabicTextUtils.formatDigits(raw, useArabicDigits)
}
