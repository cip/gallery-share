package at.cip.galleryshare.data

/**
 * A filename is not a trustworthy image identity. This helper only constructs a
 * candidate path for explicit user-controlled mappings. A successful HEAD only
 * proves that a candidate exists; it must not enable copying by itself.
 */
object PhotoReadOnlyMatcher {
    fun candidate(sourceDirectory: String, displayName: String?): String? {
        if (!SecureConnectionStore.isValidSourceDirectory(sourceDirectory)) return null
        val name = displayName ?: return null
        if (name.isBlank() || name == "." || name == ".." ||
            name.contains('/') || name.contains('\\') || name.contains('%')) return null
        return sourceDirectory.trimEnd('/') + "/" + name
    }
}
