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
            if (uris.isEmpty()) {
                result.text = "No images were provided."
                return@setOnClickListener
            }
            check.isEnabled = false
            result.text = "Checking cloud filename candidates…"
            worker.execute {
                val client = NextcloudReadOnly()
                val lines = names.mapIndexed { index, name ->
                    val candidates = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
                        .mapNotNull { PhotoReadOnlyMatcher.candidate(it, name) }
                    if (candidates.isEmpty()) {
                        "Photo ${index + 1}: invalid source folders or filename"
                    } else {
                        val responses = candidates.map { it to client.checkFile(
                            settings.server, settings.username, settings.appPassword, it
                        ) }
                        val found = responses.filter { it.second == NextcloudReadOnly.Result.Found }
                        "Photo ${index + 1} (${name}): " + when {
                            found.size > 1 -> "ambiguous: file exists in multiple configured folders"
                            found.size == 1 -> "candidate exists at ${found.single().first} (identity not verified)"
                            responses.any { it.second == NextcloudReadOnly.Result.Unauthorized } -> "permission denied"
                            responses.any { it.second == NextcloudReadOnly.Result.NetworkError } -> "network error"
                            responses.any { it.second is NextcloudReadOnly.Result.RemoteError } -> "server error"
                            else -> "not found in configured folders; check FolderSync mapping or sync status"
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
