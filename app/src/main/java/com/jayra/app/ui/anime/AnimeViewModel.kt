package com.jayra.app.ui.anime

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.AnimeApi
import com.jayra.app.data.AnimeCardItem
import com.jayra.app.data.AnimeCommentItem
import com.jayra.app.data.AnimeDanmakuItem
import com.jayra.app.data.AnimeDetailData
import com.jayra.app.data.AnimeEpisodeItem
import com.jayra.app.data.AnimeEpisodeStreamData
import com.jayra.app.data.AnimeFilterListData
import com.jayra.app.data.AnimeGenreDetailData
import com.jayra.app.data.AnimeHomeData
import com.jayra.app.data.StreamErrorRecord
import com.jayra.app.data.AnimeMirrorRaw
import com.jayra.app.data.AnimeReactionsData
import com.jayra.app.data.AnimeSettingsData
import com.jayra.app.data.AnimeStreamServer
import com.jayra.app.data.AnimeTaxonomyItem
import com.jayra.app.data.AnimeTooltipData
import com.jayra.app.data.BloggerStreamExtractor
import com.jayra.app.data.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class ContinueWatchingItem(
    val animeSlug: String,
    val animeTitle: String,
    val posterUrl: String,
    val episodeSlug: String,
    val episodeLabel: String,
    val progressFraction: Float = 0.35f
)

data class AnimeNetflixUiState(
    val selectedTab: NetflixTab = NetflixTab.HOME,
    val navStack: List<NetflixRoute> = listOf(NetflixRoute.MainTabs),
    val homeCategoryFilter: String = "Semua",

    // Home & Curated Rows
    val isHomeLoading: Boolean = true,
    val homeError: String? = null,
    val homeData: AnimeHomeData? = null,
    val terbaruList: List<AnimeCardItem> = emptyList(),
    val movieList: List<AnimeCardItem> = emptyList(),
    val batchList: List<AnimeCardItem> = emptyList(),
    val liveActionList: List<AnimeCardItem> = emptyList(),
    val donghuaList: List<AnimeCardItem> = emptyList(),
    val tokusatsuList: List<AnimeCardItem> = emptyList(),
    val upcomingList: List<AnimeCardItem> = emptyList(),
    val scheduleMap: Map<String, List<AnimeCardItem>> = emptyMap(),
    val selectedScheduleDay: String = "",
    val settings: AnimeSettingsData? = null,

    // Explore, Taxonomies & Multi-Filter
    val isExploreLoading: Boolean = false,
    val filterListData: AnimeFilterListData? = null,
    val genres: List<AnimeTaxonomyItem> = emptyList(),
    val seasons: List<AnimeTaxonomyItem> = emptyList(),
    val studios: List<AnimeTaxonomyItem> = emptyList(),
    val statuses: List<AnimeTaxonomyItem> = emptyList(),
    val types: List<AnimeTaxonomyItem> = emptyList(),
    val orders: List<AnimeTaxonomyItem> = emptyList(),
    val allAnimeList: List<AnimeCardItem> = emptyList(),
    val azAnimeList: List<AnimeCardItem> = emptyList(),
    val selectedAzLetter: String = "A",

    // Active Filter Selections
    val selectedGenre: String? = null,
    val selectedSeason: String? = null,
    val selectedStudio: String? = null,
    val selectedStatus: String? = null,
    val selectedType: String? = null,
    val selectedOrder: String? = null,
    val filteredResults: List<AnimeCardItem> = emptyList(),
    val isFiltering: Boolean = false,

    // Search & Instant Suggest
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val searchSuggestions: List<AnimeCardItem> = emptyList(),
    val searchResults: List<AnimeCardItem> = emptyList(),

    // Catalog Drilldown Screen
    val isCatalogLoading: Boolean = false,
    val catalogTitle: String = "",
    val catalogEndpointKey: String = "",
    val catalogSlug: String = "",
    val catalogPage: Int = 1,
    val catalogHasNext: Boolean = false,
    val catalogItems: List<AnimeCardItem> = emptyList(),
    val genreDetail: AnimeGenreDetailData? = null,

    // Tooltip Preview Modal
    val isTooltipLoading: Boolean = false,
    val tooltipData: AnimeTooltipData? = null,

    // Detail Screen
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val detailData: AnimeDetailData? = null,

    // Native Episode Player & Social Layer
    val isPlayerLoading: Boolean = false,
    val playerError: String? = null,
    val episodeStreamData: AnimeEpisodeStreamData? = null,
    val resolvedServers: List<AnimeStreamServer> = emptyList(),
    val activeStreamUrl: String? = null,
    val streamErrors: List<StreamErrorRecord> = emptyList(),
    val danmakuList: List<AnimeDanmakuItem> = emptyList(),
    val commentsList: List<AnimeCommentItem> = emptyList(),
    val reactionsData: AnimeReactionsData = AnimeReactionsData(),
    val localReactionChoice: String? = null,
    val danmakuEnabled: Boolean = true,

    // Personal Library (Persisted)
    val myList: List<AnimeCardItem> = emptyList(),
    val continueWatching: List<ContinueWatchingItem> = emptyList()
) {
    val currentRoute: NetflixRoute
        get() = navStack.lastOrNull() ?: NetflixRoute.MainTabs
}

class AnimeViewModel(application: Application) : AndroidViewModel(application) {

