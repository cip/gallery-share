package at.cip.galleryshare.data

import at.cip.galleryshare.domain.Invitation
import at.cip.galleryshare.domain.PathSafety
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.URI
import java.net.UnknownHostException
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** Configured photo folders and the separate share folder. The two never overlap. */
class ShareFolders(settings: NextcloudSettings) {
    val sources = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
    val destination = settings.shareDirectory
    private val safety: PathSafety

    init {
        require(sources.isNotEmpty())
        require((sources + destination).all { SecureConnectionStore.isValidSourceDirectory(it) && it == nfc(it) })
        // Some storage backends ignore case, so reject overlaps that differ only by case.
        PathSafety(sources.map(String::lowercase), destination.lowercase())
        safety = PathSafety(sources, destination)
    }

    /** Accepts a file at any depth below a photo folder. */
    fun sourceFile(path: String): String = safety.requireSource(path)

    val readme: String get() = safety.requireShareChild("$destination/$README")
    val marker: String get() = safety.requireShareChild("$destination/$MARKER")

    /** The share folder after its parent folders. */
    fun destinationSteps(): List<String> =
        destination.drop(1).split('/').runningFold("") { path, name -> "$path/$name" }.drop(1)

    /**
     * [folder] is a random app folder, optionally followed by the titled folder that recipients see.
     * Shares from earlier versions have no titled folder.
     */
    fun shareFolder(folder: String): String {
        val title = folder.substringAfter('/', "")
        require(FOLDER.matches(appFolder(folder)))
        require('/' !in folder || title.isNotEmpty() && title == Invitation.cleanTitle(title))
        return safety.requireShareChild("$destination/$folder")
    }

    fun shareFile(folder: String, name: String): String =
        safety.requireShareChild(requireNotNull(PhotoReadOnlyMatcher.candidate(shareFolder(folder), nfc(name))))

    companion object {
        const val README = "Readme.md"
        /** The random folder that proves ownership. */
        fun appFolder(folder: String) = folder.substringBefore('/')
        private const val MARKER = ".gallery-share.json"

        /** Whether this app could have put [name] into the share folder. */
        fun isOwn(name: String, folder: Boolean) = if (folder) FOLDER.matches(name) else name == README
        private val FOLDER = Regex("Photos \\d{4}-\\d{2}-\\d{2} [0-9a-f]{16}")
        fun nfc(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFC)
    }
}

enum class ShareFailure {
    SETUP, OFFLINE, CERTIFICATE, NOT_NEXTCLOUD, UNAVAILABLE, SIGN_IN, DENIED,
    EMPTY, LIMIT, SOURCE_MISSING, SOURCE_FOLDER, TOO_MANY_MATCHES, DESTINATION_MISSING, DESTINATION_FOREIGN, NO_SPACE, SOURCE_CHANGED, INCOMPLETE,
    LINK_DENIED, DURATION, NOT_PUBLIC, NETWORK, CANCELLED
}

/** [detail] holds only the request method and a status or error type, never addresses or names. */
class ShareStopped(val reason: ShareFailure, val detail: String = "") : Exception(reason.name)

internal fun failureDetail(error: Exception): String = (error as? ShareStopped)?.detail.orEmpty()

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
 * into it without overwriting, and create a read-only link. DELETE is limited to such links and
 * folders, never the share folder itself or a photo folder. The only uploads are a Readme and marker
 * in the share folder and a Readme next to the copies. It never uploads photos or videos and has no MOVE.
 */
class ShareClient(private val settings: NextcloudSettings, private val http: OkHttpClient = defaultClient) {
    // Setup checks also run without test folders. Every write goes through this policy.
    private val folders by lazy { ShareFolders(settings) }
    private val userId by lazy { send(NextcloudAccount.request(settings), read = NextcloudAccount::parse) }
    /** Some servers answer only after a large video is copied completely. */
    private val copyHttp by lazy { http.newBuilder().readTimeout(15, TimeUnit.MINUTES).callTimeout(15, TimeUnit.MINUTES).build() }
    @Volatile private var active: Call? = null
    @Volatile var cancelled = false
        private set

