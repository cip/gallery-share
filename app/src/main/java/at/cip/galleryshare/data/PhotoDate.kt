package at.cip.galleryshare.data

import android.content.ContentResolver
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Day a photo or video was taken, only to suggest a title. Read on the device and never sent or logged. */
object PhotoDate {
    fun day(resolver: ContentResolver, uri: Uri): LocalDate? =
        (indexed(resolver, uri) ?: embedded(resolver, uri))?.takeIf { it.year >= 1990 && it <= LocalDate.now().plusDays(1) }

    private fun indexed(resolver: ContentResolver, uri: Uri): LocalDate? = try {
        resolver.query(uri, arrayOf("datetaken"), null, null, null)?.use {
            val column = it.getColumnIndex("datetaken")
            if (column < 0 || !it.moveToFirst() || it.isNull(column)) null
            else Instant.ofEpochMilli(it.getLong(column)).takeIf { time -> time.toEpochMilli() > 0 }
                ?.atZone(ZoneId.systemDefault())?.toLocalDate()
        }
    } catch (_: Exception) { null }

    private fun embedded(resolver: ContentResolver, uri: Uri): LocalDate? = try {
        if (resolver.getType(uri)?.startsWith("video/") == true) video(resolver, uri) else photo(resolver, uri)
    } catch (_: Exception) { null }

    private fun photo(resolver: ContentResolver, uri: Uri): LocalDate? =
        resolver.openInputStream(uri)?.use { ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) }
            ?.let { LocalDateTime.parse(it, DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.ROOT)).toLocalDate() }

    /** Videos store their time in UTC. */
    private fun video(resolver: ContentResolver, uri: Uri): LocalDate? = resolver.openFileDescriptor(uri, "r")?.use {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(it.fileDescriptor)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
        } finally {
            reader.release()
        }
    }?.let {
        LocalDateTime.parse(it.take(15), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT))
            .atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault()).toLocalDate()
    }
}
