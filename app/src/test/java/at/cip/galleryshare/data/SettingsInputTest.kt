package at.cip.galleryshare.data

import at.cip.galleryshare.data.SettingsInput.Kind
import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class SettingsInputTest {
    private val valid = NextcloudSettings("https://cloud.example.org", "user@example.org", "secret",
        "/Fotos/2026/2026-12", "/GalleryShareTest/Shares")

    private fun kind(settings: NextcloudSettings) = SettingsInput.problem(SettingsInput.normalize(settings))?.kind

    @Test fun commonSpellingsAreCorrected() {
        assertEquals(valid, SettingsInput.normalize(valid.copy(
            server = " cloud.example.org/index.php/apps/files ", username = " user@example.org ",
            sourceDirectory = "Fotos/2026/2026-12/\n\n /Fotos//2026/2026-12",
            shareDirectory = " GalleryShareTest/Shares/ ")))
        assertEquals("https://cloud.example.org/nc", SettingsInput.server("HTTPS://cloud.example.org/nc/"))
        assertEquals("", SettingsInput.folder(" / "))
        assertNull(kind(valid))
    }

    @Test fun eachProblemIsNamed() {
        assertEquals(Kind.SERVER_MISSING, kind(valid.copy(server = " ")))
        assertEquals(Kind.SERVER_INSECURE, kind(valid.copy(server = "http://cloud.example.org")))
        assertEquals(Kind.SERVER_INVALID, kind(valid.copy(server = "cloud example")))
        assertEquals(Kind.USERNAME, kind(valid.copy(username = "")))
        assertEquals(Kind.FOLDERS_MISSING, kind(valid.copy(sourceDirectory = "", shareDirectory = "")))
        assertEquals(Kind.FOLDERS_MISSING, kind(valid.copy(sourceDirectory = "")))
        assertEquals(Kind.SHARE_FOLDER_MISSING, kind(valid.copy(shareDirectory = "")))
        assertNull(SettingsInput.problem(valid.copy(shareDirectory = ""), sharing = false))
        assertEquals(SettingsInput.Problem(Kind.FOLDER_INVALID, "/a/../b"),
            SettingsInput.problem(valid.copy(sourceDirectory = "/a/../b")))
        assertEquals(SettingsInput.Problem(Kind.OVERLAP, "/fotos", "/Fotos/2026/2026-12"),
            SettingsInput.problem(valid.copy(shareDirectory = "/fotos")))
    }

    @Test fun acceptedInputAlwaysMeetsTheSafetyRules() {
        val parts = listOf("a", "A", "b", "ä", "a\u0308", "/", "/", " ", "..", ".", "%", "\\", "\n")
        val random = Random(20261227)
        fun text() = (0..random.nextInt(6)).joinToString("") { parts[random.nextInt(parts.size)] }
        var accepted = 0
        repeat(20_000) {
            val input = SettingsInput.normalize(valid.copy(sourceDirectory = text(), shareDirectory = text()))
            if (SettingsInput.problem(input) == null) {
                ShareFolders(input)
                accepted++
            }
        }
        assertTrue(accepted > 100)
    }
}