    sealed interface Source {
        data class Verified(val path: String, val etag: String) : Source
        data object Missing : Source
        data object Different : Source
        data class Ambiguous(val paths: List<String>) : Source
    }

    /** [subfolders] is false if the server does not support searching below the photo folders. */
    data class Lookup(val sources: Map<LinkPublisher.Photo, Source>, val subfolders: Boolean)

    fun cancel() {
        cancelled = true
        active?.cancel()
    }

    /**
     * Matches by filename and exact size anywhere below the photo folders, using metadata only.
     * The ETag pins the observed version, so a file that changes before COPY is rejected.
     */
    fun findSources(photos: List<LinkPublisher.Photo>): Lookup {
        val found = mutableMapOf<String, Entry>()
        var subfolders = true
        for (root in folders.sources) for (names in photos.map { ShareFolders.nfc(it.name) }.distinct().chunked(SEARCH_NAMES)) {
            val base = davPath(root)
            val hits = search(root, names) ?: names.flatMap { name ->
                subfolders = false
                val path = requireNotNull(PhotoReadOnlyMatcher.candidate(root, name))
                query(path, 0).orEmpty().filter { it.path == davPath(path) }
            }
            // Nested photo folders can report the same file twice.
            for (hit in hits) if (hit.size != FOLDER_SIZE) found[root + hit.path.removePrefix(base)] = hit
        }
        val byName = found.entries.groupBy { ShareFolders.nfc(it.key.substringAfterLast('/')) }
        return Lookup(photos.associateWith { photo ->
            val named = byName[ShareFolders.nfc(photo.name)].orEmpty()
            val same = named.filter { it.value.size == photo.size }
            when {
                named.isEmpty() -> Source.Missing
                same.isEmpty() -> Source.Different
                same.size > 1 -> Source.Ambiguous(same.map { it.key }.sorted())
                else -> verified(same.single().key, same.single().value.etag)
            }
        }, subfolders)
    }

    private fun verified(path: String, etag: String?): Source {
        if (etag == null || !etag.matches(Regex("\"[^\"]+\""))) throw ShareStopped(ShareFailure.NETWORK)
        // Paths with these characters are never sent, because servers could decode them differently.
        if ('%' in path || '\\' in path) throw ShareStopped(ShareFailure.SOURCE_FOLDER)
        return Source.Verified(folders.sourceFile(path), etag)
    }

    /** Whether the server can search below [root]. Changes nothing. */
    fun canSearch(root: String): Boolean = search(root, listOf("gallery-share-check.jpg")) != null

    /** Files with one of [names] at any depth below [root], or null if the server does not support this. */
    private fun search(root: String, names: List<String>): List<Entry>? {
        fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val conditions = names.joinToString("") {
            "<d:eq><d:prop><d:displayname/></d:prop><d:literal>${escape(it)}</d:literal></d:eq>"
        }
        // The server takes this path literally, without URL decoding.
        val body = """<?xml version="1.0" encoding="UTF-8"?><d:searchrequest xmlns:d="DAV:"><d:basicsearch>""" +
            "<d:select>$PROPS</d:select><d:from><d:scope><d:href>${escape("/files/$userId$root")}</d:href>" +
            "<d:depth>infinity</d:depth></d:scope></d:from><d:where><d:or>$conditions</d:or></d:where><d:orderby/>" +
            "<d:limit><d:nresults>$SEARCH_RESULTS</d:nresults></d:limit></d:basicsearch></d:searchrequest>"
        val request = Request.Builder().url(settings.server.trim().trimEnd('/') + "/remote.php/dav/")
            .header("Authorization", address(root).second)
            .method("SEARCH", body.toRequestBody("text/xml; charset=utf-8".toMediaType())).build()
        val base = davPath(root)
        return send(request) { response ->
            if (response.code in listOf(400, 403, 405, 501)) return@send null
            if (response.code == 404) throw ShareStopped(ShareFailure.SOURCE_MISSING)
            val entries = entries(response)
            // A full page may hide further matches.
            if (entries.size >= SEARCH_RESULTS) throw ShareStopped(ShareFailure.TOO_MANY_MATCHES)
            require(entries.all { it.path.startsWith("$base/") })
            // Databases may compare names without case.
            entries.filter { ShareFolders.nfc(it.path.substringAfterLast('/')) in names }
        }
    }

