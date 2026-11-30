package com.jayra.app.data

import androidx.compose.runtime.Immutable
import com.squareup.moshi.Json

@Immutable
data class WinbuItem(
    @Json(name = "title") val title: String? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "image") val image: String? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "episode") val episode: String? = null,
    @Json(name = "time") val time: String? = null,
    @Json(name = "views") val views: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "score") val score: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "link") val link: String? = null
) {
    val displayTitle: String
        get() = title?.trim()?.takeIf { it.isNotBlank() } ?: "Tanpa Judul"

    val resolvedId: String
        get() = id?.trim()?.takeIf { it.isNotBlank() }
            ?: slug?.trim()?.takeIf { it.isNotBlank() }
            ?: (link ?: url)?.trimEnd('/')?.substringAfterLast('/')?.trim().orEmpty()

    val resolvedType: String
        get() = type?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "anime"

    val bestImage: String?
        get() {
            val raw = (image ?: poster)?.trim()?.takeIf { it.isNotBlank() } ?: return null
            return when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> "https://winbu.org$raw"
                raw.startsWith("http://") -> raw.replaceFirst("http://", "https://")
                else -> raw
            }
        }

    val cleanRating: String?
        get() = (rating ?: score)?.trim()?.takeIf {
            it.isNotBlank() && it != "-" && it != "0" && it != "N/A"
        }

    val cleanViews: String?
        get() = views?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotBlank() }

    val badgeLabel: String?
        get() = episode?.trim()?.takeIf { it.isNotBlank() }
            ?: resolvedType.takeIf { it != "anime" }?.uppercase()
}

@Immutable
data class WinbuPagination(
    @Json(name = "current_page") val currentPage: Int? = null,
    @Json(name = "total_pages") val totalPages: Int? = null,
    @Json(name = "has_next") val hasNext: Boolean? = null,
    @Json(name = "has_prev") val hasPrev: Boolean? = null
)

data class WinbuHomeData(
    @Json(name = "top10_anime") val top10Anime: List<WinbuItem>? = null,
    @Json(name = "top10_film") val top10Film: List<WinbuItem>? = null,
    @Json(name = "latest_anime") val latestAnime: List<WinbuItem>? = null,
    @Json(name = "latest_film") val latestFilm: List<WinbuItem>? = null,
    @Json(name = "latest_series") val latestSeries: List<WinbuItem>? = null,
    @Json(name = "tv_show") val tvShow: List<WinbuItem>? = null
)

data class WinbuHomeEnvelope(
    @Json(name = "status") val status: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "source") val source: String? = null,
    @Json(name = "data") val data: WinbuHomeData? = null
)

data class WinbuListEnvelope(
    @Json(name = "status") val status: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "source") val source: String? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "genre") val genre: String? = null,
    @Json(name = "query") val query: String? = null,
    @Json(name = "day") val day: String? = null,
    @Json(name = "available_days") val availableDays: List<String>? = null,
    @Json(name = "data") val data: List<WinbuItem>? = null,
    @Json(name = "results") val results: List<WinbuItem>? = null,
    @Json(name = "pagination") val pagination: WinbuPagination? = null
) {
    fun resolveItems(): List<WinbuItem> = data ?: results ?: emptyList()
}

@Immutable
data class WinbuGenreItem(
    @Json(name = "name") val name: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "count") val count: Int? = null,
    @Json(name = "url") val url: String? = null
) {
    val displayName: String get() = name?.trim()?.takeIf { it.isNotBlank() } ?: resolvedSlug
    val resolvedSlug: String
        get() = slug?.trim()?.takeIf { it.isNotBlank() }
            ?: url?.trimEnd('/')?.substringAfterLast('/')?.trim()
            ?: name?.trim()?.lowercase()?.replace(" ", "-").orEmpty()
}

data class WinbuGenresEnvelope(
    @Json(name = "status") val status: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "total") val total: Int? = null,
    @Json(name = "data") val data: List<WinbuGenreItem>? = null
)

@Immutable
data class WinbuDetailInfo(
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "season") val season: String? = null,
    @Json(name = "genres") val genres: List<WinbuGenreItem>? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "episodes_count") val episodesCount: String? = null,
    @Json(name = "duration") val duration: String? = null,
    @Json(name = "studio") val studio: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null
)

