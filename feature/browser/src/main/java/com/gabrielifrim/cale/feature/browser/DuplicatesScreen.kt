package com.gabrielifrim.cale.feature.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.domain.model.DuplicateGroup
import com.gabrielifrim.cale.core.domain.model.DuplicateScanPhase
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleIcon
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme

@Composable
fun DuplicatesScreen(
    onBack: () -> Unit,
    viewModel: DuplicatesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val prog = state.progress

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
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = stringResource(R.string.dup_title),
                    style = typography.title.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (prog.isComplete && prog.groups.isNotEmpty()) {
                    val count = prog.groups.size
                    val groupsLabel = pluralStringResource(R.plurals.dup_groups_count, count, count)
                    BasicText(
                        text = "$groupsLabel · ${FileSizeFormatter.format(prog.totalReclaimableBytes)}",
                        style = typography.readout.copy(color = colors.accent),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (prog.isComplete) {
                CaleIconButton(
                    icon = CaleIcons.Restore,
                    contentDescription = stringResource(R.string.analyzer_rescan),
                    onClick = viewModel::rescan,
                )
            }
        }

        if (!prog.isComplete) {
            CaleCard(modifier = Modifier.fillMaxWidth()) {
                val phaseText = when (prog.phase) {
                    DuplicateScanPhase.SCANNING_SIZES -> stringResource(R.string.dup_phase_sizes)
                    DuplicateScanPhase.HASHING_CANDIDATES -> stringResource(R.string.dup_phase_hashing)
                    DuplicateScanPhase.COMPLETE -> stringResource(R.string.dup_phase_sizes)
                }
                BasicText(text = phaseText, style = typography.section.copy(color = colors.ink))
                Spacer(modifier = Modifier.height(6.dp))
                val scannedLabel = if (prog.scannedFiles == 0) {
                    stringResource(R.string.browser_status_count_empty)
                } else {
                    pluralStringResource(R.plurals.browser_status_count, prog.scannedFiles, prog.scannedFiles)
                }
                BasicText(text = scannedLabel, style = typography.readout.copy(color = colors.accent))
            }
        } else if (prog.groups.isEmpty()) {
            CaleCard(modifier = Modifier.fillMaxWidth()) {
                BasicText(
                    text = stringResource(R.string.dup_empty_title),
                    style = typography.section.copy(color = colors.ink),
                )
                Spacer(modifier = Modifier.height(6.dp))
                BasicText(
                    text = stringResource(R.string.dup_empty_body),
                    style = typography.body.copy(color = colors.ink2),
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CaleButton(
                    text = stringResource(R.string.dup_keep_newest),
                    onClick = viewModel::selectKeepNewest,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
                CaleButton(
                    text = stringResource(R.string.dup_keep_oldest),
                    onClick = viewModel::selectKeepOldest,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(prog.groups, key = { it.sha256 }) { group ->
                    DuplicateGroupCard(
                        group = group,
                        selected = state.selectedToTrash,
                        onToggle = viewModel::toggleFile,
                    )
                }
            }

            if (state.selectedToTrash.isNotEmpty()) {
                val n = state.selectedToTrash.size
                CaleButton(
                    text = pluralStringResource(
                        R.plurals.dup_trash_selected_cta,
                        n,
                        n,
                        FileSizeFormatter.format(state.selectedBytes),
                    ),
                    onClick = viewModel::trashSelected,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    selected: Set<FsPath>,
    onToggle: (FsPath) -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    CaleCard(contentPadding = 12.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            BasicText(
                text = "${group.files.size} × ${FileSizeFormatter.format(group.sizeBytes)}",
                style = typography.section.copy(color = colors.ink),
            )
            BasicText(
                text = group.sha256.take(10),
                style = typography.readout.copy(color = colors.dim),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            group.files.forEach { file ->
                val isChecked = file.path in selected
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CaleRadius.Inner)
                        .background(if (isChecked) colors.dangerTint else colors.recess)
                        .border(1.dp, if (isChecked) colors.danger else colors.edgeSubtle, CaleRadius.Inner)
                        .toggleable(value = isChecked, role = Role.Checkbox, onValueChange = { onToggle(file.path) })
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = file.name,
                            style = typography.filename.copy(color = colors.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            text = file.path.parent?.raw?.removePrefix("/storage/emulated/0").orEmpty().ifEmpty { "/" },
                            style = typography.readout.copy(color = colors.dim),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (isChecked) colors.danger else colors.surface)
                            .border(1.5.dp, if (isChecked) colors.danger else colors.edge, RoundedCornerShape(5.dp)),
                    ) {
                        if (isChecked) {
                            CaleIcon(imageVector = CaleIcons.Check, contentDescription = null, tint = colors.onAccent, size = 14.dp)
                        }
                    }
                }
            }
        }
    }
}
