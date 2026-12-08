package com.jayra.app.ui.winbu

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.AnimeMirrorRaw
import com.jayra.app.data.AnimeStreamServer
import com.jayra.app.data.BloggerStreamExtractor
import com.jayra.app.data.NetworkClient
import com.jayra.app.data.StreamErrorRecord
import com.jayra.app.data.WinbuApiClient
import com.jayra.app.data.WinbuDirectScraper
import com.jayra.app.data.WinbuDetailData
import com.jayra.app.data.WinbuDownloadGroup
import com.jayra.app.data.WinbuEpisodeData
import com.jayra.app.data.WinbuGenreItem
import com.jayra.app.data.WinbuHomeData
import com.jayra.app.data.WinbuItem
import com.jayra.app.data.WinbuPagination
import com.squareup.moshi.Types
import java.util.Calendar
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Immutable
data class WinbuHomeUiState(
    val isLoading: Boolean = true,
    val isCategoryLoading: Boolean = false,
    val selectedCategoryKey: String = "home",
    val homeData: WinbuHomeData? = null,
    val categoryItems: List<WinbuItem> = emptyList(),
    val donghuaRail: List<WinbuItem> = emptyList(),
    val updateRail: List<WinbuItem> = emptyList(),
    val ongoingRail: List<WinbuItem> = emptyList(),
    val populerRail: List<WinbuItem> = emptyList(),
    val error: String? = null
)

@Immutable
data class WinbuExploreUiState(
    val query: String = "",
    val directoryMode: String = "catalog",
    val selectedGenre: WinbuGenreItem? = null,
    val genres: List<WinbuGenreItem> = emptyList(),
    val items: List<WinbuItem> = emptyList(),
    val pagination: WinbuPagination? = null,
    val currentPage: Int = 1,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null
)

@Immutable
data class WinbuCatalogUiState(
    val title: String = "",
    val sourceKey: String = "latest",
    val genreSlug: String? = null,
    val items: List<WinbuItem> = emptyList(),
    val pagination: WinbuPagination? = null,
    val currentPage: Int = 1,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null
)

