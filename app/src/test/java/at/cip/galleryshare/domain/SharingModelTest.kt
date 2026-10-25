package at.cip.galleryshare.domain

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class SharingModelTest {
    @Test fun missingPhotoRequiresExternalSyncAndRetry() {
        val ids = setOf("a", "b")
        var s = SharingState(ids)
        s = SharingReducer.step(s, Event.Check)
        s = SharingReducer.step(s, Event.Checked(mapOf("a" to Match.FOUND, "b" to Match.MISSING)))
        assertEquals(Stage.NEEDS_SYNC, s.stage)
        s = SharingReducer.step(s, Event.Retry)
        s = SharingReducer.step(s, Event.Checked(ids.associateWith { Match.FOUND }))
        assertEquals(Stage.READY, s.stage)
    }

    @Test fun publishRequiresEveryCopyVerified() {
        var s = SharingReducer.step(SharingState(setOf("a", "b")), Event.Check)
        s = SharingReducer.step(s, Event.Checked(mapOf("a" to Match.FOUND, "b" to Match.FOUND)))
        s = SharingReducer.step(s, Event.Copied("a"))
        assertNull(SharingReducer.step(s, Event.Published("https://example.org")).link)
        s = SharingReducer.step(s, Event.Copied("b"))
        s = SharingReducer.step(s, Event.Verified("a"))
        assertNull(SharingReducer.step(s, Event.Published("https://example.org")).link)
        s = SharingReducer.step(s, Event.Verified("b"))
        assertEquals(Stage.PUBLISHING, s.stage)
        assertEquals(Stage.SHARED, SharingReducer.step(s, Event.Published("https://example.org")).stage)
    }

    @Test fun sequenceModelInvariantUsingSeededRandomScenarios() {
        val random = Random(20261024)
        repeat(1000) {
            val ids = setOf("a", "b", "c")
            var state = SharingState(ids)
            repeat(35) {
                val event: Event = when (random.nextInt(9)) {
                    0 -> Event.Check
                    1 -> Event.Retry
                    2 -> Event.Checked(ids.associateWith { if (random.nextBoolean()) Match.FOUND else Match.MISSING })
                    3 -> Event.Copied("a")
                    4 -> Event.Copied("b")
                    5 -> Event.Copied("c")
                    6 -> Event.Verified(listOf("a", "b", "c")[random.nextInt(3)])
                    7 -> Event.Published("https://example.org/share")
                    else -> Event.Fail
                }
                state = SharingReducer.step(state, event)
                assertTrue(state.copied.subtract(ids).isEmpty())
                assertTrue(state.verified.subtract(state.copied).isEmpty())
                if (state.stage == Stage.SHARED) {
                    assertEquals(ids, state.verified)
                    assertTrue(state.link!!.startsWith("https://"))
                }
            }
        }
    }

    @Test fun pathSafetyRejectsOverlapAndTraversal() {
        assertThrows(IllegalArgumentException::class.java) { PathSafety(listOf("/Photos"), "/Photos/Shares") }
        val safety = PathSafety(listOf("/Photos"), "/Shared/GalleryShare")
        assertThrows(IllegalArgumentException::class.java) { safety.requireShareChild("/Photos/a.jpg") }
        assertThrows(IllegalArgumentException::class.java) { safety.requireShareChild("/Shared/GalleryShare/../Photos/a.jpg") }
        assertThrows(IllegalArgumentException::class.java) { safety.requireShareChild("/Shared/GalleryShare") }
        assertEquals("/Shared/GalleryShare/abc", safety.requireShareChild("/Shared/GalleryShare/abc"))
    }
}