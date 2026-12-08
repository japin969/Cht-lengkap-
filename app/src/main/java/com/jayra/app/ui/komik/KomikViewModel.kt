package com.jayra.app.ui.komik

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.KomikApi
import com.jayra.app.data.KomikChapterPage
import com.jayra.app.data.KomikDetail
import com.jayra.app.data.KomikGenre
import com.jayra.app.data.KomikItem
import com.jayra.app.data.KomikJsonParser
import com.jayra.app.data.KomikSystemReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response

@Immutable
data class KomikUiState(
    val isLoading: Boolean = false,
    val isFeedLoading: Boolean = false,
    val isDetailLoading: Boolean = false,
    val isReaderLoading: Boolean = false,
    val isSearching: Boolean = false,
    val isStatsLoading: Boolean = false,
    val searchQuery: String = "",
    val activeFeedMode: String = "terbaru",
    val activePage: Int = 1,
    val selectedType: String = "semua",
    val selectedGenre: KomikGenre? = null,
    val homepagePopular: List<KomikItem> = emptyList(),
    val homepageLatest: List<KomikItem> = emptyList(),
    val homepageRanking: List<KomikItem> = emptyList(),
    val trending: List<KomikItem> = emptyList(),
    val populer: List<KomikItem> = emptyList(),
    val terbaru: List<KomikItem> = emptyList(),
    val recommendations: List<KomikItem> = emptyList(),
    val feedItems: List<KomikItem> = emptyList(),
    val searchResults: List<KomikItem> = emptyList(),
    val genres: List<KomikGenre> = emptyList(),
    val favorites: List<KomikItem> = emptyList(),
    val remoteFavoriteSamples: List<KomikItem> = emptyList(),
    val detail: KomikDetail? = null,
    val chapterPage: KomikChapterPage? = null,
    val activeChapterSlug: String = "",
    val systemReport: KomikSystemReport? = null,
    val error: String? = null,
    val detailError: String? = null,
    val readerError: String? = null,
    val statsError: String? = null
)

