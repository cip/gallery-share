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

    @Test fun readmeStartsWithTheNoticeInEveryLanguage() {
        val lines = Invitation("Oma 80", day, Language.entries).readme().lines().filter { it.isNotBlank() }
        assertTrue(lines.take(3).all { it.startsWith("**") && "2027" in it })
        assertTrue(lines.drop(3).all { it.startsWith("- ") })
        assertEquals(9, lines.size - 3)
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
