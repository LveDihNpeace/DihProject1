package com.example.waveplayer.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

// Separate DataStore file: "wave_settings" (SettingsRepository) is never touched.
private val Context.playlistDataStore by preferencesDataStore(name = "wave_playlists")

private const val CORRUPT = "Data playlist tidak dapat dibaca. Tidak ada yang ditimpa."
private const val SAVE_FAILED = "Gagal menyimpan playlist. Tidak ada perubahan yang disimpan. Coba lagi."
private const val IDS_EXHAUSTED = "Batas nomor playlist tercapai. Playlist baru tidak dapat dibuat."

/**
 * Custom playlists as one JSON string in a DataStore. Every write is a single atomic [edit]: it reads the current JSON,
 * validates (name, duplicates, existence) and writes the result in the same transaction.
 * If the stored JSON cannot be parsed, a write reports [PlaylistResult.Failed] and leaves the stored value untouched.
 */
class PlaylistRepository(context: Context) {
    private val store = context.applicationContext.playlistDataStore

    val state: Flow<PlaylistState> = store.data
        .map<Preferences, PlaylistState> { p ->
            try {
                PlaylistState.Ready(PlaylistJson.parse(p[KEY]))
            } catch (e: PlaylistFormatException) {
                PlaylistState.Error(CORRUPT + " " + (e.message ?: ""))
            }
        }
        // Only storage read failures become an error state; anything else is a bug and must not be hidden.
        .catch { e -> if (e is IOException) emit(PlaylistState.Error(CORRUPT)) else throw e }

    suspend fun createAndAdd(rawName: String, entry: PlaylistEntry): PlaylistResult = transact { s ->
        val name = PlaylistNames.normalize(rawName)
        val error = PlaylistNames.validate(name, s.playlists.map { it.name })
        if (error != null) {
            null to PlaylistResult.InvalidName(error)
        } else if (s.nextId > PlaylistIds.MAX_ID) {
            null to PlaylistResult.Failed(IDS_EXHAUSTED) // id + 1 would overflow: write nothing
        } else {
            val id = s.nextId // 1..MAX_ID, so id + 1 below cannot overflow
            val created = Playlist(id, name, System.currentTimeMillis(), listOf(entry))
            s.copy(nextId = id + 1, playlists = s.playlists + created) to PlaylistResult.Created(id, name)
        }
    }

    suspend fun addSong(playlistId: Long, entry: PlaylistEntry): PlaylistResult = transact { s ->
        val p = s.playlists.firstOrNull { it.id == playlistId }
        when {
            p == null -> null to PlaylistResult.NotFound
            p.entries.any { it.isSameSongAs(entry) } -> null to PlaylistResult.AlreadyPresent
            else -> s.replace(p.copy(entries = p.entries + entry)) to PlaylistResult.Ok
        }
    }

    suspend fun removeEntries(playlistId: Long, entryIds: Collection<Long>): PlaylistResult = transact { s ->
        val p = s.playlists.firstOrNull { it.id == playlistId }
        if (p == null) {
            null to PlaylistResult.NotFound
        } else {
            val ids = entryIds.toSet()
            val kept = p.entries.filter { it.id !in ids }
            if (kept.size == p.entries.size) null to PlaylistResult.Ok
            else s.replace(p.copy(entries = kept)) to PlaylistResult.Ok
        }
    }

    /** Only the playlist is removed; [PlaylistStore.nextId] is kept so ids are never reused. */
    suspend fun deletePlaylist(playlistId: Long): PlaylistResult = transact { s ->
        if (s.playlists.none { it.id == playlistId }) null to PlaylistResult.NotFound
        else s.copy(playlists = s.playlists.filter { it.id != playlistId }) to PlaylistResult.Ok
    }

    /**
     * [op] returns the new store to write (null = write nothing) and the result to report. One [edit] reads, validates
     * and writes, so a failed transaction changes nothing.
     *
     * Only [IOException] (disk problems, including DataStore's CorruptionException) becomes a [PlaylistResult.Failed].
     * [kotlin.coroutines.cancellation.CancellationException] and programming errors are deliberately not caught.
     */
    private suspend fun transact(op: (PlaylistStore) -> Pair<PlaylistStore?, PlaylistResult>): PlaylistResult {
        var result: PlaylistResult = PlaylistResult.Failed(SAVE_FAILED)
        try {
            store.edit { prefs ->
                val current = try {
                    PlaylistJson.parse(prefs[KEY])
                } catch (e: PlaylistFormatException) {
                    result = PlaylistResult.Failed(CORRUPT)
                    return@edit
                }
                val (next, outcome) = op(current)
                if (next != null) prefs[KEY] = PlaylistJson.encode(next)
                result = outcome
            }
        } catch (e: IOException) {
            return PlaylistResult.Failed(SAVE_FAILED)
        }
        return result
    }

    private fun PlaylistStore.replace(p: Playlist): PlaylistStore =
        copy(playlists = playlists.map { if (it.id == p.id) p else it })

    private companion object {
        val KEY = stringPreferencesKey("playlists_json")
    }
}
