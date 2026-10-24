package at.cip.galleryshare

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import at.cip.galleryshare.domain.SelectionSession

/** First thin Android share-target slice. No storage permissions or remote mutations. */
class ShareActivity : Activity() {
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
            text = getString(R.string.prototype)
        })
        setContentView(layout)
    }

    private fun selectedUris(input: Intent?): List<Uri> {
        if (input == null) return emptyList()
        val action = input.action
        val result = when (action) {
            Intent.ACTION_SEND -> listOfNotNull(
                androidx.corelessGetStream(input)
            )
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                input.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
            else -> emptyList()
        }
        return result.filter { it.scheme == "content" }.distinct()
    }
}

private object androidx {
    /** Android framework API used without extra dependencies. */
    fun corelessGetStream(input: Intent): Uri? {
        @Suppress("DEPRECATION")
        return input.getParcelableExtra(Intent.EXTRA_STREAM)
    }
}