package at.cip.galleryshare.data

import at.cip.galleryshare.data.ChecksumProbe.Observation
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class ChecksumProbeTest {
    private val settings = NextcloudSettings("https://example.org/cloud", "user", "secret", "/Camera")
    private val path = "/Camera/a b.jpg"
    private val href = "/cloud/remote.php/dav/files/user/Camera/a%20b.jpg"
    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private var calls = 0

    private fun probe(xml: String, code: Int = 207) = ChecksumProbe(
        OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val request = chain.request()
            assertEquals("PROPFIND", request.method)
            assertEquals("0", request.header("Depth"))
            assertEquals("https://example.org$href", request.url.toString())
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            assertTrue(body.contains("<oc:checksums/>"))
            assertFalse(body.contains(digest))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("fixture").body(xml.toResponseBody()).build()
        }.build()
    )

    private fun xml(value: String, status: Int = 200) = """
        <multistatus xmlns="DAV:" xmlns:x="http://owncloud.org/ns">
          <response><href>$href</href><propstat>
            <prop><x:checksums>$value</x:checksums></prop>
            <status>HTTP/1.1 $status Result</status>
          </propstat></response>
        </multistatus>""".trimIndent()

    @Test fun equalLengthEditChangesObservation() {
        val client = probe(xml("<x:checksum>SHA256:$digest</x:checksum>"))
        val original = GalleryProbe.sha256("abc".byteInputStream())!!
        val edited = GalleryProbe.sha256("abd".byteInputStream())!!
        assertEquals(digest, original)
        assertEquals(Observation.AGREES, client.inspect(settings, path, original))
        assertEquals(Observation.DIFFERS, client.inspect(settings, path, edited))
        assertNull(GalleryProbe.sha256("".byteInputStream()))
    }

    @Test fun unsupportedMissingAndInvalidResponsesAreDistinct() {
        val sha = "<x:checksum>SHA256:$digest</x:checksum>"
        val cases = listOf(
            xml("", 404) to Observation.ABSENT,
            xml("<x:checksum/>") to Observation.ABSENT,
            xml("<x:checksum>SHA1:123</x:checksum>") to Observation.OTHER_ONLY,
            xml(sha, 403) to Observation.FAILED,
            xml(sha + sha) to Observation.FAILED,
            xml(sha).replace(href, "/other") to Observation.FAILED,
            xml(sha).replace(href, "$href?other") to Observation.FAILED,
            xml(sha).replace("HTTP/1.1", "invalid") to Observation.FAILED,
            xml(sha).replace(digest, "abcd") to Observation.FAILED,
            "<!DOCTYPE x>" + xml(sha) to Observation.FAILED,
            xml(sha) + " ".repeat(65536) to Observation.FAILED
        )
        for ((body, expected) in cases) {
            assertEquals(expected, probe(body).inspect(settings, path, digest))
        }
        assertEquals(Observation.FAILED, probe(xml(sha), 302).inspect(settings, path, digest))
    }

    @Test fun rejectsUnsafeOrUnconfiguredTargetsBeforeTransport() {
        val client = probe("")
        for (invalid in listOf("/Other/a.jpg", "/Camera/../a.jpg", "/Camera/%2fa.jpg")) {
            assertEquals(Observation.FAILED, client.inspect(settings, invalid, digest))
        }
        assertEquals(Observation.FAILED, client.inspect(settings.copy(server = "http://example.org"), path, digest))
        assertEquals(0, calls)
    }
}
