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

    /** Text for the messenger. The link comes last, on its own line. */
    fun message(photos: Int, link: String): String =
        (listOf("$title (${count(photos)})") + languages.map(::notice) + link).joinToString("\n")

    /** Nextcloud shows this file above the photos. The notices come first in every language. */
    fun readme(): String = languages.joinToString("\n\n", postfix = "\n\n") { "**${notice(it)}**" } +
        languages.joinToString("\n") { help(it) }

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

    private fun help(language: Language) = when (language) {
        Language.GERMAN -> """
            - Ein Foto speichern: Tippe das Foto an und dann auf Herunterladen.
            - Alle speichern: Lade alles herunter. Du bekommst eine ZIP-Datei. Tippe sie an und wähle „Entpacken“.
            - Du findest die Fotos danach unter Downloads.
        """
        Language.SPANISH -> """
            - Guardar una foto: toca la foto y después Descargar.
            - Guardar todas: descarga todo. Recibirás un archivo ZIP. Tócalo y elige «Extraer».
            - Después encontrarás las fotos en Descargas.
        """
        Language.ENGLISH -> """
            - Save one photo: tap the photo, then Download.
            - Save all: download everything. You get a ZIP file. Tap it and choose “Extract”.
            - You then find the photos in Downloads.
        """
    }.trimIndent() + "\n"

    companion object {
        const val MAX_TITLE = 80
        /** Halves of characters outside the basic plane, for example from a cut emoji. */
        private val BROKEN = Regex("[\\uD800-\\uDBFF](?![\\uDC00-\\uDFFF])|(?<![\\uD800-\\uDBFF])[\\uDC00-\\uDFFF]")

        fun defaultTitle(language: Language, day: LocalDate): String = cleanTitle(when (language) {
            Language.GERMAN -> "Fotos vom "
            Language.SPANISH -> "Fotos del "
            Language.ENGLISH -> "Photos from "
        } + format(day, language))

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
