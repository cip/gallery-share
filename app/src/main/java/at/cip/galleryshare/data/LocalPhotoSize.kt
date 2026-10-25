package at.cip.galleryshare.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns

object LocalPhotoSize {
    fun bytes(resolver: ContentResolver, uri: Uri): Long? = try {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val i = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (i < 0 || cursor.isNull(i)) null else cursor.getLong(i).takeIf { it >= 0 }
        }
    } catch (_: Exception) { null }
}
