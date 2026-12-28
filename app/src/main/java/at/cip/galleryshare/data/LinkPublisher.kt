package at.cip.galleryshare.data

import at.cip.galleryshare.domain.Event
import at.cip.galleryshare.domain.Invitation
import at.cip.galleryshare.domain.Match
import at.cip.galleryshare.domain.SharingReducer
import at.cip.galleryshare.domain.SharingState
import at.cip.galleryshare.domain.Stage
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Turns one selection into one link. Every retry first reads the server state. After a link may have
 * been created, no photo is copied into its folder again, so an existing link cannot expose a partial
 * set. Only the Readme is added then, because it contains the link. The link is offered after that.
 */
class LinkPublisher(
    private val settings: NextcloudSettings,
    private val journal: LinkJournal,
    private val http: OkHttpClient? = null,
    private val newFolder: () -> String = ::randomFolder
) {
    data class Photo(val name: String, val size: Long)

    sealed interface Outcome {
        data class Shared(val link: PublicLink, val count: Int) : Outcome
        data class Unresolved(
            val missing: List<String> = emptyList(),
            val different: List<String> = emptyList(),
            /** Paths of photos found more than once. */
            val ambiguous: List<String> = emptyList(),
            /** Different selected photos with the same name. One folder cannot hold both. */
            val sameName: List<String> = emptyList(),
            val subfolders: Boolean = true
        ) : Outcome
        data class Failed(val reason: ShareFailure, val detail: String = "") : Outcome
    }

    @Volatile private var cancelled = false
    @Volatile private var client: ShareClient? = null

    fun cancel() {
        cancelled = true
        client?.cancel()
    }

    fun publish(selection: List<Photo>, invitation: Invitation, progress: (SharingState) -> Unit = {}): Outcome = synchronized(LOCK) {
        try {
            run(selection, invitation, progress)
        } catch (error: Exception) {
            Outcome.Failed(if (cancelled) ShareFailure.CANCELLED else shareFailure(error), failureDetail(error))
        }
    }

    private fun run(photos: List<Photo>, invitation: Invitation, progress: (SharingState) -> Unit): Outcome {
        if (photos.isEmpty()) throw ShareStopped(ShareFailure.EMPTY)
        if (photos.size > MAX_PHOTOS) throw ShareStopped(ShareFailure.LIMIT)
        val duplicates = photos.groupBy { ShareFolders.nfc(it.name) }.filterValues { it.size > 1 }.keys
        if (photos.any { it.name.equals(ShareFolders.README, true) }) throw ShareStopped(ShareFailure.EMPTY)
        if (duplicates.isNotEmpty()) return Outcome.Unresolved(sameName = duplicates.toList())
        val cloud = try {
            ShareFolders(settings)
            if (http == null) ShareClient(settings) else ShareClient(settings, http)
        } catch (_: IllegalArgumentException) {
            throw ShareStopped(ShareFailure.SETUP)
        }
        client = cloud
        if (cancelled) throw ShareStopped(ShareFailure.CANCELLED)

        val expected = photos.associate { ShareFolders.nfc(it.name) to it.size }
        // Another title, date or language is another share.
        val id = jobId(photos, invitation)
        var job = journal.read(id)?.let(ShareRecord::decode)
        if (job?.linkAttempted == true) {
            val present = cloud.list(job.folder)
            if (present != null && present - ShareFolders.README == expected) cloud.findLink(job.folder)?.let {
                // A Readme for another address cannot be corrected, so such a folder is not used again.
                if (ShareFolders.README !in present || it.url == job?.url) {
                    return finish(cloud, id, requireNotNull(job), it, expected, invitation, present)
                }
            }
        }

        var state = SharingState(photos.map(Photo::key).toSet())
        fun advance(event: Event) {
            state = SharingReducer.step(state, event)
            progress(state)
        }
        advance(Event.Check)
        cloud.requireSourceFolders()
        cloud.requireDestination()
        val lookup = cloud.findSources(photos)
        val sources = lookup.sources
        advance(Event.Checked(sources.entries.associate { (photo, source) ->
            photo.key() to if (source is ShareClient.Source.Verified) Match.FOUND else Match.MISSING
        }))
        if (state.stage != Stage.READY) return Outcome.Unresolved(
            sources.filterValues { it == ShareClient.Source.Missing }.keys.map(Photo::name),
            sources.filterValues { it == ShareClient.Source.Different }.keys.map(Photo::name),
            sources.values.filterIsInstance<ShareClient.Source.Ambiguous>().flatMap { it.paths },
            subfolders = lookup.subfolders
        )

        var present = job?.let { cloud.list(it.folder) }
        val reusable = job != null && if (job.linkAttempted) present == expected
            else present.orEmpty().all { (name, size) -> expected[name] == size }
        if (!reusable) {
            // Keep an abandoned folder in the list, because its link may still be active.
            if (job != null && (present != null || job.linkAttempted)) journal.write("old ${job.folder}", job.encode())
            job = ShareRecord("${newFolder()}/${invitation.title}", false, expected, System.currentTimeMillis(),
                settings.server, settings.username, settings.shareDirectory,
                until = invitation.until, languages = invitation.languages)
            journal.write(id, job.encode())
            present = null
        }
        val folder = requireNotNull(job).folder
        if (present == null) cloud.createFolder(folder)
        for ((photo, source) in sources) {
            if (ShareFolders.nfc(photo.name) !in present.orEmpty()) cloud.copy(source as ShareClient.Source.Verified, folder)
            advance(Event.Copied(photo.key()))
        }

        if (cloud.list(folder) != expected) throw ShareStopped(ShareFailure.INCOMPLETE)
        photos.forEach { advance(Event.Verified(it.key())) }
        check(state.stage == Stage.PUBLISHING)

        val link = cloud.findLink(folder) ?: run {
            journal.write(id, job.copy(linkAttempted = true).encode())
            cloud.createLink(folder, invitation.until)
            cloud.findLink(folder) ?: throw ShareStopped(ShareFailure.LINK_DENIED)
        }
        return finish(cloud, id, job, link, expected, invitation, expected).also { advance(Event.Published(link.url)) }
    }

    /** Adds the Readme with the link if it is missing. Every step can be repeated after an interruption. */
    private fun finish(cloud: ShareClient, id: String, job: ShareRecord, link: PublicLink, photos: Map<String, Long>,
                       invitation: Invitation, present: Map<String, Long>): Outcome {
        val note = invitation.readme(link.url)
        val files = photos + (ShareFolders.README to note.toByteArray().size.toLong())
        // Recorded before the upload, so removal recognizes the Readme in any case.
        journal.write(id, job.copy(linkAttempted = true, url = link.url, files = files).encode())
        requireDuration(link, invitation)
        if (present != files) {
            if (ShareFolders.README !in present) cloud.writeNote(job.folder, note)
            if (cloud.list(job.folder) != files) throw ShareStopped(ShareFailure.INCOMPLETE)
        }
        cloud.requirePublic(link)
        return Outcome.Shared(link, photos.size)
    }

    /** Never promise recipients a later date than the server allows. */
    private fun requireDuration(link: PublicLink, invitation: Invitation) {
        val until = invitation.until ?: return
        if (link.expires != null && link.expires <= until.toString()) throw ShareStopped(ShareFailure.DURATION)
    }

    private fun jobId(photos: List<Photo>, invitation: Invitation): String {
        val account = listOf(settings.server, settings.username, settings.shareDirectory)
        val key = (account + invitation.title + invitation.until.toString() + invitation.languages.map { it.code } +
            photos.map(Photo::key).sorted()).joinToString("\n")
        return MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MAX_PHOTOS = 100
        /** Publishing and removal must not overlap. */
        internal val LOCK = Any()

        /** Holds the titled folder that recipients see. The random part proves ownership. */
        private fun randomFolder(): String {
            val random = ByteArray(8).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            return "Photos ${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())} $random"
        }
    }
}

private fun LinkPublisher.Photo.key() = "$size $name"
