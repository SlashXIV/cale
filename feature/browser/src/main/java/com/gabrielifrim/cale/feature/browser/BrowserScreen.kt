package com.gabrielifrim.cale.feature.browser

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileNameEllipsizer
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.model.BrowserTab
import com.gabrielifrim.cale.core.domain.model.ClipboardMode
import com.gabrielifrim.cale.core.domain.model.ClipboardState
import com.gabrielifrim.cale.core.domain.model.ConflictAction
import com.gabrielifrim.cale.core.domain.model.ConflictDecision
import com.gabrielifrim.cale.core.domain.model.ConflictPrompt
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FileOpType
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.OperationError
import com.gabrielifrim.cale.core.domain.model.OperationProgress
import com.gabrielifrim.cale.core.domain.model.OperationStatus
import com.gabrielifrim.cale.core.domain.model.QuickOpError
import com.gabrielifrim.cale.core.domain.model.SortDirection
import com.gabrielifrim.cale.core.domain.model.SortField
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.ViewMode
import com.gabrielifrim.cale.core.fs.ThumbnailLoader
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleChoiceChip
import com.gabrielifrim.cale.core.ui.component.CaleIcon
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.component.CaleSectionHeading
import com.gabrielifrim.cale.core.ui.component.CaleSheetOverlay
import com.gabrielifrim.cale.core.ui.component.CaleTextField
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BrowserScreen(
    onBackToHome: () -> Unit,
    onOpenTextViewer: (FsPath) -> Unit,
    onOpenAnalyzer: (FsPath) -> Unit,
    viewModel: BrowserViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val haptics = CaleTheme.haptics
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.FRENCH) }
    val internalLabel = stringResource(R.string.browser_root_internal)
    val safLabel = stringResource(R.string.browser_saf_label)

    // Demande douce de POST_NOTIFICATIONS sur Android 13+ au démarrage d'un premier transfert.
    var notifRequestedOnce by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(state.activeOperation?.status) {
        if (!notifRequestedOnce &&
            state.activeOperation?.status == OperationStatus.RUNNING &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifRequestedOnce = true
                runCatching { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when {
            state.pendingPermanentDelete.isNotEmpty() -> viewModel.cancelPermanentDelete()
            state.inspectNode != null -> viewModel.dismissInspectSheet()
            state.showBatchRenameSheet -> viewModel.dismissBatchRenameSheet()
            state.inputSheet != null -> viewModel.dismissInputSheet()
            state.selectedNodeForSheet != null -> viewModel.selectNodeForSheet(null)
            state.showSortSheet -> viewModel.openSortSheet(false)
            state.isSelectionMode -> viewModel.clearSelection()
            !viewModel.navigateUp() -> onBackToHome()
        }
    }

    val openWithTitle = stringResource(R.string.browser_action_open_with)
    val shareTitle = stringResource(R.string.browser_action_share)

    val handleOpenNode: (FileNode) -> Unit = { node ->
        haptics.tick()
        when {
            state.isSelectionMode -> viewModel.toggleSelection(node.path)
            node.isDirectory -> viewModel.openPath(node.path)
            FsUriScheme.isArchivePath(node.path) -> viewModel.selectNodeForSheet(node)
            FsUriScheme.isLocalPath(node.path) && FsUriScheme.isBrowsableArchiveName(node.name) -> {
                viewModel.openPath(FsUriScheme.buildArchivePath(node.path.raw))
            }
            FsUriScheme.isTextPreviewableName(node.name) -> onOpenTextViewer(node.path)
            else -> {
                val opened = viewModel.fileLauncher.openFile(
                    path = node.path,
                    forceChooser = false,
                    chooserTitle = openWithTitle,
                )
                if (!opened) {
                    viewModel.selectNodeForSheet(node)
                    viewModel.markOpenFailed()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.isSelectionMode) {
                SelectionTopBar(
                    selectedCount = state.selectedPaths.size,
                    selectedBytes = state.selectedBytes,
                    onClose = viewModel::clearSelection,
                    onSelectAll = viewModel::selectAllVisible,
                )
            } else {
                // À grande police, le titre quitte la barre (où il ne tiendrait qu'abrégé) pour sa propre ligne.
                val titleOnOwnLine = LocalDensity.current.fontScale >= 1.4f
                val folderTitle = folderDisplayName(state.currentPath, internalLabel, safLabel)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleIconButton(
                        icon = CaleIcons.Back,
                        contentDescription = stringResource(R.string.browser_back),
                        onClick = { if (!viewModel.navigateUp()) onBackToHome() },
                    )
                    if (titleOnOwnLine) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        BasicText(
                            text = folderTitle,
                            style = typography.title.copy(color = colors.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            // Coincé entre Retour et quatre actions, « Download » était coupé à police 1,0 :
                            // le titre réduit d'abord sa taille, et ne s'abrège qu'en dernier recours.
                            autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = typography.title.fontSize),
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                    }
                    if (!state.isArchiveMode) {
                        CaleIconButton(
                            icon = CaleIcons.AddFolder,
                            contentDescription = stringResource(R.string.browser_new_folder_cd),
                            onClick = viewModel::openNewFolderSheet,
                        )
                        CaleIconButton(
                            icon = CaleIcons.Pin,
                            contentDescription = stringResource(
                                if (state.isPinned) R.string.browser_unpin_favorite else R.string.browser_pin_favorite,
                            ),
                            active = state.isPinned,
                            onClick = viewModel::togglePinCurrent,
                        )
                    }
                    CaleIconButton(
                        icon = if (state.displayPrefs.viewMode == ViewMode.LIST) CaleIcons.Grid else CaleIcons.ListView,
                        contentDescription = stringResource(
                            if (state.displayPrefs.viewMode == ViewMode.LIST) {
                                R.string.browser_toggle_view_grid
                            } else {
                                R.string.browser_toggle_view_list
                            },
                        ),
                        onClick = viewModel::toggleViewMode,
                    )
                    CaleIconButton(
                        icon = CaleIcons.Sort,
                        contentDescription = stringResource(R.string.browser_open_sort),
                        onClick = { viewModel.openSortSheet(true) },
                    )
                }
                if (titleOnOwnLine) {
                    BasicText(
                        text = folderTitle,
                        style = typography.title.copy(color = colors.ink),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().semantics { heading() },
                    )
                }
            }

            if (state.tabs.isNotEmpty() && !state.isSelectionMode) {
                BrowserTabStrip(
                    tabs = state.tabs,
                    activeTabId = state.activeTabId,
                    internalLabel = internalLabel,
                    safLabel = safLabel,
                    onSelectTab = viewModel::switchTab,
                    onAddTab = viewModel::addTab,
                    onCloseTab = viewModel::closeTab,
                )
            }

            BreadcrumbBar(
                path = state.currentPath,
                internalLabel = internalLabel,
                safLabel = safLabel,
                onNavigate = viewModel::openPath,
            )

            if (state.isArchiveMode) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CaleRadius.Inner)
                        .background(colors.surface2)
                        .border(1.dp, colors.semArchive, CaleRadius.Inner)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    CaleIcon(imageVector = CaleIcons.Archive, contentDescription = null, tint = colors.semArchive, size = 18.dp)
                    BasicText(
                        text = stringResource(R.string.browser_archive_readonly),
                        style = typography.body.copy(color = colors.ink),
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.browser_archive_extract_all),
                        onClick = viewModel::extractCurrentArchiveAll,
                        primary = true,
                    )
                }
            }

            if (state.showBusyNotice) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CaleRadius.Inner)
                        .background(colors.surface2)
                        .border(1.dp, colors.semArchive, CaleRadius.Inner)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    BasicText(
                        text = stringResource(R.string.browser_op_busy_notice),
                        style = typography.body.copy(color = colors.semArchive),
                    )
                }
            }

            CaleTextField(
                value = state.filterQuery,
                onValueChange = viewModel::updateFilter,
                placeholder = stringResource(R.string.browser_filter_placeholder),
                leadingIcon = CaleIcons.Search,
                clearContentDescription = stringResource(R.string.browser_filter_clear),
            )

            if (state.filterQuery.isNotBlank() || state.isRecursiveSearch) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleChoiceChip(
                        text = stringResource(R.string.browser_search_scope_here),
                        selected = !state.isRecursiveSearch,
                        onClick = { viewModel.setRecursiveSearch(false) },
                        modifier = Modifier.weight(1f),
                    )
                    CaleChoiceChip(
                        text = stringResource(R.string.browser_search_scope_recursive),
                        selected = state.isRecursiveSearch,
                        onClick = { viewModel.setRecursiveSearch(true) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val clipboard = state.clipboard
            // Une archive est en lecture seule : on n'y propose pas « Coller ici ».
            if (clipboard != null && !clipboard.isEmpty && !state.isSelectionMode && !state.isArchiveMode) {
                ClipboardBanner(
                    clipboard = clipboard,
                    onPaste = viewModel::pasteHere,
                    onClear = viewModel::clearClipboard,
                )
            }

            val activeOp = state.activeOperation
            if (activeOp != null && activeOp.status != OperationStatus.WAITING_CONFLICT) {
                OperationStatusBanner(
                    op = activeOp,
                    onCancel = viewModel::cancelOperation,
                    onUndoTrash = {
                        viewModel.dismissOperationBanner()
                        viewModel.undoTrash(activeOp.affectedTrashIds)
                    },
                    onDismiss = viewModel::dismissOperationBanner,
                )
            }

            if (state.error == null && !state.showLoadingIndicator) {
                val countText = when {
                    state.isSearchingRecursive -> stringResource(R.string.browser_search_running)
                    state.isRecursiveSearch && state.filterQuery.isNotBlank() -> {
                        val n = state.displayedNodes.size
                        if (n == 0) stringResource(R.string.browser_search_results_empty)
                        else pluralStringResource(R.plurals.browser_search_results, n, n)
                    }
                    state.filterQuery.isBlank() -> {
                        val n = state.visibleNodes.size
                        if (n == 0) stringResource(R.string.browser_status_count_empty)
                        else pluralStringResource(R.plurals.browser_status_count, n, n)
                    }
                    else -> {
                        val n = state.visibleNodes.size
                        if (n == 0) stringResource(R.string.browser_status_filtered_empty, state.allNodes.size)
                        else pluralStringResource(R.plurals.browser_status_filtered, n, n, state.allNodes.size)
                    }
                }
                BasicText(
                    text = countText,
                    style = typography.readout.copy(color = colors.dim),
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                val nodes = state.displayedNodes
                val showRelativePath = state.isRecursiveSearch && state.filterQuery.isNotBlank()
                when {
                    state.showLoadingIndicator -> {
                        LoadingStateCard(label = stringResource(R.string.browser_loading))
                    }
                    state.error != null -> {
                        ErrorStateCard(
                            error = state.error!!,
                            onOpenSettings = {
                                runCatching { context.startActivity(viewModel.fileLauncher.buildAllFilesAccessIntent()) }
                            },
                            onRetry = viewModel::refresh,
                            onHome = onBackToHome,
                        )
                    }
                    nodes.isEmpty() && !state.isSearchingRecursive -> {
                        EmptyStateCard(isFiltered = state.filterQuery.isNotBlank())
                    }
                    state.displayPrefs.viewMode == ViewMode.LIST -> {
                        FileListView(
                            nodes = nodes,
                            currentPath = state.currentPath,
                            showRelativePath = showRelativePath,
                            selectedPaths = state.selectedPaths,
                            isSelectionMode = state.isSelectionMode,
                            thumbnailLoader = viewModel.thumbnailLoader,
                            dateFormatter = dateFormatter,
                            onNodeClick = handleOpenNode,
                            onNodeLongClick = { node ->
                                haptics.tick()
                                if (state.isSelectionMode) {
                                    viewModel.toggleSelection(node.path)
                                } else {
                                    viewModel.selectNodeForSheet(node)
                                }
                            },
                            onSetSelected = { path, selected ->
                                haptics.tick()
                                viewModel.setPathSelected(path, selected)
                            },
                        )
                    }
                    else -> {
                        FileGridView(
                            nodes = nodes,
                            selectedPaths = state.selectedPaths,
                            isSelectionMode = state.isSelectionMode,
                            thumbnailLoader = viewModel.thumbnailLoader,
                            onNodeClick = handleOpenNode,
                            onNodeLongClick = { node ->
                                haptics.tick()
                                if (state.isSelectionMode) {
                                    viewModel.toggleSelection(node.path)
                                } else {
                                    viewModel.selectNodeForSheet(node)
                                }
                            },
                        )
                    }
                }
            }

            if (state.isSelectionMode && !state.isArchiveMode) {
                SelectionActionBar(
                    allowBatchRename = !state.isSafMode,
                    onCopy = viewModel::copySelected,
                    onMove = viewModel::moveSelected,
                    onBatchRename = viewModel::openBatchRenameSheet,
                    onZip = viewModel::openZipSheetForSelection,
                    onTrash = viewModel::trashSelected,
                )
            }
        }

        if (state.showSortSheet) {
            SortSheet(
                current = state.displayPrefs.sort,
                onUpdate = viewModel::updateSort,
                onDismiss = { viewModel.openSortSheet(false) },
            )
        }

        val sheetNode = state.selectedNodeForSheet
        if (sheetNode != null) {
            FileActionSheet(
                node = sheetNode,
                dateFormatter = dateFormatter,
                showOpenError = state.openFailedMessage,
                onSelect = { viewModel.toggleSelection(sheetNode.path) },
                onOpen = {
                    if (sheetNode.isDirectory) {
                        viewModel.selectNodeForSheet(null)
                        viewModel.openPath(sheetNode.path)
                    } else if (FsUriScheme.isLocalPath(sheetNode.path) && FsUriScheme.isBrowsableArchiveName(sheetNode.name)) {
                        viewModel.selectNodeForSheet(null)
                        viewModel.openPath(FsUriScheme.buildArchivePath(sheetNode.path.raw))
                    } else if (viewModel.fileLauncher.openFile(sheetNode.path, false, openWithTitle)) {
                        viewModel.selectNodeForSheet(null)
                    } else {
                        viewModel.markOpenFailed()
                    }
                },
                onReadText = {
                    viewModel.selectNodeForSheet(null)
                    onOpenTextViewer(sheetNode.path)
                },
                onInspect = { viewModel.openInspectSheet(sheetNode) },
                onAnalyzeFolder = {
                    viewModel.selectNodeForSheet(null)
                    onOpenAnalyzer(sheetNode.path)
                },
                onOpenWith = {
                    if (viewModel.fileLauncher.openFile(sheetNode.path, true, openWithTitle)) {
                        viewModel.selectNodeForSheet(null)
                    } else {
                        viewModel.markOpenFailed()
                    }
                },
                onExtract = {
                    if (FsUriScheme.isArchivePath(sheetNode.path)) {
                        viewModel.extractArchiveEntry(sheetNode)
                    } else {
                        viewModel.unzipNode(sheetNode)
                    }
                },
                onRename = { viewModel.openRenameSheet(sheetNode) },
                onShare = {
                    viewModel.fileLauncher.shareFile(sheetNode.path, shareTitle)
                    viewModel.selectNodeForSheet(null)
                },
                onTrash = { viewModel.trashNode(sheetNode) },
                onDismiss = { viewModel.selectNodeForSheet(null) },
            )
        }

        val pendingDelete = state.pendingPermanentDelete
        if (pendingDelete.isNotEmpty()) {
            CaleSheetOverlay(
                dismissContentDescription = stringResource(R.string.browser_action_sheet_dismiss),
                onDismiss = viewModel::cancelPermanentDelete,
            ) {
                CaleSectionHeading(text = stringResource(R.string.trash_confirm_delete_title))
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(
                    text = pluralStringResource(R.plurals.browser_confirm_permanent_body, pendingDelete.size, pendingDelete.size),
                    style = CaleTheme.typography.body.copy(color = CaleTheme.colors.ink2),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CaleButton(
                        text = stringResource(R.string.browser_cancel),
                        onClick = viewModel::cancelPermanentDelete,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.trash_confirm_delete_title),
                        onClick = viewModel::confirmPermanentDelete,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        val inputSheet = state.inputSheet
        if (inputSheet != null) {
            NameInputSheet(
                sheet = inputSheet,
                error = state.inputError,
                onSubmit = viewModel::submitInputSheet,
                onDismiss = viewModel::dismissInputSheet,
            )
        }

        if (state.showBatchRenameSheet) {
            BatchRenameSheet(
                selectedNodes = state.selectedNodesOrdered,
                existingNamesInFolder = state.allNodes.map { it.name }.toSet(),
                onApply = viewModel::submitBatchRename,
                onDismiss = viewModel::dismissBatchRenameSheet,
            )
        }

        val inspectNode = state.inspectNode
        if (inspectNode != null) {
            FileInspectSheet(
                node = inspectNode,
                checksums = state.inspectChecksums,
                checksumsLoading = state.inspectChecksumsLoading,
                apkInfo = state.inspectApkInfo,
                apkLoading = state.inspectApkLoading,
                onComputeChecksums = viewModel::computeInspectChecksums,
                onInspectApk = viewModel::loadInspectApk,
                onDismiss = viewModel::dismissInspectSheet,
            )
        }

        val conflict = state.activeOperation?.takeIf { it.status == OperationStatus.WAITING_CONFLICT }?.conflict
        if (conflict != null) {
            ConflictResolutionSheet(
                prompt = conflict,
                dateFormatter = dateFormatter,
                onDecide = viewModel::resolveConflict,
                onCancel = viewModel::cancelOperation,
            )
        }
    }
}

@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    selectedBytes: Long,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CaleRadius.Outer)
            .background(colors.surface2)
            .border(1.dp, colors.accent, CaleRadius.Outer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        CaleIconButton(
            icon = CaleIcons.Close,
            contentDescription = stringResource(R.string.browser_selection_close_cd),
            onClick = onClose,
        )
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = pluralStringResource(R.plurals.browser_selection_title, selectedCount, selectedCount),
                style = typography.section.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selectedBytes > 0L) {
                BasicText(
                    text = FileSizeFormatter.format(selectedBytes),
                    style = typography.readout.copy(color = colors.accent),
                )
            }
        }
        CaleButton(
            text = stringResource(R.string.browser_selection_all),
            onClick = onSelectAll,
            primary = false,
        )
    }
}

