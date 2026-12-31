package com.jayra.app.ui.chatroom

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jayra.app.ui.ios.IosBottomSheet
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.iosRubberBandOverscroll
import com.jayra.app.ui.theme.iosBounceClickable
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*
import kotlinx.coroutines.delay

private data class GuideChapter(val title: String, val body: String)

@Composable
fun E2EESecuritySheet(
    chatId: String,
    onDismiss: () -> Unit
) {
    var showFullPage by remember { mutableStateOf(false) }
    var keyCopied by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(keyCopied) {
        if (keyCopied) {
            delay(2200L)
            keyCopied = false
        }
    }

    var fingerprint by remember(chatId) { mutableStateOf("") }
    LaunchedEffect(chatId) {
        fingerprint = try {
            val myUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
            val peerUid = when {
                chatId.startsWith("dm_${myUid}_") -> chatId.removePrefix("dm_${myUid}_")
                chatId.startsWith("dm_") && chatId.endsWith("_$myUid") -> chatId.removePrefix("dm_").removeSuffix("_$myUid")
                else -> chatId.removePrefix("dm_").split("_").firstOrNull { it.isNotBlank() && it != myUid }.orEmpty()
            }
            if (myUid.isNotBlank() && peerUid.isNotBlank() && peerUid != myUid) {
                com.jayra.app.security.JayraSignalManager.fetchSafetyNumber(
                    context,
                    myUid,
                    peerUid,
                    runCatching { com.jayra.app.di.AppModule.firestore }.getOrNull()
                ).orEmpty()
            } else ""
        } catch (_: Exception) {
            ""
        }
    }

    if (showFullPage) {
        E2EEFullArticlePage(
            fingerprint = fingerprint,
            onBack = { showFullPage = false }
        )
    }

    val cardBg = if (IosColors.isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)

    IosBottomSheet(
        visible = !showFullPage,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(top = 10.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(IosColors.green.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                IosIcon(
                    imageVector = CupertinoIcons.Default.Lock,
                    contentDescription = null,
                    tint = IosColors.green,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            IosText(
                text = "Obrolan & Panggilan Kamu Bersifat Privat",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = IosColors.label,
                textAlign = TextAlign.Center,
                lineHeight = 25.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            IosText(
                text = "Enkripsi end-to-end Signal Protocol menjaga pesan pribadimu tetap aman antara kamu dan penerima. Tidak seorang pun di luar chat ini, termasuk Jayra, yang bisa membaca atau melacaknya.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = IosColors.secondaryLabel,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InfoBullet("Pesan dienkripsi Signal (X3DH + Kyber-1024 + Double Ratchet)")
                InfoBullet("Identitas 8-digit Jayra ID tanpa ekspos email atau nomor HP")
                InfoBullet("Bebas iklan, bebas pelacak, dan kunci privat dikunci di Android KeyStore")
                IosDivider()
                IosText(
                    text = "Nomor Keamanan: ${fingerprint.ifBlank { "Belum tersedia" }}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = IosColors.blue,
                    tabular = true,
                    lineHeight = 17.sp
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            val myUidForKey = remember {
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
            }
            if (myUidForKey.isNotBlank()) {
                val copyBg by animateColorAsState(
                    targetValue = if (keyCopied) IosColors.green.copy(alpha = 0.16f) else cardBg,
                    animationSpec = tween(180),
                    label = "copy_btn_bg"
                )
                val copyTint by animateColorAsState(
                    targetValue = if (keyCopied) IosColors.green else IosColors.green,
                    animationSpec = tween(180),
                    label = "copy_btn_tint"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(copyBg)
                        .border(0.5.dp, IosColors.green.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .iosBounceClickable(scaleDown = 0.96f) {
                            val key = com.jayra.app.security.JayraSignalManager.exportVaultRecoveryKey(context, myUidForKey)
                            com.jayra.app.security.SecurityRepository.copyToClipboard(
                                context,
                                "Jayra E2EE Recovery Key",
                                key
                            )
                            keyCopied = true
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IosIcon(
                        imageVector = if (keyCopied) IosSymbols.Checkmark else IosSymbols.Copy,
                        contentDescription = null,
                        tint = copyTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IosText(
                        text = if (keyCopied) "Kunci Pemulihan Tersalin" else "Salin Kunci Pemulihan E2EE",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = copyTint
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(IosColors.blue)
                    .iosBounceClickable(scaleDown = 0.96f) { showFullPage = true },
                contentAlignment = Alignment.Center
            ) {
                IosText(
                    text = "Pelajari selengkapnya",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .iosBounceClickable(scaleDown = 0.94f, haptic = false, onClick = onDismiss)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                IosText(
                    text = "Tutup",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = IosColors.secondaryLabel
                )
            }
        }
    }
}

@Composable
private fun InfoBullet(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        IosIcon(
            imageVector = IosSymbols.ShieldCheck,
            contentDescription = null,
            tint = IosColors.green,
            modifier = Modifier.padding(top = 1.dp).size(16.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        IosText(
            text = text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = IosColors.label
        )
    }
}

@Composable
private fun E2EEFullArticlePage(
    fingerprint: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val dividerFadePx = with(density) { 12.dp.toPx() }
    val groupBg = if (IosColors.isDark) Color(0xFF1C1C1E) else Color.White
    val pageBg = if (IosColors.isDark) Color(0xFF000000) else Color(0xFFF2F2F7)

    val chapters = remember {
        val raw = runCatching {
            context.assets.open("e2ee_guide.txt").bufferedReader().use { it.readText() }
        }.getOrDefault("")
        raw.split("\n# ").mapNotNull { block ->
            val clean = block.removePrefix("# ").trim()
            if (clean.isBlank()) return@mapNotNull null
            val parts = clean.split("\n", limit = 2)
            GuideChapter(
                title = parts.firstOrNull().orEmpty().trim(),
                body = parts.getOrNull(1).orEmpty().trim()
            )
        }
    }

    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(IosColors.background)
                    .statusBarsPadding()
                    .height(44.dp)
                    .padding(horizontal = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .iosBounceClickable(scaleDown = 0.94f, onClick = onBack)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    IosIcon(
                        imageVector = CupertinoIcons.Default.ChevronBackward,
                        contentDescription = "Kembali",
                        tint = IosColors.blue,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    IosText(
                        text = "Kembali",
                        fontSize = 17.sp,
                        color = IosColors.blue
                    )
                }
                IosText(
                    text = "Enkripsi End-to-End",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = IosColors.label,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            IosDivider(
                modifier = Modifier.graphicsLayer {
                    val off = if (listState.firstVisibleItemIndex > 0) dividerFadePx
                    else listState.firstVisibleItemScrollOffset.toFloat()
                    alpha = (off / dividerFadePx).coerceIn(0f, 1f)
                }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .iosRubberBandOverscroll(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(groupBg)
                            .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(14.dp))
                            .padding(16.dp)
                    ) {
                        IosText(
                            text = "Arsitektur Keamanan Jayra",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                            color = IosColors.label
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        IosText(
                            text = "Nomor Keamanan Obrolan: ${fingerprint.ifBlank { "Belum tersedia" }}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IosColors.green,
                            tabular = true
                        )
                    }
                }

                items(chapters) { ch ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(groupBg)
                            .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(14.dp))
                            .padding(16.dp)
                    ) {
                        IosText(
                            text = ch.title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IosColors.label
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        IosText(
                            text = ch.body,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = IosColors.secondaryLabel
                        )
                    }
                }
            }
        }
    }
}
