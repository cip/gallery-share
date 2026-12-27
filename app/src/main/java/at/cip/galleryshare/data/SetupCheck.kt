package at.cip.galleryshare.data

/** Read-only check of address, sign-in and every configured folder, in that order. */
class SetupCheck(private val settings: NextcloudSettings, private val client: ShareClient = ShareClient(settings)) {
    sealed interface Result {
        /** [subfolders] tells whether photos in subfolders can be found. */
        data class Ready(val folders: Int, val subfolders: Boolean) : Result
        data class MissingFolders(val paths: List<String>) : Result
        data class Failed(val reason: ShareFailure, val detail: String = "") : Result
    }

    fun run(): Result = try {
        client.signIn()
        val sources = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
        val folders = (sources + settings.shareDirectory).filter(String::isNotEmpty).distinct()
        val missing = folders.filterNot(client::folderExists)
        if (missing.isEmpty()) Result.Ready(folders.size, sources.all(client::canSearch)) else Result.MissingFolders(missing)
    } catch (error: Exception) {
        Result.Failed(shareFailure(error), failureDetail(error))
    }
}
