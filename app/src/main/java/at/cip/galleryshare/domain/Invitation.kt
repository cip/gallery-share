package at.cip.galleryshare.domain

import java.text.Normalizer
import java.time.LocalDate

/** Languages for recipients. They do not depend on the language of the app. */
enum class Language(val code: String, val label: String) {
    GERMAN("de", "Deutsch"), SPANISH("es", "Español"), ENGLISH("en", "English");

    companion object {
        fun of(code: String) = entries.firstOrNull { it.code == code }
    }
}

/** What recipients see: the folder title, the last day online (null for no limit) and languages. */
data class Invitation(val title: String, val until: LocalDate?, val languages: List<Language>) {
    init {
        require(title.isNotEmpty() && title == cleanTitle(title))
        require(languages.isNotEmpty())
    }

    /**
     * Text for the messenger. The page comes first, because messengers preview the first link. Nextcloud
     * offers everything as one ZIP file below "/download". [credit] adds a link to this app.
     */
    fun message(media: MediaCount, link: String, credit: Boolean = false): String {
        fun label(german: String, spanish: String, english: String) = languages.joinToString(" / ", postfix = ":") {
            when (it) {
                Language.GERMAN -> german
                Language.SPANISH -> spanish
                Language.ENGLISH -> english
            }
        }
        return listOfNotNull(
            (listOf("$title (${count(languages.first(), media)})") + languages.map(::notice)).joinToString("\n"),
            label("Ansehen", "Ver", "View") + "\n" + link,
            label("Alle herunterladen (ZIP)", if (media.videos == 0) "Descargar todas (ZIP)" else "Descargar todo (ZIP)", "Download all (ZIP)") + "\n$link/download",
            when (languages.first()) {
                Language.GERMAN -> "Geteilt mit Gallery Share:"
                Language.SPANISH -> "Compartido con Gallery Share:"
                Language.ENGLISH -> "Shared with Gallery Share:"
            }.plus("\n$PROJECT").takeIf { credit }
        ).joinToString("\n\n")
    }

    /**
     * Nextcloud shows this file above the files. On phones it cuts off long lines and indents lists,
     * so every line is short. The notices come first in every language.
     */
    fun readme(media: MediaCount): String = (languages.map(::shortNotice) + languages.map { help(it, media) }).joinToString("\n\n", postfix = "\n") { block ->
        // Two spaces keep the line break in Markdown.
        block.trimIndent().trim().replace(Regex("(?<!\n)\n(?!\n)"), "  \n")
    }

    private fun count(language: Language, media: MediaCount): String {
        val (photos, videos) = when (language) {
            Language.GERMAN -> (if (media.photos == 1) "Foto" else "Fotos") to (if (media.videos == 1) "Video" else "Videos")
            Language.SPANISH -> (if (media.photos == 1) "foto" else "fotos") to (if (media.videos == 1) "vídeo" else "vídeos")
            Language.ENGLISH -> (if (media.photos == 1) "photo" else "photos") to (if (media.videos == 1) "video" else "videos")
        }
        return listOfNotNull(
            "${media.photos} $photos".takeIf { media.photos > 0 || media.videos == 0 },
            "${media.videos} $videos".takeIf { media.videos > 0 }
        ).joinToString()
    }

    private fun notice(language: Language): String {
        val date = until
        return when (language) {
            Language.GERMAN -> (if (date == null) "Der Link bleibt nicht für immer online." else "Online bis $date.") +
                " Speichere, was du behalten möchtest."
            Language.SPANISH -> (if (date == null) "El enlace no estará disponible para siempre." else "Disponible hasta el $date.") +
                " Guarda lo que quieras conservar."
            Language.ENGLISH -> (if (date == null) "The link will not stay online forever." else "Online until $date.") +
                " Save what you want to keep."
        }
    }

    private fun shortNotice(language: Language): String {
        val date = until
        return when (language) {
            Language.GERMAN -> (if (date == null) "**Der Link wird später gelöscht.**" else "**Online bis $date.**") +
                "\n**Speichere, was dir wichtig ist.**"
            Language.SPANISH -> (if (date == null) "**El enlace se borrará más adelante.**" else "**Disponible hasta el $date.**") +
                "\n**Guarda lo que quieras conservar.**"
            Language.ENGLISH -> (if (date == null) "**The link will be removed later.**" else "**Online until $date.**") +
                "\n**Save what you want to keep.**"
        }
    }

