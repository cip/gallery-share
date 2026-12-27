package at.cip.galleryshare.data

import at.cip.galleryshare.domain.Event
import at.cip.galleryshare.domain.Match
import at.cip.galleryshare.domain.SharingReducer
import at.cip.galleryshare.domain.SharingState
import at.cip.galleryshare.domain.Stage
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Durable record written before each remote change that cannot be safely repeated from memory. */
interface LinkJournal {
    fun read(id: String): String?
    fun write(id: String, value: String)
}

/**
 * Turns one selection into one link. Every retry first reads the server state. After a link may have
 * been created, its folder is never written again, so an existing link cannot expose a partial set.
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
        data class Unresolved(val missing: List<String>, val different: List<String>) : Outcome
        data class Failed(val reason: ShareFailure) : Outcome
    }

    private data class Job(val folder: String, val linkAttempted: Boolean = false) {
        fun encode() = JSONObject().put("folder", folder).put("linkAttempted", linkAttempted).toString()

        companion object {
            fun decode(value: String) = JSONObject(value).let { Job(it.getString("folder"), it.getBoolean("linkAttempted")) }
        }
    }

    @Volatile private var cancelled = false
    @Volatile private var client: ShareClient? = null

    fun cancel() {
        cancelled = true
        client?.cancel()
    }

    fun publish(selection: List<Photo>, progress: (SharingState) -> Unit = {}): Outcome = synchronized(LOCK) {
        try {
            run(selection, progress)
        } catch (error: Exception) {
            Outcome.Failed(if (cancelled) ShareFailure.CANCELLED else shareFailure(error))
        }
    }

    private fun run(photos: List<Photo>, progress: (SharingState) -> Unit): Outcome {
        if (photos.isEmpty()) throw ShareStopped(ShareFailure.EMPTY)
        if (photos.size > MAX_PHOTOS) throw ShareStopped(ShareFailure.LIMIT)
        // One folder cannot hold two files with the same name, so at most one of them can be found.
        val duplicates = photos.groupBy { TestFolders.nfc(it.name) }.filterValues { it.size > 1 }.keys
        if (duplicates.isNotEmpty()) return Outcome.Unresolved(emptyList(), duplicates.toList())
        val cloud = try {
            TestFolders(settings)
            if (http == null) ShareClient(settings) else ShareClient(settings, http)
        } catch (_: IllegalArgumentException) {
            throw ShareStopped(ShareFailure.SETUP)
        }
        client = cloud
        if (cancelled) throw ShareStopped(ShareFailure.CANCELLED)

        val expected = photos.associate { TestFolders.nfc(it.name) to it.size }
        val id = jobId(photos)
        var job = journal.read(id)?.let(Job::decode)
        if (job?.linkAttempted == true && cloud.list(job.folder) == expected) {
            cloud.findLink(job.folder)?.let {
                cloud.requirePublic(it)
                return Outcome.Shared(it, photos.size)
            }
        }

        var state = SharingState(photos.map(Photo::key).toSet())
        fun advance(event: Event) {
            state = SharingReducer.step(state, event)
            progress(state)
        }
        advance(Event.Check)
        cloud.requireSourceFolder()
        cloud.requireDestination()
        val sources = photos.associateWith { cloud.findSource(it.name, it.size) }
        advance(Event.Checked(sources.entries.associate { (photo, source) ->
            photo.key() to if (source is ShareClient.Source.Verified) Match.FOUND else Match.MISSING
        }))
        if (state.stage != Stage.READY) return Outcome.Unresolved(
            sources.filterValues { it == ShareClient.Source.Missing }.keys.map(Photo::name),
            sources.filterValues { it == ShareClient.Source.Different }.keys.map(Photo::name)
        )

        var present = job?.let { cloud.list(it.folder) }
        val reusable = job != null && if (job.linkAttempted) present == expected
            else present.orEmpty().all { (name, size) -> expected[name] == size }
        if (!reusable) {
            job = Job(newFolder())
            journal.write(id, job.encode())
            present = null
        }
        val folder = requireNotNull(job).folder
        if (present == null) cloud.createFolder(folder)
        for ((photo, source) in sources) {
            if (TestFolders.nfc(photo.name) !in present.orEmpty()) cloud.copy(source as ShareClient.Source.Verified, folder)
            advance(Event.Copied(photo.key()))
        }

        if (cloud.list(folder) != expected) throw ShareStopped(ShareFailure.INCOMPLETE)
        photos.forEach { advance(Event.Verified(it.key())) }
        check(state.stage == Stage.PUBLISHING)

        val link = cloud.findLink(folder) ?: run {
            journal.write(id, job.copy(linkAttempted = true).encode())
            cloud.createLink(folder)
            cloud.findLink(folder) ?: throw ShareStopped(ShareFailure.LINK_DENIED)
        }
        cloud.requirePublic(link)
        advance(Event.Published(link.url))
        return Outcome.Shared(link, photos.size)
    }

    private fun jobId(photos: List<Photo>): String {
        val account = listOf(settings.server, settings.username, settings.testSource, settings.testDestination)
        val key = (account + photos.map(Photo::key).sorted()).joinToString("\n")
        return requireNotNull(GalleryProbe.sha256(key.byteInputStream()))
    }

    companion object {
        const val MAX_PHOTOS = 100
        private val LOCK = Any()

        /** Recipients see this name, so it stays readable. The random part prevents collisions. */
        private fun randomFolder(): String {
            val random = ByteArray(8).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            return "Photos ${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())} $random"
        }
    }
}

private fun LinkPublisher.Photo.key() = "$size $name"
