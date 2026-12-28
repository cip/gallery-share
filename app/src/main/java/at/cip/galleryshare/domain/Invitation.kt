package at.cip.galleryshare.domain

import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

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
    fun message(photos: Int, link: String, credit: Boolean = false): String {
        fun label(german: String, spanish: String, english: String) = languages.joinToString(" / ", postfix = ":") {
            when (it) {
                Language.GERMAN -> german
                Language.SPANISH -> spanish
                Language.ENGLISH -> english
            }
        }
        return listOfNotNull(
            (listOf("$title (${count(photos)})") + languages.map(::notice)).joinToString("\n"),
            label("Ansehen", "Ver", "View") + "\n" + link,
            (label("Alle herunterladen (ZIP)", "Descargar todas (ZIP)", "Download all (ZIP)") + "\n$link/download")
                .takeIf { photos > 1 },
            when (languages.first()) {
                Language.GERMAN -> "Geteilt mit Gallery Share:"
                Language.SPANISH -> "Compartido con Gallery Share:"
                Language.ENGLISH -> "Shared with Gallery Share:"
            }.plus("\n$PROJECT").takeIf { credit }
        ).joinToString("\n\n")
    }

    /**
     * Nextcloud shows this file above the photos. On phones it cuts off long lines and indents lists,
     * so every line is short. The notices come first in every language.
     */
    fun readme(): String = (languages.map(::shortNotice) + languages.map(::help)).joinToString("\n\n", postfix = "\n") { block ->
        // Two spaces keep the line break in Markdown.
        block.trimIndent().trim().replace(Regex("(?<!\n)\n(?!\n)"), "  \n")
    }

    private fun count(photos: Int) = when (languages.first()) {
        Language.GERMAN -> if (photos == 1) "1 Foto" else "$photos Fotos"
        Language.SPANISH -> if (photos == 1) "1 foto" else "$photos fotos"
        Language.ENGLISH -> if (photos == 1) "1 photo" else "$photos photos"
    }

    private fun notice(language: Language): String {
        val date = until?.let { format(it, language) }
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
        val date = until?.let { format(it, language) }
        return when (language) {
            Language.GERMAN -> (if (date == null) "**Der Link wird später gelöscht.**" else "**Online bis $date.**") +
                "\n**Speichere, was dir wichtig ist.**"
            Language.SPANISH -> (if (date == null) "**El enlace se borrará más adelante.**" else "**Disponible hasta el**\n**$date.**") +
                "\n**Guarda lo que quieras conservar.**"
            Language.ENGLISH -> (if (date == null) "**The link will be removed later.**" else "**Online until $date.**") +
                "\n**Save what you want to keep.**"
        }
    }

    /** Follows the public page of Nextcloud 32 on a phone. */
    private fun help(language: Language) = when (language) {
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
         * Suggestion for photos taken from [first] to [last]: a holiday that covers all of them, or a short
         * numeric date. Slashes are not possible in folder names.
         */
        fun defaultTitle(language: Language, first: LocalDate, last: LocalDate = first): String {
            holiday(language, first, last)?.let { return it }
            fun LocalDate.text(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, Locale.ROOT))
            val sameYear = first.year == last.year
            val sameMonth = sameYear && first.month == last.month
            return when (language) {
                Language.GERMAN -> "Fotos " + when {
                    first == last -> ""
                    sameMonth -> first.text("d.") + "–"
                    sameYear -> first.text("d.M.") + "–"
                    else -> first.text("d.M.yyyy") + "–"
                } + last.text("d.M.yyyy")
                Language.SPANISH -> "Fotos " + when {
                    first == last -> ""
                    sameMonth -> first.text("d") + " al "
                    sameYear -> first.text("d-M") + " al "
                    else -> first.text("d-M-yyyy") + " al "
                } + last.text("d-M-yyyy")
                Language.ENGLISH -> "Photos " + if (first == last) "$first" else "$first to $last"
            }
        }

        private fun holiday(language: Language, first: LocalDate, last: LocalDate): String? {
            val year = first.year
            fun within(from: LocalDate, to: LocalDate) = first >= from && last <= to
            return when {
                within(LocalDate.of(year, 12, 24), LocalDate.of(year, 12, 26)) -> when (language) {
                    Language.GERMAN -> "Weihnachten"
                    Language.SPANISH -> "Navidad"
                    Language.ENGLISH -> "Christmas"
                }
                within(LocalDate.of(year, 12, 31), LocalDate.of(year + 1, 1, 1)) -> when (language) {
                    Language.GERMAN -> "Silvester"
                    Language.SPANISH -> "Nochevieja"
                    Language.ENGLISH -> "New Year's Eve"
                }
                else -> return null
            } + " $year"
        }

        /** The title is also a folder name, so characters that servers or ZIP tools reject become spaces. */
        fun cleanTitle(text: String): String {
            val spaced = Normalizer.normalize(text.replace(BROKEN, " "), Normalizer.Form.NFC).map {
                if (it in "/\\%<>:\"|?*" || it.isISOControl() || it.isWhitespace() || it in '\u202A'..'\u202E' ||
                    it in '\u2066'..'\u2069') ' ' else it
            }.joinToString("").replace(Regex(" +"), " ").trim(' ', '.').take(MAX_TITLE)
            return spaced.dropLastWhile(Char::isHighSurrogate).trim(' ', '.')
        }

        private fun format(day: LocalDate, language: Language): String {
            // Keeps regional forms such as the Austrian month name.
            val locale = Locale.getDefault().takeIf { it.language == language.code } ?: Locale(language.code)
            return day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
        }
    }
}
