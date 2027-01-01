package com.example

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.Manifest
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.LinkOff
import com.example.ui.GooglePlayUpdateEffect
import com.example.utils.PlayStoreUpdateManager
import androidx.compose.material3.OutlinedButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.app.Activity
import com.example.data.AdManager
import com.example.data.PromoCodeManager
import com.example.data.SurahDurationManager
import com.example.ui.OneHourSessionAdDialog
import com.example.ui.GreenChallengeAdDialog
import com.example.ui.AdLoadingOverlay
import com.example.ui.ScheduleOverlapResult
import com.example.ui.SchedulePickerSection
import com.example.ui.ScheduleUtils
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.NightsStay
import com.example.ui.QrCodeDisplayDialog
import com.example.ui.QrScannerDialog
import com.example.ui.AdminPinDialog
import com.example.ui.AdminBroadcastEditorDialog
import com.example.ui.BroadcastMessageDisplayDialog
import com.example.ui.AiSupportStatusBanner
import com.example.ui.AiCustomerSupportDialog
import com.example.data.AiSupportManager
import com.example.data.AppAnnouncement
import com.example.data.FirebaseAnnouncementManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.WifiTethering
import com.example.data.MultiRoomAudioManager
import com.example.ui.ConnectToHotspotFullScreen
import com.example.ui.HotspotNodeFullScreen
import com.example.ui.IncomingHotspotApprovalOverlay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.QuranAudioPlayer
import com.example.data.AudioOutputDevice
import com.example.data.QuranCard
import com.example.data.QuranCardViewModel
import com.example.data.SyncManager
import com.example.data.MqttManager
import com.example.data.MqttService
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import com.example.ui.theme.MyApplicationTheme
import com.example.utils.PrivacyPolicyChecker
import android.net.Uri
import android.view.ViewGroup
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.media.MediaPlayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun BackgroundVideoPlayer(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var posterBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var isVideoReady by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val assetManager = context.assets
                val fileList = assetManager.list("bg_frames")?.filter { it.endsWith(".webp") }?.sorted()
                val firstFrame = fileList?.firstOrNull()
                if (firstFrame != null) {
                    val options = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    assetManager.open("bg_frames/$firstFrame").use { stream ->
                        BitmapFactory.decodeStream(stream, null, options)?.let {
                            posterBitmap = it.asImageBitmap()
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Instant lightweight poster fallback while video prepares
        if (posterBitmap != null && !isVideoReady) {
            Image(
                bitmap = posterBitmap!!,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }

        // 2. Native hardware video player on top
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply tv@{
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            try {
                                val surfaceObj = Surface(surface)
                                mediaPlayer?.release()
                                val mp = MediaPlayer().apply {
                                    setSurface(surfaceObj)
                                    val videoUri = Uri.parse("android.resource://" + ctx.packageName + "/" + R.raw.background_video)
                                    setDataSource(ctx, videoUri)
                                    isLooping = true
                                    setVolume(0f, 0f)
                                    setOnPreparedListener { player ->
                                        player.start()
                                        isVideoReady = true
                                        adjustVideoAspectRatio(this@tv, width, height, player.videoWidth, player.videoHeight)
                                    }
                                    setOnErrorListener { _, _, _ ->
                                        try {
                                            reset()
                                            val fallbackUri = Uri.parse("android.resource://" + ctx.packageName + "/" + R.raw.background_sunset)
                                            setDataSource(ctx, fallbackUri)
                                            isLooping = true
                                            setVolume(0f, 0f)
                                            setOnPreparedListener { p ->
                                                p.start()
                                                isVideoReady = true
                                                adjustVideoAspectRatio(this@tv, width, height, p.videoWidth, p.videoHeight)
                                            }
                                            prepareAsync()
                                        } catch (_: Exception) {}
                                        true
                                    }
                                    prepareAsync()
                                }
                                mediaPlayer = mp
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                            mediaPlayer?.let { mp ->
                                try {
                                    adjustVideoAspectRatio(this@tv, width, height, mp.videoWidth, mp.videoHeight)
                                } catch (_: Exception) {}
                            }
                        }

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            try {
                                mediaPlayer?.release()
                                mediaPlayer = null
                            } catch (_: Exception) {}
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                mediaPlayer?.release()
                mediaPlayer = null
            } catch (_: Exception) {}
        }
    }
}

private fun adjustVideoAspectRatio(textureView: TextureView, viewWidth: Int, viewHeight: Int, videoWidth: Int, videoHeight: Int) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val viewAspect = viewWidth.toDouble() / viewHeight
    val videoAspect = videoWidth.toDouble() / videoHeight

    var scaleX = 1.0f
    var scaleY = 1.0f

    // Center Crop to fill full screen dimensions seamlessly
    if (viewAspect > videoAspect) {
        scaleY = (viewWidth.toDouble() / videoWidth * videoHeight / viewHeight).toFloat()
    } else {
        scaleX = (viewHeight.toDouble() / videoHeight * videoWidth / viewWidth).toFloat()
    }

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, (viewWidth / 2).toFloat(), (viewHeight / 2).toFloat())
    textureView.setTransform(matrix)
}


