package at.cip.galleryshare

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import at.cip.galleryshare.data.NextcloudAccount
import at.cip.galleryshare.data.NextcloudSettings
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.ShareClient
import at.cip.galleryshare.data.ShareFailure
import at.cip.galleryshare.data.ShareStopped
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
            val base = server.text.toString().trim().trimEnd('/')
            val account = user.text.toString().trim()
            val secret = password.text.toString().takeIf { it.isNotBlank() }
                ?: saved?.takeIf { it.server == base && it.username == account }?.appPassword
            if (secret == null) {
                status.setText(R.string.enter_password)
                return null
            }
            return NextcloudSettings(base, account, secret, source.text.toString(),
                testSource.text.toString().trim(), testDestination.text.toString().trim())
        }

        save.setOnClickListener {
            try {
                val settings = currentSettings() ?: return@setOnClickListener
                store.save(settings)
                saved = settings
                password.text.clear()
                password.setHint(R.string.keep_password)
                status.text = "Configuration saved securely."
            } catch (_: Exception) {
                status.setText(R.string.save_failed)
            }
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
            val settings = currentSettings() ?: return@setOnClickListener
            status.setText(R.string.connection_checking)
            check.isEnabled = false
            worker.execute {
                val message = checkSetup(settings)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    status.text = message
                    check.isEnabled = true
                }
            }
        }
    }

    /** Read-only: signs in and looks for the configured test folders. */
    private fun checkSetup(settings: NextcloudSettings): String = try {
        val folders = settings.testSource.isNotEmpty() || settings.testDestination.isNotEmpty()
        val missing = if (folders) ShareClient(settings).missingFolders() else {
            NextcloudAccount.resolve(settings)
            emptyList()
        }
        when {
            missing.isNotEmpty() -> getString(R.string.connection_missing, missing.joinToString())
            folders -> getString(R.string.connection_folders)
            else -> getString(R.string.connection_ok)
        }
    } catch (stopped: ShareStopped) {
        getString(when (stopped.reason) {
            ShareFailure.DENIED -> R.string.content_denied
            ShareFailure.SETUP -> R.string.save_failed
            else -> R.string.connection_failed
        })
    } catch (_: IllegalArgumentException) {
        getString(R.string.save_failed)
    } catch (_: Exception) {
        getString(R.string.connection_failed)
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
