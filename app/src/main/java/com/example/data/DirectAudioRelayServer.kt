package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * High-speed LAN HTTP audio relay & smart background cache index.
 * Enables Primary phone to stream local/cached Quran audio directly to Secondary Hotspot
 * speakers over Wi-Fi (TCP_NODELAY, 64KB buffers, HTTP Range 206 support) so playback
 * works instantaneously even when the audio file does not exist on the secondary device.
 */
object DirectAudioRelayServer {
    private const val TAG = "DirectAudioRelay"
    const val STREAM_PORT = 45823
    private const val BUFFER_SIZE = 65536
    private const val CACHE_PREFS = "quran_audio_cache_paths"

    private data class StreamEntry(
        val file: File? = null,
        val contentUri: Uri? = null,
        val contentType: String = "audio/mpeg",
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val entries = ConcurrentHashMap<String, StreamEntry>()
    private val inFlightDownloads = ConcurrentHashMap.newKeySet<String>()

    private var serverSocket: ServerSocket? = null
    @Volatile
    private var activePort: Int = STREAM_PORT
    private var prefetchJob: Job? = null

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    @Synchronized
    fun ensureStarted(context: Context): Int {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) {
            return activePort
        }
        val appCtx = context.applicationContext
        val socket = try {
            ServerSocket(STREAM_PORT).apply { reuseAddress = true }
        } catch (_: Throwable) {
            ServerSocket(0).apply { reuseAddress = true }
        }
        serverSocket = socket
        activePort = socket.localPort

        scope.launch {
            while (!socket.isClosed) {
                try {
                    val client = socket.accept()
                    client.tcpNoDelay = true
                    client.sendBufferSize = BUFFER_SIZE
                    scope.launch { handleClient(appCtx, client) }
                } catch (_: Throwable) {
                    break
                }
            }
        }
        return activePort
    }

    fun registerFileForStreaming(context: Context, file: File): String? {
        if (!file.exists() || file.length() <= 0L) return null
        val ip = getLocalIpv4Address() ?: return null
        val port = ensureStarted(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        pruneOldEntries()
        entries[token] = StreamEntry(file = file, contentType = guessContentType(file.name))
        return "http://$ip:$port/stream/$token"
    }

    fun registerUriForStreaming(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null && f.exists()) return registerFileForStreaming(context, f)
        }
        val ip = getLocalIpv4Address() ?: return null
        val port = ensureStarted(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        pruneOldEntries()
        entries[token] = StreamEntry(contentUri = uri, contentType = "audio/mpeg")
        return "http://$ip:$port/stream/$token"
    }

