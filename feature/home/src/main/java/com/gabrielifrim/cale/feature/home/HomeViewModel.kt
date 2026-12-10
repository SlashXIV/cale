package com.gabrielifrim.cale.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.StorageVolumeInfo
import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.domain.repository.SettingsRepository
import com.gabrielifrim.cale.core.fs.AndroidFileLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class FavoriteItemUi(
    val folder: FavoriteFolder,
    val childCount: Int?,
)

@Immutable
data class HomeUiState(
    val hasAccess: Boolean = false,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val favorites: List<FavoriteItemUi> = emptyList(),
    val isLoading: Boolean = true,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val fsRepository: FileSystemRepository,
    private val settingsRepository: SettingsRepository,
    val fileLauncher: AndroidFileLauncher,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            combine(settingsRepository.settings, settingsRepository.pinnedFavorites) { settings, pinned ->
                settings.showHiddenFiles to pinned
            }.collect { (showHidden, pinned) ->
                loadFavorites(showHidden, pinned)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val hasAccess = fsRepository.hasAllFilesAccess()
            val volumes = fsRepository.getVolumes()
            _state.update {
                it.copy(
                    hasAccess = hasAccess,
                    volumes = volumes,
                    isLoading = false,
                )
            }
            if (hasAccess) {
                val defaults = fsRepository.getDefaultFavorites()
                val existingPinned = _state.value.favorites.filter { !it.folder.isPinnedDefault }.map { it.folder }
                val merged = mergeFavorites(defaults, existingPinned)
                val items = merged.map { fav ->
                    FavoriteItemUi(fav, fsRepository.getChildCount(fav.path, includeHidden = false))
                }
                _state.update { it.copy(favorites = items) }
            }
        }
    }

    private suspend fun loadFavorites(showHidden: Boolean, pinned: List<FavoriteFolder>) {
        val defaults = fsRepository.getDefaultFavorites()
        val merged = mergeFavorites(defaults, pinned)
        val hasAccess = fsRepository.hasAllFilesAccess()
        val items = merged.map { fav ->
            FavoriteItemUi(
                folder = fav,
                childCount = if (hasAccess) fsRepository.getChildCount(fav.path, showHidden) else null,
            )
        }
        _state.update { it.copy(hasAccess = hasAccess, favorites = items) }
    }

    private fun mergeFavorites(
        defaults: List<FavoriteFolder>,
        pinned: List<FavoriteFolder>,
    ): List<FavoriteFolder> {
        val seen = LinkedHashMap<FsPath, FavoriteFolder>()
        defaults.forEach { seen[it.path] = it }
        pinned.forEach { seen.putIfAbsent(it.path, it) }
        return seen.values.toList()
    }
}
