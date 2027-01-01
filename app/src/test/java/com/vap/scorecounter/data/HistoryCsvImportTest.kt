package com.vap.scorecounter.data

import com.vap.scorecounter.ui.history.HistoryCsv
import com.vap.scorecounter.ui.history.HistoryPlayerUi
import com.vap.scorecounter.ui.history.HistoryRecordUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

class HistoryCsvImportTest {

    private lateinit var originalLocale: Locale
    private lateinit var originalTimeZone: TimeZone

    private val header = "Дата,Игра,Участник,Счёт"

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        originalTimeZone = TimeZone.getDefault()
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun `exported csv with bom and crlf is parsed and player is matched by name`() {
        val gameName = "Покер"
        val csv = "\uFEFF$header\r\n17.11.2023 06:13,Покер,Иван,10\r\n"

        val parsed = HistoryCsvImporter.parse(
            text = csv,
            gameName = gameName,
            players = listOf(player(10, "Иван"))
        )

        assertEquals(0, parsed.skippedRows)
        assertEquals(
            listOf(
                HistoryImportRecord(
                    gameName = gameName,
                    finishedAt = timestamp("17.11.2023 06:13"),
                    players = listOf(HistoryPlayer(playerId = 10, score = 10))
                )
            ),
            parsed.records
        )
    }

    @Test
    fun `csv produced by exporter is imported back`() {
        val finishedAt = timestamp("17.11.2023 06:13")
        val exported = HistoryCsv.encode(
            listOf(
                HistoryRecordUi(
                    id = 1,
                    gameName = "Покер",
                    finishedAt = finishedAt,
                    players = listOf(
                        HistoryPlayerUi(
                            name = "Иван",
                            colorHex = "#112233",
                            avatarResId = 1,
                            customAvatarUri = null,
                            score = 10
                        ),
                        HistoryPlayerUi(
                            name = "Мария",
                            colorHex = "#445566",
                            avatarResId = 2,
                            customAvatarUri = null,
                            score = 20
                        )
                    )
                )
            )
        )

        val parsed = HistoryCsvImporter.parse(
            text = exported,
            gameName = "Покер",
            players = listOf(player(10, "Иван"), player(20, "Мария"))
        )

        assertEquals(0, parsed.skippedRows)
        assertEquals(
            listOf(
                HistoryPlayer(playerId = 10, score = 10),
                HistoryPlayer(playerId = 20, score = 20)
            ),
            parsed.records.single().players
        )
        assertEquals(finishedAt, parsed.records.single().finishedAt)
    }

    @Test
    fun `comma quote and multiline field are parsed by rfc 4180`() {
        val gameName = "Игра, \"А\""
        val playerName = "Иван, \"старший\"\n2"
        val csv = "\uFEFF$header\r\n" +
            "17.11.2023 06:13," +
            "\"Игра, \"\"А\"\"\"," +
            "\"Иван, \"\"старший\"\"\n2\",10\r\n"

        val parsed = HistoryCsvImporter.parse(
            text = csv,
            gameName = gameName,
            players = emptyList()
        )

        assertEquals(
            listOf(
                HistoryImportRecord(
                    gameName = gameName,
                    finishedAt = timestamp("17.11.2023 06:13"),
                    players = listOf(HistoryPlayer(name = playerName, score = 10))
                )
            ),
            parsed.records
        )
    }

    @Test
    fun `cyrillic names and negative scores are preserved`() {
        val csv = "$header\n" +
            "17.11.2023 06:13,Покер,Мария 🎲,-15\n"

        val parsed = HistoryCsvImporter.parse(csv, "Покер", emptyList())

        assertEquals(
            listOf(HistoryPlayer(name = "Мария 🎲", score = -15)),
            parsed.records.single().players
        )
    }

    @Test
    fun `lf and cr line endings are accepted`() {
        val lf = "$header\n17.11.2023 06:13,Покер,Иван,10\n"
        val cr = "$header\r17.11.2023 06:13,Покер,Иван,10\r"

        assertEquals(1, HistoryCsvImporter.parse(lf, "Покер", emptyList()).records.size)
        assertEquals(1, HistoryCsvImporter.parse(cr, "Покер", emptyList()).records.size)
    }

    @Test
    fun `empty or blank file is rejected`() {
        assertThrows(HistoryCsvImportException::class.java) {
            HistoryCsvImporter.parse("", "Покер", emptyList())
        }
        assertThrows(HistoryCsvImportException::class.java) {
            HistoryCsvImporter.parse("\uFEFF\r\n\r\n", "Покер", emptyList())
        }
    }

    @Test
    fun `file with header only has no records`() {
        val exception = assertThrows(HistoryCsvImportException::class.java) {
            HistoryCsvImporter.parse("$header\r\n", "Покер", emptyList())
        }

        assertEquals("В файле нет записей", exception.message)
    }

    @Test
    fun `wrong header is rejected`() {
        val exception = assertThrows(HistoryCsvImportException::class.java) {
            HistoryCsvImporter.parse(
                "Дата,Игра,Участник,Очки\r\n17.11.2023 06:13,Покер,Иван,10\r\n",
                "Покер",
                emptyList()
            )
        }

        assertEquals(
            "Неверный заголовок CSV. Ожидается: Дата,Игра,Участник,Счёт",
            exception.message
        )
    }

