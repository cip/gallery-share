package at.cip.galleryshare.data

import at.cip.galleryshare.data.LinkPublisher.Outcome
import at.cip.galleryshare.domain.Invitation
import at.cip.galleryshare.domain.Language
import at.cip.galleryshare.domain.MediaCount
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Random

/** Stateful provider model. It checks the safety invariants on every request it receives. */
private class FakeNextcloud(names: List<String>) : Interceptor {
    val sources = names.associate { "/Test/Photos/$it" to "content ${it.hashCode()}" }.toMutableMap()
    val folders = mutableSetOf("/Test/Shares", "/Test/Photos")
    val copies = mutableMapOf<String, String>()
    val links = mutableListOf<JSONObject>()
    val log = mutableListOf<String>()
    var expected = names.toSet()
    /** The server answers a COPY only after this time, for example for a large video. */
    var copyDuration = java.time.Duration.ZERO
    private var linkCount = 0
    var reportedPermissions = 17
    var publicStatus = 200
    var maxExpiration: String? = null
    var searchStatus = 207
    var creatable = emptySet<String>()
    /** Files directly in a share folder, such as the marker. */
    val rootFiles = mutableMapOf<String, String>()
    var beforeCopy: () -> Unit = {}

    enum class Fault { NONE, DROP_REQUEST, DROP_RESPONSE, SERVER_ERROR, UNAVAILABLE }
    var fault: (Request) -> Fault = { Fault.NONE }

