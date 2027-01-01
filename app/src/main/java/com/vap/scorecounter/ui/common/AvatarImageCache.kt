package com.vap.scorecounter.ui.common

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.vap.scorecounter.data.AvatarRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Небольшой кэш декодированных аватарок. Файлы маленькие, но всё равно
 * декодируем с inSampleSize до ~256 px, чтобы не зависеть от размера импорта.
 */
internal object AvatarImageCache {
    private const val TARGET_PX = 256
    private val maxBytes = (Runtime.getRuntime().maxMemory() / 8)
        .coerceAtMost(16L * 1024 * 1024)
        .toInt()
    private val cache = object : LruCache<String, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.asAndroidBitmap().allocationByteCount
    }

    fun peek(uri: String): ImageBitmap? = cache.get(uri)

    suspend fun load(context: Context, uri: String): ImageBitmap? {
        cache.get(uri)?.let { return it }
        val file = AvatarRepository.userFile(context, uri) ?: return null
        return withContext(Dispatchers.IO) {
            cache.get(uri)?.let { return@withContext it }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext null
            }
            var sampleSize = 1
            while (
                bounds.outWidth / sampleSize > TARGET_PX ||
                bounds.outHeight / sampleSize > TARGET_PX
            ) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
                ?: return@withContext null
            val image = bitmap.asImageBitmap()
            cache.put(uri, image)
            image
        }
    }
}
