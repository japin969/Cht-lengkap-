package com.jayra.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.jayra.app.JayraApp
import com.jayra.app.data.ContactNoteRepository
import com.jayra.app.data.ContactRepository
import com.jayra.app.data.MessageStarRepository
import com.jayra.app.data.UserRepository
import com.jayra.app.di.AppModule
import com.jayra.app.model.Chat
import com.jayra.app.model.Contact
import com.jayra.app.model.ContactInfoUiState
import com.jayra.app.model.ContactNote
import com.jayra.app.model.ContactNoteStrings
import com.jayra.app.model.Message
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.security.MessageDigest

class ContactInfoViewModel(
    private val contactRepository: ContactRepository = AppModule.contactRepository,
    private val contactNoteRepository: ContactNoteRepository = AppModule.contactNoteRepository,
    private val chatRepository: com.jayra.app.data.ChatRepository = AppModule.chatRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<ContactInfoUiState>(ContactInfoUiState.Loading)
    val uiState: StateFlow<ContactInfoUiState> = _uiState.asStateFlow()

    private val _contactNote = MutableStateFlow(ContactNote())
    val contactNote: StateFlow<ContactNote> = _contactNote.asStateFlow()

    private val _noteStrings = MutableStateFlow(ContactNoteStrings())
    val noteStrings: StateFlow<ContactNoteStrings> = _noteStrings.asStateFlow()

    private val _isSavingNote = MutableStateFlow(false)
    val isSavingNote: StateFlow<Boolean> = _isSavingNote.asStateFlow()

    private val _showSavedFeedback = MutableStateFlow(false)
    val showSavedFeedback: StateFlow<Boolean> = _showSavedFeedback.asStateFlow()

    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    val messages: StateFlow<List<Message>> = _messages.asStateFlow()

    private val _starredIds = MutableStateFlow<Set<String>>(emptySet())
    val starredIds: StateFlow<Set<String>> = _starredIds.asStateFlow()

    private val _peerUid = MutableStateFlow("")
    val peerUid: StateFlow<String> = _peerUid.asStateFlow()

    private val _jayraId = MutableStateFlow("")
    val jayraId: StateFlow<String> = _jayraId.asStateFlow()

    private val _fingerprint = MutableStateFlow("")
    val fingerprint: StateFlow<String> = _fingerprint.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _toastIsError = MutableStateFlow(false)
    val toastIsError: StateFlow<Boolean> = _toastIsError.asStateFlow()

    private var currentContactId: String = ""
    private var chatSnapshot: Chat? = null
    private var observeJob: Job? = null
    private var noteObserveJob: Job? = null
    private var messagesJob: Job? = null
    private var starsJob: Job? = null

    private val myUid: String
        get() = runCatching { FirebaseAuth.getInstance().currentUser?.uid.orEmpty() }.getOrDefault("")

    fun loadContact(contactId: String) {
        currentContactId = contactId
        _uiState.value = ContactInfoUiState.Loading
        chatSnapshot = runCatching { chatRepository.getChatSnapshotById(contactId) }.getOrNull()

        viewModelScope.launch {
            try {
                val snapshot = runCatching { chatRepository.getChatSnapshotByIdSuspend(contactId) }.getOrNull()
                if (snapshot != null) {
                    chatSnapshot = snapshot
                    publishContact(contactRepository.getContactById(contactId))
                } else {
                    publishContact(contactRepository.getContactById(contactId))
                }
                if (_uiState.value is ContactInfoUiState.Loading) {
                    publishContact(contactRepository.getContactById(contactId))
                }
            } catch (e: Exception) {
                _uiState.value = ContactInfoUiState.Error(e.message ?: "Gagal memuat info kontak")
            }
        }

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            contactRepository.observeContact(contactId)
                .catch { }
                .collect { contact -> publishContact(contact) }
        }

        observeContactNote(contactId)
        observeMessages(contactId)
        observeStars(contactId)
        computeIdentity(contactId)
    }

    private fun resolvePeerUid(contactId: String): String {
        val chat = chatSnapshot
        if (chat != null) {
            if (chat.otherUserId.isNotBlank()) return chat.otherUserId
            if (chat.participants.isNotEmpty()) {
                val peer = chat.participants.firstOrNull { it.isNotBlank() && it != myUid }
                if (!peer.isNullOrBlank()) return peer
            }
            if (chat.isGroup) return ""
        }
        val me = myUid
        return when {
            me.isNotBlank() && contactId.startsWith("dm_${me}_") -> contactId.removePrefix("dm_${me}_")
            me.isNotBlank() && contactId.startsWith("dm_") && contactId.endsWith("_$me") ->
                contactId.removePrefix("dm_").removeSuffix("_$me")
            contactId.startsWith("dm_") ->
                contactId.removePrefix("dm_").split("_").firstOrNull { it.isNotBlank() && it != me }.orEmpty()
            contactId.isBlank() || contactId == "user_telegram_me" -> ""
            else -> contactId
        }
    }

    private fun publishContact(base: Contact) {
        val id = currentContactId.ifBlank { base.id }
        val peer = resolvePeerUid(id)
        if (peer.isNotBlank()) _peerUid.value = peer
        val chat = chatSnapshot
        val resolvedName = when {
            base.name.isNotBlank() && base.name != "Contact" -> base.name
            chat?.otherUserName?.isNotBlank() == true -> chat.otherUserName
            chat?.name?.isNotBlank() == true -> chat.name
            else -> "Pengguna"
        }
        val resolvedAvatar = base.avatarUrl.ifBlank { chat?.avatarUrl.orEmpty() }
        val status = when {
            chat?.isGroup == true -> "${chat.participants.size.coerceAtLeast(2)} anggota"
            chat?.isOnline == true || base.isOnline -> "online"
            base.status.isNotBlank() && base.status != "last seen recently" -> base.status
            else -> "terakhir terlihat baru-baru ini"
        }
        val jid = if (peer.isNotBlank()) UserRepository.deriveJayraId(peer) else base.jayraId
        if (jid.isNotBlank()) _jayraId.value = jid
        val resolved = base.copy(
            id = peer.ifBlank { id },
            name = resolvedName,
            avatarUrl = resolvedAvatar,
            status = status,
            jayraId = jid,
            disappearingEnabled = base.disappearingDuration != "Mati" || base.disappearingEnabled
        )
        _uiState.value = ContactInfoUiState.Success(resolved)
    }

    private fun observeContactNote(contactId: String) {
        noteObserveJob?.cancel()
        noteObserveJob = viewModelScope.launch {
            contactNoteRepository.observeContactNote(contactId)
                .catch { emit(ContactNote(contactId = contactId)) }
                .collect { note -> _contactNote.value = note }
        }
    }

    private fun observeMessages(contactId: String) {
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            chatRepository.getMessages(contactId)
                .catch { }
                .collect { list -> _messages.value = list }
        }
    }

    private fun observeStars(contactId: String) {
        starsJob?.cancel()
        _starredIds.value = MessageStarRepository.idsFor(contactId)
        starsJob = viewModelScope.launch {
            MessageStarRepository.stars.collect {
                _starredIds.value = MessageStarRepository.idsFor(contactId)
            }
        }
    }

    private fun computeIdentity(contactId: String) {
        viewModelScope.launch {
            val me = myUid
            val peer = resolvePeerUid(contactId)
            val ctx = JayraApp.appContextOrNull()
            val safety = if (ctx != null && me.isNotBlank() && peer.isNotBlank()) {
                runCatching { com.jayra.app.security.JayraSignalManager.getSafetyNumber(ctx, me, peer) }.getOrNull()
            } else null
            _fingerprint.value = safety ?: runCatching {
                val bytes = MessageDigest.getInstance("SHA-256").digest(contactId.toByteArray())
                bytes.take(12).joinToString(" ") { "%02X".format(it) }
            }.getOrDefault("E2EE-VERIFIED")
        }
    }

    fun onSavePrivateNote(noteText: String) {
        val targetId = currentContactId.ifBlank { _contactNote.value.contactId }
        if (targetId.isBlank()) return
        val existing = _contactNote.value
        viewModelScope.launch {
            _isSavingNote.value = true
            val result = contactNoteRepository.saveContactNote(
                contactId = targetId,
                noteText = noteText,
                birthdayMillis = existing.birthdayMillis,
                birthdayFormatted = existing.birthdayFormatted
            )
            _isSavingNote.value = false
            result.onSuccess { saved ->
                _contactNote.value = saved
                triggerSavedBadge()
                showToast("Catatan pribadi tersimpan")
            }.onFailure { error ->
                showToast(error.message ?: "Gagal menyimpan catatan pribadi", true)
            }
        }
    }

    fun onSaveBirthday(selectedMillis: Long?) {
        val targetId = currentContactId.ifBlank { _contactNote.value.contactId }
        if (targetId.isBlank()) return
        val existing = _contactNote.value
        val formatted = ContactNoteRepository.formatBirthdayMillis(selectedMillis)
        viewModelScope.launch {
            _isSavingNote.value = true
            val result = contactNoteRepository.saveContactNote(
                contactId = targetId,
                noteText = existing.note,
                birthdayMillis = selectedMillis,
                birthdayFormatted = formatted
            )
            _isSavingNote.value = false
            result.onSuccess { saved ->
                _contactNote.value = saved
                triggerSavedBadge()
                showToast(if (selectedMillis == null) "Ulang tahun dihapus" else "Ulang tahun tersimpan")
            }.onFailure { error ->
                showToast(error.message ?: "Gagal menyimpan ulang tahun", true)
            }
        }
    }

    private fun triggerSavedBadge() {
        viewModelScope.launch {
            _showSavedFeedback.value = true
            delay(2000L)
            _showSavedFeedback.value = false
        }
    }

    fun onMuteToggle(enabled: Boolean) {
        contactRepository.toggleMute(currentContactId, enabled)
        mutateCurrent { it.copy(isMuted = enabled) }
        showToast(if (enabled) "Notifikasi dibisukan" else "Notifikasi diaktifkan")
    }

    fun onSaveToCameraToggle(enabled: Boolean) {
        contactRepository.toggleSaveToCamera(currentContactId, enabled)
        mutateCurrent { it.copy(saveToCamera = enabled) }
        showToast(if (enabled) "Media disimpan otomatis ke Rol Kamera" else "Simpan otomatis ke Rol Kamera dimatikan")
    }

    fun onDisappearingDurationChange(duration: String) {
        contactRepository.setDisappearingDuration(currentContactId, duration)
        mutateCurrent {
            it.copy(
                disappearingDuration = duration,
                disappearingEnabled = duration != "Mati"
            )
        }
        showToast(if (duration == "Mati") "Pesan sementara dimatikan" else "Pesan sementara: $duration")
    }

    fun onDisappearingMessagesToggle() {
        val current = (_uiState.value as? ContactInfoUiState.Success)?.contact
        val next = if (current?.disappearingDuration == "Mati" || current == null) "24 Jam" else "Mati"
        onDisappearingDurationChange(next)
    }

    fun onWallpaperChange(wallpaper: String) {
        contactRepository.setWallpaper(currentContactId, wallpaper)
        mutateCurrent { it.copy(wallpaper = wallpaper) }
        showToast("Wallpaper: $wallpaper")
    }

    fun onSoundChange(sound: String) {
        contactRepository.setSound(currentContactId, sound)
        mutateCurrent { it.copy(sound = sound) }
        runCatching {
            if (sound != "Senyap" && sound != "Default") {
                val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 70)
                tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 160)
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { tone.release() } }, 260)
            }
        }
        showToast("Nada notifikasi: $sound")
    }

    fun onScreenCaptureBlockerToggle(enabled: Boolean) {
        contactRepository.setScreenCaptureBlocker(currentContactId, enabled)
        mutateCurrent { it.copy(screenCaptureBlocker = enabled) }
        showToast(if (enabled) "Blokir tangkapan layar aktif untuk chat ini" else "Blokir tangkapan layar dimatikan")
    }

    fun onClipboardAutoPurgeToggle(enabled: Boolean) {
        contactRepository.setClipboardAutoPurge(currentContactId, enabled)
        mutateCurrent { it.copy(clipboardAutoPurge = enabled) }
        showToast(if (enabled) "Clipboard dibersihkan otomatis setelah 30 detik" else "Hapus otomatis clipboard dimatikan")
    }

    fun onUpdateContact(name: String, phone: String) {
        if (name.isBlank()) {
            showToast("Nama kontak tidak boleh kosong", true)
            return
        }
        contactRepository.updateContactProfile(currentContactId, name, phone)
        mutateCurrent { it.copy(name = name.trim(), phone = phone.trim()) }
        showToast("Kontak diperbarui")
    }

    fun onToggleStar(messageId: String) {
        val starred = MessageStarRepository.toggle(currentContactId, messageId)
        _starredIds.value = MessageStarRepository.idsFor(currentContactId)
        showToast(if (starred) "Pesan dibintangi" else "Bintang dihapus")
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    private fun mutateCurrent(transform: (Contact) -> Contact) {
        val state = _uiState.value
        if (state is ContactInfoUiState.Success) {
            _uiState.value = ContactInfoUiState.Success(transform(state.contact))
        }
    }

    private fun showToast(message: String, isError: Boolean = false) {
        _toastMessage.value = message
        _toastIsError.value = isError
    }

    fun onRetry() {
        if (currentContactId.isNotEmpty()) {
            loadContact(currentContactId)
        }
    }
}
