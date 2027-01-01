package com.jayra.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.jayra.app.JayraApp
import com.jayra.app.data.ChatRepository
import com.jayra.app.data.ContactRepository
import com.jayra.app.data.MessageStarRepository
import com.jayra.app.data.PublicProfile
import com.jayra.app.data.UserRepository
import com.jayra.app.di.AppModule
import com.jayra.app.model.Chat
import com.jayra.app.model.ChatPolicy
import com.jayra.app.model.Contact
import com.jayra.app.model.ContactInfoUiState
import com.jayra.app.model.Message
import com.jayra.app.security.JayraSignalManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class ContactInfoViewModel(
    private val contactRepository: ContactRepository = AppModule.contactRepository,
    private val userRepository: UserRepository = AppModule.userRepository,
    private val chatRepository: ChatRepository = AppModule.chatRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<ContactInfoUiState>(ContactInfoUiState.Loading)
    val uiState: StateFlow<ContactInfoUiState> = _uiState.asStateFlow()

    private val _showSavedFeedback = MutableStateFlow(false)
    val showSavedFeedback: StateFlow<Boolean> = _showSavedFeedback.asStateFlow()

    private val _isSavingBio = MutableStateFlow(false)
    val isSavingBio: StateFlow<Boolean> = _isSavingBio.asStateFlow()

    private val _isSavingBirthday = MutableStateFlow(false)
    val isSavingBirthday: StateFlow<Boolean> = _isSavingBirthday.asStateFlow()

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
    private var baseContact: Contact = Contact()
    private var remoteProfile: PublicProfile? = null
    private var policy: ChatPolicy = ChatPolicy()
    private var observeJob: Job? = null
    private var chatJob: Job? = null
    private var profileJob: Job? = null
    private var policyJob: Job? = null
    private var messagesJob: Job? = null
    private var starsJob: Job? = null

    private val myUid: String
        get() = runCatching { FirebaseAuth.getInstance().currentUser?.uid.orEmpty() }.getOrDefault("")

    private val isSelfMode: Boolean
        get() {
            val me = myUid
            val peer = _peerUid.value
            return (me.isNotBlank() && (peer == me || currentContactId == me)) ||
                currentContactId == "user_telegram_me"
        }

    fun loadContact(contactId: String) {
        currentContactId = contactId
        _uiState.value = ContactInfoUiState.Loading
        remoteProfile = null
        policy = ChatPolicy()
        chatSnapshot = runCatching { chatRepository.getChatSnapshotById(contactId) }.getOrNull()

        viewModelScope.launch {
            try {
                val snapshot = runCatching { chatRepository.getChatSnapshotByIdSuspend(contactId) }.getOrNull()
                if (snapshot != null) {
                    chatSnapshot = snapshot
                }
                val peer = resolvePeerUid(contactId)
                if (peer.isNotBlank() && peer != _peerUid.value) {
                    _peerUid.value = peer
                    observeProfile(contactId)
                    computeIdentity(contactId)
                }
                baseContact = contactRepository.getContactById(contactId)
                publishContact()
            } catch (e: Exception) {
                _uiState.value = ContactInfoUiState.Error(e.message ?: "Gagal memuat info kontak")
            }
        }

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            contactRepository.observeContact(contactId)
                .catch { }
                .collect { contact ->
                    baseContact = contact
                    publishContact()
                }
        }

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            chatRepository.observeChat(contactId)
                .catch { }
                .collect { chat ->
                    if (chat != null) {
                        chatSnapshot = chat
                        publishContact()
                    }
                }
        }

        observeProfile(contactId)
        observePolicy(contactId)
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
            contactId == "user_telegram_me" -> me
            contactId == me -> me
            me.isNotBlank() && contactId.startsWith("dm_${me}_") -> contactId.removePrefix("dm_${me}_")
            me.isNotBlank() && contactId.startsWith("dm_") && contactId.endsWith("_$me") ->
                contactId.removePrefix("dm_").removeSuffix("_$me")
            contactId.startsWith("dm_") ->
                contactId.removePrefix("dm_").split("_").firstOrNull { it.isNotBlank() && it != me }.orEmpty()
            contactId.isBlank() -> ""
            else -> contactId
        }
    }

    private fun observeProfile(contactId: String) {
        profileJob?.cancel()
        val peer = resolvePeerUid(contactId)
        if (peer.isNotBlank() && peer != myUid) {
            profileJob = viewModelScope.launch {
                userRepository.observePublicProfile(peer)
                    .catch { }
                    .collect { profile ->
                        remoteProfile = profile
                        publishContact()
                    }
            }
        } else if (isSelfMode) {
            profileJob = viewModelScope.launch {
                userRepository.getUserProfile()
                    .catch { }
                    .collect { user ->
                        remoteProfile = PublicProfile(
                            uid = user.id.ifBlank { myUid },
                            displayName = user.name,
                            username = user.username,
                            bio = user.bio,
                            birthdayMillis = user.birthdayMillis,
                            birthdayPrivacy = user.birthdayPrivacy,
                            avatarUrl = user.avatarUrl,
                            jayraId = user.telegramId
                        )
                        publishContact()
                    }
            }
        }
    }

    private fun observePolicy(contactId: String) {
        policyJob?.cancel()
        policyJob = viewModelScope.launch {
            chatRepository.observeChatPolicy(contactId)
                .catch { }
                .collect { shared ->
                    policy = shared
                    publishContact()
                }
        }
    }

    private fun publishContact() {
        val id = currentContactId.ifBlank { baseContact.id }
        val peer = _peerUid.value.ifBlank { resolvePeerUid(id) }
        if (peer.isNotBlank()) _peerUid.value = peer
        val self = isSelfMode || (myUid.isNotBlank() && peer == myUid)
        val chat = chatSnapshot
        val profile = remoteProfile
        val aliasName = if (baseContact.hasLocalAlias) baseContact.name else ""
        val resolvedName = when {
            aliasName.isNotBlank() && !self -> aliasName
            profile?.displayName?.isNotBlank() == true -> profile!!.displayName
            baseContact.name.isNotBlank() && baseContact.name != "Contact" -> baseContact.name
            chat?.otherUserName?.isNotBlank() == true -> chat.otherUserName
            chat?.name?.isNotBlank() == true -> chat.name
            else -> "Pengguna"
        }
        val resolvedAvatar = profile?.avatarUrl?.takeIf { it.isNotBlank() }
            ?: baseContact.avatarUrl.ifBlank { chat?.avatarUrl.orEmpty() }
        val status = when {
            self -> "Akun Anda"
            chat?.isGroup == true -> "${chat.participants.size.coerceAtLeast(2)} anggota"
            chat?.isOnline == true || baseContact.isOnline -> "online"
            baseContact.status.isNotBlank() && baseContact.status != "last seen recently" -> baseContact.status
            else -> "terakhir terlihat baru-baru ini"
        }
        val username = profile?.username?.takeIf { it.isNotBlank() } ?: baseContact.username
        val jid = profile?.jayraId?.takeIf { it.isNotBlank() }
            ?: baseContact.jayraId.ifBlank {
                if (peer.isNotBlank()) UserRepository.deriveJayraId(peer) else ""
            }
        if (jid.isNotBlank()) _jayraId.value = jid
        val duration = if (policy.disappearingDuration.isNotBlank() && policy.disappearingDuration != "Mati") {
            policy.disappearingDuration
        } else {
            baseContact.disappearingDuration
        }
        val birthdayVisibleMillis = when {
            self -> profile?.birthdayMillis ?: 0L
            profile == null -> 0L
            profile.birthdayPrivacy == "Hanya Saya" -> 0L
            else -> profile.birthdayMillis
        }
        val resolved = baseContact.copy(
            id = peer.ifBlank { id },
            name = resolvedName,
            username = username,
            bio = profile?.bio.orEmpty(),
            avatarUrl = resolvedAvatar,
            status = status,
            jayraId = jid,
            birthdayMillis = birthdayVisibleMillis,
            birthdayPrivacy = profile?.birthdayPrivacy ?: baseContact.birthdayPrivacy,
            isSelf = self,
            isMuted = baseContact.isMuted,
            wallpaper = baseContact.wallpaper,
            wallpaperFit = baseContact.wallpaperFit,
            sound = baseContact.sound,
            saveToCamera = baseContact.saveToCamera,
            disappearingDuration = duration,
            disappearingEnabled = duration != "Mati",
            screenCaptureBlocker = policy.screenCaptureBlocker,
            verified = myUid.isNotBlank() && policy.verifiedBy[myUid] == true,
            verifiedByPeer = peer.isNotBlank() && policy.verifiedBy[peer] == true
        )
        _uiState.value = ContactInfoUiState.Success(resolved)
    }

    private fun observeMessages(contactId: String) {
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            chatRepository.getMessages(contactId)
                .catch { }
                .collect { list ->
                    val now = System.currentTimeMillis()
                    _messages.value = list.filter { msg ->
                        val secs = msg.disappearingSeconds
                        secs == null || secs <= 0L || msg.timestampMillis + secs * 1000L > now
                    }
                }
        }
    }

    private fun observeStars(contactId: String) {
        starsJob?.cancel()
        MessageStarRepository.start()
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
            val peer = _peerUid.value.ifBlank { resolvePeerUid(contactId) }
            val ctx = JayraApp.appContextOrNull()
            if (ctx == null || me.isBlank() || peer.isBlank() || peer == me) {
                _fingerprint.value = ""
                return@launch
            }
            val firestore = runCatching { AppModule.firestore }.getOrNull()
            val safety = runCatching {
                JayraSignalManager.fetchSafetyNumber(ctx, me, peer, firestore)
            }.getOrNull()
            _fingerprint.value = safety.orEmpty()
        }
    }

    fun onSaveBio(text: String): Boolean {
        if (!isSelfMode) {
            showToast("Bio hanya dapat diubah oleh pemilik akun", true)
            return false
        }
        if (text.trim().length > 300) {
            showToast("Bio maksimal 300 karakter", true)
            return false
        }
        if (_isSavingBio.value) return false
        _isSavingBio.value = true
        viewModelScope.launch {
            val ok = runCatching { userRepository.updateBio(text) }.getOrDefault(false)
            _isSavingBio.value = false
            if (ok) {
                remoteProfile = (remoteProfile ?: PublicProfile(uid = myUid)).copy(bio = text.trim())
                publishContact()
                triggerSavedBadge()
                showToast("Bio tersimpan")
            } else {
                showToast("Gagal menyimpan bio", true)
            }
        }
        return true
    }

    fun onSaveBirthday(selectedMillis: Long?, privacy: String? = null): Boolean {
        if (!isSelfMode) {
            showToast("Ulang tahun hanya dapat diubah oleh pemilik akun", true)
            return false
        }
        if (_isSavingBirthday.value) return false
        val effectivePrivacy = privacy
            ?: (_uiState.value as? ContactInfoUiState.Success)?.contact?.birthdayPrivacy
            ?: "Kontak Saya"
        val millis = selectedMillis?.takeIf { it > 0L } ?: 0L
        _isSavingBirthday.value = true
        viewModelScope.launch {
            val ok = runCatching { userRepository.updateBirthday(selectedMillis, effectivePrivacy) }.getOrDefault(false)
            _isSavingBirthday.value = false
            if (ok) {
                remoteProfile = (remoteProfile ?: PublicProfile(uid = myUid)).copy(
                    birthdayMillis = millis,
                    birthdayPrivacy = effectivePrivacy
                )
                publishContact()
                triggerSavedBadge()
                showToast(if (selectedMillis == null) "Ulang tahun dihapus" else "Ulang tahun tersimpan")
            } else {
                showToast("Gagal menyimpan ulang tahun", true)
            }
        }
        return true
    }

    private fun triggerSavedBadge() {
        viewModelScope.launch {
            _showSavedFeedback.value = true
            kotlinx.coroutines.delay(2000L)
            _showSavedFeedback.value = false
        }
    }

    fun onMuteToggle(enabled: Boolean) {
        contactRepository.toggleMute(currentContactId, enabled)
        baseContact = baseContact.copy(isMuted = enabled)
        mutateCurrent { it.copy(isMuted = enabled) }
        showToast(if (enabled) "Notifikasi dibisukan" else "Notifikasi diaktifkan")
    }

    fun onSaveToCameraToggle(enabled: Boolean) {
        contactRepository.toggleSaveToCamera(currentContactId, enabled)
        baseContact = baseContact.copy(saveToCamera = enabled)
        mutateCurrent { it.copy(saveToCamera = enabled) }
        showToast(if (enabled) "Media disimpan otomatis ke Rol Kamera" else "Simpan otomatis ke Rol Kamera dimatikan")
    }

    fun onDisappearingDurationChange(duration: String) {
        val clean = if (duration in listOf("24 Jam", "7 Hari", "90 Hari")) duration else "Mati"
        contactRepository.setDisappearingDuration(currentContactId, clean)
        baseContact = baseContact.copy(
            disappearingDuration = clean,
            disappearingEnabled = clean != "Mati"
        )
        mutateCurrent { it.copy(disappearingDuration = clean, disappearingEnabled = clean != "Mati") }
        viewModelScope.launch {
            runCatching { chatRepository.setChatDisappearingDuration(currentContactId, clean) }
            runCatching { chatRepository.sendDisappearingNotice(currentContactId, clean) }
        }
        showToast(if (clean == "Mati") "Pesan sementara dimatikan" else "Pesan sementara: $clean")
    }

    fun onWallpaperChange(wallpaper: String) {
        contactRepository.setWallpaper(currentContactId, wallpaper)
        baseContact = baseContact.copy(wallpaper = wallpaper)
        mutateCurrent { it.copy(wallpaper = wallpaper) }
        showToast("Wallpaper diterapkan")
    }

    fun onWallpaperPicked(uri: android.net.Uri): Boolean {
        val ok = contactRepository.setWallpaperFromUri(currentContactId, uri)
        if (!ok) {
            showToast("Gagal memuat gambar dari galeri", true)
            return false
        }
        val path = contactRepository.customWallpaperPath(currentContactId).orEmpty()
        baseContact = baseContact.copy(wallpaper = path)
        mutateCurrent { it.copy(wallpaper = path) }
        showToast("Wallpaper diterapkan")
        return true
    }

    fun onWallpaperFitChange(fit: Boolean) {
        contactRepository.setWallpaperFit(currentContactId, fit)
        baseContact = baseContact.copy(wallpaperFit = fit)
        mutateCurrent { it.copy(wallpaperFit = fit) }
    }

    fun onSoundChange(sound: String) {
        val clean = if (sound == "Senyap") "Senyap" else "Default"
        contactRepository.setSound(currentContactId, clean)
        baseContact = baseContact.copy(sound = clean)
        mutateCurrent { it.copy(sound = clean) }
        showToast(if (clean == "Senyap") "Nada notifikasi: Senyap" else "Nada notifikasi: Default")
    }

    fun onScreenCaptureBlockerToggle(enabled: Boolean) {
        contactRepository.setScreenCaptureBlocker(currentContactId, enabled)
        baseContact = baseContact.copy(screenCaptureBlocker = enabled)
        mutateCurrent { it.copy(screenCaptureBlocker = enabled) }
        viewModelScope.launch {
            runCatching { chatRepository.setChatScreenCaptureBlocker(currentContactId, enabled) }
        }
        showToast(
            if (enabled) "Blokir tangkapan layar aktif untuk kedua perangkat"
            else "Blokir tangkapan layar dimatikan"
        )
    }

    fun onToggleVerified() {
        val me = myUid
        if (me.isBlank()) return
        val next = !(policy.verifiedBy[me] == true)
        policy = policy.copy(verifiedBy = policy.verifiedBy + (me to next))
        mutateCurrent { it.copy(verified = next) }
        viewModelScope.launch {
            runCatching { chatRepository.setChatVerified(currentContactId, me, next) }
        }
        showToast(if (next) "Ditandai terverifikasi" else "Status verifikasi dihapus")
    }

    /** Edits only the display name. The immutable Jayra ID is never changed. */
    fun onUpdateDisplayName(name: String): Boolean {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(80)
        if (clean.isEmpty()) {
            showToast("Nama tampilan tidak boleh kosong", true)
            return false
        }
        if (isSelfMode) {
            viewModelScope.launch {
                val ok = runCatching { userRepository.updateDisplayName(clean) }.getOrDefault(false)
                if (ok) {
                    remoteProfile = (remoteProfile ?: PublicProfile(uid = myUid)).copy(displayName = clean)
                    publishContact()
                    showToast("Nama tampilan diperbarui")
                } else {
                    showToast("Gagal memperbarui nama tampilan", true)
                }
            }
        } else {
            val peer = _peerUid.value.ifBlank { resolvePeerUid(currentContactId) }
            val ok = contactRepository.updateContactProfile(currentContactId, clean)
            if (!ok) {
                showToast("Gagal memperbarui nama", true)
                return false
            }
            if (peer.isNotBlank() && peer != currentContactId) {
                contactRepository.updateContactProfile(peer, clean)
            }
            chatRepository.updateLocalContactDisplayName(currentContactId, peer, clean)
            baseContact = baseContact.copy(name = clean, hasLocalAlias = true)
            mutateCurrent { it.copy(name = clean, hasLocalAlias = true) }
            showToast("Nama kontak diperbarui")
        }
        return true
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
