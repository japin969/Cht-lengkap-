package com.jayra.app.ui.chatroom
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosPullDownMenu
import com.jayra.app.ui.ios.IosMenuItem
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosGlyphIcon
import com.jayra.app.ui.ios.IosSymbols

import com.jayra.app.ui.ios.IosUiColors

import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.alexzhirkevich.cupertino.CupertinoActivityIndicator
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.jayra.app.model.Poll
import com.jayra.app.model.PollOption
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import com.jayra.app.R
import android.view.HapticFeedbackConstants
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.model.Message
import com.jayra.app.model.MessageStatus
import com.jayra.app.model.Checklist
import com.jayra.app.model.ChecklistItem
import com.jayra.app.model.Reaction
import com.jayra.app.model.RichTextEditorConfig
import com.jayra.app.model.RichTextFormatOption
import com.jayra.app.ui.theme.JayraBlue
import com.jayra.app.ui.theme.JayraBubbleInDark
import com.jayra.app.ui.theme.JayraBubbleInLight
import com.jayra.app.ui.theme.JayraBubbleOutDark
import com.jayra.app.ui.theme.JayraBubbleOutLight
import com.jayra.app.ui.theme.JayraDangerRed
import com.jayra.app.ui.theme.JayraDarkChatBg
import com.jayra.app.ui.theme.JayraInputDark
import com.jayra.app.ui.theme.JayraInputLight
import com.jayra.app.ui.theme.JayraLightChatBg
import com.jayra.app.ui.theme.JayraReplyDark
import com.jayra.app.ui.theme.JayraReplyLight
import com.jayra.app.ui.theme.JayraSubtext
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.util.MarkdownParser
import com.jayra.app.security.EncryptedMediaHelper
import com.jayra.app.security.EncryptedMediaPayload
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.jayra.app.util.EmojiParser
import com.jayra.app.util.glassSurfaceV2
import com.jayra.app.util.GlassEffectPrefs
import com.jayra.app.ui.theme.LiquidGlassSpecV2

private val SENDER_NAME_PALETTE = listOf(
    Color(0xFFFF9500), Color(0xFF34C759), Color(0xFF5856D6),
    Color(0xFFFF2D55), Color(0xFFAF52DE), Color(0xFF5AC8FA), Color(0xFFFF3B30)
)

