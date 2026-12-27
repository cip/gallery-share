package at.cip.galleryshare.data

/** Checks address, sign-in and every configured folder, in that order. Only [prepareShareFolder] writes. */
class SetupCheck(private val settings: NextcloudSettings, private val client: ShareClient = ShareClient(settings)) {
    sealed interface Result {
        /** [subfolders] tells whether photos in subfolders can be found. */
        data class Ready(val folders: Int, val subfolders: Boolean,
                         val destination: ShareClient.Destination? = null) : Result
        data class MissingFolders(val paths: List<String>) : Result
        data class Failed(val reason: ShareFailure, val detail: String = "") : Result
    }

    fun run(): Result = try {
        client.signIn()
        val sources = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
        val folders = (sources + settings.shareDirectory).filter(String::isNotEmpty).distinct()
        val missing = folders.filterNot(client::folderExists)
        if (missing.isNotEmpty()) Result.MissingFolders(missing)
        else Result.Ready(folders.size, sources.all(client::canSearch),
            if (settings.shareDirectory.isEmpty()) null else client.destination())
    } catch (error: Exception) {
        Result.Failed(shareFailure(error), failureDetail(error))
    }

    sealed interface Creation {
        data class Created(val readme: Boolean) : Creation
        data class Failed(val reason: ShareFailure, val detail: String) : Creation
    }

    /** Creates or takes over the share folder. Call only after the user agreed. Sharing works without the Readme, so its failure is not fatal. */
    fun prepareShareFolder(readme: String): Creation {
        try {
            client.createDestination()
            client.writeMarker()
        } catch (_: IllegalArgumentException) {
            return Creation.Failed(ShareFailure.SETUP, "")
        } catch (error: Exception) {
            return Creation.Failed(shareFailure(error), failureDetail(error))
        }
        return Creation.Created(runCatching { client.writeReadme(readme) }.isSuccess)
    }
}
