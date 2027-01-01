package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BluetoothSpeakerDevice(
    val name: String,
    val address: String,
    val isPaired: Boolean,
    val isConnected: Boolean,
    val isAudioDevice: Boolean
)

/**
 * Manages Bluetooth speaker discovery, pairing/connection triggers,
 * and active audio output reporting for Hotspot Receiver mode.
 */
object BluetoothSpeakerHelper {
    private const val TAG = "BluetoothSpeakerHelper"

    private val _speakers = MutableStateFlow<List<BluetoothSpeakerDevice>>(emptyList())
    val speakers: StateFlow<List<BluetoothSpeakerDevice>> = _speakers.asStateFlow()

    private val _activeSpeakerName = MutableStateFlow<String?>(null)
    val activeSpeakerName: StateFlow<String?> = _activeSpeakerName.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isBluetoothEnabled = MutableStateFlow(false)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _connectingAddress = MutableStateFlow<String?>(null)
    val connectingAddress: StateFlow<String?> = _connectingAddress.asStateFlow()

    private var a2dpProxy: BluetoothProfile? = null
    private var appContext: Context? = null
    private var receiverRegistered = false
    private val discoveredMap = LinkedHashMap<String, BluetoothSpeakerDevice>()
    private val connectedAddresses = mutableSetOf<String>()

