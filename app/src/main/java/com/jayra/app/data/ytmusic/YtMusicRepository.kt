package com.jayra.app.data.ytmusic

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface MusicUiState {
    data object Loading : MusicUiState
    data class Success(val songs: List<YtMusicSong>) : MusicUiState
    data class HomeSuccess(val sections: List<YtMusicSection>) : MusicUiState
    data object Empty : MusicUiState
    data class Error(val message: String) : MusicUiState
}

class YtMusicRepository(private val context: Context) {

    private val TAG = "YtMusicRepo"
    private val client = YtMusicClient(context)
    private val parser = YtMusicParser()

    private val _uiState = MutableStateFlow<MusicUiState>(MusicUiState.Loading)
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    /** Search songs. Blocking network I/O runs on Dispatchers.IO, never the main thread. */
    suspend fun search(query: String): List<YtMusicSong> = withContext(Dispatchers.IO) {
        val response = client.search(query)
        parseSongsFromSearch(response)
    }

    /** Load home sections. Blocking network I/O runs on Dispatchers.IO. */
    suspend fun loadHome(): List<YtMusicSection> = withContext(Dispatchers.IO) {
        val response = client.browse("VL") // Home browseId
        parseHomeSections(response)
    }

    /** Probe streaming URL for a video. Blocking network I/O runs on Dispatchers.IO. */
    suspend fun probeStreamingUrl(videoId: String): YtMusicPlayerResponse? =
        withContext(Dispatchers.IO) { probeStreamingUrlBlocking(videoId) }

    private suspend fun probeStreamingUrlBlocking(videoId: String): YtMusicPlayerResponse? {
        return client.probePlayer(videoId)?.let { data ->
            val status = data.optJSONObject("playabilityStatus")?.optString("status") ?: "ERROR"
            if (status != "OK") return null
            val sd = data.optJSONObject("streamingData") ?: return null

            val formats = mutableListOf<YtMusicFormat>()
            for (key in listOf("formats", "adaptiveFormats")) {
                val arr = sd.optJSONArray(key) ?: continue
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    formats.add(YtMusicFormat(
                        itag = f.optInt("itag", 0),
                        url = f.optString("url", ""),
                        mimeType = f.optString("mimeType", ""),
                        bitrate = f.optInt("bitrate", 0),
                        quality = f.optString("quality", "")
                    ))
                }
            }
            // Pick best audio format (highest bitrate audio only)
            val audioFormats = formats.filter { it.mimeType.startsWith("audio/") }
            val bestAudio = audioFormats.maxByOrNull { it.bitrate }
            YtMusicPlayerResponse(
                playabilityStatus = status,
                formats = formats,
                adaptiveFormats = formats,
                streamingUrl = bestAudio?.url
            )
        }
    }

    private fun parseSongsFromSearch(response: JSONObject?): List<YtMusicSong> {
        val parsed = parser.parseSearchResponse(response)
        val songs = mutableListOf<YtMusicSong>()
        for ((_, items) in parsed) {
            for (item in items) {
                val videoId = item["videoId"] as? String ?: continue
                val title = item["title"] as? String ?: ""
                val artist = (item["artist"] as? String) ?: ""
                val durationText = item["durationText"] as? String ?: "0:00"
                val durationMs = item["durationMs"] as? Long ?: 0L
                val thumbnail = item["thumbnail"] as? String ?: ""
                val explicit = item["explicit"] as? Boolean ?: false

                val song = YtMusicSong(
                    id = "yt_${videoId.hashCode()}",
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    duration = durationText,
                    durationMs = durationMs,
                    coverUrl = thumbnail,
                    isExplicit = explicit
                )
                songs.add(song)
            }
        }
        return songs
    }

    private fun parseHomeSections(response: JSONObject?): List<YtMusicSection> {
        val sections = mutableListOf<YtMusicSection>()
        val contents = response?.optJSONObject("contents") ?: return sections
        val twoColumn = contents.optJSONObject("twoColumnBrowseResultsRenderer")
        if (twoColumn == null) return sections
        val tabs = twoColumn.optJSONObject("tabs") ?: return sections
        val tabArray = tabs.optJSONArray("tabs") ?: return sections

        for (i in 0 until tabArray.length()) {
            val tab = tabArray.optJSONObject(i) ?: continue
            val tabRenderer = tab.optJSONObject("tabRenderer") ?: continue
            val content = tabRenderer.optJSONObject("content") ?: continue
            val sectionList = content.optJSONObject("sectionListRenderer") ?: continue
            val contentsArray = sectionList.optJSONArray("contents") ?: continue

            for (j in 0 until contentsArray.length()) {
                val sectionItem = contentsArray.optJSONObject(j) ?: continue
                val musicShelf = sectionItem.optJSONObject("musicShelfRenderer") ?: continue

                val titleText = parser.colText(musicShelf.optJSONObject("title")) ?: "Unknown"
                val shelfContents = musicShelf.optJSONArray("contents") ?: continue

                val songs = mutableListOf<YtMusicSong>()
                for (k in 0 until shelfContents.length()) {
                    val row = shelfContents.optJSONObject(k)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                    val parsed = parser.parseRowByType(row)
                    if (parsed != null) {
                        val videoId = parsed["videoId"] as? String ?: continue
                        val title = parsed["title"] as? String ?: ""
                        val artist = (parsed["artist"] as? String) ?: ""
                        val durationText = parsed["durationText"] as? String ?: "0:00"
                        val durationMs = parsed["durationMs"] as? Long ?: 0L
                        val thumbnail = parsed["thumbnail"] as? String ?: ""
                        val explicit = parsed["explicit"] as? Boolean ?: false

                        val song = YtMusicSong(
                            id = "yt_${videoId.hashCode()}",
                            videoId = videoId,
                            title = title,
                            artist = artist,
                            duration = durationText,
                            durationMs = durationMs,
                            coverUrl = thumbnail,
                            isExplicit = explicit
                        )
                        songs.add(song)
                    }
                }

                if (songs.isNotEmpty()) {
                    sections.add(YtMusicSection(
                        id = "section_${sections.size}",
                        title = titleText,
                        songs = songs
                    ))
                }
            }
        }
        return sections
    }
}
