package at.cip.galleryshare.data

import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.InputStream
import java.security.MessageDigest

class GalleryProbe(private val resolver: ContentResolver) {
    class Sample(
        val name: String?, val size: Long?, val hasDirectory: Boolean,
        val sha256: String?, val accessDenied: Boolean = false
    )

    fun inspect(uri: Uri): Sample {
        val name = SelectedImageName.get(resolver, uri)
        val size = LocalPhotoSize.bytes(resolver, uri)
        val directory = Build.VERSION.SDK_INT >= 29 && runCatching {
            val column = MediaStore.MediaColumns.RELATIVE_PATH
            resolver.query(uri, arrayOf(column), null, null, null)?.use {
                it.moveToFirst() && !it.getString(it.getColumnIndexOrThrow(column)).isNullOrBlank()
            } == true
        }.getOrDefault(false)
        val digest = try {
            resolver.openInputStream(uri)?.use { sha256(it, size) }
        } catch (_: SecurityException) {
            return Sample(name, size, directory, null, accessDenied = true)
        } catch (_: Exception) { null }
        return Sample(name, size, directory, digest)
    }

    companion object {
        fun sha256(input: InputStream, expectedSize: Long? = null): String? {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(32768)
            var total = 0L
            while (!Thread.currentThread().isInterrupted) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (count == 0 || total > 128L * 1024 * 1024 ||
                    (expectedSize != null && total > expectedSize)) return null
                digest.update(buffer, 0, count)
            }
            if (total == 0L || Thread.currentThread().isInterrupted ||
                (expectedSize != null && total != expectedSize)) return null
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