    fun hasConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun getAdapter(context: Context): BluetoothAdapter? {
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter
        } catch (t: Throwable) {
            Log.w(TAG, "Bluetooth adapter lookup failed: ${t.message}")
            null
        }
    }

    fun initialize(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        registerReceiverIfNeeded(ctx)
        initA2dpProxy(ctx)
        refreshSpeakers(ctx)
    }

    private fun initA2dpProxy(context: Context) {
        if (a2dpProxy != null || !hasConnectPermission(context)) return
        val adapter = getAdapter(context) ?: return
        try {
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (profile == BluetoothProfile.A2DP) {
                        a2dpProxy = proxy
                        refreshSpeakers(context)
                    }
                }

                override fun onServiceDisconnected(profile: Int) {
                    if (profile == BluetoothProfile.A2DP) {
                        a2dpProxy = null
                        connectedAddresses.clear()
                        refreshSpeakers(context)
                    }
                }
            }, BluetoothProfile.A2DP)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to init A2DP proxy: ${t.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshSpeakers(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        updateActiveAudioOutput(ctx)

        val adapter = getAdapter(ctx)
        _isBluetoothEnabled.value = try {
            adapter?.isEnabled == true
        } catch (_: Throwable) {
            false
        }

        if (adapter == null || !hasConnectPermission(ctx)) {
            _speakers.value = emptyList()
            return
        }

        initA2dpProxy(ctx)

        val activeConnected = mutableSetOf<String>()
        val activeBtOutputNames = mutableSetOf<String>()
        try {
            a2dpProxy?.connectedDevices?.forEach { dev ->
                dev.address?.let { activeConnected.add(it) }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to query connected A2DP devices: ${t.message}")
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.forEach { info ->
                    if (info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        info.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        info.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                    ) {
                        val prod = info.productName?.toString()?.trim().orEmpty()
                        if (prod.isNotEmpty()) activeBtOutputNames.add(prod.lowercase())
                    }
                }
            }
        } catch (_: Throwable) {
        }
        connectedAddresses.clear()
        connectedAddresses.addAll(activeConnected)

        val result = LinkedHashMap<String, BluetoothSpeakerDevice>()
        try {
            val bonded = adapter.bondedDevices.orEmpty()
            for (device in bonded) {
                val addr = device.address ?: continue
                val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "جهاز بلوتوث"
                val isAudio = isAudioDevice(device)
                val isConn = activeConnected.contains(addr) ||
                    (isAudio && activeBtOutputNames.contains(name.trim().lowercase()))
                if (isConn) connectedAddresses.add(addr)
                result[addr] = BluetoothSpeakerDevice(
                    name = name,
                    address = addr,
                    isPaired = true,
                    isConnected = isConn,
                    isAudioDevice = isAudio
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error listing bonded devices: ${t.message}")
        }

        // Merge live discovered devices (prioritize audio devices)
        for ((addr, dev) in discoveredMap) {
            if (!result.containsKey(addr)) {
                result[addr] = dev.copy(isConnected = connectedAddresses.contains(addr))
            }
        }

        // Sort: connected first, then paired audio speakers, then paired others, then discovered
        val sorted = result.values.sortedWith(
            compareByDescending<BluetoothSpeakerDevice> { it.isConnected }
                .thenByDescending { it.isPaired && it.isAudioDevice }
                .thenByDescending { it.isAudioDevice }
                .thenByDescending { it.isPaired }
                .thenBy { it.name.lowercase() }
        )
        _speakers.value = sorted
        if (_activeSpeakerName.value == null) {
            _activeSpeakerName.value = sorted.firstOrNull { it.isConnected }?.name
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(context: Context) {
        val ctx = context.applicationContext
        registerReceiverIfNeeded(ctx)
        val adapter = getAdapter(ctx) ?: return
        if (!hasScanPermission(ctx) || !hasConnectPermission(ctx)) {
            refreshSpeakers(ctx)
            return
        }
        try {
            if (!adapter.isEnabled) {
                _isBluetoothEnabled.value = false
                return
            }
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            discoveredMap.clear()
            _isScanning.value = adapter.startDiscovery()
            refreshSpeakers(ctx)
        } catch (t: Throwable) {
            _isScanning.value = false
            Log.w(TAG, "Failed to start Bluetooth scan: ${t.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan(context: Context) {
        val adapter = getAdapter(context) ?: return
        if (!hasScanPermission(context)) return
        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
        } catch (_: Throwable) {
        } finally {
            _isScanning.value = false
        }
    }

    /**
     * Routes media audio directly to an already-connected Bluetooth speaker
     * without opening system Bluetooth Settings (avoids the Disconnect / Cancel popup).
     */
    fun routeAudioToSpeaker(
        context: Context,
        speaker: BluetoothSpeakerDevice,
        onResult: (Boolean, String) -> Unit
    ) {
        val ctx = context.applicationContext
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                am.mode = AudioManager.MODE_NORMAL
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching { am.clearCommunicationDevice() }
                } else {
                    @Suppress("DEPRECATION")
                    runCatching {
                        am.stopBluetoothSco()
                        am.isBluetoothScoOn = false
                        am.isSpeakerphoneOn = false
                    }
                }
            }
            _activeSpeakerName.value = speaker.name
            QuranAudioPlayer.refreshAudioRouting(ctx)
            onResult(true, "تم نقل الصوت مباشرة إلى ${speaker.name}")
        } catch (t: Throwable) {
            Log.w(TAG, "Direct audio routing failed: ${t.message}")
            onResult(false, "تعذر نقل الصوت مباشرة إلى ${speaker.name}")
        }
    }

    /**
     * Disconnects a currently connected Bluetooth speaker via A2DP profile reflection.
     * Falls back to a clear status message (and optional Settings shortcut) if restricted by the OS.
     */
    @SuppressLint("MissingPermission")
    fun disconnectSpeaker(
        context: Context,
        speaker: BluetoothSpeakerDevice,
        onResult: (Boolean, String) -> Unit
    ) {
        val ctx = context.applicationContext
        if (!hasConnectPermission(ctx)) {
            onResult(false, "يرجى منح صلاحية البلوتوث أولاً")
            return
        }
        val adapter = getAdapter(ctx)
        if (adapter == null || !adapter.isEnabled) {
            onResult(false, "البلوتوث مغلق بالفعل")
            return
        }
        try {
            val remoteDevice = adapter.getRemoteDevice(speaker.address)
            val proxy = a2dpProxy
            if (proxy != null) {
                val disconnectMethod = proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java)
                val invoked = disconnectMethod.invoke(proxy, remoteDevice) as? Boolean ?: false
                if (invoked) {
                    connectedAddresses.remove(speaker.address)
                    if (_activeSpeakerName.value == speaker.name) {
                        _activeSpeakerName.value = null
                    }
                    QuranAudioPlayer.refreshAudioRouting(ctx)
                    refreshSpeakers(ctx)
                    onResult(true, "تم فصل ${speaker.name}")
                    return
                }
            }
            openBluetoothSettings(ctx)
            onResult(false, "تم فتح إعدادات البلوتوث لفصل ${speaker.name}")
        } catch (t: Throwable) {
            Log.w(TAG, "A2DP disconnect failed: ${t.message}")
            openBluetoothSettings(ctx)
            onResult(false, "تم فتح إعدادات البلوتوث لفصل ${speaker.name}")
        } finally {
            refreshSpeakers(ctx)
        }
    }

    /**
     * Connects to a paired Bluetooth speaker using A2DP profile reflection when available.
     * If the speaker is already connected, routes audio directly without opening system settings.
     */
    @SuppressLint("MissingPermission")
    fun connectToSpeaker(context: Context, speaker: BluetoothSpeakerDevice, onResult: (Boolean, String) -> Unit) {
        val ctx = context.applicationContext
        if (speaker.isConnected || connectedAddresses.contains(speaker.address)) {
            routeAudioToSpeaker(ctx, speaker, onResult)
            return
        }
        if (!hasConnectPermission(ctx)) {
            onResult(false, "يرجى منح صلاحية البلوتوث أولاً")
            return
        }
        val adapter = getAdapter(ctx)
        if (adapter == null || !adapter.isEnabled) {
            openBluetoothSettings(ctx)
            onResult(false, "يرجى تفعيل البلوتوث ثم اختيار السماعة")
            return
        }

        _connectingAddress.value = speaker.address
        try {
            stopScan(ctx)
            val remoteDevice = adapter.getRemoteDevice(speaker.address)
            if (!speaker.isPaired) {
                val bondStarted = try {
                    remoteDevice.createBond()
                } catch (t: Throwable) {
                    Log.w(TAG, "createBond failed: ${t.message}")
                    false
                }
                if (bondStarted) {
                    onResult(true, "جاري طلب الإقران مع ${speaker.name}...")
                } else {
                    openBluetoothSettings(ctx)
                    onResult(false, "افتح إعدادات البلوتوث لإتمام إقران ${speaker.name}")
                }
                _connectingAddress.value = null
                return
            }

            val proxy = a2dpProxy
            if (proxy != null) {
                val connectedNow = runCatching {
                    proxy.connectedDevices.any { it.address == speaker.address }
                }.getOrDefault(false)
                if (connectedNow) {
                    connectedAddresses.add(speaker.address)
                    routeAudioToSpeaker(ctx, speaker, onResult)
                    return
                }
                val connectMethod = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                val invoked = connectMethod.invoke(proxy, remoteDevice) as? Boolean ?: false
                if (invoked) {
                    _activeSpeakerName.value = speaker.name
                    QuranAudioPlayer.refreshAudioRouting(ctx)
                    onResult(true, "جاري توصيل الصوت مباشرة بـ ${speaker.name}...")
                    return
                }
            }
            onResult(false, "تعذر التوصيل المباشر بـ ${speaker.name} — تأكد أنها قريبة أو استخدم زر إعدادات البلوتوث")
        } catch (t: Throwable) {
            Log.w(TAG, "A2DP connect failed: ${t.message}")
            onResult(false, "تعذر التوصيل المباشر بـ ${speaker.name}")
        } finally {
            _connectingAddress.value = null
            refreshSpeakers(ctx)
        }
    }

    fun openBluetoothSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to open Bluetooth settings: ${t.message}")
        }
    }

    fun updateActiveAudioOutput(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val btOut = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { device ->
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                _activeSpeakerName.value = btOut?.productName?.toString()?.takeIf { it.isNotBlank() }
                    ?: if (btOut != null) "سماعة بلوتوث" else null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Audio output check failed: ${t.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun isAudioDevice(device: BluetoothDevice): Boolean {
        return try {
            val major = device.bluetoothClass?.majorDeviceClass
            major == BluetoothClass.Device.Major.AUDIO_VIDEO ||
                device.bluetoothClass?.hasService(BluetoothClass.Service.AUDIO) == true ||
                device.bluetoothClass?.hasService(BluetoothClass.Service.RENDER) == true
        } catch (_: Throwable) {
            true
        }
    }

    private fun registerReceiverIfNeeded(context: Context) {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        try {
            val receiver = object : BroadcastReceiver() {
                @SuppressLint("MissingPermission")
                override fun onReceive(ctx: Context, intent: Intent) {
                    when (intent.action) {
                        BluetoothDevice.ACTION_FOUND -> {
                            val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                            } ?: return
                            val addr = device.address ?: return
                            val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                                ?: return
                            val isAudio = isAudioDevice(device)
                            if (isAudio) {
                                discoveredMap[addr] = BluetoothSpeakerDevice(
                                    name = name,
                                    address = addr,
                                    isPaired = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
                                    isConnected = connectedAddresses.contains(addr),
                                    isAudioDevice = true
                                )
                                refreshSpeakers(ctx)
                            }
                        }
                        BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                            _isScanning.value = false
                            refreshSpeakers(ctx)
                        }
                        BluetoothDevice.ACTION_ACL_CONNECTED,
                        BluetoothDevice.ACTION_ACL_DISCONNECTED,
                        BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                        BluetoothAdapter.ACTION_STATE_CHANGED -> {
                            refreshSpeakers(ctx)
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            receiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Receiver registration failed: ${t.message}")
        }
    }

    fun release() {
        val ctx = appContext ?: return
        try {
            stopScan(ctx)
            a2dpProxy?.let { proxy ->
                getAdapter(ctx)?.closeProfileProxy(BluetoothProfile.A2DP, proxy)
            }
            a2dpProxy = null
        } catch (_: Throwable) {
        }
    }
}
