package com.gabrielifrim.cale.feature.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.domain.model.FolderDiffEntry
import com.gabrielifrim.cale.core.domain.model.FolderDiffStatus
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.OperationStatus
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleChoiceChip
import com.gabrielifrim.cale.core.ui.component.CaleIcon
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme
import java.text.DateFormat
import java.util.Locale

@Composable
fun DualPaneScreen(
    onBack: () -> Unit,
    viewModel: DualPaneViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val wideFont = LocalDensity.current.fontScale >= 1.4f
    val internalLabel = stringResource(R.string.browser_root_internal)
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.FRENCH) }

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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CaleIconButton(
                icon = CaleIcons.Back,
                contentDescription = stringResource(R.string.browser_back),
                onClick = onBack,
            )
            BasicText(
                text = stringResource(R.string.dual_title),
                style = typography.title.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CaleChoiceChip(
                text = stringResource(R.string.dual_diff_toggle),
                selected = state.diffMode,
                onClick = viewModel::toggleDiffMode,
            )
        }

        if (state.diffMode) {
            val summary = state.diffSummary
            if (summary != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleChoiceChip(
                        text = stringResource(R.string.dual_diff_only_changes),
                        selected = state.onlyDifferences,
                        onClick = viewModel::toggleOnlyDifferences,
                    )
                    BasicText(
                        text = stringResource(
                            R.string.dual_diff_counts,
                            summary.onlyLeftCount,
                            summary.onlyRightCount,
                            summary.differentCount,
                        ),
                        style = typography.readout.copy(color = colors.dim),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                val rows = if (state.onlyDifferences) {
                    summary.entries.filter { it.status != FolderDiffStatus.IDENTICAL }
                } else {
                    summary.entries
                }

                if (rows.isEmpty()) {
                    CaleCard(modifier = Modifier.fillMaxWidth()) {
                        BasicText(
                            text = stringResource(R.string.dual_diff_identical_all),
                            style = typography.body.copy(color = colors.accent),
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(rows, key = { "${it.name}_${it.status.name}" }) { entry ->
                            DiffEntryRow(
                                entry = entry,
                                onSyncToRight = { entry.leftNode?.let { viewModel.syncEntry(it.path, PaneSide.RIGHT) } },
                                onSyncToLeft = { entry.rightNode?.let { viewModel.syncEntry(it.path, PaneSide.LEFT) } },
                            )
                        }
                    }
                }
            }
        } else {
            val hasSelection = (state.activeSide == PaneSide.LEFT && state.left.selectedPath != null) ||
                (state.activeSide == PaneSide.RIGHT && state.right.selectedPath != null)

            if (wideFont) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    PaneCard(
                        side = PaneSide.LEFT,
                        pane = state.left,
                        active = state.activeSide == PaneSide.LEFT,
                        internalLabel = internalLabel,
                        onNavigateUp = { viewModel.navigateUp(PaneSide.LEFT) },
                        onOpenFolder = { viewModel.openPath(PaneSide.LEFT, it) },
                        onSelectItem = { viewModel.selectItem(PaneSide.LEFT, it) },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                    PaneCard(
                        side = PaneSide.RIGHT,
                        pane = state.right,
                        active = state.activeSide == PaneSide.RIGHT,
                        internalLabel = internalLabel,
                        onNavigateUp = { viewModel.navigateUp(PaneSide.RIGHT) },
                        onOpenFolder = { viewModel.openPath(PaneSide.RIGHT, it) },
                        onSelectItem = { viewModel.selectItem(PaneSide.RIGHT, it) },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    PaneCard(
                        side = PaneSide.LEFT,
                        pane = state.left,
                        active = state.activeSide == PaneSide.LEFT,
                        internalLabel = internalLabel,
                        onNavigateUp = { viewModel.navigateUp(PaneSide.LEFT) },
                        onOpenFolder = { viewModel.openPath(PaneSide.LEFT, it) },
                        onSelectItem = { viewModel.selectItem(PaneSide.LEFT, it) },
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                    PaneCard(
                        side = PaneSide.RIGHT,
                        pane = state.right,
                        active = state.activeSide == PaneSide.RIGHT,
                        internalLabel = internalLabel,
                        onNavigateUp = { viewModel.navigateUp(PaneSide.RIGHT) },
                        onOpenFolder = { viewModel.openPath(PaneSide.RIGHT, it) },
                        onSelectItem = { viewModel.selectItem(PaneSide.RIGHT, it) },
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }

            if (hasSelection) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleButton(
                        text = stringResource(R.string.dual_copy_other),
                        onClick = viewModel::copySelectedToOtherPane,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.dual_move_other),
                        onClick = viewModel::moveSelectedToOtherPane,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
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
private fun PaneCard(
    side: PaneSide,
    pane: PaneState,
    active: Boolean,
    internalLabel: String,
    onNavigateUp: () -> Unit,
    onOpenFolder: (FsPath) -> Unit,
    onSelectItem: (FsPath) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val title = if (pane.path.raw.trimEnd('/') == "/storage/emulated/0") internalLabel else pane.path.fileName
    val upCd = stringResource(
        if (side == PaneSide.LEFT) R.string.dual_up_left_cd else R.string.dual_up_right_cd,
    )

    Column(
        modifier = modifier
            .clip(CaleRadius.Outer)
            .background(colors.surface)
            .border(1.dp, if (active) colors.accent else colors.edgeSubtle, CaleRadius.Outer)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CaleIconButton(
                icon = CaleIcons.Back,
                contentDescription = upCd,
                onClick = onNavigateUp,
            )
            BasicText(
                text = title,
                style = typography.section.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            items(pane.nodes, key = { it.stableId }) { node ->
                val selected = pane.selectedPath == node.path
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CaleRadius.Inner)
                        .background(if (selected) colors.accentTint else colors.recess)
                        .border(1.dp, if (selected) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
                        .clickable(role = Role.Button) {
                            if (node.isDirectory) onOpenFolder(node.path) else onSelectItem(node.path)
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    CaleIcon(
                        imageVector = CaleIcons.forKind(node.kind),
                        contentDescription = null,
                        tint = colors.colorFor(node.kind),
                        size = 16.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = node.name,
                            style = typography.readout.copy(color = colors.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!node.isDirectory) {
                            BasicText(
                                text = FileSizeFormatter.format(node.sizeBytes),
                                style = typography.readout.copy(color = colors.dim),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffEntryRow(
    entry: FolderDiffEntry,
    onSyncToRight: () -> Unit,
    onSyncToLeft: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val badgeColor = when (entry.status) {
        FolderDiffStatus.ONLY_LEFT -> colors.accent
        FolderDiffStatus.ONLY_RIGHT -> colors.secondary
        FolderDiffStatus.DIFFERENT -> colors.semArchive
        FolderDiffStatus.IDENTICAL -> colors.dim
    }
    val statusText = when (entry.status) {
        FolderDiffStatus.ONLY_LEFT -> stringResource(R.string.dual_diff_only_left)
        FolderDiffStatus.ONLY_RIGHT -> stringResource(R.string.dual_diff_only_right)
        FolderDiffStatus.DIFFERENT -> stringResource(R.string.dual_diff_different)
        FolderDiffStatus.IDENTICAL -> stringResource(R.string.dual_diff_identical)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CaleRadius.Inner)
            .background(colors.surface)
            .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CaleRadius.Control)
                .background(badgeColor),
        )
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = entry.name,
                style = typography.filename.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = statusText,
                style = typography.readout.copy(color = badgeColor),
            )
        }
        if (entry.status == FolderDiffStatus.ONLY_LEFT || entry.status == FolderDiffStatus.DIFFERENT) {
            CaleButton(
                text = stringResource(R.string.dual_sync_right),
                onClick = onSyncToRight,
                primary = false,
            )
        } else if (entry.status == FolderDiffStatus.ONLY_RIGHT) {
            CaleButton(
                text = stringResource(R.string.dual_sync_left),
                onClick = onSyncToLeft,
                primary = false,
            )
        }
    }
}
