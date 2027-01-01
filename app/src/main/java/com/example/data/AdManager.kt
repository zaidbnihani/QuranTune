package com.example.data

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.appodeal.ads.Appodeal
import com.appodeal.ads.InterstitialCallbacks
import com.appodeal.ads.RewardedVideoCallbacks
import com.appodeal.ads.initializing.ApdInitializationCallback
import com.appodeal.ads.initializing.ApdInitializationError
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

internal interface AdSdkGateway {
    fun setTesting(testing: Boolean)
    fun setChildDirectedTreatment(flag: Boolean)
    fun muteVideosIfCallsMuted(mute: Boolean)
    fun setTriggerOnLoadedOnPrecache(adTypes: Int, enabled: Boolean)
    fun setAutoCache(adTypes: Int, enabled: Boolean)
    fun setLogLevel(level: com.appodeal.ads.utils.Log.LogLevel)
    fun setInterstitialCallbacks(callbacks: InterstitialCallbacks)
    fun setRewardedVideoCallbacks(callbacks: RewardedVideoCallbacks)
    fun initialize(context: Context, appKey: String, adTypes: Int, callback: ApdInitializationCallback)
    fun isInitialized(adType: Int): Boolean
    fun isLoaded(adType: Int): Boolean
    fun cache(activity: Activity, adTypes: Int)
    fun show(activity: Activity, adType: Int): Boolean
    fun startTestActivity(activity: Activity)
}

internal object RealAppodealGateway : AdSdkGateway {
    override fun setTesting(testing: Boolean) = Appodeal.setTesting(testing)
    override fun setChildDirectedTreatment(flag: Boolean) = Appodeal.setChildDirectedTreatment(flag)
    override fun muteVideosIfCallsMuted(mute: Boolean) = Appodeal.muteVideosIfCallsMuted(mute)
    override fun setTriggerOnLoadedOnPrecache(adTypes: Int, enabled: Boolean) =
        Appodeal.setTriggerOnLoadedOnPrecache(adTypes, enabled)
    override fun setAutoCache(adTypes: Int, enabled: Boolean) = Appodeal.setAutoCache(adTypes, enabled)
    override fun setLogLevel(level: com.appodeal.ads.utils.Log.LogLevel) = Appodeal.setLogLevel(level)
    override fun setInterstitialCallbacks(callbacks: InterstitialCallbacks) =
        Appodeal.setInterstitialCallbacks(callbacks)
    override fun setRewardedVideoCallbacks(callbacks: RewardedVideoCallbacks) =
        Appodeal.setRewardedVideoCallbacks(callbacks)
    override fun initialize(context: Context, appKey: String, adTypes: Int, callback: ApdInitializationCallback) =
        Appodeal.initialize(context, appKey, adTypes, callback)
    override fun isInitialized(adType: Int): Boolean = Appodeal.isInitialized(adType)
    override fun isLoaded(adType: Int): Boolean = Appodeal.isLoaded(adType)
    override fun cache(activity: Activity, adTypes: Int) = Appodeal.cache(activity, adTypes)
    override fun show(activity: Activity, adType: Int): Boolean = Appodeal.show(activity, adType)
    override fun startTestActivity(activity: Activity) = Appodeal.startTestActivity(activity)
}

/**
 * AdManager powered by Appodeal Mediation SDK:
 * - Restores LONG Rewarded Video ads as Primary (Priority 1) everywhere (startup + all feature unlocks).
 * - Shows a SINGLE full-screen ad ONCE when the app opens (never repeats back-to-back).
 * - Startup: shows LONG Rewarded Video IMMEDIATELY once loaded; if Rewarded Video fails or isn't ready
 *   within 5 seconds while Interstitial is loaded, falls back to Interstitial so an ad always displays.
 * - Feature unlocks: shows LONG Rewarded Video first, falling back to Interstitial after 5s or on failure.
 * - Respects both Google Play VIP Subscriptions and active 7-day Promo Codes (PromoCodeManager).
 */
object AdManager {
    private const val TAG = "AdManager"

    @VisibleForTesting
    internal var sdkGateway: AdSdkGateway = RealAppodealGateway

    @VisibleForTesting
    internal var clockProvider: () -> Long = { System.currentTimeMillis() }

    // Appodeal Official App Key
    const val APPODEAL_APP_KEY = "ec3792bfdb150c379eeda74cf68f4ed080807f91b7094c18"

    private const val PREFS_NAME = "quran_ad_prefs"
    private const val KEY_VIP_AD_FREE = "is_vip_ad_free"
    private const val KEY_TEST_AD_MODE = "is_test_ad_mode"
    private const val KEY_EXTRA_CARD_SLOTS = "extra_card_slots"
    private const val KEY_SESSION_ACTIVE_SECONDS = "session_active_seconds"
    private const val KEY_SUPPORT_ADS_WATCHED = "support_ads_watched_count"

    const val BASE_CARD_LIMIT = 5
    const val ONE_HOUR_SECONDS = 3600L

    // Only show ads when user explicitly taps Settings -> "ادعمني" (Support Me).
    // No automatic startup/resume ads, no card limits, and no feature-unlock ad walls.
    @VisibleForTesting
    internal var voluntarySupportOnly: Boolean = true

    // Strong anti-repeat guard: prevents automatic startup ads from repeating when switching apps or mid-session
    private const val MIN_BETWEEN_AUTO_ADS_MS = 60_000L
    // Wait up to 5 seconds for LONG Rewarded Video before falling back to Interstitial if Rewarded hasn't loaded
    private const val LONG_AD_PRIORITY_WINDOW_MS = 5_000L
    // Background away threshold (2 minutes) before re-arming a single app-open ad on return
    private const val BACKGROUND_REARM_MS = 120_000L

    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var appodealInterstitialRetryJob: Job? = null
    private var appodealRewardedRetryJob: Job? = null
    private var adLoadingTimeoutJob: Job? = null
    private var startupAdWatchdogJob: Job? = null
    private var showConfirmationGuardJob: Job? = null

    private var appodealInterstitialRetryDelay = 4000L
    private var appodealRewardedRetryDelay = 4000L

    // Effective VIP Ad-Free state (Google Play subscription OR active 7-day promo code OR build flag)
    private val _isVipAdFree = MutableStateFlow(false)
    val isVipAdFree: StateFlow<Boolean> = _isVipAdFree.asStateFlow()

    // Track Google Play subscription separately so billing refreshes never override an active 7-day promo
    private var isBillingSubscribed = false

    // Permanently locked to Production Ads
    private val _isTestAdMode = MutableStateFlow(false)
    val isTestAdMode: StateFlow<Boolean> = _isTestAdMode.asStateFlow()

    // Post-Ad Upgrade Prompt state (kept disabled after automatic ads to avoid popup chaining)
    private val _showPostAdUpgradePrompt = MutableStateFlow(false)
    val showPostAdUpgradePrompt: StateFlow<Boolean> = _showPostAdUpgradePrompt.asStateFlow()

    // Extra card slots unlocked by watching ads
    private val _extraCardSlots = MutableStateFlow(0)
    val extraCardSlots: StateFlow<Int> = _extraCardSlots.asStateFlow()

    // Session active seconds (kept for UI/state compatibility; no longer interrupts listening)
    private val _sessionActiveSeconds = MutableStateFlow(0L)
    val sessionActiveSeconds: StateFlow<Long> = _sessionActiveSeconds.asStateFlow()

    // 1-Hour dialog state (kept off by default so listening is never interrupted)
    private val _showOneHourDialog = MutableStateFlow(false)
    val showOneHourDialog: StateFlow<Boolean> = _showOneHourDialog.asStateFlow()

    private val _remainingHourAds = MutableStateFlow(1)
    val remainingHourAds: StateFlow<Int> = _remainingHourAds.asStateFlow()

    // Green Challenge Ad Dialog
    private val _showGreenChallengeDialog = MutableStateFlow(false)
    val showGreenChallengeDialog: StateFlow<Boolean> = _showGreenChallengeDialog.asStateFlow()

    // Loading & feedback states
    private val _isAdLoading = MutableStateFlow(false)
    val isAdLoading: StateFlow<Boolean> = _isAdLoading.asStateFlow()

