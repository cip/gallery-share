package at.cip.galleryshare.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/** Diagnostic observations only. Never return a digest or a verified source. */
class ChecksumProbe(private val client: OkHttpClient = defaultClient) {
    enum class Observation { AGREES, DIFFERS, OTHER_ONLY, ABSENT, FAILED }

    fun inspect(settings: NextcloudSettings, path: String, localSha256: String): Observation {
        val name = path.substringAfterLast('/')
        if (SecureConnectionStore.sourceDirectories(settings.sourceDirectory).none {
                PhotoReadOnlyMatcher.candidate(it, name) == path
            }) return Observation.FAILED
        val target = davTarget(settings.server, settings.username, settings.appPassword, path, settings.userId)
            ?: return Observation.FAILED
        return try {
            val request = Request.Builder().url(target.first)
                .header("Authorization", target.second).header("Depth", "0")
                .method("PROPFIND", properties.toRequestBody("application/xml; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code != 207) return Observation.FAILED
                val xml = response.peekBody(65537).bytes()
                require(xml.size <= 65536)
                parse(xml.decodeToString(throwOnInvalidSequence = true), request.url.encodedPath, localSha256)
            }
        } catch (_: Exception) {
            Observation.FAILED
        }
    }

    private fun parse(xml: String, path: String, digest: String): Observation {
        val root = davRoot(xml, 256)
        val response = root.davChildren("response").single()
        val href = response.davChildren("href").single().textContent.trim()
        val resource = URI(href)
        require(href.startsWith("/") && !href.startsWith("//") && resource.rawQuery == null &&
            resource.rawFragment == null && !href.contains("%2f", ignoreCase = true) &&
            resource.path == URI(path).path)
        val blocks = response.davChildren("propstat").filter {
            it.davChildren("prop").single().davChildren("checksums", OC).isNotEmpty()
        }
        val block = blocks.single()
        val statusLine = block.davChildren("status").single().textContent.trim()
        val status = Regex("""HTTP/\d(?:\.\d)? +(\d{3})(?: .*)?""").matchEntire(statusLine)?.groupValues?.get(1)
        if (status == "404") return Observation.ABSENT
        require(status == "200")
        val container = block.davChildren("prop").single().davChildren("checksums", OC).single()
        val values = container.davChildren("checksum", OC).map { it.textContent.trim() }.filter { it.isNotEmpty() }
        if (values.isEmpty()) {
            require(container.textContent.isBlank())
            return Observation.ABSENT
        }
        require(values.all { it.matches(Regex("[A-Za-z0-9_-]+:[^\\s:]+")) })
        val hashes = values.filter { it.substringBefore(':').equals("SHA256", true) }
        if (hashes.isEmpty()) return Observation.OTHER_ONLY
        val hash = hashes.single().substringAfter(':')
        require(hash.matches(Regex("[a-fA-F0-9]{64}")))
        return if (hash.equals(digest, true)) Observation.AGREES else Observation.DIFFERS
    }

    private companion object {
        const val OC = "http://owncloud.org/ns"
        const val properties = """<d:propfind xmlns:d="DAV:" xmlns:oc="http://owncloud.org/ns"><d:prop><oc:checksums/></d:prop></d:propfind>"""
        val defaultClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build()
    }
}

private const val DAV = "DAV:"

/** Parse only an already-decoded, bounded character stream. Reject DTDs and entities. */
internal fun davRoot(xml: String, maxTags: Int): Element {
    require("<!" !in xml && xml.count { it == '<' } <= maxTags)
    val builder = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
    }.newDocumentBuilder()
    builder.setErrorHandler(DefaultHandler())
    builder.setEntityResolver { _, _ -> error("External references disabled") }
    val root = builder.parse(InputSource(StringReader(xml))).documentElement
    require(root.namespaceURI == DAV && root.localName == "multistatus")
    return root
}

internal fun Element.davChildren(name: String, ns: String = DAV) =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
        .filter { it.namespaceURI == ns && it.localName == name }
