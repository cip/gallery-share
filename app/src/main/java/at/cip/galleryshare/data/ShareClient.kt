package at.cip.galleryshare.data

import at.cip.galleryshare.domain.PathSafety
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.URI
import java.net.UnknownHostException
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** Explicitly configured folders for disposable photos. The destination never overlaps any source. */
class TestFolders(settings: NextcloudSettings) {
    val source = settings.testSource
    val destination = settings.testDestination
    private val safety: PathSafety

    init {
        val sources = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
        require(sources.isNotEmpty() || settings.sourceDirectory.isBlank())
        val all = sources + source + destination
        require(all.all { SecureConnectionStore.isValidSourceDirectory(it) && it == nfc(it) })
        // Some storage backends ignore case, so reject overlaps that differ only by case.
        PathSafety((sources + source).map(String::lowercase), destination.lowercase())
        safety = PathSafety(sources + source, destination)
    }

    fun sourceFile(name: String): String =
        safety.requireSource(requireNotNull(PhotoReadOnlyMatcher.candidate(source, name)))

    fun shareFolder(folder: String): String {
        require(FOLDER.matches(folder))
        return safety.requireShareChild("$destination/$folder")
    }

    fun shareFile(folder: String, name: String): String =
        safety.requireShareChild(requireNotNull(PhotoReadOnlyMatcher.candidate(shareFolder(folder), nfc(name))))

    companion object {
        private val FOLDER = Regex("Photos \\d{4}-\\d{2}-\\d{2} [0-9a-f]{16}")
        fun nfc(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFC)
    }
}

enum class ShareFailure {
    SETUP, OFFLINE, CERTIFICATE, NOT_NEXTCLOUD, UNAVAILABLE, SIGN_IN, DENIED,
    EMPTY, LIMIT, SOURCE_MISSING, DESTINATION_MISSING, NO_SPACE, SOURCE_CHANGED, INCOMPLETE,
    LINK_DENIED, NOT_PUBLIC, NETWORK, CANCELLED
}

class ShareStopped(val reason: ShareFailure) : Exception(reason.name)

internal fun shareFailure(error: Exception): ShareFailure = when (error) {
    is ShareStopped -> error.reason
    is SSLException -> ShareFailure.CERTIFICATE
    is UnknownHostException, is ConnectException, is NoRouteToHostException -> ShareFailure.OFFLINE
    else -> ShareFailure.NETWORK
}

/** Meaning of a status that no operation handles itself. A 404 depends on the operation. */
internal fun statusFailure(code: Int): ShareFailure = when (code) {
    401 -> ShareFailure.SIGN_IN
    403 -> ShareFailure.DENIED
    429, 502, 503, 504 -> ShareFailure.UNAVAILABLE
    507 -> ShareFailure.NO_SPACE
    else -> ShareFailure.NETWORK
}

data class PublicLink(val url: String, val expires: String?)

/**
 * The only component that writes to Nextcloud. It can create a folder, COPY a verified source version
 * into it without overwriting, and create a read-only link. It has no upload, MOVE or DELETE.
 */
class ShareClient(private val settings: NextcloudSettings, private val http: OkHttpClient = defaultClient) {
    // Setup checks also run without test folders. Every write goes through this policy.
    private val folders by lazy { TestFolders(settings) }
    private val userId by lazy { send(NextcloudAccount.request(settings), NextcloudAccount::parse) }
    @Volatile private var active: Call? = null
    @Volatile var cancelled = false
        private set

    sealed interface Source {
        data class Verified(val name: String, val etag: String) : Source
        data object Missing : Source
        data object Different : Source
    }

    fun cancel() {
        cancelled = true
        active?.cancel()
    }

    /** Compares the current cloud bytes with the selected photo and pins the observed version. */
    fun verifySource(name: String, size: Long, sha256: String): Source {
        val request = dav(folders.sourceFile(name)).get()
            .header("Accept-Encoding", "identity").header("Cache-Control", "no-store").build()
        return send(request) { response ->
            if (response.code == 404) return@send Source.Missing
            expect(response, 200)
            val body = response.body ?: throw ShareStopped(ShareFailure.NETWORK)
            if (response.header("Content-Encoding", "identity") != "identity" || body.contentLength() < 0)
                throw ShareStopped(ShareFailure.NETWORK)
            if (body.contentLength() != size) return@send Source.Different
            val etag = response.header("ETag")
            if (etag == null || !etag.matches(Regex("\"[^\"]+\""))) throw ShareStopped(ShareFailure.NETWORK)
            val actual = GalleryProbe.sha256(body.byteStream(), size) ?: throw ShareStopped(ShareFailure.NETWORK)
            if (actual == sha256) Source.Verified(name, etag) else Source.Different
        }
    }

    fun requireDestination() {
        propfind(folders.destination, 0) ?: throw ShareStopped(ShareFailure.DESTINATION_MISSING)
    }

    fun requireSourceFolder() {
        propfind(folders.source, 0) ?: throw ShareStopped(ShareFailure.SOURCE_MISSING)
    }

    fun signIn() {
        userId
    }

    fun folderExists(path: String): Boolean = propfind(path, 0) != null

    /** Names and sizes in an app folder, or null if it does not exist. Subfolders have size -1. */
    fun list(folder: String): Map<String, Long>? = propfind(folders.shareFolder(folder), 1)

    fun createFolder(folder: String) =
        send(dav(folders.shareFolder(folder)).method("MKCOL", null).build()) { expect(it, 201) }