class MainActivity : ComponentActivity() {
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Toast.makeText(this, "تم تفعيل صلاحية الإشعارات بنجاح", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "لن تتمكن من استلام إشعارات التلاوة بدون الصلاحية", Toast.LENGTH_LONG).show()
        }
    }

    private fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                controller.hide(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemUI()
        com.example.data.BillingManager.checkActivePurchases()
        PlayStoreUpdateManager.checkForUpdates(this, force = false)
        AdManager.onResume(this)
    }

    override fun onPause() {
        super.onPause()
        AdManager.onPause()
    }

    override fun onStop() {
        super.onStop()
        AdManager.onStop(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemUI()
        }
        AdManager.onWindowFocusChanged(this, hasFocus)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        enableEdgeToEdge()
        hideSystemUI()

        // Initialize AdMob, AdManager & Google Play Billing
        AdManager.onActivityCreated(this)
        AdManager.initialize(this)
        com.example.data.BillingManager.initialize(this)
        com.example.data.AdminAnalyticsManager.logAppOpen(this)

        // Start MQTT Service in background for device-to-device sync
        try {
            androidx.core.content.ContextCompat.startForegroundService(this, Intent(this, MqttService::class.java))
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Failed to start MqttService", e)
        }
        
        setContent {
            MyApplicationTheme {
                // Force Right-to-Left layout for full Arabic interface immersive experience
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    PrivacyPolicyChecker()
                    com.example.ui.GooglePlayUpdateEffect()
                    QuranAppDashboard(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }

    override fun onDestroy() {
        AdManager.onDestroy(this)
        super.onDestroy()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuranAppDashboard(
    modifier: Modifier = Modifier,
    viewModel: QuranCardViewModel = viewModel()
) {
    val cards by viewModel.uiState.collectAsState()
    val currentQueue by com.example.data.QuranAudioPlayer.currentQueue.collectAsState()
    val currentQueueIndex by com.example.data.QuranAudioPlayer.currentQueueIndex.collectAsState()
    val context = LocalContext.current
    val activity = context as? Activity

    var showAddEditDialog by remember { mutableStateOf(false) }
    var selectedCardToEdit by remember { mutableStateOf<QuranCard?>(null) }
    
    // Drag-and-drop reordering states
    var draggedItemIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    
    // Settings, subscription, multi-room, and backup dialog state
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var showLinkingDialog by remember { mutableStateOf(false) }
    var showAiSupportDialog by remember { mutableStateOf(false) }
    var showHotspotReceiverScreen by remember { mutableStateOf(false) }
    var showConnectHotspotScreen by remember { mutableStateOf(false) }

    val isHotspotModeActive by MultiRoomAudioManager.isHotspotActive.collectAsStateWithLifecycle()
    val connectedMultiRoomReceivers by MultiRoomAudioManager.connectedReceivers.collectAsStateWithLifecycle()
    val connectedPrimaryName by MultiRoomAudioManager.connectedPrimaryName.collectAsStateWithLifecycle()

    val isSubscribed by com.example.data.BillingManager.isSubscribed.collectAsStateWithLifecycle()
    val subscriptionPrice by com.example.data.BillingManager.formattedPrice.collectAsStateWithLifecycle()

    var showAdminDashboard by remember { mutableStateOf(false) }

    // Admin broadcast announcement states
    var isAdminUnlocked by remember { mutableStateOf(FirebaseAnnouncementManager.isAdminUnlocked(context)) }
    var showAdminPinDialog by remember { mutableStateOf(false) }
    var showBroadcastEditorDialog by remember { mutableStateOf(false) }
    var activeAnnouncementToShow by remember { mutableStateOf<AppAnnouncement?>(null) }

    // Listen for latest Firebase announcement in real-time while app is open
    DisposableEffect(Unit) {
        val listener = FirebaseAnnouncementManager.listenForLatestAnnouncement { announcement ->
            if (announcement != null && announcement.text.isNotBlank() && announcement.id.isNotBlank()) {
                val lastSeenId = FirebaseAnnouncementManager.getLastSeenId(context)
                if (announcement.id != lastSeenId) {
                    activeAnnouncementToShow = announcement
                }
            }
        }
        onDispose {
            FirebaseAnnouncementManager.removeListener(listener)
        }
    }
    
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Ask Firebase on app startup if there is a new announcement
        FirebaseAnnouncementManager.checkForNewAnnouncement(context) { announcement ->
            if (announcement != null && announcement.text.isNotBlank() && announcement.id.isNotBlank()) {
                val lastSeenId = FirebaseAnnouncementManager.getLastSeenId(context)
                if (announcement.id != lastSeenId) {
                    activeAnnouncementToShow = announcement
                }
            }
        }
        // Ensure sync listeners on Firebase Realtime Database are active on app startup
        SyncManager.startListening(context)
        if (SyncManager.isLinked(context)) {
            // Initialize controller to force start PlaybackService and its sync listeners
            QuranAudioPlayer.initPlayer(context)
        }
        // Initialize AI support & automatic diagnostic monitor
        AiSupportManager.init(context)
        MultiRoomAudioManager.ensureInitialized(context)
    }

    // Scheduled automatic playback checker loop
    // Triggers on the exact scheduled hour, minute (00..59), AM/PM period, and selected day(s) of the week
    // while never auto-playing immediately at the exact minute the app was launched.
    LaunchedEffect(cards) {
        val prefs = context.getSharedPreferences("quran_schedule_prefs", Context.MODE_PRIVATE)
        val startupCal = java.util.Calendar.getInstance()
        val startupHour12 = startupCal.get(java.util.Calendar.HOUR).let { if (it == 0) 12 else it }
        val startupMinute = startupCal.get(java.util.Calendar.MINUTE)
        val startupAmPm = if (startupCal.get(java.util.Calendar.AM_PM) == java.util.Calendar.AM) "صباح" else "مساء"
        val startupDayOfYear = startupCal.get(java.util.Calendar.DAY_OF_YEAR)
        val startupDayOfWeek = startupCal.get(java.util.Calendar.DAY_OF_WEEK)
        for (c in cards) {
            if (c.scheduledHour != null &&
                c.scheduledHour == startupHour12 &&
                c.scheduledMinute == startupMinute &&
                c.scheduledPeriod == startupAmPm &&
                ScheduleUtils.matchesDayOfWeek(c.scheduledDays, startupDayOfWeek)
            ) {
                val startKey = "${c.id}-$startupHour12-$startupMinute-$startupAmPm-$startupDayOfYear"
                prefs.edit().putBoolean("startup_blocked_$startKey", true).apply()
            }
        }

        while (isActive) {
            delay(10000L)
            if (cards.isNotEmpty()) {
                val calendar = java.util.Calendar.getInstance()
                val minute = calendar.get(java.util.Calendar.MINUTE)
                val rawHour = calendar.get(java.util.Calendar.HOUR)
                val hour12 = if (rawHour == 0) 12 else rawHour
                val amPm = calendar.get(java.util.Calendar.AM_PM)
                val periodStr = if (amPm == java.util.Calendar.AM) "صباح" else "مساء"
                val dayOfYear = calendar.get(java.util.Calendar.DAY_OF_YEAR)
                val dayOfWeek = calendar.get(java.util.Calendar.DAY_OF_WEEK)

                for (card in cards) {
                    if (card.scheduledHour != null &&
                        card.scheduledHour == hour12 &&
                        card.scheduledMinute == minute &&
                        card.scheduledPeriod == periodStr &&
                        ScheduleUtils.matchesDayOfWeek(card.scheduledDays, dayOfWeek)
                    ) {
                        val key = "${card.id}-$hour12-$minute-$periodStr-$dayOfYear"
                        val isBlockedStartup = prefs.getBoolean("startup_blocked_$key", false)
                        val isAlreadyPlayed = prefs.getBoolean("played_$key", false)

                        if (!isBlockedStartup && !isAlreadyPlayed) {
                            prefs.edit().putBoolean("played_$key", true).apply()
                            withContext(Dispatchers.Main) {
                                viewModel.playAudio(
                                    context,
                                    card.reciterIdentifier,
                                    card.clipboardText,
                                    card.title,
                                    card.id.toString(),
                                    card.youtubeUrl
                                )
                                Toast.makeText(context, "بدء التشغيل المجدول تلقائياً: ${card.title}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            viewModel.exportCardsToUri(context, it)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            viewModel.importCardsFromUri(context, it) { successCount ->
                if (successCount >= 0) {
                    Toast.makeText(context, "تم استيراد $successCount بطاقات بنجاح", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, "فشل الاستيراد، يرجى التأكد من صحة الملف", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    
    // Dialog/Menu state to handle actions on long-press
    var showActionMenuDialog by remember { mutableStateOf(false) }
    var selectedCardForActions by remember { mutableStateOf<QuranCard?>(null) }

    // State for sequence playback
    var currentPlayingIndex by remember { mutableStateOf(-1) }
    var activePlayingCardId by remember { mutableStateOf<String?>(null) }
    
    // Stable state references for callbacks to avoid stale closures
    val updatedCards = rememberUpdatedState(cards)
    val updatedViewModel = rememberUpdatedState(viewModel)
    val updatedCurrentPlayingIndex = rememberUpdatedState(currentPlayingIndex)

    LaunchedEffect(cards, activePlayingCardId) {
        if (activePlayingCardId != null) {
            val index = cards.indexOfFirst { it.id.toString() == activePlayingCardId }
            if (index != -1) {
                currentPlayingIndex = index
            }
        } else {
            currentPlayingIndex = -1
        }
    }

    DisposableEffect(Unit) {
        QuranAudioPlayer.onPlaybackStateChanged = { isPlaying, title, cardId ->
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                activePlayingCardId = if (isPlaying) cardId else null
                if (!isPlaying) {
                    currentPlayingIndex = -1
                } else {
                    val index = updatedCards.value.indexOfFirst { 
                        it.id.toString() == cardId || (!title.isNullOrBlank() && it.title == title)
                    }
                    if (index != -1) {
                        currentPlayingIndex = index
                        activePlayingCardId = updatedCards.value[index].id.toString()
                    }
                }
            }
        }
        
        QuranAudioPlayer.onPlaybackCompleted = {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                activePlayingCardId = null
                currentPlayingIndex = -1
            }
        }
        
        onDispose {
            QuranAudioPlayer.onPlaybackStateChanged = null
            QuranAudioPlayer.onPlaybackCompleted = null
        }
    }

    DisposableEffect(Unit) {
        // Handle UI specific sync events if needed
        val listener: (String, String?, String?) -> Unit = { type, title, cardId ->
            // Informational only: Sync events are now displayed in the top status bar via SyncManager.lastSyncEvent
        }
        
        SyncManager.addListener(listener)
        
        onDispose {
            SyncManager.removeListener(listener)
        }
    }


    if (showAdminDashboard) {
        com.example.ui.AdminDashboardScreen(
            onDismiss = { showAdminDashboard = false }
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF041A0F))
    ) {
        BackgroundVideoPlayer(modifier = Modifier.fillMaxSize())
        // Soft translucent dark spiritual green overlay for elegant readability and contrast
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.15f),
                            Color(0xFF0A2E1C).copy(alpha = 0.40f),
                            Color(0xFF020E08).copy(alpha = 0.75f)
                        )
                    )
                )
        )
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    selectedCardToEdit = null
                    if (AdManager.canAddCard(cards.size)) {
                        showAddEditDialog = true
                    } else {
                        AdManager.openGreenChallengeDialog()
                    }
                },
                containerColor = Color(0xFFD4AF37),
                contentColor = Color.Black,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .testTag("add_card_fab")
                    .padding(bottom = 16.dp, end = 16.dp)
                    .shadow(8.dp, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة بطاقة جديدة", modifier = Modifier.size(20.dp), tint = Color.Black)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "بطاقة جديدة",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .statusBarsPadding()
                .background(Color.Transparent),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Elegant Compact Header (Saves vertical space, no useless black/dark banners)
            val isSyncActive by SyncManager.isSyncActive.collectAsState()
            val lastEvent by SyncManager.lastSyncEvent.collectAsState()
            val incomingPairRequest by SyncManager.incomingPairRequest.collectAsState()
            
            if (incomingPairRequest != null) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { SyncManager.clearIncomingPairRequest() },
                    title = { Text("طلب ربط جهاز جديد") },
                    text = { Text("وصلك طلب ربط من جهاز جديد ($incomingPairRequest) - هل توافق على ربط هذا الجهاز والتحكم به عن بعد؟") },
                    confirmButton = {
                        Button(
                            onClick = {
                                SyncManager.acceptIncomingPairRequest(context)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                        ) {
                            Text("موافق")
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                SyncManager.clearIncomingPairRequest()
                            }
                        ) {
                            Text("رفض")
                        }
                    }
                )
            }
            
            // Spacer to push content down safely below the camera and status bar
            Spacer(modifier = Modifier.height(44.dp))
            
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 540.dp)
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(
                            BorderStroke(1.2.dp, Color.White.copy(alpha = 0.22f)),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable {
                            if (activity != null) {
                                AdManager.showAdForFeature(activity, "إعدادات الربط والمزامنة") {
                                    showLinkingDialog = true
                                }
                            } else {
                                showLinkingDialog = true
                            }
                        }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (isSyncActive) Color(0xFF4CAF50) else Color(0xFFF44336))
                            .border(1.5.dp, Color.White, CircleShape)
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Text(
                        text = "إعدادات الربط والتحكم",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    
                    if (lastEvent != null) {
                        Text(
                            text = lastEvent!!,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(10.dp))
                
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 70.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(
                            BorderStroke(1.2.dp, Color.White.copy(alpha = 0.22f)),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Soft circular decorative container (compact icon)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(1.2.dp, Color(0xFFD4AF37), CircleShape)
                                .clickable {
                                    if (activity != null) {
                                        AdManager.showAdForFeature(activity, "إعدادات الربط والمزامنة") {
                                            showLinkingDialog = true
                                        }
                                    } else {
                                        showLinkingDialog = true
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.LibraryBooks,
                                contentDescription = "ربط الأجهزة",
                                tint = Color(0xFFD4AF37),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مشغل القرآن الكريـم",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                letterSpacing = 0.3.sp
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = "اضغط على أي بطاقة لتشغيل وتفعيل التلاوة تلقائياً",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.7f),
                                fontWeight = FontWeight.Medium
                            )
                        }

                        // Small white Star icon button matching the Settings icon button style
                        IconButton(
                            onClick = { showSubscriptionDialog = true },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("remove_ads_star_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "إزالة الإعلانات والترقية",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        // Gear settings icon for import/export
                        IconButton(
                            onClick = { showSettingsDialog = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "الإعدادات والنسخ الاحتياطي",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Subtle active Multi-Room status pill (only visible while Hotspot or multi-room sync is active)
                if (isHotspotModeActive || connectedMultiRoomReceivers.isNotEmpty()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (isHotspotModeActive) {
                                    showHotspotReceiverScreen = true
                                } else {
                                    showConnectHotspotScreen = true
                                }
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0E3E26).copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, Color(0xFF81C784).copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = if (isHotspotModeActive) Icons.Default.WifiTethering else Icons.Default.Speaker,
                                    contentDescription = null,
                                    tint = Color(0xFF81C784),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isHotspotModeActive) {
                                        connectedPrimaryName?.let { "نقطة اتصال متصلة بـ $it" }
                                            ?: "وضع نقطة الاتصال مفعّل (جاهز للربط)"
                                    } else {
                                        "مزامنة الصوت نشطة مع ${connectedMultiRoomReceivers.size} جهاز"
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFC8E6C9),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "إدارة",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFDF7A)
                            )
                        }
                    }
                }



                // WIDE full-width section style list ("أقسام عريضة مرتبة") with static rendering
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp)
                        .weight(1f)
                ) {
                    if (cards.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.LibraryBooks,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.25f),
                                    modifier = Modifier.size(80.dp)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = stringResource(id = R.string.no_cards_yet),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(id = R.string.no_cards_desc),
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center,
                                    color = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.padding(horizontal = 24.dp)
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(86.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(
                                            BorderStroke(1.2.dp, Color(0xFFEF5350).copy(alpha = 0.5f)),
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clickable { 
                                            currentPlayingIndex = -1
                                            viewModel.stopAudio() 
                                        }
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Start
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Stop",
                                            tint = Color(0xFFEF5350),
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = "إيقاف التلاوة",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFEF5350)
                                        )
                                    }
                                }
                            }
                            items(cards.indices.toList(), key = { cards[it].id }) { index ->
                                val card = cards[index]
                                val isPlaying = activePlayingCardId == card.id.toString() || (currentPlayingIndex == index)
                                
                                val isCurrentlyDragged = draggedItemIndex == index
                                val translationY = if (isCurrentlyDragged) dragOffset else 0f
                                
                                val animatedScale = if (isCurrentlyDragged) 1.04f else 1f
                                val animatedElevation = if (isCurrentlyDragged) 14.dp else 0.dp
                                
                                val itemHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { 86.dp.toPx() }

                                QuranCardWideRowItem(
                                    card = card,
                                    isPlaying = isPlaying,
                                    onCardClick = {
                                        currentPlayingIndex = index
                                        viewModel.playAudio(context, card.reciterIdentifier, card.clipboardText, card.title, card.id.toString(), card.youtubeUrl)
                                    },
                                    onLongClick = {
                                        selectedCardForActions = card
                                        showActionMenuDialog = true
                                    },
                                    modifier = Modifier
                                        .graphicsLayer {
                                            this.translationY = translationY
                                            this.scaleX = animatedScale
                                            this.scaleY = animatedScale
                                        }
                                        .zIndex(if (isCurrentlyDragged) 10f else 1f)
                                        .shadow(animatedElevation, shape = RoundedCornerShape(16.dp))
                                        .pointerInput(index) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { _ ->
                                                    draggedItemIndex = index
                                                    dragOffset = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffset += dragAmount.y
                                                    
                                                    if (dragOffset > itemHeightPx && index < cards.size - 1) {
                                                        viewModel.moveCardDown(card)
                                                        draggedItemIndex = index + 1
                                                        dragOffset -= itemHeightPx
                                                    } else if (dragOffset < -itemHeightPx && index > 0) {
                                                        viewModel.moveCardUp(card)
                                                        draggedItemIndex = index - 1
                                                        dragOffset += itemHeightPx
                                                    }
                                                },
                                                onDragEnd = {
                                                    draggedItemIndex = null
                                                    dragOffset = 0f
                                                },
                                                onDragCancel = {
                                                    draggedItemIndex = null
                                                    dragOffset = 0f
                                                }
                                            )
                                        }
                                )
                            }
                        }
                    }

    // Add/Edit Dialog View
    if (showAddEditDialog) {
        AddEditCardDialogSimple(
            viewModel = viewModel,
            card = selectedCardToEdit,
            existingCards = cards,
            onDismiss = { showAddEditDialog = false },
            onSave = { title, surahNumber, reciter, triggerWord, scheduledHour, scheduledPeriod, scheduledMinute, scheduledDays, durationMs ->
                if (selectedCardToEdit == null) {
                    viewModel.addCard(
                        title, surahNumber, null, null, reciter, triggerWord, null,
                        scheduledHour, scheduledPeriod, scheduledMinute, scheduledDays, durationMs
                    )
                } else {
                    viewModel.updateCard(
                        selectedCardToEdit!!, title, surahNumber, null, null, reciter, triggerWord, null,
                        scheduledHour, scheduledPeriod, scheduledMinute, scheduledDays, durationMs
                    )
                }
                showAddEditDialog = false
            }
        )
    }

    // AdMob Ads & Challenge Dialogs
    val currentActivity = LocalContext.current as? Activity
    if (currentActivity != null) {
        OneHourSessionAdDialog(activity = currentActivity)
        GreenChallengeAdDialog(
            activity = currentActivity,
            onCardUnlocked = {
                selectedCardToEdit = null
                showAddEditDialog = true
            }
        )
    }
    com.example.ui.PostAdUpgradePromptDialog(
        onUpgradeClick = { showSubscriptionDialog = true }
    )
    AdLoadingOverlay()



    if (showAdminPinDialog) {
        AdminPinDialog(
            onDismiss = { showAdminPinDialog = false },
            onSuccess = {
                showAdminPinDialog = false
                isAdminUnlocked = true
                showBroadcastEditorDialog = true
            }
        )
    }

    if (showBroadcastEditorDialog) {
        AdminBroadcastEditorDialog(
            onDismiss = { showBroadcastEditorDialog = false }
        )
    }

    activeAnnouncementToShow?.let { announcement ->
        BroadcastMessageDisplayDialog(
            announcement = announcement,
            onDismiss = {
                FirebaseAnnouncementManager.markAnnouncementSeen(
                    context,
                    announcement.id,
                    announcement.timestamp
                )
                activeAnnouncementToShow = null
            }
        )
    }

    if (showLinkingDialog) {
        LinkingDialog(
            onDismiss = { showLinkingDialog = false },
            onOpenBroadcastEditor = { showBroadcastEditorDialog = true },
            isAdminUnlocked = isAdminUnlocked,
            onAdminUnlocked = { isAdminUnlocked = true },
            onOpenAdminDashboard = { showAdminDashboard = true }
        )
    }

    if (!showHotspotReceiverScreen) {
        IncomingHotspotApprovalOverlay()
    }

    if (showAiSupportDialog) {
        AiCustomerSupportDialog(
            onDismiss = { showAiSupportDialog = false }
        )
    }

    if (showSubscriptionDialog) {
        com.example.ui.SubscriptionDialog(
            onDismiss = { showSubscriptionDialog = false }
        )
    }

    // Options menu dialog for simple editing/deletion on long click/three dots click
    if (showActionMenuDialog && selectedCardForActions != null) {
        val currentCard = selectedCardForActions!!
        Dialog(
            onDismissRequest = { showActionMenuDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            ImmersiveDialogEffect()
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .widthIn(max = 380.dp)
                            .padding(vertical = 12.dp)
                            .border(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xFF0A2E1C).copy(alpha = 0.98f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Header
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "خيارات البطاقة",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFD4AF37)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = currentCard.title,
                                    fontSize = 14.sp,
                                    color = Color.White.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // 1. Edit Option
                            Button(
                                onClick = {
                                    selectedCardToEdit = currentCard
                                    showActionMenuDialog = false
                                    showAddEditDialog = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD4AF37),
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.Black)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("تعديل البطاقة", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }

                            // 2. Move Up Option
                            Button(
                                onClick = {
                                    viewModel.moveCardUp(currentCard)
                                    showActionMenuDialog = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.10f),
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("تحريك لأعلى ترتيباً", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            }

                            // 3. Move Down Option
                            Button(
                                onClick = {
                                    viewModel.moveCardDown(currentCard)
                                    showActionMenuDialog = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.10f),
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("تحريك لأسفل ترتيباً", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            }

                            // 4. Delete Option
                            Button(
                                onClick = {
                                    viewModel.deleteCard(currentCard)
                                    showActionMenuDialog = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
                                    contentColor = Color(0xFFEF5350)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFEF5350).copy(alpha = 0.35f))
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFFEF5350))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("حذف البطاقة", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Cancel button
                            Button(
                                onClick = { showActionMenuDialog = false },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.06f),
                                    contentColor = Color.White.copy(alpha = 0.8f)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
                            ) {
                                Text("إلغاء", fontWeight = FontWeight.Medium)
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
        // Full-screen Settings page (NOT a popup) with instant open/close and safe top padding
        if (showSettingsDialog) {
            BackHandler { showSettingsDialog = false }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(45f)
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
                        // Top Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showSettingsDialog = false },
                                modifier = Modifier.testTag("settings_back_button")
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
                                    text = "الإعدادات",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFD4AF37)
                                )
                                Text(
                                    text = "البث المتزامن، النسخ الاحتياطي، الدعم، والاشتراك",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "يمكنك تصدير نسختك من البطاقات والإعدادات في ملف وحفظه، أو استعادة نسخة سابقة في أي وقت:",
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.85f),
                                lineHeight = 20.sp
                            )

                            // Multi-Room Synchronized Audio Controls
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF072315),
                                border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.55f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "بث القرآن في كل الغرف (بدون تأخير)",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFFDF7A)
                                    )
                                    Button(
                                        onClick = {
                                            showSettingsDialog = false
                                            showHotspotReceiverScreen = true
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("hotspot_receiver_button"),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFD4AF37).copy(alpha = 0.22f),
                                            contentColor = Color(0xFFFFDF7A)
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.65f))
                                    ) {
                                        Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(19.dp), tint = Color(0xFFD4AF37))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("تحويل هذا الجهاز إلى نقطة اتصال", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    }
                                    val pendingMultiRoomIds by MultiRoomAudioManager.pendingConnectNodeIds.collectAsStateWithLifecycle()
                                    val hasActiveHotspots = isHotspotModeActive || connectedMultiRoomReceivers.isNotEmpty() || pendingMultiRoomIds.isNotEmpty()

                                    Button(
                                        onClick = {
                                            showSettingsDialog = false
                                            showConnectHotspotScreen = true
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("hotspot_connect_button"),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF2E7D32).copy(alpha = 0.35f),
                                            contentColor = Color(0xFFC8E6C9)
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFF81C784).copy(alpha = 0.7f))
                                    ) {
                                        Icon(Icons.Default.Speaker, contentDescription = null, modifier = Modifier.size(19.dp), tint = Color(0xFF81C784))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("توصيل بنقطة اتصال", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    }

                                    if (hasActiveHotspots) {
                                        val statusSummary = buildString {
                                            if (isHotspotModeActive) append("نقطة الاتصال مفعّلة على هذا الجهاز")
                                            if (connectedMultiRoomReceivers.isNotEmpty()) {
                                                if (isNotEmpty()) append(" • ")
                                                append("متصل بـ ${connectedMultiRoomReceivers.size} جهاز")
                                            }
                                            if (pendingMultiRoomIds.isNotEmpty()) {
                                                if (isNotEmpty()) append(" • ")
                                                append("بانتظار ${pendingMultiRoomIds.size} طلب")
                                            }
                                        }
                                        Text(
                                            text = statusSummary,
                                            fontSize = 11.5.sp,
                                            color = Color(0xFF81C784),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Button(
                                            onClick = {
                                                MultiRoomAudioManager.cancelAllHotspots(context)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("cancel_hotspots_settings_button"),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFFEF5350).copy(alpha = 0.18f),
                                                contentColor = Color(0xFFFF8A80)
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, Color(0xFFEF5350).copy(alpha = 0.65f))
                                        ) {
                                            Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(19.dp), tint = Color(0xFFEF5350))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(stringResource(R.string.settings_cancel_hotspots_button), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                        }
                                    }
                                }
                            }

                            // 1. Export Button (إصدار وتصدير النسخة)
                            Button(
                                onClick = {
                                    showSettingsDialog = false
                                    if (activity != null) {
                                        AdManager.showAdForFeature(activity, "النسخ الاحتياطي") {
                                            createDocumentLauncher.launch("quran_cards_backup.json")
                                        }
                                    } else {
                                        createDocumentLauncher.launch("quran_cards_backup.json")
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD4AF37).copy(alpha = 0.22f),
                                    contentColor = Color(0xFFD4AF37)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color(0xFFD4AF37))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("تصدير وإصدار النسخة الكاملة", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            // 2. Import Button (استعادة النسخة)
                            Button(
                                onClick = {
                                    showSettingsDialog = false
                                    if (activity != null) {
                                        AdManager.showAdForFeature(activity, "استعادة النسخة") {
                                            openDocumentLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                                        }
                                    } else {
                                        openDocumentLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.12f),
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.25f))
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("استعادة النسخة الاحتياطية", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            // 3. AI Support & Health Diagnostics Button
                            Button(
                                onClick = {
                                    try {
                                        val intent = android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse("https://t.me/Gegeeggerhddhdhhdhbot")
                                        )
                                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        android.widget.Toast.makeText(context, "تعذر فتح الرابط: ${e.localizedMessage}", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.08f),
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                            ) {
                                Icon(Icons.Default.SmartToy, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color(0xFFD4AF37))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("خدمة العملاء والمساعدة (تليجرام)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            // 4. More Apps Button (المزيد من التطبيقات)
                            Button(
                                onClick = {
                                    openMoreAppsInPlayStore(context)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("more_apps_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.08f),
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                            ) {
                                Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color(0xFFD4AF37))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("المزيد من التطبيقات", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            // 4b. Check for Google Play Updates Button (التحقق من التحديثات)
                            Button(
                                onClick = {
                                    showSettingsDialog = false
                                    PlayStoreUpdateManager.openUpdatePageManually(context)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("check_updates_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF2E7D32).copy(alpha = 0.28f),
                                    contentColor = Color(0xFFC8E6C9)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color(0xFF81C784).copy(alpha = 0.65f))
                            ) {
                                Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color(0xFF81C784))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(stringResource(R.string.settings_check_updates_button), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }

                            // 5. Voluntary Support Me Card (ادعمني بمشاهدة إعلانات)
                            val supportAdsWatched by AdManager.supportAdsWatchedCount.collectAsStateWithLifecycle()
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF072315),
                                border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.65f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Favorite,
                                                contentDescription = "ادعمني",
                                                tint = Color(0xFFD4AF37),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "ادعمني",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = Color(0xFFFFDF7A)
                                            )
                                        }
                                        if (supportAdsWatched > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF2E7D32).copy(alpha = 0.35f),
                                                border = BorderStroke(1.dp, Color(0xFF81C784))
                                            ) {
                                                Text(
                                                    text = "شاهدت $supportAdsWatched إعلان ✓",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF81C784),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "التطبيق خالٍ تماماً من الإعلانات الإجبارية. إذا أحببت دعم استمرار التطبيق وتطويره، يمكنك الضغط هنا لمشاهدة إعلانات طوعية وقتما تشاء.",
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.8f),
                                        lineHeight = 18.sp
                                    )

                                    Button(
                                        onClick = {
                                            if (activity != null) {
                                                AdManager.watchSupportAd(activity)
                                            } else {
                                                Toast.makeText(context, "تعذر تشغيل الإعلان حالياً", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("support_me_ads_button"),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFD4AF37),
                                            contentColor = Color.Black
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Favorite,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = Color.Black
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (supportAdsWatched > 0) "مشاهدة إعلان آخر لدعم التطبيق" else "ادعمني بمشاهدة إعلان",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp
                                        )
                                    }
                                }
                            }

                            // Google Play VIP Subscription & Promo Code Card
                            val isBuildAdFree = AdManager.isBuildAdFree
                            val isPromoActive by PromoCodeManager.isPromoActive.collectAsStateWithLifecycle()
                            val promoRemainingMillis by PromoCodeManager.remainingMillis.collectAsStateWithLifecycle()
                            val isAnyVipActive = isSubscribed || isBuildAdFree || isPromoActive

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isAnyVipActive) Color(0xFF072B19) else Color(0xFF0A2E1C),
                                border = BorderStroke(
                                    1.dp,
                                    if (isAnyVipActive) Color(0xFF81C784).copy(alpha = 0.5f)
                                    else Color(0xFFD4AF37).copy(alpha = 0.45f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = if (isAnyVipActive) Icons.Default.CheckCircle else Icons.Default.Star,
                                                contentDescription = null,
                                                tint = if (isAnyVipActive) Color(0xFF81C784) else Color(0xFFD4AF37),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = when {
                                                        isSubscribed || isBuildAdFree -> "اشتراك VIP نشط"
                                                        isPromoActive -> "إزالة الإعلانات بالكود"
                                                        else -> "إزالة الإعلانات (VIP)"
                                                    },
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = if (isAnyVipActive) Color(0xFF81C784) else Color.White
                                                )
                                                Text(
                                                    text = when {
                                                        isSubscribed || isBuildAdFree -> "بدون إعلانات • بطاقات غير محدودة"
                                                        isPromoActive -> "${PromoCodeManager.formatRemainingArabic(promoRemainingMillis)} • بدون إعلانات"
                                                        else -> "اشتراك شهري أو تفعيل كود الإزالة"
                                                    },
                                                    fontSize = 11.sp,
                                                    color = Color.White.copy(alpha = 0.72f)
                                                )
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isAnyVipActive) Color(0xFF2E7D32).copy(alpha = 0.3f) else Color(0xFFD4AF37).copy(alpha = 0.2f),
                                            border = BorderStroke(1.dp, if (isAnyVipActive) Color(0xFF81C784) else Color(0xFFD4AF37).copy(alpha = 0.5f))
                                        ) {
                                            Text(
                                                text = if (isAnyVipActive) "مفعّل ✓" else (subscriptionPrice ?: "2.50 د.أ / شهرياً"),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.5.sp,
                                                color = if (isAnyVipActive) Color(0xFF81C784) else Color(0xFFFFDF7A),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                showSettingsDialog = false
                                                showSubscriptionDialog = true
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFFD4AF37),
                                                contentColor = Color.Black
                                            ),
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text(
                                                text = if (isAnyVipActive) "التفاصيل" else "الاشتراك / إدخال كود",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                com.example.data.BillingManager.restorePurchases { _, msg ->
                                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.5f)),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFE082)),
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = Color(0xFFFFE082)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "استعادة المشتريات",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Close Button
                            Button(
                                onClick = { showSettingsDialog = false },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White.copy(alpha = 0.06f),
                                    contentColor = Color.White.copy(alpha = 0.85f)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
                            ) {
                                Text("إغلاق", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                        }
                    }
                }
            }
        }

        // Full-screen Multi-Room Hotspot screens (instant, NOT popups)
        if (showHotspotReceiverScreen) {
            Box(modifier = Modifier.fillMaxSize().zIndex(50f)) {
                HotspotNodeFullScreen(
                    onBack = { showHotspotReceiverScreen = false }
                )
            }
        }

        if (showConnectHotspotScreen) {
            Box(modifier = Modifier.fillMaxSize().zIndex(50f)) {
                ConnectToHotspotFullScreen(
                    onBack = { showConnectHotspotScreen = false }
                )
            }
        }

        // Full-screen Google Play Update page (auto-opens when an update is detected via package name)
        Box(modifier = Modifier.fillMaxSize().zIndex(60f)) {
            GooglePlayUpdateEffect()
        }
}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuranCardWideRowItem(
    card: QuranCard,
    isPlaying: Boolean = false,
    onCardClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isPlaying) Color(0x331B3D2A) else Color.Transparent
    val borderColor = if (isPlaying) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.18f)
    val borderWidth = if (isPlaying) 2.0.dp else 1.0.dp
    val titleColor = if (isPlaying) Color(0xFFD4AF37) else Color.White

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(86.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(
                BorderStroke(width = borderWidth, color = borderColor),
                shape = RoundedCornerShape(16.dp)
            )
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = "سحب للترتيب",
                    tint = if (isPlaying) Color(0xFFD4AF37).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                
                if (isPlaying) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.VolumeUp,
                            contentDescription = "جاري التشغيل",
                            tint = Color(0xFFD4AF37),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                }
                
                val scheduleBadge = remember(card.scheduledHour, card.scheduledMinute, card.scheduledPeriod, card.scheduledDays) {
                    ScheduleUtils.formatCardBadge(
                        card.scheduledHour,
                        card.scheduledMinute,
                        card.scheduledPeriod,
                        card.scheduledDays
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (scheduleBadge != null) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AccessTime,
                                contentDescription = "موعد التشغيل التلقائي",
                                tint = Color(0xFFFFDF7A).copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = scheduleBadge,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFFFDF7A).copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            IconButton(
                onClick = onLongClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "المزيد من الخيارات",
                    tint = if (isPlaying) Color(0xFFD4AF37).copy(alpha = 0.9f) else Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditCardDialogSimple(
    viewModel: QuranCardViewModel,
    card: QuranCard?,
    existingCards: List<QuranCard> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        surahNumber: String,
        reciter: String?,
        notificationTriggerWord: String?,
        scheduledHour: Int?,
        scheduledPeriod: String?,
        scheduledMinute: Int,
        scheduledDays: String?,
        durationMs: Long
    ) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(card?.title ?: "") }
    var selectedSurahNumber by remember { mutableStateOf(card?.clipboardText ?: "1") }
    
    val reciters by viewModel.recitersList.collectAsState()
    val surahs by viewModel.surahsList.collectAsState()
    
    var selectedReciter by remember { mutableStateOf(card?.reciterIdentifier) }
    
    val matchedReciter = remember(selectedReciter, reciters) {
        if (selectedReciter == null) null
        else {
            reciters.find { r ->
                r.identifier == selectedReciter || r.styles.any { s -> s.serverUrl == selectedReciter }
            }
        }
    }
    val tajweedStyle = remember(matchedReciter) {
        matchedReciter?.styles?.firstOrNull { it.name.contains("مجود") || it.name.contains("تجويد") }
    }
    val tilawahStyle = remember(matchedReciter) {
        matchedReciter?.styles?.firstOrNull { !it.name.contains("مجود") && !it.name.contains("تجويد") }
            ?: matchedReciter?.styles?.firstOrNull()
    }
    val hasBothStyles = tajweedStyle != null && tilawahStyle != null
    
    var expandedReciter by remember { mutableStateOf(false) }
    var expandedSurah by remember { mutableStateOf(false) }
    
    var searchReciter by remember { mutableStateOf("") }
    var searchSurah by remember { mutableStateOf("") }

    val initialTriggerWord = remember(card) {
        val raw = card?.notificationTriggerWord ?: ""
        if (raw.contains(" | ساعة ")) {
            raw.substringBefore(" | ساعة ").trim()
        } else if (raw.startsWith("ساعة ")) {
            ""
        } else {
            raw
        }
    }
    var triggerWord by remember { mutableStateOf(initialTriggerWord) }
    var expandedSettings by remember { mutableStateOf(false) }

    var expandedSchedule by remember { mutableStateOf(card?.scheduledHour != null) }
    var selectedTimePeriod by remember { mutableStateOf(card?.scheduledPeriod ?: "صباح") } // "صباح" or "مساء"
    var selectedHour by remember { mutableIntStateOf(card?.scheduledHour ?: 7) } // 1..12
    var selectedMinute by remember { mutableIntStateOf(card?.scheduledMinute ?: 0) } // 0..59
    var selectedDays by remember { mutableStateOf(ScheduleUtils.parseDays(card?.scheduledDays)) }

    var customAudioUri by remember { mutableStateOf<String?>(
        if (card?.clipboardText?.startsWith("content://") == true || card?.clipboardText?.startsWith("file://") == true) {
            card.clipboardText
        } else null
    ) }

    var measuredDurationMs by remember(card?.id) {
        mutableLongStateOf(card?.durationMs ?: 0L)
    }
    var isMeasuringDuration by remember { mutableStateOf(false) }
    var overlapAlertToShow by remember { mutableStateOf<ScheduleOverlapResult?>(null) }

    val activeSource = customAudioUri ?: selectedSurahNumber
    LaunchedEffect(selectedReciter, activeSource) {
        isMeasuringDuration = true
        val measured = SurahDurationManager.getDurationMs(
            context = context,
            reciterId = selectedReciter,
            surahOrUri = activeSource,
            youtubeUrl = card?.youtubeUrl
        )
        measuredDurationMs = measured
        isMeasuringDuration = false
    }

    val overlapResult = remember(
        expandedSchedule,
        existingCards,
        card?.id,
        selectedHour,
        selectedMinute,
        selectedTimePeriod,
        selectedDays,
        measuredDurationMs
    ) {
        if (!expandedSchedule) null
        else {
            ScheduleUtils.findScheduleOverlap(
                editingCardId = card?.id,
                candidateHour = selectedHour,
                candidateMinute = selectedMinute,
                candidatePeriod = selectedTimePeriod,
                candidateDays = ScheduleUtils.serializeDays(selectedDays),
                candidateDurationMs = measuredDurationMs,
                existingCards = existingCards
            )
        }
    }

    var imageUri by remember { mutableStateOf(card?.imageUri) }

    val pickAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                // Ignore if not supported
            }
            customAudioUri = it.toString()
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                // Ignore if not supported
            }
            imageUri = it.toString()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ImmersiveDialogEffect()
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .widthIn(max = 430.dp)
                        .heightIn(max = 620.dp)
                        .padding(vertical = 12.dp)
                        .border(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0A2E1C).copy(alpha = 0.98f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                // Dialog Title Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (card == null) "إضافة بطاقة جديدة" else "تعديل البطاقة",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD4AF37)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                            modifier = Modifier.size(28.dp).testTag("pick_audio_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "اختر ملف صوتي", tint = Color(0xFFD4AF37), modifier = Modifier.size(20.dp))
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }

                // Title Input Field
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("اسم البطاقة") },
                    placeholder = { Text("سيتم ملؤه تلقائياً أو اكتب الاسم هنا...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("title_input"),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFD4AF37),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Color(0xFFD4AF37),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    ),
                    shape = RoundedCornerShape(14.dp)
                )

                if (customAudioUri != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "تم اختيار ملف صوتي من الجهاز",
                            color = Color(0xFFD4AF37),
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    // Selection (Reciter + Surah)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                            .border(
                                1.2.dp,
                                Color.White.copy(alpha = 0.22f),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { expandedReciter = true }
                            .padding(16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = reciters.find { it.identifier == selectedReciter || it.styles.any { s -> s.serverUrl == selectedReciter } }?.name ?: "اختر القارئ",
                                color = if (selectedReciter != null) Color.White else Color.White.copy(alpha = 0.4f)
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "فتح القائمة",
                                tint = Color.White.copy(alpha = 0.6f)
                            )
                        }
                    }

                    if (hasBothStyles) {
                        var expandedStyle by remember { mutableStateOf(false) }
                        val currentStyleName = if (selectedReciter == tajweedStyle?.serverUrl) "تجويد" else "تلاوة"
                        
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                .border(
                                    1.2.dp,
                                    Color.White.copy(alpha = 0.22f),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { expandedStyle = true }
                                .padding(16.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "تلاوة: ",
                                        color = Color.White.copy(alpha = 0.6f)
                                    )
                                    Text(
                                        text = currentStyleName,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "تغيير النوع",
                                    tint = Color.White.copy(alpha = 0.6f)
                                )
                            }
                            
                            DropdownMenu(
                                expanded = expandedStyle,
                                onDismissRequest = { expandedStyle = false },
                                modifier = Modifier
                                    .background(Color(0xFF072415))
                                    .border(1.dp, Color(0xFFD4AF37).copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            ) {
                                DropdownMenuItem(
                                    text = { Text("تلاوة (مرتل)", color = Color.White) },
                                    onClick = {
                                        tilawahStyle?.let { selectedReciter = it.serverUrl }
                                        expandedStyle = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("تجويد (مجود)", color = Color.White) },
                                    onClick = {
                                        tajweedStyle?.let { selectedReciter = it.serverUrl }
                                        expandedStyle = false
                                    }
                                )
                            }
                        }
                    }

                    // Surah Selection
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                            .border(
                                1.2.dp,
                                Color.White.copy(alpha = 0.22f),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { expandedSurah = true }
                            .padding(16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = surahs.find { it.number.toString() == selectedSurahNumber }?.name ?: "اختر السورة",
                                color = if (selectedSurahNumber.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.4f)
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "فتح القائمة",
                                tint = Color.White.copy(alpha = 0.6f)
                            )
                        }
                    }
                }

                // Exact Surah / Audio Duration Readout Pill
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("surah_duration_pill"),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF061E12),
                    border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isMeasuringDuration) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color(0xFFD4AF37),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "جاري قياس مدة السورة بدقة...",
                                fontSize = 13.sp,
                                color = Color(0xFFFFDF7A),
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.AccessTime,
                                contentDescription = "مدة السورة",
                                tint = Color(0xFFD4AF37),
                                modifier = Modifier.size(18.dp)
                            )
                            val durationText = when {
                                measuredDurationMs > 0L ->
                                    "مدة السورة: ${SurahDurationManager.formatDurationExact(measuredDurationMs)}"
                                activeSource == "-1" || activeSource == "-2" ->
                                    "بث إذاعي مباشر (بدون مدة محددة)"
                                else ->
                                    "تعذر قياس المدة حالياً (تأكد من الاتصال أو التحميل)"
                            }
                            Text(
                                text = durationText,
                                fontSize = 13.sp,
                                color = if (measuredDurationMs > 0L) Color(0xFFFFDF7A) else Color.White.copy(alpha = 0.75f),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Additional Settings (Notification Trigger)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedSettings = !expandedSettings }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (expandedSettings) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                            contentDescription = null,
                            tint = Color(0xFFD4AF37),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "الإعدادات الإضافية (تشغيل عند وصول إشعار)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD4AF37)
                        )
                    }

                    if (expandedSettings) {
                        val isListenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
                        if (!isListenerEnabled) {
                            Button(
                                onClick = {
                                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                    Toast.makeText(context, "الرجاء تفعيل الصلاحية ثم العودة للتطبيق", Toast.LENGTH_LONG).show()
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f), contentColor = Color.White)
                            ) {
                                Text("تفعيل صلاحية قراءة الإشعارات", fontSize = 13.sp)
                            }
                        } else {
                            OutlinedTextField(
                                value = triggerWord,
                                onValueChange = { triggerWord = it },
                                label = { Text("كلمة مفتاحية في الإشعار") },
                                placeholder = { Text("مثال: سورة البقرة") },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color(0xFFD4AF37),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                    focusedLabelColor = Color(0xFFD4AF37),
                                    unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                                ),
                                shape = RoundedCornerShape(14.dp)
                            )
                            Text(
                                text = "سيتم تشغيل هذه التلاوة تلقائياً عندما يصل إشعار يحتوي على هذه الكلمة.",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.padding(top = 4.dp, start = 8.dp)
                            )
                        }
                    }
                }

                // Expandable Advanced Schedule Automation Feature (Exact Hour, Minute & Days of Week)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedSchedule = !expandedSchedule }
                            .padding(vertical = 8.dp)
                            .testTag("toggle_schedule_section"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (expandedSchedule) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = Color(0xFFD4AF37),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "الجدولة والتشغيل التلقائي (الساعة، الدقيقة والأيام)",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFD4AF37)
                            )
                        }
                    }

                    if (expandedSchedule) {
                        SchedulePickerSection(
                            selectedHour = selectedHour,
                            onHourChange = { selectedHour = it },
                            selectedMinute = selectedMinute,
                            onMinuteChange = { selectedMinute = it },
                            selectedPeriod = selectedTimePeriod,
                            onPeriodChange = { selectedTimePeriod = it },
                            selectedDays = selectedDays,
                            onDaysChange = { selectedDays = it },
                            candidateDurationMs = measuredDurationMs,
                            overlapResult = overlapResult
                        )
                    }
                }

                // Bottom Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Button(
                        onClick = { onDismiss() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.06f),
                            contentColor = Color.White.copy(alpha = 0.8f)
                        ),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("إلغاء", fontSize = 15.sp)
                    }

                    Button(
                        onClick = {
                            if (title.isBlank()) {
                                Toast.makeText(context, "الرجاء تعبئة العنوان", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (expandedSchedule && overlapResult != null) {
                                overlapAlertToShow = overlapResult
                                return@Button
                            }

                            val finalTrigger = triggerWord.ifBlank { null }
                            val schHour = if (expandedSchedule) selectedHour else null
                            val schPeriod = if (expandedSchedule) selectedTimePeriod else null
                            val schMinute = if (expandedSchedule) selectedMinute else 0
                            val schDays = if (expandedSchedule) ScheduleUtils.serializeDays(selectedDays) else null

                            if (customAudioUri != null) {
                                onSave(title, customAudioUri!!, selectedReciter, finalTrigger, schHour, schPeriod, schMinute, schDays, measuredDurationMs)
                            } else {
                                onSave(title, selectedSurahNumber, selectedReciter, finalTrigger, schHour, schPeriod, schMinute, schDays, measuredDurationMs)
                            }

                            if (expandedSchedule) {
                                val formattedTime = ScheduleUtils.formatTime(selectedHour, selectedMinute, selectedTimePeriod)
                                val formattedDays = ScheduleUtils.formatDaysSummary(schDays)
                                Toast.makeText(
                                    context,
                                    "تم حفظ البطاقة وجدولتها الساعة $formattedTime ($formattedDays)",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .weight(1.5f)
                            .testTag("save_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFD4AF37),
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("حفظ", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
        }
    }
    }

    overlapAlertToShow?.let { conflict ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { overlapAlertToShow = null },
            containerColor = Color(0xFF0A2E1C),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "تداخل المواعيد",
                        tint = Color(0xFFFF8A80)
                    )
                    Text(
                        text = "تحذير: يوجد تداخل في الموعد",
                        color = Color(0xFFFFCDD2),
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                val durInfo = if (conflict.existingDurationFormatted.isNotEmpty()) {
                    "\nالمدة: ${conflict.existingDurationFormatted}"
                } else ""
                Text(
                    text = "هذا الموعد يتداخل مع السورة «${conflict.conflictingCard.title}»\nوقت تشغيلها: من ${conflict.existingStartFormatted} إلى ${conflict.existingEndFormatted}$durInfo\n\nالرجاء اختيار وقت أو أيام مختلفة لتجنب التعارض.",
                    color = Color.White,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { overlapAlertToShow = null },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD4AF37),
                        contentColor = Color.Black
                    )
                ) {
                    Text("تغيير الموعد", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (expandedReciter) {
        val recitersItems = remember(reciters) {
            reciters.map { SelectionItem(it.identifier, it.name) }
        }
        FastSelectionDialog(
            title = "اختر القارئ",
            searchPlaceholder = "بحث عن قارئ...",
            items = recitersItems,
            selectedId = matchedReciter?.identifier ?: selectedReciter,
            onDismiss = { expandedReciter = false },
            onSelect = { selectedReciter = it }
        )
    }

    if (expandedSurah) {
        val surahsItems = remember(surahs) {
            surahs.map { SelectionItem(it.number.toString(), it.name) }
        }
        FastSelectionDialog(
            title = "اختر السورة",
            searchPlaceholder = "بحث عن سورة...",
            items = surahsItems,
            selectedId = selectedSurahNumber,
            onDismiss = { expandedSurah = false },
            onSelect = { selectedSurahNumber = it }
        )
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun LinkingDialog(
    onDismiss: () -> Unit,
    onOpenBroadcastEditor: () -> Unit = {},
    isAdminUnlocked: Boolean = false,
    onAdminUnlocked: () -> Unit = {},
    onOpenAdminDashboard: () -> Unit = {}
) {
    val context = LocalContext.current
    
    val deviceId = remember { SyncManager.getDeviceId(context) }
    var remoteId by remember { mutableStateOf(SyncManager.getLinkedId(context) ?: "") }
    var showQrCode by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    
    val cameraPermissionState = rememberPermissionState(android.Manifest.permission.CAMERA)
    
    if (showQrCode) {
        val currentSecret = remember {
            val repo = com.example.data.DeviceLinkRepository(context)
            repo.getSharedSecret() ?: com.example.data.CryptoHelper.generateSharedSecret().also {
                repo.setSharedSecret(it)
                com.example.data.MqttManager.setSharedSecret(it)
            }
        }
        LaunchedEffect(Unit) {
            SyncManager.startWaitingForPair()
        }
        QrCodeDisplayDialog(deviceId = deviceId, sharedSecret = currentSecret) { 
            showQrCode = false 
            SyncManager.stopWaitingForPair()
        }
    }
    
    if (showScanner) {
        QrScannerDialog(
            onQrScanned = { result ->
                // النص الممسوح يكون بصيغة "deviceId|sharedSecret"
                val parts = result.trim().split("|")
                val scannedDeviceId = parts.getOrNull(0) ?: result.trim()
                val scannedSecret = parts.getOrNull(1)

                remoteId = scannedDeviceId
                SyncManager.setLinkedId(context, scannedDeviceId, scannedSecret)
                showScanner = false
                Toast.makeText(context, "تم التعرف والربط تلقائياً: $scannedDeviceId", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showScanner = false }
        )
    }
    
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ImmersiveDialogEffect()
        val isOptimizing = remember {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                !powerManager.isIgnoringBatteryOptimizations(context.packageName)
            } else {
                false
            }
        }
        
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .widthIn(max = 430.dp)
                        .heightIn(max = 580.dp)
                        .padding(vertical = 12.dp)
                        .border(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0A2E1C).copy(alpha = 0.98f)
                ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Folder,
                            contentDescription = null,
                            tint = Color(0xFFD4AF37),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "إعدادات الربط",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD4AF37)
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }

                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Text(
                            text = "معرف جهازك الفريد (اضغط لنسخ الكود):",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    val clip = android.content.ClipData.newPlainText("Device ID", deviceId)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "تم نسخ معرف جهازك بنجاح", Toast.LENGTH_SHORT).show()
                                },
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
                        ) {
                            Text(
                                text = deviceId,
                                modifier = Modifier.padding(12.dp),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFD4AF37),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = { showQrCode = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = Color.White),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("عرض الرمز", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            
                            Button(
                                onClick = {
                                    if (cameraPermissionState.status.isGranted) {
                                        showScanner = true
                                    } else {
                                        Toast.makeText(context, "طلب إذن الكاميرا...", Toast.LENGTH_SHORT).show()
                                        cameraPermissionState.launchPermissionRequest()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32).copy(alpha = 0.25f), contentColor = Color.White),
                                border = BorderStroke(1.dp, Color(0xFF4CAF50).copy(alpha = 0.4f)),
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("مسح الرمز", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    item {
                        Text(
                            text = "أدخل معرف الجهاز الآخر للربط:",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = remoteId,
                            onValueChange = { remoteId = it },
                            placeholder = { Text("أدخل ID الشخص الآخر هنا", color = Color.White.copy(alpha = 0.4f)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFD4AF37),
                                unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedLabelColor = Color(0xFFD4AF37),
                                unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                            )
                        )
                    }

                    item {
                        Button(
                            onClick = {
                                val input = remoteId.trim()
                                if (input.lowercase() == "zaid") {
                                    Toast.makeText(context, "تم فتح لوحة التحكم الإدارية بنجاح", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                    onOpenAdminDashboard()
                                } else if (input == FirebaseAnnouncementManager.SECRET_CODE) {
                                    FirebaseAnnouncementManager.setAdminUnlocked(context, true)
                                    onAdminUnlocked()
                                    Toast.makeText(context, "تم تفعيل لوحة نشر الرسائل بنجاح", Toast.LENGTH_LONG).show()
                                    onDismiss()
                                    onOpenBroadcastEditor()
                                } else {
                                    SyncManager.setLinkedId(context, input)
                                    Toast.makeText(context, "تم حفظ الإعدادات بنجاح", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFD4AF37),
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("حفظ", fontWeight = FontWeight.Bold)
                        }
                    }

                    // يظهر زر النشر للعامة فقط إذا كتبنا الكود السري (321465)
                    if (remoteId.trim() == FirebaseAnnouncementManager.SECRET_CODE) {
                        item {
                            Button(
                                onClick = {
                                    FirebaseAnnouncementManager.setAdminUnlocked(context, true)
                                    onAdminUnlocked()
                                    onDismiss()
                                    onOpenBroadcastEditor()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD4AF37).copy(alpha = 0.22f),
                                    contentColor = Color(0xFFD4AF37)
                                ),
                                border = BorderStroke(1.2.dp, Color(0xFFD4AF37)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("linking_broadcast_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Campaign,
                                    contentDescription = null,
                                    tint = Color(0xFFD4AF37),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "نشر رسالة عامة للمستخدمين (لوحة التحكم)",
                                    color = Color(0xFFD4AF37),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    if (SyncManager.isLinked(context)) {
                        
                        if (isOptimizing) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0xFFFBC02D).copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFFFBC02D).copy(alpha = 0.4f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Info,
                                                contentDescription = null,
                                                tint = Color(0xFFFBC02D),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = "استقرار المزامنة في الخلفية",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFFBC02D)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "لضمان بقاء المزامنة نشطة واستقبل إشعارات التشغيل حتى لو كان التطبيق مغلقاً لساعات، يُنصح باستثناء التطبيق من قيود تحسين البطارية.",
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.8f),
                                            lineHeight = 18.sp,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(
                                            onClick = {
                                                try {
                                                    val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                    context.startActivity(intent)
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, "الرجاء البحث عن 'تحسين البطارية' في الإعدادات واستثناء التطبيق", Toast.LENGTH_LONG).show()
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFFFBC02D),
                                                contentColor = Color.Black
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Text("السماح بالعمل في الخلفية", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = {
                                    SyncManager.setLinkedId(context, null)
                                    remoteId = ""
                                    Toast.makeText(context, "تم إلغاء الربط", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color(0xFFEF5350)
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("إلغاء الربط الحالي")
                            }
                        }
                    }

                    item {
                        Text(
                            text = "عند تفعيل الربط، ستصلك إشعارات عند تشغيل الشخص الآخر لأي سورة من التطبيق.",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.5f),
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
}
}

data class SelectionItem(
    val id: String,
    val name: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FastSelectionDialog(
    title: String,
    searchPlaceholder: String,
    items: List<SelectionItem>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredItems = remember(searchQuery, items) {
        if (searchQuery.isBlank()) {
            items
        } else {
            items.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ImmersiveDialogEffect()
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .widthIn(max = 400.dp)
                        .fillMaxHeight(0.65f)
                        .heightIn(max = 500.dp)
                        .border(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0A2E1C).copy(alpha = 0.98f)
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD4AF37)
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Search field
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(searchPlaceholder, color = Color.White.copy(alpha = 0.5f)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFFD4AF37),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                            focusedLabelColor = Color(0xFFD4AF37),
                            unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // List
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(filteredItems) { item ->
                            val isSelected = item.id == selectedId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) Color(0xFFD4AF37).copy(alpha = 0.15f)
                                        else Color.White.copy(alpha = 0.05f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.1f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onSelect(item.id)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.name,
                                    fontSize = 16.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) Color(0xFFD4AF37) else Color.White
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.VolumeUp,
                                        contentDescription = "محدد",
                                        tint = Color(0xFFD4AF37),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (filteredItems.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "لا توجد نتائج مطابقة",
                                        color = Color.White.copy(alpha = 0.5f),
                                        fontSize = 14.sp
                                    )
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
fun ImmersiveDialogEffect() {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        if (window != null) {
            window.setWindowAnimations(0)
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setGravity(android.view.Gravity.CENTER)
            window.setLayout(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
                window.insetsController?.hide(
                    android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars()
                )
                window.insetsController?.systemBarsBehavior =
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                    or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
            }
        }
    }
}

internal const val MORE_APPS_INTENT_URI =
    "intent://play.google.com/store/search?q=pub:zaidbnihani&c=apps#Intent;scheme=https;package=com.android.vending;end"
private const val MORE_APPS_WEB_URL =
    "https://play.google.com/store/search?q=pub:zaidbnihani&c=apps"

internal fun buildMoreAppsIntent(): Intent {
    return Intent.parseUri(MORE_APPS_INTENT_URI, Intent.URI_INTENT_SCHEME).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

internal fun openMoreAppsInPlayStore(context: Context) {
    try {
        context.startActivity(buildMoreAppsIntent())
    } catch (_: android.content.ActivityNotFoundException) {
        try {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                android.net.Uri.parse(MORE_APPS_WEB_URL)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        } catch (e: Exception) {
            Toast.makeText(context, "تعذر فتح متجر التطبيقات", Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) {
        Toast.makeText(context, "تعذر فتح متجر التطبيقات: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
    }
}



