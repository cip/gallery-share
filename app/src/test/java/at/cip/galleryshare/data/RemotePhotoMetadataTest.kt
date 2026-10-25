package at.cip.galleryshare.data

import org.junit.Assert.*
import org.junit.Test

class RemotePhotoMetadataTest {
    @Test fun returnsServerReportedContentLength() {
        var methodCalls = 0
        val client = RemotePhotoMetadata { url, auth ->
            methodCalls++
            assertTrue(url.endsWith("/Backup/Camera/one%20photo.jpg"))
            assertTrue(auth.startsWith("Basic "))
            RemotePhotoMetadata.Response(200, 12345)
        }
        assertEquals(RemotePhotoMetadata.Result.Present(12345),
            client.probe("https://cloud.example.org", "alice", "secret", "/Backup/Camera/one photo.jpg"))
        assertEquals(1, methodCalls)
    }

    @Test fun missingAndUnknownSizesRemainDistinct() {
        val client = RemotePhotoMetadata { _, _ -> RemotePhotoMetadata.Response(200, null) }
        assertEquals(RemotePhotoMetadata.Result.Present(null),
            client.probe("https://cloud.example.org", "alice", "secret", "/Camera/a.jpg"))
        val missing = RemotePhotoMetadata { _, _ -> RemotePhotoMetadata.Response(404, null) }
        assertEquals(RemotePhotoMetadata.Result.Missing,
            missing.probe("https://cloud.example.org", "alice", "secret", "/Camera/a.jpg"))
    }

    @Test fun rejectsTraversalBeforeNetwork() {
        val client = RemotePhotoMetadata { _, _ -> error("No HTTP call expected") }
        assertEquals(RemotePhotoMetadata.Result.NetworkError,
            client.probe("https://cloud.example.org", "alice", "secret", "/Camera/../secret"))
    }
}
