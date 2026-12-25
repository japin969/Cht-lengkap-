package com.jayra.app.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class SavedImportedPlaylist(
    val id: String,
    val title: String,
    val coverUrl: String,
    val sourceUrl: String,
    val tracks: List<SpotifyTrackItem>,
    val updatedAt: Long = System.currentTimeMillis()
)

object ImportedPlaylistStore {
    private const val PREFS_NAME = "jayra_imported_playlists"
    private const val KEY_LIST = "saved_playlists_json"

    private fun stableId(sourceUrl: String, title: String): String {
        val raw = sourceUrl.trim().ifBlank { title.trim() }
        val md = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return md.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun trackToJson(t: SpotifyTrackItem): JSONObject = JSONObject().apply {
        put("title", t.title)
        put("artist", t.artist)
        put("duration", t.duration)
        put("coverUrl", t.coverUrl)
        put("album", t.album)
        put("spotifyUrl", t.spotifyUrl)
    }

    private fun jsonToTrack(o: JSONObject): SpotifyTrackItem = SpotifyTrackItem(
        title = o.optString("title"),
        artist = o.optString("artist"),
        duration = o.optString("duration"),
        coverUrl = o.optString("coverUrl"),
        album = o.optString("album"),
        spotifyUrl = o.optString("spotifyUrl")
    )

    private fun playlistToJson(p: SavedImportedPlaylist): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("title", p.title)
        put("coverUrl", p.coverUrl)
        put("sourceUrl", p.sourceUrl)
        put("updatedAt", p.updatedAt)
        val arr = JSONArray()
        p.tracks.forEach { arr.put(trackToJson(it)) }
        put("tracks", arr)
    }

    private fun jsonToPlaylist(o: JSONObject): SavedImportedPlaylist {
        val arr = o.optJSONArray("tracks") ?: JSONArray()
        val tracks = mutableListOf<SpotifyTrackItem>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { tracks.add(jsonToTrack(it)) }
        }
        return SavedImportedPlaylist(
            id = o.optString("id"),
            title = o.optString("title", "Playlist Impor"),
            coverUrl = o.optString("coverUrl"),
            sourceUrl = o.optString("sourceUrl"),
            tracks = tracks,
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    fun loadLocal(context: Context): List<SavedImportedPlaylist> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIST, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<SavedImportedPlaylist>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { list.add(jsonToPlaylist(it)) }
            }
            list.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    private fun saveLocal(context: Context, list: List<SavedImportedPlaylist>) {
        val arr = JSONArray()
        list.sortedByDescending { it.updatedAt }.forEach { arr.put(playlistToJson(it)) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }

    suspend fun save(
        context: Context,
        result: SpotifyPlaylistResult,
        sourceUrl: String
    ): List<SavedImportedPlaylist> = withContext(Dispatchers.IO) {
        val id = stableId(sourceUrl, result.title)
        val entry = SavedImportedPlaylist(
            id = id,
            title = result.title,
            coverUrl = result.coverUrl,
            sourceUrl = sourceUrl.trim(),
            tracks = result.tracks,
            updatedAt = System.currentTimeMillis()
        )
        val updated = (loadLocal(context).filterNot { it.id == id } + entry)
            .sortedByDescending { it.updatedAt }
        saveLocal(context, updated)

        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        if (!uid.isNullOrBlank()) {
            runCatching {
                val data = hashMapOf(
                    "id" to entry.id,
                    "title" to entry.title,
                    "coverUrl" to entry.coverUrl,
                    "sourceUrl" to entry.sourceUrl,
                    "updatedAt" to entry.updatedAt,
                    "tracks" to entry.tracks.map {
                        hashMapOf(
                            "title" to it.title,
                            "artist" to it.artist,
                            "duration" to it.duration,
                            "coverUrl" to it.coverUrl,
                            "album" to it.album,
                            "spotifyUrl" to it.spotifyUrl
                        )
                    }
                )
                FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(uid)
                    .collection("imported_playlists")
                    .document(entry.id)
                    .set(data)
                    .await()
            }
        }
        updated
    }

    suspend fun delete(context: Context, playlistId: String): List<SavedImportedPlaylist> =
        withContext(Dispatchers.IO) {
            val updated = loadLocal(context).filterNot { it.id == playlistId }
            saveLocal(context, updated)
            val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
            if (!uid.isNullOrBlank()) {
                runCatching {
                    FirebaseFirestore.getInstance()
                        .collection("users")
                        .document(uid)
                        .collection("imported_playlists")
                        .document(playlistId)
                        .delete()
                        .await()
                }
            }
            updated
        }

    suspend fun syncFromCloud(context: Context): List<SavedImportedPlaylist> =
        withContext(Dispatchers.IO) {
            val local = loadLocal(context)
            val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
                ?: return@withContext local
            val remote = runCatching {
                val snap = FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(uid)
                    .collection("imported_playlists")
                    .get()
                    .await()
                snap.documents.mapNotNull { doc ->
                    val title = doc.getString("title") ?: return@mapNotNull null
                    val rawTracks = (doc.get("tracks") as? List<*>).orEmpty()
                    val tracks = rawTracks.mapNotNull { entry ->
                        val m = entry as? Map<*, *> ?: return@mapNotNull null
                        SpotifyTrackItem(
                            title = (m["title"] as? String).orEmpty(),
                            artist = (m["artist"] as? String).orEmpty(),
                            duration = (m["duration"] as? String).orEmpty(),
                            coverUrl = (m["coverUrl"] as? String).orEmpty(),
                            album = (m["album"] as? String).orEmpty(),
                            spotifyUrl = (m["spotifyUrl"] as? String).orEmpty()
                        )
                    }
                    SavedImportedPlaylist(
                        id = doc.getString("id") ?: doc.id,
                        title = title,
                        coverUrl = doc.getString("coverUrl").orEmpty(),
                        sourceUrl = doc.getString("sourceUrl").orEmpty(),
                        tracks = tracks,
                        updatedAt = doc.getLong("updatedAt") ?: 0L
                    )
                }
            }.getOrDefault(emptyList())

            if (remote.isEmpty()) return@withContext local
            val merged = (local + remote)
                .groupBy { it.id }
                .values
                .map { group -> group.maxByOrNull { it.updatedAt } ?: group.first() }
                .sortedByDescending { it.updatedAt }
            saveLocal(context, merged)
            merged
        }
}
