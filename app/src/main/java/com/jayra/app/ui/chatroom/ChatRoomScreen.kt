package com.jayra.app.ui.chatroom
import com.jayra.app.ui.ios.iosRubberBandOverscroll
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosPullDownMenu
import com.jayra.app.ui.ios.IosMenuItem
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosBottomSheet
import com.jayra.app.ui.ios.IosActionSheet
import com.jayra.app.ui.ios.IosActionSheetItemData
import com.jayra.app.ui.ios.IosAlertDialog
import androidx.compose.foundation.border

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import io.github.alexzhirkevich.cupertino.CupertinoActivityIndicator
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jayra.app.model.Chat
import com.jayra.app.model.ChatTopic
import com.jayra.app.model.Contact
import com.jayra.app.model.Message
import com.jayra.app.model.MessageStatus
import com.jayra.app.model.Reaction
import com.jayra.app.model.RichTextEditorConfig
import com.jayra.app.model.RichTextFormatOption
import com.jayra.app.model.ChatRoomUiState
import com.jayra.app.security.SecurityRepository
import com.jayra.app.ui.theme.JayraBlue
import com.jayra.app.ui.theme.JayraDarkChatBg
import com.jayra.app.ui.theme.JayraDarkTopBar
import com.jayra.app.ui.theme.JayraLightChatBg
import com.jayra.app.ui.theme.JayraLightTopBar
import com.jayra.app.ui.theme.JayraOrange
import com.jayra.app.ui.theme.JayraSearchDark
import com.jayra.app.ui.theme.JayraStatusOnline
import com.jayra.app.ui.theme.JayraSubtext
import com.jayra.app.ui.theme.JayraSuccessGreen
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.ui.viewmodel.ChatRoomViewModel
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.util.MarkdownParser
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.graphics.Brush
import com.jayra.app.util.glassSurface
import com.jayra.app.util.glassSurfaceV2
import com.jayra.app.util.GlassEffectPrefs
import com.jayra.app.ui.theme.LiquidGlassSpecV2
import com.jayra.app.ui.theme.iosBounceClickable

