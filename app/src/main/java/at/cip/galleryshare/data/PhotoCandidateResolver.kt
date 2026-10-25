package at.cip.galleryshare.data

/**
 * Matches filename candidates across explicitly mapped Nextcloud folders.
 * "SIZE_AGREES" is intentionally not a claim of cryptographic identity.
 */
class PhotoCandidateResolver(private val probe: RemoteProbe) {
    fun interface RemoteProbe {
        fun find(path: String): RemoteEntry?
    }

    data class RemoteEntry(val byteSize: Long?)
    data class Candidate(val path: String, val byteSize: Long?)

    sealed interface Outcome {
        data object Missing : Outcome
        data object Ambiguous : Outcome
        data class CandidateFound(val candidate: Candidate, val sizeAgrees: Boolean) : Outcome
        data object Unverified : Outcome
    }

    fun resolve(roots: List<String>, filename: String?, localSize: Long?): Outcome {
        if (filename == null || roots.isEmpty()) return Outcome.Unverified
        val paths = roots.mapNotNull { PhotoReadOnlyMatcher.candidate(it, filename) }.distinct()
        if (paths.size != roots.distinct().size) return Outcome.Unverified
        val hits = paths.mapNotNull { path -> probe.find(path)?.let { Candidate(path, it.byteSize) } }
        if (hits.isEmpty()) return Outcome.Missing
        val sizeMatches = if (localSize != null && localSize >= 0L)
            hits.filter { it.byteSize == localSize } else emptyList()
        // Multiple equal-sized files are still ambiguous; never pick the first result.
        if (sizeMatches.size > 1) return Outcome.Ambiguous
        if (sizeMatches.size == 1) return Outcome.CandidateFound(sizeMatches.single(), sizeAgrees = true)
        if (hits.size > 1) return Outcome.Ambiguous
        return Outcome.CandidateFound(hits.single(), sizeAgrees = false)
    }
}
