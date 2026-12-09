package com.jayra.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.CallRepository
import com.jayra.app.data.ContactRepository
import com.jayra.app.di.AppModule
import com.jayra.app.model.CallType
import com.jayra.app.model.ContactsUiState
import com.jayra.app.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class ContactsViewModel(
    private val contactRepository: ContactRepository = AppModule.contactRepository,
    private val callRepository: CallRepository = AppModule.callRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ContactsUiState> = combine(
        contactRepository.getContacts(),
        _searchQuery,
        _errorMessage
    ) { allContacts, query, error ->
        if (error != null) {
            ContactsUiState.Error(error)
        } else {
            val filteredContacts = if (query.isBlank()) {
                allContacts.sortedBy { it.name.lowercase() }
            } else {
                allContacts.filter {
                    it.name.contains(query, ignoreCase = true) ||
                    it.username.contains(query, ignoreCase = true) ||
                    it.phoneNumber.contains(query, ignoreCase = true)
                }.sortedBy { it.name.lowercase() }
            }

            if (filteredContacts.isEmpty() && allContacts.isEmpty()) {
                ContactsUiState.Empty
            } else {
                val online = filteredContacts.filter { it.isOnline }
                ContactsUiState.Success(
                    contacts = filteredContacts,
                    onlineUsers = online
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ContactsUiState.Loading)

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun toggleSearch(active: Boolean) {
        _isSearching.value = active
        if (!active) {
            _searchQuery.value = ""
        }
    }

    val myJayraId: String
        get() = com.jayra.app.data.UserRepository.deriveJayraId(contactRepository.currentUserId)

    fun addContactById(
        jayraId: String,
        context: Context,
        onResult: (Boolean, String?) -> Unit = { _, _ -> }
    ) {
        val cleanId = jayraId.trim()
        if (cleanId.length != 8 || !cleanId.all { it.isDigit() }) {
            onResult(false, "Masukkan 8 digit angka Jayra ID yang valid.")
            return
        }
        viewModelScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                contactRepository.addContactById(cleanId, context)
            }
            res.fold(
                onSuccess = { onResult(true, null) },
                onFailure = { err -> onResult(false, err.message ?: "ID tidak ditemukan.") }
            )
        }
    }

    fun openPrivateChat(user: User, onChatReady: (String) -> Unit) {
        viewModelScope.launch {
            val me = com.jayra.app.di.AppModule.userRepository.currentUserId
            val chatId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.jayra.app.di.AppModule.chatRepository.getOrCreatePrivateChat(user)
            }
            onChatReady(chatId)
        }
    }

    fun addContact(name: String, phone: String, username: String, context: Context) {
        addContactById(phone.ifBlank { username }.ifBlank { name }, context)
    }

    fun deleteContact(userId: String, context: Context) {
        viewModelScope.launch {
            contactRepository.deleteContact(userId, context)
        }
    }

    fun toggleMuteContact(userId: String) {
        viewModelScope.launch {
            contactRepository.toggleMuteContact(userId)
        }
    }

    fun blockContact(userId: String, context: Context) {
        viewModelScope.launch {
            contactRepository.blockContact(userId, context)
        }
    }

    fun startVoiceCall(context: Context, user: User) {
        callRepository.startCall(context, user.id, user.name, CallType.VOICE)
    }

    fun startVideoCall(context: Context, user: User) {
        callRepository.startCall(context, user.id, user.name, CallType.VIDEO)
    }
}