    /** Follows the public page of Nextcloud 32 on a phone. */
    private fun help(language: Language, media: MediaCount) = if (media.videos == 0) photoHelp(language) else when (language) {
        Language.GERMAN -> """
            **Alles speichern**
            ① Kästchen über der Liste antippen
            ② „Herunterladen“ antippen
            ③ ZIP-Datei öffnen
            ④ „Entpacken“ antippen

            **Nur eine Datei speichern**
            ① ••• neben der Datei antippen
            ② „Herunterladen“ antippen

            Die Dateien sind unter „Downloads“.
        """
        Language.SPANISH -> """
            **Guardar todo**
            ① Marca la casilla sobre la lista
            ② Toca «Descargar»
            ③ Abre el archivo ZIP
            ④ Toca «Extraer»

            **Guardar solo un archivo**
            ① Toca ••• junto al archivo
            ② Toca «Descargar»

            Los archivos están en «Descargas».
        """
        Language.ENGLISH -> """
            **Save everything**
            ① Tick the box above the list
            ② Tap “Download”
            ③ Open the ZIP file
            ④ Tap “Extract”

            **Save just one file**
            ① Tap ••• next to the file
            ② Tap “Download”

            The files are in “Downloads”.
        """
    }

    /** Keep this text stable: a repeated share is recognized by its unchanged contents. */
    private fun photoHelp(language: Language) = when (language) {
        Language.GERMAN -> """
            **Alle Fotos speichern**
            ① Kästchen über der Liste antippen
            ② „Herunterladen“ antippen
            ③ ZIP-Datei öffnen
            ④ „Entpacken“ antippen

            **Nur ein Foto speichern**
            ① ••• neben dem Foto antippen
            ② „Herunterladen“ antippen

            Die Fotos sind unter „Downloads“.
        """
        Language.SPANISH -> """
            **Guardar todas las fotos**
            ① Marca la casilla sobre la lista
            ② Toca «Descargar»
            ③ Abre el archivo ZIP
            ④ Toca «Extraer»

            **Guardar solo una foto**
            ① Toca ••• junto a la foto
            ② Toca «Descargar»

            Las fotos están en «Descargas».
        """
        Language.ENGLISH -> """
            **Save all photos**
            ① Tick the box above the list
            ② Tap “Download”
            ③ Open the ZIP file
            ④ Tap “Extract”

            **Save just one photo**
            ① Tap ••• next to the photo
            ② Tap “Download”

            The photos are in “Downloads”.
        """
    }

    companion object {
        const val MAX_TITLE = 80
        const val PROJECT = "https://github.com/cip/gallery-share"
        /** Halves of characters outside the basic plane, for example from a cut emoji. */
        private val BROKEN = Regex("[\\uD800-\\uDBFF](?![\\uDC00-\\uDFFF])|(?<![\\uD800-\\uDBFF])[\\uDC00-\\uDFFF]")

        /**
         * Suggestion for [media] taken from [first] to [last], with ISO dates. The end of a range leaves out
         * what it shares with the start.
         */
        fun defaultTitle(language: Language, media: MediaCount, first: LocalDate, last: LocalDate = first): String {
            val end = when {
                first == last -> ""
                first.year != last.year -> " – $last"
                first.month != last.month -> " – " + last.toString().substring(5)
                else -> " – " + last.toString().substring(8)
            }
            val photos = if (language == Language.ENGLISH) "Photos" else "Fotos"
            val videos = if (language == Language.SPANISH) "Vídeos" else "Videos"
            val kind = when {
                media.videos == 0 -> photos
                media.photos == 0 -> videos
                else -> when (language) {
                    Language.GERMAN -> "Fotos und Videos"
                    Language.SPANISH -> "Fotos y vídeos"
                    Language.ENGLISH -> "Photos and videos"
                }
            }
            return "$kind $first$end"
        }

        /** The title is also a folder name, so characters that servers or ZIP tools reject become spaces. */
        fun cleanTitle(text: String): String {
            val spaced = Normalizer.normalize(text.replace(BROKEN, " "), Normalizer.Form.NFC).map {
                if (it in "/\\%<>:\"|?*" || it.isISOControl() || it.isWhitespace() || it in '\u202A'..'\u202E' ||
                    it in '\u2066'..'\u2069') ' ' else it
            }.joinToString("").replace(Regex(" +"), " ").trim(' ', '.').take(MAX_TITLE)
            return spaced.dropLastWhile(Char::isHighSurrogate).trim(' ', '.')
        }
    }
}
