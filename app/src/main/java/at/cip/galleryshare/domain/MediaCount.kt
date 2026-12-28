package at.cip.galleryshare.domain

/** How many photos and videos a selection or share holds. */
data class MediaCount(val photos: Int, val videos: Int) {
    val total: Int get() = photos + videos

    companion object {
        private val VIDEO = setOf("mp4", "m4v", "mov", "3gp", "3gpp", "3g2", "mkv", "webm", "avi", "mpg", "mpeg", "mts", "m2ts", "ts", "wmv", "flv", "ogv")

        /** Only for wording and previews, never to decide which file is copied. */
        fun isVideo(name: String) = name.substringAfterLast('.', "").lowercase() in VIDEO

        fun of(names: Collection<String>) = names.count(::isVideo).let { MediaCount(names.size - it, it) }
    }
}
