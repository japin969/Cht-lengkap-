package com.jayra.app.ui.donghua

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.AnimeStreamServer
import com.jayra.app.data.DonghuaApiClient
import com.jayra.app.data.DonghuaDetailResponse
import com.jayra.app.data.DonghuaEpisodeRef
import com.jayra.app.data.DonghuaEpisodeResponse
import com.jayra.app.data.DonghuaGenreItem
import com.jayra.app.data.DonghuaItem
import com.jayra.app.data.DonghuaScheduleDay
import com.jayra.app.data.DonghuaStreamSource
import com.jayra.app.data.JayraStreamExtractor
import com.jayra.app.data.NetworkClient
import com.jayra.app.data.StreamErrorRecord
import com.squareup.moshi.Types
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Immutable
data class DonghuaHomeUiState(
    val isLoading: Boolean = true,
    val page: Int = 1,
    val latestRelease: List<DonghuaItem> = emptyList(),
    val ongoing: List<DonghuaItem> = emptyList(),
    val latest: List<DonghuaItem> = emptyList(),
    val completed: List<DonghuaItem> = emptyList(),
    val error: String? = null
)

@Immutable
data class DonghuaBrowseUiState(
    val mode: String = "ongoing", // ongoing, completed, latest, az, genre, season, search
    val query: String = "",
    val activeSlug: String = "A",
    val activeSeason: String = "2026",
    val activeGenreName: String = "",
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = false,
    val items: List<DonghuaItem> = emptyList(),
    val genres: List<DonghuaGenreItem> = emptyList(),
    val azLetters: List<String> = listOf("0-9") + ('A'..'Z').map { it.toString() },
    val error: String? = null
)

@Immutable
data class DonghuaScheduleUiState(
    val isLoading: Boolean = false,
    val schedule: List<DonghuaScheduleDay> = emptyList(),
    val error: String? = null
)

@Immutable
data class DonghuaDetailUiState(
    val slug: String = "",
    val isLoading: Boolean = false,
    val detail: DonghuaDetailResponse? = null,
    val error: String? = null
)

@Immutable
data class DonghuaPlayerUiState(
    val episodeSlug: String = "",
    val title: String = "",
    val episodeData: DonghuaEpisodeResponse? = null,
    val rawServers: List<DonghuaStreamSource> = emptyList(),
    val resolvedStreams: List<AnimeStreamServer> = emptyList(),
    val activeStreamIndex: Int = 0,
    val streamErrors: List<StreamErrorRecord> = emptyList(),
    val isLoading: Boolean = false,
    val isResolvingServer: Boolean = false,
    val error: String? = null
) {
    val activeStream: AnimeStreamServer? get() = resolvedStreams.getOrNull(activeStreamIndex)
}

class DonghuaViewModel(application: Application) : AndroidViewModel(application) {
    private val api = DonghuaApiClient.service
    private val prefs = application.getSharedPreferences("jayra_donghua_prefs", Context.MODE_PRIVATE)
    private val listAdapter = NetworkClient.moshi.adapter<List<DonghuaItem>>(
        Types.newParameterizedType(List::class.java, DonghuaItem::class.java)
    )

    private val _homeState = MutableStateFlow(DonghuaHomeUiState())
    val homeState: StateFlow<DonghuaHomeUiState> = _homeState.asStateFlow()

    private val _browseState = MutableStateFlow(DonghuaBrowseUiState())
    val browseState: StateFlow<DonghuaBrowseUiState> = _browseState.asStateFlow()

    private val _scheduleState = MutableStateFlow(DonghuaScheduleUiState())
    val scheduleState: StateFlow<DonghuaScheduleUiState> = _scheduleState.asStateFlow()

    private val _detailState = MutableStateFlow(DonghuaDetailUiState())
    val detailState: StateFlow<DonghuaDetailUiState> = _detailState.asStateFlow()

    private val _playerState = MutableStateFlow(DonghuaPlayerUiState())
    val playerState: StateFlow<DonghuaPlayerUiState> = _playerState.asStateFlow()

    private val _myList = MutableStateFlow<List<DonghuaItem>>(emptyList())
    val myList: StateFlow<List<DonghuaItem>> = _myList.asStateFlow()

    private val _history = MutableStateFlow<List<DonghuaItem>>(emptyList())
    val history: StateFlow<List<DonghuaItem>> = _history.asStateFlow()

    private val safeHandler = CoroutineExceptionHandler { _, _ -> }
    private var searchJob: Job? = null
    private var resolveJob: Job? = null

    init {
        loadSavedLists()
        loadHome(1)
    }

