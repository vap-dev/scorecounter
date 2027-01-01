package com.vap.scorecounter.ui.games

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.vap.scorecounter.data.backup.GamesBackupException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Файловые операции резервной копии игр: cache, FileProvider, SAF. */
internal object GamesBackupFile {

    const val MIME_TYPE = "application/json"
    private const val MAX_BYTES = 32L * 1024 * 1024

    suspend fun write(context: Context, json: String): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(directory, "scorecounter-games-${System.currentTimeMillis()}.json")
        file.writeText(json, Charsets.UTF_8)
        file
    }

    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Резервная копия игр ScoreCounter")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("Резервная копия игр", uri)
        }
        val chooser = Intent.createChooser(sendIntent, "Экспорт игр").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                "Нет приложения для сохранения файла",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    suspend fun read(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Не удалось открыть файл")
        stream.use { input ->
            val bytes = input.readLimited()
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun InputStream.readLimited(): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_BYTES) {
                throw GamesBackupException("Файл слишком большой для импорта")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }
}
