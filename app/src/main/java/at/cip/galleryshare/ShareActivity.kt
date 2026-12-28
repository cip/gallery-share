package at.cip.galleryshare

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import at.cip.galleryshare.data.LinkPublisher
import at.cip.galleryshare.data.LocalPhotoSize
import at.cip.galleryshare.data.PhotoDate
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.SelectedImageName
import at.cip.galleryshare.domain.Invitation
import at.cip.galleryshare.domain.Language
import at.cip.galleryshare.domain.MediaCount
import at.cip.galleryshare.domain.SelectionSession
import at.cip.galleryshare.domain.Stage
import java.time.LocalDate
import java.util.concurrent.Executors

/** Receives photos and videos from a gallery and shows a sheet above it to create and send one link. */
class ShareActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val thumbnails = Executors.newSingleThreadExecutor()
    private lateinit var uris: List<Uri>
    private lateinit var media: MediaCount
    private lateinit var options: View
    private var suggestedTitle = ""
    private var days = listOf(LocalDate.now())
    private lateinit var message: TextView
    private lateinit var progress: ProgressBar
    private lateinit var primary: Button
    private lateinit var secondary: Button
    private var busy = false
    private var checkSetup = true
    @Volatile private var publisher: LinkPublisher? = null
    @Volatile private var stopped = false

    /** The link was handed to another app, so return to the gallery. */
    private val sent = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val selection = selection(intent)
        uris = selection.keys.toList()
        media = selection.values.count { it }.let { MediaCount(uris.size - it, it) }
        setContentView(R.layout.share_sheet)
        options = findViewById(R.id.options)
        message = findViewById(R.id.message)
        progress = findViewById(R.id.progress)
        primary = findViewById(R.id.primary)
        secondary = findViewById(R.id.secondary)
        findViewById<TextView>(R.id.title).text = if (uris.isEmpty()) getString(R.string.app_name)
            else getString(R.string.share_title, media.text(this))
        findViewById<View>(R.id.settings).setOnClickListener { openSettings() }
        // An accidental tap beside the sheet must not interrupt copying.
        val outside = findViewById<View>(R.id.outside)
        outside.setOnClickListener { if (!busy) finish() }
        val sheet = findViewById<View>(R.id.sheet)
        val bottom = sheet.paddingBottom
        @Suppress("DEPRECATION")
        outside.setOnApplyWindowInsetsListener { _, insets ->
            outside.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, 0)
            sheet.setPadding(sheet.paddingLeft, sheet.paddingTop, sheet.paddingRight, bottom + insets.systemWindowInsetBottom)
            insets
        }
        if (savedInstanceState == null) sheet.post {
            sheet.translationY = sheet.height.toFloat()
            sheet.animate().translationY(0f).setDuration(200)
        }
        showOptions()
        findDates()
        showThumbnails()
        if (uris.isEmpty()) {
            options.visibility = View.GONE
            show(getString(R.string.unsupported))
        } else showStart()
        registerReceiver(sent, IntentFilter(sentAction()), RECEIVER_NOT_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        if (!checkSetup || busy || uris.isEmpty()) return
        checkSetup = false
        worker.execute {
            val ready = SecureConnectionStore(this).load() != null
            runOnUiThread {
                if (isFinishing || isDestroyed || busy) return@runOnUiThread
                if (ready) showStart()
                else {
                    options.visibility = View.GONE
                    show(getString(R.string.setup_needed_links), R.string.set_up, ::openSettings)
                }
            }
        }
    }

    private fun showStart() {
        options.visibility = View.VISIBLE
        show(getString(R.string.link_explainer), R.string.create_link, ::createAndSend)
    }

    /** Duration and languages keep the last choice. The title follows the first language until it is edited. */
    private fun showOptions() {
        val stored = getSharedPreferences("share_options", MODE_PRIVATE)
        val app = Language.of(resources.configuration.locales[0].language) ?: Language.ENGLISH
        val chosen = stored.getString("languages", null)?.split(',')?.mapNotNull(Language::of).orEmpty().ifEmpty { listOf(app) }
        val row = findViewById<LinearLayout>(R.id.languages)
        for (language in Language.entries) row.addView(CheckBox(this).apply {
            text = language.label
            isChecked = language in chosen
            setOnCheckedChangeListener { box, _ ->
                // Recipients always need one language.
                if (languages().isEmpty()) box.isChecked = true else suggestTitle()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (48 * resources.displayMetrics.density).toInt())
            .apply { marginEnd = (12 * resources.displayMetrics.density).toInt() })
        findViewById<RadioGroup>(R.id.duration).check(when (stored.getInt("days", 30)) {
            7 -> R.id.days_7
            0 -> R.id.days_0
            else -> R.id.days_30
        })
        findViewById<CheckBox>(R.id.credit).isChecked = creditEnabled()
        suggestTitle()
    }

    private fun languages(): List<Language> {
        val row = findViewById<LinearLayout>(R.id.languages)
        return Language.entries.filterIndexed { index, _ -> (row.getChildAt(index) as CheckBox).isChecked }
    }

    /** Suggests a title from the days the files were taken. Without any date, today stays. */
    private fun findDates() = thumbnails.execute {
        val found = uris.asSequence().takeWhile { !Thread.currentThread().isInterrupted }
            .mapNotNull { PhotoDate.day(contentResolver, it) }.toList()
        if (found.isNotEmpty()) runOnUiThread {
            if (isFinishing || isDestroyed || busy) return@runOnUiThread
            days = found
            suggestTitle()
        }
    }

    private fun suggestTitle() {
        val field = findViewById<EditText>(R.id.share_title)
        val current = field.text.toString()
        if (current.isNotEmpty() && current != suggestedTitle) return
        suggestedTitle = Invitation.defaultTitle(languages().first(), media, days.min(), days.max())
        field.setText(suggestedTitle)
    }

    private fun invitation(): Invitation {
        val today = LocalDate.now()
        val days = when (findViewById<RadioGroup>(R.id.duration).checkedRadioButtonId) {
            R.id.days_7 -> 7
            R.id.days_0 -> 0
            else -> 30
        }
        val languages = languages()
        getSharedPreferences("share_options", MODE_PRIVATE).edit().putInt("days", days)
            .putBoolean("credit", findViewById<CheckBox>(R.id.credit).isChecked)
            .putString("languages", languages.joinToString(",") { it.code }).apply()
        val title = Invitation.cleanTitle(findViewById<EditText>(R.id.share_title).text.toString())
            .ifEmpty { Invitation.defaultTitle(languages.first(), media, this.days.min(), this.days.max()) }
        return Invitation(title, if (days == 0) null else today.plusDays(days.toLong()), languages)
    }

    private fun show(text: String, first: Int? = null, onFirst: () -> Unit = {}, second: Int? = null, onSecond: () -> Unit = {},
                     third: Int? = null, onThird: () -> Unit = {}) {
        message.text = text
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        fun set(button: Button, label: Int?, action: () -> Unit) {
            button.visibility = if (label == null) View.GONE else View.VISIBLE
            button.isEnabled = true
            label?.let(button::setText)
            button.setOnClickListener { action() }
        }
        set(primary, first, onFirst)
        set(secondary, second, onSecond)
        set(findViewById(R.id.tertiary), third, onThird)
    }

    private fun setBusy(value: Boolean) {
        busy = value
        findViewById<View>(R.id.settings).visibility = if (value) View.INVISIBLE else View.VISIBLE
        if (value) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun createAndSend() {
        if (busy || isFinishing) return
        stopped = false
        val invitation = invitation()
        currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
        options.visibility = View.GONE
        setBusy(true)
        progress.isIndeterminate = true
        show(getString(R.string.link_checking), second = android.R.string.cancel, onSecond = {
            stopped = true
            publisher?.cancel()
            secondary.isEnabled = false
            message.setText(R.string.stopping)
        })
        worker.execute {
            val (text, link) = createLink(uris, invitation) { step, done, total ->
                runOnUiThread {
                    if (stopped || !busy) return@runOnUiThread
                    message.text = step
                    progress.isIndeterminate = total == 0
                    progress.max = total
                    progress.progress = done
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setBusy(false)
                if (link == null) {
                    options.visibility = View.VISIBLE
                    show(text, R.string.try_again, ::createAndSend)
                    return@runOnUiThread
                }
                findViewById<TextView>(R.id.title).text = invitation.title
                show(text, R.string.send_with_text, { send(invitation.message(media, link, creditEnabled())) },
                    R.string.send_only_link, { send(link) }, R.string.copy_link, {
                        getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), link))
                        message.setText(R.string.link_copied)
                    })
            }
        }
    }

    private fun openSettings() {
        checkSetup = true
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun sentAction() = "$packageName.LINK_SENT"

    private fun send(text: String) {
        val callback = PendingIntent.getBroadcast(this, 0, Intent(sentAction()).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
            getString(R.string.send_link), callback.intentSender))
    }

    private fun showThumbnails() {
        val row = findViewById<LinearLayout>(R.id.thumbnails)
        val density = resources.displayMetrics.density
        val size = (56 * density).toInt()
        fun add(view: View) = row.addView(view, LinearLayout.LayoutParams(size, size).apply { marginEnd = (8 * density).toInt() })
        val shown = if (uris.size <= THUMBNAILS) uris else uris.take(THUMBNAILS - 1)
        for (uri in shown) {
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundResource(R.drawable.thumbnail)
                clipToOutline = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            add(image)
            thumbnails.execute {
                // Only decoration: a file without a preview keeps its empty tile.
                val bitmap = runCatching { thumbnail(uri, size) }.getOrNull() ?: return@execute
                runOnUiThread { image.setImageBitmap(bitmap) }
            }
        }
        if (uris.size > shown.size) add(TextView(this).apply {
            text = getString(R.string.more_photos, uris.size - shown.size)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.thumbnail)
        })
    }

    private fun thumbnail(uri: Uri, size: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) return contentResolver.loadThumbnail(uri, Size(size, size), null)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        options.inSampleSize = (minOf(options.outWidth, options.outHeight) / size).coerceAtLeast(1)
        options.inJustDecodeBounds = false
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    /** Runs on the worker. Returns the message to show and the link once it is complete and public. */
    private fun createLink(uris: List<Uri>, invitation: Invitation, progress: (String, Int, Int) -> Unit): Pair<String, String?> {
        fun text(id: Int) = getString(id) to null
        val store = SecureConnectionStore(this)
        val settings = store.load() ?: return text(R.string.setup_needed_links)
        if (settings.shareDirectory.isEmpty()) return text(R.string.link_setup)
        var unreadable = 0
        val photos = uris.mapNotNull { uri ->
            if (stopped) return text(R.string.link_cancelled)
            val size = LocalPhotoSize.bytes(contentResolver, uri)?.takeIf { it > 0 }
            if (size == null) {
                unreadable++
                null
            } else LinkPublisher.Photo(SelectedImageName.get(contentResolver, uri) ?: return text(R.string.link_unnamed), size)
        }
        if (unreadable > 0) return getString(R.string.reselect, unreadable) to null
        val session = LinkPublisher(settings, store.journal())
        publisher = session
        if (stopped) return text(R.string.link_cancelled)
        val outcome = session.publish(photos, invitation) { state ->
            when (state.stage) {
                Stage.CHECKING -> progress(getString(R.string.link_checking), 0, 0)
                Stage.READY -> progress(getString(R.string.link_copying, 1, state.selected.size), 0, state.selected.size)
                Stage.COPYING -> progress(getString(R.string.link_copying,
                    state.copied.size + 1, state.selected.size), state.copied.size, state.selected.size)
                Stage.PUBLISHING -> progress(getString(R.string.link_publishing), 0, 0)
                else -> Unit
            }
        }
        publisher = null
        return when (outcome) {
            is LinkPublisher.Outcome.Shared -> listOfNotNull(
                getString(R.string.link_ready, media.text(this)),
                invitation.until?.let { getString(R.string.online_until, it) }
                    ?: outcome.link.expires?.let { getString(R.string.link_expires, it) }
            ).joinToString("\n") to outcome.link.url
            is LinkPublisher.Outcome.Unresolved -> listOfNotNull(
                outcome.missing.takeIf { it.isNotEmpty() }?.let { getString(R.string.link_missing, it.joinToString()) },
                outcome.different.takeIf { it.isNotEmpty() }?.let {
                    getString(R.string.link_different, it.joinToString())
                },
                outcome.ambiguous.takeIf { it.isNotEmpty() }?.let { getString(R.string.link_ambiguous, it.joinToString("\n")) },
                outcome.sameName.takeIf { it.isNotEmpty() }?.let { getString(R.string.link_same_name, it.joinToString()) },
                getString(R.string.subfolders_unavailable).takeIf { !outcome.subfolders && outcome.missing.isNotEmpty() }
            ).joinToString("\n\n") to null
            is LinkPublisher.Outcome.Failed -> withDetail(outcome.reason.text(), outcome.detail) to null
        }
    }

    override fun onDestroy() {
        unregisterReceiver(sent)
        stopped = true
        publisher?.cancel()
        worker.shutdownNow()
        thumbnails.shutdownNow()
        super.onDestroy()
    }

    /**
     * Selected files and whether each is a video. Galleries send mixed selections with a wildcard type.
     * Then every file must be a photo or video, because leaving some out silently would share
     * an incomplete set.
     */
    private fun selection(input: Intent?): Map<Uri, Boolean> {
        val declared = input?.type ?: return emptyMap()
        return selectedUris(input).associateWith { uri ->
            val type = if (declared.startsWith("*/")) contentResolver.getType(uri).orEmpty() else declared
            if (!type.startsWith("image/") && !type.startsWith("video/")) return emptyMap()
            type.startsWith("video/")
        }
    }

    @Suppress("DEPRECATION")
    private fun selectedUris(input: Intent): List<Uri> {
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
        return SelectionSession.from(streams.map(Uri::toString)).photoIds.map(Uri::parse)
    }

    private companion object {
        const val THUMBNAILS = 5
    }
}
