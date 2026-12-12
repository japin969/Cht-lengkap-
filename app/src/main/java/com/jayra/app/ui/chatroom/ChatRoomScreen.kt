package com.jayra.app.ui.chatroom

import android.app.Activity
import android.view.WindowManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import android.widget.Toast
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
    onNavigateToLocation: (String) -> Unit = {},
    onNavigateToContact: (String) -> Unit = {},
    onForwardMessage: (String, String) -> Unit = { _, _ -> },
    viewModel: ChatRoomViewModel = viewModel()
) {
    BackHandler { onBack() }

    LaunchedEffect(chatId) {
        viewModel.initChat(chatId)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val editorValue by viewModel.editorValue.collectAsStateWithLifecycle()
    val editorConfig by viewModel.editorConfig.collectAsStateWithLifecycle()
    val currentChat by viewModel.currentChat.collectAsStateWithLifecycle()
    val topics by viewModel.topics.collectAsStateWithLifecycle()
    val selectedTopicId by viewModel.selectedTopicId.collectAsStateWithLifecycle()
    val peerStatus by viewModel.peerStatus.collectAsStateWithLifecycle()
    val isLoadingOlderMessages by viewModel.isLoadingOlderMessages.collectAsStateWithLifecycle()
    val hasOlderMessages by viewModel.hasOlderMessages.collectAsStateWithLifecycle()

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
        onNavigateToLocation = onNavigateToLocation,
        onNavigateToContact = onNavigateToContact,
        onForwardMessage = onForwardMessage,
        onSeedDemo = { viewModel.seedDemoMessages() },
        onLoadOlderMessages = viewModel::loadOlderMessages,
        isLoadingOlderMessages = isLoadingOlderMessages,
        hasOlderMessages = hasOlderMessages,
        peerStatus = peerStatus
    )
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
    onNavigateToLocation: (String) -> Unit = {},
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
    var isUploadingMedia by remember { mutableStateOf(false) }
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            scope.launch {
                isUploadingMedia = true
                val mime = context.contentResolver.getType(uri) ?: ""
                val isVideo = mime.startsWith("video/")
                val payloadJson = EncryptedMediaHelper.encryptAndUpload(context, uri, isVideo)
                isUploadingMedia = false
                if (!payloadJson.isNullOrBlank()) {
                    onSendMessage(payloadJson)
                } else {
                    android.widget.Toast.makeText(context, "Gagal mengenkripsi/mengirim media", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    var reactionDetail by remember { mutableStateOf<Pair<Message, String>?>(null) }
    val listState = rememberLazyListState()
    var initialPositioned by remember(chatId) { mutableStateOf(false) }

    // Screenshot/screen-record protection while a chat is open (single-activity
    // Compose app: toggle the window flag for this destination only).
    DisposableEffect(chatId) {
        val activity = context as? Activity
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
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

    LaunchedEffect(chatId, uiState is ChatRoomUiState.Success) {
        val success = uiState as? ChatRoomUiState.Success
        if (!initialPositioned && success != null) {
            val lastItem = success.messages.size + 1 +
                if (success.isTyping) 1 else 0
            listState.scrollToItem(lastItem.coerceAtLeast(0))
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
                        imageVector = Icons.Rounded.ArrowBackIosNew,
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
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = headerForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = contactStatus,
                            fontSize = 12.sp,
                            color = if (contactStatus.contains("online", ignoreCase = true)) Color(0xFF34C759) else if (isDark) Color(0xFF98989F) else Color(0xFF8E8E93),
                            maxLines = 1
                        )
                    }
                }

                // Action Icons (Video, Voice, Menu with 16dp spacing)
                IconButton(onClick = { /* Video Call */ }) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = "Video call",
                        tint = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF),
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(onClick = { /* Voice Call */ }) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = "Voice call",
                        tint = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF),
                        modifier = Modifier.size(24.dp)
                    )
                }
                Box {
                    IconButton(onClick = { showTopMenu = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "Menu",
                            tint = headerForeground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showTopMenu,
                        onDismissRequest = { showTopMenu = false },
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
                        CircularProgressIndicator(color = JayraBlue)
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
                        Icon(
                            imageVector = Icons.Rounded.ChatBubbleOutline,
                            contentDescription = "Empty chat",
                            tint = JayraSubtext,
                            modifier = Modifier.size(64.dp)
                        )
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
                            ?: chatId.split("_").firstOrNull { it.isNotBlank() && it != myUid && it != "dm" }.orEmpty()
                    }
                    var identityChanged by remember(chatId, peerUid, uiState.messages.size) {
                        mutableStateOf(
                            myUid.isNotBlank() && peerUid.isNotBlank() &&
                                com.jayra.app.security.JayraSignalManager.hasIdentityChanged(context, myUid, peerUid)
                        )
                    }
                    var isTrustingKey by remember { mutableStateOf(false) }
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
                                        imageVector = Icons.Rounded.Lock,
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
                                    Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                                },
                                onResendClick = { onRetrySend(msg.id) }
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
                            if (identityChanged) {
                                androidx.compose.material3.Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isDark) Color(0xFF2C2208) else Color(0xFFFFF8E1),
                                    border = androidx.compose.foundation.BorderStroke(
                                        0.75.dp,
                                        com.jayra.app.ui.theme.IOSYellow.copy(alpha = 0.65f)
                                    ),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = null,
                                                tint = com.jayra.app.ui.theme.IOSYellow,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Kode keamanan Anda dengan $contactName telah berubah.",
                                                fontFamily = com.jayra.app.ui.theme.SFProFontFamily,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isDark) Color(0xFFFFF3CD) else Color(0xFF3A2E00),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Ini mungkin terjadi karena $contactName menginstal ulang Jayra atau mengganti perangkat. Verifikasi atau percayai kunci baru untuk melanjutkan chat.",
                                            fontFamily = com.jayra.app.ui.theme.SFProFontFamily,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            color = if (isDark) Color(0xFFE5D4A1) else Color(0xFF5C4B12)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                                        ) {
                                            androidx.compose.material3.OutlinedButton(
                                                onClick = { showE2EESheet = true },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = "Lihat Kode",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
                                                )
                                            }
                                            androidx.compose.material3.Button(
                                                enabled = !isTrustingKey,
                                                onClick = {
                                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                                        isTrustingKey = true
                                                        val fs = runCatching { com.google.firebase.firestore.FirebaseFirestore.getInstance() }.getOrNull()
                                                        com.jayra.app.security.JayraSignalManager.trustLatestIdentity(context, myUid, peerUid, fs)
                                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                                            identityChanged = false
                                                            isTrustingKey = false
                                                            val failedText = uiState.messages.lastOrNull {
                                                                it.isMine && (
                                                                    it.status == MessageStatus.FAILED ||
                                                                        it.status == MessageStatus.FAILED_ENCRYPTION
                                                                    )
                                                            }?.text
                                                            if (!failedText.isNullOrBlank()) {
                                                                onSendMessage(failedText)
                                                            }
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                                    containerColor = Color(0xFF34C759),
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = if (isTrustingKey) "Memproses..." else "Percayai",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                }
            }

            if (isLoadingOlderMessages) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .size(20.dp),
                    color = JayraBlue,
                    strokeWidth = 2.dp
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
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Scroll to bottom",
                        tint = JayraBlue,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }

    if (showAttachmentSheet) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { showAttachmentSheet = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                Text(
                    text = "Lampirkan",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (isDark) Color.White else Color.Black,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AttachmentOptionItem(
                        icon = Icons.Rounded.PhotoLibrary,
                        label = "Foto & Video",
                        backgroundColor = Color(0xFF0A84FF),
                        onClick = {
                            showAttachmentSheet = false
                            mediaPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Rounded.Poll,
                        label = "Poling",
                        backgroundColor = JayraBlue,
                        onClick = {
                            showAttachmentSheet = false
                            onNavigateToCreatePoll(chatId)
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Rounded.Checklist,
                        label = "Tugas",
                        backgroundColor = JayraSuccessGreen,
                        onClick = {
                            showAttachmentSheet = false
                            onNavigateToCreateChecklist(chatId)
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Rounded.Mic,
                        label = "Suara",
                        backgroundColor = JayraOrange,
                        onClick = {
                            showAttachmentSheet = false
                            onNavigateToVoiceTrimmer(chatId)
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Rounded.LocationOn,
                        label = "Lokasi",
                        backgroundColor = Color(0xFF4CAF50),
                        onClick = {
                            showAttachmentSheet = false
                            onNavigateToLocation(chatId)
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Rounded.Person,
                        label = "Kontak",
                        backgroundColor = Color(0xFFFF9800),
                        onClick = {
                            showAttachmentSheet = false
                            onNavigateToContact(chatId)
                        }
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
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
