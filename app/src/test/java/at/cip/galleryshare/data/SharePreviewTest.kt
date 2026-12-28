package at.cip.galleryshare.data

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class SharePreviewTest {
    private val settings = NextcloudSettings("https://example.org/cloud", "alice", "secret", "/Photos", "/Shares")
    private val record = ShareRecord("Photos 2026-12-28 0123456789abcdef", files = mapOf("b.jpg" to 2L, "a b.jpg" to 1L))
    private val requests = mutableListOf<Request>()

    private fun preview(code: Int = 200, size: Int = 3, settings: NextcloudSettings = this.settings) =
        SharePreview(settings, OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
                .body(ByteArray(size).toResponseBody()).build()
        }.build())

    @Test fun readsOnlyTheFirstCopyInTheShareFolder() {
        assertEquals(3, preview().load(record)?.size)
        val request = requests.single()
        assertEquals("GET", request.method)
        assertEquals("/cloud/index.php/core/preview.png", request.url.encodedPath)
        assertEquals("/Shares/${record.folder}/a b.jpg", request.url.queryParameter("file"))
        assertTrue(request.header("Authorization")!!.startsWith("Basic "))
    }

    @Test fun usesTheShareFolderOfTheRecord() {
        preview().load(record.copy(destination = "/Old"))
        assertEquals("/Old/${record.folder}/a b.jpg", requests.single().url.queryParameter("file"))
    }

    @Test fun photosArePreferredOverVideos() {
        preview().load(record.copy(files = mapOf("a.mp4" to 1L, "b.jpg" to 2L)))
        preview().load(record.copy(files = mapOf("b.mp4" to 1L, "a.mp4" to 2L)))
        assertEquals(listOf("b.jpg", "a.mp4"), requests.map { it.url.queryParameter("file")!!.substringAfterLast('/') })
    }

    @Test fun missingRedirectedOrOversizedPreviewsAreIgnored() {
        for (code in listOf(302, 401, 404)) assertNull(preview(code).load(record))
        assertNull(preview(size = 1024 * 1024 + 1).load(record))
        assertNull(preview(size = 0).load(record))
    }

    @Test fun unsafeRecordsNeverReachTheNetwork() {
        for (bad in listOf(record.copy(folder = "../Photos"), record.copy(folder = record.folder + "/../x"), record.copy(folder = record.folder + "/a/b"), record.copy(destination = "/Photos/x"),
            record.copy(files = mapOf("../a.jpg" to 1L)), record.copy(files = null), record.copy(username = "bob")))
            assertNull(preview().load(bad))
        assertNull(preview(settings = settings.copy(server = "http://example.org")).load(record))
        assertTrue(requests.isEmpty())
    }
}