    fun loadHome(page: Int = 1) {
        viewModelScope.launch(safeHandler) {
            _homeState.update { it.copy(isLoading = true, page = page, error = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    coroutineScope {
                        val hDef = async { runCatching { api.getHome(page) }.getOrNull() }
                        val oDef = async { runCatching { api.getOngoing(page) }.getOrNull() }
                        val lDef = async { runCatching { api.getLatest(page) }.getOrNull() }
                        val cDef = async { runCatching { api.getCompleted(page) }.getOrNull() }
                        listOf(hDef.await(), oDef.await(), lDef.await(), cDef.await())
                    }
                }
            }
            val list = result.getOrNull()
            val home = list?.getOrNull(0) as? com.jayra.app.data.DonghuaHomeResponse
            val ongoing = (list?.getOrNull(1) as? com.jayra.app.data.DonghuaListResponse)?.resolveItems().orEmpty()
            val latest = (list?.getOrNull(2) as? com.jayra.app.data.DonghuaListResponse)?.resolveItems().orEmpty()
            val completed = (list?.getOrNull(3) as? com.jayra.app.data.DonghuaListResponse)?.resolveItems().orEmpty()
            val latestRel = home?.latestRelease.orEmpty()
            val homeComp = home?.completedDonghua.orEmpty()
            _homeState.update {
                it.copy(
                    isLoading = false,
                    latestRelease = latestRel.distinctBy { x -> x.resolvedSlug },
                    ongoing = ongoing.distinctBy { x -> x.resolvedSlug },
                    latest = latest.distinctBy { x -> x.resolvedSlug },
                    completed = (completed.ifEmpty { homeComp }).distinctBy { x -> x.resolvedSlug },
                    error = if (latestRel.isEmpty() && ongoing.isEmpty() && latest.isEmpty()) "Gagal memuat katalog Donghua." else null
                )
            }
        }
    }

    fun ensureBrowseLoaded() {
        val cur = _browseState.value
        if (cur.genres.isEmpty()) {
            viewModelScope.launch(safeHandler) {
                val g = withContext(Dispatchers.IO) { runCatching { api.getGenres().data.orEmpty() }.getOrDefault(emptyList()) }
                _browseState.update { it.copy(genres = g) }
            }
        }
        if (cur.items.isEmpty() && !cur.isLoading) {
            loadBrowse(mode = cur.mode, slug = cur.activeSlug, season = cur.activeSeason, page = 1)
        }
    }

    fun onSearchChange(q: String) {
        _browseState.update { it.copy(query = q) }
        searchJob?.cancel()
        if (q.isBlank()) {
            loadBrowse(mode = "ongoing", page = 1)
            return
        }
        searchJob = viewModelScope.launch(safeHandler) {
            delay(380L)
            loadBrowse(mode = "search", query = q.trim(), page = 1)
        }
    }

    fun loadBrowse(
        mode: String = _browseState.value.mode,
        slug: String = _browseState.value.activeSlug,
        season: String = _browseState.value.activeSeason,
        genreName: String = _browseState.value.activeGenreName,
        query: String = _browseState.value.query,
        page: Int = 1
    ) {
        viewModelScope.launch(safeHandler) {
            _browseState.update {
                it.copy(
                    mode = mode,
                    activeSlug = slug,
                    activeSeason = season,
                    activeGenreName = genreName,
                    page = page,
                    isLoading = true,
                    error = null
                )
            }
            val resp = withContext(Dispatchers.IO) {
                runCatching {
                    when (mode) {
                        "ongoing" -> api.getOngoing(page)
                        "completed" -> api.getCompleted(page)
                        "latest" -> api.getLatest(page)
                        "az" -> api.getAzList(slug, page)
                        "genre" -> api.getByGenre(slug, page)
                        "season" -> api.getBySeason(season)
                        "search" -> api.search(query, page)
                        else -> api.getOngoing(page)
                    }
                }.getOrNull()
            }
            val items = resp?.resolveItems().orEmpty().distinctBy { it.resolvedSlug }
            _browseState.update {
                it.copy(
                    isLoading = false,
                    items = items,
                    azLetters = resp?.azListLetters?.takeIf { l -> l.isNotEmpty() } ?: it.azLetters,
                    hasNextPage = resp?.pagination?.hasNextPage == true || (items.size >= 15 && mode != "season"),
                    error = if (resp == null) "Gagal memuat daftar Donghua." else null
                )
            }
        }
    }

    fun ensureScheduleLoaded() {
        if (_scheduleState.value.schedule.isNotEmpty() || _scheduleState.value.isLoading) return
        viewModelScope.launch(safeHandler) {
            _scheduleState.update { it.copy(isLoading = true, error = null) }
            val resp = withContext(Dispatchers.IO) { runCatching { api.getSchedule() }.getOrNull() }
            _scheduleState.update {
                it.copy(
                    isLoading = false,
                    schedule = resp?.schedule.orEmpty(),
                    error = if (resp == null) "Gagal memuat jadwal rilis." else null
                )
            }
        }
    }