@Composable
private fun BrowserTabStrip(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    internalLabel: String,
    safLabel: String,
    onSelectTab: (String) -> Unit,
    onAddTab: () -> Unit,
    onCloseTab: (String) -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val scroll = rememberScrollState()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll),
    ) {
        tabs.forEach { tab ->
            val isActive = tab.id == activeTabId
            val label = folderDisplayName(tab.path, internalLabel, safLabel)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CaleRadius.Inner)
                    .background(if (isActive) colors.surface2 else colors.surface)
                    .border(1.dp, if (isActive) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
                    .clickable(role = Role.Tab) { onSelectTab(tab.id) }
                    .padding(start = 12.dp, end = if (tabs.size > 1) 4.dp else 12.dp, top = 4.dp, bottom = 4.dp),
            ) {
                BasicText(
                    text = label,
                    style = typography.readout.copy(color = if (isActive) colors.ink else colors.dim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tabs.size > 1) {
                    val closeCd = stringResource(R.string.browser_tab_close_cd, label)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CaleRadius.Control)
                            .semantics {
                                this.contentDescription = closeCd
                                this.role = Role.Button
                            }
                            .clickable { onCloseTab(tab.id) },
                    ) {
                        CaleIcon(imageVector = CaleIcons.Close, contentDescription = null, tint = colors.dim, size = 14.dp)
                    }
                }
            }
        }
        CaleIconButton(
            icon = CaleIcons.Add,
            contentDescription = stringResource(R.string.browser_tab_add_cd),
            onClick = onAddTab,
        )
    }
}

