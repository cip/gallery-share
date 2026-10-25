package at.cip.galleryshare.data

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Restricted, read-only transport. Never accepts or emits WebDAV mutation methods.
 * Credentials are passed per request and must not be logged or persisted in plain text.
 */
class NextcloudReadOnly(private val transport: Transport = UrlTransport()) {
    interface Transport {
        fun request(url: String, method: String, authorization: String): Int
    }

    fun checkConnection(server: String, username: String, appPassword: String): Result {
        if (username.isBlank() || appPassword.isBlank()) return Result.InvalidConfiguration
        val base = validateServer(server) ?: return Result.InvalidConfiguration
        val target = "${base}/remote.php/dav/files/${encodeSegment(username)}/"
        return perform(target, username, appPassword)
    }

    fun checkFile(server: String, username: String, appPassword: String, remotePath: String): Result {
        if (username.isBlank() || appPassword.isBlank()) return Result.InvalidConfiguration
        val base = validateServer(server) ?: return Result.InvalidConfiguration
        val segments = remotePath.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty() || segments.any { it == "." || it == ".." || it.contains('\\') || it.contains('%') }) {
            return Result.InvalidConfiguration
        }
        val target = "${base}/remote.php/dav/files/${encodeSegment(username)}/" +
            segments.joinToString("/") { encodeSegment(it) }
        return perform(target, username, appPassword)
    }

    private fun perform(target: String, username: String, secret: String): Result = try {
        val bytes = "$username:$secret".toByteArray(StandardCharsets.UTF_8)
        val auth = "Basic " + Base64.getEncoder().encodeToString(bytes)
        when (val status = transport.request(target, "HEAD", auth)) {
            in 200..299 -> Result.Found
            404 -> Result.Missing
            401, 403 -> Result.Unauthorized
            else -> Result.RemoteError(status)
        }
    } catch (_: Exception) {
        Result.NetworkError
    }

    private fun validateServer(server: String): String? = try {
        val uri = URI(server.trim().trimEnd('/'))
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null || uri.port !in -1..65535 ||
            uri.host.equals("localhost", true)) null
        else uri.toASCIIString().trimEnd('/')
    } catch (_: Exception) { null }

    private fun encodeSegment(segment: String): String =
        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    sealed interface Result {
        data object Found : Result
        data object Missing : Result
        data object Unauthorized : Result
        data object InvalidConfiguration : Result
        data object NetworkError : Result
        data class RemoteError(val status: Int) : Result
    }

    private class UrlTransport : Transport {
        override fun request(url: String, method: String, authorization: String): Int {
            require(method == "HEAD")
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "HEAD"
                connection.setRequestProperty("Authorization", authorization)
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 12_000
                return connection.responseCode
            } finally { connection.disconnect() }
        }
    }
}
