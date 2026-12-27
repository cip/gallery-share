package at.cip.galleryshare

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import at.cip.galleryshare.data.SecureConnectionStore

/** Exists only in the old preview. Hands settings and link records to the genuine release app. */
class TransferActivity : Activity() {
    private var dialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        // Set by Android only for startActivityForResult, and the result goes to that caller alone.
        val target = AppIdentity.RELEASE
        if (callingPackage != target.packageName || !target.isInstalled(this)) return finish()
        dialog = AlertDialog.Builder(this).setTitle(R.string.transfer_title).setMessage(R.string.transfer_confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.transfer_allow) { _, _ ->
                val data = runCatching { SecureConnectionStore(this).export() }.getOrNull()
                if (data != null) setResult(RESULT_OK, Intent().putExtra(AppIdentity.TRANSFER_DATA, data))
            }.setOnDismissListener { finish() }.show()
    }

    override fun onDestroy() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        super.onDestroy()
    }
}
