package at.cip.galleryshare.data

import at.cip.galleryshare.data.ContentComparison.Result
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class ContentComparisonTest {
    private val settings = NextcloudSettings("https://example.org", "user", "secret", "/A\n/B")
    private val digest = GalleryProbe.sha256("abc".byteInputStream())!!
    private val reads = mutableListOf<String>()
    private val files = mutableMapOf("A" to "abc", "B" to "abd")
    private var status = 200
    private var reportedSize: Long? = 3
    private val metadata = RemotePhotoMetadata { url, _ ->
        val folder = url.substringBeforeLast('/').substringAfterLast('/')
        if (folder in files) RemotePhotoMetadata.Response(200, reportedSize)
        else RemotePhotoMetadata.Response(404, null)
    }
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        assertEquals("GET", request.method)
        assertNull(request.body)
        assertEquals("identity", request.header("Accept-Encoding"))
        assertEquals("no-store", request.header("Cache-Control"))
        val folder = request.url.pathSegments.let { it[it.lastIndex - 1] }
        assertEquals("/remote.php/dav/files/user/$folder/a%20b.jpg", request.url.encodedPath)
        reads.add(folder)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
            .message("fixture").body(files.getValue(folder).toResponseBody()).build()
    }.build()
    private val session = ContentComparison(settings, metadata, client)
    private fun compare() = session.compare("a b.jpg", 3, digest)

    @Test fun resolvesEqualSizeEditsAndRechecksAfterExternalSync() {
        assertEquals(Result.MATCH, compare())
        assertEquals(listOf("A", "B"), reads)
        files["B"] = "abc"
        assertEquals(Result.DUPLICATE, compare())
        files["B"] = "abe"
        files["A"] = "xyz"
        assertEquals(Result.DIFFERENT, compare())
        files.clear()
        assertEquals(Result.MISSING, compare())
        files["B"] = "abc"
        assertEquals(Result.MATCH, compare())
    }

    @Test fun incompleteResponsesNeverAcceptAnEarlierHit() {
        files["B"] = "ab"
        assertEquals(Result.FAILED, compare())
        assertNull(GalleryProbe.sha256("ab".byteInputStream(), 3))
        assertNull(GalleryProbe.sha256("abcd".byteInputStream(), 3))
        for (code in listOf(206, 302, 500)) {
            status = code
            assertEquals(Result.FAILED, compare())
        }
        status = 403
        assertEquals(Result.DENIED, compare())
    }

    @Test fun refusesUnsafeUnknownOverBudgetOrCancelledReads() {
        assertEquals(Result.FAILED, session.compare("../a.jpg", 3, digest))
        reportedSize = null
        assertEquals(Result.UNKNOWN_SIZE, compare())
        reportedSize = 34L * 1024 * 1024
        assertEquals(Result.LIMIT, session.compare("a b.jpg", reportedSize, digest))
        reportedSize = 3
        session.cancel()
        assertEquals(Result.CANCELLED, compare())
        assertTrue(reads.isEmpty())
    }
}
