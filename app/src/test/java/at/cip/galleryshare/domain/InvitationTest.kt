package at.cip.galleryshare.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Random

class InvitationTest {
    private val day = LocalDate.of(2027, 5, 27)

    @Test fun messageUsesOnlyTheChosenLanguages() {
        assertEquals("Oma 80 (1 foto)\nDisponible hasta el 27 de mayo de 2027. Guarda lo que quieras conservar.\nhttps://x",
            Invitation("Oma 80", day, listOf(Language.SPANISH)).message(1, "https://x"))
        val mixed = Invitation("Oma 80", null, listOf(Language.GERMAN, Language.SPANISH)).message(12, "https://x").lines()
        assertEquals("Oma 80 (12 Fotos)", mixed.first())
        assertEquals(4, mixed.size)
        assertEquals("https://x", mixed.last())
    }

    @Test fun readmeStartsWithEveryNoticeAndFitsOnPhones() {
        val blocks = Invitation("Oma 80", LocalDate.of(2027, 9, 27), Language.entries).readme("https://example.org/s/token").split("\n\n")
        assertTrue(blocks.take(3).all { "2027" in it })
        assertTrue(blocks[3].startsWith("**Alle Fotos speichern**  \n① [Alle Fotos herunterladen](https://example.org/s/token/download)"))
        for (month in 1L..12) for (until in listOf(null, day.withDayOfMonth(28).plusMonths(month)))
            for (line in Invitation("Oma 80", until, Language.entries).readme("https://example.org/s/token").lines()) {
                val text = line.replace("*", "").replace(Regex("\\(https[^)]*\\)"), "").trim()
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
        for (language in Language.entries) assertTrue(Invitation.defaultTitle(language, day).contains("2027"))
    }
}
