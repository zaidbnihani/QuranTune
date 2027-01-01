package com.example.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsBluetooth
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BluetoothSpeakerDevice
import com.example.data.BluetoothSpeakerHelper
import com.example.data.ConnectedReceiverNode
import com.example.data.DiscoveredHotspotNode
import com.example.data.MultiRoomAudioManager

@Composable
fun HotspotNodeFullScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    BackHandler { onBack() }

    val isHotspotActive by MultiRoomAudioManager.isHotspotActive.collectAsStateWithLifecycle()
    val roomName by MultiRoomAudioManager.roomName.collectAsStateWithLifecycle()
    val incomingRequest by MultiRoomAudioManager.incomingPairRequest.collectAsStateWithLifecycle()
    val connectedPrimaryName by MultiRoomAudioManager.connectedPrimaryName.collectAsStateWithLifecycle()
    val lastSyncLabel by MultiRoomAudioManager.lastSyncLabel.collectAsStateWithLifecycle()
    val latencyMs by MultiRoomAudioManager.receiverLatencyMs.collectAsStateWithLifecycle()
    val localServerInfo by MultiRoomAudioManager.localServerInfo.collectAsStateWithLifecycle()

    val speakers by BluetoothSpeakerHelper.speakers.collectAsStateWithLifecycle()
    val activeSpeakerName by BluetoothSpeakerHelper.activeSpeakerName.collectAsStateWithLifecycle()
    val isBtScanning by BluetoothSpeakerHelper.isScanning.collectAsStateWithLifecycle()
    val isBtEnabled by BluetoothSpeakerHelper.isBluetoothEnabled.collectAsStateWithLifecycle()

    var hasBtPermission by remember { mutableStateOf(BluetoothSpeakerHelper.hasConnectPermission(context)) }
    var editingName by remember { mutableStateOf(false) }
    var customRoomInput by remember(roomName) { mutableStateOf(roomName) }
    var speakerPendingDisconnect by remember { mutableStateOf<BluetoothSpeakerDevice?>(null) }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasBtPermission = grants.values.all { it } || BluetoothSpeakerHelper.hasConnectPermission(context)
        BluetoothSpeakerHelper.initialize(context)
        BluetoothSpeakerHelper.refreshSpeakers(context)
    }

    LaunchedEffect(Unit) {
        MultiRoomAudioManager.ensureInitialized(context)
        BluetoothSpeakerHelper.initialize(context)
        BluetoothSpeakerHelper.refreshSpeakers(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !BluetoothSpeakerHelper.hasConnectPermission(context)) {
            btPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
                )
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            BluetoothSpeakerHelper.stopScan(context)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "hotspot_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val spinAngle by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing)
        ),
        label = "spin_angle"
    )

    val presetRooms = remember { listOf("غرفة المعيشة", "المجلس", "غرفة النوم", "المطبخ", "الصالون") }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF062516),
                            Color(0xFF041A0F),
                            Color(0xFF020E08)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .align(Alignment.TopCenter)
            ) {
                Spacer(modifier = Modifier.height(42.dp))
                // Full-screen Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("hotspot_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color(0xFFD4AF37)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "تحويل الجهاز لنقطة اتصال",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "اشبك سماعة بلوتوث واجعل هذا الهاتف يستقبل التلاوة متزامنة",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                    IconButton(
                        onClick = { BluetoothSpeakerHelper.openBluetoothSettings(context) },
                        modifier = Modifier.testTag("open_bt_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SettingsBluetooth,
                            contentDescription = "إعدادات البلوتوث",
                            tint = Color(0xFFD4AF37)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Incoming approval prompt
                    item(key = "incoming_req") {
                        if (incomingRequest != null) {
                            incomingRequest?.let { req ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("incoming_hotspot_request_card"),
                                    shape = RoundedCornerShape(18.dp),
                                    color = Color(0xFF143D23),
                                    border = BorderStroke(1.8.dp, Color(0xFFFFD700))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.PhoneAndroid,
                                                contentDescription = null,
                                                tint = Color(0xFFFFD700),
                                                modifier = Modifier.size(26.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = "طلب اتصال من الهاتف الأساسي",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.5.sp,
                                                    color = Color(0xFFFFDF7A)
                                                )
                                                Text(
                                                    text = "${req.requesterName} • ${if (req.viaLan) "شبكة منزلية مباشرة (سريعة)" else "عبر الإنترنت"}",
                                                    fontSize = 12.sp,
                                                    color = Color.White.copy(alpha = 0.85f)
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(
                                                onClick = { MultiRoomAudioManager.approveIncomingRequest(context) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("hotspot_approve_button"),
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Color(0xFF2E7D32),
                                                    contentColor = Color.White
                                                )
                                            ) {
                                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("موافق", fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(
                                                onClick = { MultiRoomAudioManager.rejectIncomingRequest() },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("hotspot_reject_button"),
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, Color(0xFFEF5350)),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF5350))
                                            ) {
                                                Text("رفض", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Main Hotspot Status & Power Card
                    item(key = "hotspot_status_card") {
                        val borderColor = when {
                            connectedPrimaryName != null -> Color(0xFF66BB6A)
                            isHotspotActive -> Color(0xFFD4AF37)
                            else -> Color.White.copy(alpha = 0.2f)
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF0A2E1C).copy(alpha = 0.94f),
                            border = BorderStroke(1.4.dp, borderColor)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(54.dp)
                                    ) {
                                        if (isHotspotActive) {
                                            Box(
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .scale(pulseScale)
                                                    .clip(CircleShape)
                                                    .background(
                                                        (if (connectedPrimaryName != null) Color(0xFF4CAF50) else Color(0xFFD4AF37))
                                                            .copy(alpha = 0.20f)
                                                    )
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (connectedPrimaryName != null) Color(0xFF2E7D32)
                                                    else if (isHotspotActive) Color(0xFFD4AF37).copy(alpha = 0.24f)
                                                    else Color.White.copy(alpha = 0.08f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.WifiTethering,
                                                contentDescription = null,
                                                tint = if (connectedPrimaryName != null) Color.White else Color(0xFFD4AF37),
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = when {
                                                connectedPrimaryName != null -> "متصل بـ $connectedPrimaryName"
                                                isHotspotActive -> "وضع نقطة الاتصال مفعّل"
                                                else -> "وضع نقطة الاتصال متوقف"
                                            },
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (connectedPrimaryName != null) Color(0xFF81C784) else Color.White
                                        )
                                        Text(
                                            text = when {
                                                connectedPrimaryName != null -> {
                                                    val rttText = latencyMs?.let { "تأخير ${it}ms • " } ?: ""
                                                    val syncText = lastSyncLabel?.let { "آخر سورة: $it" } ?: "جاهز للتلاوة المتزامنة"
                                                    "$rttText$syncText"
                                                }
                                                isHotspotActive -> "ظاهر الآن للهاتف الأساسي${localServerInfo?.let { " ($it)" } ?: ""}"
                                                else -> "فعّله ليظهر هذا الهاتف في شاشة التوصيل"
                                            },
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.72f)
                                        )
                                    }
                                }

                                // Toggle Hotspot Button
                                Button(
                                    onClick = {
                                        if (isHotspotActive) {
                                            MultiRoomAudioManager.stopHotspotReceiver(context)
                                        } else {
                                            MultiRoomAudioManager.startHotspotReceiver(context)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("toggle_hotspot_mode_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isHotspotActive) Color(0xFFB71C1C) else Color(0xFFD4AF37),
                                        contentColor = if (isHotspotActive) Color.White else Color.Black
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PowerSettingsNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isHotspotActive) "إيقاف وضع نقطة الاتصال" else "تشغيل وضع نقطة الاتصال الآن",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }

                                if (connectedPrimaryName != null) {
                                    OutlinedButton(
                                        onClick = { MultiRoomAudioManager.disconnectFromPrimary() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                    ) {
                                        Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("فصل الاتصال عن الهاتف الأساسي")
                                    }
                                }
                            }
                        }
                    }

                    // 3. Room Name Selector
                    item(key = "room_name_card") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "اسم هذا المكان: $roomName",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFFDF7A)
                                    )
                                    TextButton(
                                        onClick = { editingName = !editingName },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            text = if (editingName) "تم" else "تعديل",
                                            color = Color(0xFFD4AF37),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(presetRooms) { preset ->
                                        val selected = roomName == preset
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) Color(0xFFD4AF37).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.18f)
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clickable {
                                                    MultiRoomAudioManager.updateRoomName(context, preset)
                                                    customRoomInput = preset
                                                }
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            ) {
                                                Text(
                                                    text = preset,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (selected) Color(0xFFFFDF7A) else Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                                if (editingName) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = customRoomInput,
                                            onValueChange = { customRoomInput = it },
                                            label = { Text("اكتب اسم الغرفة") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = Color(0xFFD4AF37),
                                                unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                                                focusedTextColor = Color.White,
                                                unfocusedTextColor = Color.White,
                                                focusedLabelColor = Color(0xFFD4AF37),
                                                unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                                            )
                                        )
                                        Button(
                                            onClick = {
                                                MultiRoomAudioManager.updateRoomName(context, customRoomInput)
                                                editingName = false
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFFD4AF37),
                                                contentColor = Color.Black
                                            )
                                        ) {
                                            Text("حفظ", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Bluetooth Speakers Section Header
                    item(key = "bt_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Bluetooth,
                                    contentDescription = null,
                                    tint = Color(0xFFD4AF37),
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "سماعات البلوتوث",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = activeSpeakerName?.let { "المخرج الحالي: $it" } ?: "المخرج الحالي: سماعة الهاتف",
                                        fontSize = 12.sp,
                                        color = if (activeSpeakerName != null) Color(0xFF81C784) else Color.White.copy(alpha = 0.65f)
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                            (!BluetoothSpeakerHelper.hasConnectPermission(context) || !BluetoothSpeakerHelper.hasScanPermission(context))
                                        ) {
                                            btPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.BLUETOOTH_CONNECT,
                                                    Manifest.permission.BLUETOOTH_SCAN
                                                )
                                            )
                                        } else {
                                            BluetoothSpeakerHelper.startScan(context)
                                        }
                                    },
                                    modifier = Modifier.testTag("scan_bt_speakers_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "تحديث وبحث عن السماعات",
                                        tint = Color(0xFFD4AF37),
                                        modifier = if (isBtScanning) Modifier.rotate(spinAngle) else Modifier
                                    )
                                }
                            }
                        }
                    }

                    // Permission / Bluetooth Disabled card
                    if (!hasBtPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        item(key = "bt_permission_card") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF1A2F23),
                                border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.55f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "يلزم السماح بصلاحية البلوتوث لإظهار جميع سماعاتك وربطها مباشرة.",
                                        fontSize = 13.sp,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                    Button(
                                        onClick = {
                                            btPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.BLUETOOTH_CONNECT,
                                                    Manifest.permission.BLUETOOTH_SCAN
                                                )
                                            )
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFD4AF37),
                                            contentColor = Color.Black
                                        )
                                    ) {
                                        Text("منح صلاحية البلوتوث", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else if (!isBtEnabled) {
                        item(key = "bt_disabled_card") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.06f),
                                border = BorderStroke(1.dp, Color(0xFFFFB74D).copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "البلوتوث متوقف حالياً",
                                        color = Color(0xFFFFE082),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Button(
                                        onClick = { BluetoothSpeakerHelper.openBluetoothSettings(context) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFD4AF37),
                                            contentColor = Color.Black
                                        )
                                    ) {
                                        Text("تشغيل البلوتوث", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Speaker List
                    if (speakers.isEmpty()) {
                        item(key = "bt_empty") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.05f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Speaker,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.45f),
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Text(
                                        text = if (isBtScanning) "جاري البحث عن سماعات البلوتوث..." else "لا توجد سماعات مقترنة ظاهرة",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "اضغط على زر التحديث للبحث أو افتح إعدادات البلوتوث لإقران سماعة جديدة.",
                                        color = Color.White.copy(alpha = 0.68f),
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(speakers, key = { it.address }) { speaker ->
                            BluetoothSpeakerRowCard(
                                speaker = speaker,
                                modifier = Modifier,
                                onConnectClick = {
                                    if (speaker.isConnected) {
                                        speakerPendingDisconnect = speaker
                                    } else {
                                        BluetoothSpeakerHelper.connectToSpeaker(context, speaker) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                    }

                    item(key = "bt_settings_shortcut") {
                        OutlinedButton(
                            onClick = { BluetoothSpeakerHelper.openBluetoothSettings(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFDF7A))
                        ) {
                            Icon(Icons.Default.SettingsBluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("فتح إعدادات البلوتوث في النظام", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        speakerPendingDisconnect?.let { targetSpeaker ->
            AlertDialog(
                onDismissRequest = { speakerPendingDisconnect = null },
                containerColor = Color(0xFF0A2E1C),
                titleContentColor = Color(0xFFFFDF7A),
                textContentColor = Color.White,
                title = {
                    Text(
                        text = targetSpeaker.name,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    Text("هل تريد فصل هذه السماعة الآن؟")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            speakerPendingDisconnect = null
                            BluetoothSpeakerHelper.disconnectSpeaker(context, targetSpeaker) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFD32F2F),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("confirm_disconnect_bt_speaker")
                    ) {
                        Text("فصل", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { speakerPendingDisconnect = null },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("إلغاء", color = Color.White.copy(alpha = 0.8f))
                    }
                }
            )
        }
    }
}

@Composable
private fun BluetoothSpeakerRowCard(
    speaker: BluetoothSpeakerDevice,
    modifier: Modifier = Modifier,
    onConnectClick: () -> Unit
) {
    val bgColor = if (speaker.isConnected) Color(0xFF0E3E26) else Color.White.copy(alpha = 0.06f)
    val borderColor = if (speaker.isConnected) Color(0xFF66BB6A) else Color.White.copy(alpha = 0.16f)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onConnectClick() },
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(if (speaker.isConnected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (speaker.isConnected) Color(0xFF2E7D32).copy(alpha = 0.35f)
                        else Color(0xFFD4AF37).copy(alpha = 0.16f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (speaker.isConnected) Icons.Default.BluetoothConnected else Icons.Default.Speaker,
                    contentDescription = speaker.name,
                    tint = if (speaker.isConnected) Color(0xFF81C784) else Color(0xFFD4AF37),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = speaker.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        speaker.isConnected -> "متصلة • اضغط للفصل"
                        speaker.isPaired -> "مقترنة • اضغط للتوصيل"
                        else -> "قريبة • اضغط للإقران"
                    },
                    fontSize = 12.sp,
                    color = if (speaker.isConnected) Color(0xFF81C784) else Color.White.copy(alpha = 0.65f)
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (speaker.isConnected) Color(0xFFD32F2F).copy(alpha = 0.85f) else Color(0xFFD4AF37).copy(alpha = 0.2f),
                border = BorderStroke(
                    1.dp,
                    if (speaker.isConnected) Color(0xFFEF9A9A) else Color(0xFFD4AF37).copy(alpha = 0.6f)
                )
            ) {
                Text(
                    text = if (speaker.isConnected) "فصل" else "توصيل",
                    color = if (speaker.isConnected) Color.White else Color(0xFFFFDF7A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun ConnectToHotspotFullScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    BackHandler { onBack() }

    val isScanning by MultiRoomAudioManager.isScanning.collectAsStateWithLifecycle()
    val discoveredNodes by MultiRoomAudioManager.discoveredNodes.collectAsStateWithLifecycle()
    val connectedReceivers by MultiRoomAudioManager.connectedReceivers.collectAsStateWithLifecycle()
    val pendingConnectNodeIds by MultiRoomAudioManager.pendingConnectNodeIds.collectAsStateWithLifecycle()
    val masterVolume by MultiRoomAudioManager.masterVolumeRatio.collectAsStateWithLifecycle()

    var selectedNodeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showManualIp by remember { mutableStateOf(false) }
    var manualIpInput by remember { mutableStateOf("") }

    // Keep selection clean when devices connect or disappear
    LaunchedEffect(discoveredNodes, connectedReceivers, pendingConnectNodeIds) {
        val selectableIds = discoveredNodes
            .filterNot { node ->
                connectedReceivers.any { it.nodeId == node.nodeId } ||
                    pendingConnectNodeIds.contains(node.nodeId)
            }
            .map { it.nodeId }
            .toSet()
        selectedNodeIds = selectedNodeIds.intersect(selectableIds)
    }

    LaunchedEffect(Unit) {
        MultiRoomAudioManager.ensureInitialized(context)
        MultiRoomAudioManager.refreshMasterVolumeFromSystem(context)
        MultiRoomAudioManager.startDiscovery(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            MultiRoomAudioManager.stopDiscovery()
        }
    }

    val spinTransition = rememberInfiniteTransition(label = "discover_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(1400, easing = LinearEasing)),
        label = "discover_angle"
    )
    val radarScale by spinTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "radar_scale"
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF062516),
                            Color(0xFF041A0F),
                            Color(0xFF020E08)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .align(Alignment.TopCenter)
            ) {
                Spacer(modifier = Modifier.height(42.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("connect_hotspot_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color(0xFFD4AF37)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "توصيل بنقطة اتصال",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "شغّل القرآن هنا ليتزامن فوراً مع كل السماعات المتصلة بالمنزل",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                    IconButton(
                        onClick = { MultiRoomAudioManager.startDiscovery(context) },
                        modifier = Modifier.testTag("refresh_hotspot_scan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "إعادة البحث",
                            tint = Color(0xFFD4AF37),
                            modifier = if (isScanning) Modifier.rotate(spinAngle) else Modifier
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Live scanning status banner
                    item(key = "scan_banner") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF0A2E1C).copy(alpha = 0.92f),
                            border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .scale(if (isScanning) radarScale else 1f)
                                            .clip(CircleShape)
                                            .background(Color(0xFFD4AF37).copy(alpha = 0.16f))
                                    )
                                    Icon(
                                        imageVector = Icons.Default.DevicesOther,
                                        contentDescription = null,
                                        tint = Color(0xFFD4AF37),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isScanning) "جاري البحث عبر الشبكة والإنترنت..." else "اكتمل البحث",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "شغّل \"تحويل الجهاز لنقطة اتصال\" في الهاتف الثاني ليظهر هنا",
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }
                    }

                    // Connected Receivers section
                    if (connectedReceivers.isNotEmpty()) {
                        item(key = "connected_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "الأجهزة المتصلة الآن (${connectedReceivers.size})",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF81C784)
                                )
                                TextButton(
                                    onClick = { MultiRoomAudioManager.disconnectAllReceivers() },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("فصل الكل", color = Color(0xFFEF5350), fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        item(key = "master_volume_card") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("master_volume_card"),
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF0A2E1C),
                                border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = null,
                                                tint = Color(0xFFD4AF37),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "صوت موحّد لكل السماعات",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                        }
                                        Text(
                                            text = "${(masterVolume * 100).toInt()}%",
                                            color = Color(0xFFFFDF7A),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                    Slider(
                                        value = masterVolume,
                                        onValueChange = { MultiRoomAudioManager.setMasterVolume(context, it) },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = Color(0xFFD4AF37),
                                            activeTrackColor = Color(0xFFD4AF37),
                                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                                        ),
                                        modifier = Modifier.testTag("master_volume_slider")
                                    )
                                    Text(
                                        text = "اضغط أيقونة الموازنة بجانب أي جهاز لمساواة مستوى الصوت وتوقيت السماعة بين الغرف",
                                        color = Color.White.copy(alpha = 0.65f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        items(connectedReceivers, key = { "conn_${it.nodeId}" }) { rx ->
                            ConnectedReceiverCard(
                                receiver = rx,
                                modifier = Modifier,
                                onVolumeTrimChange = { newTrim ->
                                    MultiRoomAudioManager.updateReceiverVolumeTrim(context, rx.nodeId, newTrim)
                                },
                                onLatencyOffsetChange = { newOffset ->
                                    MultiRoomAudioManager.updateReceiverLatencyOffset(context, rx.nodeId, newOffset)
                                },
                                onDisconnect = { MultiRoomAudioManager.disconnectReceiver(rx.nodeId) }
                            )
                        }

                        item(key = "conn_divider") {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                        }
                    }

                    // Available Discovered Devices
                    val availableList = discoveredNodes.filterNot { node ->
                        connectedReceivers.any { it.nodeId == node.nodeId }
                    }
                    val selectableAvailable = availableList.filterNot { pendingConnectNodeIds.contains(it.nodeId) }

                    item(key = "available_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "الأجهزة المتاحة للتوصيل (${availableList.size})",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            if (selectableAvailable.size > 1) {
                                val allSelected = selectableAvailable.all { selectedNodeIds.contains(it.nodeId) }
                                TextButton(
                                    onClick = {
                                        selectedNodeIds = if (allSelected) {
                                            emptySet()
                                        } else {
                                            selectableAvailable.map { it.nodeId }.toSet()
                                        }
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("select_all_hotspots_button")
                                ) {
                                    Text(
                                        text = if (allSelected) "إلغاء التحديد" else "تحديد الكل",
                                        color = Color(0xFFFFDF7A),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    if (pendingConnectNodeIds.isNotEmpty()) {
                        item(key = "pending_cancel_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "بانتظار موافقة ${pendingConnectNodeIds.size} جهاز...",
                                    fontSize = 12.5.sp,
                                    color = Color(0xFFFFDF7A),
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(
                                    onClick = { MultiRoomAudioManager.clearPendingConnections() },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("cancel_pending_hotspots_button")
                                ) {
                                    Text(
                                        text = "إلغاء الطلبات",
                                        color = Color(0xFFEF5350),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                        }
                    }

                    if (selectedNodeIds.isNotEmpty()) {
                        item(key = "connect_selected_bar") {
                            Button(
                                onClick = {
                                    val nodesToConnect = availableList.filter { selectedNodeIds.contains(it.nodeId) }
                                    MultiRoomAudioManager.connectToNodes(context, nodesToConnect)
                                    selectedNodeIds = emptySet()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("connect_selected_hotspots_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD4AF37),
                                    contentColor = Color.Black
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WifiTethering,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = Color.Black
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "توصيل الأجهزة المحددة (${selectedNodeIds.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp
                                )
                            }
                        }
                    }

                    if (availableList.isEmpty()) {
                        item(key = "available_empty") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.05f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(30.dp),
                                        color = Color(0xFFD4AF37),
                                        strokeWidth = 2.5.dp
                                    )
                                    Text(
                                        text = "بانتظار ظهور أجهزة نقطة الاتصال...",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "تأكد أن الهاتف الثاني فاتح التطبيق ومفعّل وضع نقطة الاتصال.",
                                        color = Color.White.copy(alpha = 0.68f),
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(availableList, key = { it.nodeId }) { node ->
                            val isPending = pendingConnectNodeIds.contains(node.nodeId)
                            val isSelected = selectedNodeIds.contains(node.nodeId)
                            DiscoveredNodeCard(
                                node = node,
                                isSelected = isSelected,
                                isWaitingApproval = isPending,
                                modifier = Modifier,
                                onToggleSelect = {
                                    if (!isPending) {
                                        selectedNodeIds = if (isSelected) {
                                            selectedNodeIds - node.nodeId
                                        } else {
                                            selectedNodeIds + node.nodeId
                                        }
                                    }
                                },
                                onConnectClick = {
                                    selectedNodeIds = selectedNodeIds - node.nodeId
                                    MultiRoomAudioManager.connectToNode(context, node)
                                }
                            )
                        }
                    }

                    // Collapsible Manual IP Fallback
                    item(key = "manual_ip_card") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.05f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable { showManualIp = !showManualIp },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "اتصال مباشر برقم IP (للشبكات المقيدة)",
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Icon(
                                        imageVector = if (showManualIp) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = Color(0xFFD4AF37)
                                    )
                                }
                                if (showManualIp) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = manualIpInput,
                                            onValueChange = { manualIpInput = it },
                                            placeholder = { Text("مثال: 192.168.1.25") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = Color(0xFFD4AF37),
                                                unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                                                focusedTextColor = Color.White,
                                                unfocusedTextColor = Color.White
                                            )
                                        )
                                        Button(
                                            onClick = {
                                                if (manualIpInput.isNotBlank()) {
                                                    MultiRoomAudioManager.connectByManualIp(context, manualIpInput)
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFFD4AF37),
                                                contentColor = Color.Black
                                            )
                                        ) {
                                            Text("اتصال", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedReceiverCard(
    receiver: ConnectedReceiverNode,
    modifier: Modifier = Modifier,
    onVolumeTrimChange: (Float) -> Unit,
    onLatencyOffsetChange: (Long) -> Unit,
    onDisconnect: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0E3E26),
        border = BorderStroke(1.5.dp, Color(0xFF66BB6A))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2E7D32).copy(alpha = 0.38f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Speaker,
                        contentDescription = receiver.roomName,
                        tint = Color(0xFF81C784),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = receiver.roomName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "${receiver.speakerName} • ${if (receiver.isLocalLan) "Wi-Fi محلي • ${receiver.rttMs}ms" else "متصل عبر الإنترنت"}",
                        color = Color(0xFF81C784),
                        fontSize = 12.sp
                    )
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("tune_receiver_${receiver.nodeId}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "موازنة الصوت والتأخير",
                        tint = if (expanded) Color(0xFFFFDF7A) else Color.White.copy(alpha = 0.78f)
                    )
                }
                IconButton(
                    onClick = onDisconnect,
                    modifier = Modifier.testTag("disconnect_receiver_${receiver.nodeId}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "فصل",
                        tint = Color(0xFFEF5350)
                    )
                }
            }
            if (expanded) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "وزن علوّ السماعة",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp
                        )
                        Text(
                            text = "${(receiver.volumeTrim * 100).toInt()}%",
                            color = Color(0xFFFFDF7A),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Slider(
                        value = receiver.volumeTrim,
                        onValueChange = onVolumeTrimChange,
                        valueRange = 0.3f..1.8f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFD4AF37),
                            activeTrackColor = Color(0xFF81C784),
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "موازنة توقيت السماعة (تأخير/تقديم)",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp
                        )
                        Text(
                            text = "${if (receiver.latencyOffsetMs > 0) "+" else ""}${receiver.latencyOffsetMs}ms",
                            color = Color(0xFFFFDF7A),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Slider(
                        value = receiver.latencyOffsetMs.toFloat(),
                        onValueChange = { onLatencyOffsetChange(it.toLong()) },
                        valueRange = -300f..300f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFD4AF37),
                            activeTrackColor = Color(0xFFD4AF37),
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveredNodeCard(
    node: DiscoveredHotspotNode,
    isSelected: Boolean,
    isWaitingApproval: Boolean,
    modifier: Modifier = Modifier,
    onToggleSelect: () -> Unit,
    onConnectClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !isWaitingApproval) { onToggleSelect() }
            .testTag("hotspot_node_card_${node.nodeId}"),
        shape = RoundedCornerShape(16.dp),
        color = when {
            isWaitingApproval -> Color(0xFF173623)
            isSelected -> Color(0xFF153A26)
            else -> Color.White.copy(alpha = 0.06f)
        },
        border = BorderStroke(
            if (isSelected || isWaitingApproval) 1.6.dp else 1.2.dp,
            when {
                isWaitingApproval -> Color(0xFFFFD700)
                isSelected -> Color(0xFFD4AF37)
                else -> Color.White.copy(alpha = 0.18f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isWaitingApproval) {
                IconButton(
                    onClick = onToggleSelect,
                    modifier = Modifier.testTag("select_hotspot_${node.nodeId}")
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = if (isSelected) "إلغاء تحديد الجهاز" else "تحديد الجهاز",
                        tint = if (isSelected) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD4AF37).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (node.isLocalLan) Icons.Default.Wifi else Icons.Default.Public,
                        contentDescription = null,
                        tint = Color(0xFFD4AF37),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.roomName,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${node.speakerName} • ${if (node.isLocalLan) "شبكة محلية سريعة جداً" else "عبر الإنترنت"}",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isWaitingApproval) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color(0xFFFFDF7A),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "بانتظار الموافقة",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFDF7A)
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) Color(0xFF2E7D32) else Color(0xFFD4AF37),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onConnectClick() }
                        .testTag("connect_single_hotspot_${node.nodeId}")
                ) {
                    Text(
                        text = "توصيل",
                        color = if (isSelected) Color.White else Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

/**
 * Global overlay shown on the Secondary phone if a connection request arrives
 * while the user is browsing the main Quran screen outside the Hotspot settings page.
 */
@Composable
fun IncomingHotspotApprovalOverlay() {
    val context = LocalContext.current
    val incoming by MultiRoomAudioManager.incomingPairRequest.collectAsStateWithLifecycle()
    val req = incoming ?: return

    AlertDialog(
        onDismissRequest = { MultiRoomAudioManager.rejectIncomingRequest() },
        containerColor = Color(0xFF0A2E1C),
        titleContentColor = Color(0xFFFFDF7A),
        textContentColor = Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WifiTethering, contentDescription = null, tint = Color(0xFFD4AF37))
                Spacer(modifier = Modifier.width(8.dp))
                Text("طلب توصيل نقطة اتصال", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Text(
                "يطلب الجهاز الأساسي (${req.requesterName}) تشغيل القرآن متزامناً على سماعة هذا الجهاز. هل توافق؟",
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            Button(
                onClick = { MultiRoomAudioManager.approveIncomingRequest(context) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2E7D32),
                    contentColor = Color.White
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("موافق", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = { MultiRoomAudioManager.rejectIncomingRequest() },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("رفض", color = Color(0xFFEF5350), fontWeight = FontWeight.Bold)
            }
        }
    )
}
