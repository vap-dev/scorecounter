package com.vap.scorecounter.data.backup

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Сериализация и проверка резервной копии игр (SPEC, итерация 12). */
internal object GamesBackupCodec {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
        prettyPrint = true
    }

    private val colorPattern = Regex("#[0-9A-Fa-f]{6}")

    fun encode(backup: GamesBackup): String = json.encodeToString(backup)

    fun decode(text: String): GamesBackup {
        // Google Drive/файловые менеджеры могут добавить UTF-8 BOM.
        val content = text.removePrefix("\uFEFF")
        if (content.isBlank()) throw GamesBackupException("Файл пуст")

        val backup = try {
            json.decodeFromString<GamesBackup>(content)
        } catch (_: Exception) {
            throw GamesBackupException("Файл повреждён или имеет неверный формат")
        }
        validate(backup)
        return backup
    }

    fun validate(backup: GamesBackup) {
        if (backup.format != GamesBackup.FORMAT) {
            throw GamesBackupException("Файл не является резервной копией игр ScoreCounter")
        }
        if (backup.version != GamesBackup.VERSION) {
            throw GamesBackupException("Версия файла резервной копии не поддерживается")
        }
        if (backup.exportedAt < 0) {
            throw GamesBackupException("Некорректное время экспорта")
        }

        val gameIds = mutableSetOf<Long>()
        backup.games.forEach { game ->
            if (game.id <= 0 || !gameIds.add(game.id)) {
                throw GamesBackupException("Файл содержит игры с одинаковыми идентификаторами")
            }
            if (game.name.isBlank()) {
                throw GamesBackupException("Название игры не может быть пустым")
            }
            if (game.createdAt < 0 || game.lastPlayedAt < 0 ||
                (game.startedAt != null && game.startedAt < 0)
            ) {
                throw GamesBackupException("Некорректные даты игры")
            }

            val playerIds = mutableSetOf<Long>()
            game.players.forEach { player ->
                if (player.id <= 0 || !playerIds.add(player.id)) {
                    throw GamesBackupException("Файл содержит игроков с одинаковыми идентификаторами")
                }
                if (player.name.isBlank()) {
                    throw GamesBackupException("Имя игрока не может быть пустым")
                }
                if (!colorPattern.matches(player.colorHex)) {
                    throw GamesBackupException("Некорректный цвет игрока")
                }
                if (player.avatarResId < 0) {
                    throw GamesBackupException("Некорректный идентификатор аватарки")
                }
                player.customAvatarUri?.let { uri ->
                    if (!isSupportedAvatarUri(uri)) {
                        throw GamesBackupException("Некорректная ссылка на аватарку")
                    }
                }
            }

            game.history.forEach { record ->
                if (record.gameName.isBlank()) {
                    throw GamesBackupException("Название игры в истории не может быть пустым")
                }
                if (record.finishedAt < 0) {
                    throw GamesBackupException("Некорректная дата записи истории")
                }
                val referencedPlayers = mutableSetOf<Long>()
                record.players.forEach { snapshotPlayer ->
                    if (snapshotPlayer.colorHex.isNotEmpty() &&
                        !colorPattern.matches(snapshotPlayer.colorHex)
                    ) {
                        throw GamesBackupException("Некорректный цвет в истории")
                    }
                    val playerId = snapshotPlayer.playerId ?: return@forEach
                    if (playerId <= 0 || !playerIds.contains(playerId)) {
                        throw GamesBackupException(
                            "История ссылается на отсутствующего игрока"
                        )
                    }
                    if (!referencedPlayers.add(playerId)) {
                        throw GamesBackupException(
                            "В записи истории игрок указан несколько раз"
                        )
                    }
                }
            }
        }
    }

    private fun isSupportedAvatarUri(uri: String): Boolean =
        uri.isNotBlank() && (
            uri.startsWith("builtin://avatar_") ||
                uri.startsWith("file://") ||
                uri.startsWith("content://")
            )
}