    sealed interface Destination {
        data object Missing : Destination
        /** Carries this app's marker file. */
        data object Owned : Destination
        /** No marker, but nothing except this app's folders and Readme. */
        data object Unmarked : Destination
        data class Foreign(val names: List<String>) : Destination
    }

    fun destination(): Destination {
        val marked = send(dav(folders.marker).get().build()) {
            if (it.code == 404) return@send false
            expect(it, 200)
            val content = it.text()
            runCatching { JSONObject(content).getString("app") == APP }.getOrDefault(false)
        }
        if (marked) return Destination.Owned
        val entries = propfind(folders.destination, 1) ?: return Destination.Missing
        val others = entries.filterNot { (name, size) -> ShareFolders.isOwn(name, size == FOLDER_SIZE) }.keys.sorted()
        return if (others.isEmpty()) Destination.Unmarked else Destination.Foreign(others)
    }

    fun requireDestination() = when (destination()) {
        Destination.Missing -> throw ShareStopped(ShareFailure.DESTINATION_MISSING)
        is Destination.Foreign -> throw ShareStopped(ShareFailure.DESTINATION_FOREIGN)
        Destination.Owned, Destination.Unmarked -> Unit
    }

    fun requireSourceFolders() {
        if (!folders.sources.all(::folderExists)) throw ShareStopped(ShareFailure.SOURCE_MISSING)
    }

    fun signIn() {
        userId
    }

    fun folderExists(path: String): Boolean = propfind(path, 0) != null

    /** Names and sizes in an app folder, or null if it does not exist. Subfolders have size -1. */
    fun list(folder: String): Map<String, Long>? = propfind(folders.shareFolder(folder), 1)

    /** Creates the configured share folder and any missing parent. Existing folders stay as they are. */
    fun createDestination() {
        if (folderExists(folders.destination)) return
        for (path in folders.destinationSteps()) {
            if (!folderExists(path)) send(dav(path).method("MKCOL", null).build()) { expect(it, 201) }
        }
    }

    /** Marks the folder for this app. Contains no links, names or account data. */
    fun writeMarker() {
        val created = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        putNew(folders.marker, "application/json",
            """{"app": "$APP", "format": 1, "created": "$created", "url": "$PROJECT"}""" + "\n")
    }

    /** Explains the share folder to people browsing Nextcloud. */
    fun writeReadme(text: String) = putNew(folders.readme, "text/markdown; charset=utf-8", text)

    /** Never replaces an existing file. */
    private fun putNew(path: String, type: String, text: String) {
        val body = text.toByteArray().toRequestBody(type.toMediaType())
        send(dav(path).header("If-None-Match", "*").put(body).build()) { if (it.code != 412) expect(it, 201) }
    }

    /** Creates the app folder and the titled folder in it. An interrupted attempt can be repeated. */
    fun createFolder(folder: String) {
        for (step in listOf(ShareFolders.appFolder(folder), folder).distinct()) {
            val path = folders.shareFolder(step)
            if (step == folder || !folderExists(path)) send(dav(path).method("MKCOL", null).build()) { expect(it, 201) }
        }
    }

    /** Puts instructions for recipients next to the copies. */
    fun writeNote(folder: String, text: String) =
        putNew(folders.shareFile(folder, ShareFolders.README), "text/markdown; charset=utf-8", text)