@Composable
fun DateSeparator(dateText: String) {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val bg = if (isDark) Color(0xFF2C2C2E).copy(alpha = 0.88f) else Color(0xFFE5E5EA).copy(alpha = 0.92f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(bg)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            IosText(
                text = dateText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDark) Color(0xFFF2F2F7) else Color(0xFF3A3A3C)
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: Message,
    isOutgoing: Boolean,
    onReactionClick: (String) -> Unit,
    onReplyClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onCopyClick: () -> Unit,
    onEditClick: () -> Unit = {},
    onPinClick: () -> Unit = {},
    onForwardClick: () -> Unit = {},
    onToggleChecklistItem: (String) -> Unit = {},
    onReactionLongClick: (String) -> Unit = {},
    onFailedStatusClick: () -> Unit = {},
    onResendClick: () -> Unit = {},
    onSystemMessageClick: () -> Unit = {},
    isSearchHighlighted: Boolean = false,
    isPinHighlighted: Boolean = false,
    onShowToast: (String, Boolean) -> Unit = { _, _ -> }
) {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    var showMenu by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var appeared by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(message.id) { appeared = true }
    val appearScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "message_appear_scale"
    )
    val appearAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(160),
        label = "message_appear_alpha"
    )
    val bubbleInteraction = remember { MutableInteractionSource() }
    val bubblePressed by bubbleInteraction.collectIsPressedAsState()
    val bubbleScale by animateFloatAsState(
        targetValue = if (bubblePressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "message_bubble_jelly"
    )
    val bubbleView = LocalView.current

    // Explicit message-type detection for contextual menu visibility.
    val menuMediaPayload = remember(message.text) { EncryptedMediaHelper.parseMediaPayload(message.text) }
    val menuTrim = message.text.trimStart()
    val menuAfterFirstToken = if (menuTrim.isNotEmpty() && menuTrim[0].code > 127 && !menuTrim[0].isLetterOrDigit()) {
        menuTrim.substringAfter(" ", "")
    } else ""
    val menuParsedTask = remember(message.text, message.id) { parseTaskChecklistFromText(message.text, message.id) }
    val menuIsChecklist = message.checklistItems.isNotEmpty() || menuParsedTask != null
    val menuIsVoice = message.voiceDurationMillis != null ||
        menuMediaPayload?.type == "audio" ||
        menuTrim.startsWith("[Voice Note") ||
        menuAfterFirstToken.startsWith("[Voice Note")
    val menuIsPoll = menuTrim.startsWith("Poling:") ||
        menuAfterFirstToken.startsWith("Poling:") ||
        menuTrim.startsWith("Kuis:") ||
        menuAfterFirstToken.startsWith("Kuis:")
    val menuIsContact = menuTrim.startsWith("[Kontak]") || menuAfterFirstToken.startsWith("[Kontak]")
    val menuIsDoc = menuTrim.startsWith("[Dokumen]") || menuAfterFirstToken.startsWith("[Dokumen]")
    val menuHasMedia = !message.mediaUrl.isNullOrBlank() || !message.stickerUrl.isNullOrBlank() ||
        !message.gifUrl.isNullOrBlank() || menuMediaPayload != null
    val menuIsNonText = menuIsChecklist || menuIsVoice || menuIsPoll || menuIsContact || menuIsDoc || menuHasMedia
    val isCopyableText = !menuIsNonText && message.text.isNotBlank()
    val isEditable = message.isMine && !menuIsNonText && message.text.isNotBlank()

    // #25 System bubble (pill center)
    if (!message.systemText.isNullOrBlank()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA))
                    .clickable { onSystemMessageClick() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                IosText(
                    text = message.systemText ?: "",
                    fontSize = 13.sp,
                    color = if (isDark) Color(0xFFEBEBF5) else Color(0xFF3C3C43),
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    // Telegram iOS style: 20dp radius with a subtle tail corner.
    val bubbleShape = if (isOutgoing) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
    }
    val bubbleBg = if (isOutgoing) {
        if (isDark) Color(0xFF2B5278) else Color(0xFFD9FDD3)
    } else {
        if (isDark) Color(0xFF262628) else Color(0xFFE9E9EB)
    }
    val textColor = if (isOutgoing && isDark) Color.White else if (isDark) Color(0xFFF5F5F7) else Color(0xFF111B21)
    val secondary = if (isOutgoing && isDark) Color.White.copy(alpha = 0.78f) else if (isOutgoing) Color(0xFF667781) else Color(0xFF8E8E93)
    val replyAccent = if (isOutgoing && isDark) Color.White.copy(alpha = 0.92f) else if (isDark) Color(0xFF34C759) else Color(0xFF128C4A)

    // #19 palette sender deterministic
    val senderColor = remember(message.senderId) {
        if (message.senderId.isBlank()) SENDER_NAME_PALETTE[0]
        else SENDER_NAME_PALETTE[(message.senderId.hashCode() and 0x7FFFFFFF) % SENDER_NAME_PALETTE.size]
    }

    Box(modifier = Modifier.fillMaxWidth()) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .graphicsLayer {
                    scaleX = bubbleScale * appearScale
                    scaleY = bubbleScale * appearScale
                    alpha = appearAlpha
                }
                .shadow(0.5.dp, bubbleShape)
                .clip(bubbleShape)
                .background(if (bubblePressed) bubbleBg.copy(alpha = 0.86f) else bubbleBg)
                .then(
                    if (isSearchHighlighted || isPinHighlighted) {
                        Modifier.border(
                            2.dp,
                            if (isSearchHighlighted) Color(0xFFFFD60A) else Color(0xFF0A84FF).copy(alpha = 0.9f),
                            bubbleShape
                        )
                    } else Modifier
                )
                .combinedClickable(
                    interactionSource = bubbleInteraction,
                    indication = null,
                    onClick = {},
                    onLongClick = {
                        bubbleView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        showMenu = true
                    }
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("bubble_${message.id}")
        ) {
            Column {
                if (!isOutgoing && message.senderName.isNotBlank() && message.senderName != "Me") {
                    IosText(message.senderName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = senderColor, modifier = Modifier.padding(bottom = 2.dp))
                }

                // #20 Forwarded (WhatsApp iOS style)
                if (message.isForwarded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(bottom = 3.dp)
                    ) {
                        IosIcon(
                            imageVector = IosSymbols.Forward,
                            contentDescription = "Diteruskan",
                            tint = secondary,
                            modifier = Modifier.size(12.dp)
                        )
                        IosText(
                            "Diteruskan",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondary,
                            maxLines = 1
                        )
                    }
                }

                // Telegram iOS reply quote: accent vertical bar on the left.
                if (!message.replyToText.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(3.dp).height(30.dp).clip(RoundedCornerShape(1.5.dp)).background(replyAccent))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            IosText(
                                message.replyToSender ?: "Balasan",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = replyAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IosText(
                                MarkdownParser.parse(message.replyToText ?: ""),
                                fontSize = 13.sp,
                                color = secondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val mediaPayload = remember(message.text) {
                    EncryptedMediaHelper.parseMediaPayload(message.text)
                }
                val rawTrim = message.text.trimStart()
                val afterFirstToken = if (rawTrim.isNotEmpty() && rawTrim[0].code > 127 && !rawTrim[0].isLetterOrDigit()) {
                    rawTrim.substringAfter(" ", "")
                } else {
                    ""
                }
                val parsedTaskChecklist = remember(message.text, message.id) { parseTaskChecklistFromText(message.text, message.id) }
                val isChecklist = message.checklistItems.isNotEmpty() || parsedTaskChecklist != null
                val isVoice = message.voiceDurationMillis != null ||
                    mediaPayload?.type == "audio" ||
                    rawTrim.startsWith("[Voice Note") ||
                    afterFirstToken.startsWith("[Voice Note")
                val isPoll = rawTrim.startsWith("Poling:") ||
                    afterFirstToken.startsWith("Poling:") ||
                    rawTrim.startsWith("Kuis:") ||
                    afterFirstToken.startsWith("Kuis:")
                val isContact = rawTrim.startsWith("[Kontak]") ||
                    afterFirstToken.startsWith("[Kontak]")
                val isDoc = rawTrim.startsWith("[Dokumen]") ||
                    afterFirstToken.startsWith("[Dokumen]")

                when {
                    !message.mediaUrl.isNullOrBlank() -> AsyncImage(
                        model = message.mediaUrl,
                        contentDescription = "Media",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.widthIn(max = 260.dp).height(200.dp).clip(RoundedCornerShape(14.dp))
                    )
                    !message.stickerUrl.isNullOrBlank() -> AsyncImage(
                        model = message.stickerUrl,
                        contentDescription = "Sticker",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(120.dp)
                    )
                    !message.gifUrl.isNullOrBlank() -> AsyncImage(
                        model = message.gifUrl,
                        contentDescription = "GIF",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.widthIn(max = 240.dp).height(160.dp).clip(RoundedCornerShape(12.dp))
                    )
                    isChecklist -> ChecklistBubble(
                        checklist = com.jayra.app.model.Checklist(
                            id = message.id,
                            title = (message.checklistTitle ?: parsedTaskChecklist?.title ?: "Daftar Tugas"),
                            items = if (message.checklistItems.isNotEmpty()) message.checklistItems else (parsedTaskChecklist?.items ?: emptyList()),
                            allowOthersToToggle = message.allowOthersToToggle
                        ),
                        onToggleItem = onToggleChecklistItem
                    )
                    isVoice -> {
                        VoiceNoteBubble(
                            messageId = message.id,
                            durationMillis = message.voiceDurationMillis ?: 5_000L,
                            waveform = message.voiceWaveform,
                            filePath = message.voiceFilePath,
                            mediaPayload = mediaPayload
                        )
                    }
                    isPoll -> {
                        val lines = remember(message.text) { message.text.lines() }
                        val header = lines.firstOrNull().orEmpty()
                        val headerTrim = header.trimStart()
                        val headerAfter = if (headerTrim.isNotEmpty() && headerTrim[0].code > 127 && !headerTrim[0].isLetterOrDigit()) {
                            headerTrim.substringAfter(" ", "")
                        } else {
                            ""
                        }
                        val quiz = headerTrim.startsWith("Kuis:") || headerAfter.startsWith("Kuis:")
                        val q = header.substringAfter(": ").trim()
                        val rawOpts = remember(message.text) {
                            lines.drop(1).filter { it.isNotBlank() }.map { l ->
                                l.replaceFirst(Regex("^\\d+\\.\\s*"), "")
                            }
                        }
                        if (rawOpts.isNotEmpty()) {
                            val pollCtx = androidx.compose.ui.platform.LocalContext.current
                            val currentUid = remember {
                                runCatching {
                                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                                }.getOrNull().orEmpty()
                            }
                            val pollVotesState = remember(message.chatId, message.id) {
                                androidx.compose.runtime.mutableStateOf<Map<String, List<Int>>>(emptyMap())
                            }
                            androidx.compose.runtime.DisposableEffect(message.chatId, message.id) {
                                if (message.chatId.isBlank() || message.id.isBlank()) {
                                    onDispose {}
                                } else {
                                    val reg = runCatching {
                                        com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                            .collection("chats").document(message.chatId)
                                            .collection("messages").document(message.id)
                                            .addSnapshotListener { snap, _ ->
                                                val rawMap = snap?.get("pollVotes") as? Map<*, *> ?: return@addSnapshotListener
                                                val parsed = buildMap<String, List<Int>> {
                                                    rawMap.forEach { (k, v) ->
                                                        val uidKey = k as? String ?: return@forEach
                                                        val list = (v as? List<*>)?.mapNotNull { item ->
                                                            (item as? Number)?.toInt()
                                                        }?.filter { it in rawOpts.indices }?.distinct().orEmpty()
                                                        if (list.isNotEmpty()) put(uidKey, list)
                                                    }
                                                }
                                                pollVotesState.value = parsed
                                            }
                                    }.getOrNull()
                                    onDispose { reg?.remove() }
                                }
                            }
                            val allowMultiple = !quiz
                            val votesMap = pollVotesState.value
                            val allVotes = remember(votesMap) {
                                votesMap.entries.flatMap { (voterUid, idxs) ->
                                    idxs.map { idx -> com.jayra.app.model.Vote(userId = voterUid, optionIndex = idx) }
                                }
                            }
                            val opts = remember(rawOpts, allVotes) {
                                rawOpts.mapIndexed { idx, txt ->
                                    PollOption(text = txt, voteCount = allVotes.count { it.optionIndex == idx })
                                }
                            }
                            PollBubble(
                                poll = Poll(
                                    id = message.id,
                                    question = q.ifBlank { "Polling" },
                                    options = opts,
                                    isQuiz = quiz,
                                    isAnonymous = !quiz,
                                    allowMultiple = allowMultiple,
                                    votes = allVotes
                                ),
                                currentUserId = currentUid.takeIf { it.isNotBlank() },
                                onVote = { optionIndex ->
                                    if (currentUid.isBlank() || message.chatId.isBlank() || message.id.isBlank()) {
                                        onShowToast("Tidak dapat menyimpan suara saat ini", true)
                                    } else {
                                        val prev = pollVotesState.value
                                        val cur = prev[currentUid].orEmpty()
                                        val next = if (allowMultiple) {
                                            if (optionIndex in cur) cur - optionIndex else (cur + optionIndex).distinct().take(12)
                                        } else {
                                            listOf(optionIndex)
                                        }
                                        pollVotesState.value = if (next.isEmpty()) prev - currentUid else prev + (currentUid to next)
                                        runCatching {
                                            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                                .collection("chats").document(message.chatId)
                                                .collection("messages").document(message.id)
                                                .update(
                                                    com.google.firebase.firestore.FieldPath.of("pollVotes", currentUid),
                                                    next
                                                )
                                                .addOnFailureListener { err ->
                                                    pollVotesState.value = prev
                                                    onShowToast("Gagal menyimpan suara: ${err.message?.take(40) ?: "izin ditolak"}", true)
                                                }
                                        }.onFailure { err ->
                                            pollVotesState.value = prev
                                            onShowToast("Gagal menyimpan suara: ${err.message?.take(40) ?: "error"}", true)
                                        }
                                    }
                                }
                            )
                        } else {
                            IosText(message.text, fontSize = 17.sp, lineHeight = 22.sp, color = textColor)
                        }
                    }
                    isContact -> {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val rawContact = message.text.substringAfter("[Kontak]").trim()
                        val contactLines = rawContact.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        val contactPhone = contactLines.getOrNull(1).orEmpty()
                        Row(
                            modifier = Modifier.clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                if (contactPhone.isNotBlank()) {
                                    val opened = runCatching {
                                        val dialIntent = android.content.Intent(
                                            android.content.Intent.ACTION_DIAL,
                                            android.net.Uri.parse("tel:${android.net.Uri.encode(contactPhone)}")
                                        ).apply {
                                            if (ctx !is android.app.Activity) {
                                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        }
                                        ctx.startActivity(dialIntent)
                                    }.isSuccess
                                    if (!opened) {
                                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Nomor kontak", contactPhone))
                                        onShowToast("Nomor disalin", false)
                                    }
                                } else if (rawContact.isNotBlank()) {
                                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Kontak", rawContact))
                                    onShowToast("Info kontak disalin", false)
                                }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF007AFF)), contentAlignment = Alignment.Center) {
                                com.jayra.app.ui.ios.IosGlyphIcon(com.jayra.app.ui.ios.IosGlyph.PERSON, Color.White, Modifier.size(20.dp))
                            }
                            Column {
                                IosText("Kartu Kontak", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF007AFF))
                                IosText(rawContact, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textColor)
                            }
                        }
                    }
                    isDoc -> {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val docName = message.text.substringAfter("[Dokumen]").trim()
                        Row(
                            modifier = Modifier.clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                if (docName.isNotBlank()) {
                                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Nama dokumen", docName))
                                    onShowToast("Nama dokumen disalin", false)
                                }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF007AFF)), contentAlignment = Alignment.Center) {
                                com.jayra.app.ui.ios.IosGlyphIcon(com.jayra.app.ui.ios.IosGlyph.SHARE, Color.White, Modifier.size(19.dp), strokeWidth = 1.7.dp)
                            }
                            Column {
                                IosText(docName, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                IosText("Dokumen", fontSize = 12.sp, color = secondary)
                            }
                        }
                    }
                    mediaPayload != null -> {
                        EncryptedMediaBubble(payload = mediaPayload, isDark = isDark)
                    }
                    else -> {
                        val rawJsonGuard = remember(message.text) {
                            val t = message.text.trim()
                            (t.startsWith("{") && t.endsWith("}") && t.contains("\"jayra_media\"")) ||
                                (t.startsWith("{") && t.endsWith("}") && t.contains("\"key\"") && t.contains("\"iv\""))
                        }
                        val parsedBody = remember(message.text) { MarkdownParser.parse(message.text) }
                        IosText(
                            text = if (rawJsonGuard) androidx.compose.ui.text.AnnotatedString("Media") else parsedBody,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            color = textColor
                        )
                    }
                }

                // #33 Link preview
                if (!message.linkPreviewTitle.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF000000).copy(alpha = 0.05f)).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!message.linkPreviewImageUrl.isNullOrBlank()) {
                            AsyncImage(message.linkPreviewImageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
                            Spacer(Modifier.width(8.dp))
                        }
                        Column {
                            IosText(message.linkPreviewTitle ?: "", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!message.linkPreviewDescription.isNullOrBlank()) {
                                IosText(message.linkPreviewDescription, fontSize = 12.sp, color = secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // #16 Time + #17/#18 status
                Row(Modifier.align(Alignment.End).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (message.disappearingSeconds != null) {
                        IosIcon(painterResource(R.drawable.ic_pending_clock), "Timer", tint = secondary, modifier = Modifier.size(11.dp))
                        Spacer(Modifier.width(3.dp))
                    }
                    if (message.edited) {
                        IosText("diedit", fontSize = 12.sp, color = secondary)
                        Spacer(Modifier.width(4.dp))
                    }
                    IosText(message.timestamp, fontSize = 13.sp, color = secondary)
                    if (isOutgoing) {
                        Spacer(Modifier.width(4.dp))
                        val pendingTint = secondary
                        val readTint = if (isDark) Color(0xFF53BDEB) else Color(0xFF34B7F1)
                        when (message.status) {
                            MessageStatus.SENDING -> IosIcon(painterResource(R.drawable.ic_pending_clock), "Pending", tint = pendingTint, modifier = Modifier.size(13.dp))
                            MessageStatus.SENT -> IosIcon(painterResource(R.drawable.ic_check), "Sent", tint = pendingTint, modifier = Modifier.size(15.dp))
                            MessageStatus.DELIVERED -> IosIcon(painterResource(R.drawable.ic_double_check), "Delivered", tint = pendingTint, modifier = Modifier.size(16.dp))
                            MessageStatus.READ -> IosIcon(painterResource(R.drawable.ic_double_check), "Read", tint = readTint, modifier = Modifier.size(16.dp))
                            MessageStatus.FAILED,
                            MessageStatus.FAILED_ENCRYPTION,
                            MessageStatus.FAILED_NETWORK -> Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onFailedStatusClick() },
                                contentAlignment = Alignment.Center
                            ) {
                                com.jayra.app.ui.ios.IosGlyphIcon(
                                    com.jayra.app.ui.ios.IosGlyph.WARNING,
                                    Color(0xFFFF3B30),
                                    Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                // Raw exception text under the failed bubble (no tap needed).
                if ((message.status == MessageStatus.FAILED ||
                        message.status == MessageStatus.FAILED_ENCRYPTION ||
                        message.status == MessageStatus.FAILED_NETWORK) &&
                    !message.errorMessage.isNullOrBlank()
                ) {
                    Spacer(Modifier.height(4.dp))
                    IosText(
                        text = message.errorMessage!!,
                        fontSize = 11.sp,
                        color = Color(0xFFFF453A),
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }

            val pinActive = message.isPinActive()
            val bubbleMenuItems = buildList {
                if (message.status == MessageStatus.FAILED ||
                    message.status == MessageStatus.FAILED_ENCRYPTION ||
                    message.status == MessageStatus.FAILED_NETWORK
                ) {
                    add(IosMenuItem(label = "Kirim ulang", icon = IosSymbols.Forward, onClick = { onResendClick(); showMenu = false }))
                }
                add(IosMenuItem(label = "Balas", icon = IosSymbols.Reply, onClick = { onReplyClick(); showMenu = false }))
                add(IosMenuItem(label = "Teruskan", icon = IosSymbols.Forward, onClick = { onForwardClick(); showMenu = false }))
                if (isCopyableText) {
                    add(IosMenuItem(label = "Salin", icon = IosSymbols.Copy, onClick = { onCopyClick(); showMenu = false }))
                }
                add(IosMenuItem(
                    label = if (pinActive) "Lepas Sematan" else "Sematkan",
                    icon = if (pinActive) IosSymbols.PinFill else IosSymbols.Pin,
                    onClick = { onPinClick(); showMenu = false }
                ))
                add(IosMenuItem(label = "Reaksi", icon = IosSymbols.Smiley, onClick = {
                    showMenu = false
                    showEmojiPicker = true
                }))
                if (isEditable) {
                    add(IosMenuItem(label = "Edit", icon = IosSymbols.Edit, onClick = { onEditClick(); showMenu = false }))
                }
                add(IosMenuItem(label = "Hapus", isDestructive = true, icon = IosSymbols.Trash, onClick = { onDeleteClick(); showMenu = false }))
            }
            IosMessageContextMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                items = bubbleMenuItems,
                isDark = isDark,
                isOutgoing = isOutgoing,
                onPickReaction = { emoji ->
                    onReactionClick(emoji)
                    showMenu = false
                },
                onMoreEmoji = {
                    showMenu = false
                    showEmojiPicker = true
                }
            )
    }

        // Reaction chips attached to the bottom edge of the bubble.
        if (message.reactions.isNotEmpty()) {
            Row(
                modifier = Modifier.offset(y = (-7).dp).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                message.reactions.forEach { r ->
                    val accent = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (r.userReacted) accent.copy(alpha = 0.26f)
                                else if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.94f) else Color.White
                            )
                            .border(
                                0.5.dp,
                                if (r.userReacted) accent.copy(alpha = 0.65f)
                                else if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onReactionClick(r.emoji) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IosText(EmojiParser.parse(r.emoji), fontSize = 15.sp)
                            if (r.count > 1) {
                                Spacer(modifier = Modifier.width(4.dp))
                                IosText(
                                    r.count.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (r.userReacted) accent else if (isDark) Color(0xFFEBEBF5) else Color(0xFF3C3C43)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    }

    if (showEmojiPicker) {
        EmojiPickerDialog(
            isDark = isDark,
            onDismiss = { showEmojiPicker = false },
            onPick = { emoji ->
                onReactionClick(emoji)
                showEmojiPicker = false
            }
        )
    }
}

private val QUICK_REACTIONS = listOf("❤️", "👍", "🔥", "😂", "😮", "😢")

private val FULL_EMOJIS = listOf(
    "❤️", "👍", "👎", "🔥", "😂", "🤣", "😮", "😢", "😍", "🥰", "😘", "😎",
    "🤔", "🙏", "👏", "💪", "🎉", "🥳", "😡", "🤯", "😴", "🤗", "🫡", "🤝",
    "👀", "💯", "✨", "💔", "💖", "👌", "✌️", "🤞", "😇", "🥲", "😅", "🙄",
    "😬", "😱", "🤩", "🥺", "😭", "😤", "🤮", "🤢", "🤒", "🤕", "😷", "🤠"
)

@Composable
private fun EmojiReactionCapsule(
    isDark: Boolean,
    onPick: (String) -> Unit,
    onMore: () -> Unit
) {
    Row(
        modifier = Modifier
            .shadow(12.dp, RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .background(if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.92f) else Color(0xFFF9F9FB).copy(alpha = 0.96f))
            .border(
                0.5.dp,
                if (isDark) Color(0xFF3A3A3C) else Color(0xFFC6C6C8),
                RoundedCornerShape(26.dp)
            )
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        QUICK_REACTIONS.forEach { emoji ->
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable { onPick(emoji) }
                    .testTag("quick_reaction_$emoji"),
                contentAlignment = Alignment.Center
            ) {
                IosText(EmojiParser.parse(emoji), fontSize = 23.sp)
            }
        }
        Box(
            modifier = Modifier
                .padding(start = 2.dp)
                .size(30.dp)
                .clip(CircleShape)
                .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.07f))
                .clickable { onMore() }
                .testTag("reaction_more_button"),
            contentAlignment = Alignment.Center
        ) {
            IosIcon(
                imageVector = CupertinoIcons.Default.Plus,
                contentDescription = "Semua emoji",
                tint = if (isDark) Color(0xFFEBEBF5) else Color(0xFF3C3C43),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * WhatsApp-iOS style context menu: emoji reaction capsule on top, then the
 * action card below in a single column (never overlapping each other).
 */
@Composable
private fun IosMessageContextMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<IosMenuItem>,
    isDark: Boolean,
    isOutgoing: Boolean,
    onPickReaction: (String) -> Unit,
    onMoreEmoji: () -> Unit
) {
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) { transitionState.targetState = expanded }
    if (!expanded && !transitionState.currentState && !transitionState.targetState) return

    val alignment = if (isOutgoing) Alignment.TopEnd else Alignment.TopStart
    val origin = if (isOutgoing) androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
        else androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
    val menuBg = if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.92f) else Color(0xFFFFFFFF).copy(alpha = 0.95f)
    val menuBorder = if (isDark) Color(0xFF3A3A3C) else Color(0xFFC6C6C8)
    val dividerColor = if (isDark) Color(0xFF3A3A3C) else Color(0xFFC6C6C8)

    Popup(
        alignment = alignment,
        offset = IntOffset(0, 52),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visibleState = transitionState,
            enter = fadeIn(tween(130)) + scaleIn(
                initialScale = 0.86f,
                transformOrigin = origin,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                targetScale = 0.90f,
                transformOrigin = origin,
                animationSpec = tween(110)
            )
        ) {
            Column(
                horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EmojiReactionCapsule(
                    isDark = isDark,
                    onPick = onPickReaction,
                    onMore = onMoreEmoji
                )
                Column(
                    modifier = Modifier
                        .width(232.dp)
                        .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.45f))
                        .clip(RoundedCornerShape(18.dp))
                        .background(menuBg)
                        .border(0.5.dp, menuBorder, RoundedCornerShape(18.dp))
                ) {
                    items.forEachIndexed { index, item ->
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val rowHighlight by androidx.compose.animation.animateColorAsState(
                            targetValue = if (pressed) Color.White.copy(alpha = 0.08f) else Color.Transparent,
                            animationSpec = tween(90),
                            label = "ctx_menu_press"
                        )
                        val contentColor = if (item.isDestructive) Color(0xFFFF453A) else if (isDark) Color.White else Color.Black
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .background(rowHighlight)
                                .clickable(interactionSource = interaction, indication = null) {
                                    onDismissRequest()
                                    item.onClick()
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.icon != null) {
                                IosIcon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            IosText(
                                text = item.label,
                                color = contentColor,
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (index < items.lastIndex) {
                            val nextDestructive = !item.isDestructive && items[index + 1].isDestructive
                            if (nextDestructive) {
                                Spacer(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .background(if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.04f))
                                )
                            }
                            Box(Modifier.fillMaxWidth().height(0.5.dp).background(dividerColor))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmojiPickerDialog(
    isDark: Boolean,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 16.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (isDark) Color(0xFF1C1C1E) else Color(0xFFF9F9FB))
                    .border(
                        0.5.dp,
                        if (isDark) Color(0xFF3A3A3C) else Color(0xFFC6C6C8),
                        RoundedCornerShape(22.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                IosText(
                    text = "Pilih Reaksi",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) Color.White else Color.Black,
                    modifier = Modifier.padding(start = 6.dp, bottom = 10.dp)
                )
                FULL_EMOJIS.chunked(6).forEach { rowEmojis ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        rowEmojis.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onPick(emoji) },
                                contentAlignment = Alignment.Center
                            ) {
                                IosText(EmojiParser.parse(emoji), fontSize = 26.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TypingIndicatorBubble() {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val bg = if (isDark) JayraBubbleInDark else JayraBubbleInLight

    val infiniteTransition = rememberInfiniteTransition(label = "typing_dots")
    val dot1 by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "dot1"
    )
    val dot2 by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, delayMillis = 150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "dot2"
    )
    val dot3 by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, delayMillis = 300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "dot3"
    )

    Box(
        modifier = Modifier
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 0.dp, bottomEnd = 12.dp))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .offset(y = dot1.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(JayraSubtext)
            )
            Box(
                modifier = Modifier
                    .offset(y = dot2.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(JayraSubtext)
            )
            Box(
                modifier = Modifier
                    .offset(y = dot3.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(JayraSubtext)
            )
        }
    }
}

@Composable
fun ChatInputBar(
    editorValue: TextFieldValue,
    onEditorValueChange: (TextFieldValue) -> Unit,
    onApplyFormat: (RichTextFormatOption) -> Unit,
    onSend: () -> Unit,
    replyTo: Message?,
    onCancelReply: () -> Unit,
    editingMessage: Message? = null,
    onCancelEdit: () -> Unit = {},
    onSaveEdit: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onAiClick: () -> Unit = {},
    showVoiceButton: Boolean = false,
    isVoiceRecording: Boolean = false,
    isVoiceLocked: Boolean = false,
    voiceDurationMs: Long = 0L,
    onVoiceStart: () -> Boolean = { false },
    onVoiceFinish: (Boolean) -> Unit = {},
    onVoiceLock: () -> Unit = {},
    config: RichTextEditorConfig = RichTextEditorConfig(),
    hasPendingAttachment: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = com.jayra.app.ui.theme.LocalJayraDarkTheme.current
    val bg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFF7F7F9)
    val glassTier = remember(GlassEffectPrefs.enabledState.value) {
        GlassEffectPrefs.resolveTier()
    }
    val glassSpec = remember(glassTier, isDark) {
        LiquidGlassSpecV2.forTier(glassTier, isDark)
    }

    val hairlineColor = if (isDark) Color(0xFF2C2C2E) else Color(0xFFD1D1D6)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isDark) Color(0xFF000000) else Color(0xFFF7F7FA))
            .padding(top = 4.dp, bottom = 6.dp)
    ) {
        val barCardBg = if (isDark) Color(0xFF1C1C1E) else Color.White
        val barHairline = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
        val barAccent = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
        // Compact iOS edit bar: pencil + label + excerpt + small X + save check.
        if (editingMessage != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(barCardBg)
                    .border(0.5.dp, barHairline, RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IosIcon(
                    imageVector = IosSymbols.Edit,
                    contentDescription = null,
                    tint = barAccent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    IosText(
                        text = "Edit pesan",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = barAccent
                    )
                    IosText(
                        text = editingMessage.text.ifBlank { " " },
                        fontSize = 13.sp,
                        color = JayraSubtext,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = onCancelEdit
                        )
                        .testTag("cancel_edit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    IosGlyphIcon(
                        glyph = com.jayra.app.ui.ios.IosGlyph.CLOSE,
                        tint = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73),
                        modifier = Modifier.size(12.dp)
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(barAccent)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = onSaveEdit
                        )
                        .testTag("save_edit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    IosGlyphIcon(
                        glyph = com.jayra.app.ui.ios.IosGlyph.CHECK,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
        }
        // Compact iOS reply bar.
        if (replyTo != null && editingMessage == null) {
            val replyPreviewAnnotated = remember(replyTo.text) {
                MarkdownParser.parse(replyTo.text)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(barCardBg)
                    .border(0.5.dp, barHairline, RoundedCornerShape(16.dp))
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(barAccent)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    IosText(
                        text = "${config.replyPrefixLabel} ${replyTo.senderName}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = barAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IosText(
                        text = replyPreviewAnnotated,
                        fontSize = 13.sp,
                        color = JayraSubtext,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = onCancelReply
                        )
                        .testTag("cancel_reply_button"),
                    contentAlignment = Alignment.Center
                ) {
                    IosGlyphIcon(
                        glyph = com.jayra.app.ui.ios.IosGlyph.CLOSE,
                        tint = if (isDark) Color(0xFF8E8E93) else Color(0xFF6E6E73),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        // Fase 21.2: Rich Text Editor dengan Toolbar pemformatan & TextField multi-baris
        RichTextEditor(
            value = editorValue,
            onValueChange = onEditorValueChange,
            onFormatSelected = onApplyFormat,
            onSend = onSend,
            onAttachClick = onAttachClick,
            onAiClick = onAiClick,
            showVoiceButton = showVoiceButton,
            isVoiceRecording = isVoiceRecording,
            isVoiceLocked = isVoiceLocked,
            voiceDurationMs = voiceDurationMs,
            onVoiceStart = onVoiceStart,
            onVoiceFinish = onVoiceFinish,
            onVoiceLock = onVoiceLock,
            config = config,
            hasPendingAttachment = hasPendingAttachment
        )
    }
}

@Composable
fun ChatInputBar(
    messageText: String,
    onMessageChange: (String) -> Unit,
    onSend: () -> Unit,
    replyTo: Message?,
    onCancelReply: () -> Unit,
    editingMessage: Message? = null,
    onCancelEdit: () -> Unit = {},
    onSaveEdit: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onAiClick: () -> Unit = {},
    config: RichTextEditorConfig = RichTextEditorConfig(),
    hasPendingAttachment: Boolean = false,
    modifier: Modifier = Modifier
) {
    var localFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = messageText,
                selection = TextRange(messageText.length)
            )
        )
    }

    LaunchedEffect(messageText) {
        if (localFieldValue.text != messageText) {
            localFieldValue = TextFieldValue(
                text = messageText,
                selection = TextRange(messageText.length)
            )
        }
    }

    ChatInputBar(
        editorValue = localFieldValue,
        onEditorValueChange = { updated ->
            localFieldValue = updated
            onMessageChange(updated.text)
        },
        onApplyFormat = { option ->
            val formatted = MarkdownParser.applyFormatting(localFieldValue, option)
            localFieldValue = formatted
            onMessageChange(formatted.text)
        },
        onSend = onSend,
        replyTo = replyTo,
        onCancelReply = onCancelReply,
        editingMessage = editingMessage,
        onCancelEdit = onCancelEdit,
        onSaveEdit = onSaveEdit,
        onAttachClick = onAttachClick,
        onAiClick = onAiClick,
        config = config,
        hasPendingAttachment = hasPendingAttachment,
        modifier = modifier
    )
}

@Preview(name = "Message Bubble Markdown Light", showBackground = true)
@Composable
private fun MessageBubbleMarkdownLightPreview() {
    JayraTheme(darkTheme = false) {
        Box(modifier = Modifier.background(JayraLightChatBg)) {
            Column(modifier = Modifier.padding(12.dp)) {
                DateSeparator(dateText = "Hari Ini")
                MessageBubble(
                    message = Message(
                        id = "preview_md_1",
                        senderId = "pavel",
                        senderName = "Pavel Durov",
                        text = "Uji **Tebal**, __Miring__, ~~Coret~~, `Monospace`, dan https://jayra.app!",
                        timestamp = "10:45",
                        status = MessageStatus.READ,
                        reactions = listOf(Reaction("🔥", 3, true))
                    ),
                    isOutgoing = false,
                    onReactionClick = {},
                    onReplyClick = {},
                    onDeleteClick = {},
                    onCopyClick = {}
                )
            }
        }
    }
}

@Preview(name = "Message Bubble Markdown Dark", showBackground = true)
@Composable
private fun MessageBubbleMarkdownDarkPreview() {
    JayraTheme(darkTheme = true) {
        Box(modifier = Modifier.background(JayraDarkChatBg)) {
            Column(modifier = Modifier.padding(12.dp)) {
                MessageBubble(
                    message = Message(
                        id = "preview_md_2",
                        senderId = "user_telegram_me",
                        senderName = "Me",
                        text = "Dokumentasi resmi di [Portal Jayra](https://jayra.app/docs) siap digunakan!",
                        timestamp = "10:46",
                        status = MessageStatus.READ
                    ),
                    isOutgoing = true,
                    onReactionClick = {},
                    onReplyClick = {},
                    onDeleteClick = {},
                    onCopyClick = {}
                )
                TypingIndicatorBubble()
            }
        }
    }
}


@Composable
fun EncryptedMediaBubble(
    payload: EncryptedMediaPayload,
    isDark: Boolean
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val mainHandler = androidx.compose.runtime.remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    androidx.compose.runtime.DisposableEffect(mainHandler) {
        onDispose { mainHandler.removeCallbacksAndMessages(null) }
    }
    val safeName = androidx.compose.runtime.remember(payload.fileName) {
        EncryptedMediaHelper.sanitizeFileName(payload.fileName.ifBlank { "file" })
    }

    var decryptedFile by androidx.compose.runtime.remember(payload.url) {
        androidx.compose.runtime.mutableStateOf<java.io.File?>(
            EncryptedMediaHelper.getCachedFile(context, payload)
        )
    }
    var isDownloading by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf(false) }
    var dlStage by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf("") }
    var dlPercent by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf(-1) }
    var loadFailed by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf(false) }
    var retryKey by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf(0) }
    var showFullScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var inlineError by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var pendingRiskyFile by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<java.io.File?>(null) }

    androidx.compose.runtime.LaunchedEffect(inlineError) {
        if (inlineError != null) {
            kotlinx.coroutines.delay(3200L)
            inlineError = null
        }
    }

    val launchExternal: (java.io.File) -> Unit = { file ->
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val guessed = android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase(java.util.Locale.ROOT))
            val mime = payload.mime.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: guessed ?: "*/*"
            val viewIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = android.content.Intent.createChooser(viewIntent, safeName).apply {
                if (context !is android.app.Activity) {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
        }.onFailure { err ->
            inlineError = if (err is android.content.ActivityNotFoundException) {
                "Tidak ada aplikasi untuk membuka file ini"
            } else {
                "Gagal membuka file"
            }
        }
    }

    val openExternal: (java.io.File) -> Unit = { file ->
        if (EncryptedMediaHelper.isRiskyExecutable(safeName, payload.mime)) {
            pendingRiskyFile = file
        } else {
            launchExternal(file)
        }
    }

    val startDownload: (Boolean) -> Unit = { autoOpenAfter ->
        if (!isDownloading && decryptedFile == null) {
            scope.launch {
                isDownloading = true
                loadFailed = false
                inlineError = null
                dlStage = "Mengunduh"
                dlPercent = 0
                val file = EncryptedMediaHelper.downloadAndDecrypt(
                    context = context,
                    payload = payload,
                    onProgress = { stage, pct ->
                        mainHandler.post {
                            dlStage = stage
                            dlPercent = pct
                        }
                    }
                )
                isDownloading = false
                dlPercent = -1
                if (file != null) {
                    decryptedFile = file
                    if (autoOpenAfter) {
                        when (payload.type) {
                            "video", "image" -> showFullScreen = true
                            "file" -> openExternal(file)
                        }
                    }
                } else {
                    loadFailed = true
                }
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(payload.url, retryKey) {
        if (payload.type == "image" && decryptedFile == null) {
            startDownload(false)
        }
    }

    val sizeLabel = rememberSizeLabel(payload.sizeBytes, decryptedFile)
    val subTextColor = if (isDark) Color(0xFF8E8E93) else Color(0xFF636366)
    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color(0xFFE5E5EA)

    androidx.compose.foundation.layout.Column {
        when (payload.type) {
            "file" -> {
                val ext = safeName.substringAfterLast('.', "").uppercase()
                    .takeIf { it.isNotBlank() && it.length <= 5 } ?: "FILE"
                val badgeColor = when (ext) {
                    "PDF" -> Color(0xFFFF3B30)
                    "ZIP", "RAR", "7Z", "TAR" -> Color(0xFFFF9F0A)
                    "APK", "XAPK", "APKS" -> Color(0xFF30D158)
                    "DOC", "DOCX", "TXT", "RTF" -> Color(0xFF0A84FF)
                    else -> Color(0xFF5E5CE6)
                }
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier
                        .widthIn(min = 225.dp, max = 278.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg)
                        .clickable {
                            val f = decryptedFile
                            if (f != null) openExternal(f) else startDownload(true)
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(badgeColor),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.text.BasicText(
                            text = ext,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = Color.White,
                                fontSize = if (ext.length >= 4) 10.sp else 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
                    androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                        androidx.compose.foundation.text.BasicText(
                            text = safeName,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = if (isDark) Color.White else Color.Black,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(2.dp))
                        val statusLine = when {
                            isDownloading -> if (dlPercent in 0..100) "$dlStage • $dlPercent%" else dlStage
                            loadFailed -> "Gagal • Ketuk coba lagi"
                            decryptedFile != null -> listOf(sizeLabel, "Siap dibuka • E2EE").filter { it.isNotBlank() }.joinToString(" • ")
                            else -> listOf(sizeLabel, "Ketuk unduh • E2EE").filter { it.isNotBlank() }.joinToString(" • ")
                        }
                        androidx.compose.foundation.text.BasicText(
                            text = statusLine,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = if (loadFailed) Color(0xFFFF453A) else subTextColor,
                                fontSize = 11.sp
                            ),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
                    if (isDownloading) {
                        com.jayra.app.ui.ios.IosActivityIndicator(color = Color(0xFF0A84FF), modifier = Modifier.size(20.dp))
                    } else if (decryptedFile == null) {
                        EncryptedGlyphDownload(tint = Color(0xFF0A84FF), modifier = Modifier.size(20.dp))
                    }
                }
            }

            "audio" -> {
                var isPlaying by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf(false) }
                var currentMs by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf(0) }
                var durationMs by androidx.compose.runtime.remember(payload.url) { androidx.compose.runtime.mutableStateOf(0) }
                val mpHolder = androidx.compose.runtime.remember(payload.url) { arrayOfNulls<android.media.MediaPlayer>(1) }

                androidx.compose.runtime.DisposableEffect(payload.url) {
                    onDispose {
                        runCatching { mpHolder[0]?.stop() }
                        runCatching { mpHolder[0]?.release() }
                        mpHolder[0] = null
                    }
                }
                androidx.compose.runtime.LaunchedEffect(isPlaying, payload.url) {
                    while (isPlaying) {
                        val mp = mpHolder[0]
                        if (mp != null) {
                            runCatching {
                                if (mp.isPlaying) {
                                    currentMs = mp.currentPosition
                                    if (mp.duration > 0) durationMs = mp.duration
                                } else {
                                    isPlaying = false
                                }
                            }.onFailure { isPlaying = false }
                        } else {
                            isPlaying = false
                        }
                        kotlinx.coroutines.delay(200L)
                    }
                }

                val toggleAudio: () -> Unit = {
                    val f = decryptedFile
                    if (f == null) {
                        startDownload(false)
                    } else {
                        val existing = mpHolder[0]
                        if (existing != null && isPlaying) {
                            runCatching { existing.pause() }
                            isPlaying = false
                        } else if (existing != null) {
                            runCatching { existing.start(); isPlaying = true }
                        } else {
                            runCatching {
                                val mp = android.media.MediaPlayer().apply {
                                    setDataSource(f.absolutePath)
                                    setOnPreparedListener { ready ->
                                        durationMs = ready.duration.coerceAtLeast(0)
                                        ready.start()
                                        isPlaying = true
                                    }
                                    setOnCompletionListener {
                                        isPlaying = false
                                        currentMs = 0
                                    }
                                    setOnErrorListener { _, _, _ ->
                                        isPlaying = false
                                        inlineError = "Format audio tidak didukung"
                                        true
                                    }
                                    prepareAsync()
                                }
                                mpHolder[0] = mp
                            }.onFailure {
                                inlineError = "Gagal memutar audio"
                                isPlaying = false
                            }
                        }
                    }
                }

                androidx.compose.foundation.layout.Row(
                    modifier = Modifier
                        .widthIn(min = 230.dp, max = 278.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardBg)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF0A84FF)).clickable { toggleAudio() },
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isDownloading -> com.jayra.app.ui.ios.IosActivityIndicator(color = Color.White, modifier = Modifier.size(18.dp))
                            decryptedFile == null -> EncryptedGlyphDownload(tint = Color.White, modifier = Modifier.size(18.dp))
                            isPlaying -> EncryptedGlyphPause(tint = Color.White, modifier = Modifier.size(16.dp))
                            else -> EncryptedGlyphPlay(tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
                    androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                        androidx.compose.foundation.text.BasicText(
                            text = if (payload.fileName.isBlank()) "Audio E2EE" else safeName,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = if (isDark) Color.White else Color.Black,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
                        val progress = if (durationMs > 0) (currentMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF0A84FF))
                            )
                        }
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(4.dp))
                        val timeText = when {
                            isDownloading -> if (dlPercent in 0..100) "$dlStage • $dlPercent%" else dlStage
                            loadFailed -> "Gagal • Ketuk ikon unduh"
                            durationMs > 0 -> "${formatMs(currentMs)} / ${formatMs(durationMs)}"
                            decryptedFile != null -> listOf(sizeLabel, "Siap putar • E2EE").filter { it.isNotBlank() }.joinToString(" • ")
                            else -> listOf(sizeLabel, "Ketuk unduh • E2EE").filter { it.isNotBlank() }.joinToString(" • ")
                        }
                        androidx.compose.foundation.text.BasicText(
                            text = timeText,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = if (loadFailed) Color(0xFFFF453A) else subTextColor,
                                fontSize = 11.sp
                            ),
                            maxLines = 1
                        )
                    }
                    if (decryptedFile != null) {
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(6.dp))
                        androidx.compose.foundation.text.BasicText(
                            text = "Buka",
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = Color(0xFF0A84FF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { decryptedFile?.let { openExternal(it) } }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .widthIn(min = 190.dp, max = 250.dp)
                        .height(210.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(cardBg)
                        .clickable {
                            val f = decryptedFile
                            when {
                                f != null -> showFullScreen = true
                                loadFailed -> if (payload.type == "image") retryKey++ else startDownload(true)
                                payload.type == "video" -> startDownload(true)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        decryptedFile != null && payload.type == "image" -> {
                            AsyncImage(
                                model = decryptedFile,
                                contentDescription = "Foto terenkripsi",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        payload.type == "video" -> {
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A0C)),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.18f))
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        isDownloading -> com.jayra.app.ui.ios.IosActivityIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                                        decryptedFile != null -> EncryptedGlyphPlay(tint = Color.White, modifier = Modifier.size(22.dp))
                                        else -> EncryptedGlyphDownload(tint = Color.White, modifier = Modifier.size(22.dp))
                                    }
                                }
                                val vLabel = when {
                                    isDownloading -> if (dlPercent in 0..100) "$dlStage • $dlPercent%" else dlStage
                                    loadFailed -> "Gagal • Ketuk coba lagi"
                                    decryptedFile != null -> listOf("Video E2EE", sizeLabel).filter { it.isNotBlank() }.joinToString(" • ")
                                    else -> listOf("Unduh Video", sizeLabel).filter { it.isNotBlank() }.joinToString(" • ")
                                }
                                androidx.compose.foundation.text.BasicText(
                                    text = vLabel,
                                    style = androidx.compose.ui.text.TextStyle(
                                        fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                        color = if (loadFailed) Color(0xFFFF453A) else Color.White.copy(alpha = 0.88f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                                )
                            }
                        }
                        loadFailed -> {
                            androidx.compose.foundation.text.BasicText(
                                text = "Gagal mendekripsi • Ketuk coba lagi",
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                    color = Color(0xFFFF453A),
                                    fontSize = 12.sp
                                ),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        else -> {
                            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                com.jayra.app.ui.ios.IosActivityIndicator(color = Color(0xFF0A84FF), modifier = Modifier.size(26.dp))
                                if (dlPercent in 0..100) {
                                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
                                    androidx.compose.foundation.text.BasicText(
                                        text = "$dlStage • $dlPercent%",
                                        style = androidx.compose.ui.text.TextStyle(
                                            fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                            color = subTextColor,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        androidx.compose.foundation.text.BasicText(
                            text = "E2EE",
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = Color(0xFF30D158),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }
        }

        val errMsg = inlineError
        if (!errMsg.isNullOrBlank()) {
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(4.dp))
            androidx.compose.foundation.text.BasicText(
                text = errMsg,
                style = androidx.compose.ui.text.TextStyle(
                    fontFamily = com.jayra.app.ui.ios.IosSfPro,
                    color = Color(0xFFFF453A),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }

    if (pendingRiskyFile != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { pendingRiskyFile = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .padding(horizontal = 42.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isDark) Color(0xFF1C1C1E) else Color(0xFFF9F9FB)),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        androidx.compose.foundation.text.BasicText(
                            text = "Buka File Berisiko?",
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = if (isDark) Color.White else Color.Black,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
                        androidx.compose.foundation.text.BasicText(
                            text = "File \"$safeName\" dapat memasang aplikasi atau menjalankan skrip. Buka hanya jika pengirim terpercaya.",
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = if (isDark) Color(0xFFAEAEB2) else Color(0xFF3A3A3C),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        )
                    }
                    com.jayra.app.ui.ios.IosHairline(isDark, startPadding = 0.dp)
                    androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxWidth().height(44.dp)) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize().clickable { pendingRiskyFile = null },
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.foundation.text.BasicText(
                                text = "Batal",
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                    color = Color(0xFF0A84FF),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                        Box(modifier = Modifier.width(0.5.dp).fillMaxSize().background(com.jayra.app.ui.ios.IosUiColors.separator(isDark)))
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize().clickable {
                                val f = pendingRiskyFile
                                pendingRiskyFile = null
                                if (f != null) launchExternal(f)
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.foundation.text.BasicText(
                                text = "Tetap Buka",
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                    color = Color(0xFFFF453A),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFullScreen && decryptedFile != null && (payload.type == "image" || payload.type == "video")) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showFullScreen = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            if (payload.type == "image") {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = decryptedFile,
                        contentDescription = "Preview Foto",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 42.dp, end = 20.dp)
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1C1C1E).copy(alpha = 0.85f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                            .clickable { showFullScreen = false },
                        contentAlignment = Alignment.Center
                    ) {
                        com.jayra.app.ui.ios.IosGlyphIcon(
                            glyph = com.jayra.app.ui.ios.IosGlyph.CLOSE,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            } else {
                val safeVideoFile = decryptedFile ?: return@Dialog
                val videoCtx = androidx.compose.ui.platform.LocalContext.current
                val exoPlayer = androidx.compose.runtime.remember(safeVideoFile.absolutePath) {
                    androidx.media3.exoplayer.ExoPlayer.Builder(videoCtx).build().apply {
                        setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(safeVideoFile)))
                        prepare()
                        playWhenReady = true
                    }
                }
                var videoPlaying by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
                var videoPosMs by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
                var videoDurMs by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
                var showControls by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }

                androidx.compose.runtime.DisposableEffect(exoPlayer) {
                    val listener = object : androidx.media3.common.Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            videoPlaying = isPlaying
                        }
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            val d = exoPlayer.duration
                            if (d > 0 && d != androidx.media3.common.C.TIME_UNSET) videoDurMs = d.toInt()
                            if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                                videoPlaying = false
                                videoPosMs = videoDurMs
                                showControls = true
                            }
                        }
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            videoPlaying = false
                            inlineError = "Video tidak dapat diputar di perangkat ini"
                            showFullScreen = false
                        }
                    }
                    exoPlayer.addListener(listener)
                    onDispose {
                        exoPlayer.removeListener(listener)
                        runCatching { exoPlayer.release() }
                    }
                }
                androidx.compose.runtime.LaunchedEffect(exoPlayer, videoPlaying) {
                    while (videoPlaying) {
                        val pos = exoPlayer.currentPosition
                        val dur = exoPlayer.duration
                        if (pos >= 0) videoPosMs = pos.toInt()
                        if (dur > 0 && dur != androidx.media3.common.C.TIME_UNSET) videoDurMs = dur.toInt()
                        kotlinx.coroutines.delay(250L)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable(
                            interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null
                        ) { showControls = !showControls },
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { ctx ->
                            androidx.media3.ui.PlayerView(ctx).apply {
                                useController = false
                                player = exoPlayer
                                layoutParams = android.view.ViewGroup.LayoutParams(
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { pv ->
                            if (pv.player !== exoPlayer) pv.player = exoPlayer
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (showControls) {
                        androidx.compose.foundation.text.BasicText(
                            text = "App lain",
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = 46.dp, start = 20.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF1C1C1E).copy(alpha = 0.85f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
                                .clickable { decryptedFile?.let { openExternal(it) } }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 42.dp, end = 20.dp)
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1C1C1E).copy(alpha = 0.85f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                                .clickable { showFullScreen = false },
                            contentAlignment = Alignment.Center
                        ) {
                            com.jayra.app.ui.ios.IosGlyphIcon(
                                glyph = com.jayra.app.ui.ios.IosGlyph.CLOSE,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC1C1C1E))
                                .border(0.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .clickable {
                                    if (videoPlaying) {
                                        runCatching { exoPlayer.pause() }
                                        videoPlaying = false
                                    } else {
                                        if (videoDurMs > 0 && videoPosMs >= videoDurMs - 300) {
                                            runCatching { exoPlayer.seekTo(0L) }
                                        }
                                        runCatching { exoPlayer.play() }
                                        videoPlaying = true
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (videoPlaying) {
                                EncryptedGlyphPause(tint = Color.White, modifier = Modifier.size(22.dp))
                            } else {
                                EncryptedGlyphPlay(tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                        val frac = if (videoDurMs > 0) (videoPosMs.toFloat() / videoDurMs.toFloat()).coerceIn(0f, 1f) else 0f
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 34.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xCC1C1C1E))
                                .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                        ) {
                            androidx.compose.foundation.text.BasicText(
                                text = formatMs(videoPosMs),
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 11.sp
                                )
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.25f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(0xFF0A84FF))
                                )
                            }
                            androidx.compose.foundation.text.BasicText(
                                text = formatMs(videoDurMs),
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = com.jayra.app.ui.ios.IosSfPro,
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun rememberSizeLabel(payloadSize: Long, file: java.io.File?): String {
    val bytes = if (file != null && file.length() > 0L) file.length() else payloadSize
    return EncryptedMediaHelper.formatFileSize(bytes)
}

private fun formatMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(m, sec)
}

@Composable
private fun EncryptedGlyphPlay(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.22f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.86f)
            close()
        }
        drawPath(path, tint)
    }
}

@Composable
private fun EncryptedGlyphPause(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.16f, h * 0.12f),
            size = androidx.compose.ui.geometry.Size(w * 0.24f, h * 0.76f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.60f, h * 0.12f),
            size = androidx.compose.ui.geometry.Size(w * 0.24f, h * 0.76f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )
    }
}

@Composable
private fun EncryptedGlyphDownload(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = 1.9.dp.toPx()
        val cap = androidx.compose.ui.graphics.StrokeCap.Round
        val join = androidx.compose.ui.graphics.StrokeJoin.Round
        drawLine(
            tint,
            androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.12f),
            androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.68f),
            sw,
            cap
        )
        val arrow = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.26f, h * 0.46f)
            lineTo(w * 0.50f, h * 0.70f)
            lineTo(w * 0.74f, h * 0.46f)
        }
        drawPath(arrow, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = cap, join = join))
        drawLine(
            tint,
            androidx.compose.ui.geometry.Offset(w * 0.18f, h * 0.86f),
            androidx.compose.ui.geometry.Offset(w * 0.82f, h * 0.86f),
            sw,
            cap
        )
    }
}