    private val _adStatusMessage = MutableStateFlow<String?>(null)
    val adStatusMessage: StateFlow<String?> = _adStatusMessage.asStateFlow()

    private val _supportAdsWatchedCount = MutableStateFlow(0)
    val supportAdsWatchedCount: StateFlow<Int> = _supportAdsWatchedCount.asStateFlow()

    // Live diagnostics for Admin Dashboard only
    private val _adDiagnosticStatus = MutableStateFlow("جاري التهيئة...")
    val adDiagnosticStatus: StateFlow<String> = _adDiagnosticStatus.asStateFlow()

    private var isShowingFullScreenAd = false
    private var lastAutoAdShownTimestamp = 0L
    private var lastAutoAdClosedTimestamp = 0L
    private var startupArmTimestamp = 0L
    private var hasShownStartupAd = false
    private var hasActuallyShownStartupAd = false
    private var wantStartupAdOnLoad = false
    private var startupShowAttempts = 0
    private var startedActivityCount = 0
    private var appBackgroundedTimestamp = 0L

    // Appodeal Mediation State
    @Volatile private var isAppodealInitialized = false
    @Volatile private var isAppodealInitInProgress = false
    private var initAppodealStartMs = 0L
    private var lastAppodealInitNotice: String? = null
    private var lastAdEventNote: String = "بدء التشغيل"
    private var interstitialFailedCount = 0
    private var rewardedFailedCount = 0
    private var rewardedFailedThisLaunch = false
    private var interstitialNeedsManualRetry = false
    private var rewardedNeedsManualRetry = false
    private var lastInterstitialCacheRequestMs = 0L
    private var lastRewardedCacheRequestMs = 0L
    private var appodealRewardEarned = false
    private var pendingAppodealRewardCallback: (() -> Unit)? = null
    private var pendingAppodealRewardDoneCallback: ((Boolean) -> Unit)? = null
    private var pendingAppodealInterstitialDoneCallback: (() -> Unit)? = null
    private val pendingAppodealReadyListeners = mutableListOf<() -> Unit>()

    private var isInitialized = false
    private var isAppInForeground = false
    private var isActivityResumed = false
    private var currentForegroundActivity: Activity? = null
    private var currentAdActivityRef: WeakReference<Activity>? = null
    private var appContextRef: Context? = null
    private var isNetworkRegistered = false
    private var isLifecycleTrackerRegistered = false

