package com.vap.scorecounter.ui.history

import android.content.Context
import android.net.Uri
import com.vap.scorecounter.data.HistoryCsvImportException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Чтение CSV через SAF: без разрешений и без копирования файла в storage. */
internal object HistoryCsvFile {

    private const val MAX_BYTES = 32L * 1024 * 1024

    suspend fun read(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw HistoryCsvImportException("Не удалось открыть файл")
        stream.use { input ->
            String(input.readLimited(), Charsets.UTF_8)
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
                throw HistoryCsvImportException("Файл слишком большой для импорта")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }
}
