package com.example.waveplayer.data

import java.io.File
import java.io.IOException
import java.util.concurrent.Semaphore

/**
 * Per-song artwork addresses, e.g. content://com.example.waveplayer.artwork/track/42?v=1700000000.
 * The id in the path makes every song's address (and therefore every image cache key) unique. [v] is the file's
 * modification time, so a retagged file gets a new address and stale images are never reused.
 */
object ArtworkUris {
    private const val SEGMENT = "track"

    fun authority(packageName: String): String = "$packageName.artwork"

    fun build(authority: String, id: Long, version: Long): String = "content://$authority/$SEGMENT/$id?v=$version"

    /** Song id from a path such as "/track/42", or null when the path is not a valid artwork path. */
    fun parseId(path: String?): Long? {
        val parts = path?.split('/')?.filter { it.isNotEmpty() } ?: return null
        if (parts.size != 2 || parts[0] != SEGMENT) return null
        return parts[1].toLongOrNull()?.takeIf { it >= 0L }
    }

    /** Only letters and digits survive, so the value is always safe inside a file name. */
    fun cleanVersion(raw: String?): String = raw.orEmpty().filter { it.isLetterOrDigit() }.take(20).ifEmpty { "0" }
}

/** What reading the picture embedded in an audio file gave. */
sealed interface Embedded {
    class Found(val bytes: ByteArray) : Embedded
    /** The file was read fine and has no embedded picture. */
    object None : Embedded
    /** The file could not be read (yet); that says nothing about whether it has artwork. */
    object Unreadable : Embedded
}

/** Decides which image a song gets. Pure logic, so the order of the sources can be tested without a device. */
object ArtworkResolver {
    /** Larger images are shrunk before they are stored, so no single image can blow up memory or the cache. */
    const val MAX_STORED_BYTES = 4 * 1024 * 1024

    /**
     * 1. the picture embedded in the file itself (shrunk with [shrink] when above [MAX_STORED_BYTES]);
     * 2. otherwise [thumbnail] (a source that may use files next to the song; the caller can turn it off).
     * Returns the bytes to store, null when the song definitely has no artwork, and throws [IOException] when the file
     * could not be read and nothing else supplied a picture (the caller must not remember that as "no artwork").
     */
    fun resolve(embedded: () -> Embedded, thumbnail: () -> ByteArray?, shrink: (ByteArray) -> ByteArray?): ByteArray? {
        val own = embedded()
        if (own is Embedded.Found) {
            val usable = if (own.bytes.size <= MAX_STORED_BYTES) own.bytes else shrink(own.bytes)
            if (usable != null && usable.isNotEmpty()) return usable
        }
        thumbnail()?.takeIf { it.isNotEmpty() }?.let { return it }
        if (own === Embedded.Unreadable) throw IOException("Audio file could not be read")
        return null
    }
}

/**
 * Small disk cache with one image per (song id, version).
 * - A hit never waits for anything: it is checked before any lock is taken.
 * - [get] runs the loader at most once per (id, version): different songs can never share an entry, and the same song
 *   requested in parallel is extracted once. Different songs are extracted in parallel, at most [maxConcurrentLoads] at
 *   a time, so a fast scroll cannot start dozens of extractions at once (CPU and memory).
 * - A song without artwork is remembered with an empty marker, so scrolling does not retry the extraction.
 * - Files are written to a .tmp file and renamed, so an interrupted write never leaves a half-written image behind;
 *   old .tmp leftovers are deleted. Other versions of the same song are deleted.
 * - The cache never holds more than [maxBytes] of images: the oldest are deleted first, and an image that alone
 *   exceeds [maxBytes] is refused.
 */
class ArtworkCache(
    private val dir: File,
    private val maxBytes: Long = 64L * 1024 * 1024,
    maxConcurrentLoads: Int = 3,
) {
    private val stripes = Array(32) { Any() }
    private val loadPermits = Semaphore(maxConcurrentLoads)
    private val housekeeping = Any()

    /**
     * The image file for ([id], [version]), or null when the song has no artwork.
     * [load] returns the image bytes, or null for "no artwork". If it throws, nothing is remembered (retry later).
     */
    fun get(id: Long, version: String, load: () -> ByteArray?): File? {
        val image = File(dir, "$id-$version.img")
        val none = File(dir, "$id-$version.none")
        hit(image, none)?.let { return it.file }
        val stored: File? = synchronized(stripes[Math.floorMod(id, stripes.size.toLong()).toInt()]) {
            hit(image, none)?.let { return@synchronized it.file }
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("Cannot create artwork cache")
            loadPermits.acquireUninterruptibly()
            val bytes = try { load() } finally { loadPermits.release() }
            if (bytes == null || bytes.isEmpty()) {
                none.createNewFile()
                removeOtherVersions(id, none)
                return@synchronized null
            }
            if (bytes.size > maxBytes) throw IOException("Artwork is larger than the whole cache")
            val tmp = File(dir, "$id-$version.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(image)) {
                tmp.delete()
                throw IOException("Cannot store artwork")
            }
            removeOtherVersions(id, image)
            image
        }
        if (stored != null) trim(keep = stored)
        return stored
    }

    private class Hit(val file: File?)

    /** Non-null when the answer is already known: [Hit.file] is the image, or null for "no artwork". */
    private fun hit(image: File, none: File): Hit? {
        if (image.length() > 0L) {
            val now = System.currentTimeMillis()
            // Recently-used marker for the oldest-first cleanup; not rewritten on every request.
            if (now - image.lastModified() > TOUCH_INTERVAL_MS) image.setLastModified(now)
            return Hit(image)
        }
        return if (none.exists()) Hit(null) else null
    }

    private fun removeOtherVersions(id: Long, keep: File) {
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("$id-") && f.name != keep.name) f.delete()
        }
    }

    private fun trim(keep: File) {
        synchronized(housekeeping) {
            val files = dir.listFiles() ?: return@synchronized
            val now = System.currentTimeMillis()
            files.filter { it.name.endsWith(".tmp") && now - it.lastModified() > STALE_TMP_MS }.forEach { it.delete() }
            val images = files.filter { it.name.endsWith(".img") }.toMutableList()
            var total = images.sumOf { it.length() }
            if (total <= maxBytes) return@synchronized
            images.sortBy { it.lastModified() }
            for (f in images) {
                if (total <= maxBytes * 3 / 4) break
                if (f.name == keep.name) continue
                total -= f.length()
                f.delete()
            }
        }
    }

    private companion object {
        const val TOUCH_INTERVAL_MS = 60L * 60 * 1000
        const val STALE_TMP_MS = 10L * 60 * 1000
    }
}
