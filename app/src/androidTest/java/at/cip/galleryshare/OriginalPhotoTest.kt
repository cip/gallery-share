package at.cip.galleryshare

import android.Manifest
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import at.cip.galleryshare.data.GalleryProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in device check with a synthetic geotagged photo owned by another app. See docs/LINK_PREVIEW.md. */
@RunWith(AndroidJUnit4::class)
class OriginalPhotoTest {
    @Test fun sharedPhotoKeepsLocationBytes() {
        val uri = InstrumentationRegistry.getArguments().getString("photo")
        val sha256 = InstrumentationRegistry.getArguments().getString("sha256")
        assumeTrue(uri != null && sha256 != null)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val command = "am start -W -n ${context.packageName}/${ShareActivity::class.java.name} " +
            "-a android.intent.action.SEND -d $uri -t image/jpeg --grant-read-uri-permission"
        val output = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }
        assertTrue(output, "Error" !in output)
        val sample = GalleryProbe(context.contentResolver).inspect(Uri.parse(uri))
        val granted = context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == 0
        assertEquals("denied=${sample.accessDenied} granted=$granted", sha256, sample.sha256)
    }
}
