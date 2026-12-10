package com.gabrielifrim.cale.feature.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.StorageTreeNode
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleIcon
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme

@Composable
fun StorageAnalyzerScreen(
    onBack: () -> Unit,
    onOpenInBrowser: (FsPath) -> Unit,
    viewModel: StorageAnalyzerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val internalLabel = stringResource(R.string.browser_root_internal)

    BackHandler {
        if (!viewModel.drillUp()) onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CaleIconButton(
                icon = CaleIcons.Back,
                contentDescription = stringResource(R.string.browser_back),
                onClick = { if (!viewModel.drillUp()) onBack() },
            )
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = stringResource(R.string.analyzer_title),
                    style = typography.title.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val node = state.currentNode
                val subtitle = if (node != null) {
                    val label = if (node.path.raw.trimEnd('/') == "/storage/emulated/0") internalLabel else node.name
                    "$label · ${FileSizeFormatter.format(node.totalBytes)}"
                } else {
                    stringResource(R.string.analyzer_scanning)
                }
                BasicText(
                    text = subtitle,
                    style = typography.readout.copy(color = colors.accent),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.progress.isComplete) {
                CaleIconButton(
                    icon = CaleIcons.Restore,
                    contentDescription = stringResource(R.string.analyzer_rescan),
                    onClick = viewModel::rescan,
                )
            }
        }

        if (!state.progress.isComplete) {
            CaleCard(modifier = Modifier.fillMaxWidth()) {
                BasicText(
                    text = stringResource(R.string.analyzer_scanning),
                    style = typography.section.copy(color = colors.ink),
                )
                Spacer(modifier = Modifier.height(6.dp))
                val filesLabel = if (state.progress.scannedFiles == 0) {
                    stringResource(R.string.browser_status_count_empty)
                } else {
                    pluralStringResource(R.plurals.browser_status_count, state.progress.scannedFiles, state.progress.scannedFiles)
                }
                BasicText(
                    text = "$filesLabel · ${FileSizeFormatter.format(state.progress.scannedBytes)}",
                    style = typography.readout.copy(color = colors.accent),
                )
                if (state.progress.currentFolder.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    BasicText(
                        text = state.progress.currentFolder,
                        style = typography.readout.copy(color = colors.dim),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            val current = state.currentNode
            if (current == null || current.children.isEmpty()) {
                CaleCard(modifier = Modifier.fillMaxWidth()) {
                    BasicText(
                        text = stringResource(R.string.analyzer_empty),
                        style = typography.body.copy(color = colors.ink2),
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleButton(
                        text = stringResource(R.string.analyzer_open_folder),
                        onClick = { onOpenInBrowser(current.path) },
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }

                val parentTotal = current.totalBytes.coerceAtLeast(1L)
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(current.children, key = { it.path.raw }) { child ->
                        AnalyzerItemRow(
                            node = child,
                            parentTotalBytes = parentTotal,
                            onClick = {
                                if (child.isDirectory) viewModel.drillInto(child) else onOpenInBrowser(current.path)
                            },
                            onTrash = {
                                viewModel.trashNode(child)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzerItemRow(
    node: StorageTreeNode,
    parentTotalBytes: Long,
    onClick: () -> Unit,
    onTrash: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val wideFont = LocalDensity.current.fontScale >= 1.4f
    val ratio = (node.totalBytes.toFloat() / parentTotalBytes.toFloat()).coerceIn(0f, 1f)
    val pct = (ratio * 100f).toInt()
    val barColor = when {
        ratio >= 0.45f -> colors.semArchive
        ratio >= 0.20f -> colors.accent
        else -> colors.secondary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(CaleRadius.Inner)
            .background(colors.surface)
            .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CaleRadius.Inner)
                .background(colors.surface2),
        ) {
            CaleIcon(
                imageVector = if (node.isDirectory) CaleIcons.Folder else CaleIcons.File,
                contentDescription = null,
                tint = if (node.isDirectory) colors.semFolder else colors.ink2,
                size = 18.dp,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (wideFont) {
                BasicText(
                    text = node.name,
                    style = typography.filename.copy(color = colors.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                BasicText(
                    text = stringResource(R.string.analyzer_item_size_pct, FileSizeFormatter.format(node.totalBytes), pct),
                    style = typography.readout.copy(color = colors.ink2),
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicText(
                        text = node.name,
                        style = typography.filename.copy(color = colors.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicText(
                        text = stringResource(R.string.analyzer_item_size_pct, FileSizeFormatter.format(node.totalBytes), pct),
                        style = typography.readout.copy(color = colors.ink2),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.recess),
            ) {
                if (ratio > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        CaleIconButton(
            icon = CaleIcons.Trash,
            contentDescription = stringResource(R.string.analyzer_trash_item_cd, node.name),
            onClick = onTrash,
            tint = colors.danger,
        )
    }
}