    fun loadDetail(slug: String) {
        val cleanSlug = slug.trim().trimEnd('/').substringAfterLast('/')
        viewModelScope.launch(safeHandler) {
            _detailState.update { it.copy(slug = cleanSlug, isLoading = true, detail = null, error = null) }
            val det = withContext(Dispatchers.IO) { runCatching { api.getDetail(cleanSlug) }.getOrNull() }
            _detailState.update {
                it.copy(
                    isLoading = false,
                    detail = det,
                    error = if (det == null || det.title.isNullOrBlank()) "Detail Donghua tidak ditemukan." else null
                )
            }
        }
    }

    fun loadEpisode(episodeSlug: String, titleHint: String) {
        val cleanEpSlug = episodeSlug.trim().trimEnd('/').substringAfterLast('/')
        resolveJob?.cancel()
        failedRawUrls.clear()
        resolveJob = viewModelScope.launch(safeHandler) {
            _playerState.update {
                DonghuaPlayerUiState(
                    episodeSlug = cleanEpSlug,
                    title = titleHint,
                    isLoading = true,
                    isResolvingServer = true
                )
            }
            val ep = withContext(Dispatchers.IO) { runCatching { api.getEpisode(cleanEpSlug) }.getOrNull() }
            if (ep == null) {
                val crossStreams = com.jayra.app.data.CrossSourceStreamResolver.resolveFromOtherSources(
                    rawTitle = _detailState.value.detail?.title ?: titleHint,
                    episodeHint = titleHint,
                    excludeProvider = "donghua"
                )
                if (crossStreams.isNotEmpty()) {
                    _playerState.update {
                        it.copy(
                            resolvedStreams = crossStreams,
                            activeStreamIndex = 0,
                            streamErrors = emptyList(),
                            isLoading = false,
                            isResolvingServer = false,
                            error = null
                        )
                    }
                    return@launch
                }
                _playerState.update { it.copy(isLoading = false, isResolvingServer = false, error = "Episode gagal dimuat.") }
                return@launch
            }
            val allServers = buildList {
                ep.streaming?.mainUrl?.let { if (!it.url.isNullOrBlank()) add(it) }
                ep.streaming?.servers.orEmpty().forEach { s ->
                    if (!s.url.isNullOrBlank() && none { it.url == s.url }) add(s)
                }
            }.sortedBy { priorityRank(it.name, it.url) }

            _playerState.update {
                it.copy(
                    title = ep.episode?.takeIf { t -> t.isNotBlank() } ?: titleHint,
                    episodeData = ep,
                    rawServers = allServers,
                    isLoading = false
                )
            }

            if (allServers.isEmpty()) {
                val crossStreams = com.jayra.app.data.CrossSourceStreamResolver.resolveFromOtherSources(
                    rawTitle = _detailState.value.detail?.title ?: titleHint,
                    episodeHint = ep.episode ?: titleHint,
                    excludeProvider = "donghua"
                )
                if (crossStreams.isNotEmpty()) {
                    _playerState.update {
                        it.copy(
                            resolvedStreams = crossStreams,
                            activeStreamIndex = 0,
                            streamErrors = emptyList(),
                            isResolvingServer = false,
                            error = null
                        )
                    }
                    return@launch
                }
                _playerState.update { it.copy(isResolvingServer = false, error = "Server streaming belum tersedia.") }
                return@launch
            }

            val errors = mutableListOf<StreamErrorRecord>()
            for (batch in allServers.chunked(3)) {
                val results = withContext(Dispatchers.IO) {
                    coroutineScope {
                        batch.map { srv ->
                            async {
                                val rawUrl = srv.url?.trim().orEmpty()
                                val label = srv.name?.trim()?.ifBlank { "Server" } ?: "Server"
                                val res = runCatching {
                                    withTimeoutOrNull(14_000L) {
                                        JayraStreamExtractor.extract(rawUrl, label, "HD", "https://anichin.moe/")
                                    }.orEmpty()
                                }
                                Triple(label, rawUrl, res)
                            }
                        }.map { it.await() }
                    }
                }
                val batchStreams = results
                    .flatMap { it.third.getOrDefault(emptyList()) }
                    .distinctBy { it.url }
                if (batchStreams.isNotEmpty()) {
                    _playerState.update {
                        it.copy(
                            resolvedStreams = batchStreams,
                            activeStreamIndex = 0,
                            streamErrors = emptyList(),
                            isResolvingServer = false,
                            error = null
                        )
                    }
                    return@launch
                }
                results.forEach { (label, rawUrl, res) ->
                    val msg = res.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "Stream kosong / mirror 404"
                    errors.add(StreamErrorRecord(label, "NO_MEDIA", "$msg | URL: $rawUrl"))
                }
            }

            val crossStreams = com.jayra.app.data.CrossSourceStreamResolver.resolveFromOtherSources(
                rawTitle = _detailState.value.detail?.title ?: titleHint,
                episodeHint = ep.episode ?: titleHint,
                excludeProvider = "donghua"
            )
            if (crossStreams.isNotEmpty()) {
                _playerState.update {
                    it.copy(
                        resolvedStreams = crossStreams,
                        activeStreamIndex = 0,
                        streamErrors = emptyList(),
                        isResolvingServer = false,
                        error = null
                    )
                }
                return@launch
            }

            _playerState.update {
                it.copy(
                    resolvedStreams = emptyList(),
                    streamErrors = errors,
                    isResolvingServer = false,
                    error = "Semua server (${allServers.size}) gagal diputar."
                )
            }
        }
    }