    private val api = AnimeApi.create()
    private val prefs = application.getSharedPreferences("jayra_netflix_anime_prefs", Context.MODE_PRIVATE)

    private data class PrefetchedEpisodeStream(
        val epData: AnimeEpisodeStreamData?,
        val directStreams: List<AnimeStreamServer>,
        val danmaku: List<AnimeDanmakuItem>,
        val comments: List<AnimeCommentItem>,
        val reactions: AnimeReactionsData,
        val triedMirrorsLabel: String
    )

    private val prefetchLock = Any()
    private val episodePrefetchCache = object : LinkedHashMap<String, PrefetchedEpisodeStream>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PrefetchedEpisodeStream>?): Boolean {
            return size > 4
        }
    }
    private var nextEpisodePrefetchJob: Job? = null
    private val detailCache = object : LinkedHashMap<String, AnimeDetailData>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AnimeDetailData>?) = size > 24
    }
    private val homeAdapter = NetworkClient.moshi.adapter(AnimeHomeData::class.java)

    private val _uiState = MutableStateFlow(AnimeNetflixUiState())
    val uiState: StateFlow<AnimeNetflixUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var exploreLoaded = false

    init {
        restorePersonalData()
        restoreCachedHome()
        loadHomeDashboard()
    }

    // ==================== NAVIGATION ENGINE ====================

    fun selectTab(tab: NetflixTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                navStack = listOf(NetflixRoute.MainTabs)
            )
        }
        if (tab == NetflixTab.EXPLORE && !exploreLoaded) {
            loadExploreTaxonomies()
        } else if (tab == NetflixTab.NEW_HOT && _uiState.value.upcomingList.isEmpty() && _uiState.value.scheduleMap.isEmpty()) {
            loadNewAndHotLazy()
        }
    }

    fun navigateTo(route: NetflixRoute) {
        _uiState.update { state ->
            state.copy(navStack = state.navStack + route)
        }
    }

    fun popBack(): Boolean {
        val current = _uiState.value.navStack
        if (current.size > 1) {
            _uiState.update { it.copy(navStack = current.dropLast(1)) }
            return true
        }
        return false
    }

    fun setHomeCategoryFilter(category: String) {
        _uiState.update { it.copy(homeCategoryFilter = category) }
        viewModelScope.launch(Dispatchers.IO) {
            when (category) {
                "Batch" -> if (_uiState.value.batchList.isEmpty()) {
                    val list = runCatching { api.getBatch(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
                    if (list.isNotEmpty()) _uiState.update { it.copy(batchList = list) }
                }
                "Donghua" -> if (_uiState.value.donghuaList.isEmpty()) {
                    val list = runCatching { api.getDonghua(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
                    if (list.isNotEmpty()) _uiState.update { it.copy(donghuaList = list) }
                }
                "Live Action" -> if (_uiState.value.liveActionList.isEmpty()) {
                    val list = runCatching { api.getLiveAction(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
                    if (list.isNotEmpty()) _uiState.update { it.copy(liveActionList = list) }
                }
                "Tokusatsu" -> if (_uiState.value.tokusatsuList.isEmpty()) {
                    val list = runCatching { api.getTokusatsu(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
                    if (list.isNotEmpty()) _uiState.update { it.copy(tokusatsuList = list) }
                }
            }
        }
    }

    private fun loadNewAndHotLazy() {
        viewModelScope.launch(Dispatchers.IO) {
            val upc = runCatching { api.getUpcoming(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
            val sch = runCatching {
                val data = api.getSchedule().body()?.data
                data?.schedule ?: data?.days ?: emptyMap()
            }.getOrDefault(emptyMap())
            val firstDay = sch.keys.firstOrNull().orEmpty()
            _uiState.update {
                it.copy(
                    upcomingList = upc.ifEmpty { it.upcomingList },
                    scheduleMap = sch.ifEmpty { it.scheduleMap },
                    selectedScheduleDay = it.selectedScheduleDay.ifBlank { firstDay }
                )
            }
        }
    }

    // ==================== HOME & CURATED ENDPOINTS ====================

    fun loadHomeDashboard() {
        viewModelScope.launch {
            val hasCachedHome = _uiState.value.homeData != null
            _uiState.update {
                it.copy(
                    isHomeLoading = !hasCachedHome,
                    homeError = null
                )
            }

            var primaryFailureReason: String? = null

            val homeDef = async(Dispatchers.IO) {
                runCatching {
                    val res = api.getHome()
                    if (!res.isSuccessful) {
                        primaryFailureReason = "HTTP ${res.code()}"
                    }
                    res.body()?.data
                }.onFailure { err ->
                    primaryFailureReason = err.javaClass.simpleName + ": " + (err.message ?: "network error")
                }.getOrNull()
            }
            val terbaruDef = async(Dispatchers.IO) {
                runCatching { api.getTerbaru(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
            }
            val movieDef = async(Dispatchers.IO) {
                runCatching { api.getMovie(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
            }

            val home = homeDef.await()
            val terbaru = terbaruDef.await()
            val movie = movieDef.await()

            if (home != null && (home.featured?.isNotEmpty() == true || home.resolvedLatest.isNotEmpty())) {
                saveCachedHome(home)
            }

            val effectiveHome = home ?: _uiState.value.homeData
            val hasData = (effectiveHome?.featured?.isNotEmpty() == true) ||
                (effectiveHome?.resolvedLatest?.isNotEmpty() == true) ||
                terbaru.isNotEmpty() ||
                movie.isNotEmpty()

            _uiState.update {
                it.copy(
                    isHomeLoading = false,
                    homeError = if (!hasData) {
                        "Gagal memuat katalog Netflix Anime (${primaryFailureReason ?: "periksa koneksi"})."
                    } else null,
                    homeData = effectiveHome,
                    terbaruList = if (terbaru.isNotEmpty()) terbaru else it.terbaruList,
                    movieList = if (movie.isNotEmpty()) movie else it.movieList
                )
            }

            // Secondary categories & New&Hot are loaded lazily on demand

            // Explore taxonomies are loaded lazily when user opens Explore tab
        }
    }

    fun selectScheduleDay(day: String) {
        _uiState.update { it.copy(selectedScheduleDay = day) }
    }

    // ==================== EXPLORE, TAXONOMY & FILTER ENDPOINTS ====================

    fun loadExploreTaxonomies() {
        exploreLoaded = true
        viewModelScope.launch {
            _uiState.update { it.copy(isExploreLoading = true) }

            val filterListDef = async(Dispatchers.IO) { runCatching { api.getFilterList().body()?.data }.getOrNull() }
            val listDef = async(Dispatchers.IO) { runCatching { api.getList(1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList()) }
            val azDef = async(Dispatchers.IO) { runCatching { api.getAz("A", 1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList()) }

            val fList = filterListDef.await()
            val genres = fList?.genres.orEmpty().ifEmpty { withContext(Dispatchers.IO) { runCatching { api.getGenres().body()?.data.orEmpty() }.getOrDefault(emptyList()) } }
            val seasons = fList?.seasons.orEmpty()
            val studios = fList?.studios.orEmpty()
            val statuses = fList?.status.orEmpty()
            val types = fList?.types.orEmpty()
            val orders = fList?.orders.orEmpty()

            _uiState.update {
                it.copy(
                    isExploreLoading = false,
                    filterListData = fList,
                    genres = genres,
                    seasons = seasons,
                    studios = studios,
                    statuses = statuses,
                    types = types,
                    orders = orders,
                    allAnimeList = listDef.await(),
                    azAnimeList = azDef.await()
                )
            }
        }
    }

    fun selectAzLetter(letter: String) {
        _uiState.update { it.copy(selectedAzLetter = letter, isExploreLoading = true) }
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching { api.getAz(letter, 1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
            }
            _uiState.update { it.copy(azAnimeList = items, isExploreLoading = false) }
        }
    }

    fun updateFilterAndFetch(
        genre: String? = _uiState.value.selectedGenre,
        season: String? = _uiState.value.selectedSeason,
        studio: String? = _uiState.value.selectedStudio,
        status: String? = _uiState.value.selectedStatus,
        type: String? = _uiState.value.selectedType,
        order: String? = _uiState.value.selectedOrder
    ) {
        _uiState.update {
            it.copy(
                selectedGenre = genre,
                selectedSeason = season,
                selectedStudio = studio,
                selectedStatus = status,
                selectedType = type,
                selectedOrder = order,
                isFiltering = true
            )
        }
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                runCatching {
                    api.filter(
                        genre = genre?.takeIf { it.isNotBlank() },
                        season = season?.takeIf { it.isNotBlank() },
                        studio = studio?.takeIf { it.isNotBlank() },
                        status = status?.takeIf { it.isNotBlank() },
                        type = type?.takeIf { it.isNotBlank() },
                        order = order?.takeIf { it.isNotBlank() },
                        page = 1
                    ).body()?.data?.resolveItems().orEmpty()
                }.getOrDefault(emptyList())
            }
            _uiState.update { it.copy(filteredResults = results, isFiltering = false) }
        }
    }

    fun clearFilters() {
        _uiState.update {
            it.copy(
                selectedGenre = null,
                selectedSeason = null,
                selectedStudio = null,
                selectedStatus = null,
                selectedType = null,
                selectedOrder = null,
                filteredResults = emptyList()
            )
        }
    }

    // ==================== SEARCH & SUGGEST ENDPOINTS ====================

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchSuggestions = emptyList(), searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300L)
            _uiState.update { it.copy(isSearching = true) }
            val suggestDef = async(Dispatchers.IO) {
                runCatching { api.searchSuggest(query).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
            }
            val searchDef = async(Dispatchers.IO) {
                runCatching { api.search(query, 1).body()?.data?.resolveItems().orEmpty() }.getOrDefault(emptyList())
            }
            val suggestions = suggestDef.await()
            val results = searchDef.await()
            _uiState.update {
                it.copy(
                    isSearching = false,
                    searchSuggestions = suggestions,
                    searchResults = results.ifEmpty { suggestions }
                )
            }
        }
    }

    // ==================== CATALOG DRILLDOWN (ALL SLUG & LIST ENDPOINTS) ====================

    fun openCatalog(title: String, endpointKey: String, slug: String = "") {
        navigateTo(NetflixRoute.Catalog(title = title, endpointKey = endpointKey, slug = slug))
        loadCatalogPage(title = title, endpointKey = endpointKey, slug = slug, page = 1)
    }

    fun loadCatalogPage(title: String, endpointKey: String, slug: String, page: Int) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCatalogLoading = true,
                    catalogTitle = title,
                    catalogEndpointKey = endpointKey,
                    catalogSlug = slug,
                    catalogPage = page,
                    genreDetail = if (page == 1) null else it.genreDetail
                )
            }
            val genreDetailDef = if (endpointKey == "genre" && slug.isNotBlank() && page == 1) {
                async(Dispatchers.IO) { runCatching { api.getGenreDetail(slug).body()?.data }.getOrNull() }
            } else null

            val catalogData = withContext(Dispatchers.IO) {
                runCatching {
                    when (endpointKey) {
                        "terbaru" -> api.getTerbaru(page).body()?.data
                        "batch" -> api.getBatch(page).body()?.data
                        "movie" -> api.getMovie(page).body()?.data
                        "live-action" -> api.getLiveAction(page).body()?.data
                        "donghua" -> api.getDonghua(page).body()?.data
                        "tokusatsu" -> api.getTokusatsu(page).body()?.data
                        "upcoming" -> api.getUpcoming(page).body()?.data
                        "list" -> api.getList(page).body()?.data
                        "az" -> api.getAz(slug.takeIf { it.isNotBlank() }, page).body()?.data
                        "genre" -> api.getByGenre(slug, page).body()?.data
                        "season" -> api.getBySeason(slug, page).body()?.data
                        "studio" -> api.getByStudio(slug, page).body()?.data
                        "status" -> api.getByStatus(slug, page).body()?.data
                        "type" -> api.getByType(slug, page).body()?.data
                        "order" -> api.getByOrder(slug, page).body()?.data
                        else -> api.getTerbaru(page).body()?.data
                    }
                }.getOrNull()
            }
            val gDetail = genreDetailDef?.await()
            val newItems = catalogData?.resolveItems().orEmpty()
                .ifEmpty { gDetail?.animes ?: gDetail?.results ?: emptyList() }

            _uiState.update { state ->
                val merged = if (page == 1) newItems else (state.catalogItems + newItems).distinctBy { it.resolvedSlug }
                state.copy(
                    isCatalogLoading = false,
                    catalogItems = merged,
                    catalogHasNext = catalogData?.hasNext ?: (newItems.size >= 10),
                    genreDetail = gDetail ?: state.genreDetail
                )
            }
        }
    }

    // ==================== TOOLTIP & DETAIL ENDPOINTS ====================

    fun openTooltip(slug: String) {
        if (slug.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTooltipLoading = true, tooltipData = null) }
            val tip = withContext(Dispatchers.IO) {
                runCatching { api.getTooltip(slug).body()?.data }.getOrNull()
            }
            _uiState.update { it.copy(isTooltipLoading = false, tooltipData = tip) }
        }
    }

    fun dismissTooltip() {
        _uiState.update { it.copy(tooltipData = null, isTooltipLoading = false) }
    }

    fun openDetail(slug: String) {
        if (slug.isBlank()) return
        dismissTooltip()
        navigateTo(NetflixRoute.Detail(slug))
        loadDetail(slug)
    }

    fun loadDetail(slug: String) {
        val cached = synchronized(prefetchLock) { detailCache[slug] }
        if (cached != null) {
            _uiState.update { it.copy(isDetailLoading = false, detailData = cached, detailError = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isDetailLoading = true, detailError = null, detailData = null) }
            var errCode = 0
            val detail = withContext(Dispatchers.IO) {
                runCatching {
                    val res = api.getDetail(slug)
                    errCode = res.code()
                    res.body()?.data
                }.getOrNull()
            }
            if (detail != null) {
                synchronized(prefetchLock) { detailCache[slug] = detail }
            }
            _uiState.update {
                it.copy(
                    isDetailLoading = false,
                    detailData = detail,
                    detailError = if (detail == null) {
                        if (errCode == 429) "Server sedang sibuk (rate limit 49/menit). Tunggu beberapa detik lalu coba lagi."
                        else "Gagal memuat detail serial anime."
                    } else null
                )
            }
        }
    }

    // ==================== NATIVE PLAYER & EPISODE SOCIAL ENDPOINTS ====================

    fun playFirstEpisodeOfAnime(animeSlug: String, animeTitle: String = "") {
        if (animeSlug.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isPlayerLoading = true, playerError = null) }
            val cached = synchronized(prefetchLock) { detailCache[animeSlug] }
            val detail = cached ?: withContext(Dispatchers.IO) {
                runCatching { api.getDetail(animeSlug).body()?.data }.getOrNull()
            }?.also { d -> synchronized(prefetchLock) { detailCache[animeSlug] = d } }
            val firstEp = detail?.episodes?.lastOrNull() ?: detail?.episodes?.firstOrNull()
            if (firstEp != null && firstEp.resolvedSlug.isNotBlank()) {
                _uiState.update { it.copy(detailData = detail ?: it.detailData) }
                playEpisode(
                    episode = firstEp,
                    animeSlug = animeSlug,
                    animeTitle = detail?.displayTitle ?: animeTitle
                )
            } else {
                _uiState.update { it.copy(isPlayerLoading = false) }
                openDetail(animeSlug)
            }
        }
    }

    fun playEpisode(episode: AnimeEpisodeItem, animeSlug: String = "", animeTitle: String = "") {
        val epSlug = episode.resolvedSlug
        if (epSlug.isBlank()) return
        navigateTo(NetflixRoute.Player(episodeSlug = epSlug, animeSlug = animeSlug, animeTitle = animeTitle))
        loadEpisodePlayer(epSlug, animeSlug, animeTitle)
    }

    private var loadEpisodeJob: Job? = null

    fun loadEpisodePlayer(episodeSlug: String, fallbackAnimeSlug: String = "", fallbackAnimeTitle: String = "") {
        nextEpisodePrefetchJob?.cancel()
        loadEpisodeJob?.cancel()
        loadEpisodeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPlayerLoading = true,
                    playerError = null,
                    resolvedServers = emptyList(),
                    activeStreamUrl = null,
                    streamErrors = emptyList(),
                    danmakuList = emptyList(),
                    commentsList = emptyList(),
                    localReactionChoice = null
                )
            }

            val cached = synchronized(prefetchLock) { episodePrefetchCache[episodeSlug] }
            if (cached != null) {
                applyEpisodeMetadata(episodeSlug, cached.epData, fallbackAnimeSlug, fallbackAnimeTitle)
                _uiState.update {
                    it.copy(
                        isPlayerLoading = false,
                        episodeStreamData = cached.epData,
                        resolvedServers = cached.directStreams,
                        activeStreamUrl = cached.directStreams.firstOrNull()?.url,
                        playerError = null,
                        danmakuList = cached.danmaku,
                        commentsList = cached.comments,
                        reactionsData = cached.reactions
                    )
                }
                prefetchNextEpisodeInBackground(episodeSlug, cached.epData)
                return@launch
            }

            launchSocialMetadataFetch(episodeSlug)

            val epData = withContext(Dispatchers.IO) { runCatching { api.getEpisode(episodeSlug).body()?.data }.getOrNull() }
            val extraMirrors = if (epData?.mirrors.isNullOrEmpty()) {
                withContext(Dispatchers.IO) { runCatching { api.getEpisodeMirrors(episodeSlug).body()?.data?.mirrors.orEmpty() }.getOrDefault(emptyList()) }
            } else emptyList()

            applyEpisodeMetadata(episodeSlug, epData, fallbackAnimeSlug, fallbackAnimeTitle)
            _uiState.update { it.copy(episodeStreamData = epData) }
            prefetchNextEpisodeInBackground(episodeSlug, epData)

            val allRawMirrors = collectEpisodeMirrors(epData, extraMirrors)
            if (allRawMirrors.isEmpty()) {
                val crossStreams = com.jayra.app.data.CrossSourceStreamResolver.resolveFromOtherSources(
                    rawTitle = fallbackAnimeTitle.ifBlank { epData?.animeTitle ?: episodeSlug },
                    episodeHint = epData?.title ?: episodeSlug,
                    excludeProvider = "animekompi"
                )
                if (crossStreams.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            isPlayerLoading = false,
                            resolvedServers = crossStreams,
                            activeStreamUrl = crossStreams.firstOrNull()?.url,
                            playerError = null
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        isPlayerLoading = false,
                        playerError = "Stream video native langsung (MP4/HLS) belum tersedia untuk episode ini (mirror: tidak ada)."
                    )
                }
                return@launch
            }

            resolveMirrorsProgressively(allRawMirrors)
        }
    }

    private fun launchSocialMetadataFetch(episodeSlug: String) {
        viewModelScope.launch {
            delay(400L)
            if (!_uiState.value.danmakuEnabled) return@launch
            val danmaku = withContext(Dispatchers.IO) {
                runCatching { api.getEpisodeDanmaku(episodeSlug).body()?.data.orEmpty() }.getOrDefault(emptyList())
            }
            if (_uiState.value.episodeStreamData != null || _uiState.value.isPlayerLoading) {
                _uiState.update { it.copy(danmakuList = danmaku) }
            }
        }
        viewModelScope.launch {
            val apiComments = withContext(Dispatchers.IO) {
                runCatching { api.getEpisodeComments(episodeSlug).body()?.data.orEmpty() }.getOrDefault(emptyList())
            }
            val fsComments = fetchFirestoreComments(episodeSlug)
            _uiState.update { it.copy(commentsList = fsComments + apiComments) }
        }
        viewModelScope.launch {
            val reactions = withContext(Dispatchers.IO) {
                runCatching { api.getEpisodeReactions(episodeSlug).body()?.data ?: AnimeReactionsData() }.getOrDefault(AnimeReactionsData())
            }
            _uiState.update { it.copy(reactionsData = reactions) }
        }
    }

    private fun applyEpisodeMetadata(
        episodeSlug: String,
        epData: AnimeEpisodeStreamData?,
        fallbackAnimeSlug: String,
        fallbackAnimeTitle: String
    ) {
        val resolvedAnimeSlug = epData?.detailSlug ?: epData?.animeSlug ?: fallbackAnimeSlug
        val resolvedAnimeTitle = epData?.animeTitle ?: fallbackAnimeTitle
        val poster = _uiState.value.detailData?.bestBackdrop.orEmpty()
        if (resolvedAnimeSlug.isNotBlank()) {
            recordContinueWatching(
                ContinueWatchingItem(
                    animeSlug = resolvedAnimeSlug,
                    animeTitle = resolvedAnimeTitle.ifBlank { epData?.title.orEmpty() },
                    posterUrl = poster,
                    episodeSlug = episodeSlug,
                    episodeLabel = epData?.title ?: "Episode ${epData?.episode.orEmpty()}"
                )
            )
        }
    }

    private fun collectEpisodeMirrors(
        epData: AnimeEpisodeStreamData?,
        extraMirrors: List<AnimeMirrorRaw>
    ): List<AnimeMirrorRaw> = buildList {
        epData?.mirrors?.let { addAll(it) }
        addAll(extraMirrors)
        epData?.defaultIframe?.takeIf { it.isNotBlank() }?.let { iframe ->
            if (none { it.resolvedUrl == iframe }) {
                add(AnimeMirrorRaw(name = "Server Utama", url = iframe, type = "embed"))
            }
        }
    }

    private suspend fun resolveMirrorsProgressively(allRawMirrors: List<AnimeMirrorRaw>) {
        val accumulated = LinkedHashMap<String, AnimeStreamServer>()
        var hasPlayable = false

        coroutineScope {
            val prioritized = allRawMirrors.sortedBy { m ->
                val n = (m.resolvedName + " " + m.resolvedUrl).lowercase()
                when {
                    n.contains("blogger") || n.contains("gdrive") -> 0
                    n.contains("pixeldrain") -> 1
                    n.contains("ok.ru") || n.contains("ok ") || n.contains("rumble") -> 2
                    n.contains("vidhide") || n.contains("filelions") || n.contains("streamwish") -> 3
                    n.contains("mp4upload") || n.contains("dailymotion") -> 4
                    else -> 5
                }
            }
            val sem = Semaphore(4)
            val channel = Channel<List<AnimeStreamServer>>(Channel.UNLIMITED)
            val jobs = prioritized.map { mirror ->
                launch(Dispatchers.IO) {
                    val found = sem.withPermit {
                        runCatching {
                            withTimeoutOrNull(14_000L) {
                                com.jayra.app.data.JayraStreamExtractor.resolveMirrorToDirectStreams(mirror, "https://v11.animekompi.sbs/")
                            }.orEmpty()
                        }.getOrDefault(emptyList())
                    }
                    channel.send(found)
                }
            }
            launch {
                jobs.joinAll()
                channel.close()
            }
            for (batch in channel) {
                if (batch.isEmpty()) continue
                var changed = false
                for (srv in batch) {
                    if (srv.url.isNotBlank() && !accumulated.containsKey(srv.url)) {
                        accumulated[srv.url] = srv
                        changed = true
                    }
                }
                if (changed) {
                    val sorted = sortStreamsByPriority(accumulated.values.toList())
                    val firstUrl = sorted.firstOrNull()?.url
                    _uiState.update { cur ->
                        val keepActive = cur.activeStreamUrl?.takeIf { active -> sorted.any { it.url == active } }
                        cur.copy(
                            isPlayerLoading = false,
                            resolvedServers = sorted,
                            activeStreamUrl = keepActive ?: firstUrl,
                            playerError = null
                        )
                    }
                    hasPlayable = true
                }
            }
        }

        if (!hasPlayable) {
            val st = _uiState.value
            val crossStreams = com.jayra.app.data.CrossSourceStreamResolver.resolveFromOtherSources(
                rawTitle = st.detailData?.displayTitle ?: st.episodeStreamData?.animeTitle ?: st.episodeStreamData?.title.orEmpty(),
                episodeHint = st.episodeStreamData?.title,
                excludeProvider = "animekompi"
            )
            if (crossStreams.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        isPlayerLoading = false,
                        resolvedServers = crossStreams,
                        activeStreamUrl = crossStreams.firstOrNull()?.url,
                        playerError = null
                    )
                }
                return
            }
            val triedLabel = allRawMirrors.joinToString(", ") { it.resolvedName }.ifBlank { "tidak ada" }
            _uiState.update {
                it.copy(
                    isPlayerLoading = false,
                    resolvedServers = emptyList(),
                    activeStreamUrl = null,
                    playerError = "Stream video native langsung (MP4/HLS) belum tersedia untuk episode ini (mirror: $triedLabel)."
                )
            }
        }
    }

    private suspend fun fetchResolvedEpisodeStream(episodeSlug: String): PrefetchedEpisodeStream = coroutineScope {
        val epData = withContext(Dispatchers.IO) { runCatching { api.getEpisode(episodeSlug).body()?.data }.getOrNull() }
        val extraMirrors = if (epData?.mirrors.isNullOrEmpty()) {
            withContext(Dispatchers.IO) { runCatching { api.getEpisodeMirrors(episodeSlug).body()?.data?.mirrors.orEmpty() }.getOrDefault(emptyList()) }
        } else emptyList()
        val allRawMirrors = collectEpisodeMirrors(epData, extraMirrors).take(4)
        val directStreams = resolveDirectStreamsSorted(allRawMirrors)
        PrefetchedEpisodeStream(
            epData = epData,
            directStreams = directStreams,
            danmaku = emptyList(),
            comments = emptyList(),
            reactions = AnimeReactionsData(),
            triedMirrorsLabel = allRawMirrors.joinToString(", ") { m -> m.resolvedName }.ifBlank { "tidak ada" }
        )
    }

    private suspend fun resolveDirectStreamsSorted(rawMirrors: List<AnimeMirrorRaw>): List<AnimeStreamServer> =
        withContext(Dispatchers.IO) {
            val streams = rawMirrors
                .map { mirror ->
                    async {
                        withTimeoutOrNull(7_000L) {
                            com.jayra.app.data.JayraStreamExtractor.resolveMirrorToDirectStreams(mirror, "https://v11.animekompi.sbs/")
                        }.orEmpty()
                    }
                }
                .awaitAll()
                .flatten()
                .distinctBy { it.url }
            sortStreamsByPriority(streams)
        }

    private fun sortStreamsByPriority(streams: List<AnimeStreamServer>): List<AnimeStreamServer> =
        streams.sortedByDescending { srv ->
            when {
                srv.url.contains(".m3u8", ignoreCase = true) -> 12
                srv.url.contains("pixeldrain.com", ignoreCase = true) -> 11
                srv.url.contains("vkuser.net", ignoreCase = true) -> 10
                srv.name.contains("OK", ignoreCase = true) -> 9
                srv.quality?.contains("1080") == true -> 8
                srv.quality?.contains("720") == true -> 7
                else -> 5
            }
        }

    private fun resolveNextEpisodeSlug(epData: AnimeEpisodeStreamData?, currentSlug: String): String? {
        val fromNext = epData?.next?.resolvedSlug?.takeIf { it.isNotBlank() }
        val fromStr = epData?.nextEpisode?.trim()?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        val fromDetail = _uiState.value.detailData?.episodes.orEmpty().let { eps ->
            val idx = eps.indexOfFirst { it.resolvedSlug == currentSlug }
            if (idx > 0) eps[idx - 1].resolvedSlug.takeIf { it.isNotBlank() } else null
        }
        return (fromNext ?: fromStr ?: fromDetail)?.takeIf { it != currentSlug }
    }

    private fun prefetchNextEpisodeInBackground(currentSlug: String, epData: AnimeEpisodeStreamData?) {
        val nextSlug = resolveNextEpisodeSlug(epData, currentSlug) ?: return
        val alreadyCached = synchronized(prefetchLock) { episodePrefetchCache.containsKey(nextSlug) }
        if (alreadyCached) return
        nextEpisodePrefetchJob?.cancel()
        nextEpisodePrefetchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(4_500L)
            val prefetched = runCatching { fetchResolvedEpisodeStream(nextSlug) }.getOrNull() ?: return@launch
            if (prefetched.directStreams.isNotEmpty()) {
                synchronized(prefetchLock) {
                    episodePrefetchCache[nextSlug] = prefetched
                }
            }
        }
    }

    fun selectStreamServer(url: String) {
        _uiState.update { it.copy(activeStreamUrl = url) }
    }

    /** Dipanggil player setiap kali satu sumber gagal. Menyimpan detail lengkap per sumber. */
    fun reportStreamError(record: StreamErrorRecord) {
        _uiState.update { cur ->
            val exists = cur.streamErrors.any { it.sourceName == record.sourceName && it.exceptionText == record.exceptionText }
            if (exists) cur else cur.copy(streamErrors = cur.streamErrors + record)
        }
    }

    fun toggleDanmaku() {
        _uiState.update { it.copy(danmakuEnabled = !it.danmakuEnabled) }
    }


    private suspend fun fetchFirestoreComments(episodeSlug: String): List<AnimeCommentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val ctx = getApplication<Application>()
            val dbId = ctx.getString(com.jayra.app.R.string.firestore_database_id)
            val snap = com.google.android.gms.tasks.Tasks.await(
                com.google.firebase.firestore.FirebaseFirestore.getInstance(dbId)
                    .collection("episode_comments")
                    .document(episodeSlug)
                    .collection("items")
                    .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(40)
                    .get()
            )
            snap.documents.mapNotNull { doc ->
                val body = doc.getString("body")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                AnimeCommentItem(
                    id = doc.id.hashCode(),
                    body = body,
                    name = doc.getString("name")?.takeIf { it.isNotBlank() } ?: "Penonton",
                    createdAt = doc.getString("createdAt"),
                    isMember = true
                )
            }
        }.getOrDefault(emptyList())
    }

    fun postEpisodeComment(episodeSlug: String, rawText: String) {
        val text = rawText.trim().take(1000)
        if (episodeSlug.isBlank() || text.isBlank()) return
        viewModelScope.launch {
            val (uid, username) = withContext(Dispatchers.IO) {
                runCatching {
                    val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    val uId = user?.uid.orEmpty()
                    var name = user?.displayName?.trim().orEmpty()
                    if (name.isBlank() && uId.isNotBlank()) {
                        val dbId = getApplication<Application>().getString(com.jayra.app.R.string.firestore_database_id)
                        val doc = com.google.android.gms.tasks.Tasks.await(
                            com.google.firebase.firestore.FirebaseFirestore.getInstance(dbId)
                                .collection("users").document(uId).get()
                        )
                        name = (doc.getString("displayName") ?: doc.getString("username") ?: doc.getString("name")).orEmpty().trim()
                    }
                    uId to name.ifBlank { "Penonton" }
                }.getOrDefault("" to "Penonton")
            }
            val nowLabel = java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale("id", "ID")).format(java.util.Date())
            val optimistic = AnimeCommentItem(
                id = System.currentTimeMillis().toInt(),
                body = text,
                name = username,
                createdAt = nowLabel,
                isMember = true
            )
            _uiState.update { it.copy(commentsList = listOf(optimistic) + it.commentsList) }
            if (uid.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val dbId = getApplication<Application>().getString(com.jayra.app.R.string.firestore_database_id)
                        val payload = hashMapOf(
                            "userId" to uid,
                            "name" to username,
                            "body" to text,
                            "createdAt" to nowLabel,
                            "timestamp" to System.currentTimeMillis()
                        )
                        com.google.android.gms.tasks.Tasks.await(
                            com.google.firebase.firestore.FirebaseFirestore.getInstance(dbId)
                                .collection("episode_comments")
                                .document(episodeSlug)
                                .collection("items")
                                .add(payload)
                        )
                    }
                }
            }
        }
    }

    fun reactToEpisode(type: String) {
        _uiState.update { state ->
            val prev = state.localReactionChoice
            val current = state.reactionsData
            val nextChoice = if (prev == type) null else type
            var likes = current.likes
            var dislikes = current.dislikes
            if (prev == "like") likes = (likes - 1).coerceAtLeast(0)
            if (prev == "dislike") dislikes = (dislikes - 1).coerceAtLeast(0)
            if (nextChoice == "like") likes += 1
            if (nextChoice == "dislike") dislikes += 1
            state.copy(
                localReactionChoice = nextChoice,
                reactionsData = current.copy(likes = likes, dislikes = dislikes, mine = nextChoice)
            )
        }
    }

    // ==================== MY LIST & CONTINUE WATCHING PERSISTENCE ====================

    fun isInMyList(slug: String): Boolean {
        return _uiState.value.myList.any { it.resolvedSlug == slug }
    }

    fun toggleMyList(item: AnimeCardItem) {
        val slug = item.resolvedSlug
        if (slug.isBlank()) return
        val current = _uiState.value.myList.toMutableList()
        val idx = current.indexOfFirst { it.resolvedSlug == slug }
        if (idx >= 0) {
            current.removeAt(idx)
        } else {
            current.add(0, item)
        }
        _uiState.update { it.copy(myList = current) }
        saveMyList(current)
    }

    private fun recordContinueWatching(entry: ContinueWatchingItem) {
        val current = _uiState.value.continueWatching.toMutableList()
        current.removeAll { it.animeSlug == entry.animeSlug }
        current.add(0, entry)
        val trimmed = current.take(15)
        _uiState.update { it.copy(continueWatching = trimmed) }
        saveContinueWatching(trimmed)
    }

    private fun restoreCachedHome() {
        runCatching {
            val raw = prefs.getString("home_cache_json", null) ?: return
            val cached = homeAdapter.fromJson(raw) ?: return
            if (cached.featured?.isNotEmpty() == true || cached.resolvedLatest.isNotEmpty()) {
                _uiState.update { it.copy(homeData = cached, isHomeLoading = false) }
            }
        }
    }

    private fun saveCachedHome(home: AnimeHomeData) {
        runCatching {
            val json = homeAdapter.toJson(home)
            if (json.isNotBlank()) {
                prefs.edit().putString("home_cache_json", json).apply()
            }
        }
    }

    private fun restorePersonalData() {
        runCatching {
            val rawList = prefs.getString("my_list_json", null)
            if (!rawList.isNullOrBlank()) {
                val arr = JSONArray(rawList)
                val restored = mutableListOf<AnimeCardItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    restored.add(
                        AnimeCardItem(
                            title = o.optString("title"),
                            slug = o.optString("slug"),
                            poster = o.optString("poster"),
                            rating = o.optString("rating").takeIf { it.isNotBlank() },
                            type = o.optString("type").takeIf { it.isNotBlank() },
                            episode = o.optString("episode").takeIf { it.isNotBlank() }
                        )
                    )
                }
                _uiState.update { it.copy(myList = restored) }
            }
        }
        runCatching {
            val rawCw = prefs.getString("cw_list_json", null)
            if (!rawCw.isNullOrBlank()) {
                val arr = JSONArray(rawCw)
                val restored = mutableListOf<ContinueWatchingItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    restored.add(
                        ContinueWatchingItem(
                            animeSlug = o.optString("animeSlug"),
                            animeTitle = o.optString("animeTitle"),
                            posterUrl = o.optString("posterUrl"),
                            episodeSlug = o.optString("episodeSlug"),
                            episodeLabel = o.optString("episodeLabel")
                        )
                    )
                }
                _uiState.update { it.copy(continueWatching = restored) }
            }
        }
    }

    private fun saveMyList(list: List<AnimeCardItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("title", item.displayTitle)
                    put("slug", item.resolvedSlug)
                    put("poster", item.bestImage.orEmpty())
                    put("rating", item.rating.orEmpty())
                    put("type", item.type.orEmpty())
                    put("episode", item.displayBadge.orEmpty())
                }
            )
        }
        prefs.edit().putString("my_list_json", arr.toString()).apply()
    }

    private fun saveContinueWatching(list: List<ContinueWatchingItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("animeSlug", item.animeSlug)
                    put("animeTitle", item.animeTitle)
                    put("posterUrl", item.posterUrl)
                    put("episodeSlug", item.episodeSlug)
                    put("episodeLabel", item.episodeLabel)
                }
            )
        }
        prefs.edit().putString("cw_list_json", arr.toString()).apply()
    }
}