@OptIn(FlowPreview::class)
class KomikViewModel(application: Application) : AndroidViewModel(application) {
    private val api = KomikApi.create()
    private val prefs = application.getSharedPreferences("jayra_webtoon_prefs", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(KomikUiState())
    val uiState: StateFlow<KomikUiState> = _uiState.asStateFlow()
    private val _searchFlow = MutableStateFlow("")

    init {
        restoreLocalFavorites()
        loadHome()
        viewModelScope.launch {
            _searchFlow.debounce(400L).distinctUntilChanged().collect { q ->
                if (q.isNotBlank()) performSearch(q)
                else _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            }
        }
    }

    private suspend fun callRaw(endpointName: String, block: suspend () -> Response<ResponseBody>): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                val res = block()
                val raw = res.body()?.string() ?: res.errorBody()?.string().orEmpty()
                if (res.isSuccessful && raw.isNotBlank()) {
                    Result.success(raw)
                } else {
                    Result.failure(IllegalStateException("[$endpointName] HTTP ${res.code()}: ${raw.take(280).ifBlank { res.message() }}"))
                }
            } catch (e: Exception) {
                Result.failure(IllegalStateException("[$endpointName] ${e.javaClass.simpleName}: ${e.message}"))
            }
        }
    }

    fun loadHome() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val errs = mutableListOf<String>()
            coroutineScope {
                val dHome = async { callRaw("GET /comic/homepage") { api.getHomepage() } }
                val dTerbaru = async { callRaw("GET /comic/terbaru") { api.getTerbaru() } }
                val dPopuler = async { callRaw("GET /comic/populer") { api.getPopuler() } }
                val dTrending = async { callRaw("GET /comic/trending") { api.getTrending() } }
                val dRec = async { callRaw("GET /comic/recommendations") { api.getRecommendations() } }
                val dGenres = async { callRaw("GET /comic/genres") { api.getGenres() } }
                val dFav = async { callRaw("GET /comic/favorites") { api.getFavorites() } }

                val rHome = dHome.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rTerbaru = dTerbaru.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rPopuler = dPopuler.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rTrending = dTrending.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rRec = dRec.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rGenres = dGenres.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rFav = dFav.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()

                val (hPop, hLat, hRank) = rHome?.let { KomikJsonParser.parseHomepageBundles(it) }
                    ?: Triple(emptyList(), emptyList(), emptyList())
                val terbaruList = rTerbaru?.let { KomikJsonParser.parseItemList(it) }.orEmpty()
                val populerList = rPopuler?.let { KomikJsonParser.parseItemList(it) }.orEmpty()
                val trendingList = rTrending?.let { KomikJsonParser.parseItemList(it) }.orEmpty()
                val recList = rRec?.let { KomikJsonParser.parseItemList(it) }.orEmpty()
                val genresList = rGenres?.let { KomikJsonParser.parseGenres(it) }.orEmpty()
                val favList = rFav?.let { KomikJsonParser.parseItemList(it) }.orEmpty()

                val hasAny = terbaruList.isNotEmpty() || populerList.isNotEmpty() || trendingList.isNotEmpty() || hPop.isNotEmpty()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        homepagePopular = hPop.ifEmpty { populerList },
                        homepageLatest = hLat.ifEmpty { terbaruList },
                        homepageRanking = hRank.ifEmpty { trendingList },
                        terbaru = terbaruList,
                        populer = populerList,
                        trending = trendingList,
                        recommendations = recList,
                        feedItems = terbaruList.ifEmpty { populerList },
                        genres = genresList,
                        remoteFavoriteSamples = favList,
                        error = if (!hasAny && errs.isNotEmpty()) errs.joinToString("\n") else null
                    )
                }
            }
        }
    }

    fun selectFeedMode(mode: String, page: Int = 1) {
        viewModelScope.launch {
            _uiState.update { it.copy(activeFeedMode = mode, activePage = page, isFeedLoading = true, error = null) }
            val epLabel = when (mode) {
                "pustaka" -> "GET /comic/pustaka/$page"
                "berwarna" -> "GET /comic/berwarna/$page"
                "unlimited" -> "GET /comic/unlimited"
                "realtime" -> "GET /comic/realtime"
                "scroll" -> "GET /comic/scroll"
                "infinite" -> "GET /comic/infinite"
                "browse" -> "GET /comic/browse"
                else -> "GET /comic/terbaru"
            }
            val res = callRaw(epLabel) {
                when (mode) {
                    "pustaka" -> api.getPustaka(page)
                    "berwarna" -> api.getBerwarna(page)
                    "unlimited" -> api.getUnlimited(page)
                    "realtime" -> api.getRealtime()
                    "scroll" -> api.getScroll(page)
                    "infinite" -> api.getInfinite(page)
                    "browse" -> api.browse(mapOf("page" to page.toString()))
                    else -> api.getTerbaru()
                }
            }
            res.onSuccess { raw ->
                val list = KomikJsonParser.parseItemList(raw)
                val merged = if (page == 1) list else (_uiState.value.feedItems + list).distinctBy { it.resolvedSlug }
                _uiState.update {
                    it.copy(
                        isFeedLoading = false,
                        feedItems = merged,
                        error = if (merged.isEmpty()) "[$epLabel] Data kosong:\n${raw.take(220)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isFeedLoading = false, error = err.message) }
            }
        }
    }

    fun selectType(type: String) {
        _uiState.update { it.copy(selectedType = type, selectedGenre = null) }
        if (type == "semua") {
            selectFeedMode(_uiState.value.activeFeedMode, 1)
            return
        }
        if (type == "berwarna") {
            selectFeedMode("berwarna", 1)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isFeedLoading = true, error = null) }
            val res = callRaw("GET /comic/type/$type") { api.getByType(type, 1) }
            res.onSuccess { raw ->
                val list = KomikJsonParser.parseItemList(raw)
                _uiState.update {
                    it.copy(
                        isFeedLoading = false,
                        feedItems = list,
                        error = if (list.isEmpty()) "[GET /comic/type/$type] Hasil kosong:\n${raw.take(220)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isFeedLoading = false, error = err.message) }
            }
        }
    }

    fun selectGenre(genre: KomikGenre?) {
        _uiState.update { it.copy(selectedGenre = genre) }
        if (genre == null) {
            selectFeedMode(_uiState.value.activeFeedMode, 1)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isFeedLoading = true, error = null) }
            val res = callRaw("GET /comic/genre/${genre.value}") { api.getByGenre(genre.value, 1) }
            res.onSuccess { raw ->
                val list = KomikJsonParser.parseItemList(raw)
                _uiState.update {
                    it.copy(
                        isFeedLoading = false,
                        feedItems = list,
                        error = if (list.isEmpty()) "[GET /comic/genre/${genre.value}] Kosong:\n${raw.take(220)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isFeedLoading = false, error = err.message) }
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        _searchFlow.value = query.trim()
    }

    fun runAdvancedSearch(query: String, type: String?, genre: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, error = null) }
            val params = buildMap {
                if (query.isNotBlank()) put("q", query.trim())
                if (!type.isNullOrBlank() && type != "semua") put("type", type)
                if (!genre.isNullOrBlank()) put("genre", genre)
            }
            val res = callRaw("GET /comic/advanced-search") { api.advancedSearch(params) }
            res.onSuccess { raw ->
                val list = KomikJsonParser.parseItemList(raw)
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = list,
                        error = if (list.isEmpty()) "[GET /comic/advanced-search] Tidak ditemukan hasil:\n${raw.take(220)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSearching = false, error = err.message) }
            }
        }
    }

    private suspend fun performSearch(query: String) {
        _uiState.update { it.copy(isSearching = true, error = null) }
        val res = callRaw("GET /comic/search?q=$query") { api.search(query) }
        res.onSuccess { raw ->
            val list = KomikJsonParser.parseItemList(raw)
            _uiState.update {
                it.copy(
                    isSearching = false,
                    searchResults = list,
                    error = if (list.isEmpty()) "[GET /comic/search?q=$query] Tidak ditemukan" else null
                )
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isSearching = false, error = err.message) }
        }
    }

    fun openRandomComic(onFound: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val res = callRaw("GET /comic/random") { api.getRandom() }
            _uiState.update { it.copy(isLoading = false) }
            res.onSuccess { raw ->
                val first = KomikJsonParser.parseItemList(raw).firstOrNull()
                    ?: KomikJsonParser.parseDetail(raw, "")?.let { KomikItem(title = it.title, slug = it.slug, cover = it.cover) }
                val slug = first?.resolvedSlug.orEmpty()
                if (slug.isNotBlank()) onFound(slug)
                else _uiState.update { it.copy(error = "[GET /comic/random] Slug kosong:\n${raw.take(240)}") }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message) }
            }
        }
    }

    fun loadDetail(slug: String) {
        val clean = KomikJsonParser.extractSlug(slug)
        if (clean.isBlank()) {
            _uiState.update { it.copy(detailError = "Slug komik tidak valid: '$slug'") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isDetailLoading = true, detailError = null, detail = null) }
            val res = callRaw("GET /comic/comic/$clean") { api.getComicDetail(clean) }
            res.onSuccess { raw ->
                val parsed = KomikJsonParser.parseDetail(raw, clean)
                if (parsed != null) {
                    _uiState.update { it.copy(isDetailLoading = false, detail = parsed, detailError = null) }
                } else {
                    _uiState.update { it.copy(isDetailLoading = false, detailError = "[GET /comic/comic/$clean] Format JSON tidak dikenali:\n${raw.take(300)}") }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isDetailLoading = false, detailError = err.message) }
            }
        }
    }

    fun loadChapter(chapterSlug: String) {
        val clean = KomikJsonParser.extractSlug(chapterSlug)
        if (clean.isBlank()) {
            _uiState.update { it.copy(readerError = "Slug chapter tidak valid: '$chapterSlug'") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isReaderLoading = true, readerError = null, activeChapterSlug = clean, chapterPage = null) }
            coroutineScope {
                val dCh = async { callRaw("GET /comic/chapter/$clean") { api.getChapter(clean) } }
                val dNav = async { callRaw("GET /comic/chapter/$clean/navigation") { api.getChapterNavigation(clean) } }
                val chRes = dCh.await()
                val navRaw = dNav.await().getOrNull()
                chRes.onSuccess { raw ->
                    val parsed = KomikJsonParser.parseChapter(raw, navRaw)
                    if (parsed != null && parsed.images.isNotEmpty()) {
                        _uiState.update { it.copy(isReaderLoading = false, chapterPage = parsed, readerError = null) }
                    } else {
                        _uiState.update {
                            it.copy(
                                isReaderLoading = false,
                                readerError = "[GET /comic/chapter/$clean] Gambar chapter kosong (${parsed?.images?.size ?: 0} img):\n${raw.take(300)}"
                            )
                        }
                    }
                }.onFailure { err ->
                    _uiState.update { it.copy(isReaderLoading = false, readerError = err.message) }
                }
            }
        }
    }

    fun loadSystemDiagnostics() {
        viewModelScope.launch {
            _uiState.update { it.copy(isStatsLoading = true, statsError = null) }
            val errs = mutableListOf<String>()
            coroutineScope {
                val dHealth = async { callRaw("GET /comic/health") { api.getHealth() } }
                val dStats = async { callRaw("GET /comic/stats") { api.getStats() } }
                val dFull = async { callRaw("GET /comic/fullstats") { api.getFullStats() } }
                val dAnalytics = async { callRaw("GET /comic/analytics") { api.getAnalytics() } }
                val dComp = async { callRaw("GET /comic/comparison") { api.getComparison() } }
                val dDocs = async { callRaw("GET /comic/docs") { api.getDocs() } }

                val h = dHealth.await().onFailure { errs.add(it.message.orEmpty()) }.getOrDefault("")
                val st = dStats.await().onFailure { errs.add(it.message.orEmpty()) }.getOrDefault("")
                val fs = dFull.await().onFailure { errs.add(it.message.orEmpty()) }.getOrDefault("")
                val an = dAnalytics.await().onFailure { errs.add(it.message.orEmpty()) }.getOrDefault("")
                val cp = dComp.await().onFailure { errs.add(it.message.orEmpty()) }.getOrDefault("")
                val dc = dDocs.await().onFailure { errs.add(it.message.orEmpty()) }.getOrDefault("")

                _uiState.update {
                    it.copy(
                        isStatsLoading = false,
                        systemReport = KomikSystemReport(
                            health = h.take(450),
                            stats = st.take(450),
                            fullStats = fs.take(450),
                            analytics = an.take(450),
                            comparison = cp.take(450),
                            docs = dc.take(450)
                        ),
                        statsError = if (errs.isNotEmpty()) errs.joinToString("\n") else null
                    )
                }
            }
        }
    }

    fun isFavorite(slug: String): Boolean = _uiState.value.favorites.any { it.resolvedSlug == slug }

    fun toggleFavorite(item: KomikItem) {
        val cur = _uiState.value.favorites.toMutableList()
        val idx = cur.indexOfFirst { it.resolvedSlug == item.resolvedSlug }
        if (idx >= 0) cur.removeAt(idx) else cur.add(0, item)
        _uiState.update { it.copy(favorites = cur) }
        saveLocalFavorites(cur)
    }

    private fun saveLocalFavorites(list: List<KomikItem>) {
        runCatching {
            val arr = JSONArray()
            list.forEach {
                arr.put(JSONObject().apply {
                    put("title", it.title)
                    put("slug", it.resolvedSlug)
                    put("cover", it.resolvedCover)
                    put("type", it.type)
                    put("chapter", it.latestChapter)
                })
            }
            prefs.edit().putString("favorites", arr.toString()).apply()
        }
    }

    private fun restoreLocalFavorites() {
        runCatching {
            val raw = prefs.getString("favorites", null) ?: return
            val arr = JSONArray(raw)
            val list = (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { KomikJsonParser.parseSingleItem(it) }
            }
            _uiState.update { it.copy(favorites = list) }
        }
    }
}
