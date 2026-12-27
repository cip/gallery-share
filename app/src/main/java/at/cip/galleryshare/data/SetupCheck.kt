package at.cip.galleryshare.data

/** Read-only check of address, sign-in and every configured folder, in that order. */
class SetupCheck(private val settings: NextcloudSettings, private val client: ShareClient = ShareClient(settings)) {
    sealed interface Result {
        data class Ready(val folders: Int) : Result
        data class MissingFolders(val paths: List<String>) : Result
        data class Failed(val reason: ShareFailure) : Result
    }

    fun run(): Result = try {
        client.signIn()
        val folders = (SecureConnectionStore.sourceDirectories(settings.sourceDirectory) +
            settings.testSource + settings.testDestination).filter(String::isNotEmpty).distinct()
        val missing = folders.filterNot(client::folderExists)
        if (missing.isEmpty()) Result.Ready(folders.size) else Result.MissingFolders(missing)
    } catch (error: Exception) {
        Result.Failed(shareFailure(error))
    }
}
