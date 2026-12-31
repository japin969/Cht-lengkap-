package com.jayra.app.ui.contactinfo

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.model.Contact
import com.jayra.app.model.ContactInfoUiState
import com.jayra.app.model.ContactNote
import com.jayra.app.model.ContactNoteStrings
import com.jayra.app.model.Message
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.security.SecurityRepository
import com.jayra.app.ui.ios.IosBottomSheet
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosGlyph
import com.jayra.app.ui.ios.IosGlyphIcon
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosNavBar
import com.jayra.app.ui.ios.IosSfPro
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosToggle
import com.jayra.app.ui.ios.IosToastBanner
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.ui.viewmodel.ContactInfoViewModel
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

private val IosBlue = Color(0xFF0A84FF)
private val IosGreen = Color(0xFF34C759)
private val IosOrange = Color(0xFFFF9F0A)
private val IosRed = Color(0xFFFF453A)
private val IosPurple = Color(0xFFBF5AF2)
private val IosTeal = Color(0xFF64D2FF)
private val IosYellow = Color(0xFFFFD60A)
private val SeparatorDark = Color(0xFF3A3A3C)
private val CardDark = Color(0xFF1C1C1E)
private val CardPressedDark = Color(0xFF2C2C2E)
private val GroupedDark = Color(0xFF000000)
private val GroupedLight = Color(0xFFF2F2F7)
private val CardLight = Color(0xFFFFFFFF)

private data class ContactMessageFilter(
    val media: List<Message>,
    val links: List<Message>,
    val docs: List<Message>
)

private fun filterMessages(messages: List<Message>): ContactMessageFilter {
    val visible = messages.filter { it.systemText.isNullOrBlank() }
    val media = visible.filter { msg ->
        !msg.mediaUrl.isNullOrBlank() || !msg.stickerUrl.isNullOrBlank() || !msg.gifUrl.isNullOrBlank() ||
            msg.voiceDurationMillis != null ||
            msg.type == com.jayra.app.model.MessageType.IMAGE ||
            msg.type == com.jayra.app.model.MessageType.VOICE ||
            (EncryptedMediaHelper.parseMediaPayload(msg.text)?.type ?: "") in listOf("image", "video", "audio")
    }
    val links = visible.filter { msg ->
        Regex("https?://\\S+").containsMatchIn(msg.text)
    }
    val docs = visible.filter { msg ->
        msg.text.trimStart().startsWith("[Dokumen]") ||
            (EncryptedMediaHelper.parseMediaPayload(msg.text)?.type ?: "") in listOf("file", "document", "doc")
    }
    return ContactMessageFilter(media, links, docs)
}

