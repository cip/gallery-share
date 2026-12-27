package at.cip.galleryshare

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.view.View
import android.view.WindowManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import at.cip.galleryshare.domain.SelectionSession
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.GalleryProbe
import at.cip.galleryshare.data.ChecksumProbe
import at.cip.galleryshare.data.ContentComparison
import at.cip.galleryshare.data.ContentComparison.Result
import at.cip.galleryshare.data.LinkPublisher
import at.cip.galleryshare.data.NextcloudAccount
import at.cip.galleryshare.data.LocalPhotoSize
import at.cip.galleryshare.data.PhotoReadOnlyMatcher
import at.cip.galleryshare.data.SelectedImageName
import at.cip.galleryshare.data.RemotePhotoMetadata
import at.cip.galleryshare.data.shareFailure
import at.cip.galleryshare.domain.Stage
import at.cip.galleryshare.data.PhotoCandidateResolver
import java.util.concurrent.Executors

/** Gallery Share receiver. Configuration is available separately from the launcher. */
class ShareActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    internal var consentDialog: AlertDialog? = null
        private set
    @Volatile private var comparison: ContentComparison? = null
    private var afterPermission: (() -> Unit)? = null
    @Volatile private var publisher: LinkPublisher? = null
    @Volatile private var stopped = false

    private fun stopCheck() {
        stopped = true
        comparison?.cancel()
        publisher?.cancel()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = selectedUris(intent)
        val preview = packageName.endsWith(".debug.pr14")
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
            setText(if (preview) R.string.link_explainer else R.string.prototype)
        })
        val create = Button(this).apply {
            setText(R.string.create_link)
            isEnabled = uris.isNotEmpty()
        }
        val send = Button(this).apply {
            setText(R.string.send_link)
            visibility = View.GONE
        }
        val copy = Button(this).apply {
            setText(R.string.copy_link)
            visibility = View.GONE
        }
        val settingsButton = Button(this).apply {
            text = "Nextcloud settings"
            setOnClickListener { startActivity(Intent(this@ShareActivity, SettingsActivity::class.java)) }
        }
        val result = TextView(this).apply {
            if (!preview) setText(R.string.check_explainer)
        }
        val check = Button(this).apply {
            setText(R.string.check_photos)
        }
        if (preview) listOf(create, send, copy).forEach(layout::addView) else layout.addView(check)
        val compare = Button(this).apply { setText(R.string.compare_content) }
        val cancel = Button(this).apply {
            setText(android.R.string.cancel)
            visibility = View.GONE
            setOnClickListener {
                stopCheck()
                isEnabled = false
                result.setText(R.string.stopping)
            }
        }
        layout.addView(cancel)
        layout.addView(result)
        val report = TextView(this)
        val diagnostics = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            if (preview) {
                addView(TextView(this@ShareActivity).apply { setText(R.string.check_scope) })
                addView(check)
            }
            addView(compare)
            addView(settingsButton)
            addView(Button(this@ShareActivity).apply {
                setText(R.string.my_links)
                setOnClickListener { startActivity(Intent(this@ShareActivity, SharesActivity::class.java)) }
            })
            addView(report)
        }
        layout.addView(Button(this).apply {
            setText(R.string.show_details)
            setOnClickListener {
                val opening = diagnostics.visibility != View.VISIBLE
                diagnostics.visibility = if (opening) View.VISIBLE else View.GONE
                setText(if (opening) R.string.hide_details else R.string.show_details)
            }
        })
        layout.addView(diagnostics)
        setContentView(ScrollView(this).apply { addView(layout) })

        fun setBusy(busy: Boolean) {
            listOf(check, compare, settingsButton).forEach { it.isEnabled = !busy }
            create.isEnabled = !busy && uris.isNotEmpty()
            cancel.isEnabled = busy
            cancel.visibility = if (busy) View.VISIBLE else View.GONE
            if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        fun runShare() {
            if (!create.isEnabled || isDestroyed || isFinishing) return
            stopped = false
            setBusy(true)
            worker.execute {
                val message = createLink(uris) { text -> runOnUiThread { if (!stopped) result.text = text } }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setBusy(false)
                    result.text = message.first
                    val link = message.second ?: return@runOnUiThread
                    create.visibility = View.GONE
                    send.visibility = View.VISIBLE
                    copy.visibility = View.VISIBLE
                    send.setOnClickListener { sendLink(link) }
                    copy.setOnClickListener {
                        getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), link))
                        result.setText(R.string.link_copied)
                    }
                    if (hasWindowFocus()) sendLink(link)
                }
            }
        }
        create.setOnClickListener { runShare() }

        fun runCheck(download: Boolean) {
            if (!check.isEnabled || isDestroyed || isFinishing) return
            if (uris.isEmpty()) {
                result.text = "No images were provided."
                return
            }
            stopped = false
            setBusy(true)
            result.text = "Checking images…"
            report.text = ""
            worker.execute {
                var problem: Int? = null
                val settings = SecureConnectionStore(this).load()?.let { saved ->
                    try {
                        NextcloudAccount.resolve(saved)
                    } catch (error: Exception) {
                        // Do not repeat a rejected sign-in for every photo.
                        problem = shareFailure(error).text()
                        null
                    }
                }
                val session = if (download && settings != null) ContentComparison(settings) else null
                comparison = session
                var matching = 0
                var unreadable = 0
                var missing = 0
                val client = RemotePhotoMetadata()
                val gallery = GalleryProbe(contentResolver)
                val checksums = ChecksumProbe()
                val lines = uris.asSequence().takeWhile { !stopped }.mapIndexed { index, uri ->
                    if (Thread.currentThread().isInterrupted) return@mapIndexed ""
                    runOnUiThread {
                        if (!stopped && !isDestroyed) result.text = getString(R.string.check_progress, index + 1, uris.size)
                    }
                    val sample = gallery.inspect(uri)
                    val name = sample.name
                    val available = listOfNotNull(
                        "name".takeIf { name != null }, "size".takeIf { sample.size != null },
                        "relative folder".takeIf { sample.hasDirectory },
                        "readable bytes".takeIf { sample.sha256 != null }
                    ).joinToString().ifEmpty { "none" }
                    val local = "Photo ${index + 1} • Available: $available\n"
                    if (sample.sha256 == null) {
                        unreadable++
                        return@mapIndexed local + if (sample.accessDenied)
                            "Read permission denied. Select the image again in your gallery."
                        else "Incomplete read, size mismatch or 128 MiB limit exceeded."
                    }
                    if (settings == null) return@mapIndexed local + "Set up Nextcloud to compare."
                    if (name == null) return@mapIndexed local + "No usable filename from gallery."
                    if (stopped) return@mapIndexed ""
                    if (session != null) {
                        val outcome = session.compare(name, sample.size, sample.sha256)
                        if (outcome == Result.MATCH) matching++
                        if (outcome == Result.MISSING) missing++
                        return@mapIndexed local + getString(when (outcome) {
                            Result.MATCH -> R.string.content_match
                            Result.DUPLICATE -> R.string.content_duplicate
                            Result.DIFFERENT -> R.string.content_different
                            Result.MISSING -> R.string.content_missing
                            Result.UNKNOWN_SIZE -> R.string.content_size_unknown
                            Result.LIMIT -> R.string.content_limit
                            Result.DENIED -> R.string.content_denied
                            Result.FAILED -> R.string.content_failure
                            Result.CANCELLED -> R.string.cancelled
                        })
                    }
                    val roots = SecureConnectionStore.sourceDirectories(settings.sourceDirectory)
                    val candidates = roots.mapNotNull { PhotoReadOnlyMatcher.candidate(it, name) }
                    if (candidates.isEmpty() || candidates.size != roots.size) {
                        local + "Invalid source mapping or filename"
                    } else {
                        val responses = candidates.map { path ->
                            if (stopped) return@mapIndexed ""
                            if (Thread.currentThread().isInterrupted) return@mapIndexed ""
                            path to client.probe(settings.server, settings.username, settings.appPassword, path, settings.userId)
                        }
                        val hits = responses.mapNotNull { (path, response) ->
                            (response as? RemotePhotoMetadata.Result.Present)?.let {
                                path to PhotoCandidateResolver.RemoteEntry(it.size)
                            }
                        }.toMap()
                        val outcome = PhotoCandidateResolver(
                            PhotoCandidateResolver.RemoteProbe { path -> hits[path] }
                        ).resolve(roots, name, sample.size)
                        local + when {
                            responses.any { it.second == RemotePhotoMetadata.Result.Unauthorized } ->
                                "permission denied"
                            responses.any { it.second == RemotePhotoMetadata.Result.NetworkError ||
                                it.second is RemotePhotoMetadata.Result.HttpFailure } ->
                                "network or server error"
                            outcome == PhotoCandidateResolver.Outcome.Ambiguous ->
                                "ambiguous: multiple cloud candidates"
                            outcome == PhotoCandidateResolver.Outcome.Missing -> {
                                missing++
                                "not found in configured directories; check FolderSync mapping/status"
                            }
                            outcome is PhotoCandidateResolver.Outcome.CandidateFound -> {
                                if (stopped) return@mapIndexed ""
                                if (Thread.currentThread().isInterrupted) return@mapIndexed ""
                                val size = if (outcome.sizeAgrees) "Size agrees" else "Size missing or differs"
                                val comparison = when (checksums.inspect(settings, outcome.candidate.path, sample.sha256)) {
                                    ChecksumProbe.Observation.AGREES -> {
                                        if (outcome.sizeAgrees && hits.size == 1) matching++
                                        "SHA-256 agrees"
                                    }
                                    ChecksumProbe.Observation.DIFFERS -> "SHA-256 differs"
                                    ChecksumProbe.Observation.OTHER_ONLY -> "other checksums only"
                                    ChecksumProbe.Observation.ABSENT -> "no checksum supplied"
                                    ChecksumProbe.Observation.FAILED -> "checksum check failed"
                                }
                                "$size; $comparison. Identity not verified."
                            }
                            else -> "cannot resolve photo"
                        }
                    }
                }.toList()
                comparison = null
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val summary = getString(R.string.comparison_summary, matching, uris.size)
                        result.text = when {
                            stopped -> getString(R.string.cancelled)
                            unreadable > 0 -> summary + "\n" + getString(R.string.reselect, unreadable)
                            problem != null -> getString(problem!!)
                            settings == null -> getString(R.string.setup_needed)
                            missing > 0 -> summary + "\n" + getString(R.string.missing_photos, missing)
                            matching < uris.size -> summary + "\n" + getString(R.string.unresolved)
                            else -> summary
                        }
                        if (!stopped) report.text = lines.joinToString("\n\n")
                        check.text = "Check again"
                        setBusy(false)
                    }
                }
            }
        }
        check.setOnClickListener { withPhotoLocation { runCheck(false) } }
        compare.setOnClickListener {
            consentDialog = AlertDialog.Builder(this).setTitle(R.string.compare_content)
                .setMessage(R.string.download_consent)
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener { consentDialog = null }
                .setPositiveButton(R.string.compare_now) { _, _ -> withPhotoLocation { runCheck(true) } }.show()
        }
    }

    private fun locationAllowed() = Build.VERSION.SDK_INT < 29 ||
        checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Android strips location from shared photos without this permission. Photos without location still work. */
    private fun withPhotoLocation(action: () -> Unit) {
        if (locationAllowed()) return action()
        if (afterPermission != null) return
        afterPermission = action
        requestPermissions(arrayOf(Manifest.permission.ACCESS_MEDIA_LOCATION), 1)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        val action = afterPermission
        afterPermission = null
        // An empty result means the request was interrupted, not answered.
        if (results.isNotEmpty()) action?.invoke()
    }

    private fun sendLink(link: String) = startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link),
        getString(R.string.send_link)))

    /** Runs on the worker. Returns the message to show and the link once it is complete and public. */
    private fun createLink(uris: List<Uri>, progress: (String) -> Unit): Pair<String, String?> {
        fun text(id: Int) = getString(id) to null
        val store = SecureConnectionStore(this)
        val settings = store.load() ?: return text(R.string.setup_needed)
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
        val outcome = session.publish(photos) { state ->
            when (state.stage) {
                Stage.CHECKING -> progress(getString(R.string.link_checking))
                Stage.READY -> progress(getString(R.string.link_copying, 1, state.selected.size))
                Stage.COPYING -> progress(getString(R.string.link_copying, state.copied.size + 1, state.selected.size))
                Stage.PUBLISHING -> progress(getString(R.string.link_publishing))
                else -> Unit
            }
        }
        publisher = null
        return when (outcome) {
            is LinkPublisher.Outcome.Shared -> listOfNotNull(
                getString(R.string.link_ready, outcome.count),
                outcome.link.expires?.let { getString(R.string.link_expires, it) }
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
        consentDialog?.dismiss()
        stopCheck()
        worker.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun selectedUris(input: Intent?): List<Uri> {
        if (input?.type?.startsWith("image/") != true) return emptyList()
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
        return streams.filter { it.scheme == "content" }.distinct()
    }
}
