package at.cip.galleryshare.data

import java.net.URI

/** Accepts common spellings of addresses and folders, and names the exact problem for everything else. */
object SettingsInput {
    enum class Kind {
        SERVER_MISSING, SERVER_INSECURE, SERVER_INVALID, USERNAME, FOLDERS_MISSING, TOO_MANY_FOLDERS,
        FOLDER_INVALID, TEST_SOURCE_MISSING, TEST_DESTINATION_MISSING, OVERLAP
    }

    data class Problem(val kind: Kind, val first: String = "", val second: String = "")

    /** "Photos/Camera/ " becomes "/Photos/Camera". Blank input and "/" become empty. */
    fun folder(raw: String): String =
        TestFolders.nfc(raw.trim()).split('/').map(String::trim).filter(String::isNotEmpty).joinToString("") { "/$it" }

    fun folders(raw: String): String = raw.lines().map(::folder).filter(String::isNotEmpty).distinct().joinToString("\n")

    /** Adds https:// and removes parts of a copied browser address after the installation path. */
    fun server(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return ""
        val full = if ("://" in text) text.substringBefore("://").lowercase() + "://" + text.substringAfter("://")
            else "https://$text"
        return full.substringBefore("/index.php").trimEnd('/')
    }

    fun normalize(settings: NextcloudSettings) = settings.copy(
        server = server(settings.server), username = settings.username.trim(),
        sourceDirectory = folders(settings.sourceDirectory),
        testSource = folder(settings.testSource), testDestination = folder(settings.testDestination),
        userId = settings.username.trim()
    )

    /** Expects normalized settings. Null means they can be saved. */
    fun problem(settings: NextcloudSettings): Problem? {
        if (settings.server.isEmpty()) return Problem(Kind.SERVER_MISSING)
        if (settings.server.startsWith("http://")) return Problem(Kind.SERVER_INSECURE)
        val uri = runCatching { URI(settings.server) }.getOrNull()
        if (uri == null || uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null) return Problem(Kind.SERVER_INVALID)
        if (settings.username.isBlank() || settings.username.any { it in "/\\%:" }) return Problem(Kind.USERNAME)

        val sources = settings.sourceDirectory.lines().filter(String::isNotEmpty)
        val source = settings.testSource
        val destination = settings.testDestination
        if (sources.size > 20) return Problem(Kind.TOO_MANY_FOLDERS)
        (sources + source + destination).filter(String::isNotEmpty).firstOrNull {
            !SecureConnectionStore.isValidSourceDirectory(it) || it.any { char -> char.code < 32 }
        }?.let { return Problem(Kind.FOLDER_INVALID, it) }
        if (source.isEmpty() && destination.isEmpty())
            return if (sources.isEmpty()) Problem(Kind.FOLDERS_MISSING) else null
        if (source.isEmpty()) return Problem(Kind.TEST_SOURCE_MISSING)
        if (destination.isEmpty()) return Problem(Kind.TEST_DESTINATION_MISSING)
        return (sources + source).firstOrNull { overlaps(it, destination) }?.let { Problem(Kind.OVERLAP, destination, it) }
    }

    private fun overlaps(a: String, b: String): Boolean {
        val first = a.lowercase() + "/"
        val second = b.lowercase() + "/"
        return first.startsWith(second) || second.startsWith(first)
    }
}
