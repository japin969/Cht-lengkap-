package com.jayra.app.ui.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HubHomeUiState(
    val isLoading: Boolean = true,
    val categories: List<HubCategory> = emptyList()
)

class HubHomeViewModel : ViewModel() {
    private val repository = HubRepository()
    private val _uiState = MutableStateFlow(HubHomeUiState())
    val uiState: StateFlow<HubHomeUiState> = _uiState.asStateFlow()

    init { loadCategories() }

    fun loadCategories() {
        viewModelScope.launch {
            _uiState.value = HubHomeUiState(isLoading = true)
            val data = repository.getCategories()
            _uiState.value = HubHomeUiState(isLoading = false, categories = data)
        }
    }
}
