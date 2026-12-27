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
import at.cip.galleryshare.data.NextcloudSettings
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.SettingsInput
import at.cip.galleryshare.data.SettingsInput.Kind
import at.cip.galleryshare.data.SetupCheck
import java.util.concurrent.Executors

/** Connection settings are encrypted by SecureConnectionStore. */
class SettingsActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()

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
        val testSource = EditText(this).apply {
            setHint(R.string.test_source)
            setSingleLine()
            setText(saved?.testSource.orEmpty())
        }
        val testDestination = EditText(this).apply {
            setHint(R.string.test_destination)
            setSingleLine()
            setText(saved?.testDestination.orEmpty())
        }
        val preview = packageName.endsWith(".debug.pr14")
        val forget = Button(this).apply { text = "Forget configuration" }
        val status = TextView(this).apply {
            text = if (saved == null) "Not configured. Connection test is read-only." else "Configuration stored securely on this device."
        }
        val check = Button(this).apply { text = "Check connection" }
        listOf(server, user, password, source).forEach(layout::addView)
        if (preview) {
            layout.addView(TextView(this).apply { setText(R.string.test_setup) })
            layout.addView(testSource)
            layout.addView(testDestination)
        }
        listOf(save, check, status, forget).forEach(layout::addView)
        setContentView(ScrollView(this).apply { addView(layout) })

        fun currentSettings(): NextcloudSettings? {
            val entered = SettingsInput.normalize(NextcloudSettings(server.text.toString(), user.text.toString(), "",
                source.text.toString(), testSource.text.toString(), testDestination.text.toString()))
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

        fun startCheck(settings: NextcloudSettings, prefix: String) {
            status.text = prefix + getString(R.string.connection_checking)
            check.isEnabled = false
            save.isEnabled = false
            worker.execute {
                val message = checkSetup(settings)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    status.text = prefix + message
                    check.isEnabled = true
                    save.isEnabled = true
                }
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
            testSource.setText(settings.testSource)
            testDestination.setText(settings.testDestination)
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
                    testSource.text.clear()
                    testDestination.text.clear()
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
        Kind.TEST_SOURCE_MISSING -> R.string.input_test_source
        Kind.TEST_DESTINATION_MISSING -> R.string.input_test_destination
        Kind.OVERLAP -> R.string.input_overlap
    }, problem.first, problem.second)

    private fun checkSetup(settings: NextcloudSettings): String = when (val result = SetupCheck(settings).run()) {
        is SetupCheck.Result.Ready -> getString(R.string.connection_ok, result.folders)
        is SetupCheck.Result.MissingFolders ->
            getString(R.string.connection_missing, result.paths.joinToString("\n"))
        is SetupCheck.Result.Failed -> getString(result.reason.text())
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
