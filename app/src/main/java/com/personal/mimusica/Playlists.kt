package com.personal.mimusica

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Una playlist que puede mezclar canciones de Spotify, SoundCloud, YouTube y Descargas. */
data class Playlist(val id: String, val name: String, val tracks: List<Track>)

class PlaylistStore(context: Context) {
    private val file = File(context.filesDir, "playlists.json")
    val items = mutableStateListOf<Playlist>()

    init {
        runCatching {
            JSONArray(file.readText()).mapObjects { j ->
                Playlist(
                    j.getString("id"), j.optString("name"),
                    j.optJSONArray("tracks")?.mapObjects(::trackFromJson).orEmpty(),
                )
            }.let { items.addAll(it) }
        }
    }

    private fun save() {
        val arr = JSONArray()
        items.forEach { p ->
            arr.put(JSONObject().put("id", p.id).put("name", p.name)
                .put("tracks", JSONArray().apply { p.tracks.forEach { put(it.toJson()) } }))
        }
        val text = arr.toString()
        Thread { runCatching { file.writeText(text) } }.start()
    }

    fun get(id: String?) = items.firstOrNull { it.id == id }

    private fun update(id: String, f: (Playlist) -> Playlist) {
        val i = items.indexOfFirst { it.id == id }
        if (i >= 0) { items[i] = f(items[i]); save() }
    }

    fun create(name: String, tracks: List<Track> = emptyList()): Playlist {
        val p = Playlist(System.currentTimeMillis().toString(36), name.trim().ifBlank { "Mi playlist" }, tracks)
        items.add(0, p); save()
        return p
    }

    fun rename(id: String, name: String) = update(id) { it.copy(name = name.trim().ifBlank { it.name }) }
    fun delete(id: String) { items.removeAll { it.id == id }; save() }

    /** Devuelve false si la canción ya estaba en la playlist. */
    fun add(id: String, t: Track): Boolean {
        val p = get(id) ?: return false
        if (p.tracks.any { it.source == t.source && it.ref == t.ref }) return false
        update(id) { it.copy(tracks = it.tracks + t) }
        return true
    }

    fun removeAt(id: String, index: Int) = update(id) { p -> p.copy(tracks = p.tracks.filterIndexed { i, _ -> i != index }) }

    fun move(id: String, from: Int, to: Int) = update(id) { p ->
        if (from !in p.tracks.indices || to !in p.tracks.indices) p
        else p.copy(tracks = p.tracks.toMutableList().apply { add(to, removeAt(from)) })
    }
}
