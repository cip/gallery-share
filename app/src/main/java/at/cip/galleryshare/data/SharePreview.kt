package at.cip.galleryshare.data

import at.cip.galleryshare.domain.MediaCount
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Reads a small preview of one copy in an app-owned share folder. Never requests other files or writes. */
class SharePreview(private val settings: NextcloudSettings, private val http: OkHttpClient = defaultClient) {
    /** Image bytes, or null if the server offers no preview. Prefers a photo, because many servers have none for videos. */
    fun load(record: ShareRecord): ByteArray? = try {
        val name = record.photos?.let { all -> all.firstOrNull { !MediaCount.isVideo(it) } ?: all.firstOrNull() }
        if (name == null || !record.belongsTo(settings)) null else {
            val target = settings.copy(shareDirectory = record.destination ?: settings.shareDirectory)
            val path = ShareFolders(target).shareFile(record.folder, name)
            // Validates the server address and yields the authorization header.
            val access = requireNotNull(davTarget(target.server, target.username, target.appPassword, path))
            val url = (target.server.trim().trimEnd('/') + "/index.php/core/preview.png").toHttpUrl().newBuilder()
                .addQueryParameter("file", path).addQueryParameter("x", "256").addQueryParameter("y", "256")
                .addQueryParameter("a", "1").addQueryParameter("forceIcon", "0").build()
            http.newCall(Request.Builder().url(url).header("Authorization", access.second).get().build()).execute().use {
                val bytes = if (it.code == 200) it.peekBody(MAX_BYTES + 1L).bytes() else null
                bytes?.takeIf { data -> data.isNotEmpty() && data.size <= MAX_BYTES }
            }
        }
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MAX_BYTES = 1024 * 1024
        val defaultClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(20, TimeUnit.SECONDS).build()
    }
}
