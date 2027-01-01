package com.vap.scorecounter.data

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

/** Ошибка файла CSV: импорт не выполняется, база не изменяется. */
class HistoryCsvImportException(message: String) : Exception(message)

data class HistoryImportResult(
    val importedRecords: Int,
    val importedPlayers: Int,
    val skippedRows: Int
)

data class HistoryImportRecord(
    val gameName: String,
    val finishedAt: Long,
    val players: List<HistoryPlayer>
)

data class ParsedHistoryCsv(
    val records: List<HistoryImportRecord>,
    val skippedRows: Int
)

/**
 * Разбор CSV истории (SPEC, итерация 13).
 *
 * Формат совпадает с экспортом HistoryCsv: BOM, заголовок
 * «Дата,Игра,Участник,Счёт», RFC 4180, дата `dd.MM.yyyy HH:mm`.
 * CSV хранит время с точностью до минуты, поэтому строки одной игры
 * за одну минуту образуют одну запись истории.
 */
internal object HistoryCsvImporter {

    private val header = listOf("Дата", "Игра", "Участник", "Счёт")
    private val dateFormatter = DateTimeFormatter
        .ofPattern("dd.MM.uuuu HH:mm", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)

    fun parse(
        text: String,
        gameName: String,
        players: List<GamePlayerEntity>
    ): ParsedHistoryCsv {
        val content = text.removePrefix("\uFEFF")
        if (content.isBlank()) throw HistoryCsvImportException("Файл пуст")

        val rows = parseRows(content).filterNot { row ->
            row.size == 1 && row[0].isBlank()
        }
        if (rows.isEmpty()) throw HistoryCsvImportException("Файл пуст")
        if (rows.first() != header) {
            throw HistoryCsvImportException(
                "Неверный заголовок CSV. Ожидается: Дата,Игра,Участник,Счёт"
            )
        }

        val dataRows = rows.drop(1)
        if (dataRows.isEmpty()) {
            throw HistoryCsvImportException("В файле нет записей")
        }

        val expectedGameName = gameName.trim()
        val records = mutableListOf<HistoryImportRecord>()
        var skippedRows = 0
        var currentKey: Pair<Long, String>? = null
        var currentPlayers = mutableListOf<HistoryPlayer>()

        fun flush() {
            val key = currentKey ?: return
            records += HistoryImportRecord(
                gameName = key.second,
                finishedAt = key.first,
                players = currentPlayers.toList()
            )
            currentKey = null
            currentPlayers = mutableListOf()
        }

        dataRows.forEach { row ->
            if (row.size != 4) {
                skippedRows++
                return@forEach
            }
            val dateText = row[0].trim()
            val rowGameName = row[1].trim()
            val participantName = row[2].trim()
            val scoreText = row[3].trim()

            val finishedAt = parseDate(dateText)
            if (finishedAt == null || rowGameName != expectedGameName) {
                skippedRows++
                return@forEach
            }

            if (participantName.isEmpty() && scoreText.isEmpty()) {
                // Строка записи без участников: сама не добавляет игрока,
                // но сохраняет факт записи, если рядом нет других строк.
                val key = finishedAt to expectedGameName
                if (currentKey != key) {
                    flush()
                    currentKey = key
                }
                return@forEach
            }

            if (participantName.isEmpty()) {
                // Пустой участник при непустом счёте — невалидная строка.
                skippedRows++
                return@forEach
            }
            val score = scoreText.toIntOrNull()
            if (score == null) {
                skippedRows++
                return@forEach
            }

            val key = finishedAt to expectedGameName
            if (currentKey != key) {
                flush()
                currentKey = key
            }

            val candidates = players.filter { it.name == participantName }
            if (candidates.size == 1) {
                val playerId = candidates.single().id
                if (currentPlayers.any { it.playerId == playerId }) {
                    // В одной записи истории игрок не может встречаться дважды.
                    skippedRows++
                    return@forEach
                }
                currentPlayers += HistoryPlayer(playerId = playerId, score = score)
            } else {
                // Нового игрока не создаём: сохраняем имя в снимке.
                currentPlayers += HistoryPlayer(name = participantName, score = score)
            }
        }
        flush()

        return ParsedHistoryCsv(records = records, skippedRows = skippedRows)
    }

    private fun parseDate(value: String): Long? {
        if (value.isEmpty()) return null
        return try {
            val timestamp = LocalDateTime.parse(value, dateFormatter)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            timestamp.takeIf { it >= 0 }
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /** RFC 4180: запятая, кавычки, CR/LF внутри кавычек и удвоенные кавычки. */
    private fun parseRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var afterQuote = false
        var index = 0

        fun finishField() {
            fields.add(field.toString())
            field.setLength(0)
            afterQuote = false
        }

        fun finishRow() {
            finishField()
            rows.add(fields)
            fields = mutableListOf()
        }

        while (index < text.length) {
            val char = text[index]
            if (inQuotes) {
                if (char == '"') {
                    if (index + 1 < text.length && text[index + 1] == '"') {
                        field.append('"')
                        index += 2
                    } else {
                        inQuotes = false
                        afterQuote = true
                        index++
                    }
                } else {
                    field.append(char)
                    index++
                }
                continue
            }

            if (afterQuote) {
                when (char) {
                    ',' -> {
                        finishField()
                        index++
                    }
                    '\r' -> {
                        finishRow()
                        index += if (index + 1 < text.length && text[index + 1] == '\n') 2 else 1
                    }
                    '\n' -> {
                        finishRow()
                        index++
                    }
                    else -> throw HistoryCsvImportException(
                        "Файл повреждён или имеет неверный формат CSV"
                    )
                }
                continue
            }

            when (char) {
                '"' -> {
                    if (field.isEmpty()) {
                        inQuotes = true
                    } else {
                        // Кавычка внутри незакавыченного поля допустима как текст.
                        field.append(char)
                    }
                    index++
                }
                ',' -> {
                    finishField()
                    index++
                }
                '\r' -> {
                    finishRow()
                    index += if (index + 1 < text.length && text[index + 1] == '\n') 2 else 1
                }
                '\n' -> {
                    finishRow()
                    index++
                }
                else -> {
                    field.append(char)
                    index++
                }
            }
        }

        if (inQuotes) {
            throw HistoryCsvImportException("Файл повреждён или имеет неверный формат CSV")
        }
        if (field.isNotEmpty() || afterQuote || fields.isNotEmpty()) {
            fields.add(field.toString())
            rows.add(fields)
        }
        return rows
    }
}
