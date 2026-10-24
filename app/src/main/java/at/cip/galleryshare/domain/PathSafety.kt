package at.cip.galleryshare.domain

/**
 * Fail closed on unsafe path spellings before constructing remote mutation requests.
 * Provider adapters must additionally validate server-resolved paths and ownership.
 */
class PathSafety(sourceRoots: List<String>, shareRoot: String) {
    private val sources = sourceRoots.map(::normalize)
    val destinationRoot = normalize(shareRoot)

    init {
        require(sources.isNotEmpty())
        require(destinationRoot != "/")
        require(sources.all { it != "/" })
        require(sources.none { isWithin(it, destinationRoot) || isWithin(destinationRoot, it) })
    }

    fun requireShareChild(path: String): String {
        val value = normalize(path)
        require(value != destinationRoot && isWithin(destinationRoot, value)) { "Not inside disposable share root" }
        return value
    }

    fun requireSource(path: String): String {
        val value = normalize(path)
        require(sources.any { isWithin(it, value) && it != value }) { "Not an original photo path" }
        return value
    }

    private fun isWithin(parent: String, child: String) = child == parent || child.startsWith("$parent/")
    private fun normalize(path: String): String {
        require(path.startsWith("/") && !path.contains('\\') && !path.contains('%'))
        require(!path.contains("//"))
        require(path.none { it.code < 32 })
        val parts = path.split('/').drop(1).filter(String::isNotEmpty)
        require(parts.isNotEmpty() && parts.none { it == "." || it == ".." })
        return "/" + parts.joinToString("/")
    }
}