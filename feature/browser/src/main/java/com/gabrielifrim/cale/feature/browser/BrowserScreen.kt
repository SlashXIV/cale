package com.gabrielifrim.cale.feature.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileNameEllipsizer
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.SortDirection
import com.gabrielifrim.cale.core.domain.model.SortField
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.ViewMode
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
    initialPath: FsPath,
    onBackToHome: () -> Unit,
    viewModel: BrowserViewModel = hiltViewModel(),
) {
    LaunchedEffect(initialPath) {
        viewModel.openPath(initialPath)
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val haptics = CaleTheme.haptics
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.FRENCH) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when {
            state.selectedNodeForSheet != null -> viewModel.selectNodeForSheet(null)
            state.showSortSheet -> viewModel.openSortSheet(false)
            !viewModel.navigateUp() -> onBackToHome()
        }
    }

    val openWithTitle = stringResource(R.string.browser_action_open_with)
    val shareTitle = stringResource(R.string.browser_action_share)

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
            // Barre supérieure : retour, nom du dossier, favori, vue, tri.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CaleIconButton(
                    icon = CaleIcons.Back,
                    contentDescription = stringResource(R.string.browser_back),
                    onClick = { if (!viewModel.navigateUp()) onBackToHome() },
                )
                BasicText(
                    text = folderDisplayName(state.currentPath, stringResource(R.string.browser_root_internal)),
                    style = typography.title.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CaleIconButton(
                    icon = CaleIcons.Pin,
                    contentDescription = stringResource(
                        if (state.isPinned) R.string.browser_unpin_favorite else R.string.browser_pin_favorite,
                    ),
                    active = state.isPinned,
                    onClick = viewModel::togglePinCurrent,
                )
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

            // Fil d'Ariane cliquable.
            BreadcrumbBar(
                path = state.currentPath,
                internalLabel = stringResource(R.string.browser_root_internal),
                onNavigate = viewModel::openPath,
            )

            // Filtre instantané dans le dossier courant.
            CaleTextField(
                value = state.filterQuery,
                onValueChange = viewModel::updateFilter,
                placeholder = stringResource(R.string.browser_filter_placeholder),
                leadingIcon = CaleIcons.Search,
                clearContentDescription = stringResource(R.string.browser_filter_clear),
            )

            // Ligne d'état : nombre d'éléments.
            if (state.error == null && !state.showLoadingIndicator) {
                val countText = if (state.filterQuery.isBlank()) {
                    pluralStringResource(R.plurals.browser_status_count, state.visibleNodes.size, state.visibleNodes.size)
                } else {
                    pluralStringResource(
                        R.plurals.browser_status_filtered,
                        state.visibleNodes.size,
                        state.visibleNodes.size,
                        state.allNodes.size,
                    )
                }
                BasicText(
                    text = countText,
                    style = typography.readout.copy(color = colors.dim),
                )
            }

            // Contenu principal : 4 états dessinés (chargement, erreur, vide, liste/grille).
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
                state.visibleNodes.isEmpty() -> {
                    EmptyStateCard(isFiltered = state.filterQuery.isNotBlank())
                }
                state.displayPrefs.viewMode == ViewMode.LIST -> {
                    FileListView(
                        nodes = state.visibleNodes,
                        dateFormatter = dateFormatter,
                        onNodeClick = { node ->
                            haptics.tick()
                            if (node.isDirectory) {
                                viewModel.openPath(node.path)
                            } else {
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
                        },
                        onNodeLongClick = { node ->
                            haptics.tick()
                            viewModel.selectNodeForSheet(node)
                        },
                    )
                }
                else -> {
                    FileGridView(
                        nodes = state.visibleNodes,
                        onNodeClick = { node ->
                            haptics.tick()
                            if (node.isDirectory) {
                                viewModel.openPath(node.path)
                            } else {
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
                        },
                        onNodeLongClick = { node ->
                            haptics.tick()
                            viewModel.selectNodeForSheet(node)
                        },
                    )
                }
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
                onOpen = {
                    if (sheetNode.isDirectory) {
                        viewModel.selectNodeForSheet(null)
                        viewModel.openPath(sheetNode.path)
                    } else if (viewModel.fileLauncher.openFile(sheetNode.path, false, openWithTitle)) {
                        viewModel.selectNodeForSheet(null)
                    } else {
                        viewModel.markOpenFailed()
                    }
                },
                onOpenWith = {
                    if (viewModel.fileLauncher.openFile(sheetNode.path, true, openWithTitle)) {
                        viewModel.selectNodeForSheet(null)
                    } else {
                        viewModel.markOpenFailed()
                    }
                },
                onShare = {
                    viewModel.fileLauncher.shareFile(sheetNode.path, shareTitle)
                    viewModel.selectNodeForSheet(null)
                },
                onDismiss = { viewModel.selectNodeForSheet(null) },
            )
        }
    }
}

