package at.cip.galleryshare.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Random

class InvitationTest {
    private val day = LocalDate.of(2027, 5, 27)

    @Test fun messageUsesOnlyTheChosenLanguages() {
        assertEquals("Oma 80 (1 foto)\nDisponible hasta el 27 de mayo de 2027. Guarda lo que quieras conservar.\n\nVer:\nhttps://x",
            Invitation("Oma 80", day, listOf(Language.SPANISH)).message(1, "https://x"))
        val mixed = Invitation("Oma 80", null, listOf(Language.GERMAN, Language.SPANISH)).message(12, "https://x").split("\n\n")
        assertEquals(3, mixed.first().lines().size)
        assertTrue(mixed.first().startsWith("Oma 80 (12 Fotos)\n"))
        assertEquals(listOf("Ansehen / Ver:\nhttps://x",
            "Alle herunterladen (ZIP) / Descargar todas (ZIP):\nhttps://x/download"), mixed.drop(1))
        val plain = Invitation("Oma 80", day, listOf(Language.SPANISH, Language.GERMAN))
        assertEquals(plain.message(2, "https://x") + "\n\nCompartido con Gallery Share:\nhttps://github.com/cip/gallery-share",
            plain.message(2, "https://x", credit = true))
    }

    @Test fun readmeStartsWithEveryNoticeAndFitsOnPhones() {
        val blocks = Invitation("Oma 80", LocalDate.of(2027, 9, 27), Language.entries).readme().split("\n\n")
        assertTrue(blocks.take(3).all { "2027" in it })
        assertTrue(blocks[3].startsWith("**Alle Fotos speichern**  \n① "))
        for (month in 1L..12) for (until in listOf(null, day.withDayOfMonth(28).plusMonths(month)))
            for (line in Invitation("Oma 80", until, Language.entries).readme().lines()) {
                val text = line.replace("*", "").trim()
                assertTrue(text, text.length <= 36)
            }
    }

    @Test fun titlesAreSafeFolderNames() {
        assertEquals("Oma 80 Fest", Invitation.cleanTitle("  ../Oma: 80%\n\\Fest?. "))
        assertEquals("", Invitation.cleanTitle(" .. / . "))
        assertEquals("Cumpleaños 🎂", Invitation.cleanTitle("Cumplean\u0303os 🎂"))
        val random = Random(1)
        val alphabet = "aä🎂 ./\\%:\n\u202E\u0303".toCharArray()
        repeat(5000) {
            val title = Invitation.cleanTitle(String(CharArray(random.nextInt(120)) { alphabet[random.nextInt(alphabet.size)] }))
            assertEquals(title, Invitation.cleanTitle(title))
            assertTrue(title.length <= Invitation.MAX_TITLE)
            assertTrue(title.none { it in "/\\%:\n" } && !title.startsWith(".") && title != "..")
        }
    }

    @Test fun suggestedTitlesCoverDaysRangesAndHolidays() {
        val both = listOf(Language.GERMAN, Language.SPANISH)
        fun title(first: String, last: String = first, languages: List<Language> = both) =
            Invitation.defaultTitle(languages, LocalDate.parse(first), LocalDate.parse(last))
        val cases = listOf(
            title("2026-12-28") to "Fotos 2026-12-28",
            title("2026-12-28", languages = listOf(Language.ENGLISH)) to "Photos 2026-12-28",
            title("2026-12-23", "2026-12-26") to "Fotos 2026-12-23 – 26",
            title("2026-11-28", "2026-12-03") to "Fotos 2026-11-28 – 12-03",
            title("2026-12-30", "2027-01-02") to "Fotos 2026-12-30 – 2027-01-02",
            title("2027-01-01") to "Fotos 2027-01-01",
            title("2026-12-24", "2026-12-26") to "Weihnachten · Navidad 2026",
            title("2026-12-25", languages = listOf(Language.SPANISH)) to "Navidad 2026",
            title("2026-12-31", "2027-01-01", Language.entries) to "Silvester · Nochevieja · New Year's Eve 2026"
        )
        for ((actual, expected) in cases) {
            assertEquals(expected, actual)
            assertEquals(expected, Invitation.cleanTitle(expected))
        }
    }
}
