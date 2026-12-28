package at.cip.galleryshare

import android.content.ClipData
import android.content.Intent
import android.widget.TextView
import android.widget.Button
import android.app.AlertDialog
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareIntentTest {
    @Test fun comparisonRequiresConsentAndDismissalKeepsSelection() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, Uri.parse("content://gallery/one"))
            setClassName(InstrumentationRegistry.getInstrumentation().targetContext, ShareActivity::class.java.name)
        }
        ActivityScenario.launch<ShareActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val buttons = arrayListOf<android.view.View>()
                activity.window.decorView.findViewsWithText(buttons, activity.getString(R.string.show_details),
                    TextView.FIND_VIEWS_WITH_TEXT)
                (buttons.single() as Button).performClick()
                buttons.clear()
                activity.window.decorView.findViewsWithText(buttons, activity.getString(R.string.compare_content),
                    TextView.FIND_VIEWS_WITH_TEXT)
                val button = buttons.single() as Button
                button.performClick()
                val dialog = activity.consentDialog
                assertTrue(dialog?.isShowing == true)
                dialog!!.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                assertTrue(button.isEnabled)
            }
            scenario.onActivity { assertCount(it, 1) }
        }
    }

    @Test fun singleImageIsCountedOnceWithBothStreamAndClip() {
        val uri = Uri.parse("content://gallery/one")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("test", uri)
            setClassName(InstrumentationRegistry.getInstrumentation().targetContext, ShareActivity::class.java.name)
        }
        ActivityScenario.launch<ShareActivity>(intent).use { scenario ->
            scenario.onActivity { assertCount(it, 1) }
        }
    }

    @Test fun handlesMultipleImageUrisWithoutNetwork() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(
                Uri.parse("content://gallery/a"), Uri.parse("content://gallery/b")
            ))
            setClassName(InstrumentationRegistry.getInstrumentation().targetContext, ShareActivity::class.java.name)
        }
        ActivityScenario.launch<ShareActivity>(intent).use { scenario ->
            scenario.onActivity { assertCount(it, 2) }
        }
    }

    @Test fun clipOnlySelectionSurvivesRecreationAndDeduplicates() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            val first = Uri.parse("content://gallery/a")
            clipData = ClipData.newRawUri("test", first).apply {
                addItem(ClipData.Item(first))
                addItem(ClipData.Item(Uri.parse("content://gallery/b")))
            }
            setClassName(InstrumentationRegistry.getInstrumentation().targetContext, ShareActivity::class.java.name)
        }
        ActivityScenario.launch<ShareActivity>(intent).use { scenario ->
            scenario.onActivity { assertCount(it, 2) }
            scenario.recreate()
            scenario.onActivity { assertCount(it, 2) }
        }
    }

    private fun assertCount(activity: ShareActivity, count: Int) {
        val matches = arrayListOf<android.view.View>()
        activity.window.decorView.findViewsWithText(matches, activity.resources.getQuantityString(R.plurals.selected_count, count, count),
            TextView.FIND_VIEWS_WITH_TEXT)
        assertTrue(matches.isNotEmpty())
    }
}