@Composable
private fun SelectionActionBar(
    allowBatchRename: Boolean,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onBatchRename: () -> Unit,
    onZip: () -> Unit,
    onTrash: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val haptics = CaleTheme.haptics

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CaleRadius.Outer)
            .background(colors.surface2)
            .border(1.dp, colors.edge, CaleRadius.Outer)
            .padding(6.dp),
    ) {
        val actions = buildList {
            add(Triple(CaleIcons.Copy, stringResource(R.string.browser_selection_copy), onCopy to false))
            add(Triple(CaleIcons.Move, stringResource(R.string.browser_selection_move), onMove to false))
            if (allowBatchRename) {
                add(Triple(CaleIcons.Rename, stringResource(R.string.browser_selection_batch_rename), onBatchRename to false))
            }
            add(Triple(CaleIcons.Archive, stringResource(R.string.browser_selection_zip), onZip to false))
            add(Triple(CaleIcons.Trash, stringResource(R.string.browser_selection_trash), onTrash to true))
        }
        actions.forEach { (icon, label, pair) ->
            val (cb, isDanger) = pair
            val fg = if (isDanger) colors.danger else colors.ink
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .clip(CaleRadius.Inner)
                    .clickable(role = Role.Button) {
                        haptics.tick()
                        cb()
                    }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
            ) {
                CaleIcon(imageVector = icon, contentDescription = null, tint = fg, size = 18.dp)
                Spacer(modifier = Modifier.height(3.dp))
                BasicText(
                    text = label,
                    style = typography.readout.copy(color = fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ClipboardBanner(
    clipboard: ClipboardState,
    onPaste: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val label = when (clipboard.mode) {
        ClipboardMode.COPY -> pluralStringResource(R.plurals.browser_clipboard_copy, clipboard.items.size, clipboard.items.size)
        ClipboardMode.MOVE -> pluralStringResource(R.plurals.browser_clipboard_move, clipboard.items.size, clipboard.items.size)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CaleRadius.Inner)
            .background(colors.surface2)
            .border(1.dp, colors.accent, CaleRadius.Inner)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        BasicText(
            text = label,
            style = typography.filename.copy(color = colors.ink),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        CaleButton(text = stringResource(R.string.browser_clipboard_clear), onClick = onClear, primary = false)
        CaleButton(text = stringResource(R.string.browser_clipboard_paste), onClick = onPaste, primary = true)
    }
}

@Composable
private fun OperationStatusBanner(
    op: OperationProgress,
    onCancel: () -> Unit,
    onUndoTrash: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    when (op.status) {
        OperationStatus.RUNNING -> {
            val title = when (op.type) {
                FileOpType.COPY -> stringResource(R.string.browser_op_copy)
                FileOpType.MOVE -> stringResource(R.string.browser_op_move)
                FileOpType.ZIP -> stringResource(R.string.browser_op_zip)
                FileOpType.UNZIP -> stringResource(R.string.browser_op_unzip)
                FileOpType.TRASH -> stringResource(R.string.browser_op_trash)
                FileOpType.RESTORE -> stringResource(R.string.browser_op_restore)
                FileOpType.DELETE_PERMANENT -> stringResource(R.string.browser_op_delete)
            }
            CaleCard(borderColor = colors.accent, contentPadding = 10.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicText(text = title, style = typography.section.copy(color = colors.ink))
                    if (op.speedBytesPerSec > 0L) {
                        BasicText(
                            text = stringResource(R.string.browser_op_speed, FileSizeFormatter.format(op.speedBytesPerSec)),
                            style = typography.readout.copy(color = colors.accent),
                        )
                    }
                }
                if (op.currentFileName.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    BasicText(
                        text = op.currentFileName,
                        style = typography.readout.copy(color = colors.ink2),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.recess),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(op.fraction.coerceIn(0.05f, 1f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.accent),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicText(
                        text = "${op.processedFiles}/${op.totalFiles}",
                        style = typography.readout.copy(color = colors.dim),
                    )
                    CaleButton(text = stringResource(R.string.browser_cancel), onClick = onCancel, primary = false)
                }
            }
        }
        OperationStatus.COMPLETED -> {
            // Bandeau « Annuler » sans modale pour toute suppression réversible vers la corbeille.
            if (op.type == FileOpType.TRASH && op.affectedTrashIds.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CaleRadius.Inner)
                        .background(colors.surface2)
                        .border(1.dp, colors.accent, CaleRadius.Inner)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    BasicText(
                        text = pluralStringResource(
                            R.plurals.browser_trash_done_banner,
                            op.affectedTrashIds.size,
                            op.affectedTrashIds.size,
                        ),
                        style = typography.body.copy(color = colors.ink),
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(text = stringResource(R.string.browser_cancel), onClick = onUndoTrash, primary = true)
                    CaleIconButton(
                        icon = CaleIcons.Close,
                        contentDescription = stringResource(R.string.browser_close),
                        onClick = onDismiss,
                    )
                }
            }
        }
        OperationStatus.FAILED -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CaleRadius.Inner)
                    .background(colors.dangerTint)
                    .border(1.dp, colors.danger, CaleRadius.Inner)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                val subject = op.errorDetail.orEmpty()
                val cause = when (op.error) {
                    OperationError.TARGET_MISSING -> stringResource(R.string.browser_op_error_target_missing, subject)
                    OperationError.INTO_ITSELF -> stringResource(R.string.browser_op_error_into_itself, subject)
                    OperationError.NOT_ENOUGH_SPACE -> stringResource(R.string.browser_op_error_space)
                    OperationError.ARCHIVE_MISSING -> stringResource(R.string.browser_op_error_archive_missing, subject)
                    OperationError.UNSAFE_ARCHIVE_ENTRY -> stringResource(R.string.browser_op_error_unsafe_entry, subject)
                    OperationError.UNSUPPORTED_ARCHIVE -> stringResource(R.string.browser_op_error_unsupported_archive, subject)
                    OperationError.INVALID_NAME -> stringResource(R.string.browser_op_error_invalid_name, subject)
                    OperationError.FOLDER_TRANSFER_UNSUPPORTED ->
                        stringResource(R.string.browser_op_error_folder_transfer, subject)
                    OperationError.TRASH_FAILED -> {
                        val n = subject.toIntOrNull() ?: 0
                        pluralStringResource(R.plurals.browser_op_error_trash, n, n)
                    }
                    OperationError.IO, null -> subject
                }
                BasicText(
                    text = stringResource(R.string.browser_op_failed_prefix, cause),
                    style = typography.body.copy(color = colors.ink),
                    modifier = Modifier.weight(1f),
                )
                CaleIconButton(
                    icon = CaleIcons.Close,
                    contentDescription = stringResource(R.string.browser_close),
                    onClick = onDismiss,
                )
            }
        }
        else -> Unit
    }
}