    @Test
    fun `unclosed quoted field is rejected`() {
        val exception = assertThrows(HistoryCsvImportException::class.java) {
            HistoryCsvImporter.parse(
                "$header\r\n17.11.2023 06:13,Покер,\"Иван,10\r\n",
                "Покер",
                emptyList()
            )
        }

        assertEquals(
            "Файл повреждён или имеет неверный формат CSV",
            exception.message
        )
    }

    @Test
    fun `invalid rows are skipped with a counter`() {
        val csv = "$header\r\n" +
            "17.11.2023 06:13,Покер,Иван,10\r\n" +
            "31.02.2023 06:13,Покер,Мария,20\r\n" +
            "17.11.2023 06:13,Бассейн,Мария,20\r\n" +
            "17.11.2023 06:13,Покер,,20\r\n" +
            "17.11.2023 06:13,Покер,Пётр,abc\r\n" +
            "17.11.2023 06:13,Покер,Пётр\r\n"

        val parsed = HistoryCsvImporter.parse(csv, "Покер", emptyList())

        assertEquals(5, parsed.skippedRows)
        assertEquals(
            listOf(HistoryPlayer(name = "Иван", score = 10)),
            parsed.records.single().players
        )
    }

    @Test
    fun `rows are grouped by contiguous date and game and invalid rows are skipped`() {
        val csv = "$header\r\n" +
            "17.11.2023 06:13,Покер,Иван,10\r\n" +
            "17.11.2023 06:13,Покер,Мария,20\r\n" +
            "17.11.2023 06:13,Покер,Пётр,abc\r\n" +
            "17.11.2023 06:13,Покер,Пётр,30\r\n" +
            "17.11.2023 06:14,Покер,Иван,40\r\n" +
            "17.11.2023 06:13,Покер,Иван,50\r\n"

        val parsed = HistoryCsvImporter.parse(csv, "Покер", emptyList())

        assertEquals(1, parsed.skippedRows)
        assertEquals(3, parsed.records.size)
        assertEquals(
            listOf("Иван", "Мария", "Пётр"),
            parsed.records[0].players.map { it.name }
        )
        assertEquals(listOf(10, 20, 30), parsed.records[0].players.map { it.score })
        assertEquals(listOf(40), parsed.records[1].players.map { it.score })
        assertEquals(listOf(50), parsed.records[2].players.map { it.score })
    }

    @Test
    fun `empty participant and empty score produce a record without players`() {
        val csv = "$header\r\n" +
            "17.11.2023 06:13,Покер,,\r\n"

        val parsed = HistoryCsvImporter.parse(csv, "Покер", emptyList())

        assertEquals(0, parsed.skippedRows)
        assertEquals(
            listOf(
                HistoryImportRecord(
                    gameName = "Покер",
                    finishedAt = timestamp("17.11.2023 06:13"),
                    players = emptyList()
                )
            ),
            parsed.records
        )
    }

    @Test
    fun `players are matched by unique name and missing or ambiguous players stay in snapshot`() {
        val players = listOf(
            player(10, "Иван"),
            player(20, "Мария", isDeleted = true),
            player(30, "Дубль"),
            player(31, "Дубль")
        )
        val csv = "$header\r\n" +
            "17.11.2023 06:13,Покер,Иван,10\r\n" +
            "17.11.2023 06:13,Покер,Мария,20\r\n" +
            "17.11.2023 06:13,Покер,Новый,30\r\n" +
            "17.11.2023 06:13,Покер,Дубль,5\r\n" +
            "17.11.2023 06:13,Покер,Дубль,6\r\n"

        val parsed = HistoryCsvImporter.parse(csv, "Покер", players)

        assertEquals(0, parsed.skippedRows)
        assertEquals(
            listOf(
                HistoryPlayer(playerId = 10, score = 10),
                HistoryPlayer(playerId = 20, score = 20),
                HistoryPlayer(name = "Новый", score = 30),
                HistoryPlayer(name = "Дубль", score = 5),
                HistoryPlayer(name = "Дубль", score = 6)
            ),
            parsed.records.single().players
        )
        assertTrue(players.none { it.name == "Новый" })
    }

    @Test
    fun `repeated resolved player in one record is skipped as a conflict`() {
        val csv = "$header\r\n" +
            "17.11.2023 06:13,Покер,Иван,10\r\n" +
            "17.11.2023 06:13,Покер,Иван,20\r\n"

        val parsed = HistoryCsvImporter.parse(
            text = csv,
            gameName = "Покер",
            players = listOf(player(10, "Иван"))
        )

        assertEquals(1, parsed.skippedRows)
        assertEquals(
            listOf(HistoryPlayer(playerId = 10, score = 10)),
            parsed.records.single().players
        )
    }

    private fun timestamp(value: String): Long =
        LocalDateTime.parse(
            value,
            DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm", Locale.ROOT)
        )
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun player(
        id: Long,
        name: String,
        isDeleted: Boolean = false
    ) = GamePlayerEntity(
        id = id,
        gameId = 1,
        name = name,
        colorHex = "#112233",
        avatarResId = 1,
        customAvatarUri = null,
        score = 0,
        initialScore = 0,
        isActive = true,
        isDeleted = isDeleted
    )
}
