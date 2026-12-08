package com.jayra.app.ui.donghub

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayra.app.data.AnimeStreamServer
import com.jayra.app.data.DonghubApiClient
import com.jayra.app.data.DonghubDetail
import com.jayra.app.data.DonghubEpisodeData
import com.jayra.app.data.DonghubItem
import com.jayra.app.data.DonghubJsonParser
import com.jayra.app.data.DonghubStreamRaw
import com.jayra.app.data.JayraStreamExtractor
import com.jayra.app.data.StreamErrorRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ResponseBody
import retrofit2.Response

@Immutable
data class DonghubUiState(
    val isLoading: Boolean = true,
    val isCatalogLoading: Boolean = false,
    val isScheduleLoading: Boolean = false,
    val isDetailLoading: Boolean = false,
    val isPlayerLoading: Boolean = false,
    val activeCatalogMode: String = "latest",
    val activeGenreSlug: String = "",
    val searchQuery: String = "",
    val slider: List<DonghubItem> = emptyList(),
    val popular: List<DonghubItem> = emptyList(),
    val latest: List<DonghubItem> = emptyList(),
    val catalogItems: List<DonghubItem> = emptyList(),
    val scheduleMap: Map<String, List<DonghubItem>> = emptyMap(),
    val detail: DonghubDetail? = null,
    val watchedSlugs: Set<String> = emptySet(),
    val activeEpisodeSlug: String = "",
    val episodeData: DonghubEpisodeData? = null,
    val rawStreams: List<DonghubStreamRaw> = emptyList(),
    val resolvedStreams: List<AnimeStreamServer> = emptyList(),
    val activeStreamIndex: Int = 0,
    val streamErrors: List<StreamErrorRecord> = emptyList(),
    val homeError: String? = null,
    val catalogError: String? = null,
    val detailError: String? = null,
    val playerError: String? = null
) {
    val activeStream: AnimeStreamServer? get() = resolvedStreams.getOrNull(activeStreamIndex)
}