    fun reportStreamError(record: StreamErrorRecord) {
        _playerState.update { cur ->
            if (cur.streamErrors.any { it.sourceName == record.sourceName && it.exceptionText == record.exceptionText }) cur
            else cur.copy(streamErrors = cur.streamErrors + record)
        }
    }

    private val failedRawUrls = mutableSetOf<String>()

    fun autoFallbackNextServer(): Boolean {
        val st = _playerState.value
        val next = st.activeStreamIndex + 1
        if (next in st.resolvedStreams.indices) {
            _playerState.update { it.copy(activeStreamIndex = next) }
            return true
        }
        st.activeStream?.url?.let { failedRawUrls.add(it) }
        val remaining = st.rawServers.filter { s ->
            val u = s.url?.trim().orEmpty()
            u.isNotBlank() && u !in failedRawUrls
        }
        if (remaining.isEmpty()) return false
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch(safeHandler) {
            _playerState.update { it.copy(isResolvingServer = true, error = null) }
            for (srv in remaining) {
                val rawUrl = srv.url?.trim().orEmpty()
                failedRawUrls.add(rawUrl)
                val label = srv.name?.trim()?.ifBlank { "Server" } ?: "Server"
                val streams = withContext(Dispatchers.IO) {
                    runCatching {
                        withTimeoutOrNull(14_000L) {
                            JayraStreamExtractor.extract(rawUrl, label, "HD", "https://anichin.moe/")
                        }.orEmpty()
                    }.getOrDefault(emptyList())
                }.filter { it.url !in failedRawUrls }
                if (streams.isNotEmpty()) {
                    _playerState.update {
                        it.copy(resolvedStreams = streams, activeStreamIndex = 0, streamErrors = emptyList(), isResolvingServer = false, error = null)
                    }
                    return@launch
                }
            }
            _playerState.update {
                it.copy(resolvedStreams = emptyList(), isResolvingServer = false, error = "Semua server gagal diputar.")
            }
        }
        return true
    }

    fun toggleMyList(item: DonghuaItem) {
        val cur = _myList.value.toMutableList()
        val idx = cur.indexOfFirst { it.resolvedSlug == item.resolvedSlug }
        if (idx >= 0) cur.removeAt(idx) else cur.add(0, item)
        _myList.value = cur
        runCatching { prefs.edit().putString("my_list", listAdapter.toJson(cur)).commit() }
    }

    fun recordHistory(item: DonghuaItem) {
        val cur = _history.value.filterNot { it.resolvedSlug == item.resolvedSlug }.toMutableList()
        cur.add(0, item)
        val trimmed = cur.take(30)
        _history.value = trimmed
        runCatching { prefs.edit().putString("history", listAdapter.toJson(trimmed)).commit() }
    }

    private fun loadSavedLists() {
        runCatching {
            prefs.getString("my_list", null)?.let { _myList.value = listAdapter.fromJson(it).orEmpty() }
            prefs.getString("history", null)?.let { _history.value = listAdapter.fromJson(it).orEmpty() }
        }
    }

    private fun priorityRank(name: String?, url: String?): Int {
        val s = (name.orEmpty() + " " + url.orEmpty()).lowercase()
        return when {
            s.contains("blog") || s.contains("gdrive") || s.contains("drive.google") -> 0
            s.contains("okru") || s.contains("ok.ru") -> 2
            s.contains("rumble") -> 4
            s.contains("pixeldrain") -> 5
            s.contains("filedon") -> 6
            s.contains("gofile") -> 7
            s.contains("mega") -> 8
            s.contains("vidhide") || s.contains("filelions") || s.contains("streamwish") -> 14
            else -> 25
        }
    }
}
