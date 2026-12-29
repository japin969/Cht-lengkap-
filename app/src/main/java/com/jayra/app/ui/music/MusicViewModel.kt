package com.jayra.app.ui.music

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.jayra.app.data.NetworkClient
import com.jayra.app.data.Song
import com.jayra.app.data.CatalogArtistMeta
import com.jayra.app.data.CatalogTrackMeta
import com.jayra.app.data.MetadataCatalogClient
import com.jayra.app.data.YtMusicClient
import com.jayra.app.ui.component.JayraPlaybackBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface MusicUiState {
    data object Loading : MusicUiState
    data class Success(val songs: List<Song>) : MusicUiState
    data object Empty : MusicUiState
    data class Error(val message: String) : MusicUiState
}

@OptIn(FlowPreview::class)
class MusicViewModel @JvmOverloads constructor(
    application: Application,
) : AndroidViewModel(application) {
    private val _trendingCharts = MutableStateFlow<List<CatalogTrackMeta>>(emptyList())
    val trendingCharts: StateFlow<List<CatalogTrackMeta>> = _trendingCharts.asStateFlow()

    private val _topArtists = MutableStateFlow<List<CatalogArtistMeta>>(emptyList())
    val topArtists: StateFlow<List<CatalogArtistMeta>> = _topArtists.asStateFlow()

    private val _catalogSections = MutableStateFlow<Map<String, List<com.jayra.app.data.CatalogTrackMeta>>>(emptyMap())
    val catalogSections: StateFlow<Map<String, List<com.jayra.app.data.CatalogTrackMeta>>> = _catalogSections.asStateFlow()

    fun loadCatalogHome() {
        viewModelScope.launch {
            val appleDef = async {
                runCatching { MetadataCatalogClient.fetchAppleChartsId(50) }.getOrDefault(emptyList())
            }
            val deezerDef = async {
                runCatching { MetadataCatalogClient.fetchTrendingCharts(30) }.getOrDefault(emptyList())
            }
            val artistsDef = async {
                runCatching { MetadataCatalogClient.fetchTopArtists(20) }.getOrDefault(emptyList())
            }

            val sectionQueries = listOf(
                "Pop Indonesia" to "pop indonesia hits",
                "Lagu Galau" to "lagu galau indonesia",
                "Indie Indonesia" to "indie indonesia terbaik",
                "Akustik Santai" to "akustik indonesia santai",
                "Dangdut & Jawa" to "dangdut koplo jawa viral",
                "Top Global" to "global top hits 2026",
                "K-Pop Hits" to "kpop hits",
                "J-Pop & Anime" to "jpop anime opening hits",
                "R&B & Soul" to "rnb soul hits",
                "Hip-Hop & Rap" to "hip hop rap hits",
                "Rock Alternatif" to "alternative rock hits",
                "Lo-Fi & Chill" to "lofi chill beats"
            )
            val sectionDefs = sectionQueries.map { (label, query) ->
                label to async {
                    runCatching { MetadataCatalogClient.searchCatalogSection(query, 35) }
                        .getOrDefault(emptyList())
                }
            }

            val combined = (appleDef.await() + deezerDef.await())
                .filter { MetadataCatalogClient.isCleanTrack(it.title, it.artist) }
                .distinctBy { MetadataCatalogClient.normalizeTrackKey(it.title, it.artist) }
            if (combined.isNotEmpty()) _trendingCharts.value = combined

            val artists = artistsDef.await()
            if (artists.isNotEmpty()) _topArtists.value = artists

            val loadedSections = linkedMapOf<String, List<com.jayra.app.data.CatalogTrackMeta>>()
            for ((label, def) in sectionDefs) {
                val list = def.await()
                if (list.isNotEmpty()) loadedSections[label] = list
            }
            if (loadedSections.isNotEmpty()) _catalogSections.value = loadedSections
        }
    }

    fun playFromCatalog(
        title: String,
        artist: String,
        coverUrl: String = "",
        onReady: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            _isBuffering.value = true
            _playbackError.value = null
            // Optimistic mini-player: langsung tampilkan lagu sambil resolve stream
            _currentSong.value = Song(
                id = "pending_${title.hashCode()}",
                title = title,
                artist = artist,
                coverUrl = coverUrl,
                duration = "",
                source = "catalog"
            )
            // Instant UI feedback: buka layar player segera bila diminta
            onReady?.invoke()
            val cleanTitle = title.replace(Regex("\\([^)]*\\)|\\[[^]]*\\]"), "").trim()
            val q1 = "$cleanTitle $artist".trim()
            val results1 = runCatching { YtMusicClient.searchSongs(q1) }.getOrNull().orEmpty()
            val best = results1.firstOrNull()
                ?: runCatching { YtMusicClient.searchSongs("$title $artist".trim()) }.getOrNull().orEmpty().firstOrNull()
                ?: runCatching { YtMusicClient.searchSongs("$cleanTitle audio".trim()) }.getOrNull().orEmpty().firstOrNull()
                ?: runCatching { YtMusicClient.searchSongs(cleanTitle) }.getOrNull().orEmpty().firstOrNull()
            if (best != null) {
                val enriched = if (best.coverUrl.isBlank() && coverUrl.isNotBlank()) {
                    best.copy(coverUrl = coverUrl)
                } else {
                    best
                }
                playSong(enriched)
            } else {
                _isBuffering.value = false
                _playbackError.value = "Lagu tidak ditemukan untuk diputar: $title"
            }
        }
    }


    companion object {
        private const val TAG = "MusicViewModel"
        const val PLAYBACK_TAG = "MusicPlayback"
    }

    private val _uiState = MutableStateFlow<MusicUiState>(MusicUiState.Empty)
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    private val _lyrics = MutableStateFlow<YtMusicClient.LyricsResult?>(null)
    val lyrics: StateFlow<YtMusicClient.LyricsResult?> = _lyrics.asStateFlow()

    private val _isLyricsLoading = MutableStateFlow(false)
    val isLyricsLoading: StateFlow<Boolean> = _isLyricsLoading.asStateFlow()

    private val _quickPicks = MutableStateFlow<List<Song>>(emptyList())
    val quickPicks: StateFlow<List<Song>> = _quickPicks.asStateFlow()

    private val _isQuickPicksLoading = MutableStateFlow(false)
    val isQuickPicksLoading: StateFlow<Boolean> = _isQuickPicksLoading.asStateFlow()

    private val _quickPicksError = MutableStateFlow<String?>(null)
    val quickPicksError: StateFlow<String?> = _quickPicksError.asStateFlow()

    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    enum class RepeatMode {
        OFF, ALL, ONE
    }

    private var exoPlayer: ExoPlayer? = null

    @Volatile
    private var activeUserAgent: String =
        "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

    @Volatile
    private var activeStreamHeaders: Map<String, String> = emptyMap()

    private var streamCandidates: List<YtMusicClient.StreamResult> = emptyList()
    private var currentCandidateIndex: Int = 0
    private var hasTriedSearchFallback: Boolean = false
    private var playbackSessionId: Long = 0L

    private var progressUpdateJob: Job? = null
    private var resolveJob: Job? = null
    private var lyricsJob: Job? = null
    private var lastQuery: String = ""

    private val prefs = application.getSharedPreferences("jayra_music_prefs", Context.MODE_PRIVATE)
    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val playerHttpClient by lazy {
        NetworkClient.videoOkHttpClient.newBuilder()
            .addInterceptor { chain ->
                val reqBuilder = chain.request().newBuilder()
                    .header("User-Agent", activeUserAgent)
                activeStreamHeaders.forEach { (k, v) ->
                    reqBuilder.header(k, v)
                }
                Log.d(PLAYBACK_TAG, "HTTP request: ${chain.request().url.host} headerKeys=${activeStreamHeaders.keys}")
                chain.proceed(reqBuilder.build())
            }
            .build()
    }

    init {
        com.jayra.app.service.MusicNotificationService.onPlayPauseClick = {
            if (_isPlaying.value) exoPlayer?.pause() else exoPlayer?.play()
        }
        com.jayra.app.service.MusicNotificationService.onNextClick = { onNext() }
        com.jayra.app.service.MusicNotificationService.onPrevClick = { onPrev() }
        loadHistory()
        loadQuickPicks()
        JayraPlaybackBridge.onTogglePlayPause = { onPlayPauseClick() }
        JayraPlaybackBridge.onNext = { onNext() }
        JayraPlaybackBridge.onPrev = { onPrev() }
        Log.d(PLAYBACK_TAG, "MusicViewModel initialized")
        viewModelScope.launch {
            _searchQuery
                .debounce(450L)
                .distinctUntilChanged()
                .collect { query ->
                    executeSearch(query)
                }
        }
    }

    fun loadQuickPicks() {
        if (_isQuickPicksLoading.value) return
        _isQuickPicksLoading.value = true
        _quickPicksError.value = null
        viewModelScope.launch {
            val picks = runCatching { YtMusicClient.fetchQuickPicks() }
                .onFailure { Log.w(TAG, "fetchQuickPicks failed: ${it.message}") }
                .getOrDefault(emptyList())
            _isQuickPicksLoading.value = false
            if (picks.isNotEmpty()) {
                _quickPicks.value = picks
            } else if (_quickPicks.value.isEmpty()) {
                val detail = YtMusicClient.lastFetchError
                _quickPicksError.value = if (!detail.isNullOrBlank()) {
                    "Gagal memuat musik ($detail)"
                } else {
                    "Tidak dapat memuat daftar musik. Periksa koneksi internet."
                }
            }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        // OkHttpDataSource.Factory wraps our OkHttpClient which follows redirects
        // by default (OkHttpClient.Builder.followRedirects defaults to true).
        val okHttpDataSourceFactory = OkHttpDataSource.Factory(playerHttpClient)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                30_000,   // minBufferMs: tahan sinyal hilang ~30 detik
                120_000,  // maxBufferMs: preload hingga 2 menit ke RAM
                2_000,    // bufferForPlaybackMs: mulai cepat
                5_000     // bufferForPlaybackAfterRebufferMs: pulih stabil
            )
            .build()

        val player = ExoPlayer.Builder(getApplication())
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(okHttpDataSourceFactory))
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                setAudioAttributes(audioAttributes, true)
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        Log.d(PLAYBACK_TAG, "onIsPlayingChanged: playing=$playing sessionId=$playbackSessionId")
                        _isPlaying.value = playing
                        _currentSong.value?.let { current ->
                            runCatching {
                                com.jayra.app.service.MusicNotificationService.updateNotification(
                                    context = getApplication(),
                                    title = current.title,
                                    artist = current.artist,
                                    isPlaying = playing,
                                    positionMs = currentPosition.coerceAtLeast(0L),
                                    durationMs = duration.coerceAtLeast(0L),
                                    coverUrl = current.coverUrl
                                )
                            }
                        }
                        JayraPlaybackBridge.isPlaying = playing
                        if (playing) {
                            _isBuffering.value = false
                            _playbackError.value = null
                            startProgressTracking()
                        } else {
                            stopProgressTracking()
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        val stateName = when (playbackState) {
                            Player.STATE_IDLE -> "IDLE"
                            Player.STATE_BUFFERING -> "BUFFERING"
                            Player.STATE_READY -> "READY"
                            Player.STATE_ENDED -> "ENDED"
                            else -> "UNKNOWN($playbackState)"
                        }
                        Log.d(PLAYBACK_TAG, "onPlaybackStateChanged: $stateName sessionId=$playbackSessionId")
                        when (playbackState) {
                            Player.STATE_BUFFERING -> _isBuffering.value = true
                            Player.STATE_READY -> {
                                _isBuffering.value = false
                                _playbackError.value = null
                                val d = duration
                                if (d > 0L) {
                                    _duration.value = d
                                    JayraPlaybackBridge.durationMs = d
                                }
                            }
                            Player.STATE_ENDED -> {
                                _isBuffering.value = false
                                when (_repeatMode.value) {
                                    RepeatMode.ONE -> {
                                        seekTo(0L)
                                        playWhenReady = true
                                    }
                                    RepeatMode.ALL, RepeatMode.OFF -> {
                                        onNext()
                                    }
                                }
                            }
                            Player.STATE_IDLE -> _isBuffering.value = false
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        Log.e(PLAYBACK_TAG, "onPlayerError: ${error.errorCodeName} - ${error.message} sessionId=$playbackSessionId", error)
                        handlePlayerError(error)
                    }
                })
                exoPlayer = this
                Log.d(PLAYBACK_TAG, "ExoPlayer created sessionId=$playbackSessionId followRedirects=true")
            }
        return player
    }

    private fun handlePlayerError(error: PlaybackException) {
        Log.w(PLAYBACK_TAG, "handlePlayerError: ${error.errorCodeName} - ${error.message} candidates=${streamCandidates.size} currentIdx=$currentCandidateIndex sessionId=$playbackSessionId")

        // Extract the HTTP status from the cause if available
        val httpStatus = extractHttpStatus(error)
        Log.w(PLAYBACK_TAG, "handlePlayerError: httpStatus=$httpStatus errorCodeName=${error.errorCodeName} sessionId=$playbackSessionId")

        _isPlaying.value = false

        // 403 / IO_BAD_HTTP_STATUS: URL expired or poToken invalidated.
        // Re-resolve the SAME track URL fresh and retry once.
        if (httpStatus == 403 || error.errorCodeName == "IO_BAD_HTTP_STATUS" || error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            val current = _currentSong.value
            if (current != null) {
                Log.w(PLAYBACK_TAG, "handlePlayerError: 403 detected, re-resolving stream for ${current.id} sessionId=$playbackSessionId")
                resolveJob?.cancel()
                _isBuffering.value = true
                resolveJob = viewModelScope.launch {
                    val (candidates, reason) = YtMusicClient.resolveStreamCandidates(current.id)
                    if (candidates.isNotEmpty()) {
                        Log.d(PLAYBACK_TAG, "handlePlayerError: re-resolve success ${candidates.size} candidates sessionId=$playbackSessionId")
                        streamCandidates = candidates
                        currentCandidateIndex = 0
                        hasTriedSearchFallback = false
                        playCandidate(candidates[0])
                    } else {
                        _isBuffering.value = false
                        Log.e(PLAYBACK_TAG, "handlePlayerError: re-resolve failed sessionId=$playbackSessionId reason=$reason")
                        handlePlayerError(error) // fall through to candidate/search fallback
                    }
                }
                return
            }
        }

        val nextIndex = currentCandidateIndex + 1
        if (nextIndex < streamCandidates.size) {
            currentCandidateIndex = nextIndex
            Log.w(PLAYBACK_TAG, "Retrying with fallback stream candidate #$nextIndex (${streamCandidates[nextIndex].clientName}) sessionId=$playbackSessionId")
            playCandidate(streamCandidates[nextIndex])
            return
        }

        val current = _currentSong.value
        if (!hasTriedSearchFallback && current != null) {
            hasTriedSearchFallback = true
            Log.w(PLAYBACK_TAG, "All candidates exhausted, trying search fallback for ${current.id} sessionId=$playbackSessionId")
            fallbackToYouTubeFullTrack(current, playbackSessionId)
            return
        }

        _isBuffering.value = false
        _playbackError.value = "Gagal memutar audio (${error.errorCodeName}). Ketuk coba lagi."
    }

    /**
     * Extract the HTTP status code from a PlaybackException if it is embedded
     * in the cause chain (e.g. HttpDataSource.HttpResponseException).
     */
    private fun extractHttpStatus(error: PlaybackException): Int? {
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 10) {
            if (cause is InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
            depth++
        }
        // Fallback: scan message for "HTTP <code>"
        val msg = error.message ?: return null
        val regex = Regex("HTTP\\s+(\\d{3})")
        return regex.find(msg)?.groupValues?.get(1)?.toIntOrNull()
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun searchNow(query: String = _searchQuery.value) {
        val trimmed = query.trim()
        if (trimmed.length >= 2) addHistory(trimmed)
        viewModelScope.launch {
            executeSearch(query)
        }
    }

    private fun loadHistory() {
        val stored = prefs.getString("music_history", "") ?: ""
        _searchHistory.value = if (stored.isBlank()) emptyList()
        else stored.split("||").filter { it.isNotBlank() }
    }

    private fun addHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val current = _searchHistory.value.toMutableList()
        current.removeAll { it.equals(trimmed, ignoreCase = true) }
        current.add(0, trimmed)
        val capped = current.take(15)
        _searchHistory.value = capped
        prefs.edit().putString("music_history", capped.joinToString("||")).apply()
    }

    fun onHistoryClick(query: String) {
        _searchQuery.value = query
        searchNow(query)
    }

    fun onClearHistory() {
        _searchHistory.value = emptyList()
        prefs.edit().remove("music_history").apply()
    }

    fun clearPlaybackError() {
        _playbackError.value = null
    }

    fun retryPlayback() {
        val current = _currentSong.value ?: return
        playSong(current)
    }

    private suspend fun executeSearch(rawQuery: String) {
        val query = rawQuery.trim()
        lastQuery = query
        if (query.isBlank()) {
            _uiState.value = MusicUiState.Empty
            return
        }

        _uiState.value = MusicUiState.Loading
        val results = mutableListOf<Song>()
        val seenKeys = mutableSetOf<String>()
        try {
            val ytList = withContext(Dispatchers.IO) {
                runCatching { YtMusicClient.searchSongs(query, 50) }
                    .onFailure { Log.w(TAG, "searchSongs failed: ${it.message}") }
                    .getOrDefault(emptyList())
            }
            for (song in ytList) {
                val normTitle = song.title.replace(Regex("\\([^)]*\\)|\\[[^]]*\\]"), "").lowercase().replace(Regex("[^a-z0-9]"), "")
                val normArtist = song.artist.lowercase().replace(Regex("[^a-z0-9]"), "")
                val key = "$normTitle::$normArtist"
                if (seenKeys.add(key)) {
                    results.add(song)
                }
            }

            if (results.isNotEmpty()) {
                _uiState.value = MusicUiState.Success(results)
            } else {
                _uiState.value = MusicUiState.Error("Lagu \"$query\" tidak ditemukan atau server sibuk")
            }
        } catch (e: Exception) {
            _uiState.value = MusicUiState.Error(e.localizedMessage ?: "Gagal mencari lagu")
        }
    }

    fun onSongClick(song: Song) {
        if (_currentSong.value?.id == song.id && exoPlayer != null && _playbackError.value == null) {
            onPlayPauseClick()
            return
        }
        selectAndPlaySong(song)
    }

    fun selectAndPlaySong(song: Song) {
        if (_searchQuery.value.trim().length >= 2) {
            addHistory(_searchQuery.value.trim())
        }
        _currentSong.value = song
        runCatching {
            com.jayra.app.service.MusicNotificationService.updateNotification(
                context = getApplication(),
                title = song.title,
                artist = song.artist,
                isPlaying = true
            )
        }
        JayraPlaybackBridge.currentTitle = song.title
        JayraPlaybackBridge.currentArtist = song.artist
        JayraPlaybackBridge.lyricPrev = ""
        JayraPlaybackBridge.lyricCurrent = ""
        JayraPlaybackBridge.lyricNext = ""
        updateQueue(song)
        playSong(song)
    }

    private fun updateQueue(currentSong: Song) {
        val currentList = activeQueue()
        val currentIndex = currentList.indexOfFirst { it.id == currentSong.id }
        if (currentIndex >= 0) {
            _queue.value = currentList.drop(currentIndex)
        } else {
            _queue.value = listOf(currentSong)
        }
    }

    private fun playCandidate(result: YtMusicClient.StreamResult) {
        Log.d(PLAYBACK_TAG, "playCandidate: client=${result.clientName} url=${result.url} mime=${result.mimeType} isHls=${result.isHls} needsMusicOrigin=${result.needsMusicOrigin} headers=${result.headers} sessionId=$playbackSessionId")
        try {
            activeUserAgent = result.userAgent
            activeStreamHeaders = result.headers
            _isBuffering.value = true

            val itemBuilder = MediaItem.Builder().setUri(result.url)
            when {
                result.isHls || result.url.contains(".m3u8", ignoreCase = true) ||
                    result.url.contains("/hls_variant/", ignoreCase = true) -> {
                    itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                }
                !result.mimeType.isNullOrBlank() -> {
                    itemBuilder.setMimeType(result.mimeType)
                }
            }

            val player = ensurePlayer()
            player.stop()
            Log.d(PLAYBACK_TAG, "setMediaItem: ${itemBuilder.build().mediaId} sessionId=$playbackSessionId")
            player.setMediaItem(itemBuilder.build())
            Log.d(PLAYBACK_TAG, "prepare called sessionId=$playbackSessionId")
            player.prepare()
            player.playWhenReady = true
            Log.d(PLAYBACK_TAG, "playWhenReady=true sessionId=$playbackSessionId")
        } catch (e: Exception) {
            Log.e(PLAYBACK_TAG, "playCandidate failed (${result.clientName}): ${e.message} sessionId=$playbackSessionId", e)
            handlePlayerError(
                PlaybackException(
                    e.message ?: "Playback failed",
                    e,
                    PlaybackException.ERROR_CODE_UNSPECIFIED
                )
            )
        }
    }

    private fun playSong(song: Song) {
        Log.d(PLAYBACK_TAG, "playSong: title=${song.title} id=${song.id} source=${song.source} sessionId=$playbackSessionId")
        resolveJob?.cancel()
        lyricsJob?.cancel()
        val sessionId = ++playbackSessionId

        streamCandidates = emptyList()
        currentCandidateIndex = 0
        hasTriedSearchFallback = false

        _playbackError.value = null
        _currentPosition.value = 0L
        _duration.value = parseDurationMs(song.duration)
        JayraPlaybackBridge.positionMs = 0L
        JayraPlaybackBridge.durationMs = _duration.value

        _lyrics.value = null
        if (song.title.isNotBlank()) {
            _isLyricsLoading.value = true
            lyricsJob = viewModelScope.launch {
                val durSec = (parseDurationMs(song.duration) / 1000L).toInt().coerceAtLeast(0)
                val lrcRes = runCatching { com.jayra.app.data.LrclibClient.fetchLyrics(song.title, song.artist, durSec) }.getOrNull()
                val fetched = if (lrcRes != null && lrcRes.lines.isNotEmpty()) {
                    val mappedLines = lrcRes.lines.mapIndexed { idx, line ->
                        val nextStart = lrcRes.lines.getOrNull(idx + 1)?.startMs ?: (line.startMs + 4000L)
                        YtMusicClient.LyricLine(
                            text = line.text,
                            startMs = line.startMs,
                            endMs = if (lrcRes.synced && nextStart > line.startMs) nextStart else line.startMs
                        )
                    }
                    YtMusicClient.LyricsResult(
                        synced = lrcRes.synced,
                        lines = mappedLines,
                        plainText = lrcRes.lines.joinToString("\n") { it.text }
                    )
                } else {
                    runCatching { YtMusicClient.fetchLyrics(song.id, song.title, song.artist) }.getOrNull()
                }
                if (sessionId == playbackSessionId) {
                    _lyrics.value = fetched
                    _isLyricsLoading.value = false
                    updateBridgeLyrics(0L)
                }
            }
        } else {
            _isLyricsLoading.value = false
        }

        if (song.audioUrl.isNotBlank()) {
            streamCandidates = listOf(
                YtMusicClient.StreamResult(
                    url = song.audioUrl,
                    userAgent = NetworkClient.BROWSER_UA,
                    needsMusicOrigin = false,
                    headers = emptyMap(),
                    mimeType = null,
                    isHls = song.audioUrl.contains(".m3u8", ignoreCase = true),
                    clientName = "DIRECT"
                )
            )
            currentCandidateIndex = 0
            Log.d(PLAYBACK_TAG, "Using direct audioUrl for ${song.id} sessionId=$playbackSessionId")
            playCandidate(streamCandidates[0])
            return
        }

        if (song.source == "youtube" && song.id.isNotBlank()) {
            _isBuffering.value = true
            resolveJob = viewModelScope.launch {
                val (candidates, reason) = YtMusicClient.resolveStreamCandidates(song.id)
                if (sessionId != playbackSessionId) return@launch
                if (candidates.isNotEmpty()) {
                    Log.d(PLAYBACK_TAG, "resolveStreamCandidates success: ${candidates.size} candidates sessionId=$playbackSessionId")
                    streamCandidates = candidates
                    currentCandidateIndex = 0
                    playCandidate(candidates[0])
                } else if (!hasTriedSearchFallback) {
                    hasTriedSearchFallback = true
                    Log.w(PLAYBACK_TAG, "Direct resolve failed for ${song.id} ($reason), trying search fallback sessionId=$playbackSessionId")
                    fallbackToYouTubeFullTrack(song, sessionId, reason)
                } else {
                    _isBuffering.value = false
                    _isPlaying.value = false
                    _playbackError.value = reason ?: "Stream audio tidak ditemukan"
                }
            }
        } else {
            hasTriedSearchFallback = true
            Log.w(PLAYBACK_TAG, "Non-youtube source, using search fallback for ${song.id} sessionId=$playbackSessionId")
            fallbackToYouTubeFullTrack(song, sessionId, null)
        }
    }

    private fun fallbackToYouTubeFullTrack(song: Song, sessionId: Long, prevReason: String? = null) {
        Log.d(PLAYBACK_TAG, "fallbackToYouTubeFullTrack: ${song.title} (${song.id}) prevReason=$prevReason sessionId=$sessionId")
        resolveJob?.cancel()
        _isBuffering.value = true
        resolveJob = viewModelScope.launch {
            val (candidates, reason) = withContext(Dispatchers.IO) {
                runCatching {
                    val q = "${song.title} ${song.artist}".trim()
                    val matches = YtMusicClient.searchSongs(q, 4)
                    val alt = matches.firstOrNull { it.id != song.id } ?: matches.firstOrNull()
                    if (alt != null) {
                        Log.d(PLAYBACK_TAG, "fallbackToYouTubeFullTrack: found alternative ${alt.id} (${alt.title}) sessionId=$sessionId")
                        YtMusicClient.resolveStreamCandidates(alt.id)
                    } else {
                        emptyList<YtMusicClient.StreamResult>() to (prevReason ?: "Lagu pengganti tidak ditemukan")
                    }
                }.getOrElse { e ->
                    Log.w(PLAYBACK_TAG, "fallbackToYouTubeFullTrack: search failed: ${e.message} sessionId=$sessionId")
                    emptyList<YtMusicClient.StreamResult>() to (e.message ?: prevReason ?: "Gagal mencari stream")
                }
            }
            if (sessionId != playbackSessionId) return@launch
            if (candidates.isNotEmpty()) {
                Log.d(PLAYBACK_TAG, "fallbackToYouTubeFullTrack: success with ${candidates.size} candidates sessionId=$sessionId")
                streamCandidates = candidates
                currentCandidateIndex = 0
                playCandidate(candidates[0])
            } else {
                _isBuffering.value = false
                _isPlaying.value = false
                _playbackError.value = "Stream audio tidak tersedia (${reason ?: prevReason ?: "Server sibuk"})"
                Log.e(PLAYBACK_TAG, "fallbackToYouTubeFullTrack: all attempts failed sessionId=$sessionId")
            }
        }
    }

    fun onPlayPauseClick() {
        val player = exoPlayer ?: run {
            _currentSong.value?.let { playSong(it) }
            return
        }
        if (_playbackError.value != null) {
            Log.d(PLAYBACK_TAG, "onPlayPauseClick: retryPlayback due to error sessionId=$playbackSessionId")
            retryPlayback()
            return
        }
        if (player.isPlaying) {
            Log.d(PLAYBACK_TAG, "onPlayPauseClick: pause sessionId=$playbackSessionId")
            player.pause()
        } else {
            Log.d(PLAYBACK_TAG, "onPlayPauseClick: play (state=${player.playbackState}) sessionId=$playbackSessionId")
            if (player.playbackState == Player.STATE_IDLE) {
                val song = _currentSong.value
                if (streamCandidates.isEmpty() && song != null) {
                    playSong(song)
                    return
                }
                player.prepare()
            } else if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
                player.prepare()
            }
            player.play()
        }
    }

    fun onSeekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        exoPlayer?.let { player ->
            player.seekTo(clamped)
            _currentPosition.value = clamped
            JayraPlaybackBridge.positionMs = clamped
            updateBridgeLyrics(clamped)
        }
    }

    private fun activeQueue(): List<Song> {
        val searchSongs = (uiState.value as? MusicUiState.Success)?.songs.orEmpty()
        return if (searchSongs.isNotEmpty()) searchSongs else _quickPicks.value
    }

    fun togglePlayPause() {
        if (_isPlaying.value) exoPlayer?.pause() else exoPlayer?.play()
    }

    fun onNext() {
        val currentQueue = _queue.value
        if (currentQueue.isEmpty()) return
        if (_isShuffle.value && currentQueue.size > 1) {
            var candidate = currentQueue.indices.random()
            if (candidate == 0) candidate = 1
            selectAndPlaySong(currentQueue[candidate])
        } else if (currentQueue.size > 1) {
            selectAndPlaySong(currentQueue[1])
        } else if (_repeatMode.value == RepeatMode.ALL) {
            selectAndPlaySong(currentQueue[0])
        }
    }

    fun onPrev() {
        val currentList = activeQueue()
        if (currentList.isEmpty()) return
        val currentIndex = currentList.indexOfFirst { it.id == _currentSong.value?.id }
        val prevIndex = if (currentIndex <= 0) currentList.size - 1 else currentIndex - 1
        selectAndPlaySong(currentList[prevIndex])
    }

    fun onShuffleToggle() {
        _isShuffle.value = !_isShuffle.value
    }

    fun onRepeatToggle() {
        _repeatMode.value = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }

    fun onRetry() {
        val q = lastQuery.ifBlank { _searchQuery.value }
        if (q.isBlank()) {
            loadQuickPicks()
        } else {
            viewModelScope.launch {
                executeSearch(q)
            }
        }
    }

    private fun parseDurationMs(durationText: String): Long {
        val parts = durationText.trim().split(":")
        return try {
            when (parts.size) {
                2 -> ((parts[0].toLong() * 60L) + parts[1].toLong()) * 1000L
                3 -> ((parts[0].toLong() * 3600L) + (parts[1].toLong() * 60L) + parts[2].toLong()) * 1000L
                else -> 0L
            }
        } catch (_: Exception) {
            0L
        }
    }

    private fun updateBridgeLyrics(positionMs: Long) {
        val lyr = _lyrics.value ?: return
        if (!lyr.synced || lyr.lines.isEmpty()) {
            JayraPlaybackBridge.lyricPrev = ""
            JayraPlaybackBridge.lyricCurrent = lyr.lines.firstOrNull()?.text.orEmpty()
            JayraPlaybackBridge.lyricNext = lyr.lines.getOrNull(1)?.text.orEmpty()
            return
        }
        val idx = lyr.lines.indexOfLast { it.startMs <= positionMs }.coerceAtLeast(0)
        JayraPlaybackBridge.lyricPrev = lyr.lines.getOrNull(idx - 1)?.text.orEmpty()
        JayraPlaybackBridge.lyricCurrent = lyr.lines.getOrNull(idx)?.text.orEmpty()
        JayraPlaybackBridge.lyricNext = lyr.lines.getOrNull(idx + 1)?.text.orEmpty()
    }

    private fun startProgressTracking() {
        progressUpdateJob?.cancel()
        progressUpdateJob = viewModelScope.launch {
            var lastNotifAt = 0L
            while (isActive) {
                val player = exoPlayer ?: break
                if (!player.isPlaying) break
                val p = player.currentPosition.coerceAtLeast(0L)
                _currentPosition.value = p
                JayraPlaybackBridge.positionMs = p
                updateBridgeLyrics(p)
                val d = player.duration
                if (d > 0L) {
                    _duration.value = d
                    JayraPlaybackBridge.durationMs = d
                }
                val now = System.currentTimeMillis()
                if (now - lastNotifAt >= 1000L) {
                    lastNotifAt = now
                    _currentSong.value?.let { current ->
                        runCatching {
                            com.jayra.app.service.MusicNotificationService.updateNotification(
                                context = getApplication(),
                                title = current.title,
                                artist = current.artist,
                                isPlaying = true,
                                positionMs = p,
                                durationMs = d.coerceAtLeast(0L),
                                coverUrl = current.coverUrl
                            )
                        }
                    }
                }
                delay(150L)
            }
        }
    }

    private fun stopProgressTracking() {
        progressUpdateJob?.cancel()
    }

    private fun releasePlayer() {
        Log.d(PLAYBACK_TAG, "releasePlayer sessionId=$playbackSessionId")
        resolveJob?.cancel()
        lyricsJob?.cancel()
        stopProgressTracking()
        try {
            exoPlayer?.stop()
            exoPlayer?.release()
        } catch (_: Exception) {
        }
        exoPlayer = null
        _isPlaying.value = false
        _isBuffering.value = false
        JayraPlaybackBridge.isPlaying = false
    }

    override fun onCleared() {
        super.onCleared()
        Log.d(PLAYBACK_TAG, "onCleared sessionId=$playbackSessionId")
        releasePlayer()
    }
}