    private fun etag(content: String) = "\"${content.hashCode()}\""
    private fun path(encoded: String) = URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8")
        .removePrefix("/nc/remote.php/dav/files/user")
    fun files(folder: String) = copies.filterKeys { it.substringBeforeLast('/') == folder }.mapKeys { it.key.substringAfterLast('/') }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        log.add(request.method)
        val fault = fault(request)
        if (request.method == "COPY" && copyDuration > minOf(java.time.Duration.ofMillis(chain.readTimeoutMillis().toLong()),
                java.time.Duration.ofNanos(chain.call().timeout().timeoutNanos()))) throw java.net.SocketTimeoutException("timeout")
        if (fault == Fault.DROP_REQUEST) throw IOException("request lost")
        val (code, body, etag) = when (fault) {
            Fault.SERVER_ERROR -> Triple(500, "", null)
            Fault.UNAVAILABLE -> Triple(503, "", null)
            else -> handle(request)
        }
        if (fault == Fault.DROP_RESPONSE) throw IOException("response lost")
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .apply { if (etag != null) header("ETag", etag) }.body(body.toResponseBody()).build()
    }

    private fun handle(request: Request): Triple<Int, String, String?> {
        val url = request.url.encodedPath
        if (url.startsWith("/nc/s/")) {
            assertNull(request.header("Authorization"))
            assertEquals("GET", request.method)
            return Triple(publicStatus, "page", null)
        }
        assertNotNull(request.header("Authorization"))
        if (url == "/nc/ocs/v2.php/cloud/user") return Triple(200, """{"ocs":{"data":{"id":"user"}}}""", null)
        if (url.startsWith("/nc/ocs/")) return Triple(200, ocs(request), null)
        if (request.method == "SEARCH") return search(request)
        val path = path(url)
        return when (request.method) {
            "PROPFIND" -> if (path in sources) Triple(207, multistatus(entry(path, sources[path])), null)
                else if (path in folders) Triple(207, listing(path, request.header("Depth")!!), null)
                else Triple(404, "", null)
            "MKCOL" -> {
                assertTrue(path, path.matches(Regex("/Test/Shares/Photos [^/]+(/Oma 80)?")) || path in creatable)
                if (path.substringBeforeLast('/').let { it.isNotEmpty() && it !in folders }) return Triple(409, "", null)
                if (folders.add(path)) Triple(201, "", null) else Triple(405, "", null)
            }
            "COPY" -> {
                beforeCopy()
                assertEquals("F", request.header("Overwrite"))
                val target = path(java.net.URI(request.header("Destination")!!).rawPath)
                val folder = target.substringBeforeLast('/')
                assertTrue(folder, folder.matches(Regex("/Test/Shares/Photos [^/]+/Oma 80")) && folder in folders)
                assertTrue("write below a published link", links.none { it.getString("path") == folder })
                val content = sources[path] ?: return Triple(404, "", null)
                if (request.header("If-Match") != etag(content) || target in copies) return Triple(412, "", null)
                copies[target] = content
                Triple(201, "", null)
            }
            "PUT" -> {
                assertTrue(path, path.substringAfterLast('/') in listOf("Readme.md", ".gallery-share.json"))
                assertEquals("*", request.header("If-None-Match"))
                if (path.substringBeforeLast('/') !in folders) return Triple(409, "", null)
                if (path in rootFiles || path in copies) return Triple(412, "", null)
                assertTrue("write below a published link", links.none { it.getString("path") == path.substringBeforeLast('/') })
                val text = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                if (path.endsWith("/Oma 80/Readme.md")) copies[path] = text else rootFiles[path] = text
                Triple(201, "", null)
            }
            "GET" -> rootFiles[path]?.let { Triple(200, it, null) } ?: Triple(404, "", null)
            "DELETE" -> {
                assertTrue(path, path.matches(Regex("/Test/Shares/Photos [^/]+")))
                assertTrue("deleted below a live link", links.none { it.getString("path").startsWith(path) })
                if (!folders.removeAll { it == path || it.startsWith("$path/") }) Triple(404, "", null) else {
                    copies.keys.removeAll { it.startsWith("$path/") }
                    Triple(204, "", null)
                }
            }
            else -> throw AssertionError("Forbidden method ${request.method}")
        }
    }

    private fun search(request: Request): Triple<Int, String, String?> {
        assertEquals("/nc/remote.php/dav/", request.url.encodedPath)
        if (searchStatus != 207) return Triple(searchStatus, "", null)
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        fun values(tag: String) = Regex("<d:$tag>([^<]*)</d:$tag>").findAll(body).map { it.groupValues[1].replace("&amp;", "&") }.toList()
        val root = values("href").single().removePrefix("/files/user")
        val names = values("literal")
        assertTrue(names.size <= 100)
        if (root !in folders) return Triple(404, "", null)
        // Like some databases, ignore case.
        val hits = (sources + copies).filterKeys { path ->
            path.startsWith("$root/") && names.any { it.equals(path.substringAfterLast('/'), ignoreCase = true) }
        }.entries.take(values("nresults").single().toInt())
        return Triple(207, multistatus(hits.joinToString("") { entry(it.key, it.value) }), null)
    }

    private fun ocs(request: Request): String {
        assertEquals("true", request.header("OCS-APIRequest"))
        val data: Any = if (request.method == "GET") {
            val path = request.url.queryParameter("path")
            JSONArray(links.filter { path == null || it.getString("path") == path })
        } else if (request.method == "DELETE") {
            assertTrue(links.removeAll { it.getString("id") == request.url.pathSegments.last() })
            JSONArray()
        } else {
            assertEquals("POST", request.method)
            val form = Buffer().also { request.body!!.writeTo(it) }.readUtf8().split('&')
                .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            assertEquals("3", form["shareType"])
            assertEquals("1", form["permissions"])
            val folder = form.getValue("path")
            assertEquals("partial set published", expected + "Readme.md", files(folder).keys)
            JSONObject().put("id", "${++linkCount}").put("share_type", 3).put("path", folder)
                .put("permissions", reportedPermissions).put("password", JSONObject.NULL).put("hide_download", 0)
                .put("expiration", form["expireDate"]?.let { maxExpiration ?: it }?.plus(" 00:00:00") ?: JSONObject.NULL).put("url", "https://example.org/nc/s/token$linkCount")
                .also(links::add)
        }
        return JSONObject().put("ocs", JSONObject().put("meta", JSONObject().put("statuscode", 200)).put("data", data)).toString()
    }

    private fun entry(path: String, content: String?): String {
        val href = "/nc/remote.php/dav/files/user" + path.split('/')
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val type = if (content == null) "<d:resourcetype><d:collection/></d:resourcetype>" else
            "<d:resourcetype/><d:getcontentlength>${content.toByteArray().size}</d:getcontentlength>" +
                "<d:getetag>${etag(content).replace("\"", "&quot;")}</d:getetag>"
        return "<d:response><d:href>$href</d:href><d:propstat><d:prop>$type</d:prop>" +
            "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
    }

    private fun multistatus(entries: String) = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">$entries</d:multistatus>"""

    private fun listing(folder: String, depth: String) = multistatus(entry(folder, null) +
        if (depth == "0") "" else ((copies + rootFiles).filterKeys { it.substringBeforeLast('/') == folder }.entries
            .joinToString("") { entry(it.key, it.value) } +
            folders.filter { it.substringBeforeLast('/') == folder }.joinToString("") { entry(it, null) }))
}

class LinkPublisherTest {
    private val settings = NextcloudSettings("https://example.org/nc", "person@example.org", "secret", "/Test/Photos", "/Test/Shares")
    private val names = listOf("a b.jpg", "party+1.jpg", "Ömä #2.jpg")
    private val cloud = FakeNextcloud(names)
    private val jobs = mutableMapOf<String, String>()
    private val journal = object : LinkJournal {
        override fun read(id: String) = jobs[id]
        override fun write(id: String, value: String) { jobs[id] = value }
        override fun ids() = jobs.keys.toList()
        override fun remove(id: String) { jobs.remove(id) }
    }
    private var folderCount = 0
    private val photos = photos(cloud)

    private fun photos(cloud: FakeNextcloud) = cloud.sources.map { (path, content) ->
        LinkPublisher.Photo(path.substringAfterLast('/'), content.length.toLong())
    }

