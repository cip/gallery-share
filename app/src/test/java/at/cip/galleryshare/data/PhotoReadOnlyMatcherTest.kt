package at.cip.galleryshare.data

import org.junit.Assert.*
import org.junit.Test

class PhotoReadOnlyMatcherTest {
    @Test fun buildsCandidatesOnlyWithinConfiguredFolder() {
        assertEquals("/Photos/Camera/IMG_1234.jpg",
            PhotoReadOnlyMatcher.candidate("/Photos/Camera", "IMG_1234.jpg"))
        assertNull(PhotoReadOnlyMatcher.candidate("/Photos/Camera", "../other.jpg"))
        assertNull(PhotoReadOnlyMatcher.candidate("/Photos/Camera", "x/y.jpg"))
        assertNull(PhotoReadOnlyMatcher.candidate("/Photos/../Secrets", "IMG_1234.jpg"))
        assertNull(PhotoReadOnlyMatcher.candidate("/", "IMG_1234.jpg"))
    }
}
