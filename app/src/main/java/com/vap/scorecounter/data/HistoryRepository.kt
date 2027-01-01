package com.vap.scorecounter.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer

/** История завершённых игр (SPEC 3.3): снимок в playersJson при удалении игры. */
class HistoryRepository(
    private val database: AppDatabase,
    private val historyDao: HistoryDao
) {

    fun observeByGame(gameId: Long): Flow<List<HistoryEntity>> = historyDao.observeByGame(gameId)

    suspend fun snapshot(gameId: Long, gameName: String, players: List<GamePlayerEntity>): Long =
        historyDao.insert(
            HistoryEntity(
                gameId = gameId,
                gameName = gameName,
                finishedAt = System.currentTimeMillis(),
                playersJson = HistoryJson.encodeToString(
                    kotlinx.serialization.builtins.ListSerializer(HistoryPlayer.serializer()),
                    players.toHistoryPlayers()
                )
            )
        )

    suspend fun get(id: Long): HistoryEntity? = historyDao.getById(id)

    suspend fun delete(id: Long) = historyDao.deleteById(id)

    /**
     * Импорт истории из CSV (SPEC, итерация 13). Все корректные записи
     * вставляются одной транзакцией; при ошибке база не изменяется.
     */
    suspend fun importCsv(gameId: Long, csv: String): HistoryImportResult =
        database.withTransaction {
            val game = database.gameDao().getById(gameId)
                ?: throw HistoryCsvImportException("Игра не найдена")
            val players = database.gamePlayerDao().getAllByGame(gameId)
            val parsed = HistoryCsvImporter.parse(csv, game.name, players)
            val serializer = ListSerializer(HistoryPlayer.serializer())
            parsed.records.forEach { record ->
                historyDao.insert(
                    HistoryEntity(
                        gameId = gameId,
                        gameName = record.gameName,
                        finishedAt = record.finishedAt,
                        playersJson = HistoryJson.encodeToString(serializer, record.players)
                    )
                )
            }
            HistoryImportResult(
                importedRecords = parsed.records.size,
                importedPlayers = parsed.records.sumOf { it.players.size },
                skippedRows = parsed.skippedRows
            )
        }
}
