package com.example.data

import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

enum class MultiRoomRole {
    IDLE,
    HOTSPOT_RECEIVER,
    PRIMARY_CONTROLLER
}

data class DiscoveredHotspotNode(
    val nodeId: String,
    val roomName: String,
    val speakerName: String,
    val ipAddress: String,
    val port: Int,
    val isLocalLan: Boolean,
    val lastSeenMs: Long,
    val rttMs: Long = -1L
)

data class ConnectedReceiverNode(
    val nodeId: String,
    val roomName: String,
    val speakerName: String,
    val ipAddress: String,
    val port: Int,
    val isLocalLan: Boolean,
    val rttMs: Long = 0L,
    val clockOffsetMs: Long = 0L,
    val bestRttMs: Long = Long.MAX_VALUE,
    val volumeTrim: Float = 1.0f,
    val latencyOffsetMs: Long = 0L
)

enum class DriftAction {
    LOCKED,
    SPEED_UP,
    SLOW_DOWN,
    HARD_SEEK
}

data class IncomingHotspotPairRequest(
    val requesterId: String,
    val requesterName: String,
    val viaLan: Boolean
)

/**
 * Ultra-low-latency multi-room synchronized Quran audio engine.
 * Combines:
 *  1. Direct LAN discovery (Android NSD + UDP beacon) & TCP_NODELAY persistent sockets (<5ms latency).
 *  2. Internet discovery/signaling via Firebase Realtime Database for cross-network fallback.
 *  3. NTP-style RTT/clock-offset estimation so primary & secondary speakers start at the exact same millisecond.
 */
object MultiRoomAudioManager {
    private const val TAG = "MultiRoomAudio"
    private const val PREFS_NAME = "multi_room_audio_prefs"
    private const val KEY_NODE_ID = "node_id"
    private const val KEY_ROOM_NAME = "room_name"
    private const val NSD_SERVICE_TYPE = "_quranroom._tcp."
    const val DEFAULT_TCP_PORT = 45821
    const val UDP_DISCOVERY_PORT = 45822
    private const val FIREBASE_RTDB_BASE = "https://quran-player-e25b0-default-rtdb.firebaseio.com"
    private const val NODE_STALE_MS = 25_000L
    const val DEFAULT_BT_ACOUSTIC_LAG_MS = 180L

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var appContext: Context? = null

    private val _role = MutableStateFlow(MultiRoomRole.IDLE)
    val role: StateFlow<MultiRoomRole> = _role.asStateFlow()

    private val _roomName = MutableStateFlow("غرفة المعيشة")
    val roomName: StateFlow<String> = _roomName.asStateFlow()

    private val _isHotspotActive = MutableStateFlow(false)
    val isHotspotActive: StateFlow<Boolean> = _isHotspotActive.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredNodes = MutableStateFlow<List<DiscoveredHotspotNode>>(emptyList())
    val discoveredNodes: StateFlow<List<DiscoveredHotspotNode>> = _discoveredNodes.asStateFlow()

    private val _connectedReceivers = MutableStateFlow<List<ConnectedReceiverNode>>(emptyList())
    val connectedReceivers: StateFlow<List<ConnectedReceiverNode>> = _connectedReceivers.asStateFlow()

    private val _pendingConnectNodeIds = MutableStateFlow<Set<String>>(emptySet())
    val pendingConnectNodeIds: StateFlow<Set<String>> = _pendingConnectNodeIds.asStateFlow()

    private fun addPendingNode(nodeId: String) {
        _pendingConnectNodeIds.value = _pendingConnectNodeIds.value + nodeId
    }

    private fun removePendingNode(nodeId: String) {
        _pendingConnectNodeIds.value = _pendingConnectNodeIds.value - nodeId
    }

    fun clearPendingConnections() {
        _pendingConnectNodeIds.value = emptySet()
    }

    private val _incomingPairRequest = MutableStateFlow<IncomingHotspotPairRequest?>(null)
    val incomingPairRequest: StateFlow<IncomingHotspotPairRequest?> = _incomingPairRequest.asStateFlow()

    private val _connectedPrimaryName = MutableStateFlow<String?>(null)
    val connectedPrimaryName: StateFlow<String?> = _connectedPrimaryName.asStateFlow()

    private val _lastSyncLabel = MutableStateFlow<String?>(null)
    val lastSyncLabel: StateFlow<String?> = _lastSyncLabel.asStateFlow()

    private val _receiverLatencyMs = MutableStateFlow<Long?>(null)
    val receiverLatencyMs: StateFlow<Long?> = _receiverLatencyMs.asStateFlow()

    private val _localServerInfo = MutableStateFlow<String?>(null)
    val localServerInfo: StateFlow<String?> = _localServerInfo.asStateFlow()

    // Internal networking handles
    private var myNodeId: String = ""
    private var activeTcpPort: Int = DEFAULT_TCP_PORT
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var beaconJob: Job? = null
    private var udpListenerJob: Job? = null
    private var pingJob: Job? = null
    private var syncTickJob: Job? = null
    private var pruneJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdManager: NsdManager? = null
    private var nsdRegListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var firebaseNodesListener: ValueEventListener? = null
    private var firebaseSignalListener: ValueEventListener? = null
    private var volumeReceiver: android.content.BroadcastReceiver? = null
    private var volumeReceiverRegistered = false
    private var lastAppliedVolumeChangeMs = 0L

    private val _masterVolumeRatio = MutableStateFlow(0.75f)
    val masterVolumeRatio: StateFlow<Float> = _masterVolumeRatio.asStateFlow()

    private val receiversLock = Any()
    private val nsdResolveQueue = ArrayDeque<NsdServiceInfo>()
    @Volatile
    private var isResolvingNsd = false

    private val discoveredMap = ConcurrentHashMap<String, DiscoveredHotspotNode>()
    private val primarySockets = ConcurrentHashMap<String, SocketSession>()
    private var receiverPrimarySession: SocketSession? = null
    private var pendingLanSession: SocketSession? = null
    private var pendingFirebaseRequesterId: String? = null
    private val processedSignalIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    // Monotonic control sequence to prevent stale PAUSE_SYNC / SYNC_TICK from overriding a newer RESUME/PLAY
    private val primaryControlSeq = AtomicLong(0L)

    @Volatile
    private var measuredInternetRttMs: Long = 450L
    private var internetProbeJob: Job? = null

    fun nextControlSeq(): Long {
        return primaryControlSeq.updateAndGet { prev ->
            val now = System.currentTimeMillis()
            if (now > prev) now else prev + 1L
        }
    }

    fun currentControlSeq(): Long = primaryControlSeq.get()

    // Receiver-side last known sync metadata from Primary
    @Volatile
    private var receiverClockOffsetMs: Long = 0L
    @Volatile
    private var receiverLastControlSeq: Long = 0L
    @Volatile
    private var receiverLastPlayOrResumeAtMs: Long = 0L
    @Volatile
    private var receiverVolumeTrim: Float = 1.0f
    @Volatile
    private var receiverLatencyOffsetMs: Long = 0L
    @Volatile
    private var receiverLastCardReciter: String? = null
    @Volatile
    private var receiverLastCardSurah: String? = null
    @Volatile
    private var receiverLastCardTitle: String? = null
    @Volatile
    private var receiverLastCardId: String? = null
    @Volatile
    private var receiverLastDirectUrl: String? = null

    private data class SocketSession(
        val socket: Socket,
        val writer: BufferedWriter,
        @Volatile var remoteId: String,
        var remoteName: String,
        @Volatile var isApproved: Boolean = false
    ) {
        @Synchronized
        fun send(json: JSONObject): Boolean {
            return try {
                writer.write(json.toString())
                writer.newLine()
                writer.flush()
                true
            } catch (t: Throwable) {
                Log.w(TAG, "Socket send failed to $remoteId: ${t.message}")
                false
            }
        }

        fun close() {
            try { socket.close() } catch (_: Throwable) {}
        }
    }

    // Pure testable helpers
    fun computeClockOffset(t0: Long, t1: Long, t2: Long, t3: Long): Pair<Long, Long> {
        val rtt = max(0L, (t3 - t0) - (t2 - t1))
        val offset = ((t1 - t0) + (t2 - t3)) / 2L
        return rtt to offset
    }

    fun computeScheduledLeadTimeMs(maxRttMs: Long, hasInternetOnly: Boolean): Long {
        val base = if (hasInternetOnly) 1500L else 950L
        return max(base, maxRttMs * 3L + 500L).coerceAtMost(2800L)
    }

    /**
     * Computes an exact future wall-clock target timestamp lead time factoring in slow internet
     * command propagation (~3-4s on slower cellular/home connections), slowest receiver RTT,
     * and whether the surah audio is already cached locally.
     */
    fun computeSlowInternetScheduledLeadTimeMs(
        maxReceiverRttMs: Long,
        hasInternetOnly: Boolean,
        internetRttMs: Long,
        isAudioCached: Boolean
    ): Long {
        val safeNetRtt = internetRttMs.coerceIn(0L, 4000L)
        val safeRxRtt = maxReceiverRttMs.coerceIn(0L, 2000L)
        return when {
            hasInternetOnly || (!isAudioCached && safeNetRtt >= 550L) -> {
                val estimated = safeNetRtt * 3L + safeRxRtt * 3L + 1100L
                max(3800L, estimated).coerceAtMost(6000L)
            }
            !isAudioCached -> {
                val estimated = safeNetRtt * 2L + safeRxRtt * 3L + 850L
                max(2400L, estimated).coerceAtMost(5000L)
            }
            else -> {
                max(1400L, safeRxRtt * 3L + 600L).coerceAtMost(3000L)
            }
        }
    }

