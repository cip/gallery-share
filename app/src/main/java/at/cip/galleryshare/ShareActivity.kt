package at.cip.galleryshare

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import at.cip.galleryshare.data.NextcloudReadOnly
import at.cip.galleryshare.domain.SelectionSession
import java.util.concurrent.Executors

/** Gallery share receiver with temporary, read-only Nextcloud connection diagnostics. */
class ShareActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = selectedUris(intent)
        val session = SelectionSession.from(uris.map(Uri::toString))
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
            text = if (session.photoIds.isEmpty()) getString(R.string.unsupported)
                else getString(R.string.selected_count, session.photoIds.size)
        })
        layout.addView(TextView(this).apply {
            text = "Read-only connection diagnostics. No uploads, copies or shares."
        })

        val server = EditText(this).apply { hint = "https://cloud.example.org"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        val user = EditText(this).apply { hint = "Nextcloud username"; inputType = InputType.TYPE_CLASS_TEXT }
        val password = EditText(this).apply { hint = "Nextcloud app password"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val status = TextView(this).apply { text = "Credentials are used for this test only and are not saved." }
        val check = Button(this).apply { text = "Check connection" }

        layout.addView(server)
        layout.addView(user)
        layout.addView(password)
        layout.addView(check)
        layout.addView(status)
        setContentView(layout)

        check.setOnClickListener {
            val base = server.text.toString()
            val account = user.text.toString()
            val secret = password.text.toString()
            status.text = "Checking…"
            check.isEnabled = false
            worker.execute {
                val result = NextcloudReadOnly().checkConnection(base, account, secret)
                runOnUiThread {
                    status.text = when (result) {
                        NextcloudReadOnly.Result.Found -> "Connected. Read-only endpoint is available."
                        NextcloudReadOnly.Result.Missing -> "Nextcloud files endpoint not found. Check server address."
                        NextcloudReadOnly.Result.Unauthorized -> "Access denied. Check username and app password."
                        NextcloudReadOnly.Result.InvalidConfiguration -> "Enter an HTTPS server URL, username and app password."
                        NextcloudReadOnly.Result.NetworkError -> "Connection failed. Check network and TLS certificate."
                        is NextcloudReadOnly.Result.RemoteError -> "Server returned HTTP ${result.status}."
                    }
                    check.isEnabled = true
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
