package com.vap.scorecounter.ui.history

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** Формирует CSV-файл в cache и передаёт его через системную share-панель. */
internal object HistoryCsvExporter {

    private const val MIME_TYPE = "text/csv"

    fun write(context: Context, records: List<HistoryRecordUi>): File {
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(directory, "scorecounter-history-${System.currentTimeMillis()}.csv")
        file.writeText(HistoryCsv.encode(records), Charsets.UTF_8)
        return file
    }

    fun share(context: Context, file: File, gameName: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "История игры «$gameName»")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("История игры", uri)
        }
        val chooser = Intent.createChooser(sendIntent, "Переслать CSV").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                "Нет приложения для пересылки CSV",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
