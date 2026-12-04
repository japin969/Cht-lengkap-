package com.jayra.app.data

import androidx.compose.runtime.Immutable
import com.squareup.moshi.Json
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.lang.reflect.Type

data class AnimeApiEnvelope<T>(
    @Json(name = "status") val status: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "source") val source: String? = null,
    @Json(name = "data") val data: T? = null
)

@Immutable
data class AnimeGenreTag(
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "name") val name: String? = null
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: slug.orEmpty()
    val resolvedSlug: String get() = slug?.takeIf { it.isNotBlank() } ?: name.orEmpty().lowercase().replace(" ", "-")
}

@Immutable
data class AnimeCardItem(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "anime_title") val animeTitle: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "anime_slug") val animeSlug: String? = null,
    @Json(name = "alt_title") val altTitle: String? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "image") val image: String? = null,
    @Json(name = "cover") val cover: String? = null,
    @Json(name = "banner") val banner: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "views") val views: Int? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "anime_type") val animeType: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "anime_status") val animeStatus: String? = null,
    @Json(name = "year") val year: Int? = null,
    @Json(name = "studio") val studio: String? = null,
    @Json(name = "synopsis") val synopsis: String? = null,
    @Json(name = "genres") val genres: List<AnimeGenreTag>? = null,
    @Json(name = "episode") val episode: String? = null,
    @Json(name = "latestEpisode") val latestEpisode: String? = null,
    @Json(name = "latest_episode") val latestEpisodeAlt: String? = null,
    @Json(name = "url") val url: String? = null
) {
    val displayTitle: String
        get() = animeTitle?.takeIf { it.isNotBlank() }
            ?: title?.takeIf { it.isNotBlank() }
            ?: "Anime"

    private fun normalizeMediaUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "https://v10.animekompi.sbs$trimmed"
            trimmed.startsWith("http://") -> trimmed.replaceFirst("http://", "https://")
            else -> trimmed
        }
    }

    val bestImage: String?
        get() = normalizeMediaUrl(poster)
            ?: normalizeMediaUrl(image)
            ?: normalizeMediaUrl(cover)
            ?: normalizeMediaUrl(banner)

    val bestBanner: String?
        get() = normalizeMediaUrl(banner) ?: bestImage

    val resolvedSlug: String
        get() = animeSlug?.takeIf { it.isNotBlank() }
            ?: slug?.takeIf { it.isNotBlank() }
            ?: url?.trimEnd('/')?.substringAfterLast('/').orEmpty()

    val resolvedEpisodeSlug: String
        get() = if (!animeSlug.isNullOrBlank() && !slug.isNullOrBlank()) slug else ""

    val resolvedType: String?
        get() = type?.takeIf { it.isNotBlank() } ?: animeType?.takeIf { it.isNotBlank() }

    val resolvedStatus: String?
        get() = status?.takeIf { it.isNotBlank() } ?: animeStatus?.takeIf { it.isNotBlank() }

    val displayBadge: String?
        get() = latestEpisode?.takeIf { it.isNotBlank() }
            ?: latestEpisodeAlt?.takeIf { it.isNotBlank() }
            ?: episode?.takeIf { it.isNotBlank() }?.let { if (it.all { ch -> ch.isDigit() || ch == '.' }) "Ep $it" else it }

    val matchPercent: Int
        get() {
            val score = rating?.toDoubleOrNull() ?: return 94
            return (score * 10.0).toInt().coerceIn(72, 99)
        }
}

data class AnimeHomeData(
    @Json(name = "featured") val featured: List<AnimeCardItem>? = null,
    @Json(name = "latestEpisodes") val latestEpisodes: List<AnimeCardItem>? = null,
    @Json(name = "latest_episodes") val latestEpisodesAlt: List<AnimeCardItem>? = null,
    @Json(name = "latest") val latest: List<AnimeCardItem>? = null,
    @Json(name = "terbaru") val terbaru: List<AnimeCardItem>? = null,
    @Json(name = "popularWeekly") val popularWeekly: List<AnimeCardItem>? = null,
    @Json(name = "popular_weekly") val popularWeeklyAlt: List<AnimeCardItem>? = null,
    @Json(name = "popularMonthly") val popularMonthly: List<AnimeCardItem>? = null,
    @Json(name = "popularAllTime") val popularAllTime: List<AnimeCardItem>? = null,
    @Json(name = "ongoing") val ongoing: List<AnimeCardItem>? = null,
    @Json(name = "completed") val completed: List<AnimeCardItem>? = null,
    @Json(name = "popular") val popular: List<AnimeCardItem>? = null,
    @Json(name = "trendingToday") val trendingToday: List<AnimeCardItem>? = null,
    @Json(name = "trending_today") val trendingTodayAlt: List<AnimeCardItem>? = null,
    @Json(name = "trending") val trending: List<AnimeCardItem>? = null,
    @Json(name = "batch") val batch: List<AnimeCardItem>? = null,
    @Json(name = "movies") val movies: List<AnimeCardItem>? = null,
    @Json(name = "movie") val movie: List<AnimeCardItem>? = null,
    @Json(name = "upcoming") val upcoming: List<AnimeCardItem>? = null
) {
    val resolvedLatest: List<AnimeCardItem>
        get() = latestEpisodes ?: latestEpisodesAlt ?: terbaru ?: latest ?: emptyList()

    val resolvedPopular: List<AnimeCardItem>
        get() = trendingToday ?: trendingTodayAlt ?: popularWeekly ?: popularWeeklyAlt ?: popular ?: trending ?: popularAllTime ?: emptyList()

    val resolvedMovies: List<AnimeCardItem>
        get() = movies ?: movie ?: emptyList()
}