    private fun pruneOldEntries() {
        val cutoff = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.createdAtMs < cutoff) it.remove()
        }
    }

    private fun handleClient(context: Context, socket: Socket) {
        socket.use { sock ->
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val path = parts[1].substringBefore("?")
                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(":").trim()
                    }
                }
                val token = path.removePrefix("/stream/").trim('/')
                val entry = entries[token]
                val out = BufferedOutputStream(sock.getOutputStream(), BUFFER_SIZE)
                if (entry == null) {
                    writeSimpleResponse(out, "404 Not Found", "text/plain", "Not Found")
                    return
                }
                val file = entry.file
                if (file != null && file.exists()) {
                    streamFile(out, file, entry.contentType, method == "HEAD", rangeHeader)
                    return
                }
                val uri = entry.contentUri
                if (uri != null) {
                    streamContentUri(context, out, uri, entry.contentType, method == "HEAD")
                    return
                }
                writeSimpleResponse(out, "404 Not Found", "text/plain", "Missing Source")
            } catch (t: Throwable) {
                Log.d(TAG, "Stream client finished: ${t.message}")
            }
        }
    }

    private fun streamFile(
        out: BufferedOutputStream,
        file: File,
        contentType: String,
        headOnly: Boolean,
        rangeHeader: String?
    ) {
        val totalLen = file.length()
        val parsedRange = parseByteRange(rangeHeader, totalLen)
        val start = parsedRange?.first ?: 0L
        val end = parsedRange?.second ?: (totalLen - 1L).coerceAtLeast(0L)
        val contentLen = (end - start + 1L).coerceAtLeast(0L)
        val status = if (parsedRange != null) "206 Partial Content" else "200 OK"

        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLen\r\n")
            if (parsedRange != null) {
                append("Content-Range: bytes $start-$end/$totalLen\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (!headOnly && contentLen > 0L) {
            FileInputStream(file).use { fis ->
                if (start > 0L) fis.skip(start)
                val buf = ByteArray(BUFFER_SIZE)
                var remaining = contentLen
                while (remaining > 0L) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val read = fis.read(buf, 0, toRead)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    remaining -= read
                }
            }
        }
        out.flush()
    }

    private fun streamContentUri(
        context: Context,
        out: BufferedOutputStream,
        uri: Uri,
        contentType: String,
        headOnly: Boolean
    ) {
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (!headOnly) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bis = BufferedInputStream(input, BUFFER_SIZE)
                val buf = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = bis.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
            }
        }
        out.flush()
    }

    internal fun parseByteRange(rangeHeader: String?, totalLength: Long): Pair<Long, Long>? {
        if (rangeHeader.isNullOrBlank() || totalLength <= 0L) return null
        val match = Regex("""bytes=(\d*)-(\d*)""", RegexOption.IGNORE_CASE).find(rangeHeader) ?: return null
        val startStr = match.groupValues[1]
        val endStr = match.groupValues[2]
        if (startStr.isEmpty() && endStr.isEmpty()) return null
        if (startStr.isEmpty()) {
            val suffix = endStr.toLongOrNull() ?: return null
            if (suffix <= 0L) return null
            val start = maxOf(0L, totalLength - suffix)
            return start to (totalLength - 1L)
        }
        val start = startStr.toLongOrNull() ?: return null
        val end = if (endStr.isNotEmpty()) endStr.toLongOrNull() ?: return null else totalLength - 1L
        if (start < 0L || start >= totalLength || end < start) return null
        return start to minOf(end, totalLength - 1L)
    }

    private val defaultFallbackServers = listOf(
        "https://server8.mp3quran.net/afs/",
        "https://server11.mp3quran.net/a_jabr/",
        "https://server12.mp3quran.net/maher/",
        "https://server7.mp3quran.net/s_gmd/"
    )

    internal fun buildFallbackSurahUrls(
        reciterId: String?,
        surahNumber: Int,
        directUrl: String? = null
    ): List<String> {
        val result = LinkedHashSet<String>()
        if (!directUrl.isNullOrBlank() && (directUrl.startsWith("http://") || directUrl.startsWith("https://"))) {
            result.add(directUrl)
        }
        val formatted = String.format(java.util.Locale.US, "%03d", surahNumber)
        val raw = reciterId?.trim().orEmpty()
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            val base = if (raw.endsWith("/")) raw else "$raw/"
            result.add("$base$formatted.mp3")
            // If reciter URL points to a sub-riwayah folder (e.g. Almusshaf-Al-Mojawwad/), try parent folder too
            val trimmed = base.trimEnd('/')
            val parentIdx = trimmed.lastIndexOf('/')
            if (parentIdx > "https://server1.mp3quran.net".length - 8) {
                val parent = trimmed.substring(0, parentIdx + 1)
                if (parent.count { it == '/' } >= 4) {
                    result.add("$parent$formatted.mp3")
                }
            }
        }
        for (srv in defaultFallbackServers) {
            result.add("$srv$formatted.mp3")
        }
        return result.toList()
    }

    private fun writeSimpleResponse(out: BufferedOutputStream, status: String, type: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun guessContentType(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".m4a") || lower.endsWith(".mp4") -> "audio/mp4"
            lower.endsWith(".ogg") -> "audio/ogg"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".aac") -> "audio/aac"
            else -> "audio/mpeg"
        }
    }

    fun getCachedFile(context: Context, cacheKey: String): File? {
        val prefs = context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
        val storedPath = prefs.getString(cacheKey, null)
        if (!storedPath.isNullOrBlank()) {
            val f = File(storedPath)
            if (f.exists() && f.length() > 1024L) return f
        }
        val fallback = File(getCacheDir(context), "$cacheKey.mp3")
        return if (fallback.exists() && fallback.length() > 1024L) fallback else null
    }

    fun isSurahCached(context: Context, reciterId: String?, surahNumber: String): Boolean {
        val validSurah = surahNumber.toIntOrNull() ?: return surahNumber.startsWith("file://")
        if (validSurah !in 1..114) return false
        val cacheKey = "quran_${reciterId.hashCode()}_$validSurah"
        val legacyFile = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "$cacheKey.mp3")
        if (legacyFile.exists() && legacyFile.length() > 1024L) return true
        return getCachedFile(context, cacheKey) != null
    }

    /**
     * Pre-warms and caches saved Surah card audio in the background sequentially
     * so Multi-Room playback can rely on local files + fast LAN streaming even on slow internet.
     */
    fun prefetchCardsAudio(context: Context, cards: List<QuranCard>) {
        if (cards.isEmpty()) return
        val appCtx = context.applicationContext
        ensureStarted(appCtx)
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            delay(1500L)
            val candidates = cards.filter {
                it.youtubeUrl.isNullOrBlank() &&
                    !it.clipboardText.startsWith("content://") &&
                    !it.clipboardText.startsWith("file://")
            }
            for (card in candidates) {
                val surahNum = card.clipboardText.toIntOrNull() ?: continue
                if (surahNum !in 1..114) continue
                val cacheKey = "quran_${card.reciterIdentifier.hashCode()}_$surahNum"
                val legacyFile = File(appCtx.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "$cacheKey.mp3")
                if ((legacyFile.exists() && legacyFile.length() > 1024L) || getCachedFile(appCtx, cacheKey) != null) {
                    continue
                }
                val urls = buildFallbackSurahUrls(card.reciterIdentifier, surahNum)
                for (url in urls.take(2)) {
                    if (downloadSyncForPrefetch(appCtx, url, cacheKey)) break
                }
                delay(400L)
            }
        }
    }

    private fun downloadSyncForPrefetch(context: Context, url: String, cacheKey: String): Boolean {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return false
        if (getCachedFile(context, cacheKey) != null) return true
        if (!inFlightDownloads.add(cacheKey)) return true
        val dir = getCacheDir(context)
        val tmpFile = File(dir, "$cacheKey.tmp")
        val finalFile = File(dir, "$cacheKey.mp3")
        return try {
            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body ?: return false
                FileOutputStream(tmpFile).use { fos ->
                    val bos = BufferedOutputStream(fos, BUFFER_SIZE)
                    body.byteStream().use { input ->
                        val buf = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            bos.write(buf, 0, read)
                        }
                    }
                    bos.flush()
                }
                if (tmpFile.exists() && tmpFile.length() > 2048L) {
                    if (finalFile.exists()) finalFile.delete()
                    if (tmpFile.renameTo(finalFile)) {
                        context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
                            .edit()
                            .putString(cacheKey, finalFile.absolutePath)
                            .apply()
                        return true
                    }
                }
                tmpFile.delete()
                false
            }
        } catch (_: Throwable) {
            tmpFile.delete()
            false
        } finally {
            inFlightDownloads.remove(cacheKey)
        }
    }

    fun cacheUrlInBackground(context: Context, url: String, cacheKey: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        // Avoid duplicating LAN relay files if already cached
        if (getCachedFile(context, cacheKey) != null) return
        if (!inFlightDownloads.add(cacheKey)) return

        val appCtx = context.applicationContext
        scope.launch {
            val dir = getCacheDir(appCtx)
            val tmpFile = File(dir, "$cacheKey.tmp")
            val finalFile = File(dir, "$cacheKey.mp3")
            try {
                val request = Request.Builder().url(url).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val body = response.body ?: return@use
                    FileOutputStream(tmpFile).use { fos ->
                        val bos = BufferedOutputStream(fos, BUFFER_SIZE)
                        body.byteStream().use { input ->
                            val buf = ByteArray(BUFFER_SIZE)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                bos.write(buf, 0, read)
                            }
                        }
                        bos.flush()
                    }
                    if (tmpFile.exists() && tmpFile.length() > 2048L) {
                        if (finalFile.exists()) finalFile.delete()
                        if (tmpFile.renameTo(finalFile)) {
                            appCtx.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
                                .edit()
                                .putString(cacheKey, finalFile.absolutePath)
                                .apply()
                        }
                    } else {
                        tmpFile.delete()
                    }
                }
            } catch (t: Throwable) {
                tmpFile.delete()
                Log.d(TAG, "Background cache skipped for $cacheKey: ${t.message}")
            } finally {
                inFlightDownloads.remove(cacheKey)
            }
        }
    }

    private fun getCacheDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        val dir = File(base, "quran_fast_cache")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getLocalIpv4Address(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList()?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { addr ->
                    addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress
                }?.hostAddress
        } catch (_: Throwable) {
            null
        }
    }

    fun shutdown() {
        try { serverSocket?.close() } catch (_: Throwable) {}
        serverSocket = null
        entries.clear()
    }
}
