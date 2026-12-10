package com.gabrielifrim.cale.feature.browser

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.TextPreviewContent
import com.gabrielifrim.cale.core.domain.repository.FileInspectionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

data class TextViewerUiState(
    val path: FsPath,
    val content: TextPreviewContent? = null,
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val wrapLines: Boolean = true,
    val prettyJson: Boolean = false,
    val searchQuery: String = "",
) {
    val displayedText: String
        get() {
            val raw = content?.text ?: return ""
            if (!prettyJson || !content.isJson) return raw
            val trimmed = raw.trim()
            return runCatching {
                when {
                    trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
                    trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
                    else -> raw
                }
            }.getOrDefault(raw)
        }

    val lines: List<String> get() = displayedText.split('\n')

    val matchLineIndices: List<Int>
        get() {
            val q = searchQuery.trim()
            if (q.isEmpty()) return emptyList()
            return lines.mapIndexedNotNull { idx, line ->
                if (line.contains(q, ignoreCase = true)) idx else null
            }
        }
}

@HiltViewModel
class TextViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val inspectionRepository: FileInspectionRepository,
) : ViewModel() {

    private val filePath = FsPath(savedStateHandle.get<String>("path").orEmpty())
    private val _state = MutableStateFlow(TextViewerUiState(path = filePath))
    val state: StateFlow<TextViewerUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, loadFailed = false) }
            val result = inspectionRepository.readTextPreview(filePath)
            _state.update {
                it.copy(
                    content = result,
                    isLoading = false,
                    loadFailed = result == null,
                )
            }
        }
    }

    fun toggleWrap() = _state.update { it.copy(wrapLines = !it.wrapLines) }
    fun togglePrettyJson() = _state.update { it.copy(prettyJson = !it.prettyJson) }
    fun updateSearch(query: String) = _state.update { it.copy(searchQuery = query) }
}
