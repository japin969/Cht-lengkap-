package com.jayra.app.ui.contactinfo

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.model.Contact
import com.jayra.app.model.ContactInfoUiState
import com.jayra.app.model.Message
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.security.SecurityRepository
import com.jayra.app.ui.chatroom.EncryptedMediaBubble
import com.jayra.app.ui.ios.IosBottomSheet
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosNavBar
import com.jayra.app.ui.ios.IosSfPro
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosToastBanner
import com.jayra.app.ui.ios.IosToggle
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.ui.theme.iosBounceClickable
import com.jayra.app.ui.viewmodel.ContactInfoViewModel
import com.jayra.app.ui.wallpaper.PinterestSearchScreen
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import java.io.File
import java.util.Calendar
import java.util.TimeZone

private val IosBlue = Color(0xFF0A84FF)
private val IosGreen = Color(0xFF34C759)
private val IosOrange = Color(0xFFFF9F0A)
private val IosRed = Color(0xFFFF453A)
private val IosTeal = Color(0xFF64D2FF)
private val IosYellow = Color(0xFFFFD60A)
private val SeparatorDark = Color(0xFF3A3A3C)
private val CardDark = Color(0xFF1C1C1E)
private val CardPressedDark = Color(0xFF2C2C2E)
private val GroupedDark = Color(0xFF000000)
private val GroupedLight = Color(0xFFF2F2F7)
private val CardLight = Color(0xFFFFFFFF)

private val MonthNames = listOf(
    "Januari", "Februari", "Maret", "April", "Mei", "Juni",
    "Juli", "Agustus", "September", "Oktober", "November", "Desember"
)

private data class ContactMessageFilter(
    val media: List<Message>,
    val links: List<Message>,
    val docs: List<Message>
)

private data class LinkHit(val message: Message, val url: String)

private fun filterMessages(messages: List<Message>): ContactMessageFilter {
    val visible = messages.filter { it.systemText.isNullOrBlank() }
    val media = visible.filter { msg ->
        !msg.mediaUrl.isNullOrBlank() || !msg.stickerUrl.isNullOrBlank() || !msg.gifUrl.isNullOrBlank() ||
            msg.voiceDurationMillis != null ||
            msg.type == com.jayra.app.model.MessageType.IMAGE ||
            msg.type == com.jayra.app.model.MessageType.VOICE ||
            (EncryptedMediaHelper.parseMediaPayload(msg.text)?.type ?: "") in listOf("image", "video", "audio")
    }
    val docs = visible.filter { msg ->
        msg.text.trimStart().startsWith("[Dokumen]") ||
            (EncryptedMediaHelper.parseMediaPayload(msg.text)?.type ?: "") in listOf("file", "document", "doc")
    }
    val links = visible.filter { msg ->
        Regex("https?://\\S+").containsMatchIn(msg.text)
    }
    return ContactMessageFilter(media, links, docs)
}

private fun firstUrl(text: String): String? =
    Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', ']', '"', '\'')

private fun formatBirthday(millis: Long): String {
    if (millis <= 0L) return ""
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
    return "${cal.get(Calendar.DAY_OF_MONTH)} ${MonthNames[cal.get(Calendar.MONTH)]} ${cal.get(Calendar.YEAR)}"
}

private fun highlightQuery(text: String, query: String, accent: Color): AnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var start = 0
        val lower = text.lowercase()
        val needle = q.lowercase()
        while (true) {
            val idx = lower.indexOf(needle, start)
            if (idx < 0) {
                append(text.substring(start))
                break
            }
            append(text.substring(start, idx))
            withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
                append(text.substring(idx, idx + q.length))
            }
            start = idx + q.length
        }
    }
}

