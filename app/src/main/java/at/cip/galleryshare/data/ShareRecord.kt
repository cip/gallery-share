package at.cip.galleryshare.data

import at.cip.galleryshare.domain.Invitation
import at.cip.galleryshare.domain.Language
import org.json.JSONObject
import java.time.LocalDate

/**
 * Durable, encrypted record of one app-created folder. Its random name proves ownership. Newer shares
 * continue with the titled folder inside it, for example "Photos 2026-12-28 1a…/Birthday".
 */
data class ShareRecord(
    val folder: String,
    val linkAttempted: Boolean = false,
    /** Expected files by name and size. Null for shares created before this was recorded. */
    val files: Map<String, Long>? = null,
    val created: Long? = null,
    val server: String? = null,
    val username: String? = null,
    val destination: String? = null,
    val url: String? = null,
    /** Last day the link was promised to work. */
    val until: LocalDate? = null,
    val languages: List<Language> = emptyList()
) {
    val title: String? get() = folder.substringAfter('/', "").ifEmpty { null }

    /** Names of the copied photos, without the Readme for recipients. */
    val photos: List<String>? get() = files?.keys?.filter { title == null || it != ShareFolders.README }?.sorted()

    /** Null for shares without a title. */
    val invitation: Invitation? get() = title?.takeIf { languages.isNotEmpty() }?.let { Invitation(it, until, languages) }

    fun expired(today: LocalDate) = until != null && today > until

    /** Older records have no account and use the configured share folder. */
    fun belongsTo(settings: NextcloudSettings) =
        (server == null || server == settings.server) && (username == null || username == settings.username)

    fun encode(): String = JSONObject().put("folder", folder).put("linkAttempted", linkAttempted)
        .putOpt("files", files?.let { JSONObject(it) }).putOpt("created", created)
        .putOpt("server", server).putOpt("username", username).putOpt("destination", destination).putOpt("url", url)
        .putOpt("until", until?.toString()).putOpt("languages", languages.joinToString(",") { it.code }.ifEmpty { null }).toString()

    companion object {
        fun decode(value: String): ShareRecord {
            val json = JSONObject(value)
            fun text(name: String) = if (json.has(name)) json.getString(name) else null
            val files = json.optJSONObject("files")?.let { all -> all.keys().asSequence().associateWith(all::getLong) }
            return ShareRecord(json.getString("folder"), json.getBoolean("linkAttempted"), files,
                if (json.has("created")) json.getLong("created") else null,
                text("server"), text("username"), text("destination"), text("url"),
                text("until")?.let(LocalDate::parse), text("languages")?.split(',')?.mapNotNull(Language::of).orEmpty())
        }
    }
}

/** Records are written before the remote change they describe. */
interface LinkJournal {
    fun ids(): List<String>
    fun read(id: String): String?
    fun write(id: String, value: String)
    fun remove(id: String)
}
