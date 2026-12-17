package com.metrolist.android.glass

import android.content.Context
import com.metrolist.android.App
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Songs liked in Glass Music, kept only on this device. Nothing is downloaded: each entry is the
 * song's id plus the few words needed to list it (title, artists, cover link). Playback resolves
 * the id through the normal engine, exactly like a song from search.
 */
object GlassLikes {
    @Serializable
    private data class Entry(
        val id: String,
        val title: String,
        val artists: List<Artist>,
        val thumbnail: String?,
        val duration: Long? = null,
        val likedAt: Long,
    )

    @Serializable
    private data class Artist(
        val id: String?,
        val name: String,
    )

    private const val FILE = "glass_likes"
    private const val KEY = "entries"
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs by lazy { App.instance.getSharedPreferences(FILE, Context.MODE_PRIVATE) }

    private val entries: MutableStateFlow<List<Entry>> by lazy { MutableStateFlow(load()) }

    private val _songs: MutableStateFlow<List<SongItem>> by lazy { MutableStateFlow(entries.value.toSongs()) }

    /** Newest first. */
    val songs: StateFlow<List<SongItem>> get() = _songs.asStateFlow()

    private val _ids: MutableStateFlow<Set<String>> by lazy { MutableStateFlow(entries.value.mapTo(HashSet()) { it.id }) }
    val ids: StateFlow<Set<String>> get() = _ids.asStateFlow()

    fun isLiked(id: String): Boolean = id in _ids.value

    fun toggle(song: SongItem) {
        val current = entries.value
        val updated =
            if (current.any { it.id == song.id }) {
                current.filterNot { it.id == song.id }
            } else {
                listOf(
                    Entry(
                        id = song.id,
                        title = song.title,
                        artists = song.artists.map { Artist(it.id, it.name) },
                        thumbnail = song.thumbnail,
                        duration = song.duration,
                        likedAt = System.currentTimeMillis(),
                    ),
                ) + current
            }
        save(updated)
    }

    /** The whole list as JSON, for a backup file the user keeps. */
    fun export(): String = json.encodeToString(entries.value)

    /**
     * Adds the songs from a backup made by [export]. Songs already liked stay as they are, so
     * restoring twice changes nothing. Returns how many songs were added, or null if the file is
     * not a likes backup.
     */
    fun import(backup: String): Int? {
        val restored = runCatching { json.decodeFromString<List<Entry>>(backup) }.getOrNull() ?: return null
        val known = entries.value.mapTo(HashSet()) { it.id }
        val added = restored.filter { it.id.isNotBlank() && known.add(it.id) }
        if (added.isNotEmpty()) save((entries.value + added).sortedByDescending { it.likedAt })
        return added.size
    }

    private fun save(updated: List<Entry>) {
        entries.value = updated
        _songs.value = updated.toSongs()
        _ids.value = updated.mapTo(HashSet()) { it.id }
        prefs.edit().putString(KEY, json.encodeToString(updated)).apply()
    }

    private fun load(): List<Entry> =
        prefs.getString(KEY, null)?.let { stored ->
            runCatching { json.decodeFromString<List<Entry>>(stored) }.getOrNull()
        }.orEmpty()

    private fun List<Entry>.toSongs(): List<SongItem> =
        map { entry ->
            SongItem(
                id = entry.id,
                title = entry.title,
                thumbnail = entry.thumbnail,
                artists = entry.artists.map { ArtistTiny(it.id, it.name) },
                album = null,
                duration = entry.duration,
            )
        }
}
