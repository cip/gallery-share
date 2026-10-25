package at.cip.galleryshare.data

import org.junit.Assert.*
import org.junit.Test

class PhotoCandidateResolverTest {
    @Test fun uniqueCandidateCanMatchSize() {
        val resolver = PhotoCandidateResolver { path ->
            if (path == "/Camera/a.jpg") PhotoCandidateResolver.RemoteEntry(144L) else null
        }
        assertEquals(
            PhotoCandidateResolver.Outcome.CandidateFound(
                PhotoCandidateResolver.Candidate("/Camera/a.jpg", 144L), true
            ),
            resolver.resolve(listOf("/Camera", "/Screenshots"), "a.jpg", 144L)
        )
    }

    @Test fun equallyNamedFilesRequireDisambiguation() {
        val resolver = PhotoCandidateResolver { PhotoCandidateResolver.RemoteEntry(144L) }
        assertEquals(PhotoCandidateResolver.Outcome.Ambiguous,
            resolver.resolve(listOf("/Camera", "/Travel"), "a.jpg", 144L))
    }

    @Test fun unknownSizeIsNotVerified() {
        val resolver = PhotoCandidateResolver { PhotoCandidateResolver.RemoteEntry(null) }
        val result = resolver.resolve(listOf("/Camera"), "a.jpg", 150L)
        assertTrue(result is PhotoCandidateResolver.Outcome.CandidateFound)
        assertFalse((result as PhotoCandidateResolver.Outcome.CandidateFound).sizeAgrees)
    }

    @Test fun rejectsUnsafeCandidate() {
        val resolver = PhotoCandidateResolver { error("Should not query") }
        assertEquals(PhotoCandidateResolver.Outcome.Unverified,
            resolver.resolve(listOf("/Camera"), "../secret", 1L))
    }
}