@Composable
private fun FileThumbnailBox(
    node: FileNode,
    thumbnailLoader: ThumbnailLoader,
    size: Dp,
) {
    val colors = CaleTheme.colors
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = node.stableId, key2 = node.lastModifiedEpochMs) {
        value = if (thumbnailLoader.supportsThumbnail(node)) thumbnailLoader.load(node) else null
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CaleRadius.Control)
            .background(colors.surface2)
            .border(1.dp, colors.edgeSubtle, CaleRadius.Control),
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CaleIcon(
                imageVector = CaleIcons.forKind(node.kind),
                contentDescription = null,
                tint = colors.colorFor(node.kind),
                size = 18.dp,
            )
        }
    }
}

@Composable
private fun BreadcrumbBar(
    path: FsPath,
    internalLabel: String,
    safLabel: String,
    onNavigate: (FsPath) -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val scroll = rememberScrollState()
    val segments = remember(path, internalLabel, safLabel) { buildBreadcrumbs(path, internalLabel, safLabel) }

    LaunchedEffect(segments) {
        scroll.scrollTo(scroll.maxValue)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CaleRadius.Inner)
            .background(colors.recess)
            .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
            .horizontalScroll(scroll)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        segments.forEachIndexed { index, (label, target) ->
            val isLast = index == segments.lastIndex
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(CaleRadius.Control)
                    .clickable(enabled = !isLast) { onNavigate(target) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                BasicText(
                    text = label,
                    style = typography.readout.copy(color = if (isLast) colors.ink else colors.dim),
                )
            }
            if (!isLast) {
                CaleIcon(
                    imageVector = CaleIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.dim,
                    size = 14.dp,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListView(
    nodes: List<FileNode>,
    currentPath: FsPath,
    showRelativePath: Boolean,
    selectedPaths: Set<FsPath>,
    isSelectionMode: Boolean,
    thumbnailLoader: ThumbnailLoader,
    dateFormatter: DateFormat,
    onNodeClick: (FileNode) -> Unit,
    onNodeLongClick: (FileNode) -> Unit,
    onSetSelected: (FsPath, Boolean) -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val fontScale = LocalDensity.current.fontScale
    val nameBudget = if (fontScale >= 1.5f) 24 else 28
    val listState = rememberLazyListState()

    val dragSelectModifier = if (isSelectionMode) {
        Modifier.pointerInput(nodes, selectedPaths) {
            var dragTargetState = true
            var lastIndex = -1
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                        offset.y >= item.offset && offset.y <= item.offset + item.size
                    }
                    if (hit != null && hit.index in nodes.indices) {
                        val node = nodes[hit.index]
                        dragTargetState = node.path !in selectedPaths
                        lastIndex = hit.index
                        onSetSelected(node.path, dragTargetState)
                    }
                },
                onDrag = { change, _ ->
                    val y = change.position.y
                    val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                        y >= item.offset && y <= item.offset + item.size
                    }
                    if (hit != null && hit.index != lastIndex && hit.index in nodes.indices) {
                        val range = if (lastIndex >= 0) {
                            minOf(lastIndex, hit.index)..maxOf(lastIndex, hit.index)
                        } else {
                            hit.index..hit.index
                        }
                        lastIndex = hit.index
                        for (idx in range) {
                            if (idx in nodes.indices) {
                                onSetSelected(nodes[idx].path, dragTargetState)
                            }
                        }
                    }
                },
                onDragEnd = { lastIndex = -1 },
                onDragCancel = { lastIndex = -1 },
            )
        }
    } else {
        Modifier
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize().then(dragSelectModifier),
    ) {
        items(
            items = nodes,
            key = { it.stableId },
            contentType = { if (it.isDirectory) "dir" else "file" },
        ) { node ->
            val isSelected = node.path in selectedPaths
            val displayName = remember(node.name, nameBudget, node.isDirectory) {
                FileNameEllipsizer.ellipsizePreservingExtension(node.name, nameBudget, node.isDirectory)
            }
            val dateText = remember(node.lastModifiedEpochMs) {
                dateFormatter.format(Date(node.lastModifiedEpochMs))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(CaleRadius.Inner)
                    .background(if (isSelected) colors.accentTint else colors.surface)
                    .border(1.dp, if (isSelected) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
                    .combinedClickable(
                        onClick = { onNodeClick(node) },
                        onLongClick = { onNodeLongClick(node) },
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            ) {
                FileThumbnailBox(node = node, thumbnailLoader = thumbnailLoader, size = 38.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = displayName,
                        style = typography.filename.copy(color = colors.ink),
                        maxLines = if (fontScale >= 1.5f) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val detail = if (node.isDirectory) {
                        dateText
                    } else {
                        "${FileSizeFormatter.format(node.sizeBytes)} · $dateText"
                    }
                    BasicText(
                        text = detail,
                        style = typography.readout.copy(color = colors.dim),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showRelativePath) {
                        val rel = node.path.parent?.raw?.removePrefix(currentPath.raw)?.trimStart('/').orEmpty()
                        if (rel.isNotEmpty()) {
                            BasicText(
                                text = rel,
                                style = typography.readout.copy(color = colors.secondary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                if (isSelectionMode) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (isSelected) colors.accent else colors.recess)
                            .border(1.5.dp, if (isSelected) colors.accent else colors.edge, RoundedCornerShape(5.dp)),
                    ) {
                        if (isSelected) {
                            CaleIcon(imageVector = CaleIcons.Check, contentDescription = null, tint = colors.onAccent, size = 14.dp)
                        }
                    }
                } else if (node.isSymlink) {
                    BasicText(
                        text = stringResource(R.string.browser_symlink_tag),
                        style = typography.readout.copy(color = colors.secondary),
                    )
                } else if (!node.isDirectory && node.extension.isNotEmpty()) {
                    BasicText(
                        text = node.extension.uppercase(Locale.ROOT).take(5),
                        style = typography.readout.copy(color = colors.colorFor(node.kind)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridView(
    nodes: List<FileNode>,
    selectedPaths: Set<FsPath>,
    isSelectionMode: Boolean,
    thumbnailLoader: ThumbnailLoader,
    onNodeClick: (FileNode) -> Unit,
    onNodeLongClick: (FileNode) -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 148.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(
            items = nodes,
            key = { it.stableId },
            contentType = { if (it.isDirectory) "dir" else "file" },
        ) { node ->
            val isSelected = node.path in selectedPaths
            val displayName = remember(node.name, node.isDirectory) {
                FileNameEllipsizer.ellipsizePreservingExtension(node.name, 22, node.isDirectory)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 104.dp)
                    .clip(CaleRadius.Inner)
                    .background(if (isSelected) colors.accentTint else colors.surface)
                    .border(1.dp, if (isSelected) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
                    .combinedClickable(
                        onClick = { onNodeClick(node) },
                        onLongClick = { onNodeLongClick(node) },
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FileThumbnailBox(node = node, thumbnailLoader = thumbnailLoader, size = 40.dp)
                    if (isSelectionMode && isSelected) {
                        CaleIcon(imageVector = CaleIcons.Check, contentDescription = null, tint = colors.accent, size = 18.dp)
                    } else if (!node.isDirectory && node.extension.isNotEmpty()) {
                        BasicText(
                            text = node.extension.uppercase(Locale.ROOT).take(5),
                            style = typography.readout.copy(color = colors.colorFor(node.kind)),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                BasicText(
                    text = displayName,
                    style = typography.filename.copy(color = colors.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!node.isDirectory) {
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText(
                        text = FileSizeFormatter.format(node.sizeBytes),
                        style = typography.readout.copy(color = colors.dim),
                    )
                }
            }
        }
    }
}

@Composable
private fun NameInputSheet(
    sheet: BrowserInputSheet,
    error: QuickOpError?,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val initial = when (sheet) {
        BrowserInputSheet.NewFolder -> ""
        is BrowserInputSheet.Rename -> sheet.node.name
        is BrowserInputSheet.ZipSelection -> sheet.suggestedName
    }
    var value by remember(sheet) { mutableStateOf(initial) }
    val focusRequester = remember(sheet) { FocusRequester() }
    LaunchedEffect(sheet) {
        runCatching { focusRequester.requestFocus() }
    }

    val title = when (sheet) {
        BrowserInputSheet.NewFolder -> stringResource(R.string.browser_new_folder_title)
        is BrowserInputSheet.Rename -> stringResource(R.string.browser_rename_title)
        is BrowserInputSheet.ZipSelection -> stringResource(R.string.browser_zip_title)
    }
    val hint = when (sheet) {
        BrowserInputSheet.NewFolder -> stringResource(R.string.browser_new_folder_hint)
        is BrowserInputSheet.Rename -> stringResource(R.string.browser_rename_hint)
        is BrowserInputSheet.ZipSelection -> stringResource(R.string.browser_zip_hint)
    }

    CaleSheetOverlay(
        dismissContentDescription = stringResource(R.string.browser_action_sheet_dismiss),
        onDismiss = onDismiss,
    ) {
        CaleSectionHeading(text = title)
        Spacer(modifier = Modifier.height(12.dp))
        CaleTextField(
            value = value,
            onValueChange = { value = it },
            placeholder = hint,
            leadingIcon = CaleIcons.Rename,
            clearContentDescription = stringResource(R.string.browser_input_clear),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit(value) }),
            focusRequester = focusRequester,
        )
        if (error != null) {
            Spacer(modifier = Modifier.height(8.dp))
            val msg = when (error) {
                QuickOpError.INVALID_NAME -> stringResource(R.string.browser_quick_err_invalid)
                QuickOpError.ALREADY_EXISTS -> stringResource(R.string.browser_quick_err_exists)
                QuickOpError.ACCESS_DENIED -> stringResource(R.string.browser_quick_err_denied)
                else -> stringResource(R.string.browser_quick_err_generic)
            }
            BasicText(text = msg, style = typography.body.copy(color = colors.danger))
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CaleButton(
                text = stringResource(R.string.browser_cancel),
                onClick = onDismiss,
                primary = false,
                modifier = Modifier.weight(1f),
            )
            CaleButton(
                text = stringResource(R.string.browser_confirm),
                onClick = { onSubmit(value) },
                primary = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun ConflictResolutionSheet(
    prompt: ConflictPrompt,
    dateFormatter: DateFormat,
    onDecide: (ConflictDecision) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    var applyAll by remember(prompt) { mutableStateOf(false) }

    CaleSheetOverlay(
        dismissContentDescription = stringResource(R.string.browser_cancel),
        onDismiss = onCancel,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CaleIcon(imageVector = CaleIcons.Alert, contentDescription = null, tint = colors.semArchive)
            BasicText(
                text = stringResource(R.string.browser_conflict_title, prompt.fileName),
                style = typography.section.copy(color = colors.ink),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            val folderLabel = stringResource(R.string.browser_prop_folder)
            val srcSizeText = when {
                prompt.isDirectoryConflict -> folderLabel
                prompt.sourceSizeBytes <= 0L -> "—"
                else -> FileSizeFormatter.format(prompt.sourceSizeBytes)
            }
            val dstSizeText = when {
                prompt.isDirectoryConflict -> folderLabel
                else -> FileSizeFormatter.format(prompt.destSizeBytes)
            }
            CaleCard(contentPadding = 10.dp, backgroundColor = colors.recess, modifier = Modifier.weight(1f)) {
                BasicText(text = stringResource(R.string.browser_conflict_source), style = typography.dataLabel.copy(color = colors.dim))
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(text = srcSizeText, style = typography.readout.copy(color = colors.accent))
                BasicText(text = dateFormatter.format(Date(prompt.sourceModifiedMs)), style = typography.readout.copy(color = colors.dim))
            }
            CaleCard(contentPadding = 10.dp, backgroundColor = colors.recess, modifier = Modifier.weight(1f)) {
                BasicText(text = stringResource(R.string.browser_conflict_dest), style = typography.dataLabel.copy(color = colors.dim))
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(text = dstSizeText, style = typography.readout.copy(color = colors.ink))
                BasicText(text = dateFormatter.format(Date(prompt.destModifiedMs)), style = typography.readout.copy(color = colors.dim))
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(CaleRadius.Inner)
                .background(colors.recess)
                .border(1.dp, if (applyAll) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
                .toggleable(value = applyAll, role = Role.Checkbox, onValueChange = { applyAll = it })
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BasicText(
                text = stringResource(R.string.browser_conflict_apply_all),
                style = typography.body.copy(color = colors.ink),
            )
            if (applyAll) {
                CaleIcon(imageVector = CaleIcons.Check, contentDescription = null, tint = colors.accent, size = 18.dp)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            CaleButton(
                text = stringResource(if (prompt.isDirectoryConflict) R.string.browser_conflict_merge else R.string.browser_conflict_replace),
                onClick = {
                    val act = if (prompt.isDirectoryConflict) ConflictAction.MERGE else ConflictAction.REPLACE
                    onDecide(ConflictDecision(act, applyAll))
                },
                primary = true,
                modifier = Modifier.weight(1f),
            )
            CaleButton(
                text = stringResource(R.string.browser_conflict_rename),
                onClick = { onDecide(ConflictDecision(ConflictAction.RENAME_AUTO, applyAll)) },
                primary = false,
                modifier = Modifier.weight(1f),
            )
            CaleButton(
                text = stringResource(R.string.browser_conflict_skip),
                onClick = { onDecide(ConflictDecision(ConflictAction.SKIP, applyAll)) },
                primary = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LoadingStateCard(label: String) {
    val colors = CaleTheme.colors
    CaleCard(modifier = Modifier.fillMaxWidth()) {
        BasicText(text = label, style = CaleTheme.typography.section.copy(color = colors.ink))
        Spacer(modifier = Modifier.height(12.dp))
        repeat(3) { idx ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (idx == 1) 0.65f else 0.85f)
                    .height(12.dp)
                    .clip(CaleRadius.Gauge)
                    .background(colors.surface2),
            )
            if (idx < 2) Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EmptyStateCard(isFiltered: Boolean) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    CaleCard(modifier = Modifier.fillMaxWidth()) {
        BasicText(
            text = stringResource(if (isFiltered) R.string.browser_empty_filter_title else R.string.browser_empty_title),
            style = typography.section.copy(color = colors.ink),
        )
        Spacer(modifier = Modifier.height(6.dp))
        BasicText(
            text = stringResource(if (isFiltered) R.string.browser_empty_filter_body else R.string.browser_empty_body),
            style = typography.body.copy(color = colors.ink2),
        )
    }
}

@Composable
private fun ErrorStateCard(
    error: DirectoryError,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    onHome: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    val title = when (error) {
        DirectoryError.PermissionMissing -> stringResource(R.string.browser_error_permission_title)
        DirectoryError.AccessDenied -> stringResource(R.string.browser_error_denied_title)
        DirectoryError.NotFound -> stringResource(R.string.browser_error_not_found_title)
        DirectoryError.VolumeUnavailable -> stringResource(R.string.browser_error_volume_title)
        is DirectoryError.IoFailure -> stringResource(R.string.browser_error_io_title)
    }
    val body = when (error) {
        DirectoryError.PermissionMissing -> stringResource(R.string.browser_error_permission_body)
        DirectoryError.AccessDenied -> stringResource(R.string.browser_error_denied_body)
        DirectoryError.NotFound -> stringResource(R.string.browser_error_not_found_body)
        DirectoryError.VolumeUnavailable -> stringResource(R.string.browser_error_volume_body)
        is DirectoryError.IoFailure -> error.detail
    }

    CaleCard(borderColor = colors.danger, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CaleIcon(imageVector = CaleIcons.Alert, contentDescription = null, tint = colors.danger)
            BasicText(text = title, style = typography.section.copy(color = colors.danger))
        }
        Spacer(modifier = Modifier.height(8.dp))
        BasicText(text = body, style = typography.body.copy(color = colors.ink2))
        Spacer(modifier = Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            when (error) {
                DirectoryError.PermissionMissing -> {
                    CaleButton(
                        text = stringResource(R.string.browser_error_permission_cta),
                        onClick = onOpenSettings,
                        modifier = Modifier.weight(1f),
                    )
                }
                else -> {
                    CaleButton(
                        text = stringResource(R.string.browser_error_retry),
                        onClick = onRetry,
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.browser_error_home),
                        onClick = onHome,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SortSheet(
    current: SortSpec,
    onUpdate: (SortSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    CaleSheetOverlay(
        dismissContentDescription = stringResource(R.string.browser_sort_sheet_dismiss),
        onDismiss = onDismiss,
    ) {
        CaleSectionHeading(text = stringResource(R.string.browser_sort_sheet_title))
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CaleChoiceChip(
                text = stringResource(R.string.browser_sort_name),
                selected = current.field == SortField.NAME,
                onClick = { onUpdate(current.copy(field = SortField.NAME)) },
                modifier = Modifier.weight(1f),
            )
            CaleChoiceChip(
                text = stringResource(R.string.browser_sort_date),
                selected = current.field == SortField.DATE,
                onClick = { onUpdate(current.copy(field = SortField.DATE)) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CaleChoiceChip(
                text = stringResource(R.string.browser_sort_size),
                selected = current.field == SortField.SIZE,
                onClick = { onUpdate(current.copy(field = SortField.SIZE)) },
                modifier = Modifier.weight(1f),
            )
            CaleChoiceChip(
                text = stringResource(R.string.browser_sort_type),
                selected = current.field == SortField.TYPE,
                onClick = { onUpdate(current.copy(field = SortField.TYPE)) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CaleChoiceChip(
                text = stringResource(R.string.browser_sort_asc),
                selected = current.direction == SortDirection.ASC,
                onClick = { onUpdate(current.copy(direction = SortDirection.ASC)) },
                modifier = Modifier.weight(1f),
            )
            CaleChoiceChip(
                text = stringResource(R.string.browser_sort_desc),
                selected = current.direction == SortDirection.DESC,
                onClick = { onUpdate(current.copy(direction = SortDirection.DESC)) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(CaleRadius.Inner)
                .background(colors.recess)
                .border(1.dp, if (current.foldersFirst) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
                .toggleable(
                    value = current.foldersFirst,
                    role = Role.Checkbox,
                    onValueChange = { onUpdate(current.copy(foldersFirst = it)) },
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BasicText(
                text = stringResource(R.string.browser_sort_folders_first),
                style = typography.filename.copy(color = colors.ink),
            )
            if (current.foldersFirst) {
                CaleIcon(imageVector = CaleIcons.Check, contentDescription = null, tint = colors.accent, size = 18.dp)
            }
        }
    }
}

@Composable
private fun FileActionSheet(
    node: FileNode,
    dateFormatter: DateFormat,
    showOpenError: Boolean,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
    onReadText: () -> Unit,
    onInspect: () -> Unit,
    onAnalyzeFolder: () -> Unit,
    onOpenWith: () -> Unit,
    onExtract: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val inArchive = FsUriScheme.isArchivePath(node.path)
    val isBrowsableArchive = !node.isDirectory && FsUriScheme.isLocalPath(node.path) && FsUriScheme.isBrowsableArchiveName(node.name)
    val isTextPreviewable = !node.isDirectory && !inArchive && FsUriScheme.isTextPreviewableName(node.name)

    CaleSheetOverlay(
        dismissContentDescription = stringResource(R.string.browser_action_sheet_dismiss),
        onDismiss = onDismiss,
    ) {
        BasicText(
            text = node.name,
            style = typography.title.copy(color = colors.ink),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(10.dp))
        PropertyRow(label = stringResource(R.string.browser_prop_path), value = FsUriScheme.displayPath(node.path))
        PropertyRow(
            label = stringResource(R.string.browser_prop_size),
            value = if (node.isDirectory) stringResource(R.string.browser_prop_folder) else FileSizeFormatter.format(node.sizeBytes),
        )
        PropertyRow(
            label = stringResource(R.string.browser_prop_modified),
            value = dateFormatter.format(Date(node.lastModifiedEpochMs)),
        )
        if (showOpenError) {
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                text = stringResource(R.string.browser_action_open_error),
                style = typography.body.copy(color = colors.danger),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        if (inArchive) {
            CaleButton(
                text = stringResource(R.string.browser_archive_extract_item),
                onClick = onExtract,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CaleButton(
                    text = stringResource(R.string.browser_action_open),
                    onClick = onOpen,
                    modifier = Modifier.weight(1f),
                )
                CaleButton(
                    text = stringResource(R.string.browser_action_select),
                    onClick = onSelect,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CaleButton(
                    text = stringResource(R.string.browser_action_rename),
                    onClick = onRename,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
                if (isBrowsableArchive) {
                    CaleButton(
                        text = stringResource(R.string.browser_action_extract),
                        onClick = onExtract,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                } else if (isTextPreviewable) {
                    CaleButton(
                        text = stringResource(R.string.browser_action_read_text),
                        onClick = onReadText,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                } else if (node.isDirectory && FsUriScheme.isLocalPath(node.path)) {
                    CaleButton(
                        text = stringResource(R.string.analyzer_title),
                        onClick = onAnalyzeFolder,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                } else if (!node.isDirectory) {
                    CaleButton(
                        text = stringResource(R.string.browser_action_open_with),
                        onClick = onOpenWith,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (!node.isDirectory) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CaleButton(
                        text = stringResource(
                            if (node.kind == FileKind.APK) R.string.browser_action_inspect_apk else R.string.browser_action_inspect,
                        ),
                        onClick = onInspect,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.browser_action_open_with),
                        onClick = onOpenWith,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (!node.isDirectory) {
                    CaleButton(
                        text = stringResource(R.string.browser_action_share),
                        onClick = onShare,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
                CaleButton(
                    text = stringResource(R.string.browser_action_trash),
                    onClick = onTrash,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        BasicText(
            text = label,
            style = typography.dataLabel.copy(color = colors.dim),
            modifier = Modifier.width(74.dp),
        )
        BasicText(
            text = value,
            style = typography.readout.copy(color = colors.ink2),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun folderDisplayName(path: FsPath, internalLabel: String, safLabel: String): String {
    FsUriScheme.parseArchivePath(path)?.let { loc ->
        return if (loc.internalPath.isEmpty()) {
            FsPath(loc.archiveLocalPath).fileName
        } else {
            loc.internalPath.substringAfterLast('/')
        }
    }
    FsUriScheme.parseSafPath(path)?.let { loc ->
        return loc.documentId.substringAfterLast(':').substringAfterLast('/').ifBlank { safLabel }
    }
    return if (path.raw.trimEnd('/') == "/storage/emulated/0") internalLabel else path.fileName
}

private fun buildBreadcrumbs(path: FsPath, internalLabel: String, safLabel: String): List<Pair<String, FsPath>> {
    FsUriScheme.parseArchivePath(path)?.let { loc ->
        val archiveName = FsPath(loc.archiveLocalPath).fileName
        val result = mutableListOf(archiveName to FsUriScheme.buildArchivePath(loc.archiveLocalPath))
        if (loc.internalPath.isNotEmpty()) {
            val segs = loc.internalPath.split('/').filter { it.isNotEmpty() }
            var acc = ""
            for (s in segs) {
                acc = if (acc.isEmpty()) s else "$acc/$s"
                result += s to FsUriScheme.buildArchivePath(loc.archiveLocalPath, acc)
            }
        }
        return result
    }
    FsUriScheme.parseSafPath(path)?.let { loc ->
        val tail = loc.documentId.substringAfterLast(':').substringAfterLast('/').ifBlank { safLabel }
        return listOf(tail to path)
    }
    val normalized = path.raw.trimEnd('/')
    val primaryRoot = "/storage/emulated/0"
    if (normalized == primaryRoot) {
        return listOf(internalLabel to FsPath(primaryRoot))
    }
    if (normalized.startsWith("$primaryRoot/")) {
        val rel = normalized.removePrefix("$primaryRoot/").split("/").filter { it.isNotEmpty() }
        val result = mutableListOf(internalLabel to FsPath(primaryRoot))
        var acc = primaryRoot
        for (seg in rel) {
            acc = "$acc/$seg"
            result += seg to FsPath(acc)
        }
        return result
    }
    // Carte SD / clé USB montée sous /storage/<UUID>/... : ne jamais exposer /storage comme segment.
    if (normalized.startsWith("/storage/")) {
        val afterStorage = normalized.removePrefix("/storage/").split("/").filter { it.isNotEmpty() }
        if (afterStorage.isNotEmpty()) {
            val volId = afterStorage.first()
            var acc = "/storage/$volId"
            val result = mutableListOf(volId to FsPath(acc))
            for (seg in afterStorage.drop(1)) {
                acc = "$acc/$seg"
                result += seg to FsPath(acc)
            }
            return result
        }
    }
    val parts = normalized.split("/").filter { it.isNotEmpty() }
    val result = mutableListOf<Pair<String, FsPath>>()
    var acc = ""
    for (part in parts) {
        acc = "$acc/$part"
        result += part to FsPath(acc)
    }
    return result.ifEmpty { listOf("/" to FsPath("/")) }
}
