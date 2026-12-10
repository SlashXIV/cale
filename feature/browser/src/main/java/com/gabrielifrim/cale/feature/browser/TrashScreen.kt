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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.domain.model.TrashItem
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.component.CaleSectionHeading
import com.gabrielifrim.cale.core.ui.component.CaleSheetOverlay
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TrashScreen(
    onBack: () -> Unit,
    viewModel: TrashViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val lifecycleOwner = LocalLifecycleOwner.current
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.FRENCH) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmDeleteItem by remember { mutableStateOf<TrashItem?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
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
                BasicText(
                    text = stringResource(R.string.trash_title),
                    style = typography.title.copy(color = colors.ink),
                    modifier = Modifier.weight(1f),
                )
                if (items.isNotEmpty()) {
                    CaleButton(
                        text = stringResource(R.string.trash_empty_action),
                        onClick = { confirmEmpty = true },
                        primary = false,
                    )
                }
            }

            if (items.isEmpty()) {
                CaleCard(modifier = Modifier.fillMaxWidth()) {
                    BasicText(
                        text = stringResource(R.string.trash_empty_title),
                        style = typography.section.copy(color = colors.ink),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    BasicText(
                        text = stringResource(R.string.trash_empty_body),
                        style = typography.body.copy(color = colors.ink2),
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items = items, key = { it.id }) { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CaleRadius.Inner)
                                .background(colors.surface)
                                .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = item.displayName,
                                    style = typography.filename.copy(color = colors.ink),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                BasicText(
                                    text = "${FileSizeFormatter.format(item.sizeBytes)} · ${dateFormatter.format(Date(item.deletedAtEpochMs))}",
                                    style = typography.readout.copy(color = colors.dim),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                BasicText(
                                    text = item.originalPath.parent?.raw ?: item.originalPath.raw,
                                    style = typography.readout.copy(color = colors.dim),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            CaleIconButton(
                                icon = CaleIcons.Restore,
                                contentDescription = stringResource(R.string.trash_restore_cd, item.displayName),
                                onClick = { viewModel.restore(item) },
                                tint = colors.accent,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            CaleIconButton(
                                icon = CaleIcons.Trash,
                                contentDescription = stringResource(R.string.trash_delete_forever_cd, item.displayName),
                                onClick = { confirmDeleteItem = item },
                                tint = colors.danger,
                            )
                        }
                    }
                }
            }
        }

        // Confirmation réservée uniquement aux suppressions définitives irréversibles.
        if (confirmEmpty) {
            CaleSheetOverlay(
                dismissContentDescription = stringResource(R.string.browser_action_sheet_dismiss),
                onDismiss = { confirmEmpty = false },
            ) {
                CaleSectionHeading(text = stringResource(R.string.trash_confirm_empty_title))
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(
                    text = stringResource(R.string.trash_confirm_empty_body),
                    style = typography.body.copy(color = colors.ink2),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CaleButton(
                        text = stringResource(R.string.browser_cancel),
                        onClick = { confirmEmpty = false },
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.trash_empty_action),
                        onClick = {
                            confirmEmpty = false
                            viewModel.emptyTrash()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        val toDelete = confirmDeleteItem
        if (toDelete != null) {
            CaleSheetOverlay(
                dismissContentDescription = stringResource(R.string.browser_action_sheet_dismiss),
                onDismiss = { confirmDeleteItem = null },
            ) {
                CaleSectionHeading(text = stringResource(R.string.trash_confirm_delete_title))
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(
                    text = stringResource(R.string.trash_confirm_delete_body, toDelete.displayName),
                    style = typography.body.copy(color = colors.ink2),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CaleButton(
                        text = stringResource(R.string.browser_cancel),
                        onClick = { confirmDeleteItem = null },
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.trash_delete_forever_btn),
                        onClick = {
                            confirmDeleteItem = null
                            viewModel.deletePermanent(toDelete)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
