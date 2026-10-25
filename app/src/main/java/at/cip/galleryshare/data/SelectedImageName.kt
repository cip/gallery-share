package at.cip.galleryshare.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns

/** Android content URIs are opaque: a filename is a hint, not evidence of a unique cloud match. */
object SelectedImageName {
    fun get(resolver: ContentResolver, uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index < 0) null else cursor.getString(index)?.takeIf {
                it.isNotBlank() && it != "." && it != ".." && '/' !in it && '\\' !in it
            }
        }
    } catch (_: Exception) { null }
}
