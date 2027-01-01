package com.vap.scorecounter.ui.history

/** CSV-представление истории игры (SPEC, итерация 11). */
internal object HistoryCsv {

    /** UTF-8 BOM: нужен Google Sheets, чтобы кириллица декодировалась как UTF-8. */
    const val UTF8_BOM = "\uFEFF"
    private const val HEADER = "Дата,Игра,Участник,Счёт"
    private const val CRLF = "\r\n"

    fun encode(records: List<HistoryRecordUi>): String = buildString {
        append(UTF8_BOM)
        append(HEADER)
        records.sortedByDescending { it.finishedAt }.forEach { record ->
            val date = csvField(formatHistoryDate(record.finishedAt))
            val game = csvField(record.gameName)
            if (record.players.isEmpty()) {
                append(CRLF)
                append(date).append(',')
                append(game).append(",,")
            } else {
                record.players.forEach { player ->
                    append(CRLF)
                    append(date).append(',')
                    append(game).append(',')
                    append(csvField(player.name)).append(',')
                    append(player.score)
                }
            }
        }
        append(CRLF)
    }

    private fun csvField(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
}
