package at.cip.galleryshare

import android.content.ClipData
import android.content.Intent
import android.widget.TextView
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareIntentTest {
    @Test fun tapOutsideTheSheetReturnsToTheGallery() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, Uri.parse("content://gallery/one"))
            setClassName(InstrumentationRegistry.getInstrumentation().targetContext, ShareActivity::class.java.name)
        }
        ActivityScenario.launch<ShareActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<android.view.View>(R.id.sheet).performClick()
                assertFalse(activity.isFinishing)
                activity.findViewById<android.view.View>(R.id.outside).performClick()
                assertTrue(activity.isFinishing)
            }
        }
    }

    @Test fun titleFollowsTheLanguageUntilEditedAndOneLanguageStays() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, Uri.parse("content://gallery/one"))
            setClassName(InstrumentationRegistry.getInstrumentation().targetContext, ShareActivity::class.java.name)
        }
        ActivityScenario.launch<ShareActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val row = activity.findViewById<android.view.ViewGroup>(R.id.languages)
                val (german, spanish, english) = (0..2).map { row.getChildAt(it) as android.widget.CheckBox }
                val title = activity.findViewById<TextView>(R.id.share_title)
                spanish.isChecked = true
                german.isChecked = false
                english.isChecked = false
                assertTrue(title.text.matches(Regex("(Fotos \\d+-\\d+|Navidad|Nochevieja).*")))
                spanish.isChecked = false
                assertTrue(spanish.isChecked)
                title.text = "Oma 80"
                german.isChecked = true
                assertTrue(title.text.toString() == "Oma 80")
            }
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
        activity.window.decorView.findViewsWithText(matches, activity.resources.getQuantityString(R.plurals.share_title, count, count),
            TextView.FIND_VIEWS_WITH_TEXT)
        assertTrue(matches.isNotEmpty())
    }
}
