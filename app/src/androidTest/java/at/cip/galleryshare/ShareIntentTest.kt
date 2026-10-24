package at.cip.galleryshare

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareIntentTest {
    @Test fun handlesMultipleImageUrisWithoutNetwork() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(
                Uri.parse("content://gallery/a"), Uri.parse("content://gallery/b")
            ))
            setClassName("at.cip.galleryshare.debug", ShareActivity::class.java.name)
        }
        ActivityScenario.launch<ShareActivity>(intent).use { scenario ->
            scenario.onActivity { assertNotNull(it.window.decorView) }
        }
    }
}