    private fun updateDiagnostics(eventNote: String? = null) {
        if (eventNote != null) {
            lastAdEventNote = eventNote
        }
        val interLoaded = try { sdkGateway.isLoaded(Appodeal.INTERSTITIAL) } catch (_: Throwable) { false }
        val rewardLoaded = try { sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO) } catch (_: Throwable) { false }
        val initLabel = when {
            isAppodealInitialized -> "مُهيأ ✓"
            isAppodealInitInProgress -> "جاري التهيئة..."
            else -> "غير مهيأ"
        }
        val vipLabel = if (_isVipAdFree.value) "متوقفة (VIP/كود مفعّل)" else "مفعّلة ✓"
        val interLabel = if (interLoaded) "جاهز ✓" else "تحميل (محاولات فاشلة: $interstitialFailedCount)"
        val rewardLabel = if (rewardLoaded) "جاهز ✓" else "تحميل (محاولات فاشلة: $rewardedFailedCount)"
        val initNotice = lastAppodealInitNotice?.take(120)
        val lines = buildString {
            append("حالة الإعلانات: $vipLabel\n")
            append("Appodeal: $initLabel\n")
            append("الإعلان القصير: $interLabel\n")
            append("الإعلان الطويل: $rewardLabel\n")
            append("آخر حدث: $lastAdEventNote")
            if (!initNotice.isNullOrBlank()) {
                append("\nملاحظة التهيئة: $initNotice")
            }
        }
        _adDiagnosticStatus.value = lines
    }

    val isBuildAdFree: Boolean
        get() = try {
            BuildConfig.IS_DEFAULT_AD_FREE
        } catch (_: Exception) {
            false
        }

    private fun isKeyguardLocked(context: Context): Boolean {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isKeyguardLocked == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun hasAnyAppodealAdLoaded(): Boolean {
        return try {
            sdkGateway.isLoaded(Appodeal.INTERSTITIAL) || sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)
        } catch (_: Throwable) {
            false
        }
    }

    private fun canShowAutomaticStartupAd(): Boolean {
        if (voluntarySupportOnly) {
            return false
        }
        if (_isVipAdFree.value || isShowingFullScreenAd || hasShownStartupAd || hasActuallyShownStartupAd || !wantStartupAdOnLoad) {
            return false
        }
        val now = clockProvider()
        if (lastAutoAdClosedTimestamp > 0L && (now - lastAutoAdClosedTimestamp) < MIN_BETWEEN_AUTO_ADS_MS) {
            return false
        }
        if (lastAutoAdShownTimestamp > 0L && (now - lastAutoAdShownTimestamp) < MIN_BETWEEN_AUTO_ADS_MS) {
            return false
        }
        return true
    }

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        appContextRef = appContext
        if (context is Activity) {
            currentForegroundActivity = context
            isAppInForeground = true
        }

        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Check Google Play subscription + 7-day promo code
        isBillingSubscribed = appContext.getSharedPreferences("quran_billing_prefs", Context.MODE_PRIVATE)
            .getBoolean("is_monthly_subscribed_ad_free", false)
        refreshVipStatus(appContext)

        // Verify promo code expiry against trusted server time in background
        scope.launch {
            PromoCodeManager.verifyWithServerTime(appContext)
        }

        // Permanently locked to Production Ads
        _isTestAdMode.value = false
        prefs?.edit()?.putBoolean(KEY_TEST_AD_MODE, false)?.apply()

        val savedSlots = prefs?.getInt(KEY_EXTRA_CARD_SLOTS, 0) ?: 0
        _extraCardSlots.value = savedSlots

        val savedSessionSeconds = prefs?.getLong(KEY_SESSION_ACTIVE_SECONDS, 0L) ?: 0L
        _sessionActiveSeconds.value = savedSessionSeconds

        _supportAdsWatchedCount.value = prefs?.getInt(KEY_SUPPORT_ADS_WATCHED, 0) ?: 0

        registerActivityLifecycleTracker(appContext)

        if (!isInitialized) {
            isInitialized = true
            armSingleStartupAd(resetCooldown = true)

            if (!_isVipAdFree.value || voluntarySupportOnly) {
                initAppodeal(currentForegroundActivity ?: appContext)
                cacheAppodealAds()
                if (!voluntarySupportOnly) {
                    startSingleStartupAdWatchdog()
                }
            }

            registerNetworkCallback(appContext)
        } else if (!_isVipAdFree.value && canShowAutomaticStartupAd()) {
            cacheAppodealAds()
            startSingleStartupAdWatchdog()
        }
    }

    private fun armSingleStartupAd(resetCooldown: Boolean = false) {
        hasShownStartupAd = false
        hasActuallyShownStartupAd = false
        rewardedFailedThisLaunch = false
        startupShowAttempts = 0
        wantStartupAdOnLoad = true
        startupArmTimestamp = clockProvider()
        if (resetCooldown) {
            lastAutoAdShownTimestamp = 0L
            lastAutoAdClosedTimestamp = 0L
        }
    }

    /**
     * Recomputes effective VIP Ad-Free state from:
     * 1. Build flag
     * 2. Google Play active subscription
     * 3. Active 7-day promo code (PromoCodeManager)
     */
    fun refreshVipStatus(context: Context? = appContextRef) {
        val ctx = context?.applicationContext ?: appContextRef
        val isPromoActive = if (ctx != null) PromoCodeManager.refreshLocalStatus(ctx) else false
        val effectiveVip = isBuildAdFree || isBillingSubscribed || isPromoActive

        _isVipAdFree.value = effectiveVip
        prefs?.edit()?.putBoolean(KEY_VIP_AD_FREE, effectiveVip)?.apply()

        if (effectiveVip) {
            startupAdWatchdogJob?.cancel()
            wantStartupAdOnLoad = false
            _showOneHourDialog.value = false
            _showGreenChallengeDialog.value = false
            _showPostAdUpgradePrompt.value = false
            _adStatusMessage.value = null
        } else if (ctx != null && !isAppodealInitialized && !isAppodealInitInProgress) {
            initAppodeal(currentForegroundActivity ?: ctx)
        }
    }

    private fun cacheAppodealAds(force: Boolean = false) {
        if (!voluntarySupportOnly && _isVipAdFree.value) return
        val ctx = currentForegroundActivity ?: appContextRef ?: return
        if (!isAppodealInitialized && !isAppodealInitInProgress) {
            initAppodeal(ctx)
            return
        }
        val act = currentForegroundActivity ?: return
        if (act.isFinishing || act.isDestroyed || !isNetworkAvailable(act)) return

        val now = clockProvider()
        // Allow retry once overall init finished, per-type init finished, OR >= 12s elapsed since init began
        // (prevents one slow adapter from permanently stalling retries).
        val initFallbackElapsed = initAppodealStartMs > 0L && (now - initAppodealStartMs) >= 12_000L
        val canRetryInterstitial = isAppodealInitialized ||
            (try { sdkGateway.isInitialized(Appodeal.INTERSTITIAL) } catch (_: Throwable) { false }) ||
            initFallbackElapsed
        val canRetryRewarded = isAppodealInitialized ||
            (try { sdkGateway.isInitialized(Appodeal.REWARDED_VIDEO) } catch (_: Throwable) { false }) ||
            initFallbackElapsed

        try {
            if (canRetryInterstitial &&
                !sdkGateway.isLoaded(Appodeal.INTERSTITIAL) &&
                (force || interstitialNeedsManualRetry || (now - lastInterstitialCacheRequestMs) >= 15_000L)
            ) {
                interstitialNeedsManualRetry = false
                lastInterstitialCacheRequestMs = now
                sdkGateway.cache(act, Appodeal.INTERSTITIAL)
            }
            if (canRetryRewarded &&
                !sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO) &&
                (force || rewardedNeedsManualRetry || (now - lastRewardedCacheRequestMs) >= 15_000L)
            ) {
                rewardedNeedsManualRetry = false
                lastRewardedCacheRequestMs = now
                sdkGateway.cache(act, Appodeal.REWARDED_VIDEO)
            }
        } catch (_: Throwable) {}
    }

    /**
     * Lightweight activity tracker purely to keep reference to the active Activity / Ad Activity.
     * Does NOT trigger repeat ads on foreground/background transitions.
     */
    private fun registerActivityLifecycleTracker(appContext: Context) {
        if (isLifecycleTrackerRegistered) return
        val app = appContext as? Application ?: return
        try {
            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    val className = activity.javaClass.name
                    if (!className.contains("MainActivity")) {
                        currentAdActivityRef = WeakReference(activity)
                    }
                }

                override fun onActivityStarted(activity: Activity) {
                    val wasInBackground = startedActivityCount <= 0
                    startedActivityCount = (startedActivityCount + 1).coerceAtLeast(1)
                    val className = activity.javaClass.name
                    if (className.contains("MainActivity")) {
                        currentForegroundActivity = activity
                        isAppInForeground = true
                        // Re-arm a single app-open ad if user truly exited the app for >= 10 seconds
                        if (wasInBackground && appBackgroundedTimestamp > 0L) {
                            val awayMs = clockProvider() - appBackgroundedTimestamp
                            if (awayMs >= BACKGROUND_REARM_MS && !_isVipAdFree.value && !isShowingFullScreenAd) {
                                armSingleStartupAd(resetCooldown = false)
                                scope.launch {
                                    cacheAppodealAds()
                                    startSingleStartupAdWatchdog()
                                }
                            }
                        }
                    } else {
                        currentAdActivityRef = WeakReference(activity)
                    }
                }

                override fun onActivityResumed(activity: Activity) {
                    val className = activity.javaClass.name
                    if (className.contains("MainActivity")) {
                        currentForegroundActivity = activity
                        isAppInForeground = true
                        isActivityResumed = true
                    } else {
                        currentAdActivityRef = WeakReference(activity)
                    }
                }

                override fun onActivityPaused(activity: Activity) {
                    val className = activity.javaClass.name
                    if (className.contains("MainActivity")) {
                        isActivityResumed = false
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                    if (startedActivityCount == 0 && !isShowingFullScreenAd) {
                        appBackgroundedTimestamp = clockProvider()
                    }
                }

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

                override fun onActivityDestroyed(activity: Activity) {
                    if (currentAdActivityRef?.get() === activity) {
                        currentAdActivityRef = null
                        isShowingFullScreenAd = false
                    }
                }
            })
            isLifecycleTrackerRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register ActivityLifecycleCallbacks: ${t.message}")
        }
    }

    /**
     * Startup App-Open Ad Watchdog:
     * - Prioritizes LONG Rewarded Video IMMEDIATELY (0ms) the instant it loads.
     * - Falls back to Interstitial immediately if Rewarded Video failed to load,
     *   or after 5 seconds if Rewarded Video still hasn't loaded and Interstitial is ready.
     * - Strictly ONCE per open: cancels immediately once displayed and never repeats back-to-back.
     */
    private fun startSingleStartupAdWatchdog() {
        if (!canShowAutomaticStartupAd()) return
        if (startupAdWatchdogJob?.isActive == true) return

        startupAdWatchdogJob = scope.launch {
            while (canShowAutomaticStartupAd()) {
                val act = currentForegroundActivity
                val readyActivity = act != null && !act.isFinishing && !act.isDestroyed && isAppInForeground && isActivityResumed
                val unlocked = act != null && !isKeyguardLocked(act)

                if (readyActivity && unlocked) {
                    if (!isAppodealInitialized && !isAppodealInitInProgress) {
                        initAppodeal(act)
                    } else {
                        // Do NOT block on isAppodealInitialized — show as soon as ANY adapter fills!
                        val rewardedReady = try {
                            sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)
                        } catch (_: Throwable) {
                            false
                        }
                        val interstitialReady = try {
                            sdkGateway.isLoaded(Appodeal.INTERSTITIAL)
                        } catch (_: Throwable) {
                            false
                        }

                        // Priority 1 (0s+): LONG Rewarded Video — show IMMEDIATELY as soon as loaded!
                        if (rewardedReady) {
                            if (showAutomaticStartupRewarded(act)) {
                                return@launch
                            } else if (interstitialReady && showAutomaticStartupInterstitialFallback(act)) {
                                return@launch
                            }
                        }

                        // Priority 2 (if Rewarded failed or after 5s waiting): Interstitial fallback
                        val elapsed = clockProvider() - startupArmTimestamp
                        if (interstitialReady && (rewardedFailedThisLaunch || elapsed >= LONG_AD_PRIORITY_WINDOW_MS)) {
                            if (showAutomaticStartupInterstitialFallback(act)) {
                                return@launch
                            }
                        }

                        // Throttled retry nudge ONLY after init finished/12s elapsed & 15s idle or after explicit onFailedToLoad
                        cacheAppodealAds(force = false)
                    }
                }
                delay(200L)
            }
        }
    }

    private fun armShowConfirmationGuard(label: String) {
        showConfirmationGuardJob?.cancel()
        showConfirmationGuardJob = scope.launch {
            delay(4_000L)
            val adAct = currentAdActivityRef?.get()
            val adActivityAlive = adAct != null && !adAct.isFinishing && !adAct.isDestroyed
            if (!hasActuallyShownStartupAd && !adActivityAlive && !_isVipAdFree.value) {
                Log.w(TAG, "$label did not trigger onShown within 4s — unsticking and retrying")
                updateDiagnostics("لم يظهر $label خلال 4 ثوانٍ — إعادة المحاولة")
                isShowingFullScreenAd = false
                hasShownStartupAd = false
                wantStartupAdOnLoad = true
                lastAutoAdShownTimestamp = 0L
                val act = currentForegroundActivity
                if (act != null && !act.isFinishing && !act.isDestroyed && isActivityResumed && !isKeyguardLocked(act)) {
                    if (label == "الإعلان الطويل" && sdkGateway.isLoaded(Appodeal.INTERSTITIAL)) {
                        if (showAutomaticStartupInterstitialFallback(act)) return@launch
                    } else if (label == "الإعلان القصير" && sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)) {
                        if (showAutomaticStartupRewarded(act)) return@launch
                    }
                }
                cacheAppodealAds(force = true)
                startSingleStartupAdWatchdog()
            }
        }
    }

    private fun showAutomaticStartupRewarded(activity: Activity): Boolean {
        if (!canShowAutomaticStartupAd() || !isActivityResumed) return false
        if (!sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)) return false

        val shown = showAppodealRewarded(activity, onRewardEarned = {}, onDismissedOrFailed = {})
        if (shown) {
            startupShowAttempts++
            hasShownStartupAd = true
            wantStartupAdOnLoad = false
            lastAutoAdShownTimestamp = clockProvider()
            startupAdWatchdogJob?.cancel()
            updateDiagnostics("تم إرسال أمر عرض الإعلان الطويل")
            armShowConfirmationGuard("الإعلان الطويل")
            Log.d(TAG, "Single startup long Rewarded Video show() returned true")
        } else {
            updateDiagnostics("رفض Appodeal.show عرض الإعلان الطويل حالياً")
        }
        return shown
    }

    private fun showAutomaticStartupInterstitialFallback(activity: Activity): Boolean {
        if (!canShowAutomaticStartupAd() || !isActivityResumed) return false
        if (!sdkGateway.isLoaded(Appodeal.INTERSTITIAL)) return false

        val shown = showAppodealInterstitial(activity)
        if (shown) {
            startupShowAttempts++
            hasShownStartupAd = true
            wantStartupAdOnLoad = false
            lastAutoAdShownTimestamp = clockProvider()
            startupAdWatchdogJob?.cancel()
            updateDiagnostics("تم إرسال أمر عرض الإعلان القصير (بديل)")
            armShowConfirmationGuard("الإعلان القصير")
            Log.d(TAG, "Single startup fallback Interstitial show() returned true")
        } else {
            updateDiagnostics("رفض Appodeal.show عرض الإعلان القصير حالياً")
        }
        return shown
    }

    private fun initAppodeal(context: Context) {
        if (isAppodealInitialized || isAppodealInitInProgress || (!voluntarySupportOnly && _isVipAdFree.value)) return
        isAppodealInitInProgress = true
        val now = clockProvider()
        initAppodealStartMs = now
        lastInterstitialCacheRequestMs = now
        lastRewardedCacheRequestMs = now
        updateDiagnostics("بدء تهيئة Appodeal...")
        val initCtx: Context = currentForegroundActivity ?: context
        try {
            sdkGateway.setTesting(false)
            sdkGateway.setChildDirectedTreatment(false)
            sdkGateway.muteVideosIfCallsMuted(true)
            sdkGateway.setTriggerOnLoadedOnPrecache(Appodeal.INTERSTITIAL, true)
            sdkGateway.setTriggerOnLoadedOnPrecache(Appodeal.REWARDED_VIDEO, true)
            sdkGateway.setAutoCache(Appodeal.INTERSTITIAL, true)
            sdkGateway.setAutoCache(Appodeal.REWARDED_VIDEO, true)
            if (BuildConfig.DEBUG) {
                sdkGateway.setLogLevel(com.appodeal.ads.utils.Log.LogLevel.debug)
            } else {
                sdkGateway.setLogLevel(com.appodeal.ads.utils.Log.LogLevel.none)
            }

            sdkGateway.setInterstitialCallbacks(object : InterstitialCallbacks {
                override fun onInterstitialLoaded(isPrecache: Boolean) {
                    scope.launch {
                        appodealInterstitialRetryDelay = 4000L
                        interstitialNeedsManualRetry = false
                        appodealInterstitialRetryJob?.cancel()
                        Log.d(TAG, "Appodeal Interstitial loaded (isPrecache=$isPrecache)")
                        updateDiagnostics("تم تحميل الإعلان القصير ✓ (precache=$isPrecache)")
                        notifyAppodealReadyListeners()

                        // Show Interstitial as startup fallback only if Rewarded isn't available yet after grace window / failure
                        if (canShowAutomaticStartupAd()) {
                            val act = currentForegroundActivity
                            if (act != null && !act.isFinishing && !act.isDestroyed && isAppInForeground && isActivityResumed && !isKeyguardLocked(act)) {
                                val elapsed = clockProvider() - startupArmTimestamp
                                when {
                                    sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO) -> {
                                        if (!showAutomaticStartupRewarded(act)) {
                                            showAutomaticStartupInterstitialFallback(act)
                                        }
                                    }
                                    rewardedFailedThisLaunch || elapsed >= LONG_AD_PRIORITY_WINDOW_MS -> {
                                        if (!showAutomaticStartupInterstitialFallback(act)) {
                                            startSingleStartupAdWatchdog()
                                        }
                                    }
                                    else -> startSingleStartupAdWatchdog()
                                }
                            } else {
                                startSingleStartupAdWatchdog()
                            }
                        }
                    }
                }

                override fun onInterstitialFailedToLoad() {
                    scope.launch {
                        interstitialFailedCount++
                        interstitialNeedsManualRetry = true
                        Log.w(TAG, "Appodeal Interstitial failed to load (#$interstitialFailedCount) -> scheduling retry")
                        updateDiagnostics("فشل تحميل الإعلان القصير (#$interstitialFailedCount) — جاري إعادة المحاولة")
                        scheduleAppodealRetry(Appodeal.INTERSTITIAL)
                    }
                }

                override fun onInterstitialShown() {
                    scope.launch {
                        showConfirmationGuardJob?.cancel()
                        isShowingFullScreenAd = true
                        hasShownStartupAd = true
                        hasActuallyShownStartupAd = true
                        wantStartupAdOnLoad = false
                        _isAdLoading.value = false
                        _adStatusMessage.value = null
                        lastAutoAdShownTimestamp = clockProvider()
                        startupAdWatchdogJob?.cancel()
                        Log.d(TAG, "Appodeal Interstitial displayed on screen")
                        updateDiagnostics("تم عرض الإعلان القصير على الشاشة ✓")
                        appContextRef?.let { AdminAnalyticsManager.logAdWatch(it, isRewarded = false) }
                    }
                }

                override fun onInterstitialShowFailed() {
                    scope.launch {
                        showConfirmationGuardJob?.cancel()
                        Log.w(TAG, "Appodeal Interstitial show failed")
                        updateDiagnostics("فشل عرض الإعلان القصير — التحويل للبديل")
                        isShowingFullScreenAd = false
                        val cb = pendingAppodealInterstitialDoneCallback
                        pendingAppodealInterstitialDoneCallback = null
                        val act = currentForegroundActivity
                        // If startup ad failed before displaying, immediately try Rewarded Video or keep retrying
                        if (!hasActuallyShownStartupAd && !_isVipAdFree.value) {
                            if (act != null && !act.isFinishing && !act.isDestroyed && isActivityResumed && !isKeyguardLocked(act) &&
                                sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)
                            ) {
                                hasShownStartupAd = false
                                wantStartupAdOnLoad = true
                                lastAutoAdShownTimestamp = 0L
                                if (showAutomaticStartupRewarded(act)) {
                                    cb?.invoke()
                                    return@launch
                                }
                            }
                            hasShownStartupAd = false
                            wantStartupAdOnLoad = true
                            lastAutoAdShownTimestamp = 0L
                            interstitialNeedsManualRetry = true
                            delay(1000L)
                            cacheAppodealAds(force = true)
                            startSingleStartupAdWatchdog()
                        }
                        cb?.invoke()
                    }
                }

                override fun onInterstitialClicked() {
                    Log.d(TAG, "Appodeal Interstitial clicked")
                }

                override fun onInterstitialClosed() {
                    scope.launch {
                        showConfirmationGuardJob?.cancel()
                        isShowingFullScreenAd = false
                        currentAdActivityRef = null
                        lastAutoAdClosedTimestamp = clockProvider()
                        updateDiagnostics("تم إغلاق الإعلان القصير")
                        val cb = pendingAppodealInterstitialDoneCallback
                        pendingAppodealInterstitialDoneCallback = null
                        cb?.invoke()
                    }
                }

                override fun onInterstitialExpired() {
                    Log.d(TAG, "Appodeal Interstitial expired -> re-caching")
                    scope.launch {
                        interstitialNeedsManualRetry = true
                        updateDiagnostics("انتهت صلاحية الإعلان القصير — إعادة تحميل")
                        cacheAppodealAds(force = true)
                    }
                }
            })

            sdkGateway.setRewardedVideoCallbacks(object : RewardedVideoCallbacks {
                override fun onRewardedVideoLoaded(isPrecache: Boolean) {
                    scope.launch {
                        appodealRewardedRetryDelay = 4000L
                        rewardedNeedsManualRetry = false
                        rewardedFailedThisLaunch = false
                        appodealRewardedRetryJob?.cancel()
                        Log.d(TAG, "Appodeal Rewarded Video loaded (isPrecache=$isPrecache)")
                        updateDiagnostics("تم تحميل الإعلان الطويل ✓ (precache=$isPrecache)")
                        notifyAppodealReadyListeners()

                        // Show LONG Rewarded Video IMMEDIATELY the instant it loads (ONCE only, NO 5s delay!)
                        if (canShowAutomaticStartupAd()) {
                            val act = currentForegroundActivity
                            if (act != null && !act.isFinishing && !act.isDestroyed && isAppInForeground && isActivityResumed && !isKeyguardLocked(act)) {
                                if (!showAutomaticStartupRewarded(act)) {
                                    startSingleStartupAdWatchdog()
                                }
                            } else {
                                startSingleStartupAdWatchdog()
                            }
                        }
                    }
                }

                override fun onRewardedVideoFailedToLoad() {
                    scope.launch {
                        rewardedFailedCount++
                        rewardedFailedThisLaunch = true
                        rewardedNeedsManualRetry = true
                        Log.w(TAG, "Appodeal Rewarded Video failed to load (#$rewardedFailedCount) -> scheduling retry")
                        updateDiagnostics("فشل تحميل الإعلان الطويل (#$rewardedFailedCount) — جاري إعادة المحاولة")
                        notifyAppodealReadyListeners()
                        if (canShowAutomaticStartupAd()) {
                            val act = currentForegroundActivity
                            if (act != null && !act.isFinishing && !act.isDestroyed && isAppInForeground && isActivityResumed &&
                                !isKeyguardLocked(act) && sdkGateway.isLoaded(Appodeal.INTERSTITIAL)
                            ) {
                                if (showAutomaticStartupInterstitialFallback(act)) {
                                    scheduleAppodealRetry(Appodeal.REWARDED_VIDEO)
                                    return@launch
                                }
                            }
                        }
                        scheduleAppodealRetry(Appodeal.REWARDED_VIDEO)
                    }
                }

                override fun onRewardedVideoShown() {
                    scope.launch {
                        showConfirmationGuardJob?.cancel()
                        isShowingFullScreenAd = true
                        hasShownStartupAd = true
                        hasActuallyShownStartupAd = true
                        wantStartupAdOnLoad = false
                        _isAdLoading.value = false
                        _adStatusMessage.value = null
                        lastAutoAdShownTimestamp = clockProvider()
                        startupAdWatchdogJob?.cancel()
                        appodealRewardEarned = false
                        Log.d(TAG, "Appodeal Rewarded Video displayed on screen")
                        updateDiagnostics("تم عرض الإعلان الطويل على الشاشة ✓")
                    }
                }

                override fun onRewardedVideoShowFailed() {
                    scope.launch {
                        showConfirmationGuardJob?.cancel()
                        Log.w(TAG, "Appodeal Rewarded Video show failed")
                        updateDiagnostics("فشل عرض الإعلان الطويل — إعادة المحاولة")
                        isShowingFullScreenAd = false
                        val rewardCb = pendingAppodealRewardCallback
                        val doneCb = pendingAppodealRewardDoneCallback
                        pendingAppodealRewardCallback = null
                        pendingAppodealRewardDoneCallback = null
                        val act = currentForegroundActivity
                        if (act != null && !act.isFinishing && !act.isDestroyed && isActivityResumed && !isKeyguardLocked(act) &&
                            sdkGateway.isLoaded(Appodeal.INTERSTITIAL)
                        ) {
                            if (showAppodealInterstitial(act) {
                                    rewardCb?.invoke()
                                    doneCb?.invoke(true)
                                }
                            ) {
                                return@launch
                            }
                        }
                        // Keep retrying until an ad actually displays — never give up with an error
                        if (rewardCb != null && act != null && !act.isFinishing && !act.isDestroyed && !_isVipAdFree.value) {
                            delay(1000L)
                            showRewardedAd(act, rewardCb, doneCb ?: {})
                            return@launch
                        }
                        if (!hasActuallyShownStartupAd && !_isVipAdFree.value) {
                            hasShownStartupAd = false
                            wantStartupAdOnLoad = true
                            lastAutoAdShownTimestamp = 0L
                            rewardedNeedsManualRetry = true
                            delay(1000L)
                            cacheAppodealAds(force = true)
                            startSingleStartupAdWatchdog()
                        } else {
                            rewardedNeedsManualRetry = true
                            cacheAppodealAds(force = true)
                        }
                        doneCb?.invoke(false)
                    }
                }

                override fun onRewardedVideoClicked() {
                    Log.d(TAG, "Appodeal Rewarded Video clicked")
                }

                override fun onRewardedVideoFinished(amount: Double, currency: String) {
                    scope.launch {
                        if (!appodealRewardEarned) {
                            appodealRewardEarned = true
                            appContextRef?.let { AdminAnalyticsManager.logAdWatch(it, isRewarded = true) }
                            val rCb = pendingAppodealRewardCallback
                            pendingAppodealRewardCallback = null
                            rCb?.invoke()
                        }
                    }
                }

                override fun onRewardedVideoClosed(finished: Boolean) {
                    scope.launch {
                        showConfirmationGuardJob?.cancel()
                        isShowingFullScreenAd = false
                        currentAdActivityRef = null
                        lastAutoAdClosedTimestamp = clockProvider()
                        updateDiagnostics("تم إغلاق الإعلان الطويل")
                        val earned = finished || appodealRewardEarned
                        if (earned && pendingAppodealRewardCallback != null) {
                            appContextRef?.let { AdminAnalyticsManager.logAdWatch(it, isRewarded = true) }
                            val rCb = pendingAppodealRewardCallback
                            pendingAppodealRewardCallback = null
                            rCb?.invoke()
                        }
                        val doneCb = pendingAppodealRewardDoneCallback
                        pendingAppodealRewardCallback = null
                        pendingAppodealRewardDoneCallback = null
                        doneCb?.invoke(earned)
                    }
                }

                override fun onRewardedVideoExpired() {
                    Log.d(TAG, "Appodeal Rewarded Video expired")
                    scope.launch {
                        rewardedNeedsManualRetry = true
                        updateDiagnostics("انتهت صلاحية الإعلان الطويل — إعادة تحميل")
                        cacheAppodealAds(force = true)
                    }
                }
            })

            sdkGateway.initialize(
                initCtx,
                APPODEAL_APP_KEY,
                Appodeal.INTERSTITIAL or Appodeal.REWARDED_VIDEO,
                object : ApdInitializationCallback {
                    override fun onInitializationFinished(errors: List<ApdInitializationError>?) {
                        isAppodealInitInProgress = false
                        isAppodealInitialized = true
                        scope.launch {
                            if (!errors.isNullOrEmpty()) {
                                val notice = errors.joinToString { it.toString() }
                                lastAppodealInitNotice = notice
                                Log.w(TAG, "Appodeal init notices: $notice")
                                updateDiagnostics("اكتملت التهيئة مع ملاحظات")
                            } else {
                                lastAppodealInitNotice = null
                                Log.d(TAG, "Appodeal initialized cleanly")
                                updateDiagnostics("اكتملت تهيئة Appodeal بنجاح ✓")
                            }

                            if (hasAnyAppodealAdLoaded()) {
                                notifyAppodealReadyListeners()
                            }

                            if (canShowAutomaticStartupAd()) {
                                startSingleStartupAdWatchdog()
                            }
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            isAppodealInitInProgress = false
            lastAppodealInitNotice = t.message
            updateDiagnostics("خطأ في تهيئة Appodeal: ${t.message}")
            Log.e(TAG, "Appodeal initialize failed: ${t.message}")
        }
    }

    private fun scheduleAppodealRetry(adType: Int) {
        if (_isVipAdFree.value) return
        if (!isAppodealInitialized && !isAppodealInitInProgress) {
            currentForegroundActivity?.let { initAppodeal(it) }
            return
        }
        val isInterstitial = (adType and Appodeal.INTERSTITIAL) != 0
        val job = if (isInterstitial) appodealInterstitialRetryJob else appodealRewardedRetryJob
        job?.cancel()
        val newJob = scope.launch {
            val waitMs = if (isInterstitial) appodealInterstitialRetryDelay else appodealRewardedRetryDelay
            delay(waitMs)
            if (isInterstitial) {
                appodealInterstitialRetryDelay = (appodealInterstitialRetryDelay + 2000L).coerceAtMost(10000L)
            } else {
                appodealRewardedRetryDelay = (appodealRewardedRetryDelay + 2000L).coerceAtMost(10000L)
            }
            val act = currentForegroundActivity
            if (act != null && !act.isFinishing && !act.isDestroyed &&
                !_isVipAdFree.value && isNetworkAvailable(act) && !sdkGateway.isLoaded(adType)
            ) {
                try {
                    if (isInterstitial) {
                        interstitialNeedsManualRetry = false
                        lastInterstitialCacheRequestMs = clockProvider()
                    } else {
                        rewardedNeedsManualRetry = false
                        lastRewardedCacheRequestMs = clockProvider()
                    }
                    sdkGateway.cache(act, adType)
                } catch (_: Throwable) {}
            }
        }
        if (isInterstitial) {
            appodealInterstitialRetryJob = newJob
        } else {
            appodealRewardedRetryJob = newJob
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            true
        }
    }

    private fun notifyAppodealReadyListeners() {
        val listeners = ArrayList(pendingAppodealReadyListeners)
        pendingAppodealReadyListeners.clear()
        listeners.forEach { it.invoke() }
    }

    private fun showAppodealInterstitial(
        activity: Activity,
        bypassVipGate: Boolean = false,
        onComplete: () -> Unit = {}
    ): Boolean {
        if ((!bypassVipGate && _isVipAdFree.value) || isShowingFullScreenAd) {
            onComplete()
            return false
        }
        if (activity.isFinishing || activity.isDestroyed || isKeyguardLocked(activity)) {
            return false
        }
        return try {
            if (sdkGateway.isLoaded(Appodeal.INTERSTITIAL)) {
                pendingAppodealInterstitialDoneCallback = onComplete
                isShowingFullScreenAd = true
                val shown = sdkGateway.show(activity, Appodeal.INTERSTITIAL)
                if (!shown) {
                    isShowingFullScreenAd = false
                    pendingAppodealInterstitialDoneCallback = null
                    false
                } else {
                    true
                }
            } else {
                false
            }
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            pendingAppodealInterstitialDoneCallback = null
            Log.e(TAG, "Error showing Appodeal Interstitial: ${t.message}")
            false
        }
    }

    private fun showAppodealRewarded(
        activity: Activity,
        bypassVipGate: Boolean = false,
        onRewardEarned: () -> Unit,
        onDismissedOrFailed: (Boolean) -> Unit
    ): Boolean {
        if (!bypassVipGate && _isVipAdFree.value) {
            onRewardEarned()
            onDismissedOrFailed(true)
            return true
        }
        if (isShowingFullScreenAd || activity.isFinishing || activity.isDestroyed || isKeyguardLocked(activity)) {
            return false
        }
        return try {
            if (sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)) {
                appodealRewardEarned = false
                pendingAppodealRewardCallback = onRewardEarned
                pendingAppodealRewardDoneCallback = onDismissedOrFailed
                isShowingFullScreenAd = true
                val shown = sdkGateway.show(activity, Appodeal.REWARDED_VIDEO)
                if (!shown) {
                    isShowingFullScreenAd = false
                    pendingAppodealRewardCallback = null
                    pendingAppodealRewardDoneCallback = null
                    false
                } else {
                    true
                }
            } else {
                false
            }
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            pendingAppodealRewardCallback = null
            pendingAppodealRewardDoneCallback = null
            Log.e(TAG, "Error showing Appodeal Rewarded Video: ${t.message}")
            false
        }
    }

    /**
     * Manual test/preview trigger from Admin Dashboard only.
     */
    fun triggerTestOrLiveAdNow(activity: Activity) {
        if (_isVipAdFree.value) {
            Toast.makeText(activity, "إزالة الإعلانات مفعّلة حالياً — الإعلانات متوقفة", Toast.LENGTH_SHORT).show()
            return
        }
        currentForegroundActivity = activity
        if (!isAppodealInitialized && !isAppodealInitInProgress) {
            initAppodeal(activity)
        }
        when {
            sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO) -> {
                showAppodealRewarded(activity, onRewardEarned = {}, onDismissedOrFailed = {})
            }
            sdkGateway.isLoaded(Appodeal.INTERSTITIAL) -> {
                showAppodealInterstitial(activity)
            }
            else -> {
                showRewardedAd(activity, onRewardEarned = {}, onDismissedOrFailed = {})
            }
        }
    }

    fun openAppodealTestScreen(activity: Activity) {
        try {
            currentForegroundActivity = activity
            if (!isAppodealInitialized && !isAppodealInitInProgress) {
                initAppodeal(activity)
            }
            sdkGateway.startTestActivity(activity)
        } catch (t: Throwable) {
            Toast.makeText(activity, "تعذر فتح شاشة الفحص: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun dismissPostAdUpgradePrompt() {
        _showPostAdUpgradePrompt.value = false
    }

    private fun registerNetworkCallback(context: Context) {
        if (isNetworkRegistered) return
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (!_isVipAdFree.value) {
                        scope.launch {
                            cacheAppodealAds()
                            if (canShowAutomaticStartupAd()) {
                                startSingleStartupAdWatchdog()
                            }
                        }
                    }
                }
            })
            isNetworkRegistered = true
        } catch (e: Throwable) {
            Log.w(TAG, "Network callback registration failed: ${e.message}")
        }
    }

    fun onActivityCreated(activity: Activity) {
        currentForegroundActivity = activity
        isAppInForeground = true
        isActivityResumed = false
        isShowingFullScreenAd = false
        // Fresh app launch: always clear cooldown and arm the single startup ad cleanly
        armSingleStartupAd(resetCooldown = true)
    }

    fun onResume(activity: Activity) {
        isAppInForeground = true
        isActivityResumed = true
        currentForegroundActivity = activity

        // Safety unstick: if MainActivity itself resumed and no Ad Activity is alive, clear stale flag
        val adAct = currentAdActivityRef?.get()
        if (isShowingFullScreenAd && (adAct == null || adAct.isFinishing || adAct.isDestroyed)) {
            isShowingFullScreenAd = false
            currentAdActivityRef = null
        }

        // Re-check 7-day promo expiration whenever user returns
        refreshVipStatus(activity)
        updateDiagnostics()

        if (_isVipAdFree.value || isShowingFullScreenAd) return

        // Show IMMEDIATELY on resume if already loaded, otherwise run watchdog until loaded
        if (canShowAutomaticStartupAd() && !isKeyguardLocked(activity)) {
            val elapsed = clockProvider() - startupArmTimestamp
            when {
                sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO) && showAutomaticStartupRewarded(activity) -> Unit
                (rewardedFailedThisLaunch || elapsed >= LONG_AD_PRIORITY_WINDOW_MS) &&
                    sdkGateway.isLoaded(Appodeal.INTERSTITIAL) &&
                    showAutomaticStartupInterstitialFallback(activity) -> Unit
                else -> {
                    cacheAppodealAds(force = false)
                    startSingleStartupAdWatchdog()
                }
            }
        }
    }

    fun onWindowFocusChanged(activity: Activity, hasFocus: Boolean) {
        if (!hasFocus) return
        currentForegroundActivity = activity
        isAppInForeground = true
        isActivityResumed = true
        // If the single startup ad has not shown yet, trigger immediately once ready
        if (canShowAutomaticStartupAd() && !isKeyguardLocked(activity)) {
            val elapsed = clockProvider() - startupArmTimestamp
            when {
                sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO) -> {
                    if (!showAutomaticStartupRewarded(activity) && sdkGateway.isLoaded(Appodeal.INTERSTITIAL)) {
                        showAutomaticStartupInterstitialFallback(activity)
                    }
                }
                (rewardedFailedThisLaunch || elapsed >= LONG_AD_PRIORITY_WINDOW_MS) &&
                    sdkGateway.isLoaded(Appodeal.INTERSTITIAL) -> {
                    showAutomaticStartupInterstitialFallback(activity)
                }
                else -> {
                    cacheAppodealAds(force = false)
                    startSingleStartupAdWatchdog()
                }
            }
        }
    }

    fun onPause() {
        isActivityResumed = false
        if (!isShowingFullScreenAd) {
            isAppInForeground = false
        }
        prefs?.edit()?.putLong(KEY_SESSION_ACTIVE_SECONDS, _sessionActiveSeconds.value)?.apply()
    }

    fun onStop(@Suppress("UNUSED_PARAMETER") activity: Activity) {
        isActivityResumed = false
        if (!isShowingFullScreenAd) {
            isAppInForeground = false
        }
    }

    fun onDestroy(activity: Activity) {
        if (currentForegroundActivity === activity) {
            currentForegroundActivity = null
        }
        isActivityResumed = false
        isAppInForeground = false
        isShowingFullScreenAd = false
        showConfirmationGuardJob?.cancel()
        startupAdWatchdogJob?.cancel()
        if (activity.isFinishing) {
            hasShownStartupAd = false
            hasActuallyShownStartupAd = false
            wantStartupAdOnLoad = false
            startupShowAttempts = 0
        }
    }

    fun showAppOpenAdIfAvailable(activity: Activity, onComplete: () -> Unit = {}): Boolean {
        if (!canShowAutomaticStartupAd()) {
            onComplete()
            return false
        }
        if (activity.isFinishing || activity.isDestroyed || isKeyguardLocked(activity)) {
            onComplete()
            return false
        }
        if (sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)) {
            val shown = showAppodealRewarded(
                activity,
                onRewardEarned = {},
                onDismissedOrFailed = { onComplete() }
            )
            if (shown) {
                startupShowAttempts++
                hasShownStartupAd = true
                wantStartupAdOnLoad = false
                lastAutoAdShownTimestamp = clockProvider()
                startupAdWatchdogJob?.cancel()
            } else {
                onComplete()
            }
            return shown
        }
        val elapsed = clockProvider() - startupArmTimestamp
        if ((rewardedFailedThisLaunch || elapsed >= LONG_AD_PRIORITY_WINDOW_MS) &&
            sdkGateway.isLoaded(Appodeal.INTERSTITIAL)
        ) {
            val shown = showAppodealInterstitial(activity, onComplete = onComplete)
            if (shown) {
                startupShowAttempts++
                hasShownStartupAd = true
                wantStartupAdOnLoad = false
                lastAutoAdShownTimestamp = clockProvider()
                startupAdWatchdogJob?.cancel()
            } else {
                onComplete()
            }
            return shown
        }
        onComplete()
        return false
    }

    fun cancelAdLoading() {
        _isAdLoading.value = false
        _adStatusMessage.value = null
        adLoadingTimeoutJob?.cancel()
        pendingAppodealReadyListeners.clear()
    }

    /**
     * Voluntary user-initiated ad (extra card unlock / backup / restore / linking & sync).
     * Restores LONG Rewarded Video ads as primary priority just as before,
     * falling back to Interstitial if Rewarded Video fails or hasn't loaded after 5 seconds,
     * and retries continuously until an ad loads — never fails with "تعذر التحميل".
     */
    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onDismissedOrFailed: (rewardEarned: Boolean) -> Unit
    ) {
        showRewardedOrFallbackInternal(
            activity = activity,
            bypassVipGate = false,
            onRewardEarned = onRewardEarned,
            onDismissedOrFailed = onDismissedOrFailed
        )
    }

    /**
     * Explicit user-initiated support ad launched ONLY when user presses Settings -> "ادعمني".
     * Bypasses automatic-ad disablement and VIP flags because the user chose to watch ads to support the app.
     */
    fun watchSupportAd(
        activity: Activity,
        onAdCompleted: ((watched: Boolean) -> Unit)? = null
    ) {
        var supportCounted = false
        fun recordSupportWatch() {
            if (supportCounted) return
            supportCounted = true
            val nextCount = _supportAdsWatchedCount.value + 1
            _supportAdsWatchedCount.value = nextCount
            prefs?.edit()?.putInt(KEY_SUPPORT_ADS_WATCHED, nextCount)?.apply()
        }

        showRewardedOrFallbackInternal(
            activity = activity,
            bypassVipGate = true,
            onRewardEarned = {
                recordSupportWatch()
            },
            onDismissedOrFailed = { watched ->
                if (watched) {
                    recordSupportWatch()
                    activity.runOnUiThread {
                        Toast.makeText(
                            activity,
                            "جزاك الله خيراً! شكراً لدعمك للتطبيق (شاهدت ${_supportAdsWatchedCount.value} إعلان)",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    cacheAppodealAds(force = true)
                }
                onAdCompleted?.invoke(watched)
            }
        )
    }

    private fun showRewardedOrFallbackInternal(
        activity: Activity,
        bypassVipGate: Boolean,
        onRewardEarned: () -> Unit,
        onDismissedOrFailed: (rewardEarned: Boolean) -> Unit
    ) {
        if (!bypassVipGate && _isVipAdFree.value) {
            onRewardEarned()
            onDismissedOrFailed(true)
            return
        }

        currentForegroundActivity = activity
        if (!isAppodealInitialized && !isAppodealInitInProgress) {
            initAppodeal(activity)
        }

        // Priority 1: Long Rewarded Video ad
        if (!isShowingFullScreenAd && sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)) {
            if (showAppodealRewarded(activity, bypassVipGate, onRewardEarned, onDismissedOrFailed)) {
                return
            }
        }

        val requestStartMs = clockProvider()
        _isAdLoading.value = true
        _adStatusMessage.value = if (isNetworkAvailable(activity)) {
            "جاري تحميل إعلان المكافأة..."
        } else {
            "جاري انتظار الاتصال وتحميل الإعلان..."
        }
        var handled = false

        fun tryShowAnyReadyAd(): Boolean {
            if (handled || isShowingFullScreenAd || activity.isFinishing || activity.isDestroyed) return false
            // Always prioritize Long Rewarded Video first
            if (sdkGateway.isLoaded(Appodeal.REWARDED_VIDEO)) {
                val shown = showAppodealRewarded(activity, bypassVipGate, onRewardEarned, onDismissedOrFailed)
                if (shown) {
                    handled = true
                    adLoadingTimeoutJob?.cancel()
                    _isAdLoading.value = false
                    _adStatusMessage.value = null
                    return true
                }
            }
            // Fall back to short Interstitial after waiting 5 seconds or if Rewarded failed to load
            val waitedMs = clockProvider() - requestStartMs
            if ((waitedMs >= LONG_AD_PRIORITY_WINDOW_MS || rewardedFailedThisLaunch) &&
                sdkGateway.isLoaded(Appodeal.INTERSTITIAL)
            ) {
                val shown = showAppodealInterstitial(activity, bypassVipGate) {
                    onRewardEarned()
                    onDismissedOrFailed(true)
                }
                if (shown) {
                    handled = true
                    adLoadingTimeoutJob?.cancel()
                    _isAdLoading.value = false
                    _adStatusMessage.value = null
                    return true
                }
            }
            return false
        }

        cacheAppodealAds(force = false)

        adLoadingTimeoutJob?.cancel()
        adLoadingTimeoutJob = scope.launch {
            var step = 0
            while (!handled && _isAdLoading.value) {
                if (activity.isFinishing || activity.isDestroyed) {
                    _isAdLoading.value = false
                    _adStatusMessage.value = null
                    return@launch
                }
                if (tryShowAnyReadyAd()) return@launch

                if (step % 15 == 0) {
                    if (isNetworkAvailable(activity)) {
                        _adStatusMessage.value = "جاري تحميل إعلان المكافأة..."
                        if (!isAppodealInitialized && !isAppodealInitInProgress) {
                            initAppodeal(activity)
                        } else {
                            cacheAppodealAds(force = false)
                        }
                    } else {
                        _adStatusMessage.value = "جاري انتظار الاتصال وتحميل الإعلان..."
                    }
                }

                delay(350L)
                step++
            }
        }

        pendingAppodealReadyListeners.add {
            tryShowAnyReadyAd()
        }
    }

    // Card limit check: unrestricted when voluntarySupportOnly is active
    fun canAddCard(currentCardsCount: Int): Boolean {
        if (voluntarySupportOnly || _isVipAdFree.value) return true
        val maxAllowed = BASE_CARD_LIMIT + _extraCardSlots.value
        return currentCardsCount < maxAllowed
    }

    fun getMaxAllowedCards(): Int {
        if (voluntarySupportOnly || _isVipAdFree.value) return 9999
        return BASE_CARD_LIMIT + _extraCardSlots.value
    }

    fun openGreenChallengeDialog() {
        if (voluntarySupportOnly) return
        _showGreenChallengeDialog.value = true
    }

    fun closeGreenChallengeDialog() {
        cancelAdLoading()
        _showGreenChallengeDialog.value = false
        _adStatusMessage.value = null
    }

    fun watchAdForGreenChallenge(activity: Activity, onCardSlotUnlocked: () -> Unit) {
        showRewardedAd(
            activity = activity,
            onRewardEarned = {
                val newSlots = _extraCardSlots.value + 1
                _extraCardSlots.value = newSlots
                prefs?.edit()?.putInt(KEY_EXTRA_CARD_SLOTS, newSlots)?.apply()
                _showGreenChallengeDialog.value = false
                _adStatusMessage.value = null
                onCardSlotUnlocked()
            },
            onDismissedOrFailed = { rewardEarned ->
                if (!rewardEarned) {
                    _adStatusMessage.value = "يجب مشاهدة الإعلان لفتح البطاقة الإضافية."
                }
            }
        )
    }

    fun watchAdForOneHourSession(activity: Activity) {
        showRewardedAd(
            activity = activity,
            onRewardEarned = {
                _remainingHourAds.value = 1
                _sessionActiveSeconds.value = 0L
                prefs?.edit()?.putLong(KEY_SESSION_ACTIVE_SECONDS, 0L)?.apply()
                _showOneHourDialog.value = false
                _adStatusMessage.value = null
            },
            onDismissedOrFailed = { rewardEarned ->
                if (!rewardEarned) {
                    _adStatusMessage.value = "يجب إكمال مشاهدة الإعلان للاستمرار."
                }
            }
        )
    }

    fun snoozeOneHourDialog(minutes: Int = 5) {
        cancelAdLoading()
        _sessionActiveSeconds.value = ONE_HOUR_SECONDS - (minutes * 60L)
        _showOneHourDialog.value = false
    }

    fun showAdForFeature(activity: Activity, featureName: String, onProceed: () -> Unit) {
        if (voluntarySupportOnly || _isVipAdFree.value) {
            onProceed()
            return
        }

        showRewardedAd(
            activity = activity,
            onRewardEarned = {
                Log.d(TAG, "Ad completed for feature: $featureName")
                onProceed()
            },
            onDismissedOrFailed = { rewardEarned ->
                if (!rewardEarned) {
                    activity.runOnUiThread {
                        Toast.makeText(
                            activity,
                            "يجب إكمال مشاهدة الإعلان لفتح هذه الميزة.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    /**
     * Called by BillingManager when Google Play subscription state changes.
     * Preserves any active 7-day promo code when subscription is false.
     */
    fun setVipAdFree(enabled: Boolean) {
        isBillingSubscribed = enabled
        refreshVipStatus(appContextRef)
        updateDiagnostics(if (enabled) "تم تفعيل وضع VIP (بدون إعلانات)" else "تم تحديث حالة VIP")
    }

    /**
     * Admin-only helper to clear local test VIP / promo state on the developer's device
     * and immediately re-arm startup ads.
     */
    fun clearLocalVipForTesting(context: Context) {
        val appCtx = context.applicationContext
        isBillingSubscribed = false
        appCtx.getSharedPreferences("quran_billing_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("is_monthly_subscribed_ad_free", false).apply()
        appCtx.getSharedPreferences("quran_promo_prefs", Context.MODE_PRIVATE)
            .edit().clear().apply()
        PromoCodeManager.refreshLocalStatus(appCtx)
        refreshVipStatus(appCtx)
        armSingleStartupAd(resetCooldown = true)
        updateDiagnostics("تم إعادة تفعيل الإعلانات على هذا الجهاز")
        startSingleStartupAdWatchdog()
    }

    @VisibleForTesting
    internal fun resetForTesting(
        gateway: AdSdkGateway = RealAppodealGateway,
        clock: () -> Long = { System.currentTimeMillis() },
        voluntarySupportOnly: Boolean = true
    ) {
        appodealInterstitialRetryJob?.cancel()
        appodealRewardedRetryJob?.cancel()
        adLoadingTimeoutJob?.cancel()
        startupAdWatchdogJob?.cancel()
        showConfirmationGuardJob?.cancel()
        appodealInterstitialRetryJob = null
        appodealRewardedRetryJob = null
        adLoadingTimeoutJob = null
        startupAdWatchdogJob = null
        showConfirmationGuardJob = null

        sdkGateway = gateway
        clockProvider = clock
        this.voluntarySupportOnly = voluntarySupportOnly

        isInitialized = false
        isAppodealInitialized = false
        isAppodealInitInProgress = false
        initAppodealStartMs = 0L
        lastAppodealInitNotice = null
        lastAdEventNote = "بدء التشغيل"
        interstitialFailedCount = 0
        rewardedFailedCount = 0
        rewardedFailedThisLaunch = false
        interstitialNeedsManualRetry = false
        rewardedNeedsManualRetry = false
        lastInterstitialCacheRequestMs = 0L
        lastRewardedCacheRequestMs = 0L
        appodealInterstitialRetryDelay = 4000L
        appodealRewardedRetryDelay = 4000L
        appodealRewardEarned = false
        pendingAppodealRewardCallback = null
        pendingAppodealRewardDoneCallback = null
        pendingAppodealInterstitialDoneCallback = null
        pendingAppodealReadyListeners.clear()

        isShowingFullScreenAd = false
        lastAutoAdShownTimestamp = 0L
        lastAutoAdClosedTimestamp = 0L
        startupArmTimestamp = 0L
        hasShownStartupAd = false
        hasActuallyShownStartupAd = false
        wantStartupAdOnLoad = false
        startupShowAttempts = 0
        startedActivityCount = 0
        appBackgroundedTimestamp = 0L
        isAppInForeground = false
        isActivityResumed = false
        currentForegroundActivity = null
        currentAdActivityRef = null
        appContextRef = null
        isNetworkRegistered = false
        isLifecycleTrackerRegistered = false

        isBillingSubscribed = false
        _isVipAdFree.value = false
        _isTestAdMode.value = false
        _showPostAdUpgradePrompt.value = false
        _extraCardSlots.value = 0
        _sessionActiveSeconds.value = 0L
        _showOneHourDialog.value = false
        _remainingHourAds.value = 1
        _showGreenChallengeDialog.value = false
        _isAdLoading.value = false
        _adStatusMessage.value = null
        _supportAdsWatchedCount.value = 0
        _adDiagnosticStatus.value = "جاري التهيئة..."
    }
}
