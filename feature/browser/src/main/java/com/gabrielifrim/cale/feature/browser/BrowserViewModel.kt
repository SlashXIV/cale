package com.gabrielifrim.cale.feature.browser

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.logic.NaturalFileComparator
import com.gabrielifrim.cale.core.domain.logic.PathSafetyGuard
import com.gabrielifrim.cale.core.domain.model.ClipboardMode
import com.gabrielifrim.cale.core.domain.model.ClipboardState
import com.gabrielifrim.cale.core.domain.model.ConflictDecision
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FolderDisplayPrefs
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.OperationProgress
import com.gabrielifrim.cale.core.domain.model.QuickOpError
import com.gabrielifrim.cale.core.domain.model.QuickOpResult
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.ViewMode
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.domain.repository.SettingsRepository
import com.gabrielifrim.cale.core.fs.AndroidFileLauncher
import com.gabrielifrim.cale.core.fs.ThumbnailLoader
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

sealed interface BrowserInputSheet {
    data object NewFolder : BrowserInputSheet
    data class Rename(val node: FileNode) : BrowserInputSheet
    data class ZipSelection(val sources: List<FsPath>, val suggestedName: String) : BrowserInputSheet
}

@Immutable
data class BrowserUiState(
    val currentPath: FsPath = FsPath("/storage/emulated/0"),
    val allNodes: List<FileNode> = emptyList(),
    val visibleNodes: List<FileNode> = emptyList(),
    val filterQuery: String = "",
    val isRecursiveSearch: Boolean = false,
    val isSearchingRecursive: Boolean = false,
    val recursiveResults: List<FileNode> = emptyList(),
    val displayPrefs: FolderDisplayPrefs = FolderDisplayPrefs(),
    val isPinned: Boolean = false,
    val showLoadingIndicator: Boolean = false,
    val error: DirectoryError? = null,
    val selectedPaths: Set<FsPath> = emptySet(),
    val selectedNodeForSheet: FileNode? = null,
    val showSortSheet: Boolean = false,
    val inputSheet: BrowserInputSheet? = null,
    val inputError: QuickOpError? = null,
    val openFailedMessage: Boolean = false,
    val activeOperation: OperationProgress? = null,
    val clipboard: ClipboardState? = null,
) {
    val isSelectionMode: Boolean get() = selectedPaths.isNotEmpty()
    val displayedNodes: List<FileNode>
        get() = if (isRecursiveSearch && filterQuery.isNotBlank()) recursiveResults else visibleNodes
    val selectedBytes: Long
        get() = allNodes.filter { it.path in selectedPaths }.sumOf { it.sizeBytes }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val fsRepository: FileSystemRepository,
    private val settingsRepository: SettingsRepository,
    private val operationsRepository: FileOperationsRepository,
    val fileLauncher: AndroidFileLauncher,
    val thumbnailLoader: ThumbnailLoader,
) : ViewModel() {

    private val pathFlow = MutableStateFlow(FsPath(savedStateHandle[KEY_PATH] ?: "/storage/emulated/0"))
    private val refreshTick = MutableStateFlow(0)
    private val searchTrigger = MutableStateFlow(SearchTrigger("", false))
    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            operationsRepository.activeOperation.collect { op ->
                _state.update { it.copy(activeOperation = op) }
            }
        }
        viewModelScope.launch {
            operationsRepository.clipboard.collect { clip ->
                _state.update { it.copy(clipboard = clip) }
            }
        }
        viewModelScope.launch {
            operationsRepository.operationCompletedTick.collect { tick ->
                if (tick > 0L) refresh()
            }
        }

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

        viewModelScope.launch {
            combine(pathFlow, searchTrigger, settingsRepository.settings) { path, trig, settings ->
                Triple(path, trig, settings.showHiddenFiles)
            }.collectLatest { (path, trig, showHidden) ->
                if (!trig.recursive || trig.query.isBlank()) {
                    _state.update { it.copy(isSearchingRecursive = false, recursiveResults = emptyList()) }
                    return@collectLatest
                }
                delay(180L)
                _state.update { it.copy(isSearchingRecursive = true, recursiveResults = emptyList()) }
                val acc = mutableListOf<FileNode>()
                fsRepository.searchRecursive(path, trig.query, showHidden).collect { found ->
                    acc += found
                    if (acc.size <= 20 || acc.size % 15 == 0) {
                        _state.update { it.copy(recursiveResults = acc.toList()) }
                    }
                }
                _state.update { it.copy(isSearchingRecursive = false, recursiveResults = acc.toList()) }
            }
        }
    }

    fun openPath(path: FsPath) {
        _state.update {
            it.copy(
                filterQuery = "",
                isRecursiveSearch = false,
                recursiveResults = emptyList(),
                selectedPaths = emptySet(),
                selectedNodeForSheet = null,
                openFailedMessage = false,
            )
        }
        searchTrigger.value = SearchTrigger("", false)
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
        val recursive = _state.value.isRecursiveSearch
        _state.update { current ->
            current.copy(
                filterQuery = query,
                visibleNodes = applySortAndFilter(current.allNodes, current.displayPrefs.sort, query),
            )
        }
        searchTrigger.value = SearchTrigger(query, recursive)
    }

    fun setRecursiveSearch(recursive: Boolean) {
        val query = _state.value.filterQuery
        _state.update { it.copy(isRecursiveSearch = recursive) }
        searchTrigger.value = SearchTrigger(query, recursive)
    }

    fun toggleSelection(path: FsPath) {
        _state.update { cur ->
            val next = cur.selectedPaths.toMutableSet()
            if (!next.add(path)) next.remove(path)
            cur.copy(selectedPaths = next, selectedNodeForSheet = null)
        }
    }

    fun selectAllVisible() {
        _state.update { cur ->
            val visible = cur.displayedNodes.map { it.path }.toSet()
            val allSelected = visible.isNotEmpty() && cur.selectedPaths.containsAll(visible)
            cur.copy(selectedPaths = if (allSelected) emptySet() else visible)
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedPaths = emptySet()) }
    }

    fun copySelected() {
        val items = _state.value.selectedPaths.toList()
        if (items.isNotEmpty()) {
            operationsRepository.setClipboard(ClipboardMode.COPY, items)
            clearSelection()
        }
    }

    fun moveSelected() {
        val items = _state.value.selectedPaths.toList()
        if (items.isNotEmpty()) {
            operationsRepository.setClipboard(ClipboardMode.MOVE, items)
            clearSelection()
        }
    }

    fun pasteHere() {
        val clip = _state.value.clipboard ?: return
        val dest = pathFlow.value
        when (clip.mode) {
            ClipboardMode.COPY -> operationsRepository.startCopy(clip.items, dest)
            ClipboardMode.MOVE -> operationsRepository.startMove(clip.items, dest)
        }
    }

    fun clearClipboard() = operationsRepository.clearClipboard()

    fun trashSelected() {
        val items = _state.value.selectedPaths.toList()
        if (items.isNotEmpty()) {
            clearSelection()
            operationsRepository.startTrash(items)
        }
    }

    fun trashNode(node: FileNode) {
        _state.update { it.copy(selectedNodeForSheet = null) }
        operationsRepository.startTrash(listOf(node.path))
    }

    fun undoTrash(trashIds: List<String>) {
        if (trashIds.isNotEmpty()) {
            operationsRepository.startRestore(trashIds)
        }
    }

    fun unzipNode(node: FileNode) {
        _state.update { it.copy(selectedNodeForSheet = null) }
        operationsRepository.startUnzip(node.path, pathFlow.value)
    }

    fun openNewFolderSheet() {
        _state.update { it.copy(inputSheet = BrowserInputSheet.NewFolder, inputError = null) }
    }

    fun openRenameSheet(node: FileNode) {
        _state.update {
            it.copy(
                selectedNodeForSheet = null,
                inputSheet = BrowserInputSheet.Rename(node),
                inputError = null,
            )
        }
    }

    fun openZipSheetForSelection() {
        val items = _state.value.selectedPaths.toList()
        if (items.isEmpty()) return
        val suggested = if (items.size == 1) "${items.first().fileName}.zip" else "${pathFlow.value.fileName}.zip"
        _state.update {
            it.copy(
                inputSheet = BrowserInputSheet.ZipSelection(items, suggested),
                inputError = null,
            )
        }
    }

    fun dismissInputSheet() {
        _state.update { it.copy(inputSheet = null, inputError = null) }
    }

    fun submitInputSheet(value: String) {
        val sheet = _state.value.inputSheet ?: return
        viewModelScope.launch {
            when (sheet) {
                BrowserInputSheet.NewFolder -> {
                    when (val res = operationsRepository.createFolder(pathFlow.value, value)) {
                        QuickOpResult.Success -> dismissInputSheet()
                        is QuickOpResult.Failure -> _state.update { it.copy(inputError = res.reason) }
                    }
                }
                is BrowserInputSheet.Rename -> {
                    when (val res = operationsRepository.rename(sheet.node.path, value)) {
                        QuickOpResult.Success -> dismissInputSheet()
                        is QuickOpResult.Failure -> _state.update { it.copy(inputError = res.reason) }
                    }
                }
                is BrowserInputSheet.ZipSelection -> {
                    if (!PathSafetyGuard.isValidEntryName(value)) {
                        _state.update { it.copy(inputError = QuickOpError.INVALID_NAME) }
                    } else {
                        dismissInputSheet()
                        clearSelection()
                        operationsRepository.startZip(sheet.sources, pathFlow.value, value)
                    }
                }
            }
        }
    }

    fun resolveConflict(decision: ConflictDecision) = operationsRepository.resolveConflict(decision)
    fun cancelOperation() = operationsRepository.cancelActiveOperation()
    fun dismissOperationBanner() = operationsRepository.dismissFinishedOperation()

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
                    val existingPaths = result.nodes.map { it.path }.toSet()
                    current.copy(
                        currentPath = path,
                        allNodes = result.nodes,
                        visibleNodes = applySortAndFilter(result.nodes, current.displayPrefs.sort, current.filterQuery),
                        selectedPaths = current.selectedPaths.intersect(existingPaths),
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
                        selectedPaths = emptySet(),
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

    private data class SearchTrigger(val query: String, val recursive: Boolean)

    private companion object {
        const val KEY_PATH = "path"
    }
}
