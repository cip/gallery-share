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
class SecureConnectionStoreTest {
    @Test fun settingsAndLinkRecordsAreEncryptedAndReadable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Clears the store, so never run it against an everyday app.
        assumeTrue(context.packageName == "at.cip.galleryshare.devicetest")
        val store = SecureConnectionStore(context)
        store.clear()
        try {
            assertNull(store.load())
            val settings = NextcloudSettings("https://example.org", "user", "secret-password", "/Photos", "/Shares")
            store.save(settings)
            store.journal().write("old b", "record-content")
            assertEquals(settings, store.load())
            assertEquals(listOf("old b"), store.journal().ids())
            assertEquals("record-content", store.journal().read("old b"))
            val raw = context.getSharedPreferences("connection_v1", 0).all.toString()
            assertFalse("secret-password" in raw || "example.org" in raw || "record-content" in raw)
        } finally {
            store.clear()
        }
        assertNull(store.load())
    }
}
