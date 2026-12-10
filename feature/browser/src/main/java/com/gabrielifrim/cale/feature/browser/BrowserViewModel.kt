package com.gabrielifrim.cale.feature.browser

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.logic.NaturalFileComparator
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FolderDisplayPrefs
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.ViewMode
import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.domain.repository.SettingsRepository
import com.gabrielifrim.cale.core.fs.AndroidFileLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class BrowserUiState(
    val currentPath: FsPath = FsPath("/storage/emulated/0"),
    val allNodes: List<FileNode> = emptyList(),
    val visibleNodes: List<FileNode> = emptyList(),
    val filterQuery: String = "",
    val displayPrefs: FolderDisplayPrefs = FolderDisplayPrefs(),
    val isPinned: Boolean = false,
    val showLoadingIndicator: Boolean = false,
    val error: DirectoryError? = null,
    val selectedNodeForSheet: FileNode? = null,
    val showSortSheet: Boolean = false,
    val openFailedMessage: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val fsRepository: FileSystemRepository,
    private val settingsRepository: SettingsRepository,
    val fileLauncher: AndroidFileLauncher,
) : ViewModel() {

    // Le dossier courant vit dans le SavedStateHandle (clé = argument « path » de la route) :
    // il survit à la rotation, au changement de thème et à la mort du processus.
    private val pathFlow = MutableStateFlow(FsPath(savedStateHandle[KEY_PATH] ?: "/storage/emulated/0"))
    private val refreshTick = MutableStateFlow(0)
    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            pathFlow.flatMapLatest { path ->
                combine(
                    settingsRepository.folderPrefs(path),
                    settingsRepository.pinnedFavorites,
                ) { prefs, pinned ->
                    Triple(path, prefs, pinned.any { it.path == path })
                }
            }.collect { (path, prefs, isPinned) ->
                _state.update { current ->
                    val sorted = applySortAndFilter(current.allNodes, prefs.sort, current.filterQuery)
                    current.copy(
                        currentPath = path,
                        displayPrefs = prefs,
                        isPinned = isPinned,
                        visibleNodes = sorted,
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                pathFlow,
                settingsRepository.settings,
                refreshTick,
            ) { path, settings, _ ->
                path to settings.showHiddenFiles
            }.collectLatest { (path, showHidden) ->
                loadDirectory(path, showHidden)
            }
        }
    }

    fun openPath(path: FsPath) {
        _state.update { it.copy(filterQuery = "", selectedNodeForSheet = null, openFailedMessage = false) }
        savedStateHandle[KEY_PATH] = path.raw
        pathFlow.value = path
    }

    fun navigateUp(): Boolean {
        val current = pathFlow.value
        val parent = current.parent ?: return false
        if (current.raw == "/storage/emulated/0" || parent.raw == "/storage/emulated" || parent.raw == "/storage") {
            return false
        }
        openPath(parent)
        return true
    }

    fun refresh() {
        refreshTick.update { it + 1 }
    }

    fun updateFilter(query: String) {
        _state.update { current ->
            current.copy(
                filterQuery = query,
                visibleNodes = applySortAndFilter(current.allNodes, current.displayPrefs.sort, query),
            )
        }
    }

    fun toggleViewMode() {
        val path = pathFlow.value
        val next = if (_state.value.displayPrefs.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        viewModelScope.launch { settingsRepository.setFolderViewMode(path, next) }
    }

    fun updateSort(sort: SortSpec) {
        val path = pathFlow.value
        viewModelScope.launch { settingsRepository.setFolderSort(path, sort) }
    }

    fun togglePinCurrent() {
        val path = pathFlow.value
        viewModelScope.launch {
            settingsRepository.toggleFavorite(FavoriteFolder(path = path, label = path.fileName))
        }
    }

    fun openSortSheet(show: Boolean) {
        _state.update { it.copy(showSortSheet = show) }
    }

    fun selectNodeForSheet(node: FileNode?) {
        _state.update { it.copy(selectedNodeForSheet = node, openFailedMessage = false) }
    }

    fun markOpenFailed() {
        _state.update { it.copy(openFailedMessage = true) }
    }

    private suspend fun loadDirectory(path: FsPath, showHidden: Boolean) {
        // Évite le clignotement sur les dossiers rapides : l'état de chargement n'apparaît qu'après 150 ms.
        // Enfant de ce chargement : annulé avec lui si l'utilisateur change de dossier entre-temps.
        val result = coroutineScope {
            val loaderJob = launch {
                delay(150L)
                _state.update { it.copy(showLoadingIndicator = true) }
            }
            fsRepository.listDirectory(path, showHidden).also { loaderJob.cancel() }
        }

        when (result) {
            is DirectoryListingResult.Success -> {
                _state.update { current ->
                    current.copy(
                        currentPath = path,
                        allNodes = result.nodes,
                        visibleNodes = applySortAndFilter(result.nodes, current.displayPrefs.sort, current.filterQuery),
                        showLoadingIndicator = false,
                        error = null,
                    )
                }
            }
            is DirectoryListingResult.Failure -> {
                _state.update {
                    it.copy(
                        currentPath = path,
                        allNodes = emptyList(),
                        visibleNodes = emptyList(),
                        showLoadingIndicator = false,
                        error = result.error,
                    )
                }
            }
        }
    }

    private fun applySortAndFilter(
        nodes: List<FileNode>,
        sort: SortSpec,
        query: String,
    ): List<FileNode> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            nodes
        } else {
            nodes.filter { it.name.contains(trimmed, ignoreCase = true) }
        }
        return filtered.sortedWith(NaturalFileComparator.comparator(sort))
    }

    private companion object {
        const val KEY_PATH = "path"
    }
}
