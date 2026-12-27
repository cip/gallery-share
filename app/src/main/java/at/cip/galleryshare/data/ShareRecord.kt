package at.cip.galleryshare.data

import org.json.JSONObject

/** Durable, encrypted record of one app-created folder. The random folder name proves ownership. */
data class ShareRecord(
    val folder: String,
    val linkAttempted: Boolean = false,
    /** Expected copies by name and size. Null for shares created before this was recorded. */
    val files: Map<String, Long>? = null,
    val created: Long? = null,
    val server: String? = null,
    val username: String? = null,
    val destination: String? = null,
    val url: String? = null
) {
    /** Older records have no account and use the configured share folder. */
    fun belongsTo(settings: NextcloudSettings) =
        (server == null || server == settings.server) && (username == null || username == settings.username)

    fun encode(): String = JSONObject().put("folder", folder).put("linkAttempted", linkAttempted)
        .putOpt("files", files?.let { JSONObject(it) }).putOpt("created", created)
        .putOpt("server", server).putOpt("username", username).putOpt("destination", destination).putOpt("url", url).toString()

    companion object {
        fun decode(value: String): ShareRecord {
            val json = JSONObject(value)
            fun text(name: String) = if (json.has(name)) json.getString(name) else null
            val files = json.optJSONObject("files")?.let { all -> all.keys().asSequence().associateWith(all::getLong) }
            return ShareRecord(json.getString("folder"), json.getBoolean("linkAttempted"), files,
                if (json.has("created")) json.getLong("created") else null,
                text("server"), text("username"), text("destination"), text("url"))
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