    fun estimateBluetoothAcousticLagMs(isBluetoothOutput: Boolean): Long {
        return if (isBluetoothOutput) DEFAULT_BT_ACOUSTIC_LAG_MS else 0L
    }

    fun isBluetoothAudioOutput(context: Context?): Boolean {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return false
            am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { info ->
                info.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    info.type == android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    info.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    info.type == android.media.AudioDeviceInfo.TYPE_BLE_BROADCAST
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun getLocalBluetoothAcousticLagMs(context: Context?): Long {
        return estimateBluetoothAcousticLagMs(isBluetoothAudioOutput(context))
    }

    fun formatScheduledClock(epochMs: Long): String {
        return try {
            val sdf = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
            sdf.format(java.util.Date(epochMs))
        } catch (_: Throwable) {
            epochMs.toString()
        }
    }

    /**
     * Determines smooth drift-correction action on a receiver phone.
     * Positive driftMs means the receiver is BEHIND the Primary phone.
     */
    fun computeDriftCorrection(driftMs: Long): Pair<DriftAction, Float> {
        return when {
            driftMs > 180L || driftMs < -180L -> DriftAction.HARD_SEEK to 1.0f
            driftMs > 25L -> DriftAction.SPEED_UP to 1.04f
            driftMs < -25L -> DriftAction.SLOW_DOWN to 0.96f
            else -> DriftAction.LOCKED to 1.0f
        }
    }

    /**
     * Maps normalized master volume (0..1) and per-device calibration trim (0.3..1.8)
     * into an Android STREAM_MUSIC integer volume index.
     */
    fun computeReceiverStreamVolume(masterRatio: Float, trim: Float, maxStreamVolume: Int): Int {
        if (maxStreamVolume <= 0) return 0
        val clampedMaster = masterRatio.coerceIn(0f, 1f)
        val clampedTrim = trim.coerceIn(0.3f, 1.8f)
        if (clampedMaster <= 0.001f) return 0
        val target = kotlin.math.round(clampedMaster * clampedTrim * maxStreamVolume).toInt()
        return target.coerceIn(0, maxStreamVolume)
    }

    /**
     * Pure ordering guard for incoming Multi-Room playback control commands.
     * Drops stale out-of-order commands (e.g. a delayed PAUSE_SYNC or pre-resume SYNC_TICK)
     * so they can never re-pause audio right after a newer PLAY_SYNC / RESUME_SYNC.
     */
    fun shouldAcceptControlMessage(
        msgType: String,
        incomingSeq: Long,
        lastControlSeq: Long,
        lastPlayOrResumeAtMs: Long,
        isTickPlaying: Boolean,
        nowMs: Long
    ): Boolean {
        if (incomingSeq > 0L && incomingSeq < lastControlSeq) {
            return false
        }
        if (msgType == "SYNC_TICK") {
            if (!isTickPlaying && (nowMs - lastPlayOrResumeAtMs) < 2200L && incomingSeq <= lastControlSeq) {
                return false
            }
        }
        return true
    }

    private fun resetReceiverSyncTracking() {
        receiverLastControlSeq = 0L
        receiverLastPlayOrResumeAtMs = 0L
    }

    private fun getSavedVolumeTrim(context: Context, nodeId: String): Float {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat("trim_$nodeId", 1.0f).coerceIn(0.3f, 1.8f)
    }

    private fun getSavedLatencyOffset(context: Context, nodeId: String): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong("lat_$nodeId", 0L).coerceIn(-400L, 400L)
    }

    fun updateReceiverVolumeTrim(context: Context, nodeId: String, trim: Float) {
        val clean = trim.coerceIn(0.3f, 1.8f)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putFloat("trim_$nodeId", clean).apply()
        synchronized(receiversLock) {
            _connectedReceivers.value = _connectedReceivers.value.map {
                if (it.nodeId == nodeId) it.copy(volumeTrim = clean) else it
            }
        }
        sendVolumeToReceiver(nodeId, _masterVolumeRatio.value, clean)
    }

    fun updateReceiverLatencyOffset(context: Context, nodeId: String, offsetMs: Long) {
        val clean = offsetMs.coerceIn(-400L, 400L)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putLong("lat_$nodeId", clean).apply()
        synchronized(receiversLock) {
            _connectedReceivers.value = _connectedReceivers.value.map {
                if (it.nodeId == nodeId) it.copy(latencyOffsetMs = clean) else it
            }
        }
    }

    fun setMasterVolume(context: Context, ratio: Float) {
        val clean = ratio.coerceIn(0f, 1f)
        _masterVolumeRatio.value = clean
        lastAppliedVolumeChangeMs = System.currentTimeMillis()
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            if (am != null) {
                val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                val target = computeReceiverStreamVolume(clean, 1.0f, maxVol)
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, target, 0)
            }
        } catch (_: Throwable) {}
        broadcastVolumeIfPrimary(clean)
    }

    fun refreshMasterVolumeFromSystem(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
            val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curVol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            _masterVolumeRatio.value = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
        } catch (_: Throwable) {}
    }

    private fun registerPrimaryVolumeWatcher(context: Context) {
        if (volumeReceiverRegistered) return
        val ctx = context.applicationContext
        refreshMasterVolumeFromSystem(ctx)
        val filter = android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (_connectedReceivers.value.isEmpty()) return
                val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (streamType != android.media.AudioManager.STREAM_MUSIC) return
                if (System.currentTimeMillis() - lastAppliedVolumeChangeMs < 150L) return
                refreshMasterVolumeFromSystem(c)
                broadcastVolumeIfPrimary(_masterVolumeRatio.value)
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, filter)
            }
            volumeReceiver = receiver
            volumeReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Volume watcher registration failed: ${t.message}")
        }
    }

    private fun unregisterPrimaryVolumeWatcher(context: Context) {
        if (!volumeReceiverRegistered) return
        try {
            volumeReceiver?.let { context.applicationContext.unregisterReceiver(it) }
        } catch (_: Throwable) {}
        volumeReceiver = null
        volumeReceiverRegistered = false
    }

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (myNodeId.isBlank()) {
            myNodeId = prefs.getString(KEY_NODE_ID, null)?.takeIf { it.isNotBlank() } ?: run {
                val generated = "mr_${Build.MODEL.take(10).replace(" ", "")}_${UUID.randomUUID().toString().take(6)}"
                prefs.edit().putString(KEY_NODE_ID, generated).apply()
                generated
            }
        }
        val savedName = prefs.getString(KEY_ROOM_NAME, null)
        if (!savedName.isNullOrBlank()) {
            _roomName.value = savedName
        } else {
            val defaultName = Build.MODEL.takeIf { !it.isNullOrBlank() } ?: "غرفة المعيشة"
            _roomName.value = defaultName
        }
    }

    fun getNodeId(context: Context): String {
        ensureInitialized(context)
        return myNodeId
    }

    fun updateRoomName(context: Context, newName: String) {
        ensureInitialized(context)
        val clean = newName.trim().ifBlank { "غرفة المعيشة" }.take(28)
        _roomName.value = clean
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ROOM_NAME, clean)
            .apply()
        if (_isHotspotActive.value) {
            publishFirebaseNodePresence(context)
        }
    }

    fun hasConnectedReceivers(): Boolean = _connectedReceivers.value.isNotEmpty()

    // =========================================================
    // HOTSPOT RECEIVER MODE (Secondary Phone)
    // =========================================================

    fun startHotspotReceiver(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        stopDiscovery()
        disconnectAllReceivers()
        BluetoothSpeakerHelper.initialize(ctx)

        _role.value = MultiRoomRole.HOTSPOT_RECEIVER
        _isHotspotActive.value = true
        _connectedPrimaryName.value = null
        _lastSyncLabel.value = null

        startForegroundServiceSafe(ctx, "وضع نقطة الاتصال مفعّل (${_roomName.value})")
        acquireMulticastLock(ctx)
        startTcpServer(ctx)
        registerNsdService(ctx)
        startUdpBeacon(ctx)
        publishFirebaseNodePresence(ctx)
        listenFirebaseSignal(ctx)
    }

    fun stopHotspotReceiver(context: Context) {
        val ctx = context.applicationContext
        _isHotspotActive.value = false
        _incomingPairRequest.value = null
        _connectedPrimaryName.value = null
        _receiverLatencyMs.value = null
        _localServerInfo.value = null

        pendingLanSession?.close()
        pendingLanSession = null
        receiverPrimarySession?.close()
        receiverPrimarySession = null

        serverJob?.cancel(); serverJob = null
        beaconJob?.cancel(); beaconJob = null
        try { serverSocket?.close() } catch (_: Throwable) {}
        serverSocket = null

        unregisterNsdService()
        removeFirebaseNodePresence()
        detachFirebaseSignalListener()
        releaseMulticastLock()

        if (_connectedReceivers.value.isEmpty()) {
            _role.value = MultiRoomRole.IDLE
            stopForegroundServiceSafe(ctx)
        }
    }

    fun approveIncomingRequest(context: Context) {
        ensureInitialized(context)
        val req = _incomingPairRequest.value ?: return
        _incomingPairRequest.value = null
        _connectedPrimaryName.value = req.requesterName

        val lanSession = pendingLanSession
        pendingLanSession = null
        if (req.viaLan && lanSession != null) {
            lanSession.isApproved = true
            receiverPrimarySession?.close()
            receiverPrimarySession = lanSession
            resetReceiverSyncTracking()
            val ack = JSONObject().apply {
                put("type", "PAIR_ACCEPTED")
                put("nodeId", myNodeId)
                put("roomName", _roomName.value)
                put("speakerName", BluetoothSpeakerHelper.activeSpeakerName.value ?: "سماعة الهاتف")
            }
            scope.launch { lanSession.send(ack) }
        } else {
            val targetId = pendingFirebaseRequesterId ?: req.requesterId
            pendingFirebaseRequesterId = null
            sendFirebaseSignal(
                targetId,
                JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("type", "PAIR_ACCEPTED")
                    put("nodeId", myNodeId)
                    put("roomName", _roomName.value)
                    put("speakerName", BluetoothSpeakerHelper.activeSpeakerName.value ?: "سماعة الهاتف")
                    put("ts", System.currentTimeMillis())
                }
            )
        }
    }

    fun rejectIncomingRequest() {
        val req = _incomingPairRequest.value ?: return
        _incomingPairRequest.value = null
        val lanSession = pendingLanSession
        pendingLanSession = null
        if (req.viaLan && lanSession != null) {
            scope.launch {
                lanSession.send(JSONObject().put("type", "PAIR_REJECTED").put("nodeId", myNodeId))
                lanSession.close()
            }
        } else {
            val targetId = pendingFirebaseRequesterId ?: req.requesterId
            pendingFirebaseRequesterId = null
            sendFirebaseSignal(
                targetId,
                JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("type", "PAIR_REJECTED")
                    put("nodeId", myNodeId)
                    put("ts", System.currentTimeMillis())
                }
            )
        }
    }

    fun disconnectFromPrimary() {
        receiverPrimarySession?.let { sess ->
            scope.launch {
                sess.send(JSONObject().put("type", "DISCONNECT").put("nodeId", myNodeId))
                sess.close()
            }
        }
        receiverPrimarySession = null
        resetReceiverSyncTracking()
        _connectedPrimaryName.value = null
        _receiverLatencyMs.value = null
        _lastSyncLabel.value = null
    }

    private fun startTcpServer(context: Context) {
        serverJob?.cancel()
        serverJob = scope.launch {
            try {
                val ss = try {
                    ServerSocket(DEFAULT_TCP_PORT)
                } catch (_: Throwable) {
                    ServerSocket(0)
                }
                serverSocket = ss
                activeTcpPort = ss.localPort
                val localIp = getLocalIpv4Address() ?: "—"
                _localServerInfo.value = "$localIp:$activeTcpPort"
                publishFirebaseNodePresence(context)
                Log.d(TAG, "Hotspot TCP server listening on $localIp:$activeTcpPort")

                while (isActive && _isHotspotActive.value) {
                    val client = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    client.tcpNoDelay = true
                    client.keepAlive = true
                    launch { handleIncomingPrimarySocket(context, client) }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "TCP Server error: ${t.message}")
            }
        }
    }

    private suspend fun handleIncomingPrimarySocket(context: Context, socket: Socket) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
        var session: SocketSession? = null
        try {
            while (_isHotspotActive.value && !socket.isClosed) {
                val line = reader.readLine() ?: break
                val json = try {
                    JSONObject(line)
                } catch (_: Throwable) {
                    continue
                }
                when (json.optString("type")) {
                    "PAIR_REQUEST" -> {
                        val reqId = json.optString("requesterId")
                        val reqName = json.optString("requesterName").ifBlank { "الهاتف الأساسي" }
                        session = SocketSession(socket, writer, reqId, reqName, isApproved = false)
                        pendingLanSession = session
                        _incomingPairRequest.value = IncomingHotspotPairRequest(
                            requesterId = reqId,
                            requesterName = reqName,
                            viaLan = true
                        )
                    }
                    "PING" -> {
                        val t1 = System.currentTimeMillis()
                        val t0 = json.optLong("t0", t1)
                        val lastRtt = json.optLong("lastRtt", -1L)
                        if (json.has("clockOffsetMs")) {
                            receiverClockOffsetMs = json.optLong("clockOffsetMs", receiverClockOffsetMs)
                        }
                        if (json.has("latencyOffsetMs")) {
                            receiverLatencyOffsetMs = json.optLong("latencyOffsetMs", receiverLatencyOffsetMs)
                        }
                        if (lastRtt >= 0L) _receiverLatencyMs.value = lastRtt
                        val pong = JSONObject().apply {
                            put("type", "PONG")
                            put("t0", t0)
                            put("t1", t1)
                            put("t2", System.currentTimeMillis())
                            put("speakerName", BluetoothSpeakerHelper.activeSpeakerName.value ?: "سماعة الهاتف")
                        }
                        session?.send(pong)
                    }
                    "PLAY_SYNC" -> {
                        if (session?.isApproved == true) {
                            handleRemotePlaySync(context, json)
                        }
                    }
                    "PAUSE_SYNC" -> {
                        if (session?.isApproved == true) {
                            handleRemotePauseSync(json)
                        }
                    }
                    "RESUME_SYNC" -> {
                        if (session?.isApproved == true) {
                            handleRemoteResumeSync(json)
                        }
                    }
                    "SEEK_SYNC" -> {
                        if (session?.isApproved == true) {
                            handleRemoteSeekSync(json)
                        }
                    }
                    "VOLUME_SYNC" -> {
                        if (session?.isApproved == true) {
                            handleRemoteVolumeSync(context, json)
                        }
                    }
                    "SYNC_TICK" -> {
                        if (session?.isApproved == true) {
                            handleRemoteSyncTick(context, json)
                        }
                    }
                    "STOP_SYNC" -> {
                        if (session?.isApproved == true) {
                            handleRemoteStopSync(json)
                        }
                    }
                    "DISCONNECT" -> {
                        break
                    }
                }
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Primary socket closed: ${t.message}")
        } finally {
            if (receiverPrimarySession === session) {
                receiverPrimarySession = null
                resetReceiverSyncTracking()
                _connectedPrimaryName.value = null
                _receiverLatencyMs.value = null
            }
            if (pendingLanSession === session) {
                pendingLanSession = null
                _incomingPairRequest.value = null
            }
            session?.close() ?: try { socket.close() } catch (_: Throwable) {}
        }
    }

    private fun handleRemotePlaySync(context: Context, json: JSONObject) {
        val seq = json.optLong("controlSeq", 0L)
        val now = System.currentTimeMillis()
        if (!shouldAcceptControlMessage("PLAY_SYNC", seq, receiverLastControlSeq, receiverLastPlayOrResumeAtMs, true, now)) {
            Log.d(TAG, "Dropped stale PLAY_SYNC seq=$seq < last=$receiverLastControlSeq")
            return
        }
        if (seq > receiverLastControlSeq) receiverLastControlSeq = seq
        receiverLastPlayOrResumeAtMs = now

        val reciterId = json.optString("reciterId").ifBlank { null }
        val surahNumber = json.optString("surahNumber")
        val title = json.optString("title").ifBlank { null }
        val cardId = json.optString("cardId").ifBlank { null }
        val youtubeUrl = json.optString("youtubeUrl").ifBlank { null }
        val directUrl = json.optString("directUrl").ifBlank { null }
        val startAtPrimaryMs = json.optLong("startAtPrimaryMs", now)
        val initialPosMs = json.optLong("positionMs", 0L).coerceAtLeast(0L)
        val offsetMs = json.optLong("clockOffsetMs", receiverClockOffsetMs)
        val latencyOffset = json.optLong("latencyOffsetMs", receiverLatencyOffsetMs)
        receiverClockOffsetMs = offsetMs
        receiverLatencyOffsetMs = latencyOffset
        receiverLastCardReciter = reciterId
        receiverLastCardSurah = surahNumber
        receiverLastCardTitle = title
        receiverLastCardId = cardId
        receiverLastDirectUrl = directUrl

        if (json.has("volumeRatio")) {
            val volRatio = json.optDouble("volumeRatio", 0.75).toFloat()
            val trim = json.optDouble("volumeTrim", receiverVolumeTrim.toDouble()).toFloat()
            receiverVolumeTrim = trim
            applyStreamVolumeOnReceiver(context, volRatio, trim)
        }

        val localTargetStartMs = startAtPrimaryMs + offsetMs + latencyOffset
        val clockLabel = formatScheduledClock(localTargetStartMs)
        _lastSyncLabel.value = "${title ?: "تلاوة متزامنة"} ($clockLabel)"
        QuranAudioPlayer.playAudioScheduled(
            context = context,
            reciterId = reciterId,
            surahNumber = surahNumber,
            title = title,
            cardId = cardId,
            youtubeUrl = youtubeUrl,
            startAtEpochMs = localTargetStartMs,
            shouldSync = false,
            fromMultiRoom = true,
            directUrl = directUrl,
            initialPositionMs = initialPosMs
        )
    }

    private fun handleRemotePauseSync(json: JSONObject) {
        val seq = json.optLong("controlSeq", 0L)
        val now = System.currentTimeMillis()
        if (!shouldAcceptControlMessage("PAUSE_SYNC", seq, receiverLastControlSeq, receiverLastPlayOrResumeAtMs, false, now)) {
            Log.d(TAG, "Dropped stale PAUSE_SYNC seq=$seq < last=$receiverLastControlSeq")
            return
        }
        if (seq > receiverLastControlSeq) receiverLastControlSeq = seq
        val posMs = json.optLong("positionMs", -1L)
        QuranAudioPlayer.pauseAudio(fromMultiRoom = true, seekToMs = if (posMs >= 0L) posMs else null)
    }

    private fun handleRemoteResumeSync(json: JSONObject) {
        val seq = json.optLong("controlSeq", 0L)
        val now = System.currentTimeMillis()
        if (!shouldAcceptControlMessage("RESUME_SYNC", seq, receiverLastControlSeq, receiverLastPlayOrResumeAtMs, true, now)) {
            Log.d(TAG, "Dropped stale RESUME_SYNC seq=$seq < last=$receiverLastControlSeq")
            return
        }
        if (seq > receiverLastControlSeq) receiverLastControlSeq = seq
        receiverLastPlayOrResumeAtMs = now
        val posMs = json.optLong("positionMs", 0L).coerceAtLeast(0L)
        val startAtPrimaryMs = json.optLong("startAtPrimaryMs", now)
        val offsetMs = json.optLong("clockOffsetMs", receiverClockOffsetMs)
        val latencyOffset = json.optLong("latencyOffsetMs", receiverLatencyOffsetMs)
        receiverClockOffsetMs = offsetMs
        receiverLatencyOffsetMs = latencyOffset
        val localTargetStartMs = startAtPrimaryMs + offsetMs + latencyOffset
        val ctx = appContext
        QuranAudioPlayer.resumeScheduledFromMultiRoom(
            positionMs = posMs,
            startAtEpochMs = localTargetStartMs,
            fallbackContext = ctx,
            reciterId = receiverLastCardReciter,
            surahNumber = receiverLastCardSurah,
            title = receiverLastCardTitle,
            cardId = receiverLastCardId,
            directUrl = receiverLastDirectUrl
        )
    }

    private fun handleRemoteSeekSync(json: JSONObject) {
        val seq = json.optLong("controlSeq", 0L)
        val isPlaying = json.optBoolean("isPlaying", true)
        val now = System.currentTimeMillis()
        if (!shouldAcceptControlMessage("SEEK_SYNC", seq, receiverLastControlSeq, receiverLastPlayOrResumeAtMs, isPlaying, now)) {
            Log.d(TAG, "Dropped stale SEEK_SYNC seq=$seq < last=$receiverLastControlSeq")
            return
        }
        if (seq > receiverLastControlSeq) receiverLastControlSeq = seq
        if (isPlaying) receiverLastPlayOrResumeAtMs = now
        val posMs = json.optLong("positionMs", 0L).coerceAtLeast(0L)
        val startAtPrimaryMs = json.optLong("startAtPrimaryMs", now)
        val offsetMs = json.optLong("clockOffsetMs", receiverClockOffsetMs)
        val latencyOffset = json.optLong("latencyOffsetMs", receiverLatencyOffsetMs)
        receiverClockOffsetMs = offsetMs
        receiverLatencyOffsetMs = latencyOffset
        val localTargetStartMs = startAtPrimaryMs + offsetMs + latencyOffset
        QuranAudioPlayer.seekScheduledFromMultiRoom(posMs, isPlaying, localTargetStartMs)
    }

    private fun handleRemoteVolumeSync(context: Context, json: JSONObject) {
        val ratio = json.optDouble("volumeRatio", 0.75).toFloat()
        val trim = json.optDouble("volumeTrim", receiverVolumeTrim.toDouble()).toFloat()
        receiverVolumeTrim = trim
        applyStreamVolumeOnReceiver(context, ratio, trim)
    }

    private fun applyStreamVolumeOnReceiver(context: Context, masterRatio: Float, trim: Float) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
            val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val target = computeReceiverStreamVolume(masterRatio, trim, maxVol)
            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: Throwable) {}
    }

    private fun handleRemoteSyncTick(context: Context, json: JSONObject) {
        val seq = json.optLong("controlSeq", 0L)
        val isPlaying = json.optBoolean("isPlaying", false)
        val now = System.currentTimeMillis()
        if (!shouldAcceptControlMessage("SYNC_TICK", seq, receiverLastControlSeq, receiverLastPlayOrResumeAtMs, isPlaying, now)) {
            Log.d(TAG, "Dropped stale SYNC_TICK seq=$seq isPlaying=$isPlaying last=$receiverLastControlSeq")
            return
        }
        if (seq > receiverLastControlSeq) {
            receiverLastControlSeq = seq
            if (isPlaying) receiverLastPlayOrResumeAtMs = now
        }
        val primaryPosMs = json.optLong("positionMs", 0L).coerceAtLeast(0L)
        val primaryEpochMs = json.optLong("primaryEpochMs", now)
        val offsetMs = json.optLong("clockOffsetMs", receiverClockOffsetMs)
        val latencyOffset = json.optLong("latencyOffsetMs", receiverLatencyOffsetMs)
        receiverClockOffsetMs = offsetMs
        receiverLatencyOffsetMs = latencyOffset

        if (json.has("volumeRatio")) {
            val ratio = json.optDouble("volumeRatio", _masterVolumeRatio.value.toDouble()).toFloat()
            val trim = json.optDouble("volumeTrim", receiverVolumeTrim.toDouble()).toFloat()
            receiverVolumeTrim = trim
            applyStreamVolumeOnReceiver(context, ratio, trim)
        }

        val reciterId = json.optString("reciterId").ifBlank { receiverLastCardReciter }
        val surahNumber = json.optString("surahNumber").ifBlank { receiverLastCardSurah.orEmpty() }
        val title = json.optString("title").ifBlank { receiverLastCardTitle }
        val cardId = json.optString("cardId").ifBlank { receiverLastCardId }
        val directUrl = json.optString("directUrl").ifBlank { receiverLastDirectUrl }

        val primaryBtLagMs = json.optLong("primaryBtLagMs", 0L).coerceIn(0L, 600L)
        val localBtLagMs = getLocalBluetoothAcousticLagMs(context)
        val expectedPrimaryNowMs = now - offsetMs - latencyOffset
        val elapsedSinceSample = (expectedPrimaryNowMs - primaryEpochMs).coerceIn(0L, 4000L)
        val baseExpectedPos = primaryPosMs + if (isPlaying) elapsedSinceSample else 0L
        // Compensate acoustic output delay between Primary speaker/Bluetooth and this device
        val expectedPosMs = (baseExpectedPos - primaryBtLagMs + localBtLagMs).coerceAtLeast(0L)

        QuranAudioPlayer.applyRemoteSyncTick(
            context = context,
            isPrimaryPlaying = isPlaying,
            expectedPositionMs = expectedPosMs,
            reciterId = reciterId,
            surahNumber = surahNumber,
            title = title,
            cardId = cardId,
            directUrl = directUrl
        )
    }

    private fun handleRemoteStopSync(json: JSONObject) {
        val seq = json.optLong("controlSeq", 0L)
        val now = System.currentTimeMillis()
        if (!shouldAcceptControlMessage("STOP_SYNC", seq, receiverLastControlSeq, receiverLastPlayOrResumeAtMs, false, now)) {
            Log.d(TAG, "Dropped stale STOP_SYNC seq=$seq < last=$receiverLastControlSeq")
            return
        }
        if (seq > receiverLastControlSeq) receiverLastControlSeq = seq
        _lastSyncLabel.value = "متوقف"
        receiverLastCardSurah = null
        receiverLastDirectUrl = null
        QuranAudioPlayer.stopAudio(shouldSync = false, fromMultiRoom = true)
    }

    // =========================================================
    // PRIMARY CONTROLLER MODE (Main Phone)
    // =========================================================

    fun startDiscovery(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        _isScanning.value = true
        if (!_isHotspotActive.value) {
            _role.value = MultiRoomRole.PRIMARY_CONTROLLER
        }
        acquireMulticastLock(ctx)
        startNsdDiscovery(ctx)
        startUdpListener()
        listenFirebaseNodes()
        listenFirebaseSignal(ctx)
        startPruneLoop()
        startPingLoop()
    }

    fun stopDiscovery() {
        _isScanning.value = false
        stopNsdDiscovery()
        udpListenerJob?.cancel(); udpListenerJob = null
        detachFirebaseNodesListener()
        pruneJob?.cancel(); pruneJob = null
        if (!_isHotspotActive.value) {
            releaseMulticastLock()
        }
    }

    fun connectToNode(context: Context, node: DiscoveredHotspotNode) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        if (_connectedReceivers.value.any { it.nodeId == node.nodeId }) return
        addPendingNode(node.nodeId)

        if (node.isLocalLan && node.ipAddress.isNotBlank() && node.port > 0) {
            scope.launch {
                val lanConnected = tryConnectLan(ctx, node)
                if (!lanConnected) {
                    // Graceful fallback to Firebase signaling if router blocks direct LAN port
                    sendFirebasePairRequest(node)
                }
            }
        } else {
            sendFirebasePairRequest(node)
        }
    }

    fun connectToNodes(context: Context, nodes: List<DiscoveredHotspotNode>) {
        if (nodes.isEmpty()) return
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        nodes.distinctBy { it.nodeId }.forEach { node ->
            connectToNode(ctx, node)
        }
    }

    fun connectByManualIp(context: Context, ip: String, port: Int = DEFAULT_TCP_PORT) {
        val cleanIp = ip.trim()
        if (cleanIp.isBlank()) return
        val manualNode = DiscoveredHotspotNode(
            nodeId = "manual_$cleanIp",
            roomName = "جهاز ($cleanIp)",
            speakerName = "سماعة بلوتوث",
            ipAddress = cleanIp,
            port = port,
            isLocalLan = true,
            lastSeenMs = System.currentTimeMillis()
        )
        connectToNode(context, manualNode)
    }

    private suspend fun tryConnectLan(context: Context, node: DiscoveredHotspotNode): Boolean {
        return try {
            val socket = Socket()
            socket.connect(InetSocketAddress(node.ipAddress, node.port), 2800)
            socket.tcpNoDelay = true
            socket.keepAlive = true
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val session = SocketSession(socket, writer, node.nodeId, node.roomName, isApproved = false)

            primarySockets[node.nodeId]?.close()
            primarySockets[node.nodeId] = session

            val req = JSONObject().apply {
                put("type", "PAIR_REQUEST")
                put("requesterId", myNodeId)
                put("requesterName", _roomName.value)
            }
            if (!session.send(req)) {
                session.close()
                primarySockets.remove(node.nodeId)
                return false
            }

            scope.launch {
                try {
                    while (!socket.isClosed) {
                        val line = reader.readLine() ?: break
                        val json = try { JSONObject(line) } catch (_: Throwable) { continue }
                        when (json.optString("type")) {
                            "PAIR_ACCEPTED" -> {
                                session.isApproved = true
                                val realId = json.optString("nodeId").ifBlank { node.nodeId }
                                val realName = json.optString("roomName").ifBlank { node.roomName }
                                val spk = json.optString("speakerName").ifBlank { "سماعة بلوتوث" }
                                val oldId = session.remoteId
                                session.remoteId = realId
                                session.remoteName = realName
                                if (realId != oldId) {
                                    primarySockets.remove(oldId)
                                }
                                primarySockets[realId] = session
                                removePendingNode(node.nodeId)
                                removePendingNode(realId)
                                val savedTrim = getSavedVolumeTrim(context, realId)
                                val savedLat = getSavedLatencyOffset(context, realId)
                                upsertConnectedReceiver(
                                    ConnectedReceiverNode(
                                        nodeId = realId,
                                        roomName = realName,
                                        speakerName = spk,
                                        ipAddress = node.ipAddress,
                                        port = node.port,
                                        isLocalLan = true,
                                        rttMs = 0L,
                                        clockOffsetMs = 0L,
                                        volumeTrim = savedTrim,
                                        latencyOffsetMs = savedLat
                                    )
                                )
                                onPrimaryReceiversActive(context)
                                startForegroundServiceSafe(context, "متصل بـ ${_connectedReceivers.value.size} جهاز نقطة اتصال")
                                // Fire rapid NTP ping burst for millisecond clock lock, then auto-sync current playback
                                scope.launch {
                                    repeat(5) {
                                        sendPingTo(realId)
                                        delay(120L)
                                    }
                                    sendVolumeToReceiver(realId, _masterVolumeRatio.value, savedTrim)
                                    syncCurrentPlaybackStateToNode(realId)
                                }
                            }
                            "PAIR_REJECTED" -> {
                                removePendingNode(node.nodeId)
                                primarySockets.remove(node.nodeId)
                                session.close()
                                showToast(context, "تم رفض الاتصال من ${node.roomName}")
                                break
                            }
                            "PONG" -> {
                                val t3 = System.currentTimeMillis()
                                val t0 = json.optLong("t0", t3)
                                val t1 = json.optLong("t1", t3)
                                val t2 = json.optLong("t2", t3)
                                val spk = json.optString("speakerName").ifBlank { null }
                                val (rtt, offset) = computeClockOffset(t0, t1, t2, t3)
                                updateReceiverSyncStats(session.remoteId, rtt, offset, spk)
                            }
                            "DISCONNECT" -> {
                                removeConnectedReceiver(session.remoteId)
                                break
                            }
                        }
                    }
                } catch (t: Throwable) {
                    Log.d(TAG, "LAN session closed for ${node.nodeId}: ${t.message}")
                } finally {
                    primarySockets.remove(session.remoteId)
                    removeConnectedReceiver(session.remoteId)
                    removePendingNode(node.nodeId)
                    removePendingNode(session.remoteId)
                    session.close()
                }
            }
            true
        } catch (t: Throwable) {
            Log.d(TAG, "LAN TCP connect failed to ${node.ipAddress}:${node.port}: ${t.message}")
            false
        }
    }

    private fun sendFirebasePairRequest(node: DiscoveredHotspotNode) {
        sendFirebaseSignal(
            node.nodeId,
            JSONObject().apply {
                put("msgId", UUID.randomUUID().toString())
                put("type", "PAIR_REQUEST")
                put("requesterId", myNodeId)
                put("requesterName", _roomName.value)
                put("ts", System.currentTimeMillis())
            }
        )
    }

    fun disconnectReceiver(nodeId: String) {
        val sock = primarySockets.remove(nodeId)
        if (sock != null) {
            scope.launch {
                sock.send(JSONObject().put("type", "DISCONNECT"))
                sock.close()
            }
        } else {
            sendFirebaseSignal(
                nodeId,
                JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("type", "DISCONNECT")
                    put("requesterId", myNodeId)
                    put("ts", System.currentTimeMillis())
                }
            )
        }
        removeConnectedReceiver(nodeId)
    }

    fun disconnectAllReceivers() {
        val ids = _connectedReceivers.value.map { it.nodeId }
        ids.forEach { disconnectReceiver(it) }
        val pendingSockets = primarySockets.keys.toList()
        pendingSockets.forEach { key ->
            primarySockets.remove(key)?.close()
        }
        clearPendingConnections()
    }

    /**
     * Cancels every active hotspot role from Settings: stops Hotspot receiver mode,
     * disconnects all linked speaker nodes, clears pending pair requests, and stops discovery.
     */
    fun cancelAllHotspots(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val wasActive = _isHotspotActive.value ||
            _connectedReceivers.value.isNotEmpty() ||
            _pendingConnectNodeIds.value.isNotEmpty()
        disconnectAllReceivers()
        stopHotspotReceiver(ctx)
        stopDiscovery()
        _role.value = MultiRoomRole.IDLE
        stopForegroundServiceSafe(ctx)
        if (wasActive) {
            showToast(ctx, "تم إلغاء جميع نقاط الاتصال")
        }
    }

    /**
     * Broadcasts a synchronized PLAY command from the Primary phone to all connected Hotspot speakers.
     * Returns the exact epoch timestamp at which the Primary phone itself should start playback.
     */
    fun broadcastPlayIfPrimary(
        reciterId: String?,
        surahNumber: String,
        title: String?,
        cardId: String?,
        youtubeUrl: String?,
        directUrl: String? = null,
        initialPositionMs: Long = 0L
    ): Long? {
        val receivers = _connectedReceivers.value
        if (receivers.isEmpty()) return null

        primaryLastReciter = reciterId
        primaryLastSurah = surahNumber
        primaryLastTitle = title
        primaryLastCardId = cardId
        primaryLastDirectUrl = directUrl

        val seq = nextControlSeq()
        val maxRtt = receivers.maxOfOrNull { it.rttMs.coerceAtLeast(0L) } ?: 0L
        val hasInternetOnly = receivers.any { !it.isLocalLan }
        val isCachedLocally = appContext?.let {
            DirectAudioRelayServer.isSurahCached(it, reciterId, surahNumber)
        } ?: (!directUrl.isNullOrBlank() && directUrl.startsWith("http://192.168."))
        val leadTimeMs = computeSlowInternetScheduledLeadTimeMs(
            maxReceiverRttMs = maxRtt,
            hasInternetOnly = hasInternetOnly,
            internetRttMs = measuredInternetRttMs,
            isAudioCached = isCachedLocally
        )
        val startAtPrimaryMs = System.currentTimeMillis() + leadTimeMs
        val volRatio = _masterVolumeRatio.value
        _lastSyncLabel.value = "${title ?: "تلاوة متزامنة"} (${formatScheduledClock(startAtPrimaryMs)})"
        refreshInternetSpeedEstimateAsync()

        receivers.forEach { rx ->
            scope.launch {
                val payload = JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("controlSeq", seq)
                    put("type", "PLAY_SYNC")
                    put("reciterId", reciterId ?: "")
                    put("surahNumber", surahNumber)
                    put("title", title ?: "")
                    put("cardId", cardId ?: "")
                    put("youtubeUrl", youtubeUrl ?: "")
                    put("directUrl", directUrl ?: "")
                    put("positionMs", initialPositionMs)
                    put("startAtPrimaryMs", startAtPrimaryMs)
                    put("clockOffsetMs", rx.clockOffsetMs)
                    put("latencyOffsetMs", rx.latencyOffsetMs)
                    put("volumeRatio", volRatio.toDouble())
                    put("volumeTrim", rx.volumeTrim.toDouble())
                    put("ts", System.currentTimeMillis())
                }
                sendPayloadToReceiver(rx, payload)
            }
        }
        return startAtPrimaryMs
    }

    fun broadcastPauseIfPrimary(positionMs: Long) {
        val receivers = _connectedReceivers.value
        if (receivers.isEmpty()) return
        val seq = nextControlSeq()
        receivers.forEach { rx ->
            scope.launch {
                val payload = JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("controlSeq", seq)
                    put("type", "PAUSE_SYNC")
                    put("positionMs", positionMs.coerceAtLeast(0L))
                    put("ts", System.currentTimeMillis())
                }
                sendPayloadToReceiver(rx, payload)
            }
        }
    }

    fun broadcastResumeIfPrimary(positionMs: Long): Long? {
        val receivers = _connectedReceivers.value
        if (receivers.isEmpty()) return null
        val seq = nextControlSeq()
        val maxRtt = receivers.maxOfOrNull { it.rttMs.coerceAtLeast(0L) } ?: 0L
        val hasInternetOnly = receivers.any { !it.isLocalLan }
        val leadTimeMs = computeScheduledLeadTimeMs(maxRtt, hasInternetOnly)
        val startAtPrimaryMs = System.currentTimeMillis() + leadTimeMs
        receivers.forEach { rx ->
            scope.launch {
                val payload = JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("controlSeq", seq)
                    put("type", "RESUME_SYNC")
                    put("positionMs", positionMs.coerceAtLeast(0L))
                    put("startAtPrimaryMs", startAtPrimaryMs)
                    put("clockOffsetMs", rx.clockOffsetMs)
                    put("latencyOffsetMs", rx.latencyOffsetMs)
                    put("ts", System.currentTimeMillis())
                }
                sendPayloadToReceiver(rx, payload)
            }
        }
        return startAtPrimaryMs
    }

    fun broadcastSeekIfPrimary(positionMs: Long, isPlaying: Boolean): Long? {
        val receivers = _connectedReceivers.value
        if (receivers.isEmpty()) return null
        val seq = nextControlSeq()
        val maxRtt = receivers.maxOfOrNull { it.rttMs.coerceAtLeast(0L) } ?: 0L
        val hasInternetOnly = receivers.any { !it.isLocalLan }
        val leadTimeMs = if (isPlaying) computeScheduledLeadTimeMs(maxRtt, hasInternetOnly) else 0L
        val startAtPrimaryMs = System.currentTimeMillis() + leadTimeMs
        receivers.forEach { rx ->
            scope.launch {
                val payload = JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("controlSeq", seq)
                    put("type", "SEEK_SYNC")
                    put("positionMs", positionMs.coerceAtLeast(0L))
                    put("isPlaying", isPlaying)
                    put("startAtPrimaryMs", startAtPrimaryMs)
                    put("clockOffsetMs", rx.clockOffsetMs)
                    put("latencyOffsetMs", rx.latencyOffsetMs)
                    put("ts", System.currentTimeMillis())
                }
                sendPayloadToReceiver(rx, payload)
            }
        }
        return if (isPlaying) startAtPrimaryMs else null
    }

    fun broadcastVolumeIfPrimary(volumeRatio: Float) {
        val receivers = _connectedReceivers.value
        if (receivers.isEmpty()) return
        receivers.forEach { rx ->
            sendVolumeToReceiver(rx.nodeId, volumeRatio, rx.volumeTrim)
        }
    }

    private fun sendVolumeToReceiver(nodeId: String, volumeRatio: Float, trim: Float) {
        val rx = _connectedReceivers.value.firstOrNull { it.nodeId == nodeId } ?: return
        scope.launch {
            val payload = JSONObject().apply {
                put("msgId", UUID.randomUUID().toString())
                put("type", "VOLUME_SYNC")
                put("volumeRatio", volumeRatio.toDouble())
                put("volumeTrim", trim.toDouble())
                put("ts", System.currentTimeMillis())
            }
            sendPayloadToReceiver(rx, payload)
        }
    }

    fun broadcastStopIfPrimary() {
        val receivers = _connectedReceivers.value
        if (receivers.isEmpty()) return
        val seq = nextControlSeq()
        primaryLastSurah = null
        primaryLastDirectUrl = null
        _lastSyncLabel.value = "متوقف"
        receivers.forEach { rx ->
            scope.launch {
                val payload = JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("controlSeq", seq)
                    put("type", "STOP_SYNC")
                    put("ts", System.currentTimeMillis())
                }
                sendPayloadToReceiver(rx, payload)
            }
        }
    }

    private fun sendPayloadToReceiver(rx: ConnectedReceiverNode, payload: JSONObject) {
        val sock = primarySockets[rx.nodeId]
        if (sock != null && sock.isApproved) {
            if (!sock.send(payload)) {
                sendFirebaseSignal(rx.nodeId, payload)
            }
        } else {
            sendFirebaseSignal(rx.nodeId, payload)
        }
    }

    fun recordActiveMediaMetadata(
        reciterId: String?,
        surahNumber: String,
        title: String?,
        cardId: String?,
        directUrl: String?
    ) {
        primaryLastReciter = reciterId
        primaryLastSurah = surahNumber
        primaryLastTitle = title
        primaryLastCardId = cardId
        primaryLastDirectUrl = directUrl
    }

    fun syncCurrentPlaybackStateToNode(nodeId: String) {
        val rx = _connectedReceivers.value.firstOrNull { it.nodeId == nodeId } ?: return
        val surah = primaryLastSurah ?: return
        QuranAudioPlayer.getSyncTickSnapshot { isPlaying, isBufferingForPlay, posMs, _ ->
            if (isBufferingForPlay) return@getSyncTickSnapshot
            val seq = nextControlSeq()
            val maxRtt = rx.rttMs.coerceAtLeast(0L)
            val leadTimeMs = if (isPlaying) computeScheduledLeadTimeMs(maxRtt, !rx.isLocalLan) else 0L
            val startAtPrimaryMs = System.currentTimeMillis() + leadTimeMs
            scope.launch {
                val payload = JSONObject().apply {
                    put("msgId", UUID.randomUUID().toString())
                    put("controlSeq", seq)
                    put("type", if (isPlaying) "PLAY_SYNC" else "PAUSE_SYNC")
                    put("reciterId", primaryLastReciter ?: "")
                    put("surahNumber", surah)
                    put("title", primaryLastTitle ?: "")
                    put("cardId", primaryLastCardId ?: "")
                    put("directUrl", primaryLastDirectUrl ?: "")
                    put("positionMs", posMs.coerceAtLeast(0L))
                    put("startAtPrimaryMs", startAtPrimaryMs)
                    put("clockOffsetMs", rx.clockOffsetMs)
                    put("latencyOffsetMs", rx.latencyOffsetMs)
                    put("volumeRatio", _masterVolumeRatio.value.toDouble())
                    put("volumeTrim", rx.volumeTrim.toDouble())
                    put("ts", System.currentTimeMillis())
                }
                sendPayloadToReceiver(rx, payload)
            }
        }
    }

    @Volatile private var primaryLastReciter: String? = null
    @Volatile private var primaryLastSurah: String? = null
    @Volatile private var primaryLastTitle: String? = null
    @Volatile private var primaryLastCardId: String? = null
    @Volatile private var primaryLastDirectUrl: String? = null

    // =========================================================
    // LAN DISCOVERY (NSD + UDP BEACON)
    // =========================================================

    private fun startUdpBeacon(context: Context) {
        beaconJob?.cancel()
        beaconJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (isActive && _isHotspotActive.value) {
                    try {
                        val ip = getLocalIpv4Address() ?: ""
                        val payload = JSONObject().apply {
                            put("nodeId", myNodeId)
                            put("roomName", _roomName.value)
                            put("speakerName", BluetoothSpeakerHelper.activeSpeakerName.value ?: "سماعة الهاتف")
                            put("ip", ip)
                            put("port", activeTcpPort)
                        }.toString().toByteArray(StandardCharsets.UTF_8)

                        val packet = DatagramPacket(
                            payload,
                            payload.size,
                            InetAddress.getByName("255.255.255.255"),
                            UDP_DISCOVERY_PORT
                        )
                        socket.send(packet)
                    } catch (_: Throwable) {
                    }
                    // Refresh Firebase presence every ~12s? Every loop wait 2s and heartbeat every 6 loops.
                    delay(2200L)
                    if (System.currentTimeMillis() % 10_000L < 2400L) {
                        publishFirebaseNodePresence(context)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "UDP beacon stopped: ${t.message}")
            } finally {
                try { socket?.close() } catch (_: Throwable) {}
            }
        }
    }

    private fun startUdpListener() {
        udpListenerJob?.cancel()
        udpListenerJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(UDP_DISCOVERY_PORT))
                }
                val buf = ByteArray(1024)
                while (isActive && _isScanning.value) {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val msg = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                    val json = try { JSONObject(msg) } catch (_: Throwable) { continue }
                    val nodeId = json.optString("nodeId")
                    if (nodeId.isBlank() || nodeId == myNodeId) continue
                    val ip = json.optString("ip").ifBlank { packet.address?.hostAddress ?: "" }
                    val port = json.optInt("port", DEFAULT_TCP_PORT)
                    upsertDiscoveredNode(
                        DiscoveredHotspotNode(
                            nodeId = nodeId,
                            roomName = json.optString("roomName").ifBlank { "غرفة قرآن" },
                            speakerName = json.optString("speakerName").ifBlank { "سماعة الهاتف" },
                            ipAddress = ip,
                            port = port,
                            isLocalLan = true,
                            lastSeenMs = System.currentTimeMillis()
                        )
                    )
                }
            } catch (t: Throwable) {
                Log.d(TAG, "UDP listener stopped: ${t.message}")
            } finally {
                try { socket?.close() } catch (_: Throwable) {}
            }
        }
    }

    private fun registerNsdService(context: Context) {
        try {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            unregisterNsdService()
            val info = NsdServiceInfo().apply {
                serviceName = "QuranRoom_${myNodeId.takeLast(5)}"
                serviceType = NSD_SERVICE_TYPE
                port = activeTcpPort
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    Log.d(TAG, "NSD registered: ${serviceInfo.serviceName}")
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            nsdRegListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (t: Throwable) {
            Log.w(TAG, "NSD register failed: ${t.message}")
        }
    }

    private fun unregisterNsdService() {
        val listener = nsdRegListener ?: return
        try {
            nsdManager?.unregisterService(listener)
        } catch (_: Throwable) {}
        nsdRegListener = null
    }

    private fun startNsdDiscovery(context: Context) {
        try {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            stopNsdDiscovery()
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.contains("_quranroom")) return
                    if (service.serviceName.endsWith(myNodeId.takeLast(5))) return
                    enqueueNsdResolve(mgr, service)
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            nsdDiscoveryListener = listener
            mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (t: Throwable) {
            Log.w(TAG, "NSD discovery failed: ${t.message}")
        }
    }

    private fun enqueueNsdResolve(mgr: NsdManager, service: NsdServiceInfo) {
        synchronized(nsdResolveQueue) {
            if (nsdResolveQueue.none { it.serviceName == service.serviceName }) {
                nsdResolveQueue.addLast(service)
            }
        }
        drainNextNsdResolve(mgr)
    }

    private fun drainNextNsdResolve(mgr: NsdManager) {
        val next = synchronized(nsdResolveQueue) {
            if (isResolvingNsd || nsdResolveQueue.isEmpty()) return
            isResolvingNsd = true
            nsdResolveQueue.removeFirst()
        }
        try {
            @Suppress("DEPRECATION")
            mgr.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    isResolvingNsd = false
                    drainNextNsdResolve(mgr)
                }

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    try {
                        @Suppress("DEPRECATION")
                        val hostIp = resolved.host?.hostAddress
                        if (!hostIp.isNullOrBlank()) {
                            upsertDiscoveredNode(
                                DiscoveredHotspotNode(
                                    nodeId = resolved.serviceName,
                                    roomName = "نقطة اتصال (${hostIp.substringAfterLast('.')})",
                                    speakerName = "سماعة بلوتوث",
                                    ipAddress = hostIp,
                                    port = resolved.port,
                                    isLocalLan = true,
                                    lastSeenMs = System.currentTimeMillis()
                                )
                            )
                        }
                    } finally {
                        isResolvingNsd = false
                        drainNextNsdResolve(mgr)
                    }
                }
            })
        } catch (_: Throwable) {
            isResolvingNsd = false
            drainNextNsdResolve(mgr)
        }
    }

    private fun stopNsdDiscovery() {
        val listener = nsdDiscoveryListener ?: return
        try {
            nsdManager?.stopServiceDiscovery(listener)
        } catch (_: Throwable) {}
        nsdDiscoveryListener = null
        synchronized(nsdResolveQueue) {
            nsdResolveQueue.clear()
            isResolvingNsd = false
        }
    }

    // =========================================================
    // FIREBASE RTDB PRESENCE & SIGNALING FALLBACK (Internet)
    // =========================================================

    private fun getRtdb(): FirebaseDatabase? {
        return try {
            FirebaseDatabase.getInstance(FIREBASE_RTDB_BASE)
        } catch (_: Throwable) {
            try { FirebaseDatabase.getInstance() } catch (_: Throwable) { null }
        }
    }

    private fun publishFirebaseNodePresence(context: Context) {
        if (!_isHotspotActive.value) return
        val db = getRtdb() ?: return
        val payload = mapOf(
            "nodeId" to myNodeId,
            "roomName" to _roomName.value,
            "speakerName" to (BluetoothSpeakerHelper.activeSpeakerName.value ?: "سماعة الهاتف"),
            "ip" to (getLocalIpv4Address() ?: ""),
            "port" to activeTcpPort,
            "lastSeen" to System.currentTimeMillis()
        )
        try {
            db.getReference("multiroom_nodes").child(myNodeId).setValue(payload)
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase presence write failed: ${t.message}")
        }
    }

    private fun removeFirebaseNodePresence() {
        try {
            getRtdb()?.getReference("multiroom_nodes")?.child(myNodeId)?.removeValue()
        } catch (_: Throwable) {}
    }

    private fun listenFirebaseNodes() {
        val db = getRtdb() ?: return
        detachFirebaseNodesListener()
        val ref = db.getReference("multiroom_nodes")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val now = System.currentTimeMillis()
                for (child in snapshot.children) {
                    val nodeId = child.child("nodeId").getValue(String::class.java) ?: continue
                    if (nodeId == myNodeId) continue
                    val lastSeen = child.child("lastSeen").getValue(Long::class.java) ?: 0L
                    if (now - lastSeen > 120_000L) continue
                    val ip = child.child("ip").getValue(String::class.java) ?: ""
                    val port = (child.child("port").getValue(Long::class.java) ?: DEFAULT_TCP_PORT.toLong()).toInt()
                    val isSameSubnet = ip.isNotBlank() && isLikelySameLan(ip)
                    upsertDiscoveredNode(
                        DiscoveredHotspotNode(
                            nodeId = nodeId,
                            roomName = child.child("roomName").getValue(String::class.java) ?: "غرفة قرآن",
                            speakerName = child.child("speakerName").getValue(String::class.java) ?: "سماعة الهاتف",
                            ipAddress = ip,
                            port = port,
                            isLocalLan = isSameSubnet,
                            lastSeenMs = now
                        )
                    )
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        firebaseNodesListener = listener
        ref.addValueEventListener(listener)
    }

    private fun detachFirebaseNodesListener() {
        val listener = firebaseNodesListener ?: return
        try {
            getRtdb()?.getReference("multiroom_nodes")?.removeEventListener(listener)
        } catch (_: Throwable) {}
        firebaseNodesListener = null
    }

    private fun sendFirebaseSignal(targetNodeId: String, json: JSONObject) {
        try {
            getRtdb()?.getReference("multiroom_signal")?.child(targetNodeId)?.setValue(json.toString())
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase signal send failed: ${t.message}")
        }
    }

    private fun listenFirebaseSignal(context: Context) {
        val db = getRtdb() ?: return
        detachFirebaseSignalListener()
        val ref = db.getReference("multiroom_signal").child(myNodeId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val raw = snapshot.getValue(String::class.java) ?: return
                val json = try { JSONObject(raw) } catch (_: Throwable) { return }
                val msgId = json.optString("msgId")
                if (msgId.isNotBlank() && !processedSignalIds.add(msgId)) return
                if (processedSignalIds.size > 100) {
                    val first = processedSignalIds.iterator().next()
                    processedSignalIds.remove(first)
                }
                when (json.optString("type")) {
                    "PAIR_REQUEST" -> if (_isHotspotActive.value) {
                        val reqId = json.optString("requesterId")
                        val reqName = json.optString("requesterName").ifBlank { "الهاتف الأساسي" }
                        pendingFirebaseRequesterId = reqId
                        _incomingPairRequest.value = IncomingHotspotPairRequest(reqId, reqName, viaLan = false)
                    }
                    "PAIR_ACCEPTED" -> {
                        val nodeId = json.optString("nodeId")
                        val room = json.optString("roomName").ifBlank { "نقطة اتصال" }
                        val spk = json.optString("speakerName").ifBlank { "سماعة الهاتف" }
                        removePendingNode(nodeId)
                        val savedTrim = getSavedVolumeTrim(context, nodeId)
                        val savedLat = getSavedLatencyOffset(context, nodeId)
                        upsertConnectedReceiver(
                            ConnectedReceiverNode(
                                nodeId = nodeId,
                                roomName = room,
                                speakerName = spk,
                                ipAddress = "",
                                port = 0,
                                isLocalLan = false,
                                rttMs = 0L,
                                clockOffsetMs = 0L,
                                volumeTrim = savedTrim,
                                latencyOffsetMs = savedLat
                            )
                        )
                        onPrimaryReceiversActive(context)
                        sendVolumeToReceiver(nodeId, _masterVolumeRatio.value, savedTrim)
                        syncCurrentPlaybackStateToNode(nodeId)
                    }
                    "PAIR_REJECTED" -> {
                        val nodeId = json.optString("nodeId")
                        removePendingNode(nodeId)
                        showToast(context, "تم رفض طلب الاتصال من الجهاز الآخر")
                    }
                    "PLAY_SYNC" -> if (_isHotspotActive.value) {
                        handleRemotePlaySync(context, json)
                    }
                    "PAUSE_SYNC" -> if (_isHotspotActive.value) {
                        handleRemotePauseSync(json)
                    }
                    "RESUME_SYNC" -> if (_isHotspotActive.value) {
                        handleRemoteResumeSync(json)
                    }
                    "SEEK_SYNC" -> if (_isHotspotActive.value) {
                        handleRemoteSeekSync(json)
                    }
                    "VOLUME_SYNC" -> if (_isHotspotActive.value) {
                        handleRemoteVolumeSync(context, json)
                    }
                    "SYNC_TICK" -> if (_isHotspotActive.value) {
                        handleRemoteSyncTick(context, json)
                    }
                    "STOP_SYNC" -> if (_isHotspotActive.value) {
                        handleRemoteStopSync(json)
                    }
                    "DISCONNECT" -> {
                        val reqId = json.optString("requesterId")
                        if (_isHotspotActive.value) {
                            _connectedPrimaryName.value = null
                        } else if (reqId.isNotBlank()) {
                            removeConnectedReceiver(reqId)
                        }
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        firebaseSignalListener = listener
        ref.addValueEventListener(listener)
    }

    private fun detachFirebaseSignalListener() {
        val listener = firebaseSignalListener ?: return
        try {
            getRtdb()?.getReference("multiroom_signal")?.child(myNodeId)?.removeEventListener(listener)
        } catch (_: Throwable) {}
        firebaseSignalListener = null
    }

    // =========================================================
    // STATE HELPERS & KEEP-ALIVE
    // =========================================================

    private fun onPrimaryReceiversActive(context: Context) {
        registerPrimaryVolumeWatcher(context)
        refreshInternetSpeedEstimateAsync()
        if (pingJob?.isActive != true) startPingLoop()
        if (syncTickJob?.isActive != true) startSyncTickLoop()
    }

    fun refreshInternetSpeedEstimateAsync() {
        if (internetProbeJob?.isActive == true) return
        internetProbeJob = scope.launch {
            try {
                val start = System.currentTimeMillis()
                val url = java.net.URL("$FIREBASE_RTDB_BASE/multiroom_nodes.json?shallow=true")
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 3500
                    readTimeout = 3500
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                conn.disconnect()
                val rtt = (System.currentTimeMillis() - start).coerceIn(20L, 4000L)
                if (code in 200..499) {
                    measuredInternetRttMs = rtt
                    Log.d(TAG, "Measured Internet RTT: ${rtt}ms")
                }
            } catch (_: Throwable) {
                measuredInternetRttMs = 1500L
            }
        }
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            var tickCount = 0
            while (isActive) {
                delay(2400L)
                _connectedReceivers.value.filter { it.isLocalLan }.forEach { rx ->
                    sendPingTo(rx.nodeId)
                }
                tickCount++
                if (tickCount % 6 == 0) {
                    refreshInternetSpeedEstimateAsync()
                }
            }
        }
    }

    private fun startSyncTickLoop() {
        syncTickJob?.cancel()
        syncTickJob = scope.launch {
            while (isActive) {
                delay(1200L)
                val receivers = _connectedReceivers.value
                if (receivers.isEmpty()) continue
                val surah = primaryLastSurah ?: continue
                if (QuranAudioPlayer.isSchedulingStart()) continue
                val seqBeforeSnapshot = currentControlSeq()
                QuranAudioPlayer.getSyncTickSnapshot { isPlaying, isBufferingForPlay, posMs, _ ->
                    // Never broadcast a stale position or false pause while buffering or waiting on scheduled start
                    if (isBufferingForPlay || QuranAudioPlayer.isSchedulingStart()) return@getSyncTickSnapshot
                    if (currentControlSeq() != seqBeforeSnapshot) return@getSyncTickSnapshot
                    val primaryEpochMs = System.currentTimeMillis()
                    val volRatio = _masterVolumeRatio.value
                    val primaryBtLag = getLocalBluetoothAcousticLagMs(appContext)
                    receivers.forEach { rx ->
                        if (!rx.isLocalLan) return@forEach // Avoid flooding Firebase RTDB every 1.2s
                        scope.launch {
                            val payload = JSONObject().apply {
                                put("type", "SYNC_TICK")
                                put("controlSeq", seqBeforeSnapshot)
                                put("isPlaying", isPlaying)
                                put("positionMs", posMs)
                                put("primaryEpochMs", primaryEpochMs)
                                put("primaryBtLagMs", primaryBtLag)
                                put("clockOffsetMs", rx.clockOffsetMs)
                                put("latencyOffsetMs", rx.latencyOffsetMs)
                                put("volumeRatio", volRatio.toDouble())
                                put("volumeTrim", rx.volumeTrim.toDouble())
                                put("reciterId", primaryLastReciter ?: "")
                                put("surahNumber", surah)
                                put("title", primaryLastTitle ?: "")
                                put("cardId", primaryLastCardId ?: "")
                                put("directUrl", primaryLastDirectUrl ?: "")
                            }
                            primarySockets[rx.nodeId]?.takeIf { it.isApproved }?.send(payload)
                        }
                    }
                }
            }
        }
    }

    private fun sendPingTo(nodeId: String) {
        val sock = primarySockets[nodeId] ?: return
        val rx = _connectedReceivers.value.firstOrNull { it.nodeId == nodeId }
        val lastRtt = rx?.rttMs ?: -1L
        val clockOffset = rx?.clockOffsetMs ?: 0L
        val latOffset = rx?.latencyOffsetMs ?: 0L
        scope.launch {
            sock.send(
                JSONObject().apply {
                    put("type", "PING")
                    put("t0", System.currentTimeMillis())
                    put("lastRtt", lastRtt)
                    put("clockOffsetMs", clockOffset)
                    put("latencyOffsetMs", latOffset)
                }
            )
        }
    }

    private fun startPruneLoop() {
        pruneJob?.cancel()
        pruneJob = scope.launch {
            while (isActive && _isScanning.value) {
                delay(5000L)
                val now = System.currentTimeMillis()
                val removed = discoveredMap.entries.removeIf { (_, v) -> now - v.lastSeenMs > NODE_STALE_MS }
                if (removed) emitDiscoveredNodes()
            }
        }
    }

    private fun upsertDiscoveredNode(node: DiscoveredHotspotNode) {
        val existing = discoveredMap[node.nodeId]
        // Prefer LAN entry over Internet-only entry
        val merged = if (existing != null && existing.isLocalLan && !node.isLocalLan) {
            existing.copy(lastSeenMs = node.lastSeenMs, speakerName = node.speakerName, roomName = node.roomName)
        } else {
            node
        }
        discoveredMap[node.nodeId] = merged
        emitDiscoveredNodes()
    }

    private fun emitDiscoveredNodes() {
        _discoveredNodes.value = discoveredMap.values.sortedWith(
            compareByDescending<DiscoveredHotspotNode> { it.isLocalLan }
                .thenBy { it.roomName.lowercase() }
        )
    }

    private fun upsertConnectedReceiver(node: ConnectedReceiverNode) {
        synchronized(receiversLock) {
            val current = _connectedReceivers.value.toMutableList()
            val idx = current.indexOfFirst { it.nodeId == node.nodeId }
            if (idx >= 0) current[idx] = node else current.add(node)
            _connectedReceivers.value = current
        }
    }

    private fun updateReceiverSyncStats(nodeId: String, rttMs: Long, offsetMs: Long, speakerName: String?) {
        synchronized(receiversLock) {
            val current = _connectedReceivers.value.toMutableList()
            val idx = current.indexOfFirst { it.nodeId == nodeId }
            if (idx >= 0) {
                val prev = current[idx]
                // Gently relax old bestRttMs so Wi-Fi shifts stay tracked cleanly
                val baselineBest = if (prev.bestRttMs == Long.MAX_VALUE) rttMs else prev.bestRttMs
                val newBest = if (rttMs < baselineBest) rttMs else baselineBest + ((rttMs - baselineBest) / 16L)
                val chosenOffset = if (rttMs <= baselineBest + 12L) offsetMs else {
                    (prev.clockOffsetMs * 3L + offsetMs) / 4L
                }
                current[idx] = prev.copy(
                    rttMs = rttMs,
                    bestRttMs = newBest,
                    clockOffsetMs = chosenOffset,
                    speakerName = speakerName ?: prev.speakerName
                )
                _connectedReceivers.value = current
            }
        }
    }

    private fun removeConnectedReceiver(nodeId: String) {
        synchronized(receiversLock) {
            _connectedReceivers.value = _connectedReceivers.value.filterNot { it.nodeId == nodeId }
        }
        if (_connectedReceivers.value.isEmpty() && !_isHotspotActive.value) {
            syncTickJob?.cancel(); syncTickJob = null
            pingJob?.cancel(); pingJob = null
            appContext?.let {
                unregisterPrimaryVolumeWatcher(it)
                stopForegroundServiceSafe(it)
            }
            _role.value = MultiRoomRole.IDLE
        }
    }

    private fun acquireMulticastLock(context: Context) {
        try {
            if (multicastLock == null) {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wm?.createMulticastLock("quran_multiroom_lock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) multicastLock?.acquire()
        } catch (_: Throwable) {}
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        } catch (_: Throwable) {}
    }

    private fun getLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun isLikelySameLan(otherIp: String): Boolean {
        val myIp = getLocalIpv4Address() ?: return false
        val myPrefix = myIp.substringBeforeLast('.', "")
        val otherPrefix = otherIp.substringBeforeLast('.', "")
        return myPrefix.isNotBlank() && myPrefix == otherPrefix
    }

    private fun startForegroundServiceSafe(context: Context, statusText: String) {
        try {
            val intent = Intent(context, MultiRoomService::class.java).apply {
                putExtra(MultiRoomService.EXTRA_STATUS_TEXT, statusText)
            }
            ContextCompat.startForegroundService(context, intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to start MultiRoomService: ${t.message}")
        }
    }

    private fun stopForegroundServiceSafe(context: Context) {
        try {
            context.stopService(Intent(context, MultiRoomService::class.java))
        } catch (_: Throwable) {}
    }

    private fun showToast(context: Context, text: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }
}