    private fun publisher(cloud: FakeNextcloud = this.cloud, settings: NextcloudSettings = this.settings,
                          http: OkHttpClient = OkHttpClient()) = LinkPublisher(
        settings, journal, http.newBuilder().followRedirects(false).addInterceptor(cloud).build()
    ) { "Photos 2026-12-27 %016x".format(++folderCount) }

    private val invitation = Invitation("Oma 80", LocalDate.of(2027, 1, 27), listOf(Language.GERMAN, Language.SPANISH))
    private fun LinkPublisher.publish(photos: List<LinkPublisher.Photo>) = publish(photos, invitation)
    private fun photosIn(folder: String) = cloud.files(folder).keys - "Readme.md"

    private fun manager(cloud: FakeNextcloud = this.cloud, settings: NextcloudSettings = this.settings) =
        ShareManager(settings, journal, OkHttpClient.Builder().followRedirects(false).addInterceptor(cloud).build())

    private fun failure(outcome: Outcome) = (outcome as Outcome.Failed).reason

    @Test fun createsOneLinkAndRepeatedTapsReuseIt() {
        val first = publisher().publish(photos) as Outcome.Shared
        assertEquals(3, first.count)
        assertEquals("https://example.org/nc/s/token1", first.link.url)
        cloud.log.clear()
        assertEquals(first, publisher().publish(photos.reversed()))
        assertEquals(listOf("GET", "PROPFIND", "GET", "GET"), cloud.log)
        assertEquals(1, cloud.links.size)
    }

    private fun check(settings: NextcloudSettings = this.settings, handler: Interceptor = cloud) =
        SetupCheck(settings, ShareClient(settings, OkHttpClient.Builder().addInterceptor(handler).build())).run()

    @Test fun setupCheckNamesMissingFoldersWithoutChangingAnything() {
        val both = settings.copy(sourceDirectory = "/Test/Photos\n/Camera")
        assertEquals(SetupCheck.Result.MissingFolders(listOf("/Camera")), check(both))
        assertEquals(ShareFailure.SOURCE_MISSING, failure(publisher(settings = both).publish(photos)))
        cloud.folders.add("/Camera")
        assertEquals(SetupCheck.Result.Ready(3, true, ShareClient.Destination.Unmarked), check(both))
        assertEquals(SetupCheck.Result.Ready(1, true), check(settings.copy(shareDirectory = "")))
        cloud.searchStatus = 405
        assertEquals(SetupCheck.Result.Ready(2, false, ShareClient.Destination.Unmarked), check())
        assertTrue(cloud.log.none { it in listOf("MKCOL", "COPY", "POST") })
    }

    private fun setup(settings: NextcloudSettings) =
        SetupCheck(settings, ShareClient(settings, OkHttpClient.Builder().addInterceptor(cloud).build()))

    @Test fun shareFolderIsCreatedMarkedAndRecognized() {
        val target = settings.copy(shareDirectory = "/New/Gallery Share")
        assertEquals(SetupCheck.Result.MissingFolders(listOf("/New/Gallery Share")), setup(target).run())
        cloud.creatable = setOf("/New", "/New/Gallery Share")
        cloud.fault = { if (it.url.encodedPath.endsWith("Readme.md")) FakeNextcloud.Fault.SERVER_ERROR else FakeNextcloud.Fault.NONE }
        assertEquals(SetupCheck.Creation.Created(readme = false), setup(target).prepareShareFolder("text"))
        cloud.fault = { FakeNextcloud.Fault.NONE }
        assertEquals(SetupCheck.Creation.Created(readme = true), setup(target).prepareShareFolder("text"))
        assertEquals(SetupCheck.Creation.Created(readme = true), setup(target).prepareShareFolder("other"))
        assertEquals("text", cloud.rootFiles["/New/Gallery Share/Readme.md"])
        val marker = JSONObject(cloud.rootFiles.getValue("/New/Gallery Share/.gallery-share.json"))
        assertEquals(setOf("app", "format", "created", "url"), marker.keySet())
        java.time.Instant.parse(marker.getString("created"))
        assertEquals(2, cloud.log.count { it == "MKCOL" })
        assertEquals(SetupCheck.Result.Ready(2, true, ShareClient.Destination.Owned), setup(target).run())
        cloud.log.clear()
        assertEquals(SetupCheck.Creation.Failed(ShareFailure.SETUP, ""),
            setup(settings.copy(shareDirectory = "/Test/Photos/New")).prepareShareFolder("text"))
        assertTrue(cloud.log.none { it in listOf("MKCOL", "PUT") })
    }

