package com.gabrielifrim.cale.feature.browser

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.model.DiskAnalysisProgress
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.StorageTreeNode
import com.gabrielifrim.cale.core.domain.repository.FileInspectionRepository
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StorageAnalyzerUiState(
    val rootPath: FsPath,
    val progress: DiskAnalysisProgress = DiskAnalysisProgress(),
    val drillStack: List<StorageTreeNode> = emptyList(),
) {
    val currentNode: StorageTreeNode? get() = drillStack.lastOrNull() ?: progress.root
    val canDrillUp: Boolean get() = drillStack.size > 1
}

@HiltViewModel
class StorageAnalyzerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val inspectionRepository: FileInspectionRepository,
    private val operationsRepository: FileOperationsRepository,
) : ViewModel() {

    private val rootPath = FsPath(savedStateHandle.get<String>("path") ?: "/storage/emulated/0")
    private val _state = MutableStateFlow(StorageAnalyzerUiState(rootPath = rootPath))
    val state: StateFlow<StorageAnalyzerUiState> = _state.asStateFlow()

    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            operationsRepository.operationCompletedTick.collect { tick ->
                if (tick > 0L) rescan()
            }
        }
        rescan()
    }

    fun rescan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _state.update { it.copy(progress = DiskAnalysisProgress(), drillStack = emptyList()) }
            inspectionRepository.analyzeDirectory(rootPath).collect { prog ->
                _state.update { cur ->
                    val stack = if (prog.isComplete && prog.root != null) listOf(prog.root!!) else cur.drillStack
                    cur.copy(progress = prog, drillStack = stack)
                }
            }
        }
    }

    fun drillInto(node: StorageTreeNode) {
        if (!node.isDirectory) return
        _state.update { it.copy(drillStack = it.drillStack + node) }
    }

    fun drillUp(): Boolean {
        if (_state.value.drillStack.size <= 1) return false
        _state.update { it.copy(drillStack = it.drillStack.dropLast(1)) }
        return true
    }

    fun trashNode(node: StorageTreeNode) {
        operationsRepository.startTrash(listOf(node.path))
    }
}
