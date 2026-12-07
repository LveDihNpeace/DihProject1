package com.example.waveplayer.data

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Size
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.max

/**
 * Serves the artwork of ONE song (see [ArtworkUris]) as an image file, so Coil, the Media3 notification and the
 * widget, which all just load a content:// address, show the picture of the file itself.
 * The old address, MediaStore's audio/albumart/<albumId>, is per album: songs that MediaStore puts into the same
 * album all got the same picture, and not necessarily their own.
 *
 * Source: the picture embedded in the file (M4A, FLAC, MP3...). A song without one gets no image (the UI keeps its
 * placeholder). Optionally ([USE_FOLDER_ART]) Android 10+ may also pick an image file lying next to the song.
 * Not exported: every reader (Coil, Media3's bitmap loader in this app's service, the widget renderer) runs in this
 * app's process; Android System UI, the lock screen and Bluetooth receive the bitmap that Media3 loads, not this address.
 */
class ArtworkProvider : ContentProvider() {
    private val cache by lazy { ArtworkCache(File(requireNotNull(context).cacheDir, "artwork")) }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw FileNotFoundException("Read-only")
        val ctx = context ?: throw FileNotFoundException("No context")
        val id = ArtworkUris.parseId(uri.path) ?: throw FileNotFoundException("Bad artwork address")
        val version = ArtworkUris.cleanVersion(uri.getQueryParameter("v"))
        repeat(2) {
            val file = try {
                cache.get(id, version) { extract(ctx, id) }
            } catch (e: SecurityException) {
                throw FileNotFoundException("No access to the audio file") // transient: nothing is remembered
            } catch (e: IOException) {
                throw FileNotFoundException("Artwork unavailable") // unreadable file or cache problem: nothing remembered
            } ?: throw FileNotFoundException("No artwork")
            try {
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (e: FileNotFoundException) {
                // The cache cleanup removed the file between get() and open(): ask again, it is created again.
            }
        }
        throw FileNotFoundException("Artwork unavailable")
    }

    private fun extract(ctx: Context, id: Long): ByteArray? {
        val collection: Uri = if (Build.VERSION.SDK_INT >= 29)
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val audio = ContentUris.withAppendedId(collection, id)
        return ArtworkResolver.resolve(
            embedded = { readEmbedded(ctx, audio) },
            thumbnail = { if (USE_FOLDER_ART && Build.VERSION.SDK_INT >= 29) thumbnailBytes(ctx, audio) else null },
            shrink = { raw -> shrink(raw) },
        )
    }

    /** A SecurityException (permission) is passed on: it says nothing about the file. */
    private fun readEmbedded(ctx: Context, audio: Uri): Embedded {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(ctx, audio)
            val raw = retriever.embeddedPicture
            if (raw != null && raw.isNotEmpty()) Embedded.Found(raw) else Embedded.None
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) {
            Embedded.Unreadable
        } finally {
            retriever.release()
        }
    }

    /** Oversized picture: decode it at most [MAX_SIDE_PX] on its longest side and store that as JPEG. */
    private fun shrink(raw: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE_PX) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return try { jpeg(bitmap) } finally { bitmap.recycle() }
    }

    @RequiresApi(29)
    private fun thumbnailBytes(ctx: Context, audio: Uri): ByteArray? {
        val bitmap = try {
            ctx.contentResolver.loadThumbnail(audio, Size(512, 512), null)
        } catch (e: IOException) {
            return null // MediaStore has no thumbnail for this file
        }
        return try { jpeg(bitmap) } finally { bitmap.recycle() }
    }

    private fun jpeg(bitmap: Bitmap): ByteArray? {
        val out = ByteArrayOutputStream()
        return if (bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) out.toByteArray() else null
    }

    override fun query(
        uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    private companion object {
        /**
         * Android's own thumbnail code (ThumbnailUtils.createAudioThumbnail) falls back to the best-looking .jpg/.png
         * found in the same folder (any image, outside Downloads and top-level folders). In a folder with unrelated
         * images that gives songs a picture that is not theirs, so it is off: songs without an embedded picture show the
         * placeholder. Set to true to also use cover files next to the songs (Android 10+).
         */
        const val USE_FOLDER_ART = false
        const val MAX_SIDE_PX = 1024
    }
}