    fun copy(source: Source.Verified, folder: String) {
        val target = address(folders.shareFile(folder, source.path.substringAfterLast('/'))).first
        val request = dav(folders.sourceFile(source.path)).method("COPY", null)
            .header("Destination", target.toString())
            .header("Overwrite", "F")
            .header("If-Match", source.etag)
            .build()
        send(request, copyHttp) {
            if (it.code == 412 || it.code == 404) throw ShareStopped(ShareFailure.SOURCE_CHANGED)
            expect(it, 201)
        }
    }

    /** Returns an existing read-only link. A link with other permissions or a password is never offered. */
    fun findLink(folder: String): PublicLink? {
        val path = folders.shareFolder(folder)
        val link = links(folder).minByOrNull { it.getString("id").toLong() } ?: return null
        val permissions = link.getInt("permissions")
        val address = link.getString("url")
        // Servers may add the reshare bit (16) to a read-only link.
        if (link.getString("path") != path || permissions and 1 == 0 || permissions and (2 or 4 or 8) != 0 ||
            !link.isNull("password") || link.optInt("hide_download") != 0 ||
            runCatching { address.toHttpUrl().isHttps }.getOrDefault(false).not()
        ) throw ShareStopped(ShareFailure.NOT_PUBLIC)
        return PublicLink(address, if (link.isNull("expiration")) null else link.getString("expiration").take(10))
    }

    /** Public links of one app folder, or of the whole account. */
    private fun links(folder: String?): List<JSONObject> {
        val url = ocs().apply { if (folder != null) addQueryParameter("path", folders.shareFolder(folder)) }.build()
        val json = send(authorized(url).header("OCS-APIRequest", "true").get().build(), read = ::ocsResult)
        val shares = json.getJSONArray("data")
        return (0 until shares.length()).map(shares::getJSONObject).filter { it.getInt("share_type") == 3 }
    }

    /** Revokes every public link of an app folder and confirms that none is left. */
    fun removeLinks(folder: String) {
        val path = folders.shareFolder(folder)
        for (link in links(folder)) {
            if (link.getString("path") != path) throw ShareStopped(ShareFailure.NETWORK)
            revoke(link)
        }
        if (links(folder).isNotEmpty()) throw ShareStopped(ShareFailure.INCOMPLETE)
    }

    /**
     * Links follow a folder that was moved or renamed in Nextcloud. They are recognized by the random
     * folder name or by the recorded address.
     */
    private fun movedLinks(folder: String, url: String?) = links(null).filter {
        ShareFolders.appFolder(folder) in it.getString("path").split('/') || url != null && it.getString("url") == url
    }

    fun hasMovedLink(folder: String, url: String?) = movedLinks(folder, url).isNotEmpty()

    fun removeMovedLinks(folder: String, url: String?) {
        movedLinks(folder, url).forEach(::revoke)
        if (hasMovedLink(folder, url)) throw ShareStopped(ShareFailure.INCOMPLETE)
    }

    private fun revoke(link: JSONObject) {
        val id = link.getString("id")
        if (!id.matches(Regex("\\d+"))) throw ShareStopped(ShareFailure.NETWORK)
        send(authorized(ocs().addPathSegment(id).build()).header("OCS-APIRequest", "true").delete().build(), read = ::ocsResult)
    }

    /** Deletes the whole app folder of a share. */
    fun deleteFolder(folder: String) = send(dav(folders.shareFolder(ShareFolders.appFolder(folder))).delete().build()) { expect(it, 204) }

