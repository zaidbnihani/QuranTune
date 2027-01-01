package com.example.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.ui.ScheduleUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Local Wi-Fi Web Remote Control server ("التحكم عن بعد عبر المتصفح").
 * Opens an HTTP server on the local network (default port 8080, fallback 45880)
 * serving a dark-emerald & gold RTL mirror of the app's playback card list
 * (without settings/ads/editing clutter). Any tap plays on the Primary phone and
 * automatically broadcasts synchronized playback to all connected Hotspot speakers.
 */
object RemoteControlWebServer {
    private const val TAG = "RemoteWebServer"
    const val PREFERRED_PORT = 8080
    const val FALLBACK_PORT = 45880

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _activePort = MutableStateFlow(PREFERRED_PORT)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _serverUrls = MutableStateFlow<List<String>>(emptyList())
    val serverUrls: StateFlow<List<String>> = _serverUrls.asStateFlow()

    private val _lastRemoteAction = MutableStateFlow<String?>(null)
    val lastRemoteAction: StateFlow<String?> = _lastRemoteAction.asStateFlow()

    @Synchronized
    fun start(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (_isRunning.value && serverSocket?.isClosed == false) {
            refreshUrls()
            return
        }
        val socket = openListeningSocket() ?: return
        serverSocket = socket
        _activePort.value = socket.localPort
        _isRunning.value = true
        refreshUrls()

        acceptJob?.cancel()
        acceptJob = scope.launch {
            while (isActive && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    client.tcpNoDelay = true
                    client.soTimeout = 10_000
                    launch { handleHttpClient(ctx, client) }
                } catch (_: Throwable) {
                    if (socket.isClosed) break
                }
            }
        }
        Log.d(TAG, "Web remote started on port ${socket.localPort}")
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try { serverSocket?.close() } catch (_: Throwable) {}
        serverSocket = null
        _isRunning.value = false
        _serverUrls.value = emptyList()
    }

    fun toggle(context: Context) {
        if (_isRunning.value) stop() else start(context)
    }

    fun refreshUrls() {
        val port = _activePort.value
        val ips = getAllLocalIpv4Addresses()
        _serverUrls.value = buildUrlsForIps(ips, port)
    }

    internal fun buildUrlsForIps(ips: List<String>, port: Int): List<String> {
        return ips.distinct().map { ip -> "http://$ip:$port" }
    }

    private fun openListeningSocket(): ServerSocket? {
        val ports = listOf(PREFERRED_PORT, FALLBACK_PORT, 0)
        for (p in ports) {
            try {
                return ServerSocket(p).apply { reuseAddress = true }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun handleHttpClient(context: Context, socket: Socket) {
        socket.use { sock ->
            try {
                val input = BufferedInputStream(sock.getInputStream())
                val requestText = readHttpRequestHeaders(input) ?: return
                val lines = requestText.split("\r\n")
                val requestLine = lines.firstOrNull()?.split(" ") ?: return
                if (requestLine.size < 2) return

                val method = requestLine[0].uppercase()
                val path = requestLine[1].substringBefore("?")
                var contentLength = 0
                for (line in lines.drop(1)) {
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = line.substringAfter(":").trim().toIntOrNull()?.coerceIn(0, 65536) ?: 0
                    }
                }
                val body = if (contentLength > 0) readFixedBody(input, contentLength) else ""

                val out = BufferedOutputStream(sock.getOutputStream(), 32768)
                when {
                    method == "OPTIONS" -> {
                        writeHttpResponse(out, "204 No Content", "text/plain; charset=utf-8", "")
                    }
                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        writeHttpResponse(out, "200 OK", "text/html; charset=utf-8", buildWebRemoteHtml())
                    }
                    method == "GET" && path == "/api/state" -> {
                        val json = buildCurrentStateJson(context)
                        writeHttpResponse(out, "200 OK", "application/json; charset=utf-8", json.toString())
                    }
                    method == "POST" && path == "/api/play" -> {
                        val res = handlePlayCardRequest(context, body)
                        writeHttpResponse(out, "200 OK", "application/json; charset=utf-8", res.toString())
                    }
                    method == "POST" && path == "/api/stop" -> {
                        Handler(Looper.getMainLooper()).post {
                            QuranAudioPlayer.stopAudio(true)
                        }
                        _lastRemoteAction.value = "إيقاف التلاوة عبر المتصفح"
                        writeHttpResponse(
                            out,
                            "200 OK",
                            "application/json; charset=utf-8",
                            JSONObject().put("ok", true).toString()
                        )
                    }
                    method == "POST" && path == "/api/volume" -> {
                        val json = runCatching { JSONObject(body) }.getOrNull()
                        val vol = json?.optDouble("volume", 0.75)?.toFloat()?.coerceIn(0f, 1f) ?: 0.75f
                        Handler(Looper.getMainLooper()).post {
                            MultiRoomAudioManager.setMasterVolume(context, vol)
                        }
                        _lastRemoteAction.value = "ضبط الصوت (${(vol * 100).toInt()}%)"
                        writeHttpResponse(
                            out,
                            "200 OK",
                            "application/json; charset=utf-8",
                            JSONObject().put("ok", true).put("volume", vol.toDouble()).toString()
                        )
                    }
                    else -> {
                        writeHttpResponse(out, "404 Not Found", "text/plain; charset=utf-8", "Not Found")
                    }
                }
            } catch (t: Throwable) {
                Log.d(TAG, "HTTP client session ended: ${t.message}")
            }
        }
    }

    private fun readHttpRequestHeaders(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var matchedEnd = 0
        while (baos.size() < 16384) {
            val b = input.read()
            if (b == -1) break
            baos.write(b)
            val bytes = baos.toByteArray()
            val len = bytes.size
            if (len >= 4 &&
                bytes[len - 4] == '\r'.code.toByte() &&
                bytes[len - 3] == '\n'.code.toByte() &&
                bytes[len - 2] == '\r'.code.toByte() &&
                bytes[len - 1] == '\n'.code.toByte()
            ) {
                matchedEnd = len
                break
            }
        }
        if (matchedEnd == 0 && baos.size() == 0) return null
        return String(baos.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun readFixedBody(input: BufferedInputStream, length: Int): String {
        val buf = ByteArray(length)
        var readTotal = 0
        while (readTotal < length) {
            val r = input.read(buf, readTotal, length - readTotal)
            if (r <= 0) break
            readTotal += r
        }
        return String(buf, 0, readTotal, StandardCharsets.UTF_8)
    }

    private fun writeHttpResponse(
        out: BufferedOutputStream,
        status: String,
        contentType: String,
        body: String
    ) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store, no-cache\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (bytes.isNotEmpty()) out.write(bytes)
        out.flush()
    }

    private fun handlePlayCardRequest(context: Context, body: String): JSONObject {
        val req = runCatching { JSONObject(body) }.getOrNull()
        val cardId = req?.optInt("cardId", -1) ?: -1
        if (cardId <= 0) {
            return JSONObject().put("ok", false).put("error", "Invalid cardId")
        }
        val cards = runBlocking {
            QuranDatabase.getDatabase(context).quranCardDao().getAllCards().first()
        }
        val card = cards.firstOrNull { it.id == cardId }
            ?: return JSONObject().put("ok", false).put("error", "Card not found")

        Handler(Looper.getMainLooper()).post {
            QuranAudioPlayer.playAudio(
                context = context,
                reciterId = card.reciterIdentifier,
                surahNumber = card.clipboardText,
                title = card.title,
                cardId = card.id.toString(),
                youtubeUrl = card.youtubeUrl
            )
        }
        _lastRemoteAction.value = "تشغيل ${card.title}"
        return JSONObject().put("ok", true).put("title", card.title)
    }

    private fun buildCurrentStateJson(context: Context): JSONObject {
        val cards = runBlocking {
            QuranDatabase.getDatabase(context).quranCardDao().getAllCards().first()
        }
        return buildStateJson(
            cards = cards,
            isPlaying = QuranAudioPlayer.isPlaying.value,
            isPaused = QuranAudioPlayer.isPaused.value,
            playingCardId = QuranAudioPlayer.currentPlayingCardId.value,
            playingTitle = QuranAudioPlayer.currentPlayingTitle.value,
            syncLabel = MultiRoomAudioManager.lastSyncLabel.value,
            hotspotCount = MultiRoomAudioManager.connectedReceivers.value.size,
            masterVolume = MultiRoomAudioManager.masterVolumeRatio.value
        )
    }

    internal fun buildStateJson(
        cards: List<QuranCard>,
        isPlaying: Boolean,
        isPaused: Boolean,
        playingCardId: String?,
        playingTitle: String?,
        syncLabel: String?,
        hotspotCount: Int,
        masterVolume: Float
    ): JSONObject {
        val cardsArray = JSONArray()
        for (card in cards) {
            val scheduleBadge = ScheduleUtils.formatCardBadge(
                card.scheduledHour,
                card.scheduledMinute,
                card.scheduledPeriod,
                card.scheduledDays
            )
            cardsArray.put(
                JSONObject().apply {
                    put("id", card.id)
                    put("title", card.title)
                    put("surah", card.clipboardText)
                    put("scheduleBadge", scheduleBadge ?: "")
                }
            )
        }
        return JSONObject().apply {
            put("isPlaying", isPlaying)
            put("isPaused", isPaused)
            put("playingCardId", playingCardId ?: "")
            put("playingTitle", playingTitle ?: "")
            put("syncLabel", syncLabel ?: "")
            put("hotspotCount", hotspotCount)
            put("masterVolume", masterVolume.toDouble())
            put("cards", cardsArray)
        }
    }

    private fun getAllLocalIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { result.add(it) }
                    }
                }
            }
        } catch (_: Throwable) {}
        return result
    }

    /**
     * Exact dark spiritual emerald + gold UI mirroring the Android home card view,
     * with NO settings, ads, or card-editing clutter.
     */
    internal fun buildWebRemoteHtml(): String = """
<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <title>مشغل القرآن الكريـم • التحكم عن بعد</title>
  <style>
    :root {
      --bg-top: #041A0F;
      --bg-mid: #0A2E1C;
      --bg-bot: #020E08;
      --gold: #D4AF37;
      --gold-soft: #FFDF7A;
      --red: #EF5350;
      --green: #81C784;
      --glass: rgba(255, 255, 255, 0.08);
      --glass-border: rgba(255, 255, 255, 0.18);
      --active-bg: rgba(27, 61, 42, 0.55);
    }
    * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
    html, body {
      margin: 0;
      padding: 0;
      min-height: 100%;
      background: linear-gradient(180deg, var(--bg-top) 0%, var(--bg-mid) 52%, var(--bg-bot) 100%) fixed;
      color: #FFFFFF;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Noto Sans Arabic", Tahoma, Arial, sans-serif;
    }
    .page {
      max-width: 540px;
      margin: 0 auto;
      padding: 20px 16px 40px;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .header-card {
      background: var(--glass);
      border: 1.2px solid rgba(255, 255, 255, 0.22);
      border-radius: 16px;
      padding: 12px 16px;
      display: flex;
      align-items: center;
      gap: 12px;
      backdrop-filter: blur(8px);
    }
    .header-badge {
      width: 38px;
      height: 38px;
      border-radius: 50%;
      background: rgba(255, 255, 255, 0.12);
      border: 1.4px solid var(--gold);
      display: flex;
      align-items: center;
      justify-content: center;
      color: var(--gold);
      flex-shrink: 0;
    }
    .header-info {
      flex: 1;
      min-width: 0;
    }
    .header-title {
      font-size: 18px;
      font-weight: 700;
      margin: 0;
      letter-spacing: 0.2px;
    }
    .header-sub {
      margin: 3px 0 0;
      font-size: 11.5px;
      color: rgba(255, 255, 255, 0.72);
    }
    .status-pill {
      background: rgba(7, 35, 21, 0.85);
      border: 1px solid rgba(212, 175, 55, 0.35);
      border-radius: 14px;
      padding: 10px 14px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      font-size: 12px;
    }
    .status-dot {
      width: 9px;
      height: 9px;
      border-radius: 50%;
      background: var(--green);
      box-shadow: 0 0 8px rgba(129, 199, 132, 0.8);
      display: inline-block;
      margin-left: 7px;
    }
    .status-dot.idle {
      background: rgba(255, 255, 255, 0.35);
      box-shadow: none;
    }
    .hotspot-tag {
      color: var(--gold-soft);
      font-weight: 600;
      white-space: nowrap;
    }
    .vol-card {
      background: rgba(7, 35, 21, 0.72);
      border: 1px solid rgba(255, 255, 255, 0.14);
      border-radius: 14px;
      padding: 10px 14px;
      display: flex;
      align-items: center;
      gap: 12px;
    }
    .vol-card label {
      font-size: 12.5px;
      font-weight: 700;
      color: var(--gold-soft);
      white-space: nowrap;
    }
    .vol-card input[type="range"] {
      flex: 1;
      accent-color: var(--gold);
      cursor: pointer;
    }
    .vol-val {
      font-size: 12px;
      font-weight: 700;
      min-width: 38px;
      text-align: left;
      color: #fff;
    }
    .stop-card {
      width: 100%;
      height: 80px;
      border-radius: 16px;
      background: var(--glass);
      border: 1.3px solid rgba(239, 83, 80, 0.55);
      display: flex;
      align-items: center;
      padding: 0 18px;
      gap: 12px;
      color: var(--red);
      font-size: 18px;
      font-weight: 700;
      cursor: pointer;
      transition: transform 0.08s ease, background 0.15s ease;
    }
    .stop-card:active {
      transform: scale(0.985);
      background: rgba(239, 83, 80, 0.14);
    }
    .cards-list {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .quran-card {
      width: 100%;
      min-height: 84px;
      border-radius: 16px;
      background: transparent;
      border: 1px solid var(--glass-border);
      padding: 14px 16px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      color: #FFFFFF;
      text-align: right;
      cursor: pointer;
      transition: transform 0.08s ease, background 0.15s ease, border-color 0.15s ease;
    }
    .quran-card:active {
      transform: scale(0.985);
      background: rgba(255, 255, 255, 0.06);
    }
    .quran-card.playing {
      background: var(--active-bg);
      border: 2px solid var(--gold);
    }
    .quran-card-main {
      display: flex;
      align-items: center;
      gap: 12px;
      flex: 1;
      min-width: 0;
    }
    .quran-card-title {
      font-size: 18px;
      font-weight: 700;
      color: #FFFFFF;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .quran-card.playing .quran-card-title {
      color: var(--gold);
    }
    .quran-card-sub {
      margin-top: 4px;
      font-size: 11.5px;
      color: rgba(255, 223, 122, 0.85);
    }
    .empty-box {
      text-align: center;
      padding: 40px 20px;
      color: rgba(255, 255, 255, 0.72);
      font-size: 15px;
    }
  </style>
</head>
<body>
  <div class="page">
    <div class="header-card">
      <div class="header-badge" aria-hidden="true">
        <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 3v10.55A4 4 0 1 0 14 17V7h4V3h-6z"/>
        </svg>
      </div>
      <div class="header-info">
        <h1 class="header-title">مشغل القرآن الكريـم</h1>
        <p class="header-sub">اضغط على أي بطاقة للتشغيل على الهاتف الأساسي ونقاط الاتصال المتصلة</p>
      </div>
    </div>

    <div class="status-pill">
      <div>
        <span id="statusDot" class="status-dot idle"></span>
        <span id="statusText">متوقف حالياً</span>
      </div>
      <div id="hotspotTag" class="hotspot-tag"></div>
    </div>

    <div class="vol-card">
      <label for="masterVol">مستوى الصوت الموحد</label>
      <input id="masterVol" type="range" min="0" max="100" value="75" />
      <span id="volPct" class="vol-val">75%</span>
    </div>

    <button id="stopBtn" class="stop-card" type="button" onclick="stopPlayback()">
      <svg width="24" height="24" viewBox="0 0 24 24" fill="currentColor">
        <path d="M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z"/>
      </svg>
      <span>إيقاف التلاوة</span>
    </button>

    <div id="cardsList" class="cards-list">
      <div class="empty-box">جاري تحميل البطاقات...</div>
    </div>
  </div>

  <script>
    let lastCardsKey = "";
    let lastPlayingId = "";
    let isDraggingVol = false;

    const volInput = document.getElementById("masterVol");
    const volPct = document.getElementById("volPct");
    volInput.addEventListener("input", () => {
      isDraggingVol = true;
      volPct.textContent = volInput.value + "%";
    });
    volInput.addEventListener("change", async () => {
      isDraggingVol = false;
      const v = Number(volInput.value) / 100;
      try {
        await fetch("/api/volume", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ volume: v })
        });
      } catch (e) {}
    });

    function esc(str) {
      return String(str || "")
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;");
    }

    async function playCard(cardId) {
      try {
        await fetch("/api/play", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ cardId })
        });
        setTimeout(refreshState, 200);
      } catch (e) {}
    }

    async function stopPlayback() {
      try {
        await fetch("/api/stop", { method: "POST" });
        setTimeout(refreshState, 150);
      } catch (e) {}
    }

    function renderCards(cards, playingCardId) {
      const list = document.getElementById("cardsList");
      if (!cards || cards.length === 0) {
        list.innerHTML = '<div class="empty-box">لا توجد بطاقات مضافة بعد</div>';
        return;
      }
      const key = JSON.stringify(cards) + "|" + (playingCardId || "");
      if (key === lastCardsKey) return;
      lastCardsKey = key;

      list.innerHTML = cards.map(c => {
        const isPlaying = String(c.id) === String(playingCardId);
        const speakerIcon = isPlaying
          ? '<svg width="20" height="20" viewBox="0 0 24 24" fill="#D4AF37"><path d="M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02z"/></svg>'
          : '<svg width="18" height="18" viewBox="0 0 24 24" fill="rgba(255,255,255,0.45)"><path d="M8 5v14l11-7z"/></svg>';
        const sched = c.scheduleBadge
          ? '<div class="quran-card-sub">' + esc(c.scheduleBadge) + '</div>'
          : '';
        return '<button class="quran-card' + (isPlaying ? ' playing' : '') + '" onclick="playCard(' + c.id + ')">' +
          '<div class="quran-card-main">' +
            speakerIcon +
            '<div style="min-width:0;flex:1;">' +
              '<div class="quran-card-title">' + esc(c.title) + '</div>' +
              sched +
            '</div>' +
          '</div>' +
        '</button>';
      }).join("");
    }

    async function refreshState() {
      try {
        const res = await fetch("/api/state", { cache: "no-store" });
        if (!res.ok) return;
        const data = await res.json();

        const dot = document.getElementById("statusDot");
        const statusText = document.getElementById("statusText");
        const hotspotTag = document.getElementById("hotspotTag");

        if (data.isPlaying) {
          dot.classList.remove("idle");
          statusText.textContent = (data.syncLabel || data.playingTitle || "جاري التشغيل");
        } else {
          dot.classList.add("idle");
          statusText.textContent = "متوقف حالياً";
        }
        hotspotTag.textContent = data.hotspotCount > 0
          ? ("نقاط الاتصال: " + data.hotspotCount)
          : "الهاتف الأساسي فقط";

        if (!isDraggingVol && typeof data.masterVolume === "number") {
          const pct = Math.round(data.masterVolume * 100);
          volInput.value = pct;
          volPct.textContent = pct + "%";
        }

        renderCards(data.cards, data.isPlaying ? data.playingCardId : "");
      } catch (e) {}
    }

    refreshState();
    setInterval(refreshState, 1000);
  </script>
</body>
</html>
""".trimIndent()
}
