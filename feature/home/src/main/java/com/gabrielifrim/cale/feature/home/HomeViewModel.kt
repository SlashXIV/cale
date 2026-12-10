package com.gabrielifrim.cale.feature.home

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.SafTreeRoot
import com.gabrielifrim.cale.core.domain.model.StorageVolumeInfo
import com.gabrielifrim.cale.core.domain.model.TrashSummary
import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.domain.repository.SettingsRepository
import com.gabrielifrim.cale.core.domain.repository.TrashRepository
import com.gabrielifrim.cale.core.fs.AndroidFileLauncher
import com.gabrielifrim.cale.core.fs.SafFileSystemDelegate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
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
    val safRoots: List<SafTreeRoot> = emptyList(),
    val favorites: List<FavoriteItemUi> = emptyList(),
    val trashSummary: TrashSummary = TrashSummary(),
    val isLoading: Boolean = true,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val fsRepository: FileSystemRepository,
    private val settingsRepository: SettingsRepository,
    private val trashRepository: TrashRepository,
    private val safDelegate: SafFileSystemDelegate,
    val fileLauncher: AndroidFileLauncher,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val refreshTick = MutableStateFlow(0)
    private var purgedOnStart = false

    init {
        // Pas de refresh() ici : l'écran le déclenche à chaque ON_RESUME, y compris le premier.
        viewModelScope.launch {
            trashRepository.summary.collect { summary ->
                _state.update { it.copy(trashSummary = summary) }
            }
        }
        viewModelScope.launch {
            settingsRepository.safRoots.collect { roots ->
                _state.update { it.copy(safRoots = roots) }
            }
        }
        viewModelScope.launch {
            combine(settingsRepository.settings, settingsRepository.pinnedFavorites, refreshTick) { settings, pinned, _ ->
                settings.showHiddenFiles to pinned
            }.collectLatest { (showHidden, pinned) ->
                loadFavorites(showHidden, pinned)
            }
        }
    }

    fun mountSafTree(uri: Uri) {
        viewModelScope.launch {
            val label = safDelegate.persistTreePermission(uri)
            settingsRepository.addSafRoot(SafTreeRoot(treeUri = uri.toString(), label = label))
        }
    }

    fun unmountSafTree(treeUri: String) {
        viewModelScope.launch {
            safDelegate.releaseTreePermission(treeUri)
            settingsRepository.removeSafRoot(treeUri)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val hasAccess = fsRepository.hasAllFilesAccess()
            val volumes = fsRepository.getVolumes()
            if (hasAccess) {
                if (!purgedOnStart) {
                    purgedOnStart = true
                    trashRepository.purgeExpired(maxAgeDays = 30)
                } else {
                    trashRepository.refresh()
                }
            }
            _state.update {
                it.copy(
                    hasAccess = hasAccess,
                    volumes = volumes,
                    isLoading = false,
                )
            }
        }
        // Recompte les favoris (l'accès a pu être accordé dans les paramètres Android).
        refreshTick.update { it + 1 }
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
