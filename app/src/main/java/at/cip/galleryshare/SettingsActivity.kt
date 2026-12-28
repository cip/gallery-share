package at.cip.galleryshare

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import at.cip.galleryshare.data.NextcloudSettings
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.SettingsInput
import at.cip.galleryshare.data.SettingsInput.Kind
import at.cip.galleryshare.data.SetupCheck
import at.cip.galleryshare.data.ShareClient.Destination
import at.cip.galleryshare.domain.Invitation
import java.util.concurrent.Executors

/** Connection settings are encrypted by SecureConnectionStore. */
class SettingsActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var dialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = SecureConnectionStore(this)
        var saved = store.load()
        setContentView(R.layout.settings)
        @Suppress("DEPRECATION")
        val info = packageManager.getPackageInfo(packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        findViewById<TextView>(R.id.version).text = getString(R.string.installed_version, info.versionName, code)
        findViewById<View>(R.id.licenses).setOnClickListener { showLicenses() }
        findViewById<View>(R.id.back).setOnClickListener { finish() }
        val server = findViewById<EditText>(R.id.server).apply { setText(saved?.server.orEmpty()) }
        val user = findViewById<EditText>(R.id.user).apply { setText(saved?.username.orEmpty()) }
        val password = findViewById<EditText>(R.id.password)
        val passwordHelp = findViewById<TextView>(R.id.password_help).apply {
            setText(if (saved == null) R.string.password_help else R.string.keep_password)
        }
        val source = findViewById<EditText>(R.id.source).apply { setText(saved?.sourceDirectory.orEmpty()) }
        val shareDirectory = findViewById<EditText>(R.id.share_folder).apply {
            setText(saved?.shareDirectory.orEmpty().ifEmpty { getString(R.string.default_share_folder) })
        }
        val status = findViewById<TextView>(R.id.status).apply {
            setText(if (saved == null) R.string.not_configured else R.string.configured)
        }
        val save = findViewById<Button>(R.id.save)
        val check = findViewById<Button>(R.id.check)
        val forget = findViewById<Button>(R.id.forget)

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
            passwordHelp.setText(R.string.keep_password)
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
                    passwordHelp.setText(R.string.password_help)
                    source.text.clear()
                    shareDirectory.setText(R.string.default_share_folder)
                    status.text = getString(R.string.forgotten)
                }.show()
        }
        check.setOnClickListener {
            startCheck(currentSettings() ?: return@setOnClickListener, "")
        }
    }

    private fun showLicenses() {
        val texts = listOf("THIRD_PARTY_LICENSES.txt", "LICENSE")
            .map { name -> assets.open(name).bufferedReader().use { it.readText() }.trim('\n') }
        dialog = AlertDialog.Builder(this).setTitle(R.string.licenses)
            .setMessage((listOf(getString(R.string.license_notice, Invitation.PROJECT)) + texts).joinToString("\n\n"))
            .setPositiveButton(android.R.string.ok, null).show()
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

    override fun onDestroy() {
        dialog?.dismiss()
        worker.shutdownNow()
        super.onDestroy()
    }
}
