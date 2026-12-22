package com.jayra.app.ui.music

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import com.jayra.app.data.NetworkClient
import com.jayra.app.data.Song
import com.jayra.app.data.YtMusicClient
import com.jayra.app.service.MusicPlaybackService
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface MusicUiState {
    data object Loading : MusicUiState
    data class Success(val songs: List<Song>) : MusicUiState
    data object Empty : MusicUiState
    data class Error(val message: String) : MusicUiState
}

@OptIn(FlowPreview::class, UnstableApi::class)
class MusicViewModel @JvmOverloads constructor(
    application: Application,
) : AndroidViewModel(application) {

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

    private var mediaController: MediaController? = null
    private var mediaControllerCallback: MediaController.Listener? = null
    private var controllerConnected = false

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

    init {
        loadHistory()
        loadQuickPicks()
        JayraPlaybackBridge.onTogglePlayPause = { onPlayPauseClick() }
        JayraPlaybackBridge.onNext = { onNext() }
        JayraPlaybackBridge.onPrev = { onPrev() }
        Log.d(PLAYBACK_TAG, "MusicViewModel initialized")
        initMediaController()
        viewModelScope.launch {
            _searchQuery
                .debounce(450L)
                .distinctUntilChanged()
                .collect { query ->
                    executeSearch(query)
                }
        }
    }

    @OptIn(UnstableApi::class)
    private fun initMediaController() {
        viewModelScope.launch {
            try {
                val sessionToken = MusicPlaybackService.getSessionToken(getApplication())
                if (sessionToken != null) {
                    mediaController = MediaController.Builder(getApplication(), sessionToken).build()
                    mediaControllerCallback = object : MediaController.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            val stateName = when (playbackState) {
                                Player.STATE_IDLE -> "IDLE"
                                Player.STATE_BUFFERING -> "BUFFERING"
                                Player.STATE_READY -> "READY"
                                Player.STATE_ENDED -> "ENDED"
                                else -> "UNKNOWN($playbackState)"
                            }
                            Log.d(PLAYBACK_TAG, "Controller onPlaybackStateChanged: $stateName")
                            _isBuffering.value = playbackState == Player.STATE_BUFFERING
                            if (playbackState == Player.STATE_READY) {
                                _isBuffering.value = false
                                _playbackError.value = null
                                val d = mediaController?.playbackInfo?.duration ?: 0L
                                if (d > 0L) {
                                    _duration.value = d
                                    JayraPlaybackBridge.durationMs = d
                                }
                            } else if (playbackState == Player.STATE_ENDED) {
                                _isBuffering.value = false
                                when (_repeatMode.value) {
                                    RepeatMode.ONE -> {
                                        mediaController?.seekTo(0L)
                                        mediaController?.play()
                                    }
                                    RepeatMode.ALL, RepeatMode.OFF -> {
                                        onNext()
                                    }
                                }
                            } else if (playbackState == Player.STATE_IDLE) {
                                _isBuffering.value = false
                            }
                        }

                        override fun onIsPlayingChanged(playing: Boolean) {
                            Log.d(PLAYBACK_TAG, "Controller onIsPlayingChanged: playing=$playing")
                            _isPlaying.value = playing
                            JayraPlaybackBridge.isPlaying = playing
                            if (playing) {
                                _isBuffering.value = false
                                _playbackError.value = null
                                startProgressTracking()
                            } else {
                                stopProgressTracking()
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            Log.e(PLAYBACK_TAG, "Controller onPlayerError: ${error.errorCodeName} - ${error.message}", error)
                            handlePlayerError(error)
                        }
                    }
                    mediaController?.addListener(mediaControllerCallback!!)
                    controllerConnected = true
                    Log.d(PLAYBACK_TAG, "MediaController connected")
                } else {
                    Log.w(PLAYBACK_TAG, "Session token not available yet, will retry")
                }
            } catch (e: Exception) {
                Log.w(PLAYBACK_TAG, "MediaController init failed: ${e.message}")
                controllerConnected = false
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
                _quickPicksError.value = "Tidak dapat memuat daftar musik. Periksa koneksi internet."
            }
        }
    }

    private fun ensureServiceStarted(song: Song) {
        val intent = Intent(getApplication(), MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_PLAY_SONG
            putExtra(MusicPlaybackService.EXTRA_VIDEO_ID, song.id)
            putExtra(MusicPlaybackService.EXTRA_TITLE, song.title)
            putExtra(MusicPlaybackService.EXTRA_ARTIST, song.artist)
            putExtra(MusicPlaybackService.EXTRA_COVER_URL, song.coverUrl)
            putExtra(MusicPlaybackService.EXTRA_DURATION, song.duration)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getApplication().startForegroundService(intent)
        } else {
            getApplication().startService(intent)
        }
    }

    private fun playCandidate(result: YtMusicClient.StreamResult) {
        Log.d(PLAYBACK_TAG, "playCandidate: client=${result.clientName} url=${result.url} mime=${result.mimeType} isHls=${result.isHls} needsMusicOrigin=${result.needsMusicOrigin} headers=${result.headers} sessionId=$playbackSessionId")
        
        val mediaItem = MediaItem.Builder()
            .setUri(result.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setMediaId(_currentSong.value?.id ?: "")
                    .setTitle(_currentSong.value?.title ?: "")
                    .setArtist(_currentSong.value?.artist ?: "")
                    .setArtworkUri(_currentSong.value?.coverUrl ?: "")
                    .build()
            )
            .apply {
                when {
                    result.isHls || result.url.contains(".m3u8", ignoreCase = true) ||
                        result.url.contains("/hls_variant/", ignoreCase = true) -> {
                        setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                    }
                    !result.mimeType.isNullOrBlank() -> {
                        setMimeType(result.mimeType)
                    }
                }
            }
            .build()

        if (controllerConnected && mediaController != null) {
            mediaController?.setMediaItems(listOf(mediaItem))
            mediaController?.prepare()
            mediaController?.play()
            Log.d(PLAYBACK_TAG, "Service: playback started via MediaController sessionId=$playbackSessionId")
        } else {
            Log.w(PLAYBACK_TAG, "MediaController not connected")
            _playbackError.value = "Koneksi ke pemutar media gagal. Coba lagi."
        }
    }

    private fun handlePlayerError(error: PlaybackException) {
        Log.w(PLAYBACK_TAG, "handlePlayerError: ${error.errorCodeName} - ${error.message} candidates=${streamCandidates.size} currentIdx=$currentCandidateIndex sessionId=$playbackSessionId")
        _isPlaying.value = false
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

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun searchNow(query: String = _searchQuery.value) {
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
                runCatching { YtMusicClient.searchSongs(query, 20) }
                    .onFailure { Log.w(TAG, "searchSongs failed: ${it.message}") }
                    .getOrDefault(emptyList())
            }
            for (song in ytList) {
                val key = "${song.title.lowercase()}::${song.artist.lowercase()}"
                if (seenKeys.add(key)) {
                    results.add(song)
                }
            }

            if (results.isNotEmpty()) {
                _uiState.value = MusicUiState.Success(results)
                addHistory(query)
            } else {
                _uiState.value = MusicUiState.Error("Lagu \"$query\" tidak ditemukan atau server sibuk")
            }
        } catch (e: Exception) {
            _uiState.value = MusicUiState.Error(e.localizedMessage ?: "Gagal mencari lagu")
        }
    }

    fun onSongClick(song: Song) {
        if (_currentSong.value?.id == song.id && controllerConnected && _playbackError.value == null) {
            onPlayPauseClick()
            return
        }
        selectAndPlaySong(song)
    }

    fun selectAndPlaySong(song: Song) {
        _currentSong.value = song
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
        if (song.source == "youtube" && song.id.isNotBlank()) {
            _isLyricsLoading.value = true
            lyricsJob = viewModelScope.launch {
                val fetched = runCatching { YtMusicClient.fetchLyrics(song.id) }.getOrNull()
                if (sessionId == playbackSessionId) {
                    _lyrics.value = fetched
                    _isLyricsLoading.value = false
                    updateBridgeLyrics(0L)
                }
            }
        } else {
            _isLyricsLoading.value = false
        }

        ensureServiceStarted(song)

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
        if (_playbackError.value != null) {
            Log.d(PLAYBACK_TAG, "onPlayPauseClick: retryPlayback due to error sessionId=$playbackSessionId")
            retryPlayback()
            return
        }
        if (controllerConnected && mediaController != null) {
            if (mediaController!!.playbackInfo.playbackState == Player.STATE_PLAYING) {
                Log.d(PLAYBACK_TAG, "onPlayPauseClick: pause sessionId=$playbackSessionId")
                mediaController?.pause()
            } else {
                Log.d(PLAYBACK_TAG, "onPlayPauseClick: play (state=${mediaController?.playbackInfo?.playbackState}) sessionId=$playbackSessionId")
                if (mediaController?.playbackInfo?.playbackState == Player.STATE_IDLE) {
                    val song = _currentSong.value
                    if (streamCandidates.isEmpty() && song != null) {
                        playSong(song)
                        return
                    }
                    mediaController?.prepare()
                } else if (mediaController?.playbackInfo?.playbackState == Player.STATE_ENDED) {
                    mediaController?.seekTo(0L)
                    mediaController?.prepare()
                }
                mediaController?.play()
            }
        } else {
            Log.w(PLAYBACK_TAG, "onPlayPauseClick: MediaController not connected")
            _playbackError.value = "Pemutar media tidak siap. Coba lagi."
        }
    }

    fun onSeekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        _currentPosition.value = clamped
        JayraPlaybackBridge.positionMs = clamped
        updateBridgeLyrics(clamped)
    }

    private fun activeQueue(): List<Song> {
        val searchSongs = (uiState.value as? MusicUiState.Success)?.songs.orEmpty()
        return if (searchSongs.isNotEmpty()) searchSongs else _quickPicks.value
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
            while (isActive) {
                val controller = mediaController ?: break
                if (controller.playbackInfo.playbackState != Player.STATE_PLAYING) break
                val p = controller.playbackInfo.position.coerceAtLeast(0L)
                _currentPosition.value = p
                JayraPlaybackBridge.positionMs = p
                updateBridgeLyrics(p)
                val d = controller.playbackInfo.duration
                if (d > 0L) {
                    _duration.value = d
                    JayraPlaybackBridge.durationMs = d
                }
                delay(500L)
            }
        }
    }

    private fun stopProgressTracking() {
        progressUpdateJob?.cancel()
    }

    private fun releaseController() {
        Log.d(PLAYBACK_TAG, "releaseController sessionId=$playbackSessionId")
        resolveJob?.cancel()
        lyricsJob?.cancel()
        stopProgressTracking()
        mediaController?.removeListener(mediaControllerCallback!!)
        mediaController?.release()
        mediaController = null
        controllerConnected = false
        _isPlaying.value = false
        _isBuffering.value = false
        JayraPlaybackBridge.isPlaying = false
    }

    override fun onCleared() {
        super.onCleared()
        Log.d(PLAYBACK_TAG, "onCleared sessionId=$playbackSessionId")
        releaseController()
    }
}