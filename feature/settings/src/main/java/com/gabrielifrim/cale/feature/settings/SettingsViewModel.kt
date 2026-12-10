package com.gabrielifrim.cale.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.model.AppSettings
import com.gabrielifrim.cale.core.domain.model.MotionPreference
import com.gabrielifrim.cale.core.domain.model.ShizukuStatus
import com.gabrielifrim.cale.core.domain.model.ThemePreference
import com.gabrielifrim.cale.core.domain.repository.SettingsRepository
import com.gabrielifrim.cale.core.domain.repository.ShizukuFileSystemGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val shizukuGateway: ShizukuFileSystemGateway,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    val shizukuStatus: StateFlow<ShizukuStatus> = shizukuGateway.status

    fun setTheme(theme: ThemePreference) = viewModelScope.launch { settingsRepository.setTheme(theme) }
    fun setMotion(motion: MotionPreference) = viewModelScope.launch { settingsRepository.setMotion(motion) }
    fun setHaptics(enabled: Boolean) = viewModelScope.launch { settingsRepository.setHapticsEnabled(enabled) }
    fun setShowHidden(show: Boolean) = viewModelScope.launch { settingsRepository.setShowHiddenFiles(show) }
    fun setLockHiddenWithBiometrics(locked: Boolean) = viewModelScope.launch {
        settingsRepository.setLockHiddenWithBiometrics(locked)
    }

    fun refreshShizuku() = shizukuGateway.refreshStatus()
    fun requestShizukuPermission() = shizukuGateway.requestPermission()
}
