package com.gabrielifrim.cale.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.SafTreeRoot
import com.gabrielifrim.cale.core.domain.model.StorageCategory
import com.gabrielifrim.cale.core.domain.model.StorageVolumeInfo
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleIcon
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.component.CaleSectionHeading
import com.gabrielifrim.cale.core.ui.component.StorageGaugeBar
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    onOpenPath: (FsPath) -> Unit,
    onOpenAnalyzer: (FsPath) -> Unit,
    onOpenDualPane: () -> Unit,
    onOpenDuplicates: (FsPath) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val safPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            viewModel.mountSafTree(uri)
        }
    }

    // Rafraîchit automatiquement l'état des permissions et volumes au retour des paramètres Android.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val haptics = CaleTheme.haptics

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        item(key = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    BasicText(
                        text = stringResource(R.string.home_brand),
                        style = typography.poster.copy(color = colors.ink),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(colors.accent),
                    )
                }
                CaleIconButton(
                    icon = CaleIcons.Settings,
                    contentDescription = stringResource(R.string.home_action_settings),
                    onClick = onOpenSettings,
                )
            }
        }

        if (!state.hasAccess && !state.isLoading) {
            item(key = "permission") {
                CaleCard(borderColor = colors.accent) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CaleIcon(imageVector = CaleIcons.Alert, contentDescription = null, tint = colors.accent)
                        BasicText(
                            text = stringResource(R.string.home_permission_title),
                            style = typography.section.copy(color = colors.ink),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    BasicText(
                        text = stringResource(R.string.home_permission_body),
                        style = typography.body.copy(color = colors.ink2),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    CaleButton(
                        text = stringResource(R.string.home_permission_cta),
                        onClick = {
                            runCatching { context.startActivity(viewModel.fileLauncher.buildAllFilesAccessIntent()) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        val primary = state.volumes.firstOrNull { it.isPrimary } ?: state.volumes.firstOrNull()
        if (primary != null) {
            item(key = "primary_gauge") {
                PrimaryStorageCard(
                    volume = primary,
                    onClick = {
                        haptics.tick()
                        onOpenPath(primary.rootPath)
                    },
                    onOpenAnalyzer = {
                        haptics.tick()
                        onOpenAnalyzer(primary.rootPath)
                    },
                )
            }
        }

        if (state.volumes.isNotEmpty()) {
            item(key = "volumes_heading") {
                CaleSectionHeading(text = stringResource(R.string.home_section_volumes))
            }
            item(key = "volumes_grid") {
                val wideFont = LocalDensity.current.fontScale >= 1.4f
                val columns = if (wideFont || state.volumes.size == 1) 1 else 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.volumes.chunked(columns).forEach { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            rowItems.forEach { vol ->
                                VolumeTile(
                                    volume = vol,
                                    onClick = {
                                        haptics.tick()
                                        onOpenPath(vol.rootPath)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (columns == 2 && rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            item(key = "saf_roots_and_mount") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.safRoots.forEach { root ->
                        SafRootRow(
                            root = root,
                            onOpen = {
                                haptics.tick()
                                onOpenPath(FsUriScheme.buildSafPath(root.treeUri))
                            },
                            onUnmount = { viewModel.unmountSafTree(root.treeUri) },
                        )
                    }
                    CaleButton(
                        text = stringResource(R.string.home_saf_mount_cta),
                        onClick = { runCatching { safPicker.launch(null) } },
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item(key = "trash_row") {
            TrashShortcutRow(
                itemCount = state.trashSummary.itemCount,
                totalBytes = state.trashSummary.totalBytes,
                onClick = {
                    haptics.tick()
                    onOpenTrash()
                },
            )
        }

        item(key = "tools_heading") {
            CaleSectionHeading(text = stringResource(R.string.home_section_tools))
        }
        item(key = "tools_row") {
            val wideFont = LocalDensity.current.fontScale >= 1.4f
            val primaryRoot = primary?.rootPath ?: FsPath("/storage/emulated/0")
            if (wideFont) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaleButton(
                        text = stringResource(R.string.home_tool_dual_pane),
                        onClick = onOpenDualPane,
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CaleButton(
                        text = stringResource(R.string.home_tool_duplicates),
                        onClick = { onOpenDuplicates(primaryRoot) },
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleButton(
                        text = stringResource(R.string.home_tool_dual_pane),
                        onClick = onOpenDualPane,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                    CaleButton(
                        text = stringResource(R.string.home_tool_duplicates),
                        onClick = { onOpenDuplicates(primaryRoot) },
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "favorites_heading") {
            CaleSectionHeading(text = stringResource(R.string.home_section_favorites))
        }

        if (state.favorites.isEmpty()) {
            item(key = "favorites_empty") {
                CaleCard {
                    BasicText(
                        text = stringResource(R.string.home_favorites_empty),
                        style = typography.body.copy(color = colors.ink2),
                    )
                }
            }
        } else {
            items(items = state.favorites, key = { it.folder.path.raw }) { item ->
                FavoriteRow(
                    item = item,
                    onClick = {
                        haptics.tick()
                        onOpenPath(item.folder.path)
                    },
                )
            }
        }
    }
}

@Composable
private fun PrimaryStorageCard(
    volume: StorageVolumeInfo,
    onClick: () -> Unit,
    onOpenAnalyzer: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val wideFont = LocalDensity.current.fontScale >= 1.4f
    val freePercent = (volume.freeRatio * 100f).roundToInt()
    val openCd = stringResource(R.string.home_open_folder_cd, stringResource(R.string.home_storage_internal))

    val segments = buildList {
        if (volume.totalBytes > 0L) {
            val totalF = volume.totalBytes.toFloat()
            val indexedBytes = volume.breakdown.sumOf { it.bytes }
            volume.breakdown.forEach { usage ->
                val frac = (usage.bytes.toFloat() / totalF).coerceIn(0f, 1f)
                if (frac > 0.005f) add(frac to colors.colorFor(usage.category))
            }
            val residualBytes = (volume.usedBytes - indexedBytes).coerceAtLeast(0L)
            val residualFrac = (residualBytes.toFloat() / totalF).coerceIn(0f, 1f)
            if (residualFrac > 0.005f) {
                add(residualFrac to colors.edge)
            }
        }
    }

    CaleCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = openCd, role = Role.Button, onClick = onClick),
    ) {
        if (wideFont) {
            BasicText(
                text = stringResource(R.string.home_storage_internal).uppercase(),
                style = typography.dataLabel.copy(color = colors.dim),
            )
            Spacer(modifier = Modifier.height(2.dp))
            BasicText(
                text = stringResource(R.string.home_storage_free_percent, freePercent),
                style = typography.readout.copy(color = colors.accent),
            )
        } else {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                BasicText(
                    text = stringResource(R.string.home_storage_internal).uppercase(),
                    style = typography.dataLabel.copy(color = colors.dim),
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                BasicText(
                    text = stringResource(R.string.home_storage_free_percent, freePercent),
                    style = typography.readout.copy(color = colors.accent),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        if (wideFont) {
            BasicText(
                text = stringResource(R.string.home_storage_free_value, FileSizeFormatter.format(volume.freeBytes)),
                style = typography.figure.copy(color = colors.ink),
            )
            Spacer(modifier = Modifier.height(2.dp))
            BasicText(
                text = stringResource(R.string.home_storage_total_ratio, FileSizeFormatter.format(volume.totalBytes)),
                style = typography.readout.copy(color = colors.dim),
            )
        } else {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                BasicText(
                    text = stringResource(R.string.home_storage_free_value, FileSizeFormatter.format(volume.freeBytes)),
                    style = typography.figure.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                BasicText(
                    text = stringResource(R.string.home_storage_total_ratio, FileSizeFormatter.format(volume.totalBytes)),
                    style = typography.readout.copy(color = colors.dim),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        StorageGaugeBar(segments = segments)

        if (volume.breakdown.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            val legendCols = if (wideFont) 1 else 2
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                volume.breakdown.chunked(legendCols).forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        rowItems.forEach { usage ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(colors.colorFor(usage.category)),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                BasicText(
                                    text = categoryLabel(usage.category),
                                    style = typography.body.copy(color = colors.ink2),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                BasicText(
                                    text = FileSizeFormatter.format(usage.bytes),
                                    style = typography.readout.copy(color = colors.ink),
                                )
                            }
                        }
                        if (legendCols == 2 && rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        CaleButton(
            text = stringResource(R.string.home_analyzer_cta),
            onClick = onOpenAnalyzer,
            primary = false,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SafRootRow(
    root: SafTreeRoot,
    onOpen: () -> Unit,
    onUnmount: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val openCd = stringResource(R.string.home_open_folder_cd, root.label)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CaleRadius.Outer)
            .background(colors.surface)
            .border(1.dp, colors.edgeSubtle, CaleRadius.Outer)
            .clickable(onClickLabel = openCd, role = Role.Button, onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CaleRadius.Inner)
                .background(colors.surface2),
        ) {
            CaleIcon(imageVector = CaleIcons.Usb, contentDescription = null, tint = colors.secondary, size = 18.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = root.label,
                style = typography.filename.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = stringResource(R.string.home_saf_tag),
                style = typography.readout.copy(color = colors.secondary),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        CaleIconButton(
            icon = CaleIcons.Close,
            contentDescription = stringResource(R.string.home_saf_unmount_cd, root.label),
            onClick = onUnmount,
        )
    }
}

@Composable
private fun VolumeTile(
    volume: StorageVolumeInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val icon = if (volume.isRemovable) CaleIcons.Usb else CaleIcons.Folder
    val iconTint = if (volume.isRemovable) colors.secondary else colors.semFolder
    val tag = stringResource(if (volume.isRemovable) R.string.home_volume_removable_tag else R.string.home_volume_primary_tag)
    val openCd = stringResource(R.string.home_open_folder_cd, volume.label)

    CaleCard(
        contentPadding = 12.dp,
        modifier = modifier
            .heightIn(min = 84.dp)
            .clickable(onClickLabel = openCd, role = Role.Button, onClick = onClick),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            CaleIcon(imageVector = icon, contentDescription = null, tint = iconTint, size = 20.dp)
            BasicText(
                text = tag,
                style = typography.readout.copy(color = if (volume.isRemovable) colors.secondary else colors.dim),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        BasicText(
            text = volume.label,
            style = typography.filename.copy(color = colors.ink),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        BasicText(
            text = stringResource(
                R.string.home_storage_used_total,
                FileSizeFormatter.format(volume.usedBytes),
                FileSizeFormatter.format(volume.totalBytes),
            ),
            style = typography.readout.copy(color = colors.dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FavoriteRow(
    item: FavoriteItemUi,
    onClick: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val openCd = stringResource(R.string.home_open_folder_cd, item.folder.label)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CaleRadius.Outer)
            .background(colors.surface)
            .border(1.dp, colors.edgeSubtle, CaleRadius.Outer)
            .clickable(onClickLabel = openCd, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CaleRadius.Inner)
                .background(colors.surface2)
                .border(1.dp, colors.edgeSubtle, CaleRadius.Inner),
        ) {
            CaleIcon(
                imageVector = CaleIcons.Folder,
                contentDescription = null,
                tint = colors.semFolder,
                size = 18.dp,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = item.folder.label,
                style = typography.filename.copy(color = colors.ink),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.childCount != null) {
                Spacer(modifier = Modifier.height(2.dp))
                val countLabel = if (item.childCount == 0) {
                    stringResource(R.string.home_favorite_items_empty)
                } else {
                    pluralStringResource(R.plurals.home_favorite_items_count, item.childCount, item.childCount)
                }
                BasicText(
                    text = countLabel,
                    style = typography.readout.copy(color = colors.dim),
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        CaleIcon(
            imageVector = CaleIcons.ChevronRight,
            contentDescription = null,
            tint = colors.dim,
            size = 18.dp,
        )
    }
}

@Composable
private fun TrashShortcutRow(
    itemCount: Int,
    totalBytes: Long,
    onClick: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val title = stringResource(R.string.home_trash_title)
    val openCd = stringResource(R.string.home_open_folder_cd, title)
    val summary = if (itemCount == 0) {
        stringResource(R.string.home_trash_empty)
    } else {
        pluralStringResource(R.plurals.home_trash_summary, itemCount, itemCount, FileSizeFormatter.format(totalBytes))
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CaleRadius.Outer)
            .background(colors.surface)
            .border(1.dp, colors.edgeSubtle, CaleRadius.Outer)
            .clickable(onClickLabel = openCd, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CaleRadius.Inner)
                .background(colors.surface2)
                .border(1.dp, colors.edgeSubtle, CaleRadius.Inner),
        ) {
            CaleIcon(
                imageVector = CaleIcons.Trash,
                contentDescription = null,
                tint = colors.ink2,
                size = 18.dp,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = typography.filename.copy(color = colors.ink),
            )
            Spacer(modifier = Modifier.height(2.dp))
            BasicText(
                text = summary,
                style = typography.readout.copy(color = colors.dim),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        BasicText(
            text = stringResource(R.string.home_trash_retention),
            style = typography.readout.copy(color = colors.dim),
        )
        Spacer(modifier = Modifier.width(6.dp))
        CaleIcon(
            imageVector = CaleIcons.ChevronRight,
            contentDescription = null,
            tint = colors.dim,
            size = 18.dp,
        )
    }
}

@Composable
private fun categoryLabel(category: StorageCategory): String = when (category) {
    StorageCategory.MEDIA -> stringResource(R.string.home_cat_media)
    StorageCategory.ARCHIVES -> stringResource(R.string.home_cat_archives)
    StorageCategory.APPS -> stringResource(R.string.home_cat_apps)
    StorageCategory.DOCUMENTS -> stringResource(R.string.home_cat_docs)
    StorageCategory.OTHER -> stringResource(R.string.home_cat_other)
}
