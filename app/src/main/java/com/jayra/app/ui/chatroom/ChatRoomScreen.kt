package com.jayra.app.ui.chatroom

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import io.github.alexzhirkevich.cupertino.CupertinoActivityIndicator
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

@Composable
fun ChatRoomScreen(
    chatId: String,
    onBack: () -> Unit,
    onContactInfoClick: (String) -> Unit,
    onNavigateToCreatePoll: (String) -> Unit = {},
    onNavigateToCreateChecklist: (String) -> Unit = {},
    onNavigateToVoiceTrimmer: (String) -> Unit = {},
    onNavigateToContact: (String) -> Unit = {},
    onForwardMessage: (String, String) -> Unit = { _, _ -> },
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
    val editorConfig by viewModel.editorConfig.collectAsStateWithLifecycle()
    val currentChat by viewModel.currentChat.collectAsStateWithLifecycle()
    val topics by viewModel.topics.collectAsStateWithLifecycle()
    val selectedTopicId by viewModel.selectedTopicId.collectAsStateWithLifecycle()
    val peerStatus by viewModel.peerStatus.collectAsStateWithLifecycle()
    val isLoadingOlderMessages by viewModel.isLoadingOlderMessages.collectAsStateWithLifecycle()
    val hasOlderMessages by viewModel.hasOlderMessages.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize()) {
    ChatRoomContent(
        chatId = chatId,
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
        onSendMessage = viewModel::onSendMessage,
        onRetrySend = viewModel::onRetrySend,
        onReaction = viewModel::onReaction,
        onToggleChecklistItem = viewModel::onToggleChecklistItem,
        onReply = viewModel::onReply,
        onDelete = viewModel::onDelete,
        onNavigateToCreatePoll = onNavigateToCreatePoll,
        onNavigateToCreateChecklist = onNavigateToCreateChecklist,
        onNavigateToVoiceTrimmer = onNavigateToVoiceTrimmer,
        onNavigateToContact = onNavigateToContact,
        onForwardMessage = onForwardMessage,
        onSeedDemo = { viewModel.seedDemoMessages() },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomContent(
    chatId: String,
    uiState: ChatRoomUiState,
    onBack: () -> Unit,
    onContactInfoClick: () -> Unit,
    onSendMessage: (String) -> Unit,
    onRetrySend: (String) -> Unit = {},
    onReaction: (String, String) -> Unit,
    onReply: (Message?) -> Unit,
    onDelete: (String) -> Unit,
    currentChat: Chat? = null,
    topics: List<ChatTopic> = ChatTopic.DEFAULT_TOPICS,
    selectedTopicId: String = ChatTopic.GENERAL_TOPIC_ID,
    onSelectTopic: (String) -> Unit = {},
    editorValue: TextFieldValue? = null,
    editorConfig: RichTextEditorConfig = RichTextEditorConfig(),
    onEditorValueChange: ((TextFieldValue) -> Unit)? = null,
    onApplyFormat: ((RichTextFormatOption) -> Unit)? = null,
    onToggleChecklistItem: (String, String) -> Unit = { _, _ -> },
    onNavigateToCreatePoll: (String) -> Unit = {},
    onNavigateToCreateChecklist: (String) -> Unit = {},
    onNavigateToVoiceTrimmer: (String) -> Unit = {},
    onNavigateToContact: (String) -> Unit = {},
    onForwardMessage: (String, String) -> Unit = { _, _ -> },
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
    val headerForeground = if (isDark) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    val chatBg = if (isDark) Color(0xFF000000) else Color(0xFFF2F2F7)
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
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showIosMediaPicker by remember { mutableStateOf(false) }
    var isUploadingMedia by remember { mutableStateOf(false) }
    var uploadStage by remember { mutableStateOf("Menyiapkan...") }
    var uploadPercent by remember { mutableStateOf(-1) }
    var iosToastText by remember { mutableStateOf<String?>(null) }
    var iosToastError by remember { mutableStateOf(false) }
    val showIosToast: (String, Boolean) -> Unit = { msg, err ->
        iosToastError = err
        iosToastText = msg
    }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val sendMediaUri: (android.net.Uri, String) -> Unit = { uri, mediaType ->
        val maxBytes = EncryptedMediaHelper.maxBytesForType(mediaType)
        val sizeBytes = runCatching {
            context.contentResolver.query(
                uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null
            )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L } ?: -1L
        }.getOrDefault(-1L)
        if (sizeBytes > maxBytes) {
            val msg = when (mediaType) {
                "image" -> "Ukuran foto maksimal 300 MB"
                "video" -> "Ukuran video maksimal 500 MB"
                "audio" -> "Ukuran audio maksimal 1 GB"
                else -> "Ukuran file maksimal 1 GB"
            }
            showIosToast(msg, true)
        } else {
            scope.launch {
                isUploadingMedia = true
                uploadStage = "Menyiapkan..."
                uploadPercent = 0
                val result = try {
                    EncryptedMediaHelper.encryptAndUploadAttachmentWithResult(
                        context = context,
                        uri = uri,
                        type = mediaType,
                        onProgress = { stage, pct ->
                            mainHandler.post {
                                uploadStage = stage
                                uploadPercent = pct
                            }
                        }
                    )
                } finally {
                    isUploadingMedia = false
                    uploadPercent = -1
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

    Scaffold(
        containerColor = chatBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            val iosBlue = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isDark) Color(0xFF0E0E11) else topBarBg)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(start = 2.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                // Back Button (tap target 48dp)
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("chat_room_back")
                ) {
                    Icon(
                        imageVector = CupertinoIcons.Default.ChevronBackward,
                        contentDescription = "Back",
                        tint = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF),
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
                    // Avatar 36dp
                    Box(
                        modifier = Modifier
                            .size(40.dp)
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
                            Text(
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
                        Text(
                            text = contactName,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            color = headerForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = contactStatus,
                            fontSize = 11.5.sp,
                            color = if (contactStatus.contains("online", ignoreCase = true)) Color(0xFF34C759) else if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Action Icons (Telegram x WhatsApp iOS style)
                val iosActionTint = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
                IconButton(onClick = { /* Video Call */ }, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = CupertinoIcons.Default.Video,
                        contentDescription = "Video call",
                        tint = iosActionTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = { /* Voice Call */ }, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = CupertinoIcons.Default.Phone,
                        contentDescription = "Voice call",
                        tint = iosActionTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box {
                    IconButton(onClick = { showTopMenu = true }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = CupertinoIcons.Default.Ellipsis,
                            contentDescription = "Menu",
                            tint = iosActionTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showTopMenu,
                        onDismissRequest = { showTopMenu = false },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = if (isDark) Color(0xFF1C1C1E) else Color.White
                    ) {
                        val crMenuColor = if (isDark) Color.White else Color.Black
                        DropdownMenuItem(
                            text = { Text("Bersihkan Riwayat", color = crMenuColor) },
                            onClick = { showTopMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Bisukan Notifikasi", color = crMenuColor) },
                            onClick = { showTopMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Cari di Chat", color = crMenuColor) },
                            onClick = { showTopMenu = false }
                        )
                    }
                }
                }

                // Fase 22.3: Topic Tabs jika chat.isGroup && chat.hasTopics == true
                if (showTopicTabs && topics.isNotEmpty()) {
                    val selectedIndex = topics.indexOfFirst { it.id == selectedTopicId }
                        .coerceAtLeast(0)
                    ScrollableTabRow(
                        selectedTabIndex = selectedIndex,
                        containerColor = topBarBg,
                        contentColor = headerForeground,
                        edgePadding = 12.dp,
                        indicator = { tabPositions ->
                            if (selectedIndex < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedIndex]),
                                    height = 3.dp,
                                    color = Color(0xFFFFFFFF)
                                )
                            }
                        },
                        divider = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_topic_tabs")
                    ) {
                        topics.forEach { topic ->
                            val isSelected = topic.id == selectedTopicId
                            Tab(
                                selected = isSelected,
                                onClick = { onSelectTopic(topic.id) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("topic_tab_${topic.id}"),
                                selectedContentColor = headerForeground,
                                unselectedContentColor = headerForeground.copy(alpha = 0.72f),
                                text = {
                                    Text(
                                        text = "# ${topic.title}",
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            val replyToMsg = (uiState as? ChatRoomUiState.Success)?.replyTo
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isDark) Color(0xFF0E0E11) else Color(0xFFF7F7FA))
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                ChatInputBar(
                editorValue = activeEditorValue,
                onEditorValueChange = handleEditorChange,
                onApplyFormat = handleApplyFormat,
                onSend = {
                    val text = activeEditorValue.text
                    handleEditorChange(TextFieldValue(""))
                    onSendMessage(text)
                    scope.launch {
                        listState.animateScrollToItem(
                            ((uiState as? ChatRoomUiState.Success)?.messages?.size ?: 1)
                        )
                    }
                },
                replyTo = replyToMsg,
                onCancelReply = { onReply(null) },
                onAttachClick = { showAttachmentSheet = true },
                config = editorConfig
            )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(chatBg)
                .padding(innerPadding)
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
                        Text(
                            text = "No messages yet",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = JayraSubtext
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Say hi to start the conversation",
                            fontSize = 15.sp,
                            color = JayraSubtext
                        )
                    }
                }
                is ChatRoomUiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = uiState.message, color = JayraSubtext, fontSize = 16.sp)
                    }
                }
                is ChatRoomUiState.Success -> {
                    var showE2EESheet by remember { mutableStateOf(false) }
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
                    if (showE2EESheet) {
                        E2EESecuritySheet(chatId = chatId, onDismiss = { showE2EESheet = false })
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            // Hidden until the initial scroll-to-bottom lands, so
                            // the list never flashes the oldest messages at top.
                            .alpha(if (initialPositioned) 1f else 0f)
                            .padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.Top
                    ) {
                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            androidx.compose.material3.Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = com.jayra.app.ui.theme.IOSGray6Dark.copy(alpha = 0.92f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clickable { showE2EESheet = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = CupertinoIcons.Default.Lock,
                                        contentDescription = null,
                                        tint = com.jayra.app.ui.theme.IOSYellow,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Pesan dan panggilan terenkripsi secara end-to-end. Tidak seorang pun di luar chat ini, termasuk Jayra, yang dapat membaca atau mendengarkannya. Ketuk untuk pelajari selengkapnya.",
                                        fontFamily = com.jayra.app.ui.theme.SFProFontFamily,
                                        fontSize = 12.sp,
                                        color = com.jayra.app.ui.theme.IOSSecondaryLabelDark
                                    )
                                }
                            }
                            DateSeparator(dateText = "Today")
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
                                onDeleteClick = { onDelete(msg.id) },
                                onCopyClick = {
                                    SecurityRepository.copyWithAutoClear(
                                        context = context,
                                        label = "Jayra message",
                                        text = msg.text,
                                        scope = scope
                                    )
                                },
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
                                onSystemMessageClick = { showE2EESheet = true }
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
            AnimatedVisibility(
                visible = showScrollToBottom,
                enter = fadeIn() + slideInVertically(initialOffsetY = { 40 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { 40 }),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .shadow(elevation = 2.dp, shape = RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isDark) JayraSearchDark else Color.White)
                        .clickable {
                            val count = (uiState as? ChatRoomUiState.Success)?.messages?.size ?: 0
                            if (count > 0) {
                                scope.launch { listState.animateScrollToItem(count - 1) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = CupertinoIcons.Default.ChevronDown,
                        contentDescription = "Scroll to bottom",
                        tint = JayraBlue,
                        modifier = Modifier.size(24.dp)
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
        progressPercent = uploadPercent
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
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { reactionDetail = null },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(emoji, fontSize = 22.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${reaction?.count ?: 0} reaksi",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color.White else Color.Black
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (displayNames.isEmpty()) {
                    Text("Belum ada info user", fontSize = 15.sp, color = Color(0xFF8E8E93))
                } else {
                    displayNames.forEach { name ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF007AFF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(name.take(1).uppercase(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(name, fontSize = 16.sp, color = if (isDark) Color.White else Color.Black)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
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
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = JayraSubtext
        )
    }
}

@Preview(name = "Jayra Chat Room Light", showBackground = true)
@Composable
private fun ChatRoomLightPreview() {
    JayraTheme(darkTheme = false) {
        Surface {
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
                onDelete = {}
            )
        }
    }
}

@Preview(name = "Jayra Chat Room Dark", showBackground = true)
@Composable
private fun ChatRoomDarkPreview() {
    JayraTheme(darkTheme = true) {
        Surface {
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
                onDelete = {}
            )
        }
    }
}

@Preview(name = "Jayra Group Topics Light", showBackground = true)
@Composable
private fun ChatRoomGroupTopicsLightPreview() {
    JayraTheme(darkTheme = false) {
        Surface {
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
                onDelete = {}
            )
        }
    }
}

@Preview(name = "Jayra Group Topics Dark", showBackground = true)
@Composable
private fun ChatRoomGroupTopicsDarkPreview() {
    JayraTheme(darkTheme = true) {
        Surface {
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
                onDelete = {}
            )
        }
    }
}