data class AnimeCatalogData(
    @Json(name = "animes") val animes: List<AnimeCardItem>? = null,
    @Json(name = "results") val results: List<AnimeCardItem>? = null,
    @Json(name = "items") val items: List<AnimeCardItem>? = null,
    @Json(name = "list") val list: List<AnimeCardItem>? = null,
    @Json(name = "data") val nestedList: List<AnimeCardItem>? = null,
    @Json(name = "page") val page: Int? = null,
    @Json(name = "totalPages") val totalPages: Int? = null,
    @Json(name = "hasNext") val hasNext: Boolean? = null
) {
    fun resolveItems(): List<AnimeCardItem> =
        animes ?: results ?: items ?: list ?: nestedList ?: emptyList()
}

data class AnimeScheduleDayBucket(
    @Json(name = "day") val day: String? = null,
    @Json(name = "list") val list: List<AnimeCardItem>? = null,
    @Json(name = "items") val items: List<AnimeCardItem>? = null
)

data class AnimeScheduleData(
    @Json(name = "schedule") val schedule: Map<String, List<AnimeCardItem>>? = null,
    @Json(name = "days") val days: Map<String, List<AnimeCardItem>>? = null
)

class AnimeUniversalJsonFactory : JsonAdapter.Factory {
    override fun create(type: Type, annotations: MutableSet<out Annotation>, moshi: Moshi): JsonAdapter<*>? {
        if (annotations.isNotEmpty()) return null
        val rawType = Types.getRawType(type)

        if (rawType == AnimeCatalogData::class.java) {
            val listType = Types.newParameterizedType(List::class.java, AnimeCardItem::class.java)
            val cardListAdapter: JsonAdapter<List<AnimeCardItem>> = moshi.adapter(listType)
            val delegate: JsonAdapter<AnimeCatalogData> = moshi.nextAdapter(this, type, annotations)
            return object : JsonAdapter<AnimeCatalogData>() {
                override fun fromJson(reader: JsonReader): AnimeCatalogData? {
                    return when (reader.peek()) {
                        JsonReader.Token.BEGIN_ARRAY -> {
                            val items = cardListAdapter.fromJson(reader).orEmpty()
                            AnimeCatalogData(
                                items = items,
                                hasNext = items.size >= 12
                            )
                        }
                        JsonReader.Token.NULL -> reader.nextNull()
                        else -> delegate.fromJson(reader)
                    }
                }

                override fun toJson(writer: JsonWriter, value: AnimeCatalogData?) {
                    delegate.toJson(writer, value)
                }
            }
        }

        if (rawType == AnimeScheduleData::class.java) {
            val bucketListType = Types.newParameterizedType(List::class.java, AnimeScheduleDayBucket::class.java)
            val bucketListAdapter: JsonAdapter<List<AnimeScheduleDayBucket>> = moshi.adapter(bucketListType)
            val delegate: JsonAdapter<AnimeScheduleData> = moshi.nextAdapter(this, type, annotations)
            return object : JsonAdapter<AnimeScheduleData>() {
                override fun fromJson(reader: JsonReader): AnimeScheduleData? {
                    return when (reader.peek()) {
                        JsonReader.Token.BEGIN_ARRAY -> {
                            val buckets = bucketListAdapter.fromJson(reader).orEmpty()
                            val mapped = linkedMapOf<String, List<AnimeCardItem>>()
                            for (b in buckets) {
                                val dayName = b.day?.trim().orEmpty()
                                if (dayName.isNotBlank()) {
                                    mapped[dayName] = b.list ?: b.items ?: emptyList()
                                }
                            }
                            AnimeScheduleData(schedule = mapped)
                        }
                        JsonReader.Token.NULL -> reader.nextNull()
                        else -> delegate.fromJson(reader)
                    }
                }

                override fun toJson(writer: JsonWriter, value: AnimeScheduleData?) {
                    delegate.toJson(writer, value)
                }
            }
        }

        return null
    }
}

