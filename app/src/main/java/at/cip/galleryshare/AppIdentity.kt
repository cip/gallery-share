package at.cip.galleryshare

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** An installed app is trusted only by package name and signing certificate together. */
internal data class AppIdentity(val packageName: String, val certificate: String) {
    fun isInstalled(context: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 28) {
            val digest = certificate.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            context.packageManager.hasSigningCertificate(packageName, digest, PackageManager.CERT_INPUT_SHA256)
        } else {
            @Suppress("DEPRECATION", "PackageManagerGetSignatures")
            val signatures = context.packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
            signatures?.singleOrNull()?.toByteArray()?.let { MessageDigest.getInstance("SHA-256").digest(it) }
                ?.joinToString("") { "%02x".format(it) } == certificate
        }
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    companion object {
        const val TRANSFER_ACTIVITY = "at.cip.galleryshare.TransferActivity"
        const val TRANSFER_DATA = "transfer"
        /** The preview used until the variants existed. Its key stays on one phone. */
        val PREVIEW = AppIdentity("at.cip.galleryshare.debug.pr14",
            "931857ec3aac6a4e3d194a291eba0cbde517d18e150092603df7c1a8a5986c8d")
        val RELEASE = AppIdentity("at.cip.galleryshare",
            "88315d12a0825044c832cf1c0bd65423b636af6d65861f9da09014c1ff767a11")
    }
}
