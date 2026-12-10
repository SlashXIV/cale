package com.gabrielifrim.cale.feature.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gabrielifrim.cale.core.domain.logic.BatchRenameEngine
import com.gabrielifrim.cale.core.domain.model.BatchCaseMode
import com.gabrielifrim.cale.core.domain.model.BatchRenameSpec
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleChoiceChip
import com.gabrielifrim.cale.core.ui.component.CaleIcon
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.component.CaleSectionHeading
import com.gabrielifrim.cale.core.ui.component.CaleSheetOverlay
import com.gabrielifrim.cale.core.ui.component.CaleTextField
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme

@Composable
internal fun BatchRenameSheet(
    selectedNodes: List<FileNode>,
    existingNamesInFolder: Set<String>,
    onApply: (List<Pair<FsPath, String>>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    var spec by remember { mutableStateOf(BatchRenameSpec()) }
    val plan = remember(selectedNodes, existingNamesInFolder, spec) {
        BatchRenameEngine.preview(selectedNodes, existingNamesInFolder, spec)
    }

    CaleSheetOverlay(
        dismissContentDescription = stringResource(R.string.browser_action_sheet_dismiss),
        onDismiss = onDismiss,
    ) {
        CaleSectionHeading(text = stringResource(R.string.batch_rename_title))
        Spacer(modifier = Modifier.height(10.dp))

        CaleTextField(
            value = spec.search,
            onValueChange = { spec = spec.copy(search = it) },
            placeholder = stringResource(R.string.batch_rename_search_hint),
            leadingIcon = CaleIcons.Search,
            clearContentDescription = stringResource(R.string.browser_input_clear),
        )
        Spacer(modifier = Modifier.height(8.dp))
        CaleTextField(
            value = spec.replace,
            onValueChange = { spec = spec.copy(replace = it) },
            placeholder = stringResource(R.string.batch_rename_replace_hint),
            leadingIcon = CaleIcons.Rename,
            clearContentDescription = stringResource(R.string.browser_input_clear),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            CaleTextField(
                value = spec.prefix,
                onValueChange = { spec = spec.copy(prefix = it) },
                placeholder = stringResource(R.string.batch_rename_prefix_hint),
                leadingIcon = CaleIcons.Add,
                clearContentDescription = stringResource(R.string.browser_input_clear),
                modifier = Modifier.weight(1f),
            )
            CaleTextField(
                value = spec.suffix,
                onValueChange = { spec = spec.copy(suffix = it) },
                placeholder = stringResource(R.string.batch_rename_suffix_hint),
                leadingIcon = CaleIcons.Add,
                clearContentDescription = stringResource(R.string.browser_input_clear),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BatchToggleRow(
                label = stringResource(R.string.batch_rename_regex),
                checked = spec.useRegex,
                onToggle = { spec = spec.copy(useRegex = it) },
                modifier = Modifier.weight(1f),
            )
            BatchToggleRow(
                label = stringResource(R.string.batch_rename_numbering),
                checked = spec.addNumbering,
                onToggle = { spec = spec.copy(addNumbering = it) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            CaleChoiceChip(
                text = stringResource(R.string.batch_rename_case_same),
                selected = spec.caseMode == BatchCaseMode.UNCHANGED,
                onClick = { spec = spec.copy(caseMode = BatchCaseMode.UNCHANGED) },
                modifier = Modifier.weight(1f),
            )
            CaleChoiceChip(
                text = stringResource(R.string.batch_rename_case_lower),
                selected = spec.caseMode == BatchCaseMode.LOWER,
                onClick = { spec = spec.copy(caseMode = BatchCaseMode.LOWER) },
                modifier = Modifier.weight(1f),
            )
            CaleChoiceChip(
                text = stringResource(R.string.batch_rename_case_upper),
                selected = spec.caseMode == BatchCaseMode.UPPER,
                onClick = { spec = spec.copy(caseMode = BatchCaseMode.UPPER) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        if (plan.regexInvalid) {
            BasicText(
                text = stringResource(R.string.batch_rename_regex_error),
                style = typography.body.copy(color = colors.danger),
            )
        } else {
            val previewHeader = if (plan.changedCount == 0) {
                stringResource(R.string.batch_rename_preview_none)
            } else {
                pluralStringResource(R.plurals.batch_rename_preview_changed, plan.changedCount, plan.changedCount)
            }
            BasicText(
                text = previewHeader,
                style = typography.dataLabel.copy(color = colors.dim),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CaleRadius.Inner)
                    .background(colors.recess)
                    .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
                    .padding(10.dp),
            ) {
                plan.items.take(6).forEach { item ->
                    val statusColor = when {
                        item.isInvalid || item.hasCollision -> colors.danger
                        item.isChanged -> colors.accent
                        else -> colors.dim
                    }
                    BasicText(
                        text = "${item.originalName} → ${item.newName}",
                        style = typography.readout.copy(color = statusColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (plan.items.size > 6) {
                    val more = plan.items.size - 6
                    BasicText(
                        text = pluralStringResource(R.plurals.batch_rename_more, more, more),
                        style = typography.readout.copy(color = colors.dim),
                    )
                }
            }
            if (plan.hasErrors) {
                Spacer(modifier = Modifier.height(6.dp))
                BasicText(
                    text = stringResource(R.string.batch_rename_collision_error),
                    style = typography.body.copy(color = colors.danger),
                )
            }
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
                onClick = {
                    if (!plan.hasErrors && plan.changedCount > 0) {
                        onApply(plan.items.map { it.sourcePath to it.newName })
                    }
                },
                primary = true,
                enabled = !plan.hasErrors && plan.changedCount > 0,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BatchToggleRow(
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CaleRadius.Inner)
            .background(colors.recess)
            .border(1.dp, if (checked) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        BasicText(
            text = label,
            style = typography.readout.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (checked) {
            CaleIcon(imageVector = CaleIcons.Check, contentDescription = null, tint = colors.accent, size = 16.dp)
        }
    }
}
