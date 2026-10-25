package at.cip.galleryshare.data

import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Base64

/** HEAD-only metadata probe. Never follows redirects or performs remote mutation. */
class RemotePhotoMetadata(private val transport: HeadTransport = HttpHeadTransport()) {
    data class Response(val status: Int, val length: Long?)
    fun interface HeadTransport { fun head(url: String, authorization: String): Response }

    sealed interface Result {
        data class Present(val size: Long?) : Result
        data object Missing : Result
        data object Unauthorized : Result
        data object NetworkError : Result
        data class HttpFailure(val status: Int) : Result
    }

    /** Reuse the URL validator and encoder in the existing read-only client. */
    fun probe(server: String, username: String, appPassword: String, path: String): Result {
        if (username.isBlank() || appPassword.isBlank()) return Result.NetworkError
        val uri = try { java.net.URI(server.trim().trimEnd('/')) } catch (_: Exception) { return Result.NetworkError }
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null) return Result.NetworkError
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (!path.startsWith("/") || segments.isEmpty() ||
            segments.any { it == "." || it == ".." || '%' in it || '\\' in it }) return Result.NetworkError
        val encode: (String) -> String = { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val url = uri.toASCIIString().trimEnd('/') + "/remote.php/dav/files/" +
            encode(username) + "/" + segments.joinToString("/") { encode(it) }
        val authorization = "Basic " + Base64.getEncoder().encodeToString(
            "$username:$appPassword".toByteArray(StandardCharsets.UTF_8))
        return try {
            val response = transport.head(url, authorization)
            when (response.status) {
                in 200..299 -> Result.Present(response.length?.takeIf { it >= 0 })
                404 -> Result.Missing
                401, 403 -> Result.Unauthorized
                else -> Result.HttpFailure(response.status)
            }
        } catch (_: Exception) { Result.NetworkError }
    }

    private class HttpHeadTransport : HeadTransport {
        override fun head(url: String, authorization: String): Response {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "HEAD"
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("Authorization", authorization)
                conn.connectTimeout = 12_000
                conn.readTimeout = 12_000
                val code = conn.responseCode
                return Response(code, conn.getHeaderField("Content-Length")?.toLongOrNull())
            } finally { conn.disconnect() }
        }
    }
}