@Immutable
data class AnimeTaxonomyItem(
    @Json(name = "name") val name: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "value") val value: String? = null,
    @Json(name = "count") val count: Int? = null
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: title.orEmpty()
    val resolvedSlug: String get() = slug?.takeIf { it.isNotBlank() } ?: value.orEmpty()
}

data class AnimeFilterListData(
    @Json(name = "genres") val genres: List<AnimeTaxonomyItem>? = null,
    @Json(name = "seasons") val seasons: List<AnimeTaxonomyItem>? = null,
    @Json(name = "studios") val studios: List<AnimeTaxonomyItem>? = null,
    @Json(name = "status") val status: List<AnimeTaxonomyItem>? = null,
    @Json(name = "types") val types: List<AnimeTaxonomyItem>? = null,
    @Json(name = "orders") val orders: List<AnimeTaxonomyItem>? = null
)

data class AnimeGenreDetailData(
    @Json(name = "name") val name: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "count") val count: Int? = null,
    @Json(name = "animes") val animes: List<AnimeCardItem>? = null,
    @Json(name = "results") val results: List<AnimeCardItem>? = null
)

@Immutable
data class AnimeEpisodeItem(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "episode") val episode: String? = null,
    @Json(name = "number") val number: Int? = null,
    @Json(name = "numberLabel") val numberLabel: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "date") val date: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    @Json(name = "url") val url: String? = null
) {
    val resolvedSlug: String
        get() = slug?.takeIf { it.isNotBlank() }
            ?: url?.trimEnd('/')?.substringAfterLast('/').orEmpty()

    val displayNumber: String
        get() = numberLabel?.takeIf { it.isNotBlank() }
            ?: episode?.takeIf { it.isNotBlank() }
            ?: number?.toString()
            ?: "-"

    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: "Episode $displayNumber"
}

@Immutable
data class AnimeDetailData(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "alter_title") val alterTitle: String? = null,
    @Json(name = "alt_titles") val altTitles: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "image") val image: String? = null,
    @Json(name = "cover") val cover: String? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "banner") val banner: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "views") val views: Int? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "year") val year: Int? = null,
    @Json(name = "studio") val studio: String? = null,
    @Json(name = "duration") val duration: String? = null,
    @Json(name = "season") val season: String? = null,
    @Json(name = "director") val director: String? = null,
    @Json(name = "fansub") val fansub: String? = null,
    @Json(name = "subtitle") val subtitle: String? = null,
    @Json(name = "trailer") val trailer: String? = null,
    @Json(name = "synopsis") val synopsis: String? = null,
    @Json(name = "sinopsis") val sinopsis: String? = null,
    @Json(name = "metadata") val metadata: Map<String, String?>? = null,
    @Json(name = "genres") val genres: List<AnimeGenreTag>? = null,
    @Json(name = "episodes") val episodes: List<AnimeEpisodeItem>? = null,
    @Json(name = "recommendations") val recommendations: List<AnimeCardItem>? = null,
    @Json(name = "related") val related: List<AnimeCardItem>? = null
) {
    val bestBackdrop: String?
        get() = banner?.takeIf { it.isNotBlank() }
            ?: cover?.takeIf { it.isNotBlank() }
            ?: image?.takeIf { it.isNotBlank() }
            ?: poster?.takeIf { it.isNotBlank() }

    val displaySynopsis: String
        get() = synopsis?.takeIf { it.isNotBlank() }
            ?: sinopsis?.takeIf { it.isNotBlank() }
            ?: "Sinopsis belum tersedia."

    val matchPercent: Int
        get() {
            val score = rating?.toDoubleOrNull() ?: return 95
            return (score * 10.0).toInt().coerceIn(70, 99)
        }

    val alternativeTitle: String?
        get() = altTitles?.takeIf { it.isNotBlank() } ?: alterTitle?.takeIf { it.isNotBlank() }

    val released: String?
        get() = year?.toString() ?: season?.takeIf { it.isNotBlank() }

    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: "Tanpa Judul"

    val totalEpisodes: String?
        get() = episodes?.size?.takeIf { it > 0 }?.let { "$it Episode" }
}

