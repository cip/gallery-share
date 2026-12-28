package at.cip.galleryshare

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.provider.MediaStore
import android.widget.TextView
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import at.cip.galleryshare.domain.MediaCount
import org.junit.Assert.assertEquals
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
                assertTrue(title.text.startsWith("Fotos 20"))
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

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun galleriesFindTheAppForPhotosVideosAndMixedSelections() {
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE))
            for (type in listOf("image/jpeg", "video/mp4", "video/*", "*/*")) {
                val found = context.packageManager.queryIntentActivities(Intent(action).setType(type).setPackage(context.packageName), 0)
                assertEquals("$action $type", listOf(ShareActivity::class.java.name), found.map { it.activityInfo.name })
            }
        val other = Intent(Intent.ACTION_SEND).setType("application/pdf").setPackage(context.packageName)
        assertTrue(context.packageManager.queryIntentActivities(other, 0).isEmpty())
    }

    @Test fun videosAndMixedSelectionsFromTheMediaStoreAreCounted() {
        val image = insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/jpeg", "jpg")
        val video = insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/mp4", "mp4")
        val document = insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "application/pdf", "pdf")
        try {
            launch("video/mp4", video) { assertCount(it, 1, videos = 1) }
            launch("*/*", image, video) {
                assertCount(it, 2, videos = 1)
                assertEquals(android.view.View.VISIBLE, it.findViewById<android.view.View>(R.id.options).visibility)
            }
            // Never share only a part of the selection.
            launch("*/*", image, document) {
                assertEquals(it.getString(R.string.unsupported), it.findViewById<TextView>(R.id.message).text.toString())
                assertEquals(android.view.View.GONE, it.findViewById<android.view.View>(R.id.options).visibility)
            }
        } finally {
            for (uri in listOf(image, video, document)) context.contentResolver.delete(uri, null, null)
        }
    }

    private fun insert(collection: Uri, type: String, extension: String): Uri =
        requireNotNull(context.contentResolver.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "gallery-share-test-${System.nanoTime()}.$extension")
            put(MediaStore.MediaColumns.MIME_TYPE, type)
        }))

    private fun launch(type: String, vararg uris: Uri, check: (ShareActivity) -> Unit) {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).setClass(context, ShareActivity::class.java)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(*uris))
        ActivityScenario.launch<ShareActivity>(intent).use { it.onActivity(check) }
    }

    private fun assertCount(activity: ShareActivity, count: Int, videos: Int = 0) {
        val matches = arrayListOf<android.view.View>()
        activity.window.decorView.findViewsWithText(matches, activity.getString(R.string.share_title, MediaCount(count - videos, videos).text(activity)),
            TextView.FIND_VIEWS_WITH_TEXT)
        assertTrue(matches.isNotEmpty())
    }
}
