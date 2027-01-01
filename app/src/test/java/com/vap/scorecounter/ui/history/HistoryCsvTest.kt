package com.vap.scorecounter.ui.history

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class HistoryCsvTest {

    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `empty history contains only header`() {
        assertEquals("Дата,Игра,Участник,Счёт\r\n", HistoryCsv.encode(emptyList()))
    }

    @Test
    fun `one player produces one row`() {
        val timestamp = 1_700_000_000_000L
        val records = listOf(
            record(
                timestamp = timestamp,
                gameName = "Покер",
                players = listOf(player("Иван", 10))
            )
        )

        val expected = "Дата,Игра,Участник,Счёт\r\n" +
            "${formatHistoryDate(timestamp)},Покер,Иван,10\r\n"

        assertEquals(expected, HistoryCsv.encode(records))
    }

    @Test
    fun `comma quote and newline are escaped by RFC 4180`() {
        val timestamp = 1_700_000_000_000L
        val records = listOf(
            record(
                timestamp = timestamp,
                gameName = "Игра, \"А\"",
                players = listOf(player("Иван, \"старший\"\n2", 10))
            )
        )

        val expected = "Дата,Игра,Участник,Счёт\r\n" +
            "${formatHistoryDate(timestamp)}," +
            "\"Игра, \"\"А\"\"\"," +
            "\"Иван, \"\"старший\"\"\n2\",10\r\n"

        assertEquals(expected, HistoryCsv.encode(records))
    }

    @Test
    fun `record without players keeps empty participant fields`() {
        val timestamp = 1_700_000_000_000L
        val records = listOf(record(timestamp, "Покер", emptyList()))

        val expected = "Дата,Игра,Участник,Счёт\r\n" +
            "${formatHistoryDate(timestamp)},Покер,,\r\n"

        assertEquals(expected, HistoryCsv.encode(records))
    }

    @Test
    fun `records are ordered by finishedAt descending`() {
        val older = 1_700_000_000_000L
        val newer = older + 60_000L
        val records = listOf(
            record(older, "Покер", listOf(player("Старый", 1))),
            record(newer, "Покер", listOf(player("Новый", 2)))
        )

        val expected = "Дата,Игра,Участник,Счёт\r\n" +
            "${formatHistoryDate(newer)},Покер,Новый,2\r\n" +
            "${formatHistoryDate(older)},Покер,Старый,1\r\n"

        assertEquals(expected, HistoryCsv.encode(records))
    }

    private fun record(
        timestamp: Long,
        gameName: String,
        players: List<HistoryPlayerUi>
    ) = HistoryRecordUi(
        id = 1L,
        gameName = gameName,
        finishedAt = timestamp,
        players = players
    )

    private fun player(name: String, score: Int) = HistoryPlayerUi(
        name = name,
        colorHex = "#FFFFFF",
        avatarResId = 0,
        customAvatarUri = null,
        score = score
    )
}
