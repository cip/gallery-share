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
import android.widget.Button
import android.widget.CheckBox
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

/** Main screen: links created by this app, with send, copy and confirmed removal of one or several. */
class SharesActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val previewWorker = Executors.newSingleThreadExecutor()
    private val previews = mutableMapOf<String, Bitmap>()
    private lateinit var status: TextView
    private lateinit var rows: LinearLayout
    private var dialog: AlertDialog? = null
    private var busy = false
    private var items = emptyList<ShareManager.Item>()
    private val views = mutableMapOf<String, View>()
    /** Selected ids, or null while not selecting. */
    private var selection: Set<String>? = null
    /** A removal result that arrived while the screen was hidden is shown on return. */
    private var notice = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.links)
        status = findViewById(R.id.status)
        rows = findViewById(R.id.rows)
        findViewById<View>(R.id.settings).setOnClickListener { openSettings() }
        findViewById<View>(R.id.set_up).setOnClickListener { openSettings() }
        findViewById<View>(R.id.cancel_selection).setOnClickListener { select(null) }
        findViewById<View>(R.id.select).setOnClickListener {
            if (busy) return@setOnClickListener
            val all = items.map { it.id }.toSet()
            select(if (selection == null || selection == all) emptySet() else all)
        }
        findViewById<View>(R.id.remove_selected).setOnClickListener {
            if (!busy) confirmRemoval(items.filter { it.id in selection.orEmpty() })
        }
    }

    /** Settings and links may have changed in the meantime. */
    override fun onStart() {
        super.onStart()
        if (!busy) run { refresh(notice) }
    }

    override fun onStop() {
        notice = ""
        super.onStop()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (selection != null) select(null) else super.onBackPressed()
    }

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun say(text: String) {
        status.text = text
        status.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    /** Switches between the normal list and selecting. */
    private fun select(ids: Set<String>?) {
        selection = ids
        fun show(id: Int, visible: Boolean) { findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE }
        findViewById<TextView>(R.id.heading).text =
            if (ids == null) getString(R.string.my_links) else getString(R.string.selected_count, ids.size)
        show(R.id.select, items.isNotEmpty())
        findViewById<Button>(R.id.select).setText(when {
            ids == null -> R.string.select
            ids.size == items.size -> R.string.select_none
            else -> R.string.select_all
        })
        show(R.id.settings, ids == null)
        show(R.id.cancel_selection, ids != null)
        // Appears with the first selected entry.
        show(R.id.remove_selected, !ids.isNullOrEmpty())
        for ((id, row) in views) {
            row.findViewById<View>(R.id.actions).visibility = if (ids == null) View.VISIBLE else View.GONE
            row.findViewById<CheckBox>(R.id.selected).run {
                visibility = if (ids == null) View.GONE else View.VISIBLE
                isChecked = ids != null && id in ids
            }
            row.isClickable = ids != null
        }
    }

    private fun toggle(id: String) {
        val ids = selection.orEmpty()
        select(if (id in ids) ids - id else ids + id)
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
            views.clear()
            items = overview?.items.orEmpty()
            items.forEach { addRow(it, settings!!) }
            select(selection?.intersect(items.map { it.id }.toSet())?.takeIf { items.isNotEmpty() })
            findViewById<View>(R.id.set_up).visibility = if (overview == null) View.VISIBLE else View.GONE
            say(listOfNotNull(
                message.takeIf { it.isNotEmpty() },
                getString(R.string.setup_needed_links).takeIf { overview == null },
                getString(R.string.no_links).takeIf { overview != null && overview.items.isEmpty() },
                overview?.hidden?.takeIf { it > 0 }?.let { getString(R.string.hidden_links, it) }
            ).joinToString("\n\n"))
        }
    }

    private fun addRow(item: ShareManager.Item, settings: NextcloudSettings) {
        val record = item.record
        val row = layoutInflater.inflate(R.layout.link_row, rows, false)
        rows.addView(row)
        views[item.id] = row
        row.setOnClickListener { toggle(item.id) }
        row.setOnLongClickListener {
            if (selection == null && !busy) select(setOf(item.id)) else toggle(item.id)
            true
        }
        row.findViewById<View>(R.id.selected).run {
            contentDescription = title(record)
            setOnClickListener { toggle(item.id) }
        }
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
            say(getString(R.string.copied))
        }
        button(R.id.remove, true) { confirmRemoval(listOf(item)) }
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
        say(getString(R.string.checking_link))
        run {
            val result = manager()?.link(item.id)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                busy = false
                say("")
                if (result is Result.Link) use(result.link.url) else say(describe(result))
            }
        }
    }

    private fun confirmRemoval(chosen: List<ShareManager.Item>) {
        if (chosen.isEmpty()) return
        val single = chosen.singleOrNull()
        dialog = AlertDialog.Builder(this)
            .setTitle(single?.let { title(it.record) }
                ?: resources.getQuantityString(R.plurals.remove_links, chosen.size, chosen.size))
            .setMessage(if (single != null) getString(R.string.confirm_remove)
                else getString(R.string.confirm_remove_several) + "\n\n" + chosen.joinToString("\n") { "• " + title(it.record) })
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remove_link) { _, _ -> remove(chosen) }.show()
    }

    private fun remove(chosen: List<ShareManager.Item>) {
        if (busy) return
        select(null)
        say(getString(R.string.removing_link))
        run {
            val results = manager()?.removeAll(chosen.map { it.id }) { index ->
                if (chosen.size > 1) runOnUiThread { say(getString(R.string.removing_links, index + 1, chosen.size)) }
            }
            val summary = when {
                results == null -> describe(null)
                chosen.size == 1 -> describe(results.values.single())
                else -> getString(R.string.links_removed, results.values.count { it == Result.Removed }, chosen.size)
            }
            if (results != null && chosen.size > 1) showProblems(chosen, results)
            runOnUiThread { notice = summary }
            refresh(summary)
        }
    }

    /** Names every link that was not simply removed, grouped by reason. */
    private fun showProblems(chosen: List<ShareManager.Item>, results: Map<String, Result>) {
        val problems = chosen.filter { results[it.id] != Result.Removed }
            .groupBy { item -> results[item.id]?.let(::describe) ?: getString(R.string.not_tried) }
        if (problems.isEmpty()) return
        val text = problems.entries.joinToString("\n\n") { (reason, items) ->
            items.joinToString("\n") { "• " + title(it.record) } + "\n" + reason
        }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            dialog = AlertDialog.Builder(this).setTitle(R.string.not_all_removed).setMessage(text)
                .setPositiveButton(android.R.string.ok, null).show()
        }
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
