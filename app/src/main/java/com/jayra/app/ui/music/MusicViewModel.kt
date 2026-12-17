package com.jayra.app.ui.music

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.jayra.app.data.ytmusic.MusicUiState
import com.jayra.app.data.ytmusic.YtMusicPlayerResponse
import com.jayra.app.data.ytmusic.YtMusicRepository
import com.jayra.app.data.ytmusic.YtMusicSong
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

@OptIn(FlowPreview::class)
class MusicViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: YtMusicRepository = YtMusicRepository(application)
) : AndroidViewModel(application) {

    // UI State from repository
    private val _uiState = MutableStateFlow<MusicUiState>(MusicUiState.Loading)
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _currentSong = MutableStateFlow<YtMusicSong?>(null)
    val currentSong: StateFlow<YtMusicSong?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private val _isRepeat = MutableStateFlow(false)
    val isRepeat: StateFlow<Boolean> = _isRepeat.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private var progressUpdateJob: Job? = null
    private var lastQuery: String = ""

    init {
        viewModelScope.launch {
            repository.loadHome().let { sections ->
                _uiState.value = if (sections.isNotEmpty()) MusicUiState.HomeSuccess(sections) else MusicUiState.Empty
            }
            _searchQuery
                .debounce(450L)
                .distinctUntilChanged()
                .collect { query ->
                    if (query.isNotBlank()) {
                        executeSearch(query)
                    } else {
                        viewModelScope.launch {
                            repository.loadHome().let { sections ->
                                _uiState.value = if (sections.isNotEmpty()) MusicUiState.HomeSuccess(sections) else MusicUiState.Empty
                            }
                        }
                    }
                }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        return ExoPlayer.Builder(getApplication())
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
            .apply {
                setAudioAttributes(audioAttributes, true)
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        _isPlaying.value = playing
                        if (playing) {
                            _isBuffering.value = false
                            startProgressTracking()
                        } else {
                            stopProgressTracking()
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> _isBuffering.value = true
                            Player.STATE_READY -> {
                                _isBuffering.value = false
                                _playbackError.value = null
                                val d = duration
                                if (d > 0L) _duration.value = d
                            }
                            Player.STATE_ENDED -> {
                                _isBuffering.value = false
                                if (_isRepeat.value) {
                                    seekTo(0L)
                                    playWhenReady = true
                                } else {
                                    onNext()
                                }
                            }
                            Player.STATE_IDLE -> _isBuffering.value = false
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        _isPlaying.value = false
                        _isBuffering.value = false
                        _playbackError.value = "Gagal memutar audio (${error.errorCodeName})"
                    }
                })
                exoPlayer = this
            }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun searchNow(query: String = _searchQuery.value) {
        viewModelScope.launch {
            executeSearch(query)
        }
    }

    private suspend fun executeSearch(rawQuery: String) {
        val query = rawQuery.trim()
        lastQuery = query
        if (query.isBlank()) {
            _uiState.value = MusicUiState.Loading
            repository.loadHome().let { sections ->
                _uiState.value = if (sections.isNotEmpty()) MusicUiState.HomeSuccess(sections) else MusicUiState.Empty
            }
            return
        }

        _uiState.value = MusicUiState.Loading
        try {
            val songs = repository.search(query)
            if (songs.isNotEmpty()) {
                _uiState.value = MusicUiState.Success(songs)
            } else {
                _uiState.value = MusicUiState.Empty
            }
        } catch (e: Exception) {
            _uiState.value = MusicUiState.Error(e.localizedMessage ?: "Gagal mencari lagu")
        }
    }

    fun onSongClick(song: YtMusicSong) {
        if (_currentSong.value?.id == song.id && exoPlayer != null) {
            onPlayPauseClick()
            return
        }
        _currentSong.value = song
        playSong(song)
    }

    private fun playSong(song: YtMusicSong) {
        _playbackError.value = null
        _currentPosition.value = 0L
        _duration.value = song.durationMs

        if (song.audioUrl.isBlank()) {
            viewModelScope.launch {
                probeAndPlay(song)
            }
            return
        }

        try {
            _isBuffering.value = true
            val player = ensurePlayer()
            player.setMediaItem(MediaItem.fromUri(song.audioUrl))
            player.prepare()
            player.playWhenReady = true
        } catch (e: Exception) {
            _isBuffering.value = false
            _isPlaying.value = false
            _playbackError.value = e.localizedMessage ?: "Gagal memutar lagu"
        }
    }

    private suspend fun probeAndPlay(song: YtMusicSong) {
        val response = repository.probeStreamingUrl(song.videoId)
        if (response != null && response.streamingUrl != null && response.streamingUrl!!.isNotBlank()) {
            val updatedSong = song.copy(audioUrl = response.streamingUrl!!)
            _currentSong.value = updatedSong
            playSong(updatedSong)
        } else {
            _isBuffering.value = false
            _playbackError.value = "Gagal mendapatkan stream audio"
        }
    }

    fun onPlayPauseClick() {
        val player = exoPlayer ?: run {
            _currentSong.value?.let { playSong(it) }
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                player.prepare()
            }
            player.play()
        }
    }

    fun onSeekTo(positionMs: Long) {
        exoPlayer?.let { player ->
            player.seekTo(positionMs.coerceAtLeast(0L))
            _currentPosition.value = positionMs
        }
    }

    fun onNext() {
        val currentList = (_uiState.value as? MusicUiState.Success)?.songs.orEmpty()
        if (currentList.isEmpty()) return
        val currentIndex = currentList.indexOfFirst { it.id == _currentSong.value?.id }
        val nextIndex = if (_isShuffle.value && currentList.size > 1) {
            var candidate = currentList.indices.random()
            if (candidate == currentIndex) candidate = (currentIndex + 1) % currentList.size
            candidate
        } else {
            if (currentIndex == -1 || currentIndex >= currentList.size - 1) 0 else currentIndex + 1
        }
        val nextSong = currentList[nextIndex]
        _currentSong.value = nextSong
        playSong(nextSong)
    }

    fun onPrev() {
        val currentList = (_uiState.value as? MusicUiState.Success)?.songs.orEmpty()
        if (currentList.isEmpty()) return
        val currentIndex = currentList.indexOfFirst { it.id == _currentSong.value?.id }
        val prevIndex = if (currentIndex <= 0) currentList.size - 1 else currentIndex - 1
        val prevSong = currentList[prevIndex]
        _currentSong.value = prevSong
        playSong(prevSong)
    }

    fun onShuffleToggle() {
        _isShuffle.value = !_isShuffle.value
    }

    fun onRepeatToggle() {
        _isRepeat.value = !_isRepeat.value
    }

    fun onRetry() {
        viewModelScope.launch {
            if (lastQuery.isBlank()) {
                repository.loadHome().let { sections ->
                    _uiState.value = if (sections.isNotEmpty()) MusicUiState.HomeSuccess(sections) else MusicUiState.Empty
                }
            } else {
                executeSearch(lastQuery)
            }
        }
    }

    private fun startProgressTracking() {
        progressUpdateJob?.cancel()
        progressUpdateJob = viewModelScope.launch {
            while (isActive) {
                val player = exoPlayer ?: break
                if (!player.isPlaying) break
                _currentPosition.value = player.currentPosition.coerceAtLeast(0L)
                val d = player.duration
                if (d > 0L) _duration.value = d
                delay(500L)
            }
        }
    }

    private fun stopProgressTracking() {
        progressUpdateJob?.cancel()
    }

    private fun releasePlayer() {
        stopProgressTracking()
        try {
            exoPlayer?.stop()
            exoPlayer?.release()
        } catch (_: Exception) {
        }
        exoPlayer = null
        _isPlaying.value = false
        _isBuffering.value = false
    }

    override fun onCleared() {
        super.onCleared()
        releasePlayer()
    }
}
