package com.gabrielifrim.cale.feature.browser

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.logic.NaturalFileComparator
import com.gabrielifrim.cale.core.domain.logic.PathSafetyGuard
import com.gabrielifrim.cale.core.domain.model.ApkInspectInfo
import com.gabrielifrim.cale.core.domain.model.BrowserTab
import com.gabrielifrim.cale.core.domain.model.ClipboardMode
import com.gabrielifrim.cale.core.domain.model.ClipboardState
import com.gabrielifrim.cale.core.domain.model.ConflictDecision
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FileChecksums
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FolderDisplayPrefs
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.OperationProgress
import com.gabrielifrim.cale.core.domain.model.QuickOpError
import com.gabrielifrim.cale.core.domain.model.QuickOpResult
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.ViewMode
import com.gabrielifrim.cale.core.domain.repository.FileInspectionRepository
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

sealed interface BrowserInputSheet {
    data object NewFolder : BrowserInputSheet
    data class Rename(val node: FileNode) : BrowserInputSheet
    data class ZipSelection(val sources: List<FsPath>, val suggestedName: String) : BrowserInputSheet
}

@Immutable
data class BrowserUiState(
    val currentPath: FsPath = FsPath("/storage/emulated/0"),
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String? = null,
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
    val showBatchRenameSheet: Boolean = false,
    /** Éléments hors corbeille en attente de confirmation de suppression définitive. */
    val pendingPermanentDelete: List<FsPath> = emptyList(),
    val inspectNode: FileNode? = null,
    val inspectChecksums: FileChecksums? = null,
    val inspectChecksumsLoading: Boolean = false,
    val inspectApkInfo: ApkInspectInfo? = null,
    val inspectApkLoading: Boolean = false,
    val showBusyNotice: Boolean = false,
    val openFailedMessage: Boolean = false,
    val activeOperation: OperationProgress? = null,
    val clipboard: ClipboardState? = null,
) {
    val isSelectionMode: Boolean get() = selectedPaths.isNotEmpty()
    val isArchiveMode: Boolean get() = FsUriScheme.isArchivePath(currentPath)
    val isSafMode: Boolean get() = FsUriScheme.isSafPath(currentPath)
    val displayedNodes: List<FileNode>
        get() = if (isRecursiveSearch && filterQuery.isNotBlank()) recursiveResults else visibleNodes
    val selectedBytes: Long
        get() = allNodes.filter { it.path in selectedPaths }.sumOf { it.sizeBytes }
    val selectedNodesOrdered: List<FileNode>
        get() = displayedNodes.filter { it.path in selectedPaths }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val fsRepository: FileSystemRepository,
    private val settingsRepository: SettingsRepository,
    private val operationsRepository: FileOperationsRepository,
    private val inspectionRepository: FileInspectionRepository,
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
            operationsRepository.busyEvents.collectLatest {
                _state.update { it.copy(showBusyNotice = true) }
                delay(3200L)
                _state.update { it.copy(showBusyNotice = false) }
            }
        }
        viewModelScope.launch {
            initPersistedTabs()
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
        updateActiveTabPath(path)
    }

    fun switchTab(tabId: String) {
        val tab = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        _state.update { it.copy(activeTabId = tabId) }
        openPath(tab.path)
        persistTabs()
    }

    fun addTab() {
        val current = _state.value.currentPath
        val nextId = UUID.randomUUID().toString().take(8)
        val newTab = BrowserTab(id = nextId, path = current)
        _state.update { it.copy(tabs = it.tabs + newTab, activeTabId = nextId) }
        persistTabs()
    }

    fun closeTab(tabId: String) {
        val tabs = _state.value.tabs
        if (tabs.size <= 1) return
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return
        val remaining = tabs.filterNot { it.id == tabId }
        val wasActive = _state.value.activeTabId == tabId
        val nextActive = if (wasActive) {
            remaining[idx.coerceAtMost(remaining.lastIndex)]
        } else {
            remaining.firstOrNull { it.id == _state.value.activeTabId } ?: remaining.first()
        }
        _state.update { it.copy(tabs = remaining, activeTabId = nextActive.id) }
        if (wasActive) {
            openPath(nextActive.path)
        }
        persistTabs()
    }

    private suspend fun initPersistedTabs() {
        val initialPath = pathFlow.value
        val saved = settingsRepository.browserTabs.first()
        val savedActive = settingsRepository.activeTabId.first()
        if (saved.isEmpty()) {
            val tab = BrowserTab(id = UUID.randomUUID().toString().take(8), path = initialPath)
            _state.update { it.copy(tabs = listOf(tab), activeTabId = tab.id) }
            settingsRepository.saveBrowserTabs(listOf(tab), tab.id)
        } else {
            val existingForPath = saved.firstOrNull { it.path == initialPath }
            if (existingForPath != null) {
                _state.update { it.copy(tabs = saved, activeTabId = existingForPath.id) }
                settingsRepository.saveBrowserTabs(saved, existingForPath.id)
            } else {
                val targetId = savedActive?.takeIf { id -> saved.any { it.id == id } } ?: saved.first().id
                val updated = saved.map { if (it.id == targetId) it.copy(path = initialPath) else it }
                _state.update { it.copy(tabs = updated, activeTabId = targetId) }
                settingsRepository.saveBrowserTabs(updated, targetId)
            }
        }
    }

    private fun updateActiveTabPath(path: FsPath) {
        val activeId = _state.value.activeTabId ?: return
        val updated = _state.value.tabs.map { if (it.id == activeId) it.copy(path = path) else it }
        _state.update { it.copy(tabs = updated) }
        persistTabs()
    }

    private fun persistTabs() {
        val tabs = _state.value.tabs
        val active = _state.value.activeTabId
        if (tabs.isNotEmpty()) {
            viewModelScope.launch { settingsRepository.saveBrowserTabs(tabs, active) }
        }
    }

    fun navigateUp(): Boolean {
        val current = pathFlow.value
        if (FsUriScheme.isArchivePath(current)) {
            val parent = FsUriScheme.archiveParent(current) ?: return false
            openPath(parent)
            return true
        }
        if (FsUriScheme.isSafPath(current)) {
            return false
        }
        if (FsUriScheme.isStorageVolumeRoot(current)) {
            return false
        }
        val parent = current.parent ?: return false
        if (parent.raw == "/storage/emulated" || parent.raw == "/storage") {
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

    fun setPathSelected(path: FsPath, selected: Boolean) {
        _state.update { cur ->
            val next = cur.selectedPaths.toMutableSet()
            val changed = if (selected) next.add(path) else next.remove(path)
            if (changed) cur.copy(selectedPaths = next, selectedNodeForSheet = null) else cur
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
            requestTrash(items)
        }
    }

    fun trashNode(node: FileNode) {
        _state.update { it.copy(selectedNodeForSheet = null) }
        requestTrash(listOf(node.path))
    }

    // Hors corbeille (SAF/USB, Android/data) la suppression est définitive : confirmation d'abord.
    private fun requestTrash(items: List<FsPath>) {
        if (items.any(FsUriScheme::isTrashBypassPath)) {
            _state.update { it.copy(pendingPermanentDelete = items) }
        } else {
            operationsRepository.startTrash(items)
        }
    }

    fun confirmPermanentDelete() {
        val items = _state.value.pendingPermanentDelete
        _state.update { it.copy(pendingPermanentDelete = emptyList()) }
        if (items.isNotEmpty()) operationsRepository.startTrash(items)
    }

    fun cancelPermanentDelete() {
        _state.update { it.copy(pendingPermanentDelete = emptyList()) }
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

    fun extractCurrentArchiveAll() {
        val loc = FsUriScheme.parseArchivePath(pathFlow.value) ?: return
        val destDir = FsPath(loc.archiveLocalPath).parent ?: return
        operationsRepository.startUnzip(FsPath(loc.archiveLocalPath), destDir, entryPrefixes = null)
    }

    fun extractArchiveEntry(node: FileNode) {
        val loc = FsUriScheme.parseArchivePath(node.path) ?: return
        val destDir = FsPath(loc.archiveLocalPath).parent ?: return
        _state.update { it.copy(selectedNodeForSheet = null) }
        operationsRepository.startUnzip(
            archivePath = FsPath(loc.archiveLocalPath),
            destinationDir = destDir,
            entryPrefixes = listOf(loc.internalPath),
        )
    }

    fun openBatchRenameSheet() {
        if (_state.value.selectedPaths.isNotEmpty()) {
            _state.update { it.copy(showBatchRenameSheet = true) }
        }
    }

    fun dismissBatchRenameSheet() {
        _state.update { it.copy(showBatchRenameSheet = false) }
    }

    fun submitBatchRename(renames: List<Pair<FsPath, String>>) {
        viewModelScope.launch {
            when (operationsRepository.batchRename(renames)) {
                QuickOpResult.Success -> {
                    _state.update { it.copy(showBatchRenameSheet = false, selectedPaths = emptySet()) }
                }
                is QuickOpResult.Failure -> {
                    _state.update { it.copy(showBatchRenameSheet = false) }
                }
            }
        }
    }

    fun openInspectSheet(node: FileNode) {
        _state.update {
            it.copy(
                selectedNodeForSheet = null,
                inspectNode = node,
                inspectChecksums = null,
                inspectChecksumsLoading = false,
                inspectApkInfo = null,
                inspectApkLoading = false,
            )
        }
    }

    fun dismissInspectSheet() {
        _state.update {
            it.copy(
                inspectNode = null,
                inspectChecksums = null,
                inspectChecksumsLoading = false,
                inspectApkInfo = null,
                inspectApkLoading = false,
            )
        }
    }

    fun computeInspectChecksums() {
        val node = _state.value.inspectNode ?: return
        viewModelScope.launch {
            _state.update { it.copy(inspectChecksumsLoading = true) }
            val result = inspectionRepository.computeChecksums(node.path)
            _state.update { cur ->
                if (cur.inspectNode?.path == node.path) {
                    cur.copy(inspectChecksums = result, inspectChecksumsLoading = false)
                } else {
                    cur
                }
            }
        }
    }

    fun loadInspectApk() {
        val node = _state.value.inspectNode ?: return
        viewModelScope.launch {
            _state.update { it.copy(inspectApkLoading = true) }
            val result = inspectionRepository.inspectApk(node.path)
            _state.update { cur ->
                if (cur.inspectNode?.path == node.path) {
                    cur.copy(inspectApkInfo = result, inspectApkLoading = false)
                } else {
                    cur
                }
            }
        }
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
