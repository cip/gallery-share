package at.cip.galleryshare

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import at.cip.galleryshare.data.NextcloudSettings
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.ShareFailure
import at.cip.galleryshare.data.ShareManager
import at.cip.galleryshare.data.ShareManager.Result
import at.cip.galleryshare.data.SharePreview
import at.cip.galleryshare.data.ShareRecord
import at.cip.galleryshare.domain.MediaCount
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Links created by this app, with send, copy and confirmed removal. */
class SharesActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val previewWorker = Executors.newSingleThreadExecutor()
    private val previews = mutableMapOf<String, Bitmap>()
    private lateinit var status: TextView
    private lateinit var rows: LinearLayout
    private var dialog: AlertDialog? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.links)
        status = findViewById(R.id.status)
        rows = findViewById(R.id.rows)
        run { refresh("") }
    }

    /** Loads records on the worker, then shows [message] and the current list. */
    private fun refresh(message: String) {
        val store = SecureConnectionStore(this)
        val settings = store.load()
        val overview = settings?.let { ShareManager(it, store.journal()).overview() }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            busy = false
            rows.removeAllViews()
            overview?.items?.forEach { addRow(it, settings) }
            status.text = listOfNotNull(
                message.takeIf { it.isNotEmpty() },
                getString(R.string.setup_needed_links).takeIf { overview == null },
                getString(R.string.no_links).takeIf { overview != null && overview.items.isEmpty() },
                overview?.hidden?.takeIf { it > 0 }?.let { getString(R.string.hidden_links, it) }
            ).joinToString("\n\n")
        }
    }

    private fun addRow(item: ShareManager.Item, settings: NextcloudSettings) {
        val record = item.record
        val row = layoutInflater.inflate(R.layout.link_row, rows, false)
        rows.addView(row)
        row.findViewById<TextView>(R.id.title).text = title(record)
        val expired = record.expired(LocalDate.now())
        row.findViewById<TextView>(R.id.names).text = listOfNotNull(
            if (record.title == null) record.photos?.joinToString() else dateAndCount(record),
            when {
                !record.linkAttempted -> getString(R.string.unfinished_link)
                expired -> getString(R.string.expired)
                else -> record.until?.let { getString(R.string.online_until, it) }
            }
        ).joinToString("\n")
        fun button(id: Int, visible: Boolean, action: () -> Unit) = row.findViewById<View>(id).run {
            visibility = if (visible) View.VISIBLE else View.GONE
            setOnClickListener { if (!busy) action() }
        }
        fun share(id: Int, use: (String) -> Unit) = button(id, record.linkAttempted && !expired) {
            val invitation = record.invitation
            if (invitation == null) withLink(item, use) else PopupMenu(this, row.findViewById(id)).apply {
                menu.add(R.string.text_and_link).setOnMenuItemClickListener {
                    withLink(item) { link -> use(invitation.message(MediaCount.of(record.photos.orEmpty()), link, creditEnabled())) }
                    true
                }
                menu.add(R.string.only_link).setOnMenuItemClickListener {
                    withLink(item, use)
                    true
                }
            }.show()
        }
        share(R.id.send) { text ->
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text), getString(R.string.send_link)))
        }
        share(R.id.copy) { text ->
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
            status.setText(R.string.copied)
        }
        button(R.id.remove, true) {
            dialog = AlertDialog.Builder(this).setTitle(title(record)).setMessage(R.string.confirm_remove)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.remove_link) { _, _ -> remove(item) }.show()
        }
        showPreview(row.findViewById(R.id.preview), item, settings)
    }

    /** Previews stay in memory only. Without one, the tile stays empty. */
    private fun showPreview(image: ImageView, item: ShareManager.Item, settings: NextcloudSettings) {
        image.clipToOutline = true
        previews[item.id]?.let { return image.setImageBitmap(it) }
        previewWorker.execute {
            val data = SharePreview(settings).load(item.record) ?: return@execute
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return@execute
            runOnUiThread {
                previews[item.id] = bitmap
                image.setImageBitmap(bitmap)
            }
        }
    }

    private fun title(record: ShareRecord): String = record.title ?: dateAndCount(record)

    private fun dateAndCount(record: ShareRecord): String {
        val date = record.created?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(it)) }
            ?: record.folder.removePrefix("Photos ").take(10)
        val media = MediaCount.of(record.photos ?: return date)
        return getString(R.string.link_title, date, media.text(this))
    }

    private fun withLink(item: ShareManager.Item, use: (String) -> Unit) {
        if (busy) return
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
        previewWorker.shutdownNow()
        super.onDestroy()
    }
}
