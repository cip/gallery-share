package at.cip.galleryshare

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.ShareFailure
import at.cip.galleryshare.data.ShareManager
import at.cip.galleryshare.data.ShareManager.Result
import at.cip.galleryshare.data.ShareRecord
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

/** Links created by this app, with send, copy and confirmed removal. */
class SharesActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var rows: LinearLayout
    private var dialog: AlertDialog? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        layout.addView(TextView(this).apply {
            setText(R.string.my_links)
            textSize = 23f
        })
        status = TextView(this).apply { accessibilityLiveRegion = TextView.ACCESSIBILITY_LIVE_REGION_POLITE }
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(status)
        layout.addView(rows)
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(layout) })
        run { refresh("") }
    }

    /** Loads records on the worker, then shows [message] and the current list. */
    private fun refresh(message: String) {
        val store = SecureConnectionStore(this)
        val overview = store.load()?.let { ShareManager(it, store.journal()).overview() }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            busy = false
            rows.removeAllViews()
            overview?.items?.forEach { addRow(it) }
            status.text = listOfNotNull(
                message.takeIf { it.isNotEmpty() },
                getString(R.string.setup_needed_links).takeIf { overview == null },
                getString(R.string.no_links).takeIf { overview != null && overview.items.isEmpty() },
                overview?.hidden?.takeIf { it > 0 }?.let { getString(R.string.hidden_links, it) }
            ).joinToString("\n\n")
        }
    }

    private fun addRow(item: ShareManager.Item) {
        val record = item.record
        rows.addView(TextView(this).apply {
            text = title(record)
            textSize = 18f
            setPadding(0, (20 * resources.displayMetrics.density).toInt(), 0, 0)
        })
        rows.addView(TextView(this).apply {
            val names = record.files?.keys?.sorted().orEmpty()
            text = listOfNotNull(
                getString(R.string.unfinished_link).takeIf { !record.linkAttempted },
                names.take(3).joinToString().takeIf { it.isNotEmpty() }?.let { if (names.size > 3) "$it…" else it }
            ).joinToString("\n")
        })
        if (record.linkAttempted) {
            addButton(R.string.send_link) { withLink(item) { link ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, link), getString(R.string.send_link)))
            } }
            addButton(R.string.copy_link) { withLink(item) { link ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), link))
                status.setText(R.string.link_copied)
            } }
        }
        addButton(R.string.remove_link) {
            dialog = AlertDialog.Builder(this).setTitle(title(record)).setMessage(R.string.confirm_remove)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.remove_link) { _, _ -> remove(item) }.show()
        }
    }

    private fun title(record: ShareRecord): String {
        val date = record.created?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) }
            ?: record.folder.removePrefix("Photos ").take(10)
        return if (record.files == null) date else resources.getQuantityString(R.plurals.link_title, record.files.size, date, record.files.size)
    }

    private fun addButton(label: Int, action: () -> Unit) = rows.addView(Button(this).apply {
        setText(label)
        setOnClickListener { if (!busy) action() }
    })

    private fun withLink(item: ShareManager.Item, use: (String) -> Unit) {
        status.setText(R.string.checking_link)
        run {
            val result = manager()?.link(item.id)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                busy = false
                status.text = ""
                if (result is Result.Link) use(result.link.url) else status.text = describe(result)
            }
        }
    }

    private fun remove(item: ShareManager.Item) {
        if (busy) return
        status.setText(R.string.removing_link)
        run { refresh(describe(manager()?.remove(item.id))) }
    }

    private fun manager(): ShareManager? {
        val store = SecureConnectionStore(this)
        return store.load()?.let { ShareManager(it, store.journal()) }
    }

    private fun describe(result: Result?): String = withDetail(when (result) {
        null -> R.string.setup_needed_links
        is Result.Link -> R.string.link_copied
        Result.Removed -> R.string.link_removed
        Result.FolderKept -> R.string.folder_kept
        Result.Moved -> R.string.link_moved
        Result.MovedRevoked -> R.string.moved_revoked
        Result.NoLink -> R.string.no_active_link
        is Result.Failed -> when (result.reason) {
            // These explanations mention creating a link elsewhere.
            ShareFailure.NETWORK, ShareFailure.INCOMPLETE, ShareFailure.LINK_DENIED -> R.string.manage_retry
            else -> result.reason.text()
        }
    }, (result as? Result.Failed)?.detail.orEmpty())

    private fun run(action: () -> Unit) {
        busy = true
        worker.execute(action)
    }

    override fun onDestroy() {
        dialog?.dismiss()
        // Let a started removal finish. Its record stays until the server confirms it.
        worker.shutdown()
        super.onDestroy()
    }
}
