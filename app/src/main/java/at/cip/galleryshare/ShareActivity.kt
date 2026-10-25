package at.cip.galleryshare

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import at.cip.galleryshare.domain.SelectionSession

/** Gallery Share receiver. Configuration is available separately from the launcher. */
class ShareActivity : Activity() {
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
        setContentView(layout)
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
