package at.cip.galleryshare

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsLaunchTest {
    @Test fun launcherActivityOpensWithoutShareIntent() {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(InstrumentationRegistry.getInstrumentation().targetContext, SettingsActivity::class.java.name)
        }
        ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
            scenario.onActivity { assertNotNull(it.window.decorView) }
        }
    }

    @Test fun linkOverviewOpensWithoutNetwork() {
        val intent = Intent(InstrumentationRegistry.getInstrumentation().targetContext, SharesActivity::class.java)
        ActivityScenario.launch<SharesActivity>(intent).use { scenario ->
            // The list loads on a worker, so wait for either entries or a message.
            var loaded = false
            repeat(50) {
                scenario.onActivity {
                    loaded = it.findViewById<android.widget.TextView>(R.id.status).text.isNotEmpty() ||
                        it.findViewById<android.view.ViewGroup>(R.id.rows).childCount > 0
                }
                if (!loaded) Thread.sleep(100)
            }
            org.junit.Assert.assertTrue("list did not load", loaded)
        }
    }
}
