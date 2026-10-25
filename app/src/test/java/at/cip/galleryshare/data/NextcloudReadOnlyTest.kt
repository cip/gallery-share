package at.cip.galleryshare.data

import org.junit.Assert.*
import org.junit.Test

class NextcloudReadOnlyTest {
    private class FakeTransport(val status: Int = 200) : NextcloudReadOnly.Transport {
        val calls = mutableListOf<Pair<String, String>>()
        override fun request(url: String, method: String, authorization: String): Int {
            calls += method to url
            assertTrue(authorization.startsWith("Basic "))
            return status
        }
    }

    @Test fun checksOnlyReadMethodsAndEncodedPaths() {
        val fake = FakeTransport()
        val client = NextcloudReadOnly(fake)
        assertEquals(NextcloudReadOnly.Result.Found, client.checkFile(
            "https://cloud.example.org", "alice", "secret", "/Backup/Camera/My photo.jpg"
        ))
        assertEquals("HEAD", fake.calls.single().first)
        assertTrue(fake.calls.single().second.endsWith("/Backup/Camera/My%20photo.jpg"))
    }

    @Test fun rejectsUnsafeOrUnencryptedTargetsWithoutNetwork() {
        val fake = FakeTransport()
        val client = NextcloudReadOnly(fake)
        for (server in listOf("http://cloud.example.org", "https://user:pass@cloud.example.org", "oops")) {
            assertEquals(NextcloudReadOnly.Result.InvalidConfiguration,
                client.checkConnection(server, "alice", "secret"))
        }
        for (path in listOf("/Backup/../private.jpg", "/Backup/a%2Fb.jpg", "/")) {
            assertEquals(NextcloudReadOnly.Result.InvalidConfiguration,
                client.checkFile("https://cloud.example.org", "alice", "secret", path))
        }
        assertTrue(fake.calls.isEmpty())
    }

    @Test fun distinguishesMissingFromPermissionFailure() {
        assertEquals(NextcloudReadOnly.Result.Missing,
            NextcloudReadOnly(FakeTransport(404)).checkConnection("https://cloud.example.org", "u", "p"))
        assertEquals(NextcloudReadOnly.Result.Unauthorized,
            NextcloudReadOnly(FakeTransport(403)).checkConnection("https://cloud.example.org", "u", "p"))
    }
}
