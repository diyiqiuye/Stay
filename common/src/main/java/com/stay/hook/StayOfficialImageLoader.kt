package com.stay.hook

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

internal object StayOfficialImageLoader {

    private const val MAX_WIDTH = 1080

    private val cache = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val executor = Executors.newFixedThreadPool(4)

    fun cached(url: String): Bitmap? {
        if (url.isBlank()) return null
        val bitmap = cache.get(url) ?: return null
        return bitmap.takeIf { !it.isRecycled }
    }

    fun load(url: String): Bitmap? {
        cached(url)?.let { return it }
        if (url.isBlank()) return null
        val bitmap = runCatching { executor.submit<Bitmap?> { download(url) }.get() }.getOrNull() ?: return null
        cache.put(url, bitmap)
        return bitmap
    }

    private fun download(url: String): Bitmap? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        return try {
            connection.connect()
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { stream ->
                val raw = BitmapFactory.decodeStream(stream) ?: return null
                if (raw.width <= MAX_WIDTH) raw else {
                    val height = (raw.height.toLong() * MAX_WIDTH / raw.width).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(raw, MAX_WIDTH, height, true)
                    if (scaled !== raw) raw.recycle()
                    scaled
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}