private fun android.content.Context.findActivitySafe(): android.app.Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun ChatRoomScreen(
    chatId: String,
    initialMessageId: String? = null,
    onBack: () -> Unit,
    onContactInfoClick: (String) -> Unit,
    onCall: (String) -> Unit = {},
    onVideo: (String) -> Unit = {},
    onNavigateToCreatePoll: (String) -> Unit = {},
    onNavigateToCreateChecklist: (String) -> Unit = {},
    onNavigateToVoiceTrimmer: (String) -> Unit = {},
    onNavigateToContact: (String) -> Unit = {},
    onForwardMessage: (String, String) -> Unit = { _, _ -> },
    onOpenAssistant: () -> Unit = {},
    viewModel: ChatRoomViewModel = viewModel()
) {
    BackHandler { onBack() }

    LaunchedEffect(chatId) {
        viewModel.initChat(chatId)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sendError by viewModel.sendError.collectAsStateWithLifecycle()
    var outerToastText by remember { mutableStateOf<String?>(null) }
    val outerIsDark = androidx.compose.foundation.isSystemInDarkTheme()
    LaunchedEffect(sendError) {
        val message = sendError
        if (!message.isNullOrBlank()) {
            outerToastText = "Gagal Kirim: $message"
            viewModel.consumeSendError()
        }
    }
    val editorValue by viewModel.editorValue.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val editorConfig by viewModel.editorConfig.collectAsStateWithLifecycle()
    val currentChat by viewModel.currentChat.collectAsStateWithLifecycle()
    val topics by viewModel.topics.collectAsStateWithLifecycle()
    val selectedTopicId by viewModel.selectedTopicId.collectAsStateWithLifecycle()
    val peerStatus by viewModel.peerStatus.collectAsStateWithLifecycle()
    val isLoadingOlderMessages by viewModel.isLoadingOlderMessages.collectAsStateWithLifecycle()
    val hasOlderMessages by viewModel.hasOlderMessages.collectAsStateWithLifecycle()
    val isChatMuted by viewModel.isChatMuted.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val pinAlert by viewModel.pinAlert.collectAsStateWithLifecycle()
    val starredIds by viewModel.starredIds.collectAsStateWithLifecycle()
    val chatPolicy by viewModel.chatPolicy.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize()) {
    ChatRoomContent(
        chatId = chatId,
        initialMessageId = initialMessageId,
        screenCaptureBlocker = chatPolicy.screenCaptureBlocker,
        uiState = uiState,
        currentChat = currentChat,
        topics = topics,
        selectedTopicId = selectedTopicId,
        onSelectTopic = viewModel::onSelectTopic,
        editorValue = editorValue,
        editorConfig = editorConfig,
        onEditorValueChange = viewModel::onEditorValueChange,
        onApplyFormat = viewModel::onApplyFormat,
        onBack = onBack,
        onContactInfoClick = { onContactInfoClick(chatId) },
        onCall = onCall,
        onVideo = onVideo,
        onSendMessage = viewModel::onSendMessage,
        onSendVoiceNote = viewModel::onSendVoiceNote,
        onRetrySend = viewModel::onRetrySend,
        onReaction = viewModel::onReaction,
        onToggleChecklistItem = viewModel::onToggleChecklistItem,
        onReply = viewModel::onReply,
        onDelete = viewModel::onDelete,
        onDeleteConfirmed = viewModel::deleteMessageConfirmed,
        onUndoDelete = viewModel::onUndoDelete,
        onEditMessage = viewModel::onEditMessage,
        onPinMessage = { msg, hours -> viewModel.onPinMessage(msg, hours) },
        onClearChat = viewModel::clearChat,
        starredIds = starredIds,
        onToggleStar = viewModel::toggleStarMessage,
        onToggleMute = viewModel::toggleMute,
        isMuted = isChatMuted,
        searchState = searchState,
        onOpenSearch = viewModel::openSearch,
        onCloseSearch = viewModel::closeSearch,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onSearchNext = viewModel::nextSearchResult,
        onSearchPrev = viewModel::prevSearchResult,
        onSelectSearchResult = viewModel::selectSearchResult,
        pinAlert = pinAlert,
        onDismissPinAlert = viewModel::consumePinAlert,
        editingMessage = editingMessage,
        onCancelEdit = viewModel::cancelEditMessage,
        onSaveEdit = viewModel::saveEditMessage,
        onNavigateToCreatePoll = onNavigateToCreatePoll,
        onNavigateToCreateChecklist = onNavigateToCreateChecklist,
        onNavigateToVoiceTrimmer = onNavigateToVoiceTrimmer,
        onNavigateToContact = onNavigateToContact,
        onForwardMessage = onForwardMessage,
        onOpenAssistant = onOpenAssistant,
        onSeedDemo = { viewModel.seedDemoMessages() },
        chatViewModel = viewModel,
        onLoadOlderMessages = viewModel::loadOlderMessages,
        isLoadingOlderMessages = isLoadingOlderMessages,
        hasOlderMessages = hasOlderMessages,
        peerStatus = peerStatus
    )
        com.jayra.app.ui.ios.IosToastBanner(
            message = outerToastText,
            isError = true,
            isDark = outerIsDark,
            onDismiss = { outerToastText = null }
        )
    }
}
@Composable
fun ChatRoomContent(
    chatId: String,
    uiState: ChatRoomUiState,
    chatViewModel: ChatRoomViewModel? = null,
    onBack: () -> Unit,
    initialMessageId: String? = null,
    screenCaptureBlocker: Boolean = false,
    onContactInfoClick: () -> Unit,
    onCall: (String) -> Unit = {},
    onVideo: (String) -> Unit = {},
    onSendMessage: (String) -> Unit,
    onSendVoiceNote: ((String, Long, List<Float>) -> Unit)? = null,
    onRetrySend: (String) -> Unit = {},
    onReaction: (String, String) -> Unit,
    onReply: (Message?) -> Unit,
    onDelete: (String, Boolean) -> Unit,
    onDeleteConfirmed: suspend (String, Boolean) -> Boolean = { _, _ -> false },
    onUndoDelete: (String, Boolean) -> Unit = { _, _ -> },
    currentChat: Chat? = null,
    topics: List<ChatTopic> = ChatTopic.DEFAULT_TOPICS,
    selectedTopicId: String = ChatTopic.GENERAL_TOPIC_ID,
    onSelectTopic: (String) -> Unit = {},
    editorValue: TextFieldValue? = null,
    editorConfig: RichTextEditorConfig = RichTextEditorConfig(),
    onEditorValueChange: ((TextFieldValue) -> Unit)? = null,
    onApplyFormat: ((RichTextFormatOption) -> Unit)? = null,
    onToggleChecklistItem: (String, String) -> Unit = { _, _ -> },
    onEditMessage: (com.jayra.app.model.Message) -> Unit = {},
    onPinMessage: (com.jayra.app.model.Message, Long) -> Unit = { _, _ -> },
    onClearChat: () -> Unit = {},
    starredIds: Set<String> = emptySet(),
    onToggleStar: (String) -> Unit = {},
    onToggleMute: () -> Unit = {},
    isMuted: Boolean = false,
    searchState: ChatRoomViewModel.ChatSearchState = ChatRoomViewModel.ChatSearchState(),
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSearchNext: () -> Unit = {},
    onSearchPrev: () -> Unit = {},
    onSelectSearchResult: (Int) -> Unit = {},
    pinAlert: String? = null,
    onDismissPinAlert: () -> Unit = {},
    editingMessage: com.jayra.app.model.Message? = null,
    onCancelEdit: () -> Unit = {},
    onSaveEdit: () -> Unit = {},
    onNavigateToCreatePoll: (String) -> Unit = {},
    onNavigateToCreateChecklist: (String) -> Unit = {},
    onNavigateToVoiceTrimmer: (String) -> Unit = {},
    onNavigateToContact: (String) -> Unit = {},
    onForwardMessage: (String, String) -> Unit = { _, _ -> },
    onOpenAssistant: () -> Unit = {},
    onSeedDemo: () -> Unit = {},
    onLoadOlderMessages: () -> Unit = {},
    isLoadingOlderMessages: Boolean = false,
    hasOlderMessages: Boolean = false,
    peerStatus: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val topBarBg = if (isDark) Color(0xFF0E0E11) else Color(0xFFF7F7FA)
    val contactPrefs by remember(chatId) {
        com.jayra.app.di.AppModule.contactRepository.observeContact(chatId)
    }.collectAsState(initial = Contact(id = chatId))
    val wallpaperBg: Color? = when (contactPrefs.wallpaper) {
        "Gelap" -> Color(0xFF0B0B0D)
        "Laut" -> Color(0xFF0A1B2E)
        "Senja" -> Color(0xFF241322)
        "Kertas" -> Color(0xFFEFE7D8)
        else -> null
    }
    val chatBg = wallpaperBg ?: if (isDark) Color(0xFF000000) else Color(0xFFF2F2F7)
    val customWallpaperPath = remember(contactPrefs.wallpaper) {
        val w = contactPrefs.wallpaper
        if (w.startsWith("/") || w.startsWith("file:")) w.removePrefix("file://") else null
    }
    val overWallpaper = customWallpaperPath != null
    val headerForeground = if (overWallpaper) Color.White else if (isDark) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    // Adaptive local scrims: wallpaper stays visible, but text/icons sit on a
    // thin dark glass pill so light wallpapers remain readable.
    val headerGlassScrim = if (overWallpaper) {
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.34f))
            .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    } else Modifier
    val headerIconScrim = if (overWallpaper) {
        Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.28f))
            .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
    } else Modifier
    DisposableEffect(screenCaptureBlocker) {
        val activity = context.findActivitySafe()
        if (activity != null) {
            if (screenCaptureBlocker) {
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    val chatGlassTier = remember(GlassEffectPrefs.enabledState.value) {
        GlassEffectPrefs.resolveTier()
    }
    val chatGlassSpec = remember(chatGlassTier, isDark) {
        LiquidGlassSpecV2.forTier(chatGlassTier, isDark)
    }

    var fallbackEditorValue by remember { mutableStateOf(TextFieldValue("")) }
    val activeEditorValue = editorValue ?: fallbackEditorValue
    val handleEditorChange: (TextFieldValue) -> Unit = onEditorValueChange ?: { updated ->
        fallbackEditorValue = updated
    }
    val handleApplyFormat: (RichTextFormatOption) -> Unit = onApplyFormat ?: { option ->
        fallbackEditorValue = MarkdownParser.applyFormatting(fallbackEditorValue, option)
    }

    var showTopMenu by remember { mutableStateOf(false) }
    var showE2EESheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var deleteConfirmTarget by remember { mutableStateOf<Message?>(null) }
    var undoDeleteState by remember { mutableStateOf<Pair<Message, Boolean>?>(null) }
    LaunchedEffect(undoDeleteState) {
        val current = undoDeleteState
        if (current != null) {
            kotlinx.coroutines.delay(5000L)
            if (undoDeleteState == current) undoDeleteState = null
        }
    }
    var pinDurationTarget by remember { mutableStateOf<Message?>(null) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var mediaSheetTab by remember { mutableStateOf(0) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    var currentPinIndex by remember { mutableStateOf(0) }
    var uiClock by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            uiClock = System.currentTimeMillis()
        }
    }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showIosMediaPicker by remember { mutableStateOf(false) }
    var localIsUploadingMedia by remember { mutableStateOf(false) }
    var localUploadStage by remember { mutableStateOf("Menyiapkan...") }
    var localUploadPercent by remember { mutableStateOf(-1) }
    var pendingMediaUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingMediaType by remember { mutableStateOf<String?>(null) }
    var pendingVoicePath by remember { mutableStateOf<String?>(null) }
    var pendingVoiceDurationMs by remember { mutableStateOf(0L) }
    var pendingVoiceWaveform by remember { mutableStateOf<List<Float>>(emptyList()) }
    val isUploadingMedia = chatViewModel?.isUploadingMedia?.let { it.collectAsStateWithLifecycle().value } ?: localIsUploadingMedia
    val uploadStage = chatViewModel?.uploadStage?.let { it.collectAsStateWithLifecycle().value } ?: localUploadStage
    val uploadPercent = chatViewModel?.uploadPercent?.let { it.collectAsStateWithLifecycle().value } ?: localUploadPercent
    var iosToastText by remember { mutableStateOf<String?>(null) }
    var iosToastError by remember { mutableStateOf(false) }
    val showIosToast: (String, Boolean) -> Unit = { msg, err ->
        iosToastError = err
        iosToastText = msg
    }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }

    var voiceRecorder by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var voiceFile by remember { mutableStateOf<java.io.File?>(null) }
    var isVoiceRecording by remember { mutableStateOf(false) }
    var isVoiceLocked by remember { mutableStateOf(false) }
    var voiceStartElapsedMs by remember { mutableStateOf(0L) }
    var voiceDurationMs by remember { mutableStateOf(0L) }
    val voiceWaveSamples = remember { mutableListOf<Float>() }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showIosToast("Izin mikrofon aktif. Tahan tombol mic untuk merekam.", false)
        } else {
            showIosToast("Izin mikrofon diperlukan untuk merekam pesan suara.", true)
        }
    }

    LaunchedEffect(isVoiceRecording) {
        if (!isVoiceRecording) return@LaunchedEffect
        while (isVoiceRecording) {
            voiceDurationMs = (android.os.SystemClock.elapsedRealtime() - voiceStartElapsedMs).coerceAtLeast(0L)
            val amp = runCatching { voiceRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            if (amp > 0) {
                voiceWaveSamples.add((amp / 32767f).coerceIn(0.08f, 1.0f))
            }
            kotlinx.coroutines.delay(80L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder?.let { r ->
                runCatching { r.stop() }
                runCatching { r.release() }
            }
            voiceRecorder = null
            voiceFile?.delete()
            voiceFile = null
            pendingVoicePath?.let { path -> runCatching { java.io.File(path).delete() } }
            pendingVoicePath = null
        }
    }

    val startVoiceRecording: () -> Boolean = {
        if (isVoiceRecording) {
            true
        } else if (
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            false
        } else {
            val dir = java.io.File(context.cacheDir, "voice_notes").apply { mkdirs() }
            val outFile = java.io.File(dir, "vn_${System.currentTimeMillis()}.m4a")
            var recorder: android.media.MediaRecorder? = null
            try {
                val r = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    android.media.MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    android.media.MediaRecorder()
                }
                recorder = r
                r.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(64_000)
                r.setAudioSamplingRate(44_100)
                r.setOutputFile(outFile.absolutePath)
                r.prepare()
                r.start()
                voiceRecorder = r
                voiceFile = outFile
                voiceWaveSamples.clear()
                voiceStartElapsedMs = android.os.SystemClock.elapsedRealtime()
                voiceDurationMs = 0L
                isVoiceLocked = false
                isVoiceRecording = true
                true
            } catch (e: Exception) {
                runCatching { recorder?.release() }
                outFile.delete()
                showIosToast("Gagal mulai merekam: ${e.message ?: "error"}", true)
                false
            }
        }
    }

    val finishVoiceRecording: (Boolean) -> Boolean = { send ->
        val recorder = voiceRecorder
        val file = voiceFile
        val elapsed = (android.os.SystemClock.elapsedRealtime() - voiceStartElapsedMs).coerceAtLeast(voiceDurationMs)
        voiceRecorder = null
        voiceFile = null
        isVoiceRecording = false
        isVoiceLocked = false
        voiceDurationMs = 0L
        val stopOk = if (recorder != null) {
            val ok = runCatching { recorder.stop() }.isSuccess
            runCatching { recorder.release() }
            ok
        } else {
            false
        }
        val rawWave = voiceWaveSamples.toList()
        voiceWaveSamples.clear()
        if (send && stopOk && elapsed >= 500L && file != null && file.exists() && file.length() > 0L) {
            val wave = if (rawWave.size <= 48) {
                rawWave
            } else {
                List(48) { idx ->
                    val st = idx * rawWave.size / 48
                    val en = ((idx + 1) * rawWave.size / 48).coerceAtLeast(st + 1)
                    rawWave.subList(st, en.coerceAtMost(rawWave.size)).maxOrNull() ?: 0.3f
                }
            }
            // Show a preview card first; the send button confirms and uploads.
            pendingVoicePath?.let { old -> runCatching { java.io.File(old).delete() } }
            pendingVoicePath = file.absolutePath
            pendingVoiceDurationMs = elapsed
            pendingVoiceWaveform = wave
            true
        } else {
            file?.delete()
            if (send && elapsed < 500L) {
                showIosToast("Tahan lebih lama untuk merekam pesan suara", false)
            }
            false
        }
    }
    val sendMediaUri: (android.net.Uri, String) -> Unit = { uri, mediaType ->
        val maxBytes = EncryptedMediaHelper.maxBytesForType(mediaType)
        val sizeBytes = runCatching {
            context.contentResolver.query(
                uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null
            )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L } ?: -1L
        }.getOrDefault(-1L)
        if (sizeBytes > maxBytes) {
            val limitLabel = EncryptedMediaHelper.formatFileSize(maxBytes)
            val msg = when (mediaType) {
                "image" -> "Ukuran foto maksimal $limitLabel"
                "video" -> "Ukuran video maksimal $limitLabel"
                "audio" -> "Ukuran audio maksimal $limitLabel"
                else -> "Ukuran file maksimal $limitLabel"
            }
            showIosToast(msg, true)
        } else {
            // Preview sebelum kirim: simpan media pending, tampilkan preview dengan tombol X.
            pendingMediaUri = uri
            pendingMediaType = mediaType
            showAttachmentSheet = false
            showIosMediaPicker = false
        }
    }
    val sendPendingMedia: (android.net.Uri, String) -> Unit = { uri, mediaType ->
        if (chatViewModel != null) {
            chatViewModel.uploadMedia(context, uri, mediaType) { result ->
                when (result) {
                    is com.jayra.app.security.MediaUploadResult.Success -> onSendMessage(result.payloadJson)
                    is com.jayra.app.security.MediaUploadResult.Error -> {
                        showIosToast(result.message, true)
                    }
                }
            }
        } else {
            scope.launch {
                localIsUploadingMedia = true
                localUploadStage = "Menyiapkan..."
                localUploadPercent = 0
                val result = try {
                    EncryptedMediaHelper.encryptAndUploadAttachmentWithResult(
                        context = context,
                        uri = uri,
                        type = mediaType,
                        onProgress = { stage, pct ->
                            mainHandler.post {
                                localUploadStage = stage
                                localUploadPercent = pct
                            }
                        }
                    )
                } finally {
                    localIsUploadingMedia = false
                    localUploadPercent = -1
                }
                when (result) {
                    is com.jayra.app.security.MediaUploadResult.Success -> onSendMessage(result.payloadJson)
                    is com.jayra.app.security.MediaUploadResult.Error -> {
                        showIosToast(result.message, true)
                    }
                }
            }
        }
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: ""
            sendMediaUri(uri, if (mime.startsWith("video/")) "video" else "image")
        }
    }
    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: android.net.Uri? ->
        if (uri != null) sendMediaUri(uri, "file")
    }
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: android.net.Uri? ->
        if (uri != null) sendMediaUri(uri, "audio")
    }
    var reactionDetail by remember { mutableStateOf<Pair<Message, String>?>(null) }
    val listState = rememberLazyListState()
    var initialPositioned by remember(chatId) { mutableStateOf(false) }

    // (Screenshot blocking intentionally disabled: users may capture chats.)
    var pendingOlderAnchor by remember(chatId) {
        mutableStateOf<Triple<Int, Int, Int>?>(null)
    }

    val showScrollToBottom by remember {
        derivedStateOf {
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems == 0) false
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible < totalItems - 2
            }
        }
    }

    LaunchedEffect(chatId, uiState is ChatRoomUiState.Success, uiState is ChatRoomUiState.Empty) {
        val success = uiState as? ChatRoomUiState.Success
        if (!initialPositioned && success != null) {
            try {
                val lastItem = success.messages.size + 1 + if (success.isTyping) 1 else 0
                listState.scrollToItem(lastItem.coerceAtLeast(0))
            } finally {
                initialPositioned = true
            }
        } else if (!initialPositioned && uiState is ChatRoomUiState.Empty) {
            initialPositioned = true
        }
    }

    LaunchedEffect(chatId, hasOlderMessages, isLoadingOlderMessages, initialPositioned) {
        if (!initialPositioned) return@LaunchedEffect

        var previousIndex = listState.firstVisibleItemIndex
        var previousOffset = listState.firstVisibleItemScrollOffset

        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val scrollingTowardHistory =
                index < previousIndex || (index == previousIndex && offset < previousOffset)
            previousIndex = index
            previousOffset = offset

            val success = uiState as? ChatRoomUiState.Success
            if (scrollingTowardHistory &&
                index <= 1 &&
                hasOlderMessages &&
                !isLoadingOlderMessages &&
                success != null &&
                pendingOlderAnchor == null
            ) {
                pendingOlderAnchor = Triple(index, offset, success.messages.size)
                onLoadOlderMessages()
            }
        }
    }

    LaunchedEffect(chatId, (uiState as? ChatRoomUiState.Success)?.messages?.size) {
        val success = uiState as? ChatRoomUiState.Success
        val anchor = pendingOlderAnchor
        if (success != null && anchor != null &&
            success.messages.size > anchor.third
        ) {
            val shiftedIndex = anchor.first + success.messages.size - anchor.third
            listState.scrollToItem(
                index = shiftedIndex.coerceAtLeast(0),
                scrollOffset = anchor.second
            )
            pendingOlderAnchor = null
        }
    }

    // Auto-scroll ke bawah saat pesan baru masuk, HANYA jika user sudah di posisi bawah.
    LaunchedEffect(chatId, (uiState as? ChatRoomUiState.Success)?.messages) {
        val success = uiState as? ChatRoomUiState.Success
        if (!initialPositioned || success == null || success.messages.isEmpty()) return@LaunchedEffect
        val totalItems = listState.layoutInfo.totalItemsCount
        if (totalItems == 0) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        val atBottom = lastVisible >= totalItems - 2
        if (atBottom) {
            listState.animateScrollToItem(success.messages.size - 1)
        }
    }

    val contact = (uiState as? ChatRoomUiState.Success)?.contact
    val contactName = currentChat?.name?.takeIf { it.isNotBlank() && it != "Contact" && it != "Chat" }
        ?: contact?.name?.takeIf { it.isNotBlank() && it != "Contact" }
        ?: "Chat"
    val contactStatus = peerStatus.ifBlank {
        contact?.status ?: if (currentChat?.isGroup == true) {
            "${currentChat.participants.size.coerceAtLeast(2)} anggota"
        } else {
            "online"
        }
    }
    val showTopicTabs = currentChat?.isGroup == true && currentChat.hasTopics
    val successMessages = (uiState as? ChatRoomUiState.Success)?.messages.orEmpty()
    val activePins = remember(successMessages, uiClock) {
        successMessages.filter { it.isPinActive(uiClock) }.sortedBy { it.pinnedAt }
    }
    LaunchedEffect(activePins.size) {
        if (activePins.isEmpty()) currentPinIndex = 0
        else if (currentPinIndex > activePins.lastIndex) currentPinIndex = currentPinIndex % activePins.size
    }
    val currentPinned = activePins.getOrNull(currentPinIndex) ?: activePins.firstOrNull()

    fun scrollToMessage(messageId: String, highlight: Boolean) {
        val idx = successMessages.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        scope.launch {
            listState.animateScrollToItem((idx + 1).coerceAtLeast(0))
            if (highlight) {
                highlightedMessageId = messageId
                kotlinx.coroutines.delay(1400L)
                if (highlightedMessageId == messageId) highlightedMessageId = null
            }
        }
    }

    LaunchedEffect(searchState.active, searchState.currentMessageId) {
        val targetId = searchState.currentMessageId ?: return@LaunchedEffect
        if (searchState.active && targetId.isNotBlank()) {
            scrollToMessage(targetId, highlight = true)
        }
    }

    // Jump to a specific message when opened from Starred Messages / Media / Search.
    var initialJumpDone by remember(chatId, initialMessageId) { mutableStateOf(false) }
    LaunchedEffect(chatId, initialMessageId, successMessages.size) {
        if (initialJumpDone) return@LaunchedEffect
        val target = initialMessageId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (successMessages.any { it.id == target }) {
            initialJumpDone = true
            scrollToMessage(target, highlight = true)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(chatBg)) {
        if (customWallpaperPath != null) {
            AsyncImage(
                model = java.io.File(customWallpaperPath),
                contentDescription = "Wallpaper",
                contentScale = if (contactPrefs.wallpaperFit) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
            val iosBlue = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (overWallpaper) {
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.42f),
                                    Color.Black.copy(alpha = 0.14f),
                                    Color.Transparent
                                )
                            )
                        } else {
                            androidx.compose.ui.graphics.SolidColor(
                                Color(if (isDark) 0xFF0E0E11 else 0xFFF7F7FA).copy(alpha = 0.96f)
                            )
                        }
                    )
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(start = 2.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                // Back Button (tap target 48dp)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .then(headerIconScrim)
                        .iosBounceClickable(scaleDown = 0.88f, onClick = onBack)
                        .testTag("chat_room_back"),
                    contentAlignment = Alignment.Center
                ) {
                    IosIcon(
                        imageVector = CupertinoIcons.Default.ChevronBackward,
                        contentDescription = "Back",
                        tint = if (overWallpaper) Color.White else if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF),
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Header Profile Area (Clickable to open Contact Info)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onContactInfoClick)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(headerGlassScrim) {
                    // Avatar 36dp
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(JayraBlue)
                    ) {
                        if (contact?.avatarUrl?.isNotBlank() == true) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(contact.avatarUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = contactName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            IosText(
                                text = contactName.take(1).uppercase(),
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column {
                        IosText(
                            text = contactName,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.3).sp,
                            color = headerForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IosText(
                            text = contactStatus,
                            fontSize = 13.sp,
                            color = if (contactStatus.contains("online", ignoreCase = true)) Color(0xFF34C759) else if (overWallpaper) Color.White.copy(alpha = 0.86f) else if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    }
                }

                // Voice / video actions (real navigation to the existing call flows)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .then(headerIconScrim)
                        .iosBounceClickable(scaleDown = 0.88f) { onCall(chatId) },
                    contentAlignment = Alignment.Center
                ) {
                    IosIcon(
                        imageVector = CupertinoIcons.Default.Phone,
                        contentDescription = "Panggil",
                        tint = if (overWallpaper) Color.White else iosBlue,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .then(headerIconScrim)
                        .iosBounceClickable(scaleDown = 0.88f) { onVideo(chatId) },
                    contentAlignment = Alignment.Center
                ) {
                    IosIcon(
                        imageVector = CupertinoIcons.Default.Video,
                        contentDescription = "Panggil video",
                        tint = if (overWallpaper) Color.White else iosBlue,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Top-right overflow menu (iOS action popover)
                val iosActionTint = if (overWallpaper) Color.White else if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
                Box {
                    Box(modifier = Modifier.size(44.dp).clip(CircleShape).then(headerIconScrim)
                        .iosBounceClickable(scaleDown = 0.88f) { showTopMenu = true }, contentAlignment = Alignment.Center) {
                        IosIcon(
                            imageVector = CupertinoIcons.Default.Ellipsis,
                            contentDescription = "Menu",
                            tint = iosActionTint,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IosPullDownMenu(
                        expanded = showTopMenu,
                        onDismissRequest = { showTopMenu = false },
                        items = listOf(
                            IosMenuItem(
                                label = "Info Kontak",
                                icon = IosSymbols.InfoCircle,
                                onClick = { showTopMenu = false; onContactInfoClick() }
                            ),
                            IosMenuItem(
                                label = "Cari di Chat",
                                icon = IosSymbols.Search,
                                onClick = { showTopMenu = false; onOpenSearch() }
                            ),
                            IosMenuItem(
                                label = "Media, Tautan, dan Dokumen",
                                icon = IosSymbols.Photo,
                                onClick = { showTopMenu = false; showMediaSheet = true }
                            ),
                            IosMenuItem(
                                label = if (isMuted) "Aktifkan Notifikasi" else "Bisukan Notifikasi",
                                icon = if (isMuted) IosSymbols.Bell else IosSymbols.BellSlash,
                                onClick = { showTopMenu = false; onToggleMute() }
                            ),
                            IosMenuItem(
                                label = "Info Enkripsi",
                                icon = IosSymbols.ShieldCheck,
                                onClick = { showTopMenu = false; showE2EESheet = true }
                            ),
                            IosMenuItem(
                                label = "Bersihkan Riwayat",
                                icon = IosSymbols.Trash,
                                isDestructive = true,
                                onClick = { showTopMenu = false; showClearConfirm = true }
                            )
                        ),
                        alignment = Alignment.TopEnd
                    )
                }
                }

                if (searchState.active) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Color(0xFF1C1C1E) else Color(0xFFE5E5EA))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosIcon(
                            imageVector = IosSymbols.Search,
                            contentDescription = null,
                            tint = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.foundation.text.BasicTextField(
                            value = searchState.query,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(iosBlue),
                            textStyle = TextStyle(
                                fontFamily = com.jayra.app.ui.theme.SFProFontFamily,
                                color = headerForeground,
                                fontSize = 16.sp
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        if (searchState.query.isBlank()) {
                            IosText(
                                text = "Cari di chat",
                                fontSize = 16.sp,
                                color = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
                            )
                        }
                        IosText(
                            text = if (searchState.total > 0) "${searchState.currentIndex + 1}/${searchState.total}" else "0/0",
                            fontSize = 13.sp,
                            color = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73),
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        Box(
                            modifier = Modifier.size(30.dp).clip(CircleShape).clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null
                            ) { onSearchPrev() },
                            contentAlignment = Alignment.Center
                        ) {
                            IosIcon(CupertinoIcons.Default.ChevronUp, "Sebelumnya", tint = iosBlue, modifier = Modifier.size(17.dp))
                        }
                        Box(
                            modifier = Modifier.size(30.dp).clip(CircleShape).clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null
                            ) { onSearchNext() },
                            contentAlignment = Alignment.Center
                        ) {
                            IosIcon(CupertinoIcons.Default.ChevronDown, "Berikutnya", tint = iosBlue, modifier = Modifier.size(17.dp))
                        }
                        Box(
                            modifier = Modifier.size(30.dp).clip(CircleShape).clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null
                            ) { onCloseSearch() },
                            contentAlignment = Alignment.Center
                        ) {
                            IosIcon(CupertinoIcons.Default.Xmark, "Tutup pencarian", tint = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73), modifier = Modifier.size(15.dp))
                        }
                    }
                    if (searchState.query.isNotBlank()) {
                        val searchResults = remember(searchState.resultIds, successMessages) {
                            val byId = successMessages.associateBy { it.id }
                            searchState.resultIds.mapNotNull { id -> byId[id] }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.97f) else Color.White.copy(alpha = 0.97f))
                                .border(0.5.dp, if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6), RoundedCornerShape(14.dp))
                                .heightIn(max = 280.dp)
                        ) {
                            if (searchResults.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    IosText(
                                        text = "Tidak ada hasil",
                                        fontSize = 14.sp,
                                        color = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
                                    )
                                }
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                    items(searchResults.size) { index ->
                                        val msg = searchResults[index]
                                        val selected = searchState.currentMessageId == msg.id
                                        val snippet = EncryptedMediaHelper.formatMediaPreview(msg.text).ifBlank { msg.text }
                                        val q = searchState.query.trim()
                                        val annotated = remember(msg.id, q) {
                                            if (q.isEmpty()) AnnotatedString(snippet.take(140))
                                            else buildAnnotatedString {
                                                val lower = snippet.lowercase()
                                                val needle = q.lowercase()
                                                var start = 0
                                                while (true) {
                                                    val hit = lower.indexOf(needle, start)
                                                    if (hit < 0) {
                                                        append(snippet.substring(start.coerceAtMost(snippet.length)))
                                                        break
                                                    }
                                                    append(snippet.substring(start, hit))
                                                    withStyle(SpanStyle(color = iosBlue, fontWeight = FontWeight.Bold)) {
                                                        append(snippet.substring(hit, (hit + q.length).coerceAtMost(snippet.length)))
                                                    }
                                                    start = hit + q.length
                                                    if (start >= snippet.length) break
                                                }
                                            }
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(if (selected) iosBlue.copy(alpha = 0.12f) else Color.Transparent)
                                                .clickable {
                                                    onSelectSearchResult(index)
                                                    scrollToMessage(msg.id, highlight = true)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                        ) {
                                            BasicText(
                                                text = annotated,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                style = TextStyle(
                                                    fontFamily = com.jayra.app.ui.theme.SFProFontFamily,
                                                    color = headerForeground,
                                                    fontSize = 14.sp,
                                                    lineHeight = 19.sp
                                                )
                                            )
                                            IosText(
                                                text = (msg.senderName.ifBlank { "Pesan" }) + " • " + msg.timestamp,
                                                fontSize = 11.sp,
                                                color = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
                                            )
                                        }
                                        if (index < searchResults.lastIndex) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 12.dp)
                                                    .height(0.5.dp)
                                                    .background(if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Fase 22.3: Topic Tabs jika chat.isGroup && chat.hasTopics == true
                if (showTopicTabs && topics.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(topBarBg)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("chat_topic_tabs"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        topics.forEach { topic ->
                            val isSelected = topic.id == selectedTopicId
                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(17.dp))
                                    .background(
                                        if (isSelected) headerForeground.copy(alpha = 0.22f)
                                        else headerForeground.copy(alpha = 0.08f)
                                    )
                                    .clickable(
                                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                        indication = null,
                                        onClick = { onSelectTopic(topic.id) }
                                    )
                                    .padding(horizontal = 14.dp)
                                    .testTag("topic_tab_${topic.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                IosText(
                                    text = "# ${topic.title}",
                                    color = if (isSelected) headerForeground else headerForeground.copy(alpha = 0.72f),
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Multi-pin banner (max 4) placed directly beneath header so it never overlaps messages.
            val pinnedForBanner = currentPinned
            if (uiState is ChatRoomUiState.Success && pinnedForBanner != null) {
                PinnedMessageBanner(
                    message = pinnedForBanner,
                    currentIndex = currentPinIndex,
                    totalCount = activePins.size,
                    isDark = isDark,
                    onCycleNext = {
                        if (activePins.isNotEmpty()) {
                            val nextIdx = com.jayra.app.model.PinLogic.nextIndex(currentPinIndex, activePins.size)
                            currentPinIndex = nextIdx
                            scrollToMessage(activePins[nextIdx].id, highlight = true)
                        }
                    },
                    onUnpin = { onPinMessage(pinnedForBanner, 0L) }
                )
            }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(if (overWallpaper) Color.Transparent else chatBg)
        ) {
            when (uiState) {
                is ChatRoomUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CupertinoActivityIndicator()
                    }
                }
                is ChatRoomUiState.Empty -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.size(56.dp)) {
                            val w = size.width
                            val h = size.height
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 2.6.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                join = androidx.compose.ui.graphics.StrokeJoin.Round
                            )
                            drawRoundRect(
                                color = JayraSubtext,
                                topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.14f),
                                size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.58f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.18f, w * 0.18f),
                                style = stroke
                            )
                            val tail = androidx.compose.ui.graphics.Path().apply {
                                moveTo(w * 0.28f, h * 0.72f)
                                lineTo(w * 0.22f, h * 0.88f)
                                lineTo(w * 0.44f, h * 0.72f)
                            }
                            drawPath(tail, JayraSubtext, style = stroke)
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        IosText(
                            text = "No messages yet",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = JayraSubtext
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        IosText(
                            text = "Say hi to start the conversation",
                            fontSize = 15.sp,
                            color = JayraSubtext
                        )
                    }
                }
                is ChatRoomUiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        IosText(text = uiState.message, color = JayraSubtext, fontSize = 16.sp)
                    }
                }
                is ChatRoomUiState.Success -> {
                    val myUid = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty() }
                    val peerUid = remember(chatId, currentChat, myUid) {
                        currentChat?.otherUserId?.takeIf { it.isNotBlank() }
                            ?: currentChat?.participants?.firstOrNull { it.isNotBlank() && it != myUid }
                            ?: when {
                            chatId.startsWith("dm_${myUid}_") -> chatId.removePrefix("dm_${myUid}_")
                            chatId.startsWith("dm_") && chatId.endsWith("_$myUid") -> chatId.removePrefix("dm_").removeSuffix("_$myUid")
                            else -> chatId.removePrefix("dm_").split("_").firstOrNull { it.isNotBlank() && it != myUid }.orEmpty()
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .iosRubberBandOverscroll()
                            // Hidden until the initial scroll-to-bottom lands, so
                            // the list never flashes the oldest messages at top.
                            .alpha(if (initialPositioned) 1f else 0f)
                            .padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.Top
                    ) {
                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(com.jayra.app.ui.theme.IOSGray6Dark.copy(alpha = 0.92f))
                                    .clickable { showE2EESheet = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    IosIcon(
                                        imageVector = CupertinoIcons.Default.Lock,
                                        contentDescription = null,
                                        tint = com.jayra.app.ui.theme.IOSYellow,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IosText(
                                        text = "Pesan dan panggilan terenkripsi secara end-to-end. Tidak seorang pun di luar chat ini, termasuk Jayra, yang dapat membaca atau mendengarkannya. Ketuk untuk pelajari selengkapnya.",
                                        fontFamily = com.jayra.app.ui.theme.SFProFontFamily,
                                        fontSize = 12.sp,
                                        color = com.jayra.app.ui.theme.IOSSecondaryLabelDark
                                    )
                                }
                            }
                            DateSeparator(dateText = "Hari Ini")
                        }
                        items(
                            items = uiState.messages,
                            key = { it.id },
                            contentType = { "message_item" }
                        ) { msg ->
                            val isOutgoing = msg.isMine
                            MessageBubble(
                                message = msg,
                                isOutgoing = isOutgoing,
                                onReactionClick = { emoji -> onReaction(msg.id, emoji) },
                                onReplyClick = { onReply(msg) },
                                onDeleteClick = { deleteConfirmTarget = msg },
                                onEditClick = { onEditMessage(msg) },
                                onPinClick = {
                                    if (msg.isPinActive()) onPinMessage(msg, 0L)
                                    else pinDurationTarget = msg
                                },
                                onCopyClick = {
                                    SecurityRepository.copyToClipboard(
                                        context = context,
                                        label = "Jayra message",
                                        text = msg.text
                                    )
                                },
                                isStarred = msg.id in starredIds,
                                onStarClick = { onToggleStar(msg.id) },
                                onForwardClick = { onForwardMessage(chatId, msg.id) },
                                onToggleChecklistItem = { itemId ->
                                    onToggleChecklistItem(msg.id, itemId)
                                },
                                onReactionLongClick = { emoji ->
                                    reactionDetail = msg to emoji
                                },
                                onFailedStatusClick = {
                                    val reason = msg.errorMessage ?: when (msg.status) {
                                        com.jayra.app.model.MessageStatus.FAILED_ENCRYPTION ->
                                            "Gagal mengenkripsi pesan."
                                        com.jayra.app.model.MessageStatus.FAILED_NETWORK ->
                                            "Gagal terhubung ke server."
                                        else -> "Gagal mengirim pesan."
                                    }
                                    showIosToast(reason, true)
                                },
                                onResendClick = { onRetrySend(msg.id) },
                                onSystemMessageClick = { showE2EESheet = true },
                                isSearchHighlighted = searchState.active && searchState.currentMessageId == msg.id,
                                isPinHighlighted = highlightedMessageId == msg.id,
                                onShowToast = showIosToast
                            )
                        }

                        if (uiState.isTyping) {
                            item {
                                TypingIndicatorBubble()
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }

            if (isLoadingOlderMessages) {
                CupertinoActivityIndicator(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .size(20.dp),
                    color = JayraBlue,
                )
            }

            // Scroll to Bottom Floating Action Button
            androidx.compose.animation.AnimatedVisibility(
                visible = showScrollToBottom,
                enter = fadeIn() + slideInVertically(initialOffsetY = { 40 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { 40 }),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .shadow(elevation = 2.dp, shape = CircleShape)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.86f) else Color.White.copy(alpha = 0.92f))
                        .border(0.5.dp, if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6), CircleShape)
                        .clickable {
                            val count = (uiState as? ChatRoomUiState.Success)?.messages?.size ?: 0
                            if (count > 0) {
                                scope.launch { listState.animateScrollToItem(count) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    IosIcon(
                        imageVector = CupertinoIcons.Default.ChevronDown,
                        contentDescription = "Scroll ke bawah",
                        tint = if (isDark) Color(0xFFEBEBF5) else Color(0xFF3C3C43),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

            val replyToMsg = (uiState as? ChatRoomUiState.Success)?.replyTo
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isDark) Color(0xFF0E0E11) else Color(0xFFF7F7FA))
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Column {
                    val pendingUri = pendingMediaUri
                    val pendingVoice = pendingVoicePath
                    if (pendingUri != null || pendingVoice != null) {
                        val pendingType = pendingMediaType.orEmpty()
                        val pendingName = remember(pendingUri) {
                            if (pendingUri == null) "" else runCatching {
                                context.contentResolver.query(
                                    pendingUri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
                                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                            }.getOrNull() ?: "media"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) Color(0xFF1C1C1E) else Color.White)
                                .border(
                                    0.5.dp,
                                    if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6),
                                    RoundedCornerShape(16.dp)
                                )
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when {
                                pendingVoice != null -> {
                                    val wave = pendingVoiceWaveform
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.foundation.Canvas(modifier = Modifier.size(width = 44.dp, height = 24.dp)) {
                                            val bars = if (wave.isEmpty()) List(16) { 0.4f } else wave.take(24)
                                            val gap = size.width / (bars.size * 2f)
                                            bars.forEachIndexed { i, amp ->
                                                val h = (amp.coerceIn(0.12f, 1f)) * size.height
                                                drawRoundRect(
                                                    color = Color(0xFF0A84FF),
                                                    topLeft = androidx.compose.ui.geometry.Offset(i * gap * 2f + gap, (size.height - h) / 2f),
                                                    size = androidx.compose.ui.geometry.Size(gap, h),
                                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(gap / 2f, gap / 2f)
                                                )
                                            }
                                        }
                                    }
                                }
                                pendingType == "image" || pendingType == "video" -> {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    ) {
                                        coil.compose.AsyncImage(
                                            model = pendingUri,
                                            contentDescription = pendingType,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (pendingType == "video") {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .align(Alignment.Center)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.55f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                com.jayra.app.ui.ios.IosGlyphIcon(
                                                    com.jayra.app.ui.ios.IosGlyph.PLAY,
                                                    Color.White,
                                                    Modifier.size(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                pendingType == "audio" -> {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF0A84FF).copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        com.jayra.app.ui.ios.IosGlyphIcon(
                                            com.jayra.app.ui.ios.IosGlyph.PLAY,
                                            Color(0xFF0A84FF),
                                            Modifier.size(20.dp)
                                        )
                                    }
                                }
                                else -> {
                                    PendingDocBadge(isDark = isDark, modifier = Modifier.size(56.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                IosText(
                                    text = if (pendingVoice != null) "Pesan suara" else pendingName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDark) Color.White else Color.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IosText(
                                    text = when {
                                        pendingVoice != null -> "${com.jayra.app.util.AudioWaveTrimmer.formatCompactDurationMillis(pendingVoiceDurationMs)} • siap dikirim"
                                        pendingType == "image" -> "Foto"
                                        pendingType == "video" -> "Video"
                                        pendingType == "audio" -> "Audio"
                                        else -> "Dokumen"
                                    },
                                    fontSize = 12.sp,
                                    color = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA))
                                    .clickable(
                                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            pendingMediaUri = null
                                            pendingMediaType = null
                                            pendingVoice?.let { path -> runCatching { java.io.File(path).delete() } }
                                            pendingVoicePath = null
                                            pendingVoiceDurationMs = 0L
                                            pendingVoiceWaveform = emptyList()
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                com.jayra.app.ui.ios.IosGlyphIcon(
                                    glyph = com.jayra.app.ui.ios.IosGlyph.CLOSE,
                                    tint = if (isDark) Color.White else Color.Black,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                    ChatInputBar(
                transparent = overWallpaper,
                editorValue = activeEditorValue,
                onEditorValueChange = handleEditorChange,
                onApplyFormat = handleApplyFormat,
                onSend = {
                    val text = activeEditorValue.text
                    val pending = pendingMediaUri
                    val pendingType = pendingMediaType
                    val pendingVoice = pendingVoicePath
                    if (editingMessage != null) {
                        // ViewModel reads the editor text and clears it after saving.
                        onSaveEdit()
                    } else if (pendingVoice != null) {
                        val dur = pendingVoiceDurationMs
                        val wave = pendingVoiceWaveform
                        pendingVoicePath = null
                        pendingVoiceDurationMs = 0L
                        pendingVoiceWaveform = emptyList()
                        handleEditorChange(TextFieldValue(""))
                        onSendVoiceNote?.invoke(pendingVoice, dur, wave)
                    } else if (pending != null && pendingType != null) {
                        pendingMediaUri = null
                        pendingMediaType = null
                        handleEditorChange(TextFieldValue(""))
                        sendPendingMedia(pending, pendingType)
                        if (text.isNotBlank()) onSendMessage(text)
                    } else {
                        handleEditorChange(TextFieldValue(""))
                        onSendMessage(text)
                    }
                    scope.launch {
                        listState.animateScrollToItem(
                            ((uiState as? ChatRoomUiState.Success)?.messages?.size ?: 0) + 1
                        )
                    }
                },
                replyTo = replyToMsg,
                onCancelReply = { onReply(null) },
                editingMessage = editingMessage,
                onCancelEdit = onCancelEdit,
                onSaveEdit = onSaveEdit,
                onAttachClick = { showAttachmentSheet = true },
                onAiClick = onOpenAssistant,
                showVoiceButton = onSendVoiceNote != null,
                isVoiceRecording = isVoiceRecording,
                isVoiceLocked = isVoiceLocked,
                voiceDurationMs = voiceDurationMs,
                onVoiceStart = startVoiceRecording,
                onVoiceFinish = { send ->
                    if (finishVoiceRecording(send)) {
                        scope.launch {
                            listState.animateScrollToItem(
                                ((uiState as? ChatRoomUiState.Success)?.messages?.size ?: 1)
                            )
                        }
                    }
                },
                onVoiceLock = { isVoiceLocked = true },
                config = editorConfig,
                hasPendingAttachment = pendingMediaUri != null || pendingVoicePath != null
            )
                }
            }
        }

    }

    IosAttachmentSheet(
        visible = showAttachmentSheet,
        isDark = isDark,
        onDismiss = { showAttachmentSheet = false },
        onPickMedia = { showIosMediaPicker = true },
        onPickDocument = {
            runCatching { docPickerLauncher.launch(arrayOf("*/*")) }
                .onFailure {
                    showIosToast("Tidak ada pemilih file tersedia", true)
                }
        },
        onPickAudio = {
            runCatching { audioPickerLauncher.launch(arrayOf("audio/*")) }
                .onFailure {
                    showIosToast("Tidak ada pemilih audio tersedia", true)
                }
        },
        onVoiceNote = { onNavigateToVoiceTrimmer(chatId) },
        onPoll = { onNavigateToCreatePoll(chatId) },
        onChecklist = { onNavigateToCreateChecklist(chatId) },
        onContact = { onNavigateToContact(chatId) }
    )
    IosUploadOverlay(
        visible = isUploadingMedia,
        isDark = isDark,
        statusText = uploadStage,
        progressPercent = uploadPercent,
        onCancel = {
            chatViewModel?.cancelUpload()
            localIsUploadingMedia = false
            localUploadStage = "Menyiapkan..."
            localUploadPercent = -1
        }
    )
    com.jayra.app.ui.ios.IosToastBanner(
        message = iosToastText,
        isError = iosToastError,
        isDark = isDark,
        onDismiss = { iosToastText = null }
    )

    if (showIosMediaPicker) {
        IosMediaPickerSheet(
            onDismiss = { showIosMediaPicker = false },
            onMediaSelected = { uri, isVideo ->
                showIosMediaPicker = false
                sendMediaUri(uri, if (isVideo) "video" else "image")
            }
        )
    }

    // 4d: Reaction Detail Modal (iOS)
    val rd = reactionDetail
    if (rd != null) {
        val (msg, emoji) = rd
        val reaction = msg.reactions.find { it.emoji == emoji }
        val userIds = reaction?.userIds ?: emptyList()
        val allMessages = (uiState as? ChatRoomUiState.Success)?.messages ?: emptyList()
        val nameById = allMessages.associate { it.senderId to it.senderName }
        val displayNames = userIds.map { uid ->
            val n = nameById[uid]
            if (n.isNullOrBlank() || n == "Me") "Kamu" else n
        }
        IosBottomSheet(
            visible = true,
            onDismiss = { reactionDetail = null }
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IosText(com.jayra.app.util.EmojiParser.parse(emoji), fontSize = 22.sp)
                    Spacer(Modifier.width(8.dp))
                    IosText(
                        text = "${reaction?.count ?: 0} reaksi",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color.White else Color.Black
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (displayNames.isEmpty()) {
                    IosText("Belum ada info user", fontSize = 15.sp, color = Color(0xFF8E8E93))
                } else {
                    displayNames.forEach { name ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF007AFF)),
                                contentAlignment = Alignment.Center
                            ) {
                                IosText(name.take(1).uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                            Spacer(Modifier.width(12.dp))
                            IosText(name, fontSize = 16.sp, color = if (isDark) Color.White else Color.Black)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showE2EESheet) {
        E2EESecuritySheet(chatId = chatId, onDismiss = { showE2EESheet = false })
    }

    // Pin duration confirmation (iOS action sheet)
    val pinTarget = pinDurationTarget
    IosActionSheet(
        visible = pinTarget != null,
        title = "Sematkan Pesan",
        subtitle = pinTarget?.let { EncryptedMediaHelper.formatMediaPreview(it.text).take(70) },
        items = listOf(
            IosActionSheetItemData(
                label = "24 jam",
                icon = IosSymbols.Pin,
                onClick = {
                    val target = pinDurationTarget
                    pinDurationTarget = null
                    target?.let { onPinMessage(it, 24L) }
                }
            ),
            IosActionSheetItemData(
                label = "7 hari",
                icon = IosSymbols.Pin,
                onClick = {
                    val target = pinDurationTarget
                    pinDurationTarget = null
                    target?.let { onPinMessage(it, 168L) }
                }
            ),
            IosActionSheetItemData(
                label = "30 hari",
                icon = IosSymbols.Pin,
                onClick = {
                    val target = pinDurationTarget
                    pinDurationTarget = null
                    target?.let { onPinMessage(it, 720L) }
                }
            )
        ),
        onDismiss = { pinDurationTarget = null }
    )

    // Clear chat confirmation (does not affect the peer)
    IosAlertDialog(
        visible = showClearConfirm,
        title = "Bersihkan Riwayat",
        message = "Hapus semua pesan di chat ini untuk Anda? Riwayat di perangkat lain tidak terhapus.",
        confirmLabel = "Hapus",
        isConfirmDestructive = true,
        onConfirm = {
            showClearConfirm = false
            onClearChat()
        },
        onDismiss = { showClearConfirm = false }
    )

    // iOS delete confirmation: delete for me vs delete for everyone (sender only)
    val deleteTarget = deleteConfirmTarget
    if (deleteTarget != null) {
        val options = com.jayra.app.model.DeleteLogic.options(deleteTarget.isMine)
        val items = buildList {
            if (com.jayra.app.model.DeleteScope.FOR_EVERYONE in options) {
                add(
                    com.jayra.app.ui.ios.IosActionSheetItemData(
                        label = "Hapus untuk semua",
                        isDestructive = true
                    ) {
                        deleteConfirmTarget = null
                        scope.launch {
                            if (onDeleteConfirmed(deleteTarget.id, true)) {
                                undoDeleteState = deleteTarget to true
                            }
                        }
                    }
                )
            }
            if (com.jayra.app.model.DeleteScope.FOR_ME in options) {
                add(
                    com.jayra.app.ui.ios.IosActionSheetItemData(
                        label = "Hapus untuk saya",
                        isDestructive = true
                    ) {
                        deleteConfirmTarget = null
                        scope.launch {
                            if (onDeleteConfirmed(deleteTarget.id, false)) {
                                undoDeleteState = deleteTarget to false
                            }
                        }
                    }
                )
            }
        }
        com.jayra.app.ui.ios.IosActionSheet(
            visible = true,
            title = "Hapus pesan?",
            subtitle = if (deleteTarget.isMine) "Pilih apakah pesan dihapus hanya untuk Anda atau untuk semua orang." else "Pesan ini akan dihapus hanya untuk Anda.",
            items = items,
            onDismiss = { deleteConfirmTarget = null }
        )
    }

    val undoState = undoDeleteState
    if (undoState != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 12.dp, bottom = 88.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            com.jayra.app.ui.ios.IosUndoSnackbar(
                visible = true,
                message = "Pesan dihapus",
                onAction = {
                    undoDeleteState = null
                    onUndoDelete(undoState.first.id, undoState.second)
                }
            )
        }
    }

    // Max 4 pinned messages alert
    IosAlertDialog(
        visible = pinAlert != null,
        title = "Batas Sematan",
        message = pinAlert,
        confirmLabel = "Mengerti",
        dismissLabel = "Tutup",
        onConfirm = onDismissPinAlert,
        onDismiss = onDismissPinAlert
    )

    // Media / Links / Docs filtered sheet
    val allSheetMessages = (uiState as? ChatRoomUiState.Success)?.messages.orEmpty()
    val mediaSheetItems = remember(allSheetMessages, mediaSheetTab) {
        when (mediaSheetTab) {
            0 -> allSheetMessages.filter { msg ->
                msg.systemText.isNullOrBlank() && (
                    !msg.mediaUrl.isNullOrBlank() || !msg.stickerUrl.isNullOrBlank() || !msg.gifUrl.isNullOrBlank() ||
                        msg.voiceDurationMillis != null || msg.type == com.jayra.app.model.MessageType.IMAGE || msg.type == com.jayra.app.model.MessageType.VOICE ||
                        (EncryptedMediaHelper.parseMediaPayload(msg.text)?.type ?: "") in listOf("image", "video", "audio")
                    )
            }
            1 -> allSheetMessages.filter { msg ->
                msg.systemText.isNullOrBlank() && Regex("https?://\\S+").containsMatchIn(msg.text)
            }
            else -> allSheetMessages.filter { msg ->
                msg.systemText.isNullOrBlank() && (
                    msg.text.trimStart().startsWith("[Dokumen]") ||
                        (EncryptedMediaHelper.parseMediaPayload(msg.text)?.type ?: "") in listOf("file", "document", "doc")
                    )
            }
        }
    }
    if (showMediaSheet) {
        IosBottomSheet(visible = true, onDismiss = { showMediaSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                IosText(
                    text = "Media, Tautan, dan Dokumen",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) Color.White else Color.Black,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    listOf("Media", "Tautan", "Dokumen").forEachIndexed { index, label ->
                        val selected = mediaSheetTab == index
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (selected) (if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF))
                                    else if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
                                )
                                .clickable { mediaSheetTab = index }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            IosText(
                                text = label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else (if (isDark) Color(0xFFEBEBF5) else Color(0xFF3C3C43))
                            )
                        }
                    }
                }
                if (mediaSheetItems.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        IosText("Belum ada item", fontSize = 15.sp, color = Color(0xFF8E8E93))
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        mediaSheetItems.forEach { msg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (mediaSheetTab == 1) {
                                            val url = Regex("https?://\\S+").find(msg.text)?.value?.trimEnd('.', ',', ')', ']', '"', '\'')
                                            val opened = if (url != null) runCatching {
                                                context.startActivity(
                                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                                                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                                true
                                            }.getOrDefault(false) else false
                                            if (opened) showMediaSheet = false else {
                                                showMediaSheet = false
                                                scrollToMessage(msg.id, highlight = true)
                                            }
                                        } else {
                                            showMediaSheet = false
                                            scrollToMessage(msg.id, highlight = true)
                                        }
                                    }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IosIcon(
                                    imageVector = when (mediaSheetTab) {
                                        0 -> IosSymbols.Photo
                                        1 -> IosSymbols.Link
                                        else -> IosSymbols.Document
                                    },
                                    contentDescription = null,
                                    tint = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    IosText(
                                        text = EncryptedMediaHelper.formatMediaPreview(msg.text).ifBlank { "Media" }.take(90),
                                        fontSize = 15.sp,
                                        color = if (isDark) Color.White else Color.Black,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IosText(
                                        text = msg.senderName.ifBlank { "Pesan" } + " • " + msg.timestamp,
                                        fontSize = 12.sp,
                                        color = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun AttachmentOptionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    backgroundColor: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(backgroundColor),
            contentAlignment = Alignment.Center
        ) {
            IosIcon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        IosText(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = JayraSubtext
        )
    }
}

@Composable
private fun PendingDocBadge(isDark: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF5E5CE6).copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
            val w = size.width
            val h = size.height
            val sw = 1.8.dp.toPx()
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                width = sw,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
            val doc = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.22f, h * 0.08f)
                lineTo(w * 0.60f, h * 0.08f)
                lineTo(w * 0.80f, h * 0.28f)
                lineTo(w * 0.80f, h * 0.92f)
                lineTo(w * 0.22f, h * 0.92f)
                close()
            }
            drawPath(doc, Color(0xFF5E5CE6), style = stroke)
            drawLine(
                Color(0xFF5E5CE6),
                androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.52f),
                androidx.compose.ui.geometry.Offset(w * 0.68f, h * 0.52f),
                sw,
                androidx.compose.ui.graphics.StrokeCap.Round
            )
            drawLine(
                Color(0xFF5E5CE6),
                androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.70f),
                androidx.compose.ui.geometry.Offset(w * 0.60f, h * 0.70f),
                sw,
                androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

@Preview(name = "Jayra Chat Room Light", showBackground = true)
@Composable
private fun ChatRoomLightPreview() {
    JayraTheme(darkTheme = false) {
        Box {
            ChatRoomContent(
                chatId = "preview",
                uiState = ChatRoomUiState.Success(
                    messages = listOf(
                        Message(
                            id = "1",
                            senderId = "pavel",
                            senderName = "Pavel Durov",
                            text = "Selamat datang di **Jayra**! Coba format __miring__, ~~coret~~, `kode`, dan https://jayra.app",
                            timestamp = "10:45 AM",
                            dateGroup = "Today",
                            status = MessageStatus.READ,
                            reactions = listOf(Reaction("🔥", 4, true))
                        ),
                        Message(
                            id = "2",
                            senderId = "user_telegram_me",
                            senderName = "Me",
                            text = "Tampilan **Rich Text Editor** terlihat sangat presisi!",
                            timestamp = "10:46 AM",
                            dateGroup = "Today",
                            status = MessageStatus.READ
                        )
                    ),
                    isTyping = false,
                    contact = Contact(name = "Pavel Durov", status = "online")
                ),
                onBack = {},
                onContactInfoClick = {},
                onSendMessage = {},
                onReaction = { _, _ -> },
                onReply = {},
                onDelete = { _, _ -> }
            )
        }
    }
}


@Preview(name = "Jayra Chat Room Dark", showBackground = true)
@Composable
private fun ChatRoomDarkPreview() {
    JayraTheme(darkTheme = true) {
        Box {
            ChatRoomContent(
                chatId = "preview",
                uiState = ChatRoomUiState.Success(
                    messages = listOf(
                        Message(
                            id = "1",
                            senderId = "pavel",
                            senderName = "Pavel Durov",
                            text = "Enkripsi `AES-256-GCM` aktif penuh di [Jayra Cloud](https://jayra.app).",
                            timestamp = "10:45 AM",
                            dateGroup = "Today",
                            status = MessageStatus.READ
                        )
                    ),
                    isTyping = true,
                    contact = Contact(name = "Pavel Durov", status = "online")
                ),
                onBack = {},
                onContactInfoClick = {},
                onSendMessage = {},
                onReaction = { _, _ -> },
                onReply = {},
                onDelete = { _, _ -> }
            )
        }
    }
}


@Preview(name = "Jayra Group Topics Light", showBackground = true)
@Composable
private fun ChatRoomGroupTopicsLightPreview() {
    JayraTheme(darkTheme = false) {
        Box {
            ChatRoomContent(
                chatId = "chat_2",
                uiState = ChatRoomUiState.Success(
                    messages = listOf(
                        Message(
                            id = "t1",
                            senderId = "sarah",
                            senderName = "Sarah Connor",
                            text = "Diskusi arsitektur modul **Topic Tabs** untuk rilis Jayra.",
                            timestamp = "11:15 AM",
                            dateGroup = "Today",
                            status = MessageStatus.READ,
                            topicId = "topik_1"
                        ),
                        Message(
                            id = "t2",
                            senderId = "user_telegram_me",
                            senderName = "Me",
                            text = "Filter pesan per topik sudah terhubung penuh ke `ChatRoomViewModel`.",
                            timestamp = "11:16 AM",
                            dateGroup = "Today",
                            status = MessageStatus.READ,
                            topicId = "topik_1"
                        )
                    ),
                    isTyping = false,
                    contact = Contact(
                        id = "chat_2",
                        name = "Android Developers ID",
                        status = "142 anggota, 18 online"
                    )
                ),
                currentChat = Chat(
                    id = "chat_2",
                    name = "Android Developers ID",
                    isGroup = true,
                    hasTopics = true
                ),
                topics = com.jayra.app.model.ChatTopic.DEFAULT_TOPICS,
                selectedTopicId = "topik_1",
                onSelectTopic = {},
                onBack = {},
                onContactInfoClick = {},
                onSendMessage = {},
                onReaction = { _, _ -> },
                onReply = {},
                onDelete = { _, _ -> }
            )
        }
    }
}


@Preview(name = "Jayra Group Topics Dark", showBackground = true)
@Composable
private fun ChatRoomGroupTopicsDarkPreview() {
    JayraTheme(darkTheme = true) {
        Box {
            ChatRoomContent(
                chatId = "chat_2",
                uiState = ChatRoomUiState.Success(
                    messages = listOf(
                        Message(
                            id = "t1",
                            senderId = "sarah",
                            senderName = "Sarah Connor",
                            text = "Pengumuman rilis **Komunitas** tersedia di tab `General`.",
                            timestamp = "11:20 AM",
                            dateGroup = "Today",
                            status = MessageStatus.READ,
                            topicId = "general"
                        )
                    ),
                    isTyping = false,
                    contact = Contact(
                        id = "chat_2",
                        name = "Android Developers ID",
                        status = "142 anggota, 18 online"
                    )
                ),
                currentChat = Chat(
                    id = "chat_2",
                    name = "Android Developers ID",
                    isGroup = true,
                    hasTopics = true
                ),
                topics = com.jayra.app.model.ChatTopic.DEFAULT_TOPICS,
                selectedTopicId = "general",
                onSelectTopic = {},
                onBack = {},
                onContactInfoClick = {},
                onSendMessage = {},
                onReaction = { _, _ -> },
                onReply = {},
                onDelete = { _, _ -> }
            )
        }
    }
}

@Composable
fun PinnedMessageBanner(
    message: Message,
    currentIndex: Int,
    totalCount: Int,
    isDark: Boolean,
    onCycleNext: () -> Unit,
    onUnpin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pinInteraction = remember { MutableInteractionSource() }
    val pinPressed by pinInteraction.collectIsPressedAsState()
    val pinScale by animateFloatAsState(
        targetValue = if (pinPressed) 0.97f else 1f,
        animationSpec = if (pinPressed) spring(dampingRatio = 0.55f, stiffness = 700f)
        else spring(dampingRatio = 0.42f, stiffness = 360f),
        label = "pinned_bar_spring"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .graphicsLayer {
                scaleX = pinScale
                scaleY = pinScale
            }
            .shadow(
                8.dp,
                RoundedCornerShape(16.dp),
                ambientColor = Color.Black.copy(alpha = 0.28f),
                spotColor = Color.Black.copy(alpha = 0.28f)
            )
            .clip(RoundedCornerShape(16.dp))
            .background(if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.84f) else Color.White.copy(alpha = 0.90f))
            .border(
                0.5.dp,
                if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6),
                RoundedCornerShape(16.dp)
            )
            .clickable(
                interactionSource = pinInteraction,
                indication = null,
                onClick = onCycleNext
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("pinned_message_banner"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIcon(
            imageVector = IosSymbols.PinFill,
            contentDescription = null,
            tint = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF),
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IosText(
                    text = "Pesan disematkan",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
                )
                if (totalCount > 1) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isDark) Color(0xFF0A84FF).copy(alpha = 0.22f)
                                else Color(0xFF007AFF).copy(alpha = 0.14f)
                            )
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                            .testTag("pinned_banner_count")
                    ) {
                        IosText(
                            text = "${currentIndex + 1}/$totalCount",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)
                        )
                    }
                }
            }
            IosText(
                text = EncryptedMediaHelper.formatMediaPreview(message.text).take(80),
                fontSize = 13.sp,
                color = if (isDark) Color(0xFFEBEBF5) else Color(0xFF3C3C43),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("pinned_banner_snippet")
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onUnpin)
                .testTag("pinned_banner_unpin"),
            contentAlignment = Alignment.Center
        ) {
            IosIcon(
                imageVector = CupertinoIcons.Default.Xmark,
                contentDescription = "Lepas sematan",
                tint = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73),
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
