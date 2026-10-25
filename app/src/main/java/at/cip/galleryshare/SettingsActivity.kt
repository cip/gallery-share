package at.cip.galleryshare

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import at.cip.galleryshare.data.NextcloudReadOnly
import java.util.concurrent.Executors

/**
 * Dedicated launcher screen for read-only connection diagnostics.
 * App passwords are not persisted; secure credential storage is a separate milestone.
 */
class SettingsActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        layout.addView(TextView(this).apply {
            text = "Gallery Share – Nextcloud connection"
            textSize = 23f
        })
        layout.addView(TextView(this).apply {
            text = "Configure and test your connection here. Sharing starts from your existing Android gallery."
        })
        val server = EditText(this).apply {
            hint = "https://cloud.example.org"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val user = EditText(this).apply {
            hint = "Nextcloud username"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val password = EditText(this).apply {
            hint = "Nextcloud app password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val status = TextView(this).apply {
            text = "Test only: credentials are not stored. No file mutations."
        }
        val check = Button(this).apply { text = "Check connection" }
        listOf(server, user, password, check, status).forEach(layout::addView)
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
                    if (isFinishing || isDestroyed) return@runOnUiThread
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
}
