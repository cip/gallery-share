package at.cip.galleryshare

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import at.cip.galleryshare.data.NextcloudSettings
import at.cip.galleryshare.data.SecureConnectionStore
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransferTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun exportAndImportKeepSettingsAndLinksWithoutOverwriting() {
        // Clears the store, so never run it against an everyday app.
        assumeTrue(context.packageName == "at.cip.galleryshare.devicetest")
        val store = SecureConnectionStore(context)
        store.clear()
        try {
            assertNull(store.export())
            val settings = NextcloudSettings("https://example.org", "user", "secret", "/Photos", "/Shares")
            store.save(settings)
            store.journal().write("a", "first")
            store.journal().write("old b", "second")
            val exported = store.export()!!
            assertFalse("configured app was overwritten", store.import(exported))
            store.clear()
            assertTrue(store.import(exported))
            assertEquals(settings, store.load())
            assertEquals(setOf("a", "old b"), store.journal().ids().toSet())
            assertEquals("second", store.journal().read("old b"))
        } finally {
            store.clear()
        }
    }

    @Test fun identityNeedsPackageAndCertificate() {
        assertFalse(AppIdentity(context.packageName, "00".repeat(32)).isInstalled(context))
        assertFalse(AppIdentity("not.installed", "00".repeat(32)).isInstalled(context))
    }
}
