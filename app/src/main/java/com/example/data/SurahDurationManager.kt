package com.example.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Measures exact audio durations (in milliseconds) for Surah selections, Juz Amma,
 * downloaded offline files, and custom local audio URIs without downloading full MP3 files,
 * and formats durations in Arabic with exact hours, minutes, and seconds.
 */
object SurahDurationManager {
    private const val PREFS_NAME = "quran_duration_cache"
    private const val DEFAULT_SERVER = "https://server11.mp3quran.net/a_jabr/"

    private val memoryCache = ConcurrentHashMap<String, Long>()
    private val inFlightMutexes = ConcurrentHashMap<String, Mutex>()

    private fun buildCacheKey(reciterId: String?, source: String): String {
        val normalizedReciter = reciterId?.trim().orEmpty().ifEmpty { DEFAULT_SERVER }
        return "$normalizedReciter|${source.trim()}"
    }

    private fun getCachedDuration(context: Context, key: String): Long? {
        memoryCache[key]?.let { if (it > 0L) return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getLong(key, -1L)
        if (stored > 0L) {
            memoryCache[key] = stored
            return stored
        }
        return null
    }

    private fun saveCachedDuration(context: Context, key: String, durationMs: Long) {
        if (durationMs <= 0L) return
        memoryCache[key] = durationMs
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(key, durationMs)
            .apply()
    }

    /**
     * Resolves exact duration in milliseconds for the given [reciterId] and [surahOrUri].
     * Returns 0L if duration cannot be determined (e.g., live stream, YouTube, or offline without file).
     */
    suspend fun getDurationMs(
        context: Context,
        reciterId: String?,
        surahOrUri: String,
        youtubeUrl: String? = null
    ): Long = withContext(Dispatchers.IO) {
        if (!youtubeUrl.isNullOrBlank() || surahOrUri.isBlank()) return@withContext 0L

        val appContext = context.applicationContext
        val key = buildCacheKey(reciterId, surahOrUri)
        getCachedDuration(appContext, key)?.let { return@withContext it }

        val mutex = inFlightMutexes.getOrPut(key) { Mutex() }
        mutex.withLock {
            // Re-check cache after acquiring per-key lock
            getCachedDuration(appContext, key)?.let { return@withLock it }

            val measured = measureInternal(appContext, reciterId, surahOrUri)
            if (measured > 0L) {
                saveCachedDuration(appContext, key, measured)
            }
            measured
        }
    }

    private suspend fun measureInternal(
        context: Context,
        reciterId: String?,
        surahOrUri: String
    ): Long {
        val isCustomUri = surahOrUri.startsWith("content://") || surahOrUri.startsWith("file://")
        if (isCustomUri) {
            return probeUriDuration(context, surahOrUri)
        }

        val surahNumber = surahOrUri.trim().toIntOrNull() ?: return 0L
        return when {
            surahNumber == -1 -> {
                val local = findLocalFile(context, "athkar_sabah.mp3")
                if (local != null) probeFileDuration(local.absolutePath) else 0L
            }
            surahNumber == -2 -> {
                val local = findLocalFile(context, "athkar_masa.mp3")
                if (local != null) probeFileDuration(local.absolutePath) else 0L
            }
            surahNumber == -3 -> measureJuzAmmaDuration(context, reciterId)
            surahNumber in 1..114 -> measureSingleSurah(context, reciterId, surahNumber)
            else -> 0L
        }
    }

    private suspend fun measureJuzAmmaDuration(context: Context, reciterId: String?): Long = coroutineScope {
        val semaphore = Semaphore(6)
        val durations = (78..114).map { surah ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val subKey = buildCacheKey(reciterId, surah.toString())
                    getCachedDuration(context, subKey) ?: measureSingleSurah(context, reciterId, surah).also { ms ->
                        if (ms > 0L) saveCachedDuration(context, subKey, ms)
                    }
                }
            }
        }.awaitAll()

        val validCount = durations.count { it > 0L }
        if (validCount == 0) 0L else durations.filter { it > 0L }.sum()
    }

    private fun measureSingleSurah(context: Context, reciterId: String?, surahNumber: Int): Long {
        val local = findLocalFile(context, "quran_${reciterId.hashCode()}_${surahNumber}.mp3")
        if (local != null) {
            val localMs = probeFileDuration(local.absolutePath)
            if (localMs > 0L) return localMs
        }

        val url = buildRemoteSurahUrl(reciterId, surahNumber)
        return probeRemoteUrlDuration(url)
    }

    private fun buildRemoteSurahUrl(reciterId: String?, surahNumber: Int): String {
        var server = if (reciterId.isNullOrBlank()) DEFAULT_SERVER else reciterId
        if (!server.startsWith("http")) server = DEFAULT_SERVER
        val baseServer = if (server.endsWith("/")) server else "$server/"
        val formattedSurah = String.format(Locale.US, "%03d", surahNumber)
        return "$baseServer$formattedSurah.mp3"
    }

    private fun findLocalFile(context: Context, fileName: String): File? {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: return null
        val file = File(dir, fileName)
        return if (file.exists() && file.length() > 0) file else null
    }

    private fun probeFileDuration(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun probeUriDuration(context: Context, uriString: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uriString))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun probeRemoteUrlDuration(url: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(url, HashMap())
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Formats duration in Arabic showing exact hours, minutes, and seconds:
     * - e.g. "2 ساعة و 15 دقيقة و 30 ثانية"
     * - e.g. "1 ساعة و 42 دقيقة"
     * - e.g. "25 دقيقة و 10 ثانية"
     * - e.g. "45 ثانية"
     */
    fun formatDurationExact(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(1L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        val parts = mutableListOf<String>()
        if (hours > 0L) {
            parts.add("$hours ساعة")
        }
        if (minutes > 0L || hours > 0L) {
            if (minutes > 0L) parts.add("$minutes دقيقة")
        }
        if (seconds > 0L || parts.isEmpty()) {
            parts.add("$seconds ثانية")
        }
        return parts.joinToString(" و ")
    }

    /**
     * Compact duration string suitable for list card badges, e.g. "1 س 42 د" or "25 د".
     */
    fun formatDurationCompact(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(1L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours س $minutes د"
            hours > 0L -> "$hours س"
            minutes > 0L -> "$minutes د"
            else -> "$seconds ث"
        }
    }
}