@Composable
private fun BreadcrumbBar(
    path: FsPath,
    internalLabel: String,
    onNavigate: (FsPath) -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val scroll = rememberScrollState()
    val segments = remember(path, internalLabel) { buildBreadcrumbs(path, internalLabel) }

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
    dateFormatter: DateFormat,
    onNodeClick: (FileNode) -> Unit,
    onNodeLongClick: (FileNode) -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val fontScale = LocalDensity.current.fontScale
    val nameBudget = if (fontScale >= 1.5f) 24 else 28

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(
            items = nodes,
            key = { it.stableId },
            contentType = { if (it.isDirectory) "dir" else "file" },
        ) { node ->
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
                    .background(colors.surface)
                    .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
                    .combinedClickable(
                        onClick = { onNodeClick(node) },
                        onLongClick = { onNodeLongClick(node) },
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CaleRadius.Control)
                        .background(colors.surface2)
                        .border(1.dp, colors.edgeSubtle, CaleRadius.Control),
                ) {
                    CaleIcon(
                        imageVector = CaleIcons.forKind(node.kind),
                        contentDescription = null,
                        tint = colors.colorFor(node.kind),
                        size = 18.dp,
                    )
                }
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
                }
                if (node.isSymlink) {
                    Spacer(modifier = Modifier.width(6.dp))
                    BasicText(
                        text = stringResource(R.string.browser_symlink_tag),
                        style = typography.readout.copy(color = colors.secondary),
                    )
                } else if (!node.isDirectory && node.extension.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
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
            val displayName = remember(node.name, node.isDirectory) {
                FileNameEllipsizer.ellipsizePreservingExtension(node.name, 22, node.isDirectory)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp)
                    .clip(CaleRadius.Inner)
                    .background(colors.surface)
                    .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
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
                    CaleIcon(
                        imageVector = CaleIcons.forKind(node.kind),
                        contentDescription = null,
                        tint = colors.colorFor(node.kind),
                        size = 22.dp,
                    )
                    if (!node.isDirectory && node.extension.isNotEmpty()) {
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
                .semantics { role = Role.Checkbox }
                .clickable { onUpdate(current.copy(foldersFirst = !current.foldersFirst)) }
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
    onOpen: () -> Unit,
    onOpenWith: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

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
        PropertyRow(
            label = stringResource(R.string.browser_prop_path),
            value = node.path.raw,
        )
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CaleButton(
                text = stringResource(R.string.browser_action_open),
                onClick = onOpen,
                modifier = Modifier.weight(1f),
            )
            if (!node.isDirectory) {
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
            CaleButton(
                text = stringResource(R.string.browser_action_share),
                onClick = onShare,
                primary = false,
                modifier = Modifier.fillMaxWidth(),
            )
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

private fun folderDisplayName(path: FsPath, internalLabel: String): String =
    if (path.raw.trimEnd('/') == "/storage/emulated/0") internalLabel else path.fileName

private fun buildBreadcrumbs(path: FsPath, internalLabel: String): List<Pair<String, FsPath>> {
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
    val parts = normalized.split("/").filter { it.isNotEmpty() }
    val result = mutableListOf<Pair<String, FsPath>>()
    var acc = ""
    for (part in parts) {
        acc = "$acc/$part"
        result += part to FsPath(acc)
    }
    return result.ifEmpty { listOf("/" to FsPath("/")) }
}
