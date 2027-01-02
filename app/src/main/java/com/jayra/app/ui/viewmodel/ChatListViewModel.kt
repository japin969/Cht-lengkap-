package com.jayra.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.ChatRepository
import com.jayra.app.di.AppModule
import com.jayra.app.model.Chat
import com.jayra.app.model.ChatFilter
import com.jayra.app.model.ChatListUiState
import com.jayra.app.model.MessageStatus
import com.jayra.app.security.AccountSessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatListViewModel(
    private val repository: ChatRepository = AppModule.chatRepository
) : ViewModel() {

    private var loadJob: Job? = null
    private val receiptSyncKeys = mutableSetOf<String>()
    private val _rawChats = MutableStateFlow<List<Chat>>(emptyList())
    private val _isLoading = MutableStateFlow(true)
    private val _errorMessage = MutableStateFlow<String?>(null)

    /** Raw sync/load error for the banner above the chat list. */
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun clearError() {
        _errorMessage.value = null
    }

    val searchQuery = MutableStateFlow("")
    val selectedFilter = MutableStateFlow(ChatFilter.ALL)

    private fun Chat.isUnreadForList(): Boolean =
        unreadCount > 0 || (!isRead && !lastMessageIsOutgoing)

    val uiState: StateFlow<ChatListUiState> = combine(
        _rawChats,
        searchQuery,
        selectedFilter,
        _isLoading,
        _errorMessage
    ) { chats, query, filter, loading, error ->
        when {
            loading && chats.isEmpty() -> ChatListUiState.Loading
            error != null && chats.isEmpty() -> ChatListUiState.Error(error)
            chats.isEmpty() -> ChatListUiState.Empty
            else -> {
                val nonArchived = chats.filterNot { it.isArchived }
                val filteredByTab = when (filter) {
                    ChatFilter.ALL -> nonArchived
                    ChatFilter.UNREAD -> nonArchived.filter { it.isUnreadForList() }
                    ChatFilter.FAVORITES -> nonArchived.filter { it.isFavorite }
                    ChatFilter.GROUPS -> nonArchived.filter { it.isGroup }
                    ChatFilter.CHANNELS -> nonArchived.filter { it.isChannel }
                    ChatFilter.DRAFTS -> nonArchived.filter { it.hasDraft }
                }
                val trimmed = query.trim()
                val filtered = if (trimmed.isEmpty()) {
                    filteredByTab
                } else {
                    filteredByTab.filter {
                        it.name.contains(trimmed, ignoreCase = true) ||
                            it.lastMessage.contains(trimmed, ignoreCase = true) ||
                            (it.hasDraft && it.draftText.contains(trimmed, ignoreCase = true))
                    }
                }
                if (filtered.isEmpty()) {
                    ChatListUiState.Empty
                } else {
                    ChatListUiState.Success(
                        filtered.sortedWith(
                            compareByDescending<Chat> { it.isPinned }
                                .thenByDescending { it.timestampMillis }
                        )
                    )
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChatListUiState.Loading)

    /** Global unread count across all non-archived chats (independent of active tab/search). */
    val totalUnreadCount: StateFlow<Int> = _rawChats
        .map { chats -> chats.count { !it.isArchived && it.isUnreadForList() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** Sorted non-archived chats for live HorizontalPager folder tabs. */
    val allActiveChats: StateFlow<List<Chat>> = _rawChats
        .map { chats ->
            chats.filterNot { it.isArchived }
                .sortedWith(
                    compareByDescending<Chat> { it.isPinned }
                        .thenByDescending { it.timestampMillis }
                )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Badge counts per folder tab (draft tab shows draft count). */
    val unreadByFilter: StateFlow<Map<ChatFilter, Int>> = _rawChats
        .map { chats ->
            val active = chats.filterNot { it.isArchived }
            mapOf(
                ChatFilter.ALL to active.count { it.isUnreadForList() },
                ChatFilter.UNREAD to active.count { it.isUnreadForList() },
                ChatFilter.FAVORITES to active.count { it.isFavorite && it.isUnreadForList() },
                ChatFilter.GROUPS to active.count { it.isGroup && it.isUnreadForList() },
                ChatFilter.CHANNELS to active.count { it.isChannel && it.isUnreadForList() },
                ChatFilter.DRAFTS to active.count { it.hasDraft }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** Folders containing at least one unmuted unread chat (ChatListFilterTabContainerNode.swift:316). */
    val filtersWithUnmutedUnread: StateFlow<Set<ChatFilter>> = _rawChats
        .map { chats ->
            val active = chats.filterNot { it.isArchived }
            buildSet {
                if (active.any { it.isUnreadForList() && !it.isMuted }) add(ChatFilter.ALL)
                if (active.any { it.isUnreadForList() && !it.isMuted }) add(ChatFilter.UNREAD)
                if (active.any { it.isFavorite && it.isUnreadForList() && !it.isMuted }) add(ChatFilter.FAVORITES)
                if (active.any { it.isGroup && it.isUnreadForList() && !it.isMuted }) add(ChatFilter.GROUPS)
                if (active.any { it.isChannel && it.isUnreadForList() && !it.isMuted }) add(ChatFilter.CHANNELS)
                if (active.any { it.hasDraft }) add(ChatFilter.DRAFTS)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val archivedChats: StateFlow<List<Chat>> = _rawChats
        .map { chats ->
            chats.filter { it.isArchived }
                .sortedWith(
                    compareByDescending<Chat> { it.isPinned }
                        .thenByDescending { it.timestampMillis }
                )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedUnreadCount: StateFlow<Int> = _rawChats
        .map { chats -> chats.count { it.isArchived && it.isUnreadForList() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** Derived index of first unread chat in current uiState.chats list (-1 if none). */
    val firstUnreadIndex: StateFlow<Int> = uiState
        .map { state ->
            when (state) {
                is ChatListUiState.Success -> state.chats.indexOfFirst { it.isUnreadForList() }
                else -> -1
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -1)

    init {
        loadChats()
        viewModelScope.launch {
            repository.syncError.collect { message ->
                if (!message.isNullOrBlank()) _errorMessage.value = message
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun loadChats() {
        loadJob?.cancel()
        receiptSyncKeys.clear()
        _isLoading.value = true
        _errorMessage.value = null
        loadJob = viewModelScope.launch {
            try {
                AccountSessionManager.activeUserId
                    .flatMapLatest {
                        receiptSyncKeys.clear()
                        repository.getChats()
                    }
                    .collect { list ->
                        _rawChats.value = list
                        _isLoading.value = false
                        _errorMessage.value = null
                        if (receiptSyncKeys.size > 400) receiptSyncKeys.clear()
                        list.filter {
                            it.lastMessageIsOutgoing &&
                                (it.lastMessageStatus == MessageStatus.SENT ||
                                    it.lastMessageStatus == MessageStatus.DELIVERED)
                        }.forEach { chat ->
                            val key = "${chat.id}:${chat.timestampMillis}:${chat.lastMessageStatus}"
                            if (receiptSyncKeys.add(key)) {
                                viewModelScope.launch {
                                    try {
                                        repository.syncReceipts(chat.id)
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                        }
                    }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message?.takeIf { it.isNotBlank() } ?: "Gagal memuat chat"
                _isLoading.value = false
            }
        }
    }

    private fun runAction(fallbackError: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message?.takeIf { it.isNotBlank() } ?: fallbackError
            }
        }
    }

    fun onSearchQueryChange(newQuery: String) {
        searchQuery.value = newQuery
    }

    fun onFilterChange(filter: ChatFilter) {
        selectedFilter.value = filter
    }

    fun onRetry() = loadChats()

    fun onUnarchiveChat(chatId: String) = runAction("Gagal membatalkan arsip") {
        repository.unarchiveChat(chatId)
    }

    fun archiveChat(chatId: String) = runAction("Gagal mengarsipkan chat") {
        repository.archiveChat(chatId)
    }

    fun deleteChat(chatId: String) = runAction("Gagal menghapus chat") {
        repository.deleteChat(chatId)
    }

    fun togglePin(chatId: String) = runAction("Gagal mengubah status pin") {
        repository.togglePin(chatId)
    }

    fun toggleMute(chatId: String) = runAction("Gagal mengubah notifikasi chat") {
        repository.toggleMute(chatId)
    }

    fun toggleFavorite(chatId: String) = runAction("Gagal mengubah favorit") {
        repository.toggleFavorite(chatId)
    }

    fun onMarkAsRead(chatId: String) = runAction("Gagal menandai dibaca") {
        repository.markAsRead(chatId)
    }

    fun onMarkAsUnread(chatId: String) = runAction("Gagal menandai belum dibaca") {
        repository.markAsUnread(chatId)
    }

    // Backward-compatible aliases
    fun onSwipeArchive(chatId: String) = archiveChat(chatId)
    fun onSwipeDelete(chatId: String) = deleteChat(chatId)
    fun onPinToggle(chatId: String) = togglePin(chatId)
    fun onMuteToggle(chatId: String) = toggleMute(chatId)
}
