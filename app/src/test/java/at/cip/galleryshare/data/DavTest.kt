package at.cip.galleryshare.data

import org.junit.Assert.*
import org.junit.Test

class DavTest {
    private fun url(server: String, path: String, id: String = "alice") = davTarget(server, "alice", "secret", path, id)?.first

    @Test fun encodesPathSegments() {
        assertEquals("https://example.org/cloud/remote.php/dav/files/alice/Camera/one%20photo.jpg",
            url("https://example.org/cloud/", "/Camera/one photo.jpg"))
    }

    @Test fun rejectsUnsafeTargets() {
        for (path in listOf("/Camera/../secret", "/Camera/%2fa.jpg", "Camera/a.jpg"))
            assertNull(path, url("https://example.org", path))
        assertNull(url("http://example.org", "/Camera/a.jpg"))
        assertNull(url("https://user@example.org", "/Camera/a.jpg"))
        assertNull(url("https://example.org", "/Camera/a.jpg", ".."))
    }

    @Test fun rejectsDocumentTypesAndOversizedXml() {
        val xml = "<multistatus xmlns=\"DAV:\"/>"
        assertEquals("multistatus", davRoot(xml, 1).localName)
        assertThrows(IllegalArgumentException::class.java) { davRoot("<!DOCTYPE x>$xml", 9) }
        assertThrows(IllegalArgumentException::class.java) { davRoot(xml, 0) }
    }
}
