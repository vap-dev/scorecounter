package com.vap.scorecounter.ui.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GamesBackupFileTest {

    @Test
    fun `file name contains sanitized game name and timestamp`() {
        val fileName = GamesBackupFile.exportFileName("Бассейн", 0L)

        assertTrue(
            Regex("""scorecounter-Бассейн-\d{8}-\d{6}-\d{3}\.json""")
                .matches(fileName)
        )
    }

    @Test
    fun `invalid file name characters are replaced`() {
        assertEquals(
            "Мой_покер_ тест_",
            GamesBackupFile.sanitizeGameName("Мой/покер: тест?")
        )
    }

    @Test
    fun `blank or dot only game name falls back to game`() {
        assertEquals("game", GamesBackupFile.sanitizeGameName("   "))
        assertEquals("game", GamesBackupFile.sanitizeGameName("..."))
    }
}
