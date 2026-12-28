package com.jayra.app.ui.poll

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.di.AppModule
import com.jayra.app.model.CreatePollUiState
import com.jayra.app.model.Poll
import com.jayra.app.model.PollOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class CreatePollViewModel(
    private val chatRepository: com.jayra.app.data.ChatRepository = AppModule.chatRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<CreatePollUiState>(CreatePollUiState.Idle)
    val uiState: StateFlow<CreatePollUiState> = _uiState.asStateFlow()

    private val _question = MutableStateFlow("")
    val question: StateFlow<String> = _question.asStateFlow()

    private val _options = MutableStateFlow(listOf("", ""))
    val options: StateFlow<List<String>> = _options.asStateFlow()

    // WhatsApp 2026 defaults: Hide voter names OFF, Allow multiple answers ON
    private val _isAnonymous = MutableStateFlow(false)
    val isAnonymous: StateFlow<Boolean> = _isAnonymous.asStateFlow()

    private val _allowMultiple = MutableStateFlow(true)
    val allowMultiple: StateFlow<Boolean> = _allowMultiple.asStateFlow()

    private val _allowOthersToAddOptions = MutableStateFlow(false)
    val allowOthersToAddOptions: StateFlow<Boolean> = _allowOthersToAddOptions.asStateFlow()

    private val _isQuiz = MutableStateFlow(false)
    val isQuiz: StateFlow<Boolean> = _isQuiz.asStateFlow()

    private val _correctOptionIndex = MutableStateFlow<Int?>(null)
    val correctOptionIndex: StateFlow<Int?> = _correctOptionIndex.asStateFlow()

    val canSendFlow: StateFlow<Boolean> = combine(
        _question,
        _options,
        _isQuiz,
        _correctOptionIndex
    ) { q, opts, quiz, correctIdx ->
        val validQuestion = q.trim().isNotEmpty()
        val validOptions = opts.count { it.trim().isNotEmpty() } >= MIN_OPTIONS
        val quizValid = !quiz || (correctIdx != null && correctIdx in opts.indices && opts[correctIdx].trim().isNotEmpty())
        validQuestion && validOptions && quizValid
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val canSend: Boolean
        get() {
            val validQuestion = _question.value.trim().isNotEmpty()
            val validOptions = _options.value.count { it.trim().isNotEmpty() } >= MIN_OPTIONS
            val idx = _correctOptionIndex.value
            val quizValid = !_isQuiz.value || (idx != null && idx in _options.value.indices && _options.value[idx].trim().isNotEmpty())
            return validQuestion && validOptions && quizValid
        }

    fun onQuestionChange(newQuestion: String) {
        _question.value = newQuestion.take(MAX_QUESTION_LENGTH)
    }

    fun onOptionChange(index: Int, newText: String) {
        val clipped = newText.take(MAX_OPTION_LENGTH)
        _options.update { list ->
            list.toMutableList().also {
                if (index in it.indices) {
                    it[index] = clipped
                }
            }
        }
    }

    fun addOption() {
        if (_options.value.size < MAX_OPTIONS) {
            _options.update { it + "" }
        }
    }

    fun removeOption(index: Int) {
        if (_options.value.size > MIN_OPTIONS) {
            _options.update { list ->
                list.toMutableList().also {
                    if (index in it.indices) {
                        it.removeAt(index)
                    }
                }
            }
            val currentCorrect = _correctOptionIndex.value
            if (currentCorrect == index) {
                _correctOptionIndex.value = null
            } else if (currentCorrect != null && currentCorrect > index) {
                _correctOptionIndex.value = currentCorrect - 1
            }
        }
    }

    fun moveOption(fromIndex: Int, toIndex: Int) {
        val list = _options.value
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        _options.update { current ->
            current.toMutableList().also {
                val item = it.removeAt(fromIndex)
                it.add(toIndex, item)
            }
        }
        val curCorrect = _correctOptionIndex.value ?: return
        _correctOptionIndex.value = when {
            curCorrect == fromIndex -> toIndex
            fromIndex < curCorrect && toIndex >= curCorrect -> curCorrect - 1
            fromIndex > curCorrect && toIndex <= curCorrect -> curCorrect + 1
            else -> curCorrect
        }
    }

    fun toggleAnonymous(enabled: Boolean) {
        _isAnonymous.value = enabled
    }

    fun toggleMultipleAnswers(enabled: Boolean) {
        if (enabled && _isQuiz.value) {
            _isQuiz.value = false
            _correctOptionIndex.value = null
        }
        _allowMultiple.value = enabled
    }

    fun toggleAllowOthersToAddOptions(enabled: Boolean) {
        _allowOthersToAddOptions.value = enabled
    }

    fun toggleQuizMode(enabled: Boolean) {
        if (enabled && _allowMultiple.value) {
            _allowMultiple.value = false
        }
        _isQuiz.value = enabled
        if (!enabled) {
            _correctOptionIndex.value = null
        }
    }

    fun selectCorrectOption(index: Int) {
        if (_isQuiz.value) {
            _correctOptionIndex.value = index
        }
    }

    fun sendPoll(chatId: String, onSuccess: () -> Unit) {
        if (!canSend) return

        viewModelScope.launch {
            _uiState.value = CreatePollUiState.Loading
            try {
                val cleanedOptions = _options.value
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .take(MAX_OPTIONS)
                    .map { PollOption(text = it, voteCount = 0) }

                val poll = Poll(
                    id = UUID.randomUUID().toString(),
                    question = _question.value.trim(),
                    options = cleanedOptions,
                    isAnonymous = _isAnonymous.value,
                    allowMultiple = _allowMultiple.value,
                    isQuiz = _isQuiz.value,
                    correctOptionIndex = _correctOptionIndex.value
                )

                val pollBadge = if (poll.isQuiz) "🏆 Kuis" else "📊 Poling"
                val optionSummary = cleanedOptions.mapIndexed { idx, opt -> "${idx + 1}. ${opt.text}" }.joinToString("\n")
                val messageText = "$pollBadge: ${poll.question}\n$optionSummary"

                chatRepository.sendMessage(
                    chatId = chatId,
                    text = messageText
                )

                _uiState.value = CreatePollUiState.Success
                onSuccess()
            } catch (e: Exception) {
                _uiState.value = CreatePollUiState.Error(e.message ?: "Gagal membuat poling")
            }
        }
    }

    companion object {
        const val MIN_OPTIONS = 2
        const val MAX_OPTIONS = 12
        const val MAX_QUESTION_LENGTH = 255
        const val MAX_OPTION_LENGTH = 100
    }
}
