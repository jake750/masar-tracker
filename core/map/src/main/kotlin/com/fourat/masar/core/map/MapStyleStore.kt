package com.fourat.masar.core.map

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The map's style description, kept on the phone after the first download. Letting the map load it
 * by itself meant that without internet, or with very little of it, nothing at all was drawn, not
 * even the route. Now the map starts from the stored copy, or from a plain background, and the
 * streets come when they can.
 */
internal class MapStyleStore(private val dir: File, private val download: (String) -> String = ::httpGet) {
    /** The copy on the phone, or null before the first download. */
    suspend fun stored(url: String): String? = withContext(Dispatchers.IO) {
        runCatching { file(url).readText() }.getOrNull()?.takeIf(::looksLikeStyle)
    }

    /** Downloads the style and keeps it; tries again, less and less often, until it succeeds. */
    suspend fun fetch(url: String): String {
        var wait = FIRST_RETRY_MS
        while (true) {
            tryFetch(url)?.let { return it }
            delay(wait)
            wait = (wait * 2).coerceAtMost(LAST_RETRY_MS)
        }
    }

    fun isOld(url: String, nowMs: Long = System.currentTimeMillis()): Boolean = nowMs - file(url).lastModified() !in 0..KEEP_MS

    suspend fun tryFetch(url: String): String? = withContext(Dispatchers.IO) {
        // A sign-in page of a public Wi-Fi also answers with 200: only a real style is kept.
        val text = try { download(url).takeIf(::looksLikeStyle) } catch (_: IOException) { null }
        if (text != null) {
            runCatching {
                dir.mkdirs()
                val part = File(dir, file(url).name + ".part")
                part.writeText(text)
                if (!part.renameTo(file(url))) part.delete()
            }
        }
        text
    }

    private fun file(url: String) = File(dir, url.substringAfterLast('/') + ".json")

    private fun looksLikeStyle(text: String) = text.trimStart().startsWith("{") && "\"layers\"" in text

    private companion object {
        const val FIRST_RETRY_MS = 5_000L
        const val LAST_RETRY_MS = 60_000L
        const val KEEP_MS = 7 * 24 * 60 * 60 * 1000L
    }
}

private fun httpGet(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 15_000
    c.readTimeout = 30_000
    try {
        if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}