@Immutable
data class AnimeTooltipData(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "image") val image: String? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "rating") val rating: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "year") val year: Int? = null,
    @Json(name = "synopsis") val synopsis: String? = null,
    @Json(name = "genres") val genres: List<AnimeGenreTag>? = null
)

@Immutable
data class AnimeMirrorRaw(
    @Json(name = "name") val name: String? = null,
    @Json(name = "server") val server: String? = null,
    @Json(name = "serverName") val serverName: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "embedUrl") val embedUrl: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "embedType") val embedType: String? = null,
    @Json(name = "quality") val quality: String? = null
) {
    val resolvedName: String
        get() = name?.takeIf { it.isNotBlank() }
            ?: serverName?.takeIf { it.isNotBlank() }
            ?: server?.takeIf { it.isNotBlank() }
            ?: "Server"

    val resolvedUrl: String
        get() = url?.takeIf { it.isNotBlank() } ?: embedUrl.orEmpty()

    val resolvedType: String
        get() = type?.takeIf { it.isNotBlank() } ?: embedType.orEmpty()
}

data class AnimeEpisodeStreamData(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "episode") val episode: String? = null,
    @Json(name = "slug") val slug: String? = null,
    @Json(name = "detail_slug") val detailSlug: String? = null,
    @Json(name = "anime_slug") val animeSlug: String? = null,
    @Json(name = "anime_title") val animeTitle: String? = null,
    @Json(name = "prev_episode") val prevEpisode: String? = null,
    @Json(name = "next_episode") val nextEpisode: String? = null,
    @Json(name = "prev") val prev: AnimeEpisodeItem? = null,
    @Json(name = "next") val next: AnimeEpisodeItem? = null,
    @Json(name = "default_iframe") val defaultIframe: String? = null,
    @Json(name = "mirrors") val mirrors: List<AnimeMirrorRaw>? = null
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: animeTitle?.takeIf { it.isNotBlank() }
            ?: "Episode ${episode ?: "-"}"

    val resolvedSlug: String
        get() = slug?.takeIf { it.isNotBlank() }
            ?: detailSlug?.takeIf { it.isNotBlank() }
            ?: animeSlug.orEmpty()
}

data class AnimeMirrorsWrapper(
    @Json(name = "mirrors") val mirrors: List<AnimeMirrorRaw>? = null
)

@Immutable
data class AnimeStreamServer(
    val name: String,
    val quality: String? = null,
    val url: String,
    val isDirectStream: Boolean = true,
    val headers: Map<String, String> = emptyMap()
)

/**
 * Catatan satu kegagalan stream per sumber. Menyimpan detail LENGKAP
 * (nama sumber, kode error, exception asli) tanpa dipotong.
 */
@Immutable
data class StreamErrorRecord(
    val sourceName: String,
    val errorCode: String,
    val exceptionText: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun oneLine(): String = "$sourceName — $errorCode — $exceptionText"
}

@Immutable
data class AnimeDanmakuItem(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "text") val text: String? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "time") val time: Double? = null,
    @Json(name = "color") val color: String? = null,
    @Json(name = "name") val name: String? = null
) {
    val displayText: String get() = text ?: body ?: message ?: ""
    val resolvedText: String get() = displayText
}

@Immutable
data class AnimeCommentItem(
    @Json(name = "id") val id: Int? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "parentId") val parentId: Int? = null,
    @Json(name = "likes") val likes: Int? = null,
    @Json(name = "createdAt") val createdAt: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "isMember") val isMember: Boolean? = null,
    @Json(name = "avatar") val avatar: String? = null,
    @Json(name = "replyToName") val replyToName: String? = null,
    @Json(name = "replyCount") val replyCount: Int? = null
) {
    val resolvedAuthor: String get() = name?.takeIf { it.isNotBlank() } ?: "Penonton"
    val resolvedContent: String get() = body?.takeIf { it.isNotBlank() } ?: ""
}

@Immutable
data class AnimeReactionsData(
    @Json(name = "likes") val likes: Int = 0,
    @Json(name = "dislikes") val dislikes: Int = 0,
    @Json(name = "mine") val mine: String? = null
)

@Immutable
data class AnimeSettingsData(
    @Json(name = "siteName") val siteName: String? = null,
    @Json(name = "tagline") val tagline: String? = null,
    @Json(name = "telegramUrl") val telegramUrl: String? = null,
    @Json(name = "websiteUrl") val websiteUrl: String? = null,
    @Json(name = "notice") val notice: String? = null,
    @Json(name = "promoEnabled") val promoEnabled: Boolean? = null
)
