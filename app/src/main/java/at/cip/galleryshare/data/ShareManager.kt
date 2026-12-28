package at.cip.galleryshare.data

import okhttp3.OkHttpClient

/** Lists app-created shares and removes them. Never touches photo folders or the share folder itself. */
class ShareManager(
    private val settings: NextcloudSettings,
    private val journal: LinkJournal,
    private val http: OkHttpClient? = null
) {
    data class Item(val id: String, val record: ShareRecord)

    /** [hidden] counts records of another account and records that can no longer be read. */
    data class Overview(val items: List<Item>, val hidden: Int)

    sealed interface Result {
        data class Link(val link: PublicLink) : Result
        data object Removed : Result
        /** The link is gone, but the folder holds something this app did not put there. */
        data object FolderKept : Result
        /** The folder was moved or renamed in Nextcloud. Its link still works. */
        data object Moved : Result
        /** As [Moved], but the link is gone. The app no longer knows where the copies are. */
        data object MovedRevoked : Result
        data object NoLink : Result
        data class Failed(val reason: ShareFailure, val detail: String = "") : Result
    }

    fun overview(): Overview {
        val ids = journal.ids()
        val items = ids.mapNotNull { id ->
            runCatching { journal.read(id)?.let(ShareRecord::decode) }.getOrNull()
                ?.takeIf { it.belongsTo(settings) }?.let { Item(id, it) }
        }
        // Folder names start with the date, which orders records without a timestamp.
        return Overview(items.sortedWith(compareByDescending<Item> { it.record.folder.take(17) }
            .thenByDescending { it.record.created ?: 0L }), ids.size - items.size)
    }

    /** Reads the current link, so a link removed or restricted in Nextcloud is never sent. */
    fun link(id: String): Result = locked(id) { record, cloud ->
        if (cloud.list(record.folder) == null) {
            return@locked if (cloud.hasMovedLink(record.folder, record.url)) Result.Moved else Result.NoLink
        }
        val link = cloud.findLink(record.folder) ?: return@locked Result.NoLink
        cloud.requirePublic(link)
        Result.Link(link)
    }

    fun remove(id: String): Result = locked(id) { record, cloud ->
        if (cloud.list(record.folder) == null) {
            if (cloud.hasMovedLink(record.folder, record.url)) {
                cloud.removeMovedLinks(record.folder, record.url)
                journal.remove(id)
                return@locked Result.MovedRevoked
            }
            // An interrupted start can leave the app folder without the titled folder.
            if (record.title != null) {
                val rest = cloud.list(ShareFolders.appFolder(record.folder))
                if (!rest.isNullOrEmpty()) return@locked Result.FolderKept
                if (rest != null) cloud.deleteFolder(record.folder)
            }
        } else {
            cloud.removeLinks(record.folder)
            // List again after revocation, directly before the only delete.
            val present = cloud.list(record.folder).orEmpty()
            val owned = if (record.files != null) present.all { (name, size) -> record.files[name] == size }
                // Without a file list, only delete what is demonstrably a copy of an existing original.
                else present.isEmpty() || cloud.findSources(present.map { LinkPublisher.Photo(it.key, it.value) })
                    .sources.values.all { it is ShareClient.Source.Verified || it is ShareClient.Source.Ambiguous }
            val alone = record.title == null ||
                cloud.list(ShareFolders.appFolder(record.folder))?.keys == setOf(record.title)
            if (!owned || !alone) return@locked Result.FolderKept
            cloud.deleteFolder(record.folder)
            if (cloud.list(ShareFolders.appFolder(record.folder)) != null) throw ShareStopped(ShareFailure.INCOMPLETE)
        }
        journal.remove(id)
        Result.Removed
    }

    /**
     * Removes one share after another with the same checks as [remove]. Stops as soon as the server cannot
     * be used at all, so ids that were not tried are missing in the result.
     */
    fun removeAll(ids: List<String>, onStep: (Int) -> Unit = {}): Map<String, Result> {
        val results = linkedMapOf<String, Result>()
        for ((index, id) in ids.withIndex()) {
            onStep(index)
            val result = remove(id)
            results[id] = result
            // Further attempts would fail too, and rejected sign-ins make the server block this device.
            if (result is Result.Failed && result.reason in UNUSABLE) break
        }
        return results
    }

    private fun locked(id: String, action: (ShareRecord, ShareClient) -> Result): Result =
        synchronized(LinkPublisher.LOCK) {
            try {
                val record = journal.read(id)?.let(ShareRecord::decode) ?: return@synchronized Result.Removed
                if (!record.belongsTo(settings)) throw ShareStopped(ShareFailure.SETUP)
                val target = settings.copy(shareDirectory = record.destination ?: settings.shareDirectory)
                try {
                    ShareFolders(target)
                } catch (_: IllegalArgumentException) {
                    throw ShareStopped(ShareFailure.SETUP)
                }
                action(record, if (http == null) ShareClient(target) else ShareClient(target, http))
            } catch (error: Exception) {
                Result.Failed(shareFailure(error), failureDetail(error))
            }
        }

    private companion object {
        val UNUSABLE = setOf(ShareFailure.SIGN_IN, ShareFailure.OFFLINE, ShareFailure.CERTIFICATE,
            ShareFailure.NOT_NEXTCLOUD, ShareFailure.UNAVAILABLE)
    }
}
