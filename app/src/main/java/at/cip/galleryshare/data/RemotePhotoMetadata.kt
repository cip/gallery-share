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

    fun probe(server: String, username: String, appPassword: String, path: String,
              userId: String = username): Result {
        val (url, authorization) = davTarget(server, username, appPassword, path, userId) ?: return Result.NetworkError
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

internal fun davTarget(server: String, username: String, password: String, path: String,
                       userId: String = username): Pair<String, String>? {
    if (username.isBlank() || password.isBlank() || username.contains(':') ||
        userId.isBlank() || userId in listOf(".", "..") || userId.any { it in "/\\%:" }) return null
    val uri = try { java.net.URI(server.trim().trimEnd('/')) } catch (_: Exception) { return null }
    if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
        uri.query != null || uri.fragment != null || !SecureConnectionStore.isValidSourceDirectory(path)) return null
    fun encode(value: String) = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    val url = uri.toASCIIString() + "/remote.php/dav/files/" +
        encode(userId) + "/" + path.drop(1).split('/').joinToString("/", transform = ::encode)
    return url to "Basic " + Base64.getEncoder().encodeToString(
        "$username:$password".toByteArray(StandardCharsets.UTF_8))
}