    /**
     * [until] is the last full day online. Servers may end a link at the start of its expiration date,
     * so the following day is requested.
     */
    fun createLink(folder: String, until: LocalDate?) {
        val form = FormBody.Builder().add("path", folders.shareFolder(folder)).add("shareType", "3")
            .add("permissions", "1").add("publicUpload", "false")
            .apply { if (until != null) add("expireDate", until.plusDays(1).toString()) }.build()
        send(authorized(ocs().build()).header("OCS-APIRequest", "true").post(form).build(), read = ::ocsResult)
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

    /** Children of a folder, or null if it does not exist. */
    private fun propfind(path: String, depth: Int): Map<String, Long>? {
        val entries = query(path, depth) ?: return null
        val base = davPath(path)
        require(entries.single { it.path == base }.size == FOLDER_SIZE)
        return entries.filter { it.path != base }.associate {
            val name = it.path.removePrefix("$base/")
            require(it.path.startsWith("$base/") && '/' !in name)
            ShareFolders.nfc(name) to it.size
        }
    }

    private data class Entry(val path: String, val size: Long, val etag: String?)

    private fun davPath(path: String) = URI(address(path).first.encodedPath).path.trimEnd('/')

    private fun query(path: String, depth: Int): List<Entry>? {
        val body = PROPERTIES.toRequestBody("application/xml; charset=utf-8".toMediaType())
        val request = dav(path).method("PROPFIND", body).header("Depth", depth.toString()).build()
        return send(request) { response ->
            if (response.code == 404) return@send null
            entries(response)
        }
    }

    private fun entries(response: Response): List<Entry> {
        expect(response, 207)
        val entries = davRoot(response.text(), 20_000).davChildren("response").map { item ->
            val href = item.davChildren("href").single().textContent.trim()
            require(href.startsWith("/") && !href.startsWith("//") && !href.contains("%2f", ignoreCase = true))
            val properties = item.davChildren("propstat").single {
                it.davChildren("status").single().textContent.trim().split(' ').getOrNull(1) == "200"
            }.davChildren("prop").single()
            val folder = properties.davChildren("resourcetype").single().davChildren("collection").isNotEmpty()
            Entry(
                URI(href).path.trimEnd('/'),
                if (folder) FOLDER_SIZE else properties.davChildren("getcontentlength").single().textContent.trim().toLong(),
                properties.davChildren("getetag").singleOrNull()?.textContent?.trim()
            )
        }
        require(entries.map(Entry::path).distinct().size == entries.size)
        return entries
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

    private fun <T> send(request: Request, http: OkHttpClient = this.http, read: (Response) -> T): T {
        var status = ""
        fun attempt(): T {
            val call = http.newCall(request)
            active = call
            try {
                if (cancelled) throw ShareStopped(ShareFailure.CANCELLED)
                return call.execute().use {
                    status = "HTTP ${it.code}"
                    read(it)
                }
            } finally {
                active = null
            }
        }
        return try {
            try {
                attempt()
            } catch (error: IOException) {
                // The server may have closed a kept connection. Only repeat requests that change nothing.
                if (request.method !in READS || cancelled || error is InterruptedIOException) throw error
                attempt()
            }
        } catch (error: Exception) {
            if (shareFailure(error) != ShareFailure.NETWORK) throw error
            val type = error.javaClass.simpleName.takeIf { error !is ShareStopped }
            throw ShareStopped(ShareFailure.NETWORK, listOfNotNull(request.method, status.ifEmpty { null }, type).joinToString(", "))
        }
    }

    private fun Response.text(): String {
        val bytes = peekBody(MAX_TEXT + 1L).bytes()
        require(bytes.size <= MAX_TEXT)
        return bytes.decodeToString(throwOnInvalidSequence = true)
    }

    internal companion object {
        private val READS = setOf("GET", "PROPFIND", "SEARCH")
        private const val APP = "gallery-share"
        private const val PROJECT = "https://github.com/cip/gallery-share"
        private const val FOLDER_SIZE = -1L
        private const val MAX_TEXT = 1024 * 1024
        /** Nextcloud allows 100 conditions and returns 100 results unless a limit is given. */
        private const val SEARCH_NAMES = 25
        private const val SEARCH_RESULTS = 500
        private const val PROPS = "<d:prop><d:resourcetype/><d:getcontentlength/><d:getetag/></d:prop>"
        private const val PROPERTIES = """<d:propfind xmlns:d="DAV:">$PROPS</d:propfind>"""
        val defaultClient: OkHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            // Writes are never repeated blindly, so do not start them on a connection that may be closed.
            .connectionPool(ConnectionPool(2, 2, TimeUnit.SECONDS))
            .retryOnConnectionFailure(false).readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES).build()
    }
}