@Immutable
data class WinbuScheduleUiState(
    val selectedDay: String = "senin",
    val availableDays: List<String> = listOf(
        "senin", "selasa", "rabu", "kamis", "jumat", "sabtu", "minggu", "acak", "all"
    ),
    val items: List<WinbuItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

@Immutable
data class WinbuDetailUiState(
    val itemId: String = "",
    val kindHint: String = "anime",
    val isLoading: Boolean = false,
    val detail: WinbuDetailData? = null,
    val isBookmarked: Boolean = false,
    val error: String? = null
)

@Immutable
data class WinbuServerOption(
    val id: String,
    val label: String,
    val resolution: String,
    val post: String? = null,
    val nume: String? = null,
    val type: String = "schtml",
    val directUrl: String? = null
)

@Immutable
data class WinbuPlayerUiState(
    val episodeId: String = "",
    val title: String = "",
    val episodeData: WinbuEpisodeData? = null,
    val serverOptions: List<WinbuServerOption> = emptyList(),
    val selectedOptionId: String? = null,
    val resolvedStreams: List<AnimeStreamServer> = emptyList(),
    val activeStreamIndex: Int = 0,
    val streamErrors: List<StreamErrorRecord> = emptyList(),
    val fallbackEmbedUrl: String? = null,
    val isLoading: Boolean = false,
    val isResolvingServer: Boolean = false,
    val error: String? = null
) {
    val activeStream: AnimeStreamServer?
        get() = resolvedStreams.getOrNull(activeStreamIndex)
}

class WinbuViewModel(application: Application) : AndroidViewModel(application) {

    private val api = WinbuApiClient.service
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val homeAdapter = NetworkClient.moshi.adapter(WinbuHomeData::class.java)
    private val listAdapter = NetworkClient.moshi.adapter<List<WinbuItem>>(
        Types.newParameterizedType(List::class.java, WinbuItem::class.java)
    )

    private val _homeState = MutableStateFlow(WinbuHomeUiState())
    val homeState: StateFlow<WinbuHomeUiState> = _homeState.asStateFlow()

    private val _exploreState = MutableStateFlow(WinbuExploreUiState())
    val exploreState: StateFlow<WinbuExploreUiState> = _exploreState.asStateFlow()

    private val _catalogState = MutableStateFlow(WinbuCatalogUiState())
    val catalogState: StateFlow<WinbuCatalogUiState> = _catalogState.asStateFlow()

    private val _scheduleState = MutableStateFlow(
        WinbuScheduleUiState(selectedDay = defaultIndonesianDay())
    )
    val scheduleState: StateFlow<WinbuScheduleUiState> = _scheduleState.asStateFlow()

    private val _detailState = MutableStateFlow(WinbuDetailUiState())
    val detailState: StateFlow<WinbuDetailUiState> = _detailState.asStateFlow()

    private val _playerState = MutableStateFlow(WinbuPlayerUiState())
    val playerState: StateFlow<WinbuPlayerUiState> = _playerState.asStateFlow()

    private val _myList = MutableStateFlow<List<WinbuItem>>(emptyList())
    val myList: StateFlow<List<WinbuItem>> = _myList.asStateFlow()

    private val _history = MutableStateFlow<List<WinbuItem>>(emptyList())
    val history: StateFlow<List<WinbuItem>> = _history.asStateFlow()

    private data class PrefetchedWinbuEpisode(
        val epData: WinbuEpisodeData,
        val options: List<WinbuServerOption>,
        val firstOptionId: String?,
        val preResolvedStreams: List<AnimeStreamServer>
    )

    private val prefetchLock = Any()
    private val episodePrefetchCache = object : LinkedHashMap<String, PrefetchedWinbuEpisode>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PrefetchedWinbuEpisode>?): Boolean {
            return size > 4
        }
    }
    private var searchJob: Job? = null
    private var resolveJob: Job? = null
    private var nextEpisodePrefetchJob: Job? = null
    private val embedUrlCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    init {
        restoreLocalState()
        loadHome(forceRefresh = false)
    }

    private fun restoreLocalState() {
        runCatching {
            prefs.getString(KEY_HOME_CACHE, null)?.let { json ->
                homeAdapter.fromJson(json)?.let { cached ->
                    _homeState.update { it.copy(homeData = cached, isLoading = false) }
                }
            }
            prefs.getString(KEY_MY_LIST, null)?.let { json ->
                _myList.value = listAdapter.fromJson(json).orEmpty()
            }
            prefs.getString(KEY_HISTORY, null)?.let { json ->
                _history.value = listAdapter.fromJson(json).orEmpty()
            }
        }
    }

    fun loadHome(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            _homeState.update {
                it.copy(
                    isLoading = forceRefresh || it.homeData == null,
                    error = null
                )
            }
            val homeResult = withContext(Dispatchers.IO) {
                runCatching { api.getHome().data ?: WinbuDirectScraper.fetchHomeFallback() }
                    .recoverCatching { WinbuDirectScraper.fetchHomeFallback() }
            }
            homeResult.onSuccess { data ->
                if (data != null) {
                    _homeState.update { it.copy(homeData = data, isLoading = false, error = null) }
                    withContext(Dispatchers.IO) {
                        runCatching {
                            prefs.edit().putString(KEY_HOME_CACHE, homeAdapter.toJson(data)).apply()
                        }
                    }
                    if (forceRefresh || _homeState.value.populerRail.isEmpty()) loadSecondaryHomeRails()
                } else {
                    _homeState.update {
                        it.copy(isLoading = false, error = "Server sedang dalam gangguan")
                    }
                }
            }.onFailure { err ->
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        error = if (it.homeData == null) err.localizedMessage ?: "Server sedang dalam gangguan" else null
                    )
                }
            }
        }
    }

    private fun loadSecondaryHomeRails() {
        viewModelScope.launch(Dispatchers.IO) {
            delay(450L)
            val populer = runCatching { api.getPopuler(1).resolveItems().distinctBy { it.resolvedId.ifBlank { it.displayTitle } } }.getOrDefault(emptyList())
            val ongoing = runCatching { api.getOngoing(1).resolveItems().distinctBy { it.resolvedId.ifBlank { it.displayTitle } } }.getOrDefault(emptyList())
            _homeState.update {
                it.copy(
                    populerRail = populer.ifEmpty { it.populerRail },
                    ongoingRail = ongoing.ifEmpty { it.ongoingRail }
                )
            }
            delay(500L)
            val update = runCatching { api.getUpdate(1).resolveItems().distinctBy { it.resolvedId.ifBlank { it.displayTitle } } }.getOrDefault(emptyList())
            val donghua = runCatching { api.getAnimeDonghua(1).resolveItems().distinctBy { it.resolvedId.ifBlank { it.displayTitle } } }.getOrDefault(emptyList())
            _homeState.update {
                it.copy(
                    updateRail = update.ifEmpty { it.updateRail },
                    donghuaRail = donghua.ifEmpty { it.donghuaRail }
                )
            }
        }
    }

    fun selectHomeCategory(key: String) {
        _homeState.update { it.copy(selectedCategoryKey = key) }
        if (key == "home") return
        viewModelScope.launch {
            _homeState.update { it.copy(isCategoryLoading = true, error = null) }
            val res = withContext(Dispatchers.IO) {
                runCatching { fetchBySourceKey(key, null, 1).resolveItems() }
            }
            res.onSuccess { list ->
                _homeState.update { it.copy(categoryItems = list, isCategoryLoading = false) }
            }.onFailure { err ->
                _homeState.update {
                    it.copy(isCategoryLoading = false, error = err.localizedMessage ?: "Gagal memuat kategori")
                }
            }
        }
    }

    fun ensureExploreLoaded() {
        val state = _exploreState.value
        if (state.genres.isEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                val genres = runCatching { api.getGenres().data.orEmpty() }.getOrDefault(emptyList())
                _exploreState.update { it.copy(genres = genres) }
            }
        }
        if (state.items.isEmpty() && !state.isLoading) {
            loadExplorePage(page = 1, append = false)
        }
    }

    fun updateSearchQuery(query: String) {
        _exploreState.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(360L)
            loadExplorePage(page = 1, append = false)
        }
    }

    fun setExploreMode(mode: String) {
        _exploreState.update {
            it.copy(directoryMode = mode, selectedGenre = null, query = "")
        }
        loadExplorePage(page = 1, append = false)
    }

    fun selectExploreGenre(genre: WinbuGenreItem?) {
        _exploreState.update { it.copy(selectedGenre = genre, query = "") }
        loadExplorePage(page = 1, append = false)
    }

    fun loadExploreNextPage() {
        val cur = _exploreState.value
        if (cur.isLoading || cur.isLoadingMore || cur.pagination?.hasNext != true) return
        loadExplorePage(page = cur.currentPage + 1, append = true)
    }

    private fun loadExplorePage(page: Int, append: Boolean) {
        viewModelScope.launch {
            val state = _exploreState.value
            _exploreState.update {
                it.copy(isLoading = !append, isLoadingMore = append, error = null)
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val trimmed = state.query.trim()
                    when {
                        trimmed.isNotEmpty() -> api.search(trimmed, page)
                        state.selectedGenre != null -> api.getByGenre(state.selectedGenre.resolvedSlug, page)
                        else -> fetchBySourceKey(state.directoryMode, null, page)
                    }
                }
            }
            result.onSuccess { env ->
                val incoming = env.resolveItems()
                _exploreState.update { prev ->
                    prev.copy(
                        items = if (append) (prev.items + incoming).distinctBy { it.resolvedId + it.displayTitle } else incoming,
                        pagination = env.pagination,
                        currentPage = page,
                        isLoading = false,
                        isLoadingMore = false
                    )
                }
            }.onFailure { err ->
                _exploreState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = err.localizedMessage ?: "Gagal memuat daftar"
                    )
                }
            }
        }
    }

    fun openCatalog(title: String, sourceKey: String, genreSlug: String? = null) {
        _catalogState.value = WinbuCatalogUiState(
            title = title,
            sourceKey = sourceKey,
            genreSlug = genreSlug,
            isLoading = true
        )
        loadCatalogPage(page = 1, append = false)
    }

    fun loadCatalogNextPage() {
        val cur = _catalogState.value
        if (cur.isLoading || cur.isLoadingMore || cur.pagination?.hasNext != true) return
        loadCatalogPage(page = cur.currentPage + 1, append = true)
    }

    private fun loadCatalogPage(page: Int, append: Boolean) {
        viewModelScope.launch {
            val cur = _catalogState.value
            _catalogState.update { it.copy(isLoading = !append, isLoadingMore = append, error = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { fetchBySourceKey(cur.sourceKey, cur.genreSlug, page) }
            }
            result.onSuccess { env ->
                val incoming = env.resolveItems()
                _catalogState.update { prev ->
                    prev.copy(
                        items = if (append) (prev.items + incoming).distinctBy { it.resolvedId + it.displayTitle } else incoming,
                        pagination = env.pagination,
                        currentPage = page,
                        isLoading = false,
                        isLoadingMore = false
                    )
                }
            }.onFailure { err ->
                _catalogState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = err.localizedMessage ?: "Gagal memuat katalog"
                    )
                }
            }
        }
    }

    fun ensureScheduleLoaded() {
        val state = _scheduleState.value
        if (state.items.isEmpty() && !state.isLoading) {
            loadSchedule(state.selectedDay)
        }
    }

    fun loadSchedule(day: String) {
        viewModelScope.launch {
            _scheduleState.update { it.copy(selectedDay = day, isLoading = true, error = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { api.getSchedule(day) }
            }
            result.onSuccess { env ->
                val days = env.availableDays?.takeIf { it.isNotEmpty() } ?: _scheduleState.value.availableDays
                _scheduleState.update {
                    it.copy(availableDays = days, items = env.resolveItems(), isLoading = false)
                }
            }.onFailure { err ->
                _scheduleState.update {
                    it.copy(isLoading = false, error = err.localizedMessage ?: "Gagal memuat jadwal")
                }
            }
        }
    }

    fun loadDetail(id: String, kindHint: String) {
        viewModelScope.launch {
            val bookmarked = _myList.value.any { it.resolvedId == id }
            _detailState.value = WinbuDetailUiState(
                itemId = id,
                kindHint = kindHint,
                isLoading = true,
                isBookmarked = bookmarked
            )
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cleanId = id.trim().trimEnd('/').substringAfterLast('/')
                    val lower = kindHint.lowercase()
                    val order = when {
                        lower.contains("film") || lower.contains("movie") -> listOf("film", "series", "anime")
                        lower.contains("series") || lower.contains("tv") || lower.contains("other") -> listOf("series", "film", "anime")
                        else -> listOf("anime", "series", "film")
                    }
                    fun WinbuDetailData?.hasPlayableOrMeta(): Boolean =
                        this != null && (!episodes.isNullOrEmpty() || !streamOptions.isNullOrEmpty() || !downloads.isNullOrEmpty())
                    var bestMetaOnly: WinbuDetailData? = null
                    var resolved: WinbuDetailData? = null
                    for (kind in order) {
                        val candidate = runCatching {
                            when (kind) {
                                "film" -> api.getFilmDetail(cleanId).data
                                "series" -> api.getSeriesDetail(cleanId).data
                                else -> api.getAnimeDetail(cleanId).data
                            }
                        }.getOrNull()
                        if (candidate.hasPlayableOrMeta()) {
                            resolved = candidate
                            break
                        }
                        if (bestMetaOnly == null && candidate != null && !candidate.title.isNullOrBlank()) {
                            bestMetaOnly = candidate
                        }
                    }
                    resolved ?: WinbuDirectScraper.fetchDetailFallback(cleanId, kindHint) ?: bestMetaOnly
                }
            }
            result.onSuccess { data ->
                if (data != null) {
                    _detailState.update { it.copy(detail = data, isLoading = false) }
                    recordHistory(
                        WinbuItem(
                            title = data.displayTitle,
                            id = id,
                            type = data.info?.type ?: kindHint,
                            image = data.bestImage,
                            rating = data.info?.rating
                        )
                    )
                } else {
                    _detailState.update { it.copy(isLoading = false, error = "Server sedang dalam gangguan") }
                }
            }.onFailure { err ->
                _detailState.update {
                    it.copy(isLoading = false, error = err.localizedMessage ?: "Server sedang dalam gangguan")
                }
            }
        }
    }

    fun toggleBookmark(item: WinbuItem) {
        val current = _myList.value.toMutableList()
        val idx = current.indexOfFirst { it.resolvedId == item.resolvedId }
        val nowSaved = if (idx >= 0) {
            current.removeAt(idx)
            false
        } else {
            current.add(0, item)
            true
        }
        _myList.value = current
        if (_detailState.value.itemId == item.resolvedId) {
            _detailState.update { it.copy(isBookmarked = nowSaved) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefs.edit().putString(KEY_MY_LIST, listAdapter.toJson(current)).apply() }
        }
    }

    private fun recordHistory(item: WinbuItem) {
        if (item.resolvedId.isBlank()) return
        val updated = (_history.value.filterNot { it.resolvedId == item.resolvedId }).let {
            listOf(item) + it
        }.take(30)
        _history.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefs.edit().putString(KEY_HISTORY, listAdapter.toJson(updated)).apply() }
        }
    }

    private var serverSelectJob: Job? = null
    private val failedOptionIds = LinkedHashSet<String>()
    private val safeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        _playerState.update {
            it.copy(
                isLoading = false,
                isResolvingServer = false,
                error = it.error ?: (throwable.localizedMessage ?: "Server sedang dalam gangguan")
            )
        }
    }

    fun loadPlayer(episodeId: String, titleHint: String, isDirectFilm: Boolean) {
        resolveJob?.cancel()
        serverSelectJob?.cancel()
        nextEpisodePrefetchJob?.cancel()
        if (episodeId.isBlank()) {
            _playerState.value = WinbuPlayerUiState(
                episodeId = episodeId,
                title = titleHint,
                isLoading = false,
                error = "ID episode tidak valid."
            )
            return
        }
        failedOptionIds.clear()
        resolveJob = viewModelScope.launch(safeExceptionHandler) {
            _playerState.value = WinbuPlayerUiState(
                episodeId = episodeId,
                title = titleHint,
                isLoading = true
            )
            if (isDirectFilm) {
                loadDirectFilmPlayer(episodeId, titleHint)
                return@launch
            }
            val cached = synchronized(prefetchLock) { episodePrefetchCache[episodeId] }
            if (cached != null) {
                applyPrefetchedEpisode(episodeId, titleHint, cached)
                return@launch
            }
            val epRes = withContext(Dispatchers.IO) {
                runCatching {
                    val apiEp = api.getEpisodeDetail(episodeId).data
                    if (apiEp == null || (apiEp.streams.isNullOrEmpty() && apiEp.downloads.isNullOrEmpty())) {
                        WinbuDirectScraper.fetchEpisodeFallback(episodeId) ?: apiEp
                    } else apiEp
                }.recoverCatching { WinbuDirectScraper.fetchEpisodeFallback(episodeId) }
            }
            epRes.onSuccess { epData ->
                if (epData == null) {
                    _playerState.update { it.copy(isLoading = false, error = "Server sedang dalam gangguan") }
                    return@onSuccess
                }
                applyLoadedEpisode(episodeId, titleHint, epData)
            }.onFailure { err ->
                _playerState.update {
                    it.copy(isLoading = false, error = err.localizedMessage ?: "Server sedang dalam gangguan")
                }
            }
        }
    }

    private suspend fun loadDirectFilmPlayer(episodeId: String, titleHint: String) {
        val cleanId = episodeId.trim().trimEnd('/').substringAfterLast('/')
        var detail = _detailState.value.detail
        var options = buildFilmServerOptions(detail)
        if (options.isEmpty()) {
            val fetched = withContext(Dispatchers.IO) {
                runCatching { api.getFilmDetail(cleanId).data }.getOrNull()
                    ?: runCatching { api.getSeriesDetail(cleanId).data }.getOrNull()
                    ?: runCatching { api.getAnimeDetail(cleanId).data }.getOrNull()
                    ?: runCatching { WinbuDirectScraper.fetchDetailFallback(cleanId, "film") }.getOrNull()
            }
            if (fetched != null) {
                detail = fetched
                options = buildFilmServerOptions(fetched)
            }
        }
        if (options.isEmpty()) {
            val epId = detail?.episodes?.firstOrNull { it.resolvedId.isNotBlank() }?.resolvedId ?: cleanId
            val epData = withContext(Dispatchers.IO) {
                runCatching {
                    val apiEp = api.getEpisodeDetail(epId).data
                    if (apiEp == null || (apiEp.streams.isNullOrEmpty() && apiEp.downloads.isNullOrEmpty())) {
                        WinbuDirectScraper.fetchEpisodeFallback(epId) ?: apiEp
                    } else apiEp
                }.getOrNull()
            }
            if (epData != null) {
                val epOpts = buildEpisodeServerOptions(epData)
                if (epOpts.isNotEmpty()) {
                    applyLoadedEpisode(epId, detail?.displayTitle ?: titleHint, epData)
                    return
                }
            }
        }
        _playerState.update {
            it.copy(
                title = detail?.displayTitle ?: titleHint,
                serverOptions = options,
                streamErrors = emptyList(),
                isLoading = false,
                error = if (options.isEmpty()) "Server video film tidak tersedia." else null
            )
        }
        options.firstOrNull()?.let { selectServerOption(it) }
    }

    private fun applyLoadedEpisode(episodeId: String, titleHint: String, epData: WinbuEpisodeData) {
        val options = buildEpisodeServerOptions(epData)
        _playerState.update {
            it.copy(
                title = epData.title?.takeIf { t -> t.isNotBlank() } ?: titleHint,
                episodeData = epData,
                serverOptions = options,
                streamErrors = emptyList(),
                isLoading = false,
                error = if (options.isEmpty()) "Belum ada sumber stream." else null
            )
        }
        options.firstOrNull()?.let { selectServerOption(it) }
        prefetchNextEpisodeInBackground(episodeId, epData)
    }

    private fun applyPrefetchedEpisode(episodeId: String, titleHint: String, cached: PrefetchedWinbuEpisode) {
        val epData = cached.epData
        val hasPreResolved = cached.preResolvedStreams.isNotEmpty()
        _playerState.update {
            it.copy(
                title = epData.title?.takeIf { t -> t.isNotBlank() } ?: titleHint,
                episodeData = epData,
                serverOptions = cached.options,
                selectedOptionId = if (hasPreResolved) cached.firstOptionId else null,
                resolvedStreams = if (hasPreResolved) cached.preResolvedStreams else emptyList(),
                activeStreamIndex = 0,
                streamErrors = emptyList(),
                isLoading = false,
                isResolvingServer = false,
                error = if (cached.options.isEmpty()) "Belum ada sumber stream." else null
            )
        }
        if (!hasPreResolved) {
            cached.options.firstOrNull()?.let { selectServerOption(it) }
        }
        prefetchNextEpisodeInBackground(episodeId, epData)
    }

    private fun prefetchNextEpisodeInBackground(currentEpisodeId: String, epData: WinbuEpisodeData) {
        val nextId = epData.navigation?.next?.validId?.takeIf { it != currentEpisodeId } ?: return
        val alreadyCached = synchronized(prefetchLock) { episodePrefetchCache.containsKey(nextId) }
        if (alreadyCached) return
        nextEpisodePrefetchJob?.cancel()
        nextEpisodePrefetchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(4_500L)
            val nextData = runCatching { api.getEpisodeDetail(nextId).data }.getOrNull() ?: return@launch
            val nextOptions = buildEpisodeServerOptions(nextData)
            val firstOpt = nextOptions.firstOrNull()
            val streams = if (firstOpt != null) {
                runCatching {
                    withTimeoutOrNull(10_000L) { resolveOptionToStreams(firstOpt) } ?: emptyList()
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            synchronized(prefetchLock) {
                episodePrefetchCache[nextId] = PrefetchedWinbuEpisode(
                    epData = nextData,
                    options = nextOptions,
                    firstOptionId = firstOpt?.id,
                    preResolvedStreams = streams
                )
            }
        }
    }

    fun selectServerOption(option: WinbuServerOption, allowCascade: Boolean = true) {
        serverSelectJob?.cancel()
        serverSelectJob = viewModelScope.launch(safeExceptionHandler) {
            val allOptions = _playerState.value.serverOptions
            val startIndex = allOptions.indexOfFirst { it.id == option.id }.coerceAtLeast(0)
            val candidates = if (allowCascade && allOptions.isNotEmpty()) {
                (allOptions.drop(startIndex) + allOptions.take(startIndex))
                    .filterNot { it.id in failedOptionIds }
                    .ifEmpty { listOf(option) }
            } else {
                listOf(option)
            }

            var firstEmbedFallback: String? = null
            var lastTriedLabel = option.label

            for (candidate in candidates) {
                lastTriedLabel = candidate.label
                _playerState.update {
                    it.copy(
                        selectedOptionId = candidate.id,
                        resolvedStreams = emptyList(),
                        activeStreamIndex = 0,
                        isResolvingServer = true,
                        fallbackEmbedUrl = null,
                        error = null
                    )
                }
                val resolved = withContext(Dispatchers.IO) {
                    runCatching {
                        withTimeoutOrNull(14_000L) { resolveOptionToStreams(candidate) } ?: emptyList()
                    }.getOrDefault(emptyList())
                }
                if (_playerState.value.selectedOptionId != candidate.id) return@launch
                if (resolved.isNotEmpty()) {
                    _playerState.update {
                        it.copy(
                            resolvedStreams = resolved,
                            activeStreamIndex = 0,
                            streamErrors = emptyList(),
                            isResolvingServer = false,
                            fallbackEmbedUrl = null,
                            error = null
                        )
                    }
                    return@launch
                }
                failedOptionIds.add(candidate.id)
                if (firstEmbedFallback == null) {
                    firstEmbedFallback = withContext(Dispatchers.IO) {
                        runCatching { fetchRawEmbedUrl(candidate) }.getOrNull()
                    }
                }
            }

            val crossStreams = com.jayra.app.data.CrossSourceStreamResolver.resolveFromOtherSources(
                rawTitle = _detailState.value.detail?.displayTitle ?: _playerState.value.title,
                episodeHint = _playerState.value.title,
                excludeProvider = "winbu"
            )
            if (crossStreams.isNotEmpty()) {
                _playerState.update {
                    it.copy(
                        resolvedStreams = crossStreams,
                        activeStreamIndex = 0,
                        streamErrors = emptyList(),
                        fallbackEmbedUrl = null,
                        isResolvingServer = false,
                        error = null
                    )
                }
                return@launch
            }

            _playerState.update {
                it.copy(
                    resolvedStreams = emptyList(),
                    activeStreamIndex = 0,
                    fallbackEmbedUrl = null,
                    isResolvingServer = false,
                    error = "Semua mirror ($lastTriedLabel) mati atau tidak tersedia di sumber lain."
                )
            }
        }
    }

    fun switchActiveStream(index: Int): Boolean {
        val streams = _playerState.value.resolvedStreams
        if (index !in streams.indices) return false
        _playerState.update { it.copy(activeStreamIndex = index) }
        return true
    }

    /** Dipanggil player setiap kali satu sumber gagal. Menyimpan detail lengkap per sumber. */
    fun reportStreamError(record: StreamErrorRecord) {
        _playerState.update { cur ->
            val exists = cur.streamErrors.any { it.sourceName == record.sourceName && it.exceptionText == record.exceptionText }
            if (exists) cur else cur.copy(streamErrors = cur.streamErrors + record)
        }
    }

    fun autoFallbackNextServer(): Boolean {
        val state = _playerState.value
        val nextIdx = state.activeStreamIndex + 1
        if (nextIdx in state.resolvedStreams.indices) {
            _playerState.update { it.copy(activeStreamIndex = nextIdx) }
            return true
        }
        state.selectedOptionId?.let { failedOptionIds.add(it) }
        val nextOption = state.serverOptions.firstOrNull { it.id !in failedOptionIds } ?: return false
        selectServerOption(nextOption, allowCascade = true)
        return true
    }

    private suspend fun fetchBySourceKey(key: String, genreSlug: String?, page: Int) =
        when (key) {
            "anime" -> api.getAnimeDonghua(page)
            "animedonghua" -> api.getAnimeDonghua(page)
            "film" -> api.getFilm(page)
            "series" -> api.getSeries(page)
            "tvshow" -> api.getTvShow(page)
            "others" -> api.getOthers(page)
            "update" -> api.getUpdate(page)
            "latest" -> api.getLatest(page)
            "ongoing" -> api.getOngoing(page)
            "completed" -> api.getCompleted(page)
            "populer" -> api.getPopuler(page)
            "all-anime" -> api.getAllAnime(page)
            "all-anime-reverse" -> api.getAllAnimeReverse(page)
            "list" -> api.getList(page)
            "genre" -> api.getByGenre(genreSlug.orEmpty(), page)
            else -> api.getCatalog(page)
        }

    private fun buildEpisodeServerOptions(ep: WinbuEpisodeData): List<WinbuServerOption> {
        val list = mutableListOf<WinbuServerOption>()
        val sortedStreams = ep.streams.orEmpty().sortedBy { priorityRank(it.server, it.resolution) }
        sortedStreams.forEachIndexed { idx, s ->
            val d = s.data ?: return@forEachIndexed
            val post = d.post?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val nume = d.nume?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val res = s.resolution?.takeIf { it.isNotBlank() } ?: "HD"
            val srv = s.server?.takeIf { it.isNotBlank() } ?: "Server"
            list.add(
                WinbuServerOption(
                    id = "srv_${post}_${nume}_$idx",
                    label = "$srv $res",
                    resolution = res,
                    post = post,
                    nume = nume,
                    type = d.type?.takeIf { it.isNotBlank() } ?: "schtml"
                )
            )
        }
        appendDownloadDirectOptions(ep.downloads.orEmpty(), list)
        return list
    }

    private fun buildFilmServerOptions(detail: WinbuDetailData?): List<WinbuServerOption> {
        if (detail == null) return emptyList()
        val list = mutableListOf<WinbuServerOption>()
        detail.streamOptions.orEmpty().forEach { (resKey, opts) ->
            if (resKey.contains("trailer", true)) return@forEach
            opts.filterNot { it.server.orEmpty().contains("trailer", true) || it.type.orEmpty().contains("trailer", true) }.sortedBy { priorityRank(it.server, resKey) }.forEachIndexed { idx, o ->
                val post = o.post?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                val nume = o.nume?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                val srv = o.server?.takeIf { it.isNotBlank() } ?: "Server"
                list.add(
                    WinbuServerOption(
                        id = "film_${post}_${nume}_$idx",
                        label = "$srv $resKey",
                        resolution = resKey,
                        post = post,
                        nume = nume,
                        type = o.type?.takeIf { it.isNotBlank() } ?: "schtml"
                    )
                )
            }
        }
        appendDownloadDirectOptions(detail.downloads.orEmpty(), list)
        return list
    }

    private fun appendDownloadDirectOptions(
        downloads: List<WinbuDownloadGroup>,
        out: MutableList<WinbuServerOption>
    ) {
        val supportedHosts = listOf(
            "pixeldrain.com", "filedon.co", "gofile.io", "mega.nz", "drive.google.com", "blogger.com",
            "krakenfiles.com", "vidhide", "filelions", "streamwish", "mp4upload.com", "yourupload.com",
            "streamtape", "dood", "mixdrop", "fileditch", "acefile.co", "ok.ru", "odnoklassniki.ru",
            "rumble.com", "dailymotion.com", "vidara", "d.tube", "turbovid", "lulustream", "earnvid",
            "hxfile", "uqload", "vidoza", "buzzheavier", "bzzhr.co", "short.icu", "abysscdn", ".mp4", ".m3u8"
        )
        downloads.forEachIndexed { gIdx, group ->
            val res = group.resolution?.takeIf { it.isNotBlank() } ?: "HD"
            group.links.orEmpty().forEachIndexed { lIdx, link ->
                val url = link.url?.trim().orEmpty()
                val lower = url.lowercase()
                if (lower.contains("pixeldrain.com/u/")) {
                    val fileId = url.substringAfterLast("/").substringBefore("?")
                    if (fileId.isNotBlank()) {
                        out.add(WinbuServerOption(id = "pd_${gIdx}_$lIdx", label = "Pixeldrain $res", resolution = res, directUrl = "https://pixeldrain.com/api/file/$fileId"))
                    }
                } else if (supportedHosts.any { lower.contains(it) }) {
                    val srvName = link.server?.trim()?.takeIf { it.isNotBlank() } ?: "Mirror"
                    out.add(WinbuServerOption(id = "dl_${gIdx}_$lIdx", label = "$srvName $res", resolution = res, directUrl = url))
                }
            }
        }
    }

    private suspend fun fetchRawEmbedUrl(option: WinbuServerOption): String? {
        if (!option.directUrl.isNullOrBlank()) return option.directUrl
        val post = option.post ?: return null
        val nume = option.nume ?: return null
        val cacheKey = "${post}_${nume}_${option.type}"
        embedUrlCache[cacheKey]?.let { return it }
        val res = runCatching { api.getServerEmbed(post, nume, option.type) }.getOrNull()
        if (res == null || (res.embedUrl.isNullOrBlank() && res.html.isNullOrBlank())) {
            return WinbuDirectScraper.fetchEmbedFallback(post, nume, option.type)
        }
        val direct = res.embedUrl?.trim()?.takeIf { it.startsWith("http", true) || it.startsWith("//") }
        val html = res.html.orEmpty()
        val raw = direct ?: Regex("""<iframe[^>]+(?:src|data-src|data-lazy-src)=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1) ?: Regex("""<source[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1) ?: Regex("""https?://[^\s"'<>\\]+\.(?:mp4|m3u8|mpd)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE).find(html)?.value ?: Regex("""src=["']([^"']+)["']""").find(html)?.groupValues?.getOrNull(1)
        val extracted = raw?.trim()?.let { if (it.startsWith("//")) "https:$it" else it }
        if (!extracted.isNullOrBlank()) {
            embedUrlCache[cacheKey] = extracted
        }
        return extracted
    }

    private suspend fun resolveOptionToStreams(option: WinbuServerOption): List<AnimeStreamServer> {
        if (!option.directUrl.isNullOrBlank()) {
            if (com.jayra.app.data.JayraStreamExtractor.isDirectVideoUrl(option.directUrl)) {
                val headers = if (option.directUrl.contains("pixeldrain.com", ignoreCase = true)) {
                    mapOf("Referer" to "https://pixeldrain.com/")
                } else {
                    emptyMap()
                }
                return listOf(
                    AnimeStreamServer(
                        name = option.label,
                        quality = option.resolution,
                        url = option.directUrl,
                        isDirectStream = true,
                        headers = headers
                    )
                )
            }
            return runCatching {
                com.jayra.app.data.JayraStreamExtractor.extract(
                    rawUrl = option.directUrl,
                    serverName = option.label,
                    quality = option.resolution,
                    referer = "https://winbu.org/"
                )
            }.getOrDefault(emptyList())
        }
        val embed = runCatching { fetchRawEmbedUrl(option) }.getOrNull()
        if (embed.isNullOrBlank()) {
            val post = option.post ?: return emptyList()
            val nume = option.nume ?: return emptyList()
            val rawHtml = runCatching { api.getServerEmbed(post, nume, option.type).html }.getOrNull().orEmpty()
            if (rawHtml.isNotBlank()) {
                return runCatching {
                    com.jayra.app.data.JayraStreamExtractor.extractFromRawHtml(rawHtml, "https://winbu.org/", option.label, option.resolution)
                }.getOrDefault(emptyList())
            }
            return emptyList()
        }
        val res = runCatching {
            com.jayra.app.data.JayraStreamExtractor.extract(
                rawUrl = embed,
                serverName = option.label,
                quality = option.resolution,
                referer = "https://winbu.org/"
            )
        }
        val list = res.getOrDefault(emptyList())
        if (list.isEmpty()) {
            val errMsg = res.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "Stream kosong / mirror 404 atau tidak didukung"
            reportStreamError(
                com.jayra.app.data.StreamErrorRecord(
                    sourceName = option.label,
                    errorCode = if (res.isFailure) "EXTRACT_ERR" else "NO_MEDIA",
                    exceptionText = "$errMsg | URL: $embed"
                )
            )
        }
        return list
    }

    private fun priorityRank(server: String?, resolution: String?): Int {
        val srv = server.orEmpty().lowercase()
        val srvScore = when {
            srv.contains("gdrive") || srv.contains("google") || srv.contains("drive") || srv.contains("blog") -> 0
            srv.contains("pixeldrain") -> 5
            srv.contains("filedon") -> 6
            srv.contains("gofile") -> 3
            srv.contains("p2p") || srv.contains("strp2p") -> 12
            srv.contains("mega") -> 7
            srv.contains("ok") || srv.contains("rumble") -> 10
            srv.contains("vidhide") || srv.contains("filelions") || srv.contains("streamwish") -> 15
            srv.contains("acefile") -> 18
            srv.contains("mp4upload") || srv.contains("dailymotion") -> 25
            srv.contains("kraken") -> 35
            else -> 50
        }
        val resScore = when {
            resolution.orEmpty().contains("720") -> 0
            resolution.orEmpty().contains("480") -> 1
            resolution.orEmpty().contains("1080") -> 2
            else -> 4
        }
        return srvScore + resScore
    }

    private fun defaultIndonesianDay(): String = when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> "senin"
        Calendar.TUESDAY -> "selasa"
        Calendar.WEDNESDAY -> "rabu"
        Calendar.THURSDAY -> "kamis"
        Calendar.FRIDAY -> "jumat"
        Calendar.SATURDAY -> "sabtu"
        else -> "minggu"
    }

    companion object {
        private const val PREFS_NAME = "jayra_winbu_vidio_prefs"
        private const val KEY_HOME_CACHE = "home_cache_json"
        private const val KEY_MY_LIST = "my_list_json"
        private const val KEY_HISTORY = "history_json"
    }
}