@Composable
fun ContactInfoScreen(
    contactId: String,
    onBack: () -> Unit,
    onCall: (String) -> Unit = {},
    onVideo: (String) -> Unit = {},
    viewModel: ContactInfoViewModel = viewModel()
) {
    BackHandler { onBack() }

    LaunchedEffect(contactId) {
        viewModel.loadContact(contactId)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val contactNote by viewModel.contactNote.collectAsStateWithLifecycle()
    val noteStrings by viewModel.noteStrings.collectAsStateWithLifecycle()
    val isSavingNote by viewModel.isSavingNote.collectAsStateWithLifecycle()
    val showSavedFeedback by viewModel.showSavedFeedback.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val starredIds by viewModel.starredIds.collectAsStateWithLifecycle()
    val peerUid by viewModel.peerUid.collectAsStateWithLifecycle()
    val jayraId by viewModel.jayraId.collectAsStateWithLifecycle()
    val fingerprint by viewModel.fingerprint.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val toastIsError by viewModel.toastIsError.collectAsStateWithLifecycle()

    ContactInfoContent(
        uiState = uiState,
        contactNote = contactNote,
        noteStrings = noteStrings,
        isSavingNote = isSavingNote,
        showSavedFeedback = showSavedFeedback,
        messages = messages,
        starredIds = starredIds,
        peerUid = peerUid,
        jayraId = jayraId,
        fingerprint = fingerprint,
        toastMessage = toastMessage,
        toastIsError = toastIsError,
        onConsumeToast = viewModel::consumeToast,
        onBack = onBack,
        onCall = { peerUid.takeIf { it.isNotBlank() }?.let(onCall) },
        onVideo = { peerUid.takeIf { it.isNotBlank() }?.let(onVideo) },
        onMuteToggle = viewModel::onMuteToggle,
        onSaveToCameraToggle = viewModel::onSaveToCameraToggle,
        onDisappearingToggle = viewModel::onDisappearingMessagesToggle,
        onDisappearingDurationChange = viewModel::onDisappearingDurationChange,
        onWallpaperChange = viewModel::onWallpaperChange,
        onSoundChange = viewModel::onSoundChange,
        onScreenCaptureBlockerToggle = viewModel::onScreenCaptureBlockerToggle,
        onClipboardAutoPurgeToggle = viewModel::onClipboardAutoPurgeToggle,
        onUpdateContact = viewModel::onUpdateContact,
        onToggleStar = viewModel::onToggleStar,
        onSavePrivateNote = viewModel::onSavePrivateNote,
        onSaveBirthday = viewModel::onSaveBirthday,
        onRetry = viewModel::onRetry
    )
}

@Composable
fun ContactInfoContent(
    uiState: ContactInfoUiState,
    contactNote: ContactNote = ContactNote(),
    noteStrings: ContactNoteStrings = ContactNoteStrings(),
    isSavingNote: Boolean = false,
    showSavedFeedback: Boolean = false,
    messages: List<Message> = emptyList(),
    starredIds: Set<String> = emptySet(),
    peerUid: String = "",
    jayraId: String = "",
    fingerprint: String = "",
    toastMessage: String? = null,
    toastIsError: Boolean = false,
    onConsumeToast: () -> Unit = {},
    onBack: () -> Unit,
    onCall: () -> Unit = {},
    onVideo: () -> Unit = {},
    onMuteToggle: (Boolean) -> Unit,
    onSaveToCameraToggle: (Boolean) -> Unit,
    onDisappearingToggle: () -> Unit = {},
    onDisappearingDurationChange: (String) -> Unit = {},
    onWallpaperChange: (String) -> Unit = {},
    onSoundChange: (String) -> Unit = {},
    onScreenCaptureBlockerToggle: (Boolean) -> Unit = {},
    onClipboardAutoPurgeToggle: (Boolean) -> Unit = {},
    onUpdateContact: (String, String) -> Unit = { _, _ -> },
    onToggleStar: (String) -> Unit = {},
    onSavePrivateNote: (String) -> Unit = {},
    onSaveBirthday: (Long?) -> Unit = {},
    onRetry: () -> Unit
) {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val groupedBg = if (isDark) GroupedDark else GroupedLight
    val cardBg = if (isDark) CardDark else CardLight
    val pressedBg = if (isDark) CardPressedDark else Color(0xFFE5E5EA)
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val accent = if (isDark) IosBlue else Color(0xFF007AFF)
    val hairline = if (isDark) SeparatorDark else Color(0xFFD1D1D6)
    val fieldBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)

    var showEditSheet by remember { mutableStateOf(false) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var mediaTab by remember { mutableIntStateOf(0) }
    var showStarredSheet by remember { mutableStateOf(false) }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showWallpaperSoundSheet by remember { mutableStateOf(false) }
    var showDisappearingSheet by remember { mutableStateOf(false) }
    var showBirthdaySheet by remember { mutableStateOf(false) }
    var showVerifySheet by remember { mutableStateOf(false) }
    var noteDraft by remember(contactNote.contactId, contactNote.note) { mutableStateOf(contactNote.note) }

    Box(modifier = Modifier.fillMaxSize().background(groupedBg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            IosNavBar(
                title = "Info Kontak",
                isDark = isDark,
                backLabel = "",
                onBack = onBack,
                actionLabel = "Edit",
                actionEnabled = uiState is ContactInfoUiState.Success,
                onAction = { showEditSheet = true }
            )

            when (uiState) {
                is ContactInfoUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        com.jayra.app.ui.ios.IosActivityIndicator(color = accent, modifier = Modifier.size(28.dp))
                    }
                }
                is ContactInfoUiState.Error -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        IosText(uiState.message, color = secondary, fontSize = 16.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent)
                                .iosBounceClickable { onRetry() }
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            IosText("Coba Lagi", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                is ContactInfoUiState.Success -> {
                    val contact = uiState.contact
                    val filters = remember(messages) { filterMessages(messages) }
                    val starCount = remember(messages, starredIds) { messages.count { it.id in starredIds } }
                    val mediaTotal = filters.media.size + filters.links.size + filters.docs.size
                    val displayJayraId = jayraId.ifBlank { contact.jayraId }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 36.dp)
                    ) {
                        // Profile header
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(112.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (contact.avatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(contact.avatarUrl)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = contact.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                                    )
                                } else {
                                    IosText(
                                        text = contact.name.take(1).uppercase().ifBlank { "?" },
                                        fontSize = 42.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            IosText(
                                text = contact.name,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                                color = labelColor,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            IosText(
                                text = if (displayJayraId.isNotBlank()) "ID: $displayJayraId" else contact.status,
                                fontSize = 14.sp,
                                color = secondary
                            )
                            if (displayJayraId.isNotBlank() && contact.status.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                IosText(text = contact.status, fontSize = 13.sp, color = secondary)
                            }
                        }

                        // Action row: Call / Video / Search
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (peerUid.isNotBlank()) {
                                ContactActionCard(
                                    icon = IosSymbols.Phone,
                                    label = "Panggilan",
                                    tint = accent,
                                    cardBg = cardBg,
                                    pressedBg = pressedBg,
                                    labelColor = labelColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = onCall
                                )
                                ContactActionCard(
                                    icon = IosSymbols.Video,
                                    label = "Video",
                                    tint = accent,
                                    cardBg = cardBg,
                                    pressedBg = pressedBg,
                                    labelColor = labelColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = onVideo
                                )
                            }
                            ContactActionCard(
                                icon = IosSymbols.Search,
                                label = "Cari",
                                tint = accent,
                                cardBg = cardBg,
                                pressedBg = pressedBg,
                                labelColor = labelColor,
                                modifier = Modifier.weight(1f),
                                onClick = { showSearchSheet = true }
                            )
                        }

                        Spacer(Modifier.height(18.dp))

                        // Media / Starred
                        IosGroupedSection(cardBg = cardBg, border = hairline) {
                            ContactRow(
                                icon = IosSymbols.Photo,
                                iconTint = accent,
                                title = "Media, Tautan, dan Dokumen",
                                value = mediaTotal.toString(),
                                labelColor = labelColor,
                                secondary = secondary,
                                hairline = hairline,
                                onClick = { mediaTab = 0; showMediaSheet = true }
                            )
                            ContactRow(
                                icon = IosSymbols.Star,
                                iconTint = IosYellow,
                                title = "Pesan Berbintang",
                                value = starCount.toString(),
                                labelColor = labelColor,
                                secondary = secondary,
                                hairline = null,
                                onClick = { showStarredSheet = true }
                            )
                        }

                        ContactSectionHeader("CATATAN & ULANG TAHUN", secondary)
                        IosGroupedSection(cardBg = cardBg, border = hairline) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp).testTag("contact_personal_note_card")) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IosIcon(
                                        imageVector = IosSymbols.Note,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    IosText(
                                        text = noteStrings.personalNoteCardTitle,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = labelColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AnimatedVisibility(
                                        visible = showSavedFeedback,
                                        enter = fadeIn(tween(180)),
                                        exit = fadeOut(tween(180))
                                    ) {
                                        IosText(
                                            text = "Tersimpan",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = IosGreen
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                IosText(noteStrings.personalNoteSubtitle, fontSize = 12.sp, color = secondary, lineHeight = 17.sp)
                                Spacer(Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 88.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(fieldBg)
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    if (noteDraft.isEmpty()) {
                                        BasicText(
                                            text = noteStrings.personalNotePlaceholder,
                                            style = TextStyle(
                                                fontFamily = IosSfPro,
                                                fontSize = 15.sp,
                                                color = secondary.copy(alpha = 0.8f)
                                            )
                                        )
                                    }
                                    BasicTextField(
                                        value = noteDraft,
                                        onValueChange = { noteDraft = it.take(2000) },
                                        textStyle = TextStyle(
                                            fontFamily = IosSfPro,
                                            fontSize = 15.sp,
                                            color = labelColor,
                                            lineHeight = 20.sp
                                        ),
                                        cursorBrush = SolidColor(accent),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("contact_personal_note_input")
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSavingNote) accent.copy(alpha = 0.6f) else accent)
                                            .clickable(enabled = !isSavingNote) { onSavePrivateNote(noteDraft) }
                                            .padding(horizontal = 18.dp, vertical = 10.dp)
                                            .testTag("contact_save_note_button")
                                    ) {
                                        IosText(
                                            text = if (isSavingNote) noteStrings.savingLabel else noteStrings.saveNoteButtonLabel,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                        IosGroupedSection(cardBg = cardBg, border = hairline) {
                            ContactRow(
                                icon = IosSymbols.Cake,
                                iconTint = IosOrange,
                                title = noteStrings.birthdayCardTitle,
                                value = contactNote.birthdayFormatted.ifBlank { noteStrings.birthdayEmptyLabel },
                                labelColor = labelColor,
                                secondary = secondary,
                                hairline = null,
                                onClick = { showBirthdaySheet = true }
                            )
                        }

                        ContactSectionHeader("PRIVASI & TAMPILAN", secondary)
                        IosGroupedSection(cardBg = cardBg, border = hairline) {
                            ContactSwitchRow(
                                icon = IosSymbols.BellSlash,
                                iconTint = IosGreen,
                                title = "Bisukan",
                                checked = contact.isMuted,
                                isDark = isDark,
                                labelColor = labelColor,
                                accent = accent,
                                hairline = hairline,
                                onCheckedChange = onMuteToggle
                            )
                            ContactRow(
                                icon = IosSymbols.Palette,
                                iconTint = IosOrange,
                                title = "Wallpaper & Bunyi",
                                value = "${contact.wallpaper} · ${contact.sound}",
                                labelColor = labelColor,
                                secondary = secondary,
                                hairline = hairline,
                                onClick = { showWallpaperSoundSheet = true }
                            )
                            ContactSwitchRow(
                                icon = IosSymbols.Download,
                                iconTint = IosYellow,
                                title = "Simpan ke Rol Kamera",
                                checked = contact.saveToCamera,
                                isDark = isDark,
                                labelColor = labelColor,
                                accent = accent,
                                hairline = hairline,
                                onCheckedChange = onSaveToCameraToggle
                            )
                            ContactRow(
                                icon = IosSymbols.Timer,
                                iconTint = accent,
                                title = "Pesan Sementara",
                                value = contact.disappearingDuration.ifBlank { "Mati" },
                                labelColor = labelColor,
                                secondary = secondary,
                                hairline = null,
                                onClick = { showDisappearingSheet = true }
                            )
                        }

                        ContactSectionHeader("ENKRIPSI", secondary)
                        IosGroupedSection(cardBg = cardBg, border = hairline) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IosIcon(
                                    imageVector = IosSymbols.ShieldCheck,
                                    contentDescription = null,
                                    tint = IosGreen,
                                    modifier = Modifier.size(21.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    IosText("Enkripsi End-to-End", fontSize = 16.sp, color = labelColor)
                                    IosText(
                                        "Pesan dan panggilan di chat ini terenkripsi end-to-end.",
                                        fontSize = 12.sp,
                                        color = secondary,
                                        lineHeight = 16.sp
                                    )
                                }
                                IosText("Aktif", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = IosGreen)
                            }
                            ContactHairline(hairline)
                            ContactRow(
                                icon = IosSymbols.Lock,
                                iconTint = accent,
                                title = "Verifikasi Kode Keamanan",
                                value = "",
                                labelColor = labelColor,
                                secondary = secondary,
                                hairline = hairline,
                                onClick = { showVerifySheet = true }
                            )
                            ContactSwitchRow(
                                icon = IosSymbols.Photo,
                                iconTint = accent,
                                title = "Blokir Tangkapan Layar",
                                checked = contact.screenCaptureBlocker,
                                isDark = isDark,
                                labelColor = labelColor,
                                accent = accent,
                                hairline = hairline,
                                onCheckedChange = onScreenCaptureBlockerToggle
                            )
                            ContactSwitchRow(
                                icon = IosSymbols.Copy,
                                iconTint = IosTeal,
                                title = "Hapus Otomatis Clipboard",
                                checked = contact.clipboardAutoPurge,
                                isDark = isDark,
                                labelColor = labelColor,
                                accent = accent,
                                hairline = null,
                                onCheckedChange = onClipboardAutoPurgeToggle
                            )
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                                IosText(
                                    "Blokir tangkapan layar mencegah screenshot di chat ini. Hapus otomatis clipboard membersihkan teks yang disalin setelah 30 detik.",
                                    fontSize = 12.sp,
                                    color = secondary,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        IosToastBanner(
            message = toastMessage,
            isError = toastIsError,
            isDark = isDark,
            onDismiss = onConsumeToast
        )
    }

    val contactSuccess = (uiState as? ContactInfoUiState.Success)?.contact
    val filters = remember(messages) { filterMessages(messages) }

    if (showEditSheet && contactSuccess != null) {
        EditContactSheet(
            contact = contactSuccess,
            isDark = isDark,
            onDismiss = { showEditSheet = false },
            onSave = { name, phone ->
                onUpdateContact(name, phone)
                showEditSheet = false
            }
        )
    }

    if (showMediaSheet) {
        MediaLinksDocsSheet(
            isDark = isDark,
            filters = filters,
            initialTab = mediaTab,
            onDismiss = { showMediaSheet = false }
        )
    }

    if (showStarredSheet) {
        StarredMessagesSheet(
            isDark = isDark,
            messages = messages.filter { it.id in starredIds },
            onToggleStar = onToggleStar,
            onDismiss = { showStarredSheet = false }
        )
    }

    if (showSearchSheet) {
        ContactSearchSheet(
            isDark = isDark,
            messages = messages,
            onDismiss = { showSearchSheet = false }
        )
    }

    if (showWallpaperSoundSheet && contactSuccess != null) {
        WallpaperSoundSheet(
            isDark = isDark,
            wallpaper = contactSuccess.wallpaper,
            sound = contactSuccess.sound,
            onWallpaperChange = onWallpaperChange,
            onSoundChange = onSoundChange,
            onDismiss = { showWallpaperSoundSheet = false }
        )
    }

    if (showDisappearingSheet && contactSuccess != null) {
        DisappearingDurationSheet(
            isDark = isDark,
            selected = contactSuccess.disappearingDuration.ifBlank { "Mati" },
            onSelect = { duration ->
                onDisappearingDurationChange(duration)
                showDisappearingSheet = false
            },
            onDismiss = { showDisappearingSheet = false }
        )
    }

    if (showBirthdaySheet) {
        BirthdayPickerSheet(
            isDark = isDark,
            currentMillis = contactNote.birthdayMillis,
            onDismiss = { showBirthdaySheet = false },
            onSave = { millis ->
                onSaveBirthday(millis)
                showBirthdaySheet = false
            }
        )
    }

    if (showVerifySheet) {
        VerifyCodeSheet(
            isDark = isDark,
            fingerprint = fingerprint.ifBlank { "E2EE-VERIFIED" },
            onDismiss = { showVerifySheet = false }
        )
    }
}

@Composable
private fun ContactActionCard(
    icon: ImageVector,
    label: String,
    tint: Color,
    cardBg: Color,
    pressedBg: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IosIcon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(5.dp))
        IosText(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = labelColor)
    }
}

@Composable
private fun IosGroupedSection(
    cardBg: Color,
    border: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(cardBg)
            .border(0.5.dp, border.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
    ) {
        content()
    }
}

@Composable
private fun ContactSectionHeader(text: String, color: Color) {
    IosText(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = color,
        letterSpacing = 0.4.sp,
        modifier = Modifier.padding(start = 30.dp, top = 20.dp, bottom = 7.dp)
    )
}

@Composable
private fun ContactHairline(color: Color, start: Int = 50) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = start.dp)
            .height(0.5.dp)
            .background(color)
    )
}

@Composable
private fun ContactRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    value: String,
    labelColor: Color,
    secondary: Color,
    hairline: Color?,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(imageVector = icon, contentDescription = title, tint = iconTint, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(10.dp))
            IosText(
                text = title,
                fontSize = 16.sp,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (value.isNotBlank()) {
                IosText(
                    text = value,
                    fontSize = 15.sp,
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            IosIcon(
                imageVector = IosSymbols.ChevronRight,
                contentDescription = null,
                tint = secondary.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp)
            )
        }
        if (hairline != null) ContactHairline(hairline)
    }
}

@Composable
private fun ContactSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    checked: Boolean,
    isDark: Boolean,
    labelColor: Color,
    accent: Color,
    hairline: Color?,
    onCheckedChange: (Boolean) -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onCheckedChange(!checked) }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(imageVector = icon, contentDescription = title, tint = iconTint, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(10.dp))
            IosText(
                text = title,
                fontSize = 16.sp,
                color = labelColor,
                modifier = Modifier.weight(1f)
            )
            IosToggle(
                checked = checked,
                isDark = isDark,
                onCheckedChange = onCheckedChange
            )
        }
        if (hairline != null) ContactHairline(hairline)
    }
}



