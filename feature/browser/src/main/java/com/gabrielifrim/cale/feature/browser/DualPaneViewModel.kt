package com.gabrielifrim.cale.feature.browser

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.logic.FolderDiffEngine
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.logic.NaturalFileComparator
import com.gabrielifrim.cale.core.domain.model.ConflictDecision
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FolderDiffSummary
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.OperationProgress
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PaneSide { LEFT, RIGHT }

@Immutable
data class PaneState(
    val path: FsPath,
    val nodes: List<FileNode> = emptyList(),
    val selectedPath: FsPath? = null,
    val isLoading: Boolean = false,
)

@Immutable
data class DualPaneUiState(
    val left: PaneState = PaneState(FsPath("/storage/emulated/0")),
    val right: PaneState = PaneState(FsPath("/storage/emulated/0/Download")),
    val activeSide: PaneSide = PaneSide.LEFT,
    val diffMode: Boolean = false,
    val onlyDifferences: Boolean = true,
    val diffSummary: FolderDiffSummary? = null,
    val activeOperation: OperationProgress? = null,
)

@HiltViewModel
class DualPaneViewModel @Inject constructor(
    private val fsRepository: FileSystemRepository,
    private val operationsRepository: FileOperationsRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DualPaneUiState())
    val state: StateFlow<DualPaneUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            operationsRepository.activeOperation.collect { op ->
                _state.update { it.copy(activeOperation = op) }
            }
        }
        viewModelScope.launch {
            operationsRepository.operationCompletedTick.collect { tick ->
                if (tick > 0L) refreshBoth()
            }
        }
        refreshBoth()
    }

    fun resolveConflict(decision: ConflictDecision) = operationsRepository.resolveConflict(decision)
    fun cancelOperation() = operationsRepository.cancelActiveOperation()

    fun refreshBoth() {
        loadPane(PaneSide.LEFT, _state.value.left.path)
        loadPane(PaneSide.RIGHT, _state.value.right.path)
    }

    fun openPath(side: PaneSide, path: FsPath) {
        _state.update { it.copy(activeSide = side) }
        loadPane(side, path)
    }

    fun navigateUp(side: PaneSide) {
        val current = if (side == PaneSide.LEFT) _state.value.left.path else _state.value.right.path
        if (FsUriScheme.isStorageVolumeRoot(current)) return
        val parent = current.parent ?: return
        if (parent.raw == "/storage/emulated" || parent.raw == "/storage") return
        openPath(side, parent)
    }

    fun selectItem(side: PaneSide, path: FsPath) {
        _state.update { cur ->
            when (side) {
                PaneSide.LEFT -> cur.copy(
                    activeSide = PaneSide.LEFT,
                    left = cur.left.copy(selectedPath = if (cur.left.selectedPath == path) null else path),
                )
                PaneSide.RIGHT -> cur.copy(
                    activeSide = PaneSide.RIGHT,
                    right = cur.right.copy(selectedPath = if (cur.right.selectedPath == path) null else path),
                )
            }
        }
    }

    fun copySelectedToOtherPane() {
        val cur = _state.value
        val (src, dstDir) = if (cur.activeSide == PaneSide.LEFT) {
            cur.left.selectedPath to cur.right.path
        } else {
            cur.right.selectedPath to cur.left.path
        }
        if (src != null) {
            operationsRepository.startCopy(listOf(src), dstDir)
        }
    }

    fun moveSelectedToOtherPane() {
        val cur = _state.value
        val (src, dstDir) = if (cur.activeSide == PaneSide.LEFT) {
            cur.left.selectedPath to cur.right.path
        } else {
            cur.right.selectedPath to cur.left.path
        }
        if (src != null) {
            operationsRepository.startMove(listOf(src), dstDir)
        }
    }

    fun syncEntry(sourcePath: FsPath, targetSide: PaneSide) {
        val dst = if (targetSide == PaneSide.LEFT) _state.value.left.path else _state.value.right.path
        operationsRepository.startCopy(listOf(sourcePath), dst)
    }

    fun toggleDiffMode() {
        _state.update { cur ->
            val next = !cur.diffMode
            cur.copy(
                diffMode = next,
                diffSummary = if (next) FolderDiffEngine.compare(cur.left.nodes, cur.right.nodes) else cur.diffSummary,
            )
        }
    }

    fun toggleOnlyDifferences() {
        _state.update { it.copy(onlyDifferences = !it.onlyDifferences) }
    }

    private fun loadPane(side: PaneSide, path: FsPath) {
        viewModelScope.launch {
            _state.update { cur ->
                if (side == PaneSide.LEFT) cur.copy(left = cur.left.copy(path = path, isLoading = true, selectedPath = null))
                else cur.copy(right = cur.right.copy(path = path, isLoading = true, selectedPath = null))
            }
            val showHidden = settingsRepository.settings.first().showHiddenFiles
            val res = fsRepository.listDirectory(path, showHidden)
            val sorted = when (res) {
                is DirectoryListingResult.Success -> res.nodes.sortedWith(NaturalFileComparator.comparator(SortSpec()))
                is DirectoryListingResult.Failure -> emptyList()
            }
            _state.update { cur ->
                val updated = if (side == PaneSide.LEFT) {
                    cur.copy(left = cur.left.copy(path = path, nodes = sorted, isLoading = false))
                } else {
                    cur.copy(right = cur.right.copy(path = path, nodes = sorted, isLoading = false))
                }
                if (updated.diffMode) {
                    updated.copy(diffSummary = FolderDiffEngine.compare(updated.left.nodes, updated.right.nodes))
                } else {
                    updated
                }
            }
        }
    }
}
