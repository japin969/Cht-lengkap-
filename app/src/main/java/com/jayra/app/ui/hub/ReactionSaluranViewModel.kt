package com.jayra.app.ui.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.ReactionSaluranRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ReactionSaluranUiState {
    data object Idle : ReactionSaluranUiState
    data object Loading : ReactionSaluranUiState
    data class Success(val message: String) : ReactionSaluranUiState
    data class Error(val message: String) : ReactionSaluranUiState
}

class ReactionSaluranViewModel(
    private val repository: ReactionSaluranRepository = ReactionSaluranRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow<ReactionSaluranUiState>(ReactionSaluranUiState.Idle)
    val uiState: StateFlow<ReactionSaluranUiState> = _uiState.asStateFlow()

    fun submit(url: String, emojis: String) {
        if (_uiState.value is ReactionSaluranUiState.Loading) return
        val cleanUrl = url.trim()
        val cleanEmojis = emojis.trim()
        if (cleanUrl.isBlank() || cleanEmojis.isBlank()) {
            _uiState.value = ReactionSaluranUiState.Error("Link Saluran WA dan Emoji wajib diisi")
            return
        }
        viewModelScope.launch {
            _uiState.value = ReactionSaluranUiState.Loading
            repository.submit(cleanUrl, cleanEmojis)
                .onSuccess { message ->
                    _uiState.value = ReactionSaluranUiState.Success(message)
                }
                .onFailure { error ->
                    _uiState.value = ReactionSaluranUiState.Error(
                        error.message?.takeIf { it.isNotBlank() } ?: "Gagal mengirim reaction. Coba lagi."
                    )
                }
        }
    }

    /** Clears a shown Success/Error so the toast is not repeated on recomposition. */
    fun consumeResult() {
        if (_uiState.value !is ReactionSaluranUiState.Loading) {
            _uiState.value = ReactionSaluranUiState.Idle
        }
    }
}
