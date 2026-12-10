package com.gabrielifrim.cale.feature.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gabrielifrim.cale.core.domain.model.ApkInspectInfo
import com.gabrielifrim.cale.core.domain.model.FileChecksums
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleChoiceChip
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.component.CaleSectionHeading
import com.gabrielifrim.cale.core.ui.component.CaleSheetOverlay
import com.gabrielifrim.cale.core.ui.component.CaleTextField
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme
import java.util.Locale

@Composable
internal fun FileInspectSheet(
    node: FileNode,
    checksums: FileChecksums?,
    checksumsLoading: Boolean,
    apkInfo: ApkInspectInfo?,
    apkLoading: Boolean,
    onComputeChecksums: () -> Unit,
    onInspectApk: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val isApk = node.kind == FileKind.APK
    var tab by remember(node) { mutableIntStateOf(if (isApk) 1 else 0) }
    var compareInput by remember(node) { mutableStateOf("") }

    LaunchedEffect(node, tab) {
        if (tab == 0 && checksums == null && !checksumsLoading) {
            onComputeChecksums()
        } else if (tab == 1 && isApk && apkInfo == null && !apkLoading) {
            onInspectApk()
        }
    }

    CaleSheetOverlay(
        dismissContentDescription = stringResource(R.string.browser_action_sheet_dismiss),
        onDismiss = onDismiss,
    ) {
        CaleSectionHeading(text = node.name)
        Spacer(modifier = Modifier.height(10.dp))

        if (isApk) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CaleChoiceChip(
                    text = stringResource(R.string.inspect_tab_apk),
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    modifier = Modifier.weight(1f),
                )
                CaleChoiceChip(
                    text = stringResource(R.string.inspect_tab_checksums),
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (tab == 0) {
            when {
                checksumsLoading -> {
                    BasicText(
                        text = stringResource(R.string.inspect_checksums_loading),
                        style = typography.body.copy(color = colors.ink2),
                    )
                }
                checksums == null -> {
                    BasicText(
                        text = stringResource(R.string.inspect_checksums_unavailable),
                        style = typography.body.copy(color = colors.danger),
                    )
                }
                else -> {
                    ChecksumRow(label = stringResource(R.string.inspect_hash_sha256), value = checksums.sha256)
                    ChecksumRow(label = stringResource(R.string.inspect_hash_sha1), value = checksums.sha1)
                    ChecksumRow(label = stringResource(R.string.inspect_hash_md5), value = checksums.md5)
                    ChecksumRow(label = stringResource(R.string.inspect_hash_crc32), value = checksums.crc32)
                    ChecksumRow(label = stringResource(R.string.inspect_hash_sha512), value = checksums.sha512)
                    Spacer(modifier = Modifier.height(10.dp))
                    CaleTextField(
                        value = compareInput,
                        onValueChange = { compareInput = it },
                        placeholder = stringResource(R.string.inspect_compare_hint),
                        leadingIcon = CaleIcons.Shield,
                        clearContentDescription = stringResource(R.string.browser_input_clear),
                    )
                    val trimmed = compareInput.trim().lowercase(Locale.ROOT)
                    if (trimmed.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val matches = trimmed == checksums.md5 ||
                            trimmed == checksums.sha1 ||
                            trimmed == checksums.sha256 ||
                            trimmed == checksums.sha512 ||
                            trimmed == checksums.crc32
                        BasicText(
                            text = stringResource(
                                if (matches) R.string.inspect_compare_match else R.string.inspect_compare_mismatch,
                            ),
                            style = typography.body.copy(color = if (matches) colors.accent else colors.danger),
                        )
                    }
                }
            }
        } else {
            when {
                apkLoading -> {
                    BasicText(
                        text = stringResource(R.string.inspect_apk_loading),
                        style = typography.body.copy(color = colors.ink2),
                    )
                }
                apkInfo == null -> {
                    BasicText(
                        text = stringResource(R.string.inspect_apk_unavailable),
                        style = typography.body.copy(color = colors.danger),
                    )
                }
                else -> {
                    ChecksumRow(label = stringResource(R.string.inspect_apk_app), value = apkInfo.appLabel)
                    ChecksumRow(label = stringResource(R.string.inspect_apk_package), value = apkInfo.packageName)
                    ChecksumRow(
                        label = stringResource(R.string.inspect_apk_version),
                        value = "${apkInfo.versionName} (${apkInfo.versionCode})",
                    )
                    ChecksumRow(
                        label = stringResource(R.string.inspect_apk_sdk),
                        value = "${apkInfo.minSdk} → ${apkInfo.targetSdk}",
                    )
                    apkInfo.signingSha256?.let { sig ->
                        ChecksumRow(label = stringResource(R.string.inspect_apk_signature), value = sig)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val permCount = apkInfo.permissions.size
                    val permHeader = if (permCount == 0) {
                        stringResource(R.string.inspect_apk_perms_none)
                    } else {
                        pluralStringResource(R.plurals.inspect_apk_perms_count, permCount, permCount)
                    }
                    BasicText(text = permHeader, style = typography.dataLabel.copy(color = colors.dim))
                    if (apkInfo.permissions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CaleRadius.Inner)
                                .background(colors.recess)
                                .border(1.dp, colors.edgeSubtle, CaleRadius.Inner)
                                .padding(8.dp),
                        ) {
                            apkInfo.permissions.take(12).forEach { perm ->
                                BasicText(
                                    text = perm.removePrefix("android.permission."),
                                    style = typography.readout.copy(color = colors.ink2),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (apkInfo.permissions.size > 12) {
                                val more = apkInfo.permissions.size - 12
                                BasicText(
                                    text = pluralStringResource(R.plurals.batch_rename_more, more, more),
                                    style = typography.readout.copy(color = colors.dim),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        CaleButton(
            text = stringResource(R.string.browser_close),
            onClick = onDismiss,
            primary = false,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ChecksumRow(label: String, value: String) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        BasicText(text = label, style = typography.dataLabel.copy(color = colors.dim))
        BasicText(
            text = value,
            style = typography.readout.copy(color = colors.ink),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
