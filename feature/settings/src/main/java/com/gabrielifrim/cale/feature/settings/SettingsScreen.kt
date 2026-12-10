package com.gabrielifrim.cale.feature.settings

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.model.MotionPreference
import com.gabrielifrim.cale.core.domain.model.ShizukuStatus
import com.gabrielifrim.cale.core.domain.model.ThemePreference
import com.gabrielifrim.cale.core.ui.component.CaleButton
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleChoiceChip
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.component.CaleSectionHeading
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme

@Composable
fun SettingsScreen(
    versionName: String,
    onBack: () -> Unit,
    onRequestBiometricAuth: (title: String, subtitle: String, onSuccess: () -> Unit, onUnavailable: () -> Unit) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val shizukuStatus by viewModel.shizukuStatus.collectAsStateWithLifecycle()
    var showBiometricUnavailable by remember { mutableStateOf(false) }
    val promptTitle = stringResource(R.string.settings_biometric_prompt_title)
    val promptSubtitle = stringResource(R.string.settings_biometric_prompt_subtitle)
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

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
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CaleIconButton(
                    icon = CaleIcons.Back,
                    contentDescription = stringResource(R.string.settings_back),
                    onClick = onBack,
                )
                BasicText(
                    text = stringResource(R.string.settings_title),
                    style = typography.title.copy(color = colors.ink),
                )
            }
        }

        item(key = "appearance") {
            CaleCard {
                CaleSectionHeading(text = stringResource(R.string.settings_appearance_heading))
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleChoiceChip(
                        text = stringResource(R.string.settings_theme_dark),
                        selected = settings.theme == ThemePreference.DARK,
                        onClick = { viewModel.setTheme(ThemePreference.DARK) },
                        modifier = Modifier.weight(1f),
                    )
                    CaleChoiceChip(
                        text = stringResource(R.string.settings_theme_light),
                        selected = settings.theme == ThemePreference.LIGHT,
                        onClick = { viewModel.setTheme(ThemePreference.LIGHT) },
                        modifier = Modifier.weight(1f),
                    )
                    CaleChoiceChip(
                        text = stringResource(R.string.settings_theme_system),
                        selected = settings.theme == ThemePreference.SYSTEM,
                        onClick = { viewModel.setTheme(ThemePreference.SYSTEM) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "motion") {
            CaleCard {
                CaleSectionHeading(text = stringResource(R.string.settings_motion_heading))
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CaleChoiceChip(
                        text = stringResource(R.string.settings_motion_expressive),
                        selected = settings.motion == MotionPreference.EXPRESSIVE,
                        onClick = { viewModel.setMotion(MotionPreference.EXPRESSIVE) },
                        modifier = Modifier.weight(1f),
                    )
                    CaleChoiceChip(
                        text = stringResource(R.string.settings_motion_sobre),
                        selected = settings.motion == MotionPreference.SOBRE,
                        onClick = { viewModel.setMotion(MotionPreference.SOBRE) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(
                    text = stringResource(R.string.settings_motion_hint),
                    style = typography.body.copy(color = colors.dim),
                )
            }
        }

        item(key = "explorer") {
            CaleCard {
                CaleSectionHeading(text = stringResource(R.string.settings_preferences_heading))
                Spacer(modifier = Modifier.height(10.dp))
                ToggleSettingRow(
                    title = stringResource(R.string.settings_hidden_title),
                    description = stringResource(R.string.settings_hidden_desc),
                    checked = settings.showHiddenFiles,
                    onToggle = {
                        val target = !settings.showHiddenFiles
                        if (target && settings.lockHiddenWithBiometrics) {
                            onRequestBiometricAuth(
                                promptTitle,
                                promptSubtitle,
                                {
                                    showBiometricUnavailable = false
                                    viewModel.setShowHidden(true)
                                },
                                { showBiometricUnavailable = true },
                            )
                        } else {
                            viewModel.setShowHidden(target)
                        }
                    },
                )
                Spacer(modifier = Modifier.height(10.dp))
                ToggleSettingRow(
                    title = stringResource(R.string.settings_hidden_biometric_title),
                    description = stringResource(R.string.settings_hidden_biometric_desc),
                    checked = settings.lockHiddenWithBiometrics,
                    onToggle = {
                        val target = !settings.lockHiddenWithBiometrics
                        onRequestBiometricAuth(
                            promptTitle,
                            promptSubtitle,
                            {
                                showBiometricUnavailable = false
                                viewModel.setLockHiddenWithBiometrics(target)
                            },
                            { showBiometricUnavailable = true },
                        )
                    },
                )
                if (showBiometricUnavailable) {
                    Spacer(modifier = Modifier.height(8.dp))
                    BasicText(
                        text = stringResource(R.string.settings_biometric_unavailable),
                        style = typography.body.copy(color = colors.danger),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                ToggleSettingRow(
                    title = stringResource(R.string.settings_haptics_title),
                    description = stringResource(R.string.settings_haptics_desc),
                    checked = settings.hapticsEnabled,
                    onToggle = { viewModel.setHaptics(!settings.hapticsEnabled) },
                )
            }
        }

        item(key = "shizuku") {
            CaleCard {
                CaleSectionHeading(text = stringResource(R.string.settings_shizuku_heading))
                Spacer(modifier = Modifier.height(6.dp))
                BasicText(
                    text = stringResource(R.string.settings_shizuku_desc),
                    style = typography.body.copy(color = colors.ink2),
                )
                Spacer(modifier = Modifier.height(8.dp))
                val (statusLabel, statusColor) = when (shizukuStatus) {
                    ShizukuStatus.READY -> stringResource(R.string.settings_shizuku_status_ready) to colors.accent
                    ShizukuStatus.PERMISSION_DENIED -> stringResource(R.string.settings_shizuku_status_denied) to colors.semArchive
                    ShizukuStatus.NOT_RUNNING -> stringResource(R.string.settings_shizuku_status_not_running) to colors.dim
                    ShizukuStatus.NOT_INSTALLED -> stringResource(R.string.settings_shizuku_status_not_installed) to colors.dim
                }
                BasicText(text = statusLabel, style = typography.readout.copy(color = statusColor))
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (shizukuStatus == ShizukuStatus.PERMISSION_DENIED) {
                        CaleButton(
                            text = stringResource(R.string.settings_shizuku_authorize),
                            onClick = viewModel::requestShizukuPermission,
                            primary = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CaleButton(
                        text = stringResource(R.string.settings_shizuku_refresh),
                        onClick = viewModel::refreshShizuku,
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "about") {
            CaleCard {
                CaleSectionHeading(text = stringResource(R.string.settings_about_heading))
                Spacer(modifier = Modifier.height(6.dp))
                BasicText(
                    text = stringResource(R.string.settings_about_line, versionName),
                    style = typography.body.copy(color = colors.ink2),
                )
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    description: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography
    val haptics = CaleTheme.haptics
    val wideFont = LocalDensity.current.fontScale >= 1.4f
    val stateLabel = stringResource(if (checked) R.string.settings_state_on else R.string.settings_state_off)
    val baseModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .clip(CaleRadius.Inner)
        .background(colors.recess)
        .border(1.dp, if (checked) colors.accent else colors.edgeSubtle, CaleRadius.Inner)
        .semantics {
            role = Role.Switch
            stateDescription = stateLabel
        }
        .clickable {
            haptics.tick()
            onToggle()
        }
        .padding(horizontal = 12.dp, vertical = 10.dp)

    if (wideFont) {
        Column(modifier = baseModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(text = title, style = typography.filename.copy(color = colors.ink))
            BasicText(text = description, style = typography.body.copy(color = colors.dim))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CaleRadius.Control)
                    .background(if (checked) colors.accent else colors.surface2)
                    .border(1.dp, if (checked) colors.accent else colors.edge, CaleRadius.Control)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                BasicText(
                    text = stateLabel,
                    style = typography.readout.copy(color = if (checked) colors.onAccent else colors.ink2),
                )
            }
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = baseModifier) {
            Column(modifier = Modifier.weight(1f)) {
                BasicText(text = title, style = typography.filename.copy(color = colors.ink))
                Spacer(modifier = Modifier.height(2.dp))
                BasicText(text = description, style = typography.body.copy(color = colors.dim))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CaleRadius.Control)
                    .background(if (checked) colors.accent else colors.surface2)
                    .border(1.dp, if (checked) colors.accent else colors.edge, CaleRadius.Control)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                BasicText(
                    text = stateLabel,
                    style = typography.readout.copy(color = if (checked) colors.onAccent else colors.ink2),
                )
            }
        }
    }
}
