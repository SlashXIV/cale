package com.gabrielifrim.cale.feature.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabrielifrim.cale.core.domain.model.TrashItem
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import com.gabrielifrim.cale.core.domain.repository.TrashRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val trashRepository: TrashRepository,
    private val operationsRepository: FileOperationsRepository,
) : ViewModel() {

    val items: StateFlow<List<TrashItem>> = trashRepository.items

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { trashRepository.refresh() }
    }

    fun restore(item: TrashItem) {
        operationsRepository.startRestore(listOf(item.id))
    }

    fun deletePermanent(item: TrashItem) {
        operationsRepository.startDeletePermanent(listOf(item.id))
    }

    fun emptyTrash() {
        val ids = items.value.map { it.id }
        if (ids.isNotEmpty()) {
            operationsRepository.startDeletePermanent(ids)
        }
    }
}