    fun copy(source: Source.Verified, folder: String) {
        val target = address(folders.shareFile(folder, source.name)).first
        val request = dav(folders.sourceFile(source.name)).method("COPY", null)
            .header("Destination", target.toString())
            .header("Overwrite", "F")
            .header("If-Match", source.etag)
            .build()
        send(request) {
            if (it.code == 412 || it.code == 404) throw ShareStopped(ShareFailure.SOURCE_CHANGED)
            expect(it, 201)
        }
    }

    /** Returns an existing read-only link. A link with other permissions or a password is never offered. */
    fun findLink(folder: String): PublicLink? {
        val path = folders.shareFolder(folder)
        val url = ocs().addQueryParameter("path", path).build()
        val json = send(authorized(url).header("OCS-APIRequest", "true").get().build(), ::ocsResult)
        val shares = json.getJSONArray("data")
        val links = (0 until shares.length()).map(shares::getJSONObject).filter { it.getInt("share_type") == 3 }
        val link = links.minByOrNull { it.getString("id").toLong() } ?: return null
        val permissions = link.getInt("permissions")
        val address = link.getString("url")
        // Servers may add the reshare bit (16) to a read-only link.
        if (link.getString("path") != path || permissions and 1 == 0 || permissions and (2 or 4 or 8) != 0 ||
            !link.isNull("password") || link.optInt("hide_download") != 0 ||
            runCatching { address.toHttpUrl().isHttps }.getOrDefault(false).not()
        ) throw ShareStopped(ShareFailure.NOT_PUBLIC)
        return PublicLink(address, if (link.isNull("expiration")) null else link.getString("expiration").take(10))
    }

    fun createLink(folder: String) {
        val form = FormBody.Builder().add("path", folders.shareFolder(folder)).add("shareType", "3")
            .add("permissions", "1").add("publicUpload", "false").build()
        send(authorized(ocs().build()).header("OCS-APIRequest", "true").post(form).build(), ::ocsResult)
    }

    /** Opens the link without credentials. A login or password page redirects and is rejected. */
    fun requirePublic(link: PublicLink) = send(Request.Builder().url(link.url).get().build()) {
        if (it.code != 200) throw ShareStopped(ShareFailure.NOT_PUBLIC)
    }

    private fun ocsResult(response: Response): JSONObject {
        if (response.code in listOf(400, 403, 404)) throw ShareStopped(ShareFailure.LINK_DENIED)
        expect(response, 200)
        val ocs = JSONObject(response.text()).getJSONObject("ocs")
        if (ocs.getJSONObject("meta").getInt("statuscode") != 200) throw ShareStopped(ShareFailure.LINK_DENIED)
        return ocs
    }

    private fun propfind(path: String, depth: Int): Map<String, Long>? {
        val (url, _) = address(path)
        val body = PROPERTIES.toRequestBody("application/xml; charset=utf-8".toMediaType())
        val request = dav(path).method("PROPFIND", body).header("Depth", depth.toString()).build()
        return send(request) { response ->
            if (response.code == 404) return@send null
            expect(response, 207)
            val base = URI(url.encodedPath).path.trimEnd('/')
            val entries = davRoot(response.text(), 20_000).davChildren("response").map { item ->
                val href = item.davChildren("href").single().textContent.trim()
                require(href.startsWith("/") && !href.startsWith("//") && !href.contains("%2f", ignoreCase = true))
                val properties = item.davChildren("propstat").single {
                    it.davChildren("status").single().textContent.trim().split(' ').getOrNull(1) == "200"
                }.davChildren("prop").single()
                val folder = properties.davChildren("resourcetype").single().davChildren("collection").isNotEmpty()
                val size = if (folder) -1 else properties.davChildren("getcontentlength").single().textContent.trim().toLong()
                URI(href).path.trimEnd('/') to size
            }
            require(entries.map { it.first }.distinct().size == entries.size)
            require(entries.single { it.first == base }.second == -1L)
            entries.filter { it.first != base }.associate { (entry, size) ->
                require(entry.startsWith("$base/") && '/' !in entry.removePrefix("$base/"))
                TestFolders.nfc(entry.removePrefix("$base/")) to size
            }
        }
    }

    private fun expect(response: Response, code: Int) {
        if (response.code == code) return
        throw ShareStopped(statusFailure(response.code))
    }

    private fun address(path: String): Pair<HttpUrl, String> {
        val target = davTarget(settings.server, settings.username, settings.appPassword, path, userId)
            ?: throw ShareStopped(ShareFailure.SETUP)
        return target.first.toHttpUrl() to target.second
    }

    private fun dav(path: String) = address(path).let { (url, secret) ->
        Request.Builder().url(url).header("Authorization", secret)
    }

    private fun authorized(url: HttpUrl) =
        Request.Builder().url(url).header("Authorization", address(folders.destination).second)

    private fun ocs() = (settings.server.trim().trimEnd('/') + "/ocs/v2.php/apps/files_sharing/api/v1/shares")
        .toHttpUrl().newBuilder().addQueryParameter("format", "json")

    private fun <T> send(request: Request, read: (Response) -> T): T {
        val call = http.newCall(request)
        active = call
        try {
            if (cancelled) throw ShareStopped(ShareFailure.CANCELLED)
            return call.execute().use(read)
        } finally {
            active = null
        }
    }

    private fun Response.text(): String {
        val bytes = peekBody(MAX_TEXT + 1L).bytes()
        require(bytes.size <= MAX_TEXT)
        return bytes.decodeToString(throwOnInvalidSequence = true)
    }

    private companion object {
        const val MAX_TEXT = 1024 * 1024
        const val PROPERTIES =
            """<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"""
        val defaultClient: OkHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES).build()
    }
}