@Composable
private fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val fieldBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)
    val accent = if (isDark) IosBlue else Color(0xFF007AFF)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fieldBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            BasicText(
                text = placeholder,
                style = TextStyle(fontFamily = IosSfPro, fontSize = 16.sp, color = secondary.copy(alpha = 0.8f))
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            maxLines = maxLines,
            cursorBrush = SolidColor(accent),
            textStyle = TextStyle(fontFamily = IosSfPro, fontSize = 16.sp, color = labelColor),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SheetTitle(text: String, isDark: Boolean) {
    IosText(
        text = text,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (isDark) Color.White else Color.Black,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 12.dp)
    )
}

@Composable
private fun SheetActionButton(
    label: String,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> Color(0xFF8E8E93).copy(alpha = 0.35f)
        destructive -> IosRed
        else -> IosBlue
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        IosText(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun EditContactSheet(
    contact: Contact,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    var name by remember(contact.id) { mutableStateOf(contact.name) }
    var phone by remember(contact.id) { mutableStateOf(contact.phone) }
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp)
        ) {
            SheetTitle("Edit Kontak", isDark)
            IosText("Nama", fontSize = 13.sp, color = secondary, modifier = Modifier.padding(start = 4.dp, bottom = 5.dp))
            SheetField(value = name, onValueChange = { name = it.take(80) }, placeholder = "Nama kontak", isDark = isDark, modifier = Modifier.testTag("contact_edit_name_input"))
            Spacer(Modifier.height(12.dp))
            IosText("Telepon", fontSize = 13.sp, color = secondary, modifier = Modifier.padding(start = 4.dp, bottom = 5.dp))
            SheetField(value = phone, onValueChange = { phone = it.take(32) }, placeholder = "Nomor telepon", isDark = isDark, modifier = Modifier.testTag("contact_edit_phone_input"))
            Spacer(Modifier.height(18.dp))
            SheetActionButton(label = "Simpan Perubahan", enabled = name.isNotBlank()) {
                onSave(name, phone)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier.fillMaxWidth().height(42.dp).clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                IosText("Batal", fontSize = 16.sp, color = secondary)
            }
        }
    }
}