data class ParsedTaskChecklist(val title: String, val items: List<ChecklistItem>)

fun parseTaskChecklistFromText(text: String, id: String): ParsedTaskChecklist? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    // Never treat raw media JSON payloads as a task checklist.
    if (trimmed.startsWith("{") && trimmed.contains("\"jayra_media\"")) return null
    val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return null
    val headerIdx = lines.indexOfFirst { it.contains("Daftar Tugas", ignoreCase = true) }
    val title = if (headerIdx >= 0) {
        lines[headerIdx].substringAfter(":", lines[headerIdx]).trim()
            .removePrefix("🗒").removePrefix("☑️").removePrefix("✅").trim()
            .ifBlank { "Daftar Tugas" }
    } else {
        "Daftar Tugas"
    }
    val candidateLines = if (headerIdx >= 0) lines.drop(headerIdx + 1) else lines
    val checkboxRegex = Regex("^[-*•]?\\s*\\[([ xX])\\]\\s*(.+)$")
    val items = candidateLines.mapIndexedNotNull { idx, line ->
        val m = checkboxRegex.find(line) ?: return@mapIndexedNotNull null
        val done = m.groupValues[1].trim().lowercase() == "x"
        val txt = m.groupValues[2].trim()
        if (txt.isBlank()) null else ChecklistItem(id = "t${idx + 1}", text = txt, isDone = done)
    }
    if (items.isEmpty()) return null
    return ParsedTaskChecklist(title = title, items = items)
}
