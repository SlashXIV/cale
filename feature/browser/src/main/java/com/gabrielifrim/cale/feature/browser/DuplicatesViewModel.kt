package com.gabrielifrim.cale.feature.browser

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.logic.DuplicateSelectionLogic
import com.gabrielifrim.cale.core.domain.model.DuplicateScanProgress
import com.gabrielifrim.cale.core.domain.model.FsPath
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

@Immutable
data class DuplicatesUiState(
    val rootPath: FsPath,
    val progress: DuplicateScanProgress = DuplicateScanProgress(),
    val selectedToTrash: Set<FsPath> = emptySet(),
) {
    val selectedBytes: Long
        get() = progress.groups
            .flatMap { it.files }
            .filter { it.path in selectedToTrash }
            .sumOf { it.sizeBytes }
}

@HiltViewModel
class DuplicatesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val inspectionRepository: FileInspectionRepository,
    private val operationsRepository: FileOperationsRepository,
) : ViewModel() {

    private val rootPath = FsPath(savedStateHandle.get<String>("path") ?: "/storage/emulated/0")
    private val _state = MutableStateFlow(DuplicatesUiState(rootPath = rootPath))
    val state: StateFlow<DuplicatesUiState> = _state.asStateFlow()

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
            _state.update { it.copy(progress = DuplicateScanProgress(), selectedToTrash = emptySet()) }
            inspectionRepository.findDuplicates(rootPath).collect { prog ->
                _state.update { it.copy(progress = prog) }
            }
        }
    }

    fun selectKeepNewest() {
        val groups = _state.value.progress.groups
        _state.update { it.copy(selectedToTrash = DuplicateSelectionLogic.selectRedundant(groups, keepNewest = true)) }
    }

    fun selectKeepOldest() {
        val groups = _state.value.progress.groups
        _state.update { it.copy(selectedToTrash = DuplicateSelectionLogic.selectRedundant(groups, keepNewest = false)) }
    }

    fun toggleFile(path: FsPath) {
        _state.update { cur ->
            val next = cur.selectedToTrash.toMutableSet()
            if (path in next) {
                next.remove(path)
            } else if (DuplicateSelectionLogic.canToggleOn(path, next, cur.progress.groups)) {
                next.add(path)
            }
            cur.copy(selectedToTrash = next)
        }
    }

    fun trashSelected() {
        val targets = _state.value.selectedToTrash.toList()
        if (targets.isEmpty()) return
        _state.update { it.copy(selectedToTrash = emptySet()) }
        operationsRepository.startTrash(targets)
    }
}
