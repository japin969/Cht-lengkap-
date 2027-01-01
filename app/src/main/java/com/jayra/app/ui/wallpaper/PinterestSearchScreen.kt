package com.jayra.app.ui.wallpaper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.jayra.app.data.PinterestPin
import com.jayra.app.data.PinterestRepository
import com.jayra.app.ui.ios.IosActivityIndicator
import com.jayra.app.ui.ios.IosBottomSheet
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosNavBar
import com.jayra.app.ui.ios.IosSfPro
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.ios.IosToastBanner
import kotlinx.coroutines.launch
import java.io.File

private fun galleryColor(isDark: Boolean, dark: Long, light: Long): Color =
    Color(if (isDark) dark else light)

/**
 * "Cari di Gallery Jayra" — iOS-style Pinterest search powered by the Kotlin
 * migration of the Node scraper. Thumbnails come from pin.image; video pins
 * show a thumbnail + play badge and can only be downloaded, not set as wallpaper.
 */
@Composable
fun PinterestSearchScreen(
    isDark: Boolean,
    onBack: () -> Unit,
    onUseAsWallpaper: (String) -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { PinterestRepository() }

    var query by remember { mutableStateOf("") }
    var activeQuery by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("all") }
    var items by remember { mutableStateOf<List<PinterestPin>>(emptyList()) }
    var bookmark by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<PinterestPin?>(null) }
    var actionBusy by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    val bg = galleryColor(isDark, 0xFF000000, 0xFFF2F2F7)
    val label = galleryColor(isDark, 0xFFFFFFFF, 0xFF000000)
    val secondary = galleryColor(isDark, 0xFF8E8E93, 0xFF6E6E73)
    val fieldBg = galleryColor(isDark, 0xFF1C1C1E, 0xFFFFFFFF)
    val fallbackBg = galleryColor(isDark, 0xFF1C1C1E, 0xFFE5E5EA)
    val accent = galleryColor(isDark, 0xFF0A84FF, 0xFF007AFF)

    fun runSearch(reset: Boolean) {
        val q = query.trim()
        if (q.isBlank()) {
            error = null
            items = emptyList()
            searched = false
            return
        }
        if (reset) {
            activeQuery = q
            loading = true
            error = null
            items = emptyList()
            bookmark = ""
            searched = true
        } else {
            if (loadingMore || bookmark.isBlank()) return
            loadingMore = true
        }
        scope.launch {
            val result = repo.search(
                type = type,
                query = if (reset) q else activeQuery,
                limit = 24,
                bookmark = if (reset) "" else bookmark
            )
            result.onSuccess { page ->
                items = if (reset) page.items else items + page.items
                bookmark = page.bookmark
                error = null
            }.onFailure { err ->
                error = err.message ?: "Gagal mencari di Gallery Jayra"
            }
            loading = false
            loadingMore = false
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(bg).testTag("gallery_jayra_screen")) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.statusBarsPadding()) {
                IosNavBar(
                    title = "Gallery Jayra",
                    isDark = isDark,
                    backLabel = "Kembali",
                    onBack = onBack
                )
            }

            // Search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(fieldBg)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IosIcon(
                    imageVector = IosSymbols.Search,
                    contentDescription = "Cari",
                    tint = secondary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(7.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        IosText(
                            text = "Cari gambar atau video...",
                            fontSize = 15.sp,
                            color = secondary,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(
                            fontFamily = IosSfPro,
                            fontSize = 15.sp,
                            color = label
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runSearch(true) }),
                        modifier = Modifier.fillMaxWidth().testTag("gallery_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable {
                                query = ""
                                items = emptyList()
                                error = null
                                searched = false
                                bookmark = ""
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        IosText("✕", fontSize = 13.sp, color = secondary)
                    }
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent)
                        .clickable { runSearch(true) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("gallery_search_button")
                ) {
                    IosText("Cari", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }

            // Segmented control: Semua / Gambar / Video
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fallbackBg)
                    .padding(2.dp)
            ) {
                listOf("all" to "Semua", "image" to "Gambar", "video" to "Video").forEach { (value, text) ->
                    val active = type == value
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) accent else Color.Transparent)
                            .clickable {
                                if (type != value) {
                                    type = value
                                    if (activeQuery.isNotBlank()) runSearch(true)
                                }
                            }
                            .testTag("gallery_filter_$value"),
                        contentAlignment = Alignment.Center
                    ) {
                        IosText(
                            text = text,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) Color.White else secondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            when {
                loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        IosActivityIndicator(color = accent, modifier = Modifier.size(26.dp))
                    }
                }
                error != null && items.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        IosText("Tidak dapat memuat Gallery Jayra", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = label)
                        Spacer(Modifier.height(6.dp))
                        IosText(
                            text = error ?: "",
                            fontSize = 14.sp,
                            color = secondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent)
                                .clickable { runSearch(true) }
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            IosText("Coba Lagi", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
                items.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        IosIcon(
                            imageVector = IosSymbols.Photo,
                            contentDescription = null,
                            tint = secondary,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        IosText(
                            text = if (searched) "Tidak ada hasil untuk \"$activeQuery\"" else "Cari wallpaper di Gallery Jayra",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = label,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        IosText(
                            text = if (searched) "Coba kata kunci lain atau ubah filter." else "Gambar dan video dari Pinterest, siap dipakai sebagai wallpaper.",
                            fontSize = 14.sp,
                            color = secondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items, key = { it.id + "_" + it.image.hashCode() }) { pin ->
                            GalleryPinCell(
                                pin = pin,
                                label = label,
                                secondary = secondary,
                                fallbackBg = fallbackBg,
                                onClick = { selected = pin }
                            )
                        }
                        if (bookmark.isNotBlank()) {
                            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(fieldBg)
                                        .clickable(enabled = !loadingMore) { runSearch(false) }
                                        .padding(vertical = 11.dp)
                                        .testTag("gallery_load_more"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (loadingMore) {
                                        IosActivityIndicator(color = accent, modifier = Modifier.size(18.dp))
                                    } else {
                                        IosText("Muat Berikutnya", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = accent)
                                    }
                                }
                            }
                        }
                        if (error != null && items.isNotEmpty()) {
                            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(fieldBg)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IosText(
                                        text = "Gagal memuat lebih banyak",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isDark) Color.White else Color(0xFF1C1C1E)
                                    )
                                    IosText(
                                        text = error ?: "",
                                        fontSize = 13.sp,
                                        color = secondary,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(accent)
                                            .clickable { runSearch(false) }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        IosText(
                                            text = "Coba Lagi",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Preview sheet
        val pin = selected
        if (pin != null) {
            IosBottomSheet(visible = true, onDismiss = { if (!actionBusy) selected = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 22.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(fallbackBg),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = pin.image.ifBlank { pin.videos.firstOrNull()?.thumbnail.orEmpty() },
                            contentDescription = pin.title.ifBlank { "Pin Gallery Jayra" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (pin.type == "video") {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(20.dp)) {
                                    val path = Path().apply {
                                        moveTo(size.width * 0.25f, size.height * 0.1f)
                                        lineTo(size.width * 0.9f, size.height * 0.5f)
                                        lineTo(size.width * 0.25f, size.height * 0.9f)
                                        close()
                                    }
                                    drawPath(path, Color.White)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    IosText(
                        text = pin.title.ifBlank { "Tanpa judul" },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = label,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    IosText(
                        text = buildString {
                            append(if (pin.type == "video") "Video" else "Gambar")
                            val dur = pin.videos.firstOrNull()?.durationSeconds ?: 0
                            if (pin.type == "video" && dur > 0) append(" • ${dur}s")
                            val author = pin.pinner?.fullName?.ifBlank { pin.pinner?.username }.orEmpty()
                            if (author.isNotBlank()) append(" • $author")
                        },
                        fontSize = 13.sp,
                        color = secondary
                    )
                    if (pin.type == "video") {
                        Spacer(Modifier.height(4.dp))
                        IosText(
                            text = "Wallpaper hanya dapat dipakai dari gambar. Video dapat diunduh ke Galeri.",
                            fontSize = 12.sp,
                            color = secondary
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (pin.type == "video" || actionBusy) secondary.copy(alpha = 0.35f) else accent)
                                .clickable(enabled = pin.type != "video" && !actionBusy) {
                                    actionBusy = true
                                    scope.launch {
                                        val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
                                        val target = File(dir, "gallery_${pin.id.ifBlank { System.currentTimeMillis() }}.jpg")
                                        val url = pin.image.ifBlank { pin.downloadUrl }
                                        val res = runCatching {
                                            if (url.isBlank()) error("Gambar tidak tersedia")
                                            repo.downloadUrl(url, target).getOrThrow()
                                        }
                                        res.onSuccess {
                                            actionBusy = false
                                            selected = null
                                            onUseAsWallpaper(target.absolutePath)
                                        }.onFailure {
                                            actionBusy = false
                                            toast = it.message ?: "Gagal memasang wallpaper"
                                        }
                                    }
                                }
                                .testTag("gallery_use_wallpaper"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (actionBusy) {
                                IosActivityIndicator(color = Color.White, modifier = Modifier.size(18.dp))
                            } else {
                                IosText("Gunakan sebagai Wallpaper", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .height(46.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(fieldBg)
                                .border(0.5.dp, secondary.copy(alpha = 0.35f), RoundedCornerShape(13.dp))
                                .clickable(enabled = !actionBusy) {
                                    actionBusy = true
                                    scope.launch {
                                        repo.saveToGallery(context, pin)
                                            .onSuccess {
                                                actionBusy = false
                                                toast = "Tersimpan di Galeri"
                                            }
                                            .onFailure {
                                                actionBusy = false
                                                toast = it.message ?: "Gagal mengunduh"
                                            }
                                    }
                                }
                                .padding(horizontal = 16.dp)
                                .testTag("gallery_download"),
                            contentAlignment = Alignment.Center
                        ) {
                            IosText("Unduh", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = accent)
                        }
                    }
                }
            }
        }

        IosToastBanner(
            message = toast,
            isDark = isDark,
            onDismiss = { toast = null }
        )
    }
}

@Composable
private fun GalleryPinCell(
    pin: PinterestPin,
    label: Color,
    secondary: Color,
    fallbackBg: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .testTag("gallery_pin_${pin.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .clip(RoundedCornerShape(12.dp))
                .background(fallbackBg)
        ) {
            AsyncImage(
                model = pin.image.ifBlank { pin.videos.firstOrNull()?.thumbnail.orEmpty() },
                contentDescription = pin.title.ifBlank { "Pin" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (pin.type == "video") {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(8.dp)) {
                        val path = Path().apply {
                            moveTo(size.width * 0.2f, 0f)
                            lineTo(size.width, size.height * 0.5f)
                            lineTo(size.width * 0.2f, size.height)
                            close()
                        }
                        drawPath(path, Color.White)
                    }
                }
            }
        }
        if (pin.title.isNotBlank()) {
            IosText(
                text = pin.title,
                fontSize = 11.sp,
                color = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp)
            )
        }
    }
}