@Composable
private fun MediaLinksDocsSheet(
    isDark: Boolean,
    filters: ContactMessageFilter,
    initialTab: Int,
    onDismiss: () -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val accent = if (isDark) IosBlue else Color(0xFF007AFF)
    val chipInactive = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    var tab by remember { mutableIntStateOf(initialTab) }
    val tabs = listOf(
        "Media" to filters.media,
        "Tautan" to filters.links,
        "Dokumen" to filters.docs
    )
    val items = tabs[tab].second
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp)
        ) {
            SheetTitle("Media, Tautan, dan Dokumen", isDark)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { index, (label, list) ->
                    val selected = tab == index
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) accent else chipInactive)
                            .clickable { tab = index }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        IosText(
                            text = "$label ${list.size}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else if (isDark) Color(0xFFEBEBF5) else Color(0xFF3C3C43)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (items.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 30.dp), contentAlignment = Alignment.Center) {
                    IosText("Belum ada item", fontSize = 15.sp, color = secondary)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(items, key = { it.id }) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IosIcon(
                                imageVector = when (tab) {
                                    0 -> IosSymbols.Photo
                                    1 -> IosSymbols.Link
                                    else -> IosSymbols.Document
                                },
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                IosText(
                                    text = EncryptedMediaHelper.formatMediaPreview(msg.text).ifBlank { "Media" },
                                    fontSize = 15.sp,
                                    color = labelColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IosText(
                                    text = msg.senderName.ifBlank { "Pesan" } + " • " + msg.timestamp,
                                    fontSize = 12.sp,
                                    color = secondary
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(if (isDark) SeparatorDark else Color(0xFFD1D1D6)))
                    }
                }
            }
        }
    }
}

