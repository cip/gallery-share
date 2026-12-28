package at.cip.galleryshare

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import at.cip.galleryshare.data.NextcloudSettings
import at.cip.galleryshare.data.SecureConnectionStore
import at.cip.galleryshare.data.ShareRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsLaunchTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun launcherOpensTheLinks() {
        val launcher = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertEquals(SharesActivity::class.java.name, launcher?.component?.className)
    }

    @Test fun appContainsItsLicenses() {
        fun text(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
        assertTrue("Apache License" in text("LICENSE") && "OkHttp" in text("THIRD_PARTY_LICENSES.txt"))
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            scenario.onActivity { it.findViewById<View>(R.id.licenses).performClick() }
        }
    }

    @Test fun settingsOpenAndReturn() {
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            scenario.onActivity {
                assertNotNull(it.window.decorView)
                it.findViewById<View>(R.id.back).performClick()
                assertTrue(it.isFinishing)
            }
        }
    }

    @Test fun withoutSettingsTheLinksOfferSetup() {
        // Clears the store, so never run it against an everyday app.
        assumeTrue(context.packageName == "at.cip.galleryshare.devicetest")
        SecureConnectionStore(context).clear()
        links { scenario ->
            scenario.onActivity {
                assertTrue(it.shown(R.id.set_up) && it.shown(R.id.settings))
                assertTrue(!it.shown(R.id.select))
            }
        }
    }

    @Test fun severalLinksCanBeSelectedAndBackEndsTheSelection() {
        assumeTrue(context.packageName == "at.cip.galleryshare.devicetest")
        val store = SecureConnectionStore(context)
        store.clear()
        try {
            store.save(NextcloudSettings("https://gallery-share.invalid", "user", "secret", "/Photos", "/Shares"))
            for (day in 1..3) store.journal().write("$day",
                ShareRecord("Photos 2026-12-0$day a/Day $day", true, mapOf("a.jpg" to 1L)).encode())
            links { scenario ->
                scenario.onActivity {
                    val rows = it.findViewById<ViewGroup>(R.id.rows)
                    assertEquals(3, rows.childCount)
                    assertTrue(it.shown(R.id.actions) && !it.shown(R.id.remove_selected))
                    rows.getChildAt(0).performLongClick()
                    assertHeading(it, 1)
                    assertTrue(it.shown(R.id.remove_selected) && !it.shown(R.id.actions) && !it.shown(R.id.settings))
                    rows.getChildAt(1).performClick()
                    assertHeading(it, 2)
                    it.findViewById<View>(R.id.select).performClick()
                    assertHeading(it, 3)
                    it.findViewById<View>(R.id.select).performClick()
                    assertHeading(it, 0)
                    assertTrue(!it.shown(R.id.remove_selected))
                    @Suppress("DEPRECATION")
                    it.onBackPressed()
                    assertTrue(!it.isFinishing && it.shown(R.id.actions) && it.shown(R.id.settings))
                }
            }
            assertEquals(3, store.journal().ids().size)
        } finally {
            store.clear()
        }
        assertNull(store.load())
    }

    private fun assertHeading(activity: SharesActivity, count: Int) = assertEquals(
        activity.getString(R.string.selected_count, count), activity.findViewById<TextView>(R.id.heading).text.toString())

    private fun SharesActivity.shown(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    /** The list loads on a worker, so waits for either entries or a message. */
    private fun links(check: (ActivityScenario<SharesActivity>) -> Unit) =
        ActivityScenario.launch<SharesActivity>(Intent(context, SharesActivity::class.java)).use { scenario ->
            var loaded = false
            repeat(50) {
                scenario.onActivity {
                    loaded = it.shown(R.id.status) || it.findViewById<ViewGroup>(R.id.rows).childCount > 0
                }
                if (!loaded) Thread.sleep(100)
            }
            assertTrue("list did not load", loaded)
            check(scenario)
        }
}
