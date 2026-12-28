package at.cip.galleryshare

import android.content.Context
import at.cip.galleryshare.domain.MediaCount

/** For example "3 photos", "1 video" or "3 photos and 1 video". */
internal fun MediaCount.text(context: Context): String {
    fun count(id: Int, value: Int) = context.resources.getQuantityString(id, value, value)
    return when {
        videos == 0 -> count(R.plurals.photos, photos)
        photos == 0 -> count(R.plurals.videos, videos)
        else -> context.getString(R.string.photos_and_videos, count(R.plurals.photos, photos), count(R.plurals.videos, videos))
    }
}
