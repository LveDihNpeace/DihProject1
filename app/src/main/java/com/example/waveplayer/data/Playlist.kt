package com.example.waveplayer.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

/** One song stored inside a custom playlist. [id] is the MediaStore id at the time the song was added. */
@Immutable
data class PlaylistEntry(
    val id: Long,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val path: String?,
)

@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val entries: List<PlaylistEntry>,
)

/** Everything stored in the "wave_playlists" DataStore. [nextId] only ever grows, so a playlist id is never reused. */
@Immutable
data class PlaylistStore(
    val nextId: Long,
    val playlists: List<Playlist>,
)

/** What the UI sees: loading, a readable store, or an error (the stored JSON is never overwritten in that case). */
sealed interface PlaylistState {
    object Loading : PlaylistState
    class Ready(val store: PlaylistStore) : PlaylistState
    class Error(val message: String) : PlaylistState
}

/** Outcome of a write. Validation problems and failures are reported, never thrown at the UI. */
sealed interface PlaylistResult {
    object Ok : PlaylistResult
    object AlreadyPresent : PlaylistResult
    object NotFound : PlaylistResult
    class Created(val id: Long, val name: String) : PlaylistResult
    class InvalidName(val error: NameError) : PlaylistResult
    class Failed(val message: String) : PlaylistResult
}

/**
 * Playlist ids are positive and never reused. [MAX_ID] is one below [Long.MAX_VALUE] so that "id + 1" can never
 * overflow: a stored nextId equal to [Long.MAX_VALUE] means no id is left, and creating a playlist then fails safely.
 */
object PlaylistIds {
    const val MAX_ID: Long = Long.MAX_VALUE - 1
    fun isValid(id: Long): Boolean = id in 1L..MAX_ID
}

enum class NameError(val message: String) {
    EMPTY("Nama tidak boleh kosong"),
    TOO_LONG("Nama terlalu panjang (maksimal ${PlaylistNames.MAX} karakter)"),
    RESERVED("Nama ini dicadangkan untuk playlist otomatis"),
    TAKEN("Sudah ada playlist dengan nama ini"),
}

object PlaylistNames {
    const val MAX = 40
    private val reserved = setOf("favorites", "recently played")
    private val spaces = Regex("\\s+")

    /** Trims and collapses repeated whitespace into single spaces. */
    fun normalize(raw: String): String = raw.trim().replace(spaces, " ")

    /** Length in characters (code points, so an emoji counts as one). */
    fun length(normalized: String): Int = normalized.codePointCount(0, normalized.length)

    /** Null when [raw] is an acceptable new name. Uniqueness is case-insensitive against [existing]. */
    fun validate(raw: String, existing: List<String>): NameError? {
        val n = normalize(raw)
        if (n.isEmpty()) return NameError.EMPTY
        if (length(n) > MAX) return NameError.TOO_LONG
        val key = n.lowercase()
        if (key in reserved) return NameError.RESERVED
        if (existing.any { normalize(it).lowercase() == key }) return NameError.TAKEN
        return null
    }
}

// ---- song identity ----

/**
 * Practical identity used to match a stored playlist entry with a song in the library (and to detect duplicates):
 * title | artist | duration in whole seconds, trimmed and lower-cased. It is not a unique or permanent id: two different
 * recordings with the same tags and length share a fingerprint, and edited tags change it. It is defined here on its own
 * and is not shared with the scanner (MusicRepository builds a similar but separate key inline when it skips duplicate
 * files), so the two must not be assumed to stay in sync.
 */
fun fingerprintOf(title: String, artist: String, durationMs: Long): String =
    "${title.trim().lowercase()}|${artist.trim().lowercase()}|${durationMs / 1000}"

val Song.fingerprint: String get() = fingerprintOf(title, artist, durationMs)
val PlaylistEntry.fingerprint: String get() = fingerprintOf(title, artist, durationMs)

fun Song.toPlaylistEntry(): PlaylistEntry = PlaylistEntry(id, title, artist, durationMs, path)

/** Same song = same id OR same fingerprint. */
fun PlaylistEntry.isSameSongAs(other: PlaylistEntry): Boolean = id == other.id || fingerprint == other.fingerprint

// ---- resolving stored entries against the current library ----

/**
 * Stored entries matched against the library. Nothing here is written back to storage.
 * [songs] has no duplicate ids (safe as LazyColumn keys). [entryIdsBySongId] keeps the original entry mapping so
 * "remove from playlist" removes exactly the stored entries that resolved to that song. [missing] are the stored
 * entries that could not be matched (no match, or more than one possible match).
 */
@Immutable
class ResolvedPlaylist(
    val songs: List<Song>,
    val entryIdsBySongId: Map<Long, List<Long>>,
    val missing: List<PlaylistEntry>,
)

