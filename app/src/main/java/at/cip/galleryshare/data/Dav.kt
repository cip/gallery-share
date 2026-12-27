package at.cip.galleryshare.data

import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

/** File URL and authorization header, or null for unsafe input. */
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