@Composable
private fun StarredMessagesSheet(
    isDark: Boolean,
    messages: List<Message>,
    onToggleStar: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp)
        ) {
            SheetTitle("Pesan Berbintang (${messages.size})", isDark)
            if (messages.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 30.dp), contentAlignment = Alignment.Center) {
                    IosText("Belum ada pesan berbintang", fontSize = 15.sp, color = secondary)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(messages, key = { it.id }) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                IosText(
                                    text = EncryptedMediaHelper.formatMediaPreview(msg.text).ifBlank { "Media" },
                                    fontSize = 15.sp,
                                    color = labelColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IosText(
                                    text = msg.senderName.ifBlank { "Pesan" } + " • " + msg.timestamp,
                                    fontSize = 12.sp,
                                    color = secondary
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable { onToggleStar(msg.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                IosIcon(
                                    imageVector = IosSymbols.StarFill,
                                    contentDescription = "Hapus bintang",
                                    tint = IosYellow,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(if (isDark) SeparatorDark else Color(0xFFD1D1D6)))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactSearchSheet(
    isDark: Boolean,
    messages: List<Message>,
    onDismiss: () -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    var query by remember { mutableStateOf("") }
    val results = remember(messages, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else messages.filter { it.systemText.isNullOrBlank() && it.text.lowercase().contains(q) }.takeLast(50).reversed()
    }
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp)
        ) {
            SheetTitle("Cari di Chat", isDark)
            SheetField(value = query, onValueChange = { query = it.take(80) }, placeholder = "Cari pesan", isDark = isDark)
            Spacer(Modifier.height(10.dp))
            if (query.isNotBlank() && results.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 26.dp), contentAlignment = Alignment.Center) {
                    IosText("Tidak ada hasil", fontSize = 15.sp, color = secondary)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(results, key = { it.id }) { msg ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                            IosText(
                                text = EncryptedMediaHelper.formatMediaPreview(msg.text),
                                fontSize = 15.sp,
                                color = labelColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            IosText(
                                text = msg.senderName.ifBlank { "Pesan" } + " • " + msg.timestamp,
                                fontSize = 12.sp,
                                color = secondary
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(if (isDark) SeparatorDark else Color(0xFFD1D1D6)))
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetOptionRow(
    label: String,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosText(label, fontSize = 16.sp, color = labelColor, modifier = Modifier.weight(1f))
        if (selected) {
            IosIcon(
                imageVector = IosSymbols.Checkmark,
                contentDescription = "Dipilih",
                tint = if (isDark) IosBlue else Color(0xFF007AFF),
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun WallpaperSoundSheet(
    isDark: Boolean,
    wallpaper: String,
    sound: String,
    onWallpaperChange: (String) -> Unit,
    onSoundChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val wallpapers = listOf("Default", "Gelap", "Laut", "Senja", "Kertas")
    val sounds = listOf("Default", "Ding", "Pop", "Senyap")
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            SheetTitle("Wallpaper & Bunyi", isDark)
            IosText("WALLPAPER", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = secondary)
            wallpapers.forEach { option ->
                SheetOptionRow(label = option, selected = wallpaper == option, isDark = isDark) {
                    onWallpaperChange(option)
                }
            }
            Spacer(Modifier.height(10.dp))
            IosText("NADA NOTIFIKASI", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = secondary)
            sounds.forEach { option ->
                SheetOptionRow(label = option, selected = sound == option, isDark = isDark) {
                    onSoundChange(option)
                }
            }
            Spacer(Modifier.height(12.dp))
            SheetActionButton(label = "Selesai", onClick = onDismiss)
        }
    }
}

@Composable
private fun DisappearingDurationSheet(
    isDark: Boolean,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val options = listOf("Mati", "24 Jam", "7 Hari", "90 Hari")
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            SheetTitle("Pesan Sementara", isDark)
            IosText(
                "Pesan baru di chat ini akan hilang otomatis setelah durasi yang dipilih.",
                fontSize = 13.sp,
                color = secondary,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            options.forEach { option ->
                SheetOptionRow(label = option, selected = selected == option, isDark = isDark) {
                    onSelect(option)
                }
            }
        }
    }
}

@Composable
private fun BirthdayPickerSheet(
    isDark: Boolean,
    currentMillis: Long?,
    onDismiss: () -> Unit,
    onSave: (Long?) -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val accent = if (isDark) IosBlue else Color(0xFF007AFF)
    val months = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )
    val cal = remember(currentMillis) {
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            if (currentMillis != null && currentMillis > 0) timeInMillis = currentMillis
            else set(2000, Calendar.JANUARY, 1)
        }
    }
    var day by remember(currentMillis) { mutableIntStateOf(cal.get(Calendar.DAY_OF_MONTH)) }
    var month by remember(currentMillis) { mutableIntStateOf(cal.get(Calendar.MONTH)) }
    var year by remember(currentMillis) { mutableIntStateOf(cal.get(Calendar.YEAR)) }
    val years = remember { (1940..2015).toList() }
    val days = remember(month, year) {
        val max = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(year, month, 1)
        }.getActualMaximum(Calendar.DAY_OF_MONTH)
        (1..max).toList()
    }

    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f).clickable(onClick = onDismiss)) {
                    IosText("Batal", fontSize = 16.sp, color = accent)
                }
                IosText("Ulang Tahun", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = labelColor)
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    IosText(
                        text = "Simpan",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        modifier = Modifier.clickable {
                            val millis = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                set(year, month, 1, 0, 0, 0)
                                set(Calendar.DAY_OF_MONTH, day.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            onSave(millis)
                        }
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WheelColumn(
                    items = days.map { it.toString() },
                    selectedIndex = (day - 1).coerceIn(0, days.lastIndex),
                    isDark = isDark,
                    modifier = Modifier.weight(0.8f),
                    onSelect = { day = it + 1 }
                )
                WheelColumn(
                    items = months,
                    selectedIndex = month.coerceIn(0, months.lastIndex),
                    isDark = isDark,
                    modifier = Modifier.weight(1.5f),
                    onSelect = { month = it }
                )
                WheelColumn(
                    items = years.map { it.toString() },
                    selectedIndex = years.indexOf(year).coerceAtLeast(0),
                    isDark = isDark,
                    modifier = Modifier.weight(1f),
                    onSelect = { year = years[it] }
                )
            }
            Spacer(Modifier.height(8.dp))
            if (currentMillis != null && currentMillis > 0) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(44.dp).clickable { onSave(null) },
                    contentAlignment = Alignment.Center
                ) {
                    IosText("Hapus Ulang Tahun", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = IosRed)
                }
            }
        }
    }
}