fun buildFingerprintIndex(lib: Library): Map<String, List<Song>> = lib.songs.groupBy { it.fingerprint }

/**
 * 1. id exists and fingerprint matches: that song.
 * 2. id exists but fingerprint differs: the id is ignored.
 * 3. exactly one library song has the fingerprint: relinked (in memory only).
 * 4. no match or several matches: missing (kept in storage, never guessed).
 */
fun resolvePlaylist(p: Playlist, lib: Library, index: Map<String, List<Song>>): ResolvedPlaylist {
    val pairs = ArrayList<Pair<Song, Long>>(p.entries.size)
    val missing = ArrayList<PlaylistEntry>()
    for (e in p.entries) {
        val fp = e.fingerprint
        val byId = lib.byId[e.id]
        val song = if (byId != null && byId.fingerprint == fp) byId else index[fp]?.singleOrNull()
        if (song == null) missing.add(e) else pairs.add(song to e.id)
    }
    return ResolvedPlaylist(
        songs = pairs.map { it.first }.distinctBy { it.id },
        entryIdsBySongId = pairs.groupBy({ it.first.id }, { it.second }),
        missing = missing.distinctBy { it.id },
    )
}

// ---- JSON (schema version 1), org.json from the Android platform: no extra dependency ----

class PlaylistFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

object PlaylistJson {
    const val SCHEMA_VERSION = 1

    /** An id must be a JSON integer. Strings, decimals and numbers beyond Long are rejected instead of being coerced. */
    private fun JSONObject.strictLong(key: String): Long = when (val v = get(key)) {
        is Long -> v
        is Int -> v.toLong()
        else -> throw PlaylistFormatException("Nilai \"$key\" bukan bilangan bulat.")
    }

    /**
     * Null or blank means "nothing stored yet". Anything unreadable throws [PlaylistFormatException].
     * Playlist ids must be in 1..[PlaylistIds.MAX_ID] and unique. A stored nextId that is not above every playlist id is
     * repaired in memory to maxId + 1 (it never goes down, so an id is never handed out twice); nothing is written
     * back until a normal write happens.
     */
    fun parse(raw: String?): PlaylistStore {
        if (raw == null || raw.isBlank()) return PlaylistStore(1L, emptyList())
        try {
            val root = JSONObject(raw)
            val version = root.getInt("schemaVersion")
            if (version != SCHEMA_VERSION) throw PlaylistFormatException("Versi data playlist ($version) tidak didukung.")
            val nextId = root.strictLong("nextId")
            val arr = root.getJSONArray("playlists")
            val lists = ArrayList<Playlist>(arr.length())
            val seen = HashSet<Long>()
            for (i in 0 until arr.length()) {
                val po = arr.getJSONObject(i)
                val id = po.strictLong("id")
                if (!PlaylistIds.isValid(id)) throw PlaylistFormatException("Id playlist tidak valid: $id")
                if (!seen.add(id)) throw PlaylistFormatException("Id playlist ganda: $id")
                val ea = po.getJSONArray("entries")
                val entries = ArrayList<PlaylistEntry>(ea.length())
                for (j in 0 until ea.length()) {
                    val eo = ea.getJSONObject(j)
                    entries.add(
                        PlaylistEntry(
                            id = eo.getLong("id"),
                            title = eo.getString("title"),
                            artist = eo.getString("artist"),
                            durationMs = eo.getLong("durationMs"),
                            path = if (eo.has("path") && !eo.isNull("path")) eo.getString("path") else null,
                        )
                    )
                }
                lists.add(Playlist(id, po.getString("name"), po.getLong("createdAt"), entries))
            }
            val maxId = lists.maxOfOrNull { it.id } ?: 0L
            // maxId <= MAX_ID (validated above), so maxId + 1 cannot overflow.
            return PlaylistStore(maxOf(nextId, maxId + 1, 1L), lists)
        } catch (e: PlaylistFormatException) {
            throw e
        } catch (e: Exception) {
            throw PlaylistFormatException("Data playlist rusak atau tidak lengkap.", e)
        }
    }

    fun encode(store: PlaylistStore): String {
        val arr = JSONArray()
        for (p in store.playlists) {
            val ea = JSONArray()
            for (e in p.entries) {
                val eo = JSONObject()
                eo.put("id", e.id)
                eo.put("title", e.title)
                eo.put("artist", e.artist)
                eo.put("durationMs", e.durationMs)
                val path = e.path
                if (path != null) eo.put("path", path)
                ea.put(eo)
            }
            val po = JSONObject()
            po.put("id", p.id)
            po.put("name", p.name)
            po.put("createdAt", p.createdAt)
            po.put("entries", ea)
            arr.put(po)
        }
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("nextId", store.nextId)
        root.put("playlists", arr)
        return root.toString()
    }
}
