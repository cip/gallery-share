package at.cip.galleryshare

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import at.cip.galleryshare.data.SecureConnectionStore
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Read-only check on a previously configured local preview. Never print account values. */
@RunWith(AndroidJUnit4::class)
class PreviewUpgradeTest {
    @Test fun existingEncryptedConfigurationIsReadable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageName == "at.cip.galleryshare.debug.pr14")
        val settings = SecureConnectionStore(context).load()
        assertTrue(settings != null && settings.server.isNotBlank() && settings.username.isNotBlank() &&
            settings.appPassword.isNotBlank() && (settings.sourceDirectory + settings.testSource).isNotBlank())
    }
}