    @Test fun foldersWithOtherContentNeedConfirmation() {
        // Shares from earlier previews have no marker, but contain only app folders.
        assertTrue(publisher().publish(photos) is Outcome.Shared)
        assertEquals(ShareClient.Destination.Unmarked, (setup(settings).run() as SetupCheck.Result.Ready).destination)
        cloud.rootFiles["/Test/Shares/taxes.pdf"] = "private"
        cloud.folders.add("/Test/Shares/Album")
        assertEquals(ShareClient.Destination.Foreign(listOf("Album", "taxes.pdf")),
            (setup(settings).run() as SetupCheck.Result.Ready).destination)
        jobs.clear()
        cloud.log.clear()
        assertEquals(ShareFailure.DESTINATION_FOREIGN, failure(publisher().publish(photos)))
        assertTrue(cloud.log.none { it in listOf("MKCOL", "COPY", "POST", "PUT") })
        assertEquals(SetupCheck.Creation.Created(readme = true), setup(settings).prepareShareFolder("text"))
        assertTrue(publisher().publish(photos) is Outcome.Shared)
        assertEquals("private", cloud.rootFiles["/Test/Shares/taxes.pdf"])
        // A marker of something else does not count.
        cloud.rootFiles["/Test/Shares/.gallery-share.json"] = "{}"
        assertTrue((setup(settings).run() as SetupCheck.Result.Ready).destination is ShareClient.Destination.Foreign)
    }

    /** Moves the fixture photos into month folders below one configured folder. */
    private fun useMonthFolders() {
        val contents = cloud.sources.values.toList()
        cloud.sources.clear()
        names.forEachIndexed { index, name -> cloud.sources["/Test/Photos/2026/2026-${10 + index}/$name"] = contents[index] }
    }

    @Test fun photosInMonthFoldersAreFoundWithoutChangingTheSettings() {
        useMonthFolders()
        cloud.sources["/Test/Photos/2025/A B.JPG"] = "other name on case-insensitive databases"
        cloud.sources["/Test/Photos/2025/a b.jpg"] = "same name, other size"
        val before = cloud.sources.toMap()
        // Overlapping photo folders must not turn one file into two.
        val nested = settings.copy(sourceDirectory = "/Test/Photos\n/Test/Photos/2026")
        cloud.folders.add("/Test/Photos/2026")
        assertTrue(publisher(settings = nested).publish(photos) is Outcome.Shared)
        assertEquals(names.toSet(), photosIn(cloud.links.single().getString("path")))
        assertEquals(before, cloud.sources)
    }

    @Test fun identicalNameAndSizeInTwoFoldersStopsWithBothPaths() {
        useMonthFolders()
        cloud.sources["/Test/Photos/Album/a b.jpg"] = cloud.sources.getValue("/Test/Photos/2026/2026-10/a b.jpg")
        assertEquals(Outcome.Unresolved(ambiguous = listOf("/Test/Photos/2026/2026-10/a b.jpg", "/Test/Photos/Album/a b.jpg")),
            publisher().publish(photos))
        assertTrue(cloud.log.none { it in listOf("MKCOL", "COPY", "POST") })
    }

    @Test fun withoutServerSearchOnlyTheEnteredFoldersAreUsed() {
        cloud.searchStatus = 405
        assertTrue(publisher().publish(photos) is Outcome.Shared)
        jobs.clear()
        useMonthFolders()
        assertEquals(Outcome.Unresolved(missing = photos.map { it.name }, subfolders = false), publisher().publish(photos))
    }

    @Test fun truncatedSearchAndUnsupportedFolderNamesStop() {
        useMonthFolders()
        val content = cloud.sources.remove("/Test/Photos/2026/2026-10/a b.jpg")!!
        cloud.sources["/Test/Photos/100% best/a b.jpg"] = content
        assertEquals(ShareFailure.SOURCE_FOLDER, failure(publisher().publish(photos)))
        repeat(500) { cloud.sources["/Test/Photos/$it/a b.jpg"] = content }
        assertEquals(ShareFailure.TOO_MANY_MATCHES, failure(publisher().publish(photos)))
        assertTrue(cloud.log.none { it in listOf("MKCOL", "COPY", "POST") })
    }