@Composable
fun ContactInfoScreen(
    contactId: String,
    onBack: () -> Unit,
    onCall: (String) -> Unit = {},
    onVideo: (String) -> Unit = {},
    onOpenMessage: (String, String) -> Unit = { _, _ -> },
    viewModel: ContactInfoViewModel = viewModel()
) {
    BackHandler { onBack() }

    LaunchedEffect(contactId) {
        viewModel.loadContact(contactId)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val showSavedFeedback by viewModel.showSavedFeedback.collectAsStateWithLifecycle()
    val isSavingBio by viewModel.isSavingBio.collectAsStateWithLifecycle()
    val isSavingBirthday by viewModel.isSavingBirthday.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val starredIds by viewModel.starredIds.collectAsStateWithLifecycle()
    val peerUid by viewModel.peerUid.collectAsStateWithLifecycle()
    val jayraId by viewModel.jayraId.collectAsStateWithLifecycle()
    val fingerprint by viewModel.fingerprint.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val toastIsError by viewModel.toastIsError.collectAsStateWithLifecycle()

    ContactInfoContent(
        contactId = contactId,
        uiState = uiState,
        showSavedFeedback = showSavedFeedback,
        isSavingBio = isSavingBio,
        isSavingBirthday = isSavingBirthday,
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
        onDisappearingDurationChange = viewModel::onDisappearingDurationChange,
        onWallpaperChange = viewModel::onWallpaperChange,
        onWallpaperPicked = viewModel::onWallpaperPicked,
        onWallpaperFitChange = viewModel::onWallpaperFitChange,
        onSoundChange = viewModel::onSoundChange,
        onScreenCaptureBlockerToggle = viewModel::onScreenCaptureBlockerToggle,
        onToggleVerified = viewModel::onToggleVerified,
        onUpdateDisplayName = { name ->
            val ok = viewModel.onUpdateDisplayName(name)
            if (ok) Unit
            ok
        },
        onToggleStar = viewModel::onToggleStar,
        onSaveBio = viewModel::onSaveBio,
        onSaveBirthday = viewModel::onSaveBirthday,
        onOpenMessage = onOpenMessage,
        onRetry = viewModel::onRetry
    )
}

@Composable
fun ContactInfoContent(
    uiState: ContactInfoUiState,
    contactId: String = "",
    showSavedFeedback: Boolean = false,
    isSavingBio: Boolean = false,
    isSavingBirthday: Boolean = false,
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
    onDisappearingDurationChange: (String) -> Unit = {},
    onWallpaperChange: (String) -> Unit = {},
    onWallpaperPicked: (Uri) -> Boolean = { false },
    onWallpaperFitChange: (Boolean) -> Unit = {},
    onSoundChange: (String) -> Unit = {},
    onScreenCaptureBlockerToggle: (Boolean) -> Unit = {},
    onToggleVerified: () -> Unit = {},
    onUpdateDisplayName: (String) -> Boolean = { false },
    onToggleStar: (String) -> Unit = {},
    onSaveBio: (String) -> Boolean = { false },
    onSaveBirthday: (Long?, String?) -> Boolean = { _, _ -> false },
    onOpenMessage: (String, String) -> Unit = { _, _ -> },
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
    val context = LocalContext.current

    var showEditSheet by remember { mutableStateOf(false) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var mediaTab by remember { mutableIntStateOf(0) }
    var showStarredSheet by remember { mutableStateOf(false) }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showWallpaperSoundSheet by remember { mutableStateOf(false) }
    var showGalleryJayra by remember { mutableStateOf(false) }
    var showDisappearingSheet by remember { mutableStateOf(false) }
    var showBirthdaySheet by remember { mutableStateOf(false) }
    var showVerifySheet by remember { mutableStateOf(false) }
    var bioDraft by remember { mutableStateOf("") }

    val contactSuccess = (uiState as? ContactInfoUiState.Success)?.contact
    val bioValue = contactSuccess?.bio.orEmpty()
    LaunchedEffect(contactSuccess?.id, bioValue) {
        bioDraft = bioValue
    }

    val filters = remember(messages) { filterMessages(messages) }
    val starCount = remember(messages, starredIds) { messages.count { it.id in starredIds } }
    val mediaTotal = remember(filters) {
        (filters.media + filters.links + filters.docs).map { it.id }.distinct().size
    }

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
                    val displayJayraId = jayraId.ifBlank { contact.jayraId }
                    val isSelf = contact.isSelf
                    val wallpaperLabel = if (contact.wallpaper.startsWith("/") || contact.wallpaper.startsWith("file:")) {
                        "Kustom"
                    } else {
                        contact.wallpaper.ifBlank { "Default" }
                    }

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
                            if (contact.username.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                IosText(
                                    text = "@${contact.username}",
                                    fontSize = 14.sp,
                                    color = secondary
                                )
                            }
                            if (displayJayraId.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                IosText(
                                    text = "ID: $displayJayraId",
                                    fontSize = 14.sp,
                                    color = secondary
                                )
                            }
                            if (!isSelf && contact.status.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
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
                            if (!isSelf && peerUid.isNotBlank()) {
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
                                titleMaxLines = 2,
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

                        // About / Bio
                        ContactSectionHeader("TENTANG", secondary)
                        IosGroupedSection(cardBg = cardBg, border = hairline) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                                    .testTag("contact_personal_note_card")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IosIcon(
                                        imageVector = IosSymbols.Note,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    IosText(
                                        text = "Bio",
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
                                Spacer(Modifier.height(8.dp))
                                if (isSelf) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 88.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(fieldBg)
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        if (bioDraft.isEmpty()) {
                                            BasicText(
                                                text = "Tambah bio",
                                                style = TextStyle(
                                                    fontFamily = IosSfPro,
                                                    fontSize = 15.sp,
                                                    color = secondary.copy(alpha = 0.8f)
                                                )
                                            )
                                        }
                                        BasicTextField(
                                            value = bioDraft,
                                            onValueChange = { bioDraft = it.take(300) },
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
                                    Spacer(Modifier.height(6.dp))
                                    IosText(
                                        text = "${bioDraft.length}/300",
                                        fontSize = 12.sp,
                                        color = secondary,
                                        modifier = Modifier.align(Alignment.End)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isSavingBio) accent.copy(alpha = 0.6f) else accent)
                                                .iosBounceClickable(scaleDown = 0.96f) {
                                                    if (!isSavingBio) onSaveBio(bioDraft)
                                                }
                                                .padding(horizontal = 18.dp, vertical = 10.dp)
                                                .testTag("contact_save_note_button")
                                        ) {
                                            IosText(
                                                text = if (isSavingBio) "Menyimpan..." else "Simpan Bio",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                } else {
                                    IosText(
                                        text = contact.bio.ifBlank { "Belum ada bio" },
                                        fontSize = 15.sp,
                                        lineHeight = 21.sp,
                                        color = if (contact.bio.isBlank()) secondary else labelColor
                                    )
                                }
                            }
                        }

                        // Birthday: always shown for owner; for others only when the owner set it and privacy allows.
                        if (isSelf || contact.birthdayMillis > 0L) {
                            Spacer(Modifier.height(12.dp))
                            IosGroupedSection(cardBg = cardBg, border = hairline) {
                                ContactRow(
                                    icon = IosSymbols.Cake,
                                    iconTint = IosOrange,
                                    title = "Ulang Tahun",
                                    value = formatBirthday(contact.birthdayMillis).ifBlank { "Belum diatur" },
                                    labelColor = labelColor,
                                    secondary = secondary,
                                    hairline = null,
                                    showChevron = isSelf,
                                    onClick = { if (isSelf) showBirthdaySheet = true }
                                )
                            }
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
                                value = "$wallpaperLabel · ${contact.sound.ifBlank { "Default" }}",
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

                        if (!isSelf && peerUid.isNotBlank()) {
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
                                    title = "Nomor Keamanan",
                                    value = when {
                                        contact.verified && contact.verifiedByPeer -> "Terverifikasi"
                                        contact.verified -> "Anda menandai"
                                        else -> ""
                                    },
                                    valueColor = if (contact.verified) IosGreen else secondary,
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
                                    hairline = null,
                                    onCheckedChange = onScreenCaptureBlockerToggle
                                )
                                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    IosText(
                                        "Jika aktif, tangkapan layar diblokir di kedua perangkat untuk chat ini.",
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
        }

        IosToastBanner(
            message = toastMessage,
            isError = toastIsError,
            isDark = isDark,
            onDismiss = onConsumeToast
        )
    }

    if (showEditSheet && contactSuccess != null) {
        EditContactSheet(
            contact = contactSuccess,
            isDark = isDark,
            onDismiss = { showEditSheet = false },
            onSave = { name ->
                if (onUpdateDisplayName(name)) showEditSheet = false
            }
        )
    }

    if (showMediaSheet) {
        MediaLinksDocsSheet(
            isDark = isDark,
            filters = filters,
            initialTab = mediaTab,
            chatId = contactId,
            onOpenMessage = onOpenMessage,
            onDismiss = { showMediaSheet = false }
        )
    }

    if (showStarredSheet) {
        StarredMessagesSheet(
            isDark = isDark,
            messages = messages.filter { it.id in starredIds },
            chatId = contactId,
            onToggleStar = onToggleStar,
            onOpenMessage = onOpenMessage,
            onDismiss = { showStarredSheet = false }
        )
    }

    if (showSearchSheet) {
        ContactSearchSheet(
            isDark = isDark,
            messages = messages,
            chatId = contactId,
            onOpenMessage = onOpenMessage,
            onDismiss = { showSearchSheet = false }
        )
    }

    if (showWallpaperSoundSheet && contactSuccess != null) {
        WallpaperSoundSheet(
            isDark = isDark,
            contact = contactSuccess,
            onWallpaperChange = onWallpaperChange,
            onWallpaperPicked = onWallpaperPicked,
            onOpenGalleryJayra = { showGalleryJayra = true },
            onWallpaperFitChange = onWallpaperFitChange,
            onSoundChange = onSoundChange,
            onDismiss = { showWallpaperSoundSheet = false }
        )
    }

    if (showGalleryJayra) {
        PinterestSearchScreen(
            isDark = isDark,
            onBack = { showGalleryJayra = false },
            onUseAsWallpaper = { path ->
                onWallpaperChange(path)
                showGalleryJayra = false
                showWallpaperSoundSheet = false
            }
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

    if (showBirthdaySheet && contactSuccess != null) {
        BirthdayPickerSheet(
            isDark = isDark,
            currentMillis = contactSuccess.birthdayMillis.takeIf { it > 0L },
            privacy = contactSuccess.birthdayPrivacy,
            isSaving = isSavingBirthday,
            onDismiss = { showBirthdaySheet = false },
            onSave = { millis, selectedPrivacy ->
                if (onSaveBirthday(millis, selectedPrivacy)) showBirthdaySheet = false
            }
        )
    }

    if (showVerifySheet && contactSuccess != null) {
        VerifyCodeSheet(
            isDark = isDark,
            fingerprint = fingerprint,
            verifiedByMe = contactSuccess.verified,
            verifiedByPeer = contactSuccess.verifiedByPeer,
            onToggleVerified = onToggleVerified,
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
    titleMaxLines: Int = 1,
    valueColor: Color = secondary,
    showChevron: Boolean = true,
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
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (value.isNotBlank()) {
                IosText(
                    text = value,
                    fontSize = 15.sp,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            if (showChevron) {
                IosIcon(
                    imageVector = IosSymbols.ChevronRight,
                    contentDescription = null,
                    tint = secondary.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp)
                )
            }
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
    onSave: (String) -> Unit
) {
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val labelColor = if (isDark) Color.White else Color.Black
    val cardBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
    var name by remember(contact.id, contact.name) { mutableStateOf(contact.name) }
    val immutableId = contact.jayraId.ifBlank { "—" }
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp)
        ) {
            SheetTitle(if (contact.isSelf) "Edit Profil" else "Edit Nama Kontak", isDark)
            IosText("NAMA TAMPILAN", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = secondary, modifier = Modifier.padding(start = 4.dp, bottom = 5.dp))
            SheetField(
                value = name,
                onValueChange = { name = it.take(80) },
                placeholder = "Nama tampilan",
                isDark = isDark,
                modifier = Modifier.testTag("contact_edit_name_input")
            )
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        IosText("Jayra ID", fontSize = 13.sp, color = secondary)
                        IosText(immutableId, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = labelColor)
                        if (contact.username.isNotBlank()) {
                            IosText("@${contact.username}", fontSize = 13.sp, color = secondary)
                        }
                    }
                    IosIcon(
                        imageVector = IosSymbols.Lock,
                        contentDescription = "Terkunci",
                        tint = secondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                IosText(
                    "Jayra ID dan username bersifat tetap dan tidak dapat diubah dari sini.",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = secondary
                )
            }
            Spacer(Modifier.height(18.dp))
            SheetActionButton(label = "Simpan Perubahan", enabled = name.trim().isNotEmpty()) {
                onSave(name.trim())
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
    chatId: String,
    onOpenMessage: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val accent = if (isDark) IosBlue else Color(0xFF007AFF)
    val chipInactive = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    var tab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var viewerMessage by remember { mutableStateOf<Message?>(null) }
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
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(items, key = { it.id }) { msg ->
                        val preview = EncryptedMediaHelper.formatMediaPreview(msg.text).ifBlank {
                            if (tab == 1) msg.text.take(120) else "Media"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    when (tab) {
                                        0 -> viewerMessage = msg
                                        1 -> {
                                            val url = firstUrl(msg.text)
                                            if (url != null) {
                                                val ok = runCatching {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    context.startActivity(intent)
                                                    true
                                                }.getOrDefault(false)
                                                if (!ok) onOpenMessage(chatId, msg.id)
                                            } else {
                                                onOpenMessage(chatId, msg.id)
                                            }
                                        }
                                        else -> onOpenMessage(chatId, msg.id)
                                    }
                                }
                                .padding(vertical = 9.dp),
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
                                    text = preview,
                                    fontSize = 15.sp,
                                    color = labelColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IosText(
                                    text = (msg.senderName.ifBlank { "Pesan" }) + " • " + msg.timestamp,
                                    fontSize = 12.sp,
                                    color = secondary
                                )
                            }
                            IosIcon(
                                imageVector = IosSymbols.ChevronRight,
                                contentDescription = null,
                                tint = secondary.copy(alpha = 0.7f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(if (isDark) SeparatorDark else Color(0xFFD1D1D6)))
                    }
                }
            }
        }
    }
    viewerMessage?.let { msg ->
        MediaViewerDialog(
            message = msg,
            chatId = chatId,
            isDark = isDark,
            onDismiss = { viewerMessage = null }
        )
    }
}

@Composable
private fun MediaViewerDialog(
    message: Message,
    chatId: String,
    isDark: Boolean,
    onDismiss: () -> Unit
) {
    val payload = remember(message.id) { EncryptedMediaHelper.parseMediaPayload(message.text) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (payload != null) {
                EncryptedMediaBubble(
                    payload = payload,
                    isDark = isDark,
                    chatId = chatId
                )
            } else if (!message.mediaUrl.isNullOrBlank()) {
                AsyncImage(
                    model = message.mediaUrl,
                    contentDescription = "Media",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp)
                )
            } else {
                IosText(
                    text = EncryptedMediaHelper.formatMediaPreview(message.text).ifBlank { "Media tidak tersedia" },
                    color = Color.White,
                    fontSize = 16.sp,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = CupertinoIcons.Default.Xmark,
                    contentDescription = "Tutup",
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun StarredMessagesSheet(
    isDark: Boolean,
    messages: List<Message>,
    chatId: String,
    onToggleStar: (String) -> Unit,
    onOpenMessage: (String, String) -> Unit,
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
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(messages, key = { it.id }) { msg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenMessage(chatId, msg.id)
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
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
                                    text = (msg.senderName.ifBlank { "Pesan" }) + " • " + msg.timestamp,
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
    chatId: String,
    onOpenMessage: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val accent = if (isDark) IosBlue else Color(0xFF007AFF)
    var query by remember { mutableStateOf("") }
    val results = remember(messages, query) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else messages.filter { msg ->
            msg.systemText.isNullOrBlank() && (
                msg.text.contains(q, ignoreCase = true) ||
                    EncryptedMediaHelper.formatMediaPreview(msg.text).contains(q, ignoreCase = true)
                )
        }.takeLast(80).reversed()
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
            if (query.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                IosText(
                    text = "${results.size} hasil",
                    fontSize = 12.sp,
                    color = secondary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            if (query.isNotBlank() && results.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 26.dp), contentAlignment = Alignment.Center) {
                    IosText("Tidak ada hasil", fontSize = 15.sp, color = secondary)
                }
            } else if (results.isNotEmpty()) {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(results, key = { it.id }) { msg ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenMessage(chatId, msg.id)
                                    onDismiss()
                                }
                                .padding(vertical = 9.dp)
                        ) {
                            IosText(
                                text = highlightQuery(
                                    EncryptedMediaHelper.formatMediaPreview(msg.text).ifBlank { msg.text }.take(180),
                                    query,
                                    accent
                                ),
                                fontSize = 15.sp,
                                color = labelColor,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            IosText(
                                text = (msg.senderName.ifBlank { "Pesan" }) + " • " + msg.timestamp,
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

private fun presetColor(name: String): Color? = when (name) {
    "Gelap" -> Color(0xFF0B0B0D)
    "Laut" -> Color(0xFF0A1B2E)
    "Senja" -> Color(0xFF241322)
    "Kertas" -> Color(0xFFEFE7D8)
    "Default" -> null
    else -> null
}

@Composable
private fun WallpaperSoundSheet(
    isDark: Boolean,
    contact: Contact,
    onWallpaperChange: (String) -> Unit,
    onWallpaperPicked: (Uri) -> Boolean,
    onOpenGalleryJayra: () -> Unit = {},
    onWallpaperFitChange: (Boolean) -> Unit,
    onSoundChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val labelColor = if (isDark) Color.White else Color.Black
    val fieldBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)
    val wallpapers = listOf("Default", "Gelap", "Laut", "Senja", "Kertas")
    val sounds = listOf("Default", "Senyap")
    val isCustom = contact.wallpaper.startsWith("/") || contact.wallpaper.startsWith("file:")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onWallpaperPicked(uri)
    }
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            SheetTitle("Wallpaper & Bunyi", isDark)
            // Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color(0xFF0B0B0D) else Color(0xFFF2F2F7))
                    .border(0.5.dp, if (isDark) SeparatorDark else Color(0xFFD1D1D6), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (isCustom) {
                    AsyncImage(
                        model = File(contact.wallpaper.removePrefix("file://")),
                        contentDescription = "Wallpaper",
                        contentScale = if (contact.wallpaperFit) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))
                    )
                } else {
                    val color = presetColor(contact.wallpaper)
                    if (color != null) {
                        Box(Modifier.fillMaxSize().background(color))
                    }
                    IosText(
                        text = contact.wallpaper.ifBlank { "Default" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (color != null && contact.wallpaper != "Kertas") Color.White else labelColor
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            IosText("WALLPAPER", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = secondary)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                wallpapers.forEach { option ->
                    val selected = !isCustom && contact.wallpaper == option
                    val swatch = presetColor(option) ?: if (isDark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onWallpaperChange(option) }
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(swatch)
                                .border(
                                    if (selected) 2.dp else 0.5.dp,
                                    if (selected) IosBlue else secondary.copy(alpha = 0.4f),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (option == "Default") {
                                IosIcon(
                                    imageVector = IosSymbols.Palette,
                                    contentDescription = null,
                                    tint = secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        IosText(option, fontSize = 12.sp, color = if (selected) IosBlue else labelColor)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(fieldBg)
                    .clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                IosText("Pilih Gambar dari Galeri", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = IosBlue)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(fieldBg)
                    .clickable { onOpenGalleryJayra() }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("open_gallery_jayra"),
                contentAlignment = Alignment.Center
            ) {
                IosText("Cari di Gallery Jayra", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = IosBlue)
            }
            if (isCustom) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onWallpaperFitChange(!contact.wallpaperFit) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        IosText("Isi Penuh Layar", fontSize = 15.sp, color = labelColor)
                        IosText(
                            if (contact.wallpaperFit) "Gambar dipotong agar memenuhi layar" else "Seluruh gambar ditampilkan",
                            fontSize = 12.sp,
                            color = secondary
                        )
                    }
                    IosToggle(
                        checked = contact.wallpaperFit,
                        isDark = isDark,
                        onCheckedChange = onWallpaperFitChange
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            IosText("NADA NOTIFIKASI", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = secondary)
            sounds.forEach { option ->
                SheetOptionRow(label = option, selected = contact.sound == option, isDark = isDark) {
                    onSoundChange(option)
                }
            }
            IosText(
                "Pilih Senyap untuk mematikan suara notifikasi chat ini.",
                fontSize = 12.sp,
                color = secondary,
                lineHeight = 16.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )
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
    val options = listOf(
        "Mati" to "Tidak ada pesan yang dihapus otomatis",
        "24 Jam" to "Pesan baru hilang setelah 24 jam",
        "7 Hari" to "Pesan baru hilang setelah 7 hari",
        "90 Hari" to "Pesan baru hilang setelah 90 hari"
    )
    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            SheetTitle("Pesan Sementara", isDark)
            IosText(
                "Pengaturan ini berlaku untuk kedua peserta di chat ini. Pesan baru akan hilang otomatis setelah durasi yang dipilih.",
                fontSize = 13.sp,
                color = secondary,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            options.forEach { (option, description) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(option) }
                        .padding(vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IosText(
                            option,
                            fontSize = 16.sp,
                            color = if (isDark) Color.White else Color.Black,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected == option) {
                            IosIcon(
                                imageVector = IosSymbols.Checkmark,
                                contentDescription = "Dipilih",
                                tint = if (isDark) IosBlue else Color(0xFF007AFF),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IosText(description, fontSize = 12.sp, color = secondary)
                }
            }
        }
    }
}

@Composable
private fun BirthdayPickerSheet(
    isDark: Boolean,
    currentMillis: Long?,
    privacy: String,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long?, String) -> Unit
) {
    val labelColor = if (isDark) Color.White else Color.Black
    val secondary = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    val accent = if (isDark) IosBlue else Color(0xFF007AFF)
    val cal = remember(currentMillis) {
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            if (currentMillis != null && currentMillis > 0) timeInMillis = currentMillis
            else set(2000, Calendar.JANUARY, 1)
        }
    }
    var day by remember(currentMillis) { mutableIntStateOf(cal.get(Calendar.DAY_OF_MONTH)) }
    var month by remember(currentMillis) { mutableIntStateOf(cal.get(Calendar.MONTH)) }
    var year by remember(currentMillis) { mutableIntStateOf(cal.get(Calendar.YEAR)) }
    var selectedPrivacy by remember(privacy, currentMillis) { mutableStateOf(privacy.ifBlank { "Kontak Saya" }) }
    val years = remember { (1940..2015).toList() }
    val days = remember(month, year) {
        val max = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(year, month, 1)
        }.getActualMaximum(Calendar.DAY_OF_MONTH)
        (1..max).toList()
    }
    val privacyOptions = listOf(
        "Semua Orang" to "Siapa pun yang membuka profil Anda dapat melihat ulang tahun",
        "Kontak Saya" to "Hanya kontak Anda yang dapat melihat ulang tahun",
        "Hanya Saya" to "Ulang tahun disembunyikan dari orang lain"
    )

    IosBottomSheet(visible = true, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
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
                        text = if (isSaving) "Menyimpan..." else "Simpan",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        modifier = Modifier.clickable(enabled = !isSaving) {
                            val millis = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                set(year, month, 1, 0, 0, 0)
                                set(Calendar.DAY_OF_MONTH, day.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            onSave(millis, selectedPrivacy)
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
                    items = MonthNames,
                    selectedIndex = month.coerceIn(0, MonthNames.lastIndex),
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
            Spacer(Modifier.height(12.dp))
            IosText("SIAPA YANG DAPAT MELIHAT", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = secondary)
            privacyOptions.forEach { (option, description) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedPrivacy = option }
                        .padding(vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IosText(option, fontSize = 15.sp, color = labelColor, modifier = Modifier.weight(1f))
                        if (selectedPrivacy == option) {
                            IosIcon(
                                imageVector = IosSymbols.Checkmark,
                                contentDescription = "Dipilih",
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IosText(description, fontSize = 12.sp, color = secondary)
                }
            }
            if (currentMillis != null && currentMillis > 0) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clickable(enabled = !isSaving) { onSave(null, selectedPrivacy) },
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
    verifiedByMe: Boolean,
    verifiedByPeer: Boolean,
    onToggleVerified: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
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
                modifier = Modifier.size(56.dp).clip(CircleShape).background(
                    (if (verifiedByMe && verifiedByPeer) IosGreen else IosBlue).copy(alpha = 0.16f)
                ),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = IosSymbols.ShieldCheck,
                    contentDescription = null,
                    tint = if (verifiedByMe && verifiedByPeer) IosGreen else IosBlue,
                    modifier = Modifier.size(27.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            IosText("Nomor Keamanan", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = labelColor)
            Spacer(Modifier.height(8.dp))
            IosText(
                "Bandingkan nomor ini dengan yang tampil di perangkat kontak Anda. Jika sama, obrolan ini terverifikasi end-to-end.",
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
                IosText("NOMOR KEAMANAN (60 DIGIT)", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = secondary)
                Spacer(Modifier.height(6.dp))
                IosText(
                    text = fingerprint.ifBlank { "Nomor keamanan belum tersedia. Pastikan kunci enkripsi sudah tersinkron." },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (fingerprint.isBlank()) secondary else labelColor,
                    lineHeight = 22.sp
                )
                Spacer(Modifier.height(10.dp))
                IosText(
                    text = when {
                        verifiedByMe && verifiedByPeer -> "Terverifikasi di kedua perangkat"
                        verifiedByMe -> "Anda menandai terverifikasi"
                        verifiedByPeer -> "Kontak menandai terverifikasi"
                        else -> "Belum ditandai terverifikasi"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (verifiedByMe && verifiedByPeer) IosGreen else secondary
                )
            }
            Spacer(Modifier.height(14.dp))
            SheetActionButton(
                label = if (verifiedByMe) "Hapus Status Terverifikasi" else "Tandai Terverifikasi",
                enabled = fingerprint.isNotBlank(),
                destructive = verifiedByMe,
                onClick = onToggleVerified
            )
            Spacer(Modifier.height(8.dp))
            SheetActionButton(
                label = if (copied) "Nomor Tersalin" else "Salin Nomor Keamanan",
                enabled = fingerprint.isNotBlank(),
                onClick = {
                    SecurityRepository.copyToClipboard(context, "Jayra safety number", fingerprint)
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
                    username = "elenap",
                    bio = "Suka kopi dan senja.",
                    jayraId = "12345678",
                    isMuted = true,
                    saveToCamera = false,
                    disappearingDuration = "7 Hari",
                    birthdayMillis = 631152000000L
                )
            ),
            messages = emptyList(),
            peerUid = "elena_p",
            jayraId = "12345678",
            fingerprint = "12 34 56 78 90 12 34 56 78 90 12 34 56 78 90 12 34 56 78 90 12 34 56 78 90 12 34 56 78 90",
            onBack = {},
            onMuteToggle = {},
            onSaveToCameraToggle = {},
            onRetry = {}
        )
    }
}
