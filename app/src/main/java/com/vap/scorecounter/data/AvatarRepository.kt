package com.vap.scorecounter.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.vap.scorecounter.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** Рисунок из локальной коллекции аватарок. */
data class SavedAvatar(
    val uri: String,
    val builtInResId: Int? = null,
    val label: String = "Рисунок"
) {
    val isBuiltIn: Boolean get() = builtInResId != null
}

/**
 * Встроенные рисунки — существующие drawable/avatar_*. Их URI хранится
 * в customAvatarUri, поэтому выбор переживает перезапуск без копирования.
 */
val BuiltInAvatars: List<SavedAvatar> = listOf(
    SavedAvatar("builtin://avatar_1", R.drawable.avatar_1, "Человек"),
    SavedAvatar("builtin://avatar_2", R.drawable.avatar_2, "Звезда"),
    SavedAvatar("builtin://avatar_3", R.drawable.avatar_3, "Сердце"),
    SavedAvatar("builtin://avatar_4", R.drawable.avatar_4, "Улыбка"),
    SavedAvatar("builtin://avatar_5", R.drawable.avatar_5, "Круг"),
    SavedAvatar("builtin://avatar_6", R.drawable.avatar_6, "Ромб")
)

fun builtInAvatar(uri: String?): SavedAvatar? =
    BuiltInAvatars.firstOrNull { it.uri == uri }

sealed interface AvatarImportResult {
    data class Success(val uri: String) : AvatarImportResult
    data class Failure(val message: String) : AvatarImportResult
}

/**
 * Локальная коллекция: встроенные рисунки + изображения, скопированные
 * в filesDir/avatars/. Для импорта используется только SAF OpenDocument;
 * поток сразу копируется внутрь приложения, поэтому разрешения не нужны.
 */
class AvatarRepository(context: Context) {
    private val appContext = context.applicationContext
    private val avatarDir = avatarDirectory(appContext)

    suspend fun savedAvatars(): List<SavedAvatar> = withContext(Dispatchers.IO) {
        val userAvatars = avatarDir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { SavedAvatar(uri = fileUri(it), label = "Мой рисунок") }
            .orEmpty()
        BuiltInAvatars + userAvatars
    }

    suspend fun import(uri: Uri): AvatarImportResult = withContext(Dispatchers.IO) {
        if (!avatarDir.exists() && !avatarDir.mkdirs()) {
            return@withContext AvatarImportResult.Failure("Не удалось открыть хранилище рисунков")
        }
        val temp = File(avatarDir, ".import-${UUID.randomUUID()}.tmp")
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: return@withContext AvatarImportResult.Failure("Не удалось открыть рисунок")
            input.use { source ->
                temp.outputStream().use { target ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_IMPORT_BYTES) throw IOException("too large")
                        target.write(buffer, 0, read)
                    }
                }
            }

            // Проверяем, что это действительно декодируемое изображение,
            // прежде чем добавлять файл в коллекцию.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext AvatarImportResult.Failure("Файл не является изображением")
            }

            val file = File(avatarDir, "avatar-${UUID.randomUUID()}.img")
            if (!temp.renameTo(file)) {
                return@withContext AvatarImportResult.Failure("Не удалось сохранить рисунок")
            }
            AvatarImportResult.Success(fileUri(file))
        } catch (_: Exception) {
            AvatarImportResult.Failure("Не удалось импортировать рисунок")
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    companion object {
        private const val MAX_IMPORT_BYTES = 20L * 1024 * 1024

        fun avatarDirectory(context: Context): File =
            File(context.applicationContext.filesDir, "avatars")

        /** Возвращает файл только внутри filesDir/avatars, не доверяя URI из БД. */
        fun userFile(context: Context, uri: String): File? {
            val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return null
            if (parsed.scheme != "file") return null
            val path = parsed.path ?: return null
            val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return null
            val directory = runCatching { avatarDirectory(context).canonicalFile }.getOrNull()
                ?: return null
            if (file.parentFile != directory || !file.isFile) return null
            return file
        }

        private fun fileUri(file: File): String = Uri.fromFile(file).toString()
    }
}
