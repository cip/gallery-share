package at.cip.galleryshare

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import at.cip.galleryshare.domain.SelectionSession
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.SelectedImageName
import at.cip.galleryshare.data.PhotoReadOnlyMatcher
import at.cip.galleryshare.data.NextcloudReadOnly
import at.cip.galleryshare.data.RemotePhotoMetadata
import at.cip.galleryshare.data.LocalPhotoSize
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
            text = "Configure your Nextcloud connection in Settings before checking the selected images."
        }
        val check = Button(this).apply {
            text = "Check selected photos (read-only)"
        }
        layout.addView(check)
        layout.addView(result)
        setContentView(layout)

        check.setOnClickListener {
            val settings = SecureConnectionStore(this).load()
            if (settings == null) {
                result.text = "Open Nextcloud settings and save the connection first."
                return@setOnClickListener
            }
            val names = uris.map { SelectedImageName.get(contentResolver, it) }
            val sizes = uris.map { LocalPhotoSize.bytes(contentResolver, it) }
            if (uris.isEmpty()) {
                result.text = "No images were provided."
                return@setOnClickListener
            }
            check.isEnabled = false
            result.text = "Checking cloud filename candidates…"
            worker.execute {
                val client = RemotePhotoMetadata()
                val lines = names.mapIndexed { index, name ->
                    val roots = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
                    val candidates = roots.mapNotNull { PhotoReadOnlyMatcher.candidate(it, name) }
                    if (candidates.isEmpty() || candidates.size != roots.size) {
                        "Photo ${index + 1}: invalid source mapping or filename"
                    } else {
                        val responses = candidates.map { path ->
                            path to client.probe(settings.server, settings.username, settings.appPassword, path)
                        }
                        val hits = responses.mapNotNull { (path, response) ->
                            (response as? RemotePhotoMetadata.Result.Present)?.let {
                                path to PhotoCandidateResolver.RemoteEntry(it.size)
                            }
                        }.toMap()
                        val outcome = PhotoCandidateResolver(
                            PhotoCandidateResolver.RemoteProbe { path -> hits[path] }
                        ).resolve(roots, name, sizes[index])
                        "Photo ${index + 1} (${name}): " + when {
                            responses.any { it.second == RemotePhotoMetadata.Result.Unauthorized } ->
                                "permission denied"
                            responses.any { it.second == RemotePhotoMetadata.Result.NetworkError ||
                                it.second is RemotePhotoMetadata.Result.HttpFailure } ->
                                "network or server error"
                            outcome == PhotoCandidateResolver.Outcome.Ambiguous ->
                                "ambiguous: multiple cloud candidates"
                            outcome == PhotoCandidateResolver.Outcome.Missing ->
                                "not found in configured directories; check FolderSync mapping/status"
                            outcome is PhotoCandidateResolver.Outcome.CandidateFound ->
                                if (outcome.sizeAgrees) "filename and size agree (identity not proven)"
                                else "filename candidate exists (size missing or differs; not verified)"
                            else -> "cannot resolve photo"
                        }
                    }
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        result.text = lines.joinToString("\n")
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

    private fun selectedUris(input: Intent?): List<Uri> {
        if (input == null) return emptyList()
        val result: List<Uri> = when (input.action) {
            Intent.ACTION_SEND -> listOfNotNull(input.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                input.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
            else -> emptyList()
        }
        return result.filter { it.scheme == "content" }.distinct()
    }
}