@OptIn(FlowPreview::class)
class DonghubViewModel(application: Application) : AndroidViewModel(application) {
    private val api = DonghubApiClient.service
    private val prefs = application.getSharedPreferences("jayra_donghub_prefs", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(DonghubUiState())
    val uiState: StateFlow<DonghubUiState> = _uiState.asStateFlow()
    private val _searchFlow = MutableStateFlow("")
    private var resolveJob: Job? = null

    init {
        val watched = prefs.getStringSet("watched_slugs", emptySet()).orEmpty()
        _uiState.update { it.copy(watchedSlugs = watched) }
        loadHome()
        viewModelScope.launch {
            _searchFlow.debounce(400L).distinctUntilChanged().collect { q ->
                if (q.isNotBlank()) searchDonghub(q)
                else selectCatalogMode(_uiState.value.activeCatalogMode)
            }
        }
    }

    private suspend fun callRaw(ep: String, block: suspend () -> Response<ResponseBody>): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                val res = block()
                val raw = res.body()?.string() ?: res.errorBody()?.string().orEmpty()
                if (res.isSuccessful && raw.isNotBlank()) Result.success(raw)
                else Result.failure(IllegalStateException("[$ep] HTTP ${res.code()}: ${raw.take(260).ifBlank { res.message() }}"))
            } catch (e: Exception) {
                Result.failure(IllegalStateException("[$ep] ${e.javaClass.simpleName}: ${e.message}"))
            }
        }
    }

    fun loadHome() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, homeError = null) }
            val errs = mutableListOf<String>()
            coroutineScope {
                val dHome = async { callRaw("GET /anime/donghub/home") { api.getHome() } }
                val dLatest = async { callRaw("GET /anime/donghub/latest") { api.getLatest() } }
                val dPopular = async { callRaw("GET /anime/donghub/popular") { api.getPopular() } }

                val rHome = dHome.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rLatest = dLatest.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()
                val rPop = dPopular.await().onFailure { errs.add(it.message.orEmpty()) }.getOrNull()

                val (slider, hPop, hLat) = rHome?.let { DonghubJsonParser.parseHome(it) }
                    ?: Triple(emptyList(), emptyList(), emptyList())
                val latestList = rLatest?.let { DonghubJsonParser.parseList(it) }.orEmpty().ifEmpty { hLat }
                val popList = rPop?.let { DonghubJsonParser.parseList(it) }.orEmpty().ifEmpty { hPop }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        slider = slider,
                        popular = popList,
                        latest = latestList,
                        catalogItems = latestList,
                        homeError = if (slider.isEmpty() && latestList.isEmpty() && popList.isEmpty() && errs.isNotEmpty()) {
                            errs.joinToString("\n")
                        } else null
                    )
                }
            }
        }
    }

    fun selectCatalogMode(mode: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(activeCatalogMode = mode, activeGenreSlug = "", isCatalogLoading = true, catalogError = null) }
            val ep = when (mode) {
                "popular" -> "GET /anime/donghub/popular"
                "movie" -> "GET /anime/donghub/movie"
                "list" -> "GET /anime/donghub/list"
                else -> "GET /anime/donghub/latest"
            }
            val res = callRaw(ep) {
                when (mode) {
                    "popular" -> api.getPopular()
                    "movie" -> api.getMovie()
                    "list" -> api.getList()
                    else -> api.getLatest()
                }
            }
            res.onSuccess { raw ->
                val items = DonghubJsonParser.parseList(raw)
                _uiState.update {
                    it.copy(
                        isCatalogLoading = false,
                        catalogItems = items,
                        catalogError = if (items.isEmpty()) "[$ep] Hasil kosong:\n${raw.take(240)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isCatalogLoading = false, catalogError = err.message) }
            }
        }
    }

    fun loadByGenre(genreSlug: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(activeGenreSlug = genreSlug, isCatalogLoading = true, catalogError = null) }
            val res = callRaw("GET /anime/donghub/genre/$genreSlug") { api.getByGenre(genreSlug) }
            res.onSuccess { raw ->
                val items = DonghubJsonParser.parseList(raw)
                _uiState.update {
                    it.copy(
                        isCatalogLoading = false,
                        catalogItems = items,
                        catalogError = if (items.isEmpty()) "[GET /anime/donghub/genre/$genreSlug] Kosong:\n${raw.take(240)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isCatalogLoading = false, catalogError = err.message) }
            }
        }
    }

    fun onSearchQueryChange(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
        _searchFlow.value = q.trim()
    }

    private suspend fun searchDonghub(q: String) {
        _uiState.update { it.copy(isCatalogLoading = true, catalogError = null) }
        val res = callRaw("GET /anime/donghub/search/$q") { api.search(q) }
        res.onSuccess { raw ->
            val items = DonghubJsonParser.parseList(raw)
            _uiState.update {
                it.copy(
                    isCatalogLoading = false,
                    catalogItems = items,
                    catalogError = if (items.isEmpty()) "[GET /anime/donghub/search/$q] Tidak ada hasil" else null
                )
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isCatalogLoading = false, catalogError = err.message) }
        }
    }

    fun ensureScheduleLoaded() {
        if (_uiState.value.scheduleMap.isNotEmpty() || _uiState.value.isScheduleLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScheduleLoading = true, catalogError = null) }
            val res = callRaw("GET /anime/donghub/schedule") { api.getSchedule() }
            res.onSuccess { raw ->
                val map = DonghubJsonParser.parseSchedule(raw)
                _uiState.update {
                    it.copy(
                        isScheduleLoading = false,
                        scheduleMap = map,
                        catalogError = if (map.isEmpty()) "[GET /anime/donghub/schedule] Kosong:\n${raw.take(240)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isScheduleLoading = false, catalogError = err.message) }
            }
        }
    }

    fun loadDetail(slug: String) {
        val clean = slug.trim().trimEnd('/').substringAfterLast('/')
        viewModelScope.launch {
            _uiState.update { it.copy(isDetailLoading = true, detail = null, detailError = null) }
            val res = callRaw("GET /anime/donghub/detail/$clean") { api.getDetail(clean) }
            res.onSuccess { raw ->
                val det = DonghubJsonParser.parseDetail(raw, clean)
                _uiState.update {
                    it.copy(
                        isDetailLoading = false,
                        detail = det,
                        detailError = if (det == null) "[GET /anime/donghub/detail/$clean] Format JSON gagal:\n${raw.take(280)}" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isDetailLoading = false, detailError = err.message) }
            }
        }
    }

    fun markWatched(slug: String) {
        val clean = slug.trim().trimEnd('/').substringAfterLast('/')
        if (clean.isBlank()) return
        val next = _uiState.value.watchedSlugs + clean
        _uiState.update { it.copy(watchedSlugs = next) }
        prefs.edit().putStringSet("watched_slugs", next).apply()
    }

    fun loadEpisode(episodeSlug: String) {
        val clean = episodeSlug.trim().trimEnd('/').substringAfterLast('/')
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPlayerLoading = true,
                    activeEpisodeSlug = clean,
                    episodeData = null,
                    rawStreams = emptyList(),
                    resolvedStreams = emptyList(),
                    activeStreamIndex = 0,
                    streamErrors = emptyList(),
                    playerError = null
                )
            }
            val res = callRaw("GET /anime/donghub/episode/$clean") { api.getEpisode(clean) }
            res.onFailure { err ->
                _uiState.update { it.copy(isPlayerLoading = false, playerError = err.message) }
                return@launch
            }
            val raw = res.getOrNull().orEmpty()
            val ep = DonghubJsonParser.parseEpisode(raw)
            if (ep == null || ep.streams.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isPlayerLoading = false,
                        episodeData = ep,
                        playerError = "[GET /anime/donghub/episode/$clean] Stream kosong:\n${raw.take(280)}"
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(episodeData = ep, rawStreams = ep.streams) }
            val errors = mutableListOf<StreamErrorRecord>()
            val resolved = withContext(Dispatchers.IO) {
                coroutineScope {
                    ep.streams.map { srv ->
                        async {
                            val r = runCatching {
                                withTimeoutOrNull(14_000L) {
                                    JayraStreamExtractor.extract(srv.url, srv.server, "HD", "https://donghive.vip/")
                                }.orEmpty()
                            }
                            Triple(srv, r)
                        }
                    }.map { it.await() }
                }
            }
            val allStreams = resolved.flatMap { (srv, r) ->
                val list = r.getOrDefault(emptyList())
                if (list.isEmpty()) {
                    val msg = r.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "Stream kosong / tidak didukung"
                    errors.add(StreamErrorRecord(srv.server, "NO_MEDIA", "$msg | URL: ${srv.url}"))
                }
                list
            }.distinctBy { it.url }

            _uiState.update {
                it.copy(
                    isPlayerLoading = false,
                    resolvedStreams = allStreams,
                    activeStreamIndex = 0,
                    streamErrors = errors,
                    playerError = if (allStreams.isEmpty()) "[GET /anime/donghub/episode/$clean] Semua server (${ep.streams.size}) gagal diekstrak" else null
                )
            }
        }
    }

    fun selectStreamIndex(index: Int) {
        if (index in _uiState.value.resolvedStreams.indices) {
            _uiState.update { it.copy(activeStreamIndex = index) }
        }
    }

    fun reportStreamError(rec: StreamErrorRecord) {
        _uiState.update { cur ->
            if (cur.streamErrors.any { it.sourceName == rec.sourceName && it.exceptionText == rec.exceptionText }) cur
            else cur.copy(streamErrors = cur.streamErrors + rec)
        }
    }

    fun autoFallbackNext(): Boolean {
        val st = _uiState.value
        val next = st.activeStreamIndex + 1
        if (next in st.resolvedStreams.indices) {
            _uiState.update { it.copy(activeStreamIndex = next) }
            return true
        }
        return false
    }
}