@Composable
private fun WheelColumn(
    items: List<String>,
    selectedIndex: Int,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val selectedBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    val state = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0)
    )
    LazyColumn(
        state = state,
        modifier = modifier.height(184.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        items(items.size) { index ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) selectedBg else Color.Transparent)
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                IosText(
                    text = items[index],
                    fontSize = if (selected) 16.sp else 15.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) labelColor else secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun VerifyCodeSheet(
    isDark: Boolean,
    fingerprint: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val cardBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1800)
            copied = false
        }
    }
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(IosGreen.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = IosSymbols.ShieldCheck,
                    contentDescription = null,
                    tint = IosGreen,
                    modifier = Modifier.size(27.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            IosText("Verifikasi Kode Keamanan", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = labelColor)
            Spacer(Modifier.height(8.dp))
            IosText(
                "Bandingkan kode ini dengan yang tampil di perangkat kontak Anda. Jika sama, obrolan ini terverifikasi end-to-end.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = secondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .padding(16.dp)
            ) {
                IosText("KODE VERIFIKASI", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = secondary)
                Spacer(Modifier.height(6.dp))
                IosText(
                    text = fingerprint,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColor,
                    lineHeight = 22.sp
                )
            }
            Spacer(Modifier.height(14.dp))
            SheetActionButton(
                label = if (copied) "Kode Tersalin" else "Salin Kode Verifikasi",
                onClick = {
                    SecurityRepository.copyWithAutoClear(context, "Jayra verification code", fingerprint, scope)
                    copied = true
                }
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier.fillMaxWidth().height(42.dp).clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                IosText("Tutup", fontSize = 16.sp, color = secondary)
            }
        }
    }
}

@Preview(name = "Contact Info Dark", showBackground = true)
@Composable
private fun ContactInfoDarkPreview() {
    JayraTheme(darkTheme = true) {
        ContactInfoContent(
            uiState = ContactInfoUiState.Success(
                Contact(
                    id = "elena_p",
                    name = "Elena Petrova",
                    mediaCount = 64,
                    starredCount = 5,
                    isMuted = true,
                    saveToCamera = false,
                    disappearingDuration = "7 Hari"
                )
            ),
            messages = emptyList(),
            peerUid = "elena_p",
            jayraId = "12345678",
            fingerprint = "A1 B2 C3 D4 E5 F6",
            onBack = {},
            onMuteToggle = {},
            onSaveToCameraToggle = {},
            onRetry = {}
        )
    }
}