@Immutable
data class WinbuEpisodeRef(
    @Json(name = "title") val title: String? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "link") val link: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "active") val active: Boolean? = null
) {
    val resolvedId: String
        get() = id?.trim()?.takeIf { it.isNotBlank() }
            ?: slug?.trim()?.takeIf { it.isNotBlank() }
            ?: (link ?: url)?.trimEnd('/')?.substringAfterLast('/')?.trim().orEmpty()

    val displayTitle: String
        get() = title?.trim()?.takeIf { it.isNotBlank() } ?: "Episode"
}

@Immutable
data class WinbuDownloadLink(
    @Json(name = "server") val server: String? = null,
    @Json(name = "url") val url: String? = null
)

@Immutable
data class WinbuDownloadGroup(
    @Json(name = "resolution") val resolution: String? = null,
    @Json(name = "links") val links: List<WinbuDownloadLink>? = null
)

@Immutable
data class WinbuStreamDataParam(
    @Json(name = "post") val post: String? = null,
    @Json(name = "nume") val nume: String? = null,
    @Json(name = "type") val type: String? = null
)

@Immutable
data class WinbuStreamEntry(
    @Json(name = "resolution") val resolution: String? = null,
    @Json(name = "server") val server: String? = null,
    @Json(name = "data") val data: WinbuStreamDataParam? = null
)

@Immutable
data class WinbuFilmStreamOption(
    @Json(name = "server") val server: String? = null,
    @Json(name = "post") val post: String? = null,
    @Json(name = "nume") val nume: String? = null,
    @Json(name = "type") val type: String? = null
)

data class WinbuDetailData(
    @Json(name = "title") val title: String? = null,
    @Json(name = "image") val image: String? = null,
    @Json(name = "synopsis") val synopsis: String? = null,
    @Json(name = "info") val info: WinbuDetailInfo? = null,
    @Json(name = "episodes") val episodes: List<WinbuEpisodeRef>? = null,
    @Json(name = "recommendations") val recommendations: List<WinbuItem>? = null,
    @Json(name = "downloads") val downloads: List<WinbuDownloadGroup>? = null,
    @Json(name = "stream_options") val streamOptions: Map<String, List<WinbuFilmStreamOption>>? = null
) {
    val displayTitle: String get() = title?.trim()?.takeIf { it.isNotBlank() } ?: "Winbu"
    val displaySynopsis: String
        get() = synopsis?.trim()?.takeIf { it.isNotBlank() } ?: "Sinopsis belum tersedia."

    val bestImage: String?
        get() {
            val raw = image?.trim()?.takeIf { it.isNotBlank() } ?: return null
            return when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> "https://winbu.org$raw"
                raw.startsWith("http://") -> raw.replaceFirst("http://", "https://")
                else -> raw
            }
        }
}

data class WinbuDetailEnvelope(
    @Json(name = "status") val status: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "data") val data: WinbuDetailData? = null
)

data class WinbuEpNavNode(
    @Json(name = "id") val id: String? = null,
    @Json(name = "link") val link: String? = null
) {
    val validId: String?
        get() = id?.trim()?.takeIf { it.isNotBlank() && it != "#" }
}

data class WinbuEpNavigation(
    @Json(name = "prev") val prev: WinbuEpNavNode? = null,
    @Json(name = "next") val next: WinbuEpNavNode? = null
)

data class WinbuEpisodeData(
    @Json(name = "title") val title: String? = null,
    @Json(name = "downloads") val downloads: List<WinbuDownloadGroup>? = null,
    @Json(name = "streams") val streams: List<WinbuStreamEntry>? = null,
    @Json(name = "navigation") val navigation: WinbuEpNavigation? = null,
    @Json(name = "all_episodes") val allEpisodes: List<WinbuEpisodeRef>? = null,
    @Json(name = "embed_note") val embedNote: String? = null
)

data class WinbuEpisodeEnvelope(
    @Json(name = "status") val status: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "data") val data: WinbuEpisodeData? = null
)

data class WinbuServerResponse(
    @Json(name = "status") val status: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "embed_url") val embedUrl: String? = null,
    @Json(name = "html") val html: String? = null
)
