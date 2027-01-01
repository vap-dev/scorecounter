package com.vap.scorecounter.data.backup

import com.vap.scorecounter.data.HistoryPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GamesBackupCodecTest {

    @Test
    fun `round trip preserves all game player and history fields`() {
        val backup = backup(
            listOf(
                game(
                    players = listOf(
                        player(
                            id = 10,
                            name = "Иван, \"старший\"\n2",
                            customAvatarUri = "builtin://avatar_3",
                            score = -15,
                            initialScore = -20,
                            isActive = false,
                            isDeleted = true
                        ),
                        player(
                            id = 20,
                            name = "Мария 🎲",
                            customAvatarUri = "content://media/avatar/20",
                            isActive = true,
                            isDeleted = false
                        ),
                        player(
                            id = 30,
                            name = "Без аватарки",
                            customAvatarUri = null,
                            isActive = true,
                            isDeleted = false
                        )
                    ),
                    history = listOf(
                        BackupHistory(
                            gameName = "Игра \"Покер\", 100%\n🎲",
                            finishedAt = 1_700_000_000_000L,
                            players = listOf(
                                HistoryPlayer(playerId = 10, score = 42),
                                HistoryPlayer(
                                    playerId = null,
                                    name = "Старый игрок",
                                    colorHex = "#AABBCC",
                                    avatarResId = 7,
                                    score = -3
                                )
                            )
                        )
                    )
                )
            )
        )

        val decoded = GamesBackupCodec.decode(GamesBackupCodec.encode(backup))

        assertEquals(backup, decoded)
    }

    @Test
    fun `exported json has no BOM`() {
        val encoded = GamesBackupCodec.encode(backup())

        assertFalse(encoded.startsWith("\uFEFF"))
        assertTrue(encoded.startsWith("{"))
    }

    @Test
    fun `import accepts UTF-8 BOM`() {
        val backup = backup()
        val encoded = GamesBackupCodec.encode(backup)

        assertEquals(backup, GamesBackupCodec.decode("\uFEFF$encoded"))
    }

    @Test
    fun `empty games list is valid`() {
        val backup = backup(games = emptyList())

        assertEquals(backup, GamesBackupCodec.decode(GamesBackupCodec.encode(backup)))
    }

    @Test
    fun `blank file is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.decode("  \n\t ")
        }

        assertEquals("Файл пуст", exception.message)
    }

    @Test
    fun `malformed json is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.decode("{\"format\": \"scorecounter-games\",")
        }

        assertEquals("Файл повреждён или имеет неверный формат", exception.message)
    }

    @Test
    fun `foreign format is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.decode(
                GamesBackupCodec.encode(backup()).replace(
                    "\"scorecounter-games\"",
                    "\"other-app\""
                )
            )
        }

        assertEquals(
            "Файл не является резервной копией игр ScoreCounter",
            exception.message
        )
    }

    @Test
    fun `unsupported version is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.decode(
                GamesBackupCodec.encode(backup()).replace("\"version\": 1", "\"version\": 2")
            )
        }

        assertEquals("Версия файла резервной копии не поддерживается", exception.message)
    }

    @Test
    fun `duplicate game ids are rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(
                    listOf(
                        game(id = 1),
                        game(id = 1, name = "Другая игра")
                    )
                )
            )
        }

        assertEquals(
            "Файл содержит игры с одинаковыми идентификаторами",
            exception.message
        )
    }

    @Test
    fun `duplicate player ids within a game are rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(
                    listOf(
                        game(
                            players = listOf(
                                player(id = 10),
                                player(id = 10, name = "Другой игрок")
                            )
                        )
                    )
                )
            )
        }

        assertEquals(
            "Файл содержит игроков с одинаковыми идентификаторами",
            exception.message
        )
    }

    @Test
    fun `same game names are allowed`() {
        val backup = backup(
            listOf(
                game(id = 1, name = "Покер"),
                game(id = 2, name = "Покер")
            )
        )

        assertEquals(backup, GamesBackupCodec.decode(GamesBackupCodec.encode(backup)))
    }

    @Test
    fun `history reference to missing player is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(
                    listOf(
                        game(
                            players = listOf(player(id = 10)),
                            history = listOf(
                                BackupHistory(
                                    gameName = "Покер",
                                    finishedAt = 1_700_000_000_000L,
                                    players = listOf(
                                        HistoryPlayer(playerId = 99, score = 1)
                                    )
                                )
                            )
                        )
                    )
                )
            )
        }

        assertEquals(
            "История ссылается на отсутствующего игрока",
            exception.message
        )
    }

    @Test
    fun `duplicate player in one history record is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(
                    listOf(
                        game(
                            players = listOf(player(id = 10)),
                            history = listOf(
                                BackupHistory(
                                    gameName = "Покер",
                                    finishedAt = 1_700_000_000_000L,
                                    players = listOf(
                                        HistoryPlayer(playerId = 10, score = 1),
                                        HistoryPlayer(playerId = 10, score = 2)
                                    )
                                )
                            )
                        )
                    )
                )
            )
        }

        assertEquals(
            "В записи истории игрок указан несколько раз",
            exception.message
        )
    }

    @Test
    fun `invalid player color is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(listOf(game(players = listOf(player(colorHex = "red")))))
            )
        }

        assertEquals("Некорректный цвет игрока", exception.message)
    }

    @Test
    fun `invalid numeric boundaries are rejected`() {
        assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(backup(listOf(game(id = 0))))
        }
        assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(listOf(game(players = listOf(player(avatarResId = -1)))))
            )
        }
        assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(backup(listOf(game(startedAt = -1))))
        }
        assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(
                    listOf(
                        game(
                            history = listOf(
                                BackupHistory(
                                    gameName = "Покер",
                                    finishedAt = -1,
                                    players = emptyList()
                                )
                            )
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `empty names are rejected`() {
        assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(backup(listOf(game(name = " "))))
        }
        assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(listOf(game(players = listOf(player(name = "")))))
            )
        }
    }

    @Test
    fun `unsupported avatar scheme is rejected`() {
        val exception = assertThrows(GamesBackupException::class.java) {
            GamesBackupCodec.validate(
                backup(
                    listOf(
                        game(
                            players = listOf(
                                player(customAvatarUri = "https://example.com/avatar.png")
                            )
                        )
                    )
                )
            )
        }

        assertEquals("Некорректная ссылка на аватарку", exception.message)
    }

    private fun backup(games: List<BackupGame> = listOf(game())) = GamesBackup(
        format = GamesBackup.FORMAT,
        version = GamesBackup.VERSION,
        exportedAt = 1_700_000_000_000L,
        games = games
    )

    private fun game(
        id: Long = 1,
        name: String = "Покер",
        startedAt: Long? = 1_710_000_000_000L,
        players: List<BackupPlayer> = listOf(player()),
        history: List<BackupHistory> = emptyList()
    ) = BackupGame(
        id = id,
        name = name,
        createdAt = 1_700_000_000_000L,
        lastPlayedAt = 1_710_000_000_000L,
        startedAt = startedAt,
        initialScore = -5,
        stepSize = 10,
        players = players,
        history = history
    )

    private fun player(
        id: Long = 10,
        name: String = "Иван",
        colorHex: String = "#112233",
        avatarResId: Int = 1,
        customAvatarUri: String? = "builtin://avatar_1",
        score: Int = 5,
        initialScore: Int = 0,
        isActive: Boolean = true,
        isDeleted: Boolean = false
    ) = BackupPlayer(
        id = id,
        name = name,
        colorHex = colorHex,
        avatarResId = avatarResId,
        customAvatarUri = customAvatarUri,
        score = score,
        initialScore = initialScore,
        isActive = isActive,
        isDeleted = isDeleted
    )
}