    @Test fun eachConnectionProblemHasItsOwnReason() {
        fun answer(code: Int, body: String = "") = Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
                .body(body.toResponseBody()).build()
        }
        val cases = listOf(
            answer(401) to ShareFailure.SIGN_IN, answer(403) to ShareFailure.DENIED,
            answer(404) to ShareFailure.NOT_NEXTCLOUD, answer(302) to ShareFailure.NOT_NEXTCLOUD,
            answer(200, "<html>") to ShareFailure.NOT_NEXTCLOUD, answer(429) to ShareFailure.UNAVAILABLE,
            answer(500) to ShareFailure.NETWORK,
            Interceptor { throw java.net.UnknownHostException() } to ShareFailure.OFFLINE,
            Interceptor { throw javax.net.ssl.SSLHandshakeException("test") } to ShareFailure.CERTIFICATE
        )
        for ((handler, reason) in cases) assertEquals(reason, (check(handler = handler) as SetupCheck.Result.Failed).reason)
    }

    @Test fun lostReadsAreRepeatedOnceButWritesNever() {
        var lost = 0
        cloud.fault = { if (it.method == "PROPFIND" && lost++ == 0) FakeNextcloud.Fault.DROP_REQUEST else FakeNextcloud.Fault.NONE }
        assertTrue(publisher().publish(photos) is Outcome.Shared)
        jobs.clear()
        cloud.log.clear()
        cloud.fault = { if (it.method == "COPY") FakeNextcloud.Fault.DROP_REQUEST else FakeNextcloud.Fault.NONE }
        assertEquals(Outcome.Failed(ShareFailure.NETWORK, "COPY, IOException"), publisher().publish(photos))
        assertEquals(1, cloud.log.count { it == "COPY" })
        cloud.fault = { if (it.method == "COPY") FakeNextcloud.Fault.SERVER_ERROR else FakeNextcloud.Fault.NONE }
        assertEquals(Outcome.Failed(ShareFailure.NETWORK, "COPY, HTTP 500"), publisher().publish(photos))
    }

    @Test fun missingFoldersAreNotReportedAsMissingPhotos() {
        cloud.folders.remove("/Test/Photos")
        assertEquals(ShareFailure.SOURCE_MISSING, failure(publisher().publish(photos)))
        cloud.folders.add("/Test/Photos")
        cloud.folders.remove("/Test/Shares")
        assertEquals(ShareFailure.DESTINATION_MISSING, failure(publisher().publish(photos)))
    }

    @Test fun removalRevokesLinkAndDeletesOnlyItsCopies() {
        val before = cloud.sources.toMap()
        publisher().publish(photos)
        publisher().publish(photos.take(2).also { cloud.expected = it.map(LinkPublisher.Photo::name).toSet() })
        val item = manager().overview().items.single { it.record.photos!!.size == 3 }
        assertEquals("https://example.org/nc/s/token1", (manager().link(item.id) as ShareManager.Result.Link).link.url)
        assertEquals(ShareManager.Result.Removed, manager().remove(item.id))
        assertEquals(listOf("2"), cloud.links.map { it.getString("id") })
        assertEquals(3, cloud.copies.size)
        assertEquals(before, cloud.sources)
        assertEquals(1, manager().overview().items.size)
        cloud.expected = names.toSet()
        assertEquals("https://example.org/nc/s/token3", (publisher().publish(photos) as Outcome.Shared).link.url)
    }

    @Test fun removalKeepsUnknownFilesButStillRevokesTheLink() {
        publisher().publish(photos)
        val folder = cloud.links.single().getString("path")
        cloud.copies["$folder/mine.jpg"] = "mine"
        val item = manager().overview().items.single()
        assertEquals(ShareManager.Result.FolderKept, manager().remove(item.id))
        assertTrue(cloud.links.isEmpty())
        assertEquals(5, cloud.files(folder).size)
        assertEquals(ShareManager.Result.NoLink, manager().link(item.id))
        cloud.copies.remove("$folder/mine.jpg")
        assertEquals(ShareManager.Result.Removed, manager().remove(item.id))
        assertTrue(jobs.isEmpty())
    }

    @Test fun removingSeveralKeepsTheOthersAndReportsEachResult() {
        val before = cloud.sources.toMap()
        for (count in 1..3) publisher().publish(photos.take(count).also { cloud.expected = it.map(LinkPublisher.Photo::name).toSet() })
        val (kept, changed, plain) = (1..3).map { count -> manager().overview().items.single { it.record.photos!!.size == count }.id }
        cloud.copies["/Test/Shares/${ShareRecord.decode(jobs.getValue(changed)).folder}/mine.jpg"] = "mine"
        val steps = mutableListOf<Int>()
        val results = manager().removeAll(listOf(changed, plain), steps::add)
        assertEquals(mapOf(changed to ShareManager.Result.FolderKept, plain to ShareManager.Result.Removed), results)
        assertEquals(listOf(0, 1), steps)
        assertEquals(setOf(kept, changed), jobs.keys)
        assertTrue(manager().link(kept) is ShareManager.Result.Link)
        assertEquals(before, cloud.sources)
    }

    @Test fun removingSeveralStopsWhenTheServerIsUnusable() {
        for (count in 1..3) publisher().publish(photos.take(count).also { cloud.expected = it.map(LinkPublisher.Photo::name).toSet() })
        val ids = manager().overview().items.map { it.id }
        cloud.fault = { FakeNextcloud.Fault.UNAVAILABLE }
        val results = manager().removeAll(ids)
        assertEquals(mapOf(ids.first() to ShareManager.Result.Failed(ShareFailure.UNAVAILABLE)), results)
        // Other errors concern one share only, so the rest is still tried.
        cloud.fault = { FakeNextcloud.Fault.SERVER_ERROR }
        assertEquals(ids, manager().removeAll(ids).keys.toList())
        assertEquals(3, jobs.size)
        cloud.fault = { FakeNextcloud.Fault.NONE }
        assertTrue(manager().removeAll(ids).values.all { it == ShareManager.Result.Removed })
        assertTrue(jobs.isEmpty() && cloud.links.isEmpty() && cloud.copies.isEmpty())
    }

    @Test fun linksOfMovedOrRenamedFoldersAreStillRevoked() {
        for (target in listOf<(String) -> String>({ "/Else/$it" }, { "/Test/Shares/Birthday" })) {
            publisher().publish(photos)
            val id = jobs.keys.single()
            val link = cloud.links.single()
            val old = link.getString("path")
            val moved = target(old.substringAfterLast('/'))
            cloud.folders.remove(old)
            cloud.folders.add(moved)
            cloud.files(old).forEach { (name, content) -> cloud.copies.remove("$old/$name"); cloud.copies["$moved/$name"] = content }
            link.put("path", moved)
            assertEquals(ShareManager.Result.Moved, manager().link(id))
            assertEquals(ShareManager.Result.MovedRevoked, manager().remove(id))
            assertTrue(cloud.links.isEmpty() && jobs.isEmpty())
            assertEquals(4, cloud.files(moved).size)
        }
    }

    @Test fun overviewSortsOldAndNewRecordsOfTheSameDay() {
        jobs["old"] = """{"folder":"Photos 2026-12-27 a","linkAttempted":true}"""
        jobs["new"] = ShareRecord("Photos 2026-12-27 b", true, mapOf("a.jpg" to 1L), 5L).encode()
        jobs["newer"] = ShareRecord("Photos 2026-12-27 c", true, mapOf("a.jpg" to 1L), 6_000_000_000L).encode()
        jobs["broken"] = "{}"
        val overview = manager().overview()
        assertEquals(listOf("newer", "new", "old"), overview.items.map { it.id })
        assertEquals(1, overview.hidden)
    }

    @Test fun olderRecordsAreRemovedOnlyWhileEveryCopyHasItsOriginal() {
        publisher().publish(photos)
        val id = jobs.keys.single()
        val record = ShareRecord.decode(jobs.getValue(id))
        // Earlier versions had neither a titled folder nor a Readme.
        val folder = "/Test/Shares/${record.folder}"
        val old = folder.substringBeforeLast('/')
        cloud.copies.remove("$folder/Readme.md")
        cloud.files(folder).forEach { (name, content) -> cloud.copies.remove("$folder/$name"); cloud.copies["$old/$name"] = content }
        cloud.folders.remove(folder)
        cloud.links.single().put("path", old)
        jobs[id] = """{"folder":"${old.substringAfterLast('/')}","linkAttempted":true}"""
        val original = cloud.sources.remove("/Test/Photos/a b.jpg")!!
        assertEquals(ShareManager.Result.FolderKept, manager().remove(id))
        assertEquals(3, cloud.copies.size)
        cloud.sources["/Test/Photos/a b.jpg"] = original
        assertEquals(ShareManager.Result.Removed, manager().remove(id))
    }

    @Test fun otherAccountsAndUnsafeFoldersAreNeverTouched() {
        publisher().publish(photos)
        val id = jobs.keys.single()
        cloud.log.clear()
        val other = settings.copy(username = "other")
        assertEquals(ShareManager.Overview(emptyList(), 1), manager(settings = other).overview())
        assertEquals(ShareManager.Result.Failed(ShareFailure.SETUP), manager(settings = other).remove(id))
        val overlapping = settings.copy(sourceDirectory = "/Test/Shares", shareDirectory = "/Else")
        assertEquals(ShareManager.Result.Failed(ShareFailure.SETUP), manager(settings = overlapping).remove(id))
        jobs[id] = ShareRecord.decode(jobs.getValue(id)).copy(folder = "../Photos").encode()
        assertTrue(manager().remove(id) is ShareManager.Result.Failed)
        assertTrue(cloud.log.none { it == "DELETE" })
    }

    @Test fun seededFaultsDuringRemovalCanAlwaysBeRetried() {
        for (seed in 0 until 300L) {
            jobs.clear()
            val random = Random(seed)
            val cloud = FakeNextcloud(names)
            val before = cloud.sources.toMap()
            val faults = FakeNextcloud.Fault.values()
            cloud.fault = { if (random.nextInt(6) == 0) faults[random.nextInt(faults.size)] else FakeNextcloud.Fault.NONE }
            repeat(3) { publisher(cloud).publish(photos(cloud)) }
            repeat(3) { manager(cloud).overview().items.forEach { manager(cloud).remove(it.id) } }
            cloud.fault = { FakeNextcloud.Fault.NONE }
            manager(cloud).overview().items.forEach {
                assertEquals("seed $seed", ShareManager.Result.Removed, manager(cloud).remove(it.id))
            }
            assertEquals("seed $seed", before, cloud.sources)
            assertTrue("seed $seed", cloud.links.isEmpty() && cloud.copies.isEmpty() && jobs.isEmpty())
            assertEquals("seed $seed", setOf("/Test/Shares", "/Test/Photos"), cloud.folders)
        }
    }

    @Test fun recipientsSeeTheTitleAndTheLinkEndsAfterThePromisedDay() {
        assertTrue(publisher().publish(photos) is Outcome.Shared)
        val link = cloud.links.single()
        assertEquals("Oma 80", link.getString("path").substringAfterLast('/'))
        assertEquals("2027-01-28 00:00:00", link.getString("expiration"))
        val record = manager().overview().items.single().record
        assertEquals(invitation, record.invitation)
        assertEquals(names.sorted(), record.photos)
        assertFalse(record.expired(LocalDate.of(2027, 1, 27)))
        assertTrue(record.expired(LocalDate.of(2027, 1, 28)))
        // Another title is another share, and the first one stays.
        assertTrue(publisher().publish(photos.take(3), invitation) is Outcome.Shared)
        assertEquals(1, cloud.links.size)
    }

    @Test fun shorterServerLimitIsNotOfferedWithAWrongDate() {
        cloud.maxExpiration = "2027-01-05"
        assertEquals(ShareFailure.DURATION, failure(publisher().publish(photos)))
        assertEquals(ShareFailure.DURATION, failure(publisher().publish(photos)))
        assertEquals(ShareManager.Result.Removed, manager().remove(jobs.keys.single()))
        assertTrue(cloud.links.isEmpty() && cloud.copies.isEmpty())
    }

    @Test fun removalKeepsFilesNextToTheTitledFolder() {
        publisher().publish(photos)
        val outer = cloud.links.single().getString("path").substringBeforeLast('/')
        cloud.copies["$outer/mine.jpg"] = "mine"
        assertEquals(ShareManager.Result.FolderKept, manager().remove(jobs.keys.single()))
        assertEquals("mine", cloud.copies["$outer/mine.jpg"])
        assertTrue(cloud.links.isEmpty())
    }

    @Test fun missingOrEditedPhotosChangeNothingUntilSynced() {
        val path = "/Test/Photos/a b.jpg"
        val original = cloud.sources.remove(path)!!
        assertEquals(Outcome.Unresolved(listOf("a b.jpg"), emptyList()), publisher().publish(photos))
        cloud.sources[path] = original.dropLast(1)
        assertEquals(Outcome.Unresolved(emptyList(), listOf("a b.jpg")), publisher().publish(photos))
        assertTrue(cloud.log.none { it in listOf("MKCOL", "COPY", "POST") })
        cloud.sources[path] = original
        assertTrue(publisher().publish(photos) is Outcome.Shared)
    }

    @Test fun sourceChangedAfterVerificationIsNotCopied() {
        cloud.beforeCopy = { cloud.sources["/Test/Photos/a b.jpg"] = "other private pic" }
        assertEquals(ShareFailure.SOURCE_CHANGED, failure(publisher().publish(photos)))
        assertTrue(cloud.copies.values.none { "private" in it })
        assertTrue(cloud.links.isEmpty())
    }

    @Test fun unexpectedFilesAreNeverPublishedAndRetryUsesAnotherFolder() {
        cloud.fault = { if (it.method == "POST") FakeNextcloud.Fault.DROP_REQUEST else FakeNextcloud.Fault.NONE }
        assertEquals(ShareFailure.NETWORK, failure(publisher().publish(photos)))
        val first = cloud.folders.single { it.endsWith("/Oma 80") }
        cloud.copies["$first/unrelated.jpg"] = "unrelated"
        cloud.fault = { FakeNextcloud.Fault.NONE }
        assertTrue(publisher().publish(photos) is Outcome.Shared)
        assertNotEquals(first, cloud.links.single().getString("path"))
        assertEquals("unrelated", cloud.copies["$first/unrelated.jpg"])
        assertEquals("abandoned folder stays listed", 2, manager().overview().items.size)
    }

    @Test fun writableOrProtectedLinksAreNotOffered() {
        cloud.publicStatus = 303
        assertEquals(ShareFailure.NOT_PUBLIC, failure(publisher().publish(photos)))
        cloud.publicStatus = 200
        cloud.links.single().put("permissions", 31)
        assertEquals(ShareFailure.NOT_PUBLIC, failure(publisher().publish(photos)))
        cloud.links.single().put("permissions", 17).put("password", "***")
        assertEquals(ShareFailure.NOT_PUBLIC, failure(publisher().publish(photos)))
        assertEquals(1, cloud.links.size)
    }

    @Test fun unsafeSetupLimitsAndCancellationStopBeforeAnyRequest() {
        for (unsafe in listOf("/Test/Photos/Shares", "/test/photos/Shares", "/Test", "/Test/../Shares", "")) {
            assertEquals(ShareFailure.SETUP, failure(publisher(settings = settings.copy(shareDirectory = unsafe)).publish(photos)))
        }
        val many = (0..LinkPublisher.MAX_PHOTOS).map { LinkPublisher.Photo("$it.jpg", 1) }
        assertEquals(ShareFailure.LIMIT, failure(publisher().publish(many)))
        val sameName = listOf(LinkPublisher.Photo("a.jpg", 1), LinkPublisher.Photo("a.jpg", 2))
        assertEquals(Outcome.Unresolved(sameName = listOf("a.jpg")), publisher().publish(sameName))
        val cancelled = publisher().apply { cancel() }
        assertEquals(ShareFailure.CANCELLED, failure(cancelled.publish(photos)))
        assertTrue(cloud.log.isEmpty())
    }

    @Test fun cancellingDuringCopyCanBeResumed() {
        val first = publisher()
        var copies = 0
        cloud.beforeCopy = { if (++copies == 2) first.cancel() }
        assertEquals(ShareFailure.CANCELLED, failure(first.publish(photos)))
        assertTrue(cloud.links.isEmpty())
        cloud.beforeCopy = {}
        assertTrue(publisher().publish(photos) is Outcome.Shared)
        assertEquals(1, folderCount)
    }

    @Test fun photosAndVideosShareOneLinkEvenIfCopyingAVideoIsSlow() {
        val names = listOf("IMG_1.jpg", "VID_1.mp4")
        val cloud = FakeNextcloud(names).apply { copyDuration = java.time.Duration.ofMinutes(10) }
        val before = cloud.sources.toMap()
        val outcome = publisher(cloud, http = ShareClient.defaultClient).publish(photos(cloud))
        assertTrue("$outcome", outcome is Outcome.Shared)
        val files = cloud.files(cloud.links.single().getString("path"))
        assertEquals(names.toSet(), files.keys - "Readme.md")
        assertEquals(invitation.readme(MediaCount(1, 1)), files["Readme.md"])
        assertEquals(MediaCount(1, 1), MediaCount.of(manager(cloud).overview().items.single().record.photos!!))
        assertEquals(before, cloud.sources)
    }

    @Test fun partlyCopiedVideoIsNeverPublished() {
        val cloud = FakeNextcloud(listOf("IMG_1.jpg", "VID_1.mp4"))
        val before = cloud.sources.toMap()
        cloud.fault = {
            if (it.method == "COPY" && "VID_1" in it.url.encodedPath) FakeNextcloud.Fault.DROP_RESPONSE else FakeNextcloud.Fault.NONE
        }
        assertEquals(ShareFailure.NETWORK, failure(publisher(cloud).publish(photos(cloud))))
        // The server is still writing when the user tries again.
        val partial = cloud.copies.keys.single { it.endsWith("VID_1.mp4") }
        cloud.copies[partial] = "con"
        cloud.fault = { FakeNextcloud.Fault.NONE }
        assertTrue(publisher(cloud).publish(photos(cloud)) is Outcome.Shared)
        val shared = cloud.links.single().getString("path")
        assertNotEquals(partial.substringBeforeLast('/'), shared)
        assertEquals(before.getValue("/Test/Photos/VID_1.mp4"), cloud.files(shared)["VID_1.mp4"])
        assertEquals(before, cloud.sources)
    }

    @Test fun interruptedAtCopy17Of25ResumesInTheSameFolder() {
        val cloud = FakeNextcloud((1..25).map { "IMG_$it.jpg" })
        var copies = 0
        cloud.fault = {
            if (it.method == "COPY" && ++copies == 17) FakeNextcloud.Fault.DROP_RESPONSE else FakeNextcloud.Fault.NONE
        }
        assertEquals(ShareFailure.NETWORK, failure(publisher(cloud).publish(photos(cloud))))
        assertTrue(cloud.links.isEmpty())
        assertTrue(publisher(cloud).publish(photos(cloud)) is Outcome.Shared)
        assertEquals(25, copies)
        assertEquals(1, folderCount)
    }

    @Test fun seededFaultSequencesPreserveSourcesAndNeverPublishPartialSets() {
        for (seed in 0 until 300L) {
            jobs.clear()
            val random = Random(seed)
            val cloud = FakeNextcloud(names)
            val before = cloud.sources.toMap()
            val selected = photos(cloud)
            cloud.fault = {
                val faults = FakeNextcloud.Fault.values()
                if (random.nextInt(6) == 0) faults[random.nextInt(faults.size)] else FakeNextcloud.Fault.NONE
            }
            repeat(4) { publisher(cloud).publish(selected) }
            cloud.fault = { FakeNextcloud.Fault.NONE }
            val outcome = publisher(cloud).publish(selected)
            assertTrue("seed $seed: $outcome", outcome is Outcome.Shared)
            assertEquals("seed $seed", before, cloud.sources)
            for (link in cloud.links) {
                assertEquals("seed $seed", before.mapKeys { it.key.substringAfterLast('/') } + ("Readme.md" to invitation.readme(MediaCount.of(names))),
                    cloud.files(link.getString("path")))
            }
        }
    }
}
