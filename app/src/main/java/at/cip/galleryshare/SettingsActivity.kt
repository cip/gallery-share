package at.cip.galleryshare

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import at.cip.galleryshare.data.NextcloudSettings
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.SettingsInput
import at.cip.galleryshare.data.SettingsInput.Kind
import at.cip.galleryshare.data.SetupCheck
import at.cip.galleryshare.data.ShareClient.Destination
import at.cip.galleryshare.data.ShareFolders
import java.util.concurrent.Executors

/** Connection settings are encrypted by SecureConnectionStore. */
class SettingsActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var dialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = SecureConnectionStore(this)
        var saved = store.load()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        layout.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 23f
        })
        @Suppress("DEPRECATION")
        val info = packageManager.getPackageInfo(packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        layout.addView(TextView(this).apply {
            text = getString(R.string.installed_version, info.versionName, code)
        })
        layout.addView(TextView(this).apply {
            text = "Configure and test your connection here. Sharing starts from your existing Android gallery."
        })
        layout.addView(Button(this).apply {
            setText(R.string.my_links)
            setOnClickListener { startActivity(Intent(this@SettingsActivity, SharesActivity::class.java)) }
        })
        if (saved == null && packageName == AppIdentity.RELEASE.packageName && AppIdentity.PREVIEW.isInstalled(this)) {
            layout.addView(Button(this).apply {
                setText(R.string.take_over)
                setOnClickListener {
                    @Suppress("DEPRECATION")
                    startActivityForResult(Intent().setClassName(AppIdentity.PREVIEW.packageName,
                        AppIdentity.TRANSFER_ACTIVITY), TRANSFER)
                }
            })
        }
        val server = EditText(this).apply {
            hint = "https://cloud.example.org"
            setText(saved?.server.orEmpty())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val user = EditText(this).apply {
            setHint(R.string.username)
            setText(saved?.username.orEmpty())
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val password = EditText(this).apply {
            hint = getString(if (saved == null) R.string.password else R.string.keep_password)
            isSaveEnabled = false
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val source = EditText(this).apply {
            setHint(R.string.source_folders)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setSingleLine(false)
            minLines = 2
            setText(saved?.sourceDirectory.orEmpty())
        }
        val save = Button(this).apply { text = "Save configuration" }
        val shareDirectory = EditText(this).apply {
            setHint(R.string.share_folder)
            setSingleLine()
            setText(saved?.shareDirectory.orEmpty().ifEmpty { ShareFolders.DEFAULT })
        }
        val forget = Button(this).apply { text = "Forget configuration" }
        val status = TextView(this).apply {
            text = if (saved == null) "Not configured. Connection test is read-only." else "Configuration stored securely on this device."
        }
        val check = Button(this).apply { text = "Check connection" }
        listOf(server, user, password, source).forEach(layout::addView)
        layout.addView(TextView(this).apply { setText(R.string.share_setup) })
        layout.addView(shareDirectory)
        listOf(save, check, status, forget).forEach(layout::addView)
        setContentView(ScrollView(this).apply { addView(layout) })

        fun currentSettings(): NextcloudSettings? {
            val entered = SettingsInput.normalize(NextcloudSettings(server.text.toString(), user.text.toString(), "",
                source.text.toString(), shareDirectory.text.toString()))
            SettingsInput.problem(entered)?.let {
                status.text = describe(it)
                return null
            }
            val secret = password.text.toString().takeIf { it.isNotBlank() }
                ?: saved?.takeIf { it.server == entered.server && it.username == entered.username }?.appPassword
            if (secret == null) {
                status.setText(R.string.enter_password)
                return null
            }
            return entered.copy(appPassword = secret)
        }

        /** Runs [work] on the worker with both buttons disabled, then [done] on the main thread. */
        fun <T> background(work: () -> T, done: (T) -> Unit) {
            check.isEnabled = false
            save.isEnabled = false
            worker.execute {
                val result = work()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    check.isEnabled = true
                    save.isEnabled = true
                    done(result)
                }
            }
        }

        fun startCheck(settings: NextcloudSettings, prefix: String) {
            status.text = prefix + getString(R.string.connection_checking)
            background({ SetupCheck(settings).run() }) { result ->
                status.text = prefix + describe(result)
                val folder = settings.shareDirectory
                val destination = (result as? SetupCheck.Result.Ready)?.destination
                val missing = (result as? SetupCheck.Result.MissingFolders)?.paths.orEmpty()
                val (question, button) = when {
                    folder in missing -> getString(R.string.confirm_create_folder, folder) to R.string.create_folder
                    destination == Destination.Unmarked -> getString(R.string.confirm_use_folder, folder) to R.string.use_folder
                    destination is Destination.Foreign -> getString(R.string.confirm_foreign_folder, folder,
                        destination.names.take(3).joinToString()) to R.string.use_anyway
                    else -> return@background
                }
                dialog = AlertDialog.Builder(this).setTitle(R.string.share_folder_title).setMessage(question)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(button) { _, _ ->
                        status.setText(R.string.creating_folder)
                        background({ SetupCheck(settings).prepareShareFolder(getString(R.string.readme_text)) }) { created ->
                            when (created) {
                                is SetupCheck.Creation.Created -> startCheck(settings, prefix + getString(
                                    if (created.readme) R.string.folder_created else R.string.folder_created_no_readme) + "\n")
                                is SetupCheck.Creation.Failed ->
                                    status.text = withDetail(created.reason.text(), created.detail)
                            }
                        }
                    }.show()
            }
        }

        save.setOnClickListener {
            val settings = currentSettings() ?: return@setOnClickListener
            try {
                store.save(settings)
            } catch (_: Exception) {
                status.setText(R.string.save_failed)
                return@setOnClickListener
            }
            saved = settings
            password.text.clear()
            password.setHint(R.string.keep_password)
            server.setText(settings.server)
            user.setText(settings.username)
            source.setText(settings.sourceDirectory)
            shareDirectory.setText(settings.shareDirectory)
            startCheck(settings, getString(R.string.saved) + " ")
        }
        forget.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage(R.string.confirm_forget)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.forget) { _, _ ->
                    store.clear()
                    saved = null
                    server.text.clear()
                    user.text.clear()
                    password.text.clear()
                    password.setHint(R.string.password)
                    source.text.clear()
                    shareDirectory.setText(ShareFolders.DEFAULT)
                    status.text = "Configuration forgotten."
                }.show()
        }
        check.setOnClickListener {
            startCheck(currentSettings() ?: return@setOnClickListener, "")
        }
    }

    private fun describe(problem: SettingsInput.Problem): String = getString(when (problem.kind) {
        Kind.SERVER_MISSING -> R.string.input_server_missing
        Kind.SERVER_INSECURE -> R.string.input_server_insecure
        Kind.SERVER_INVALID -> R.string.input_server_invalid
        Kind.USERNAME -> R.string.input_username
        Kind.FOLDERS_MISSING -> R.string.input_folders_missing
        Kind.TOO_MANY_FOLDERS -> R.string.input_too_many
        Kind.FOLDER_INVALID -> R.string.input_folder_invalid
        Kind.SHARE_FOLDER_MISSING -> R.string.input_share_folder
        Kind.OVERLAP -> R.string.input_overlap
    }, problem.first, problem.second)

    private fun describe(result: SetupCheck.Result): String = when (result) {
        is SetupCheck.Result.Ready -> getString(R.string.connection_ok, result.folders) + "\n" +
            getString(if (result.subfolders) R.string.subfolders_included else R.string.subfolders_unavailable) +
            when (result.destination) {
                Destination.Owned -> "\n" + getString(R.string.folder_owned)
                is Destination.Foreign -> "\n" + getString(R.string.failure_destination_foreign)
                else -> ""
            }
        is SetupCheck.Result.MissingFolders ->
            getString(R.string.connection_missing, result.paths.joinToString("\n"))
        is SetupCheck.Result.Failed -> withDetail(result.reason.text(), result.detail)
    }

    @Deprecated("Sufficient for one platform activity result")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        if (request != TRANSFER) return
        val value = data?.getStringExtra(AppIdentity.TRANSFER_DATA).takeIf { result == RESULT_OK }
        val done = value != null && runCatching { SecureConnectionStore(this).import(value) }.getOrDefault(false)
        Toast.makeText(this, if (done) R.string.taken_over else R.string.take_over_failed, Toast.LENGTH_LONG).show()
        if (done) recreate()
    }

    private companion object {
        const val TRANSFER = 1
    }

    override fun onDestroy() {
        dialog?.dismiss()
        worker.shutdownNow()
        super.onDestroy()
    }
}
