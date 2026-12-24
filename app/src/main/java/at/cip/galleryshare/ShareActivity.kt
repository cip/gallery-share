package at.cip.galleryshare

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import at.cip.galleryshare.domain.SelectionSession
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.GalleryProbe
import at.cip.galleryshare.data.ChecksumProbe
import at.cip.galleryshare.data.PhotoReadOnlyMatcher
import at.cip.galleryshare.data.RemotePhotoMetadata
import at.cip.galleryshare.data.PhotoCandidateResolver
import java.util.concurrent.Executors

/** Gallery Share receiver. Configuration is available separately from the launcher. */
class ShareActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = selectedUris(intent)
        val selection = SelectionSession.from(uris.map(Uri::toString))
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        layout.addView(TextView(this).apply {
            textSize = 23f
            text = getString(R.string.app_name)
        })
        layout.addView(TextView(this).apply {
            textSize = 18f
            text = if (selection.photoIds.isEmpty()) getString(R.string.unsupported)
                else getString(R.string.selected_count, selection.photoIds.size)
        })
        layout.addView(TextView(this).apply {
            text = "This prototype accepts gallery photos but does not copy, upload or publish them yet."
        })
        layout.addView(Button(this).apply {
            text = "Nextcloud settings"
            setOnClickListener { startActivity(Intent(this@ShareActivity, SettingsActivity::class.java)) }
        })
        val result = TextView(this).apply {
            text = "Check reads each image locally. With saved settings it also checks Nextcloud metadata."
        }
        val check = Button(this).apply {
            text = "Check selected photos (read-only)"
        }
        layout.addView(check)
        layout.addView(result)
        setContentView(ScrollView(this).apply { addView(layout) })

        check.setOnClickListener {
            if (uris.isEmpty()) {
                result.text = "No images were provided."
                return@setOnClickListener
            }
            check.isEnabled = false
            result.text = "Checking images…"
            worker.execute {
                val settings = SecureConnectionStore(this).load()
                val client = RemotePhotoMetadata()
                val gallery = GalleryProbe(contentResolver)
                val checksums = ChecksumProbe()
                val lines = uris.mapIndexed { index, uri ->
                    if (Thread.currentThread().isInterrupted) return@execute
                    val sample = gallery.inspect(uri)
                    val name = sample.name
                    val available = listOfNotNull(
                        "name".takeIf { name != null }, "size".takeIf { sample.size != null },
                        "relative folder".takeIf { sample.hasDirectory },
                        "readable bytes".takeIf { sample.sha256 != null }
                    ).joinToString().ifEmpty { "none" }
                    val local = "Photo ${index + 1} • Available: $available\n"
                    if (sample.accessDenied) return@mapIndexed local +
                        "Read permission denied. Select the image again in your gallery."
                    if (sample.sha256 == null) return@mapIndexed local +
                        "Could not read the image (128 MiB limit). Try selecting it again."
                    if (settings == null) return@mapIndexed local + "Set up Nextcloud to compare."
                    if (name == null) return@mapIndexed local + "No usable filename from gallery."
                    val roots = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
                    val candidates = roots.mapNotNull { PhotoReadOnlyMatcher.candidate(it, name) }
                    if (candidates.isEmpty() || candidates.size != roots.size) {
                        local + "Invalid source mapping or filename"
                    } else {
                        val responses = candidates.map { path ->
                            if (Thread.currentThread().isInterrupted) return@execute
                            path to client.probe(settings.server, settings.username, settings.appPassword, path)
                        }
                        val hits = responses.mapNotNull { (path, response) ->
                            (response as? RemotePhotoMetadata.Result.Present)?.let {
                                path to PhotoCandidateResolver.RemoteEntry(it.size)
                            }
                        }.toMap()
                        val outcome = PhotoCandidateResolver(
                            PhotoCandidateResolver.RemoteProbe { path -> hits[path] }
                        ).resolve(roots, name, sample.size)
                        local + when {
                            responses.any { it.second == RemotePhotoMetadata.Result.Unauthorized } ->
                                "permission denied"
                            responses.any { it.second == RemotePhotoMetadata.Result.NetworkError ||
                                it.second is RemotePhotoMetadata.Result.HttpFailure } ->
                                "network or server error"
                            outcome == PhotoCandidateResolver.Outcome.Ambiguous ->
                                "ambiguous: multiple cloud candidates"
                            outcome == PhotoCandidateResolver.Outcome.Missing ->
                                "not found in configured directories; check FolderSync mapping/status"
                            outcome is PhotoCandidateResolver.Outcome.CandidateFound -> {
                                if (Thread.currentThread().isInterrupted) return@execute
                                val size = if (outcome.sizeAgrees) "Size agrees" else "Size missing or differs"
                                val comparison = when (checksums.inspect(settings, outcome.candidate.path, sample.sha256)) {
                                    ChecksumProbe.Observation.AGREES -> "SHA-256 agrees"
                                    ChecksumProbe.Observation.DIFFERS -> "SHA-256 differs"
                                    ChecksumProbe.Observation.OTHER_ONLY -> "other checksums only"
                                    ChecksumProbe.Observation.ABSENT -> "no checksum supplied"
                                    ChecksumProbe.Observation.FAILED -> "checksum check failed"
                                }
                                "$size; $comparison. Identity not verified."
                            }
                            else -> "cannot resolve photo"
                        }
                    }
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        result.text = lines.joinToString("\n\n")
                        check.text = "Check again"
                        check.isEnabled = true
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun selectedUris(input: Intent?): List<Uri> {
        if (input?.type?.startsWith("image/") != true) return emptyList()
        val result: List<*> = when (input.action) {
            Intent.ACTION_SEND -> listOfNotNull(input.getParcelableExtra<android.os.Parcelable>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> {
                input.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
            else -> return emptyList()
        }
        val streams = result.filterIsInstance<Uri>().ifEmpty {
            val clip = input.clipData ?: return emptyList()
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }
        return streams.filter { it.scheme == "content" }.distinct()
    }
}
