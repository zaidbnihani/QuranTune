package com.example

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import com.appodeal.ads.Appodeal
import com.appodeal.ads.InterstitialCallbacks
import com.appodeal.ads.RewardedVideoCallbacks
import com.appodeal.ads.initializing.ApdInitializationCallback
import com.example.data.AdManager
import com.example.data.AdSdkGateway
import com.example.data.PromoCodeManager
import com.example.data.RealAppodealGateway
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdManagerRobolectricTest {

    /**
     * Activity subclass whose name contains "MainActivity" so AdManager's
     * ActivityLifecycleCallbacks recognizes it identically to production MainActivity.
     */
    class FakeMainActivity : Activity()

    private class FakeAdSdkGateway : AdSdkGateway {
        var testingFlag: Boolean? = null
        var autoCacheInterstitial = false
        var autoCacheRewarded = false
        var initCalledCount = 0
        var interstitialInitialized = false
        var rewardedInitialized = false
        var interstitialLoaded = false
        var rewardedLoaded = false
        var autoFireOnShownForInterstitial = true
        var autoFireOnShownForRewarded = true

        var capturedInterstitialCallbacks: InterstitialCallbacks? = null
        var capturedRewardedCallbacks: RewardedVideoCallbacks? = null
        var capturedInitCallback: ApdInitializationCallback? = null

        val shownAdTypes = mutableListOf<Int>()
        val cacheCalls = mutableListOf<Int>()

        override fun setTesting(testing: Boolean) {
            testingFlag = testing
        }

        override fun setChildDirectedTreatment(flag: Boolean) {}
        override fun muteVideosIfCallsMuted(mute: Boolean) {}
        override fun setTriggerOnLoadedOnPrecache(adTypes: Int, enabled: Boolean) {}

        override fun setAutoCache(adTypes: Int, enabled: Boolean) {
            if ((adTypes and Appodeal.INTERSTITIAL) != 0) autoCacheInterstitial = enabled
            if ((adTypes and Appodeal.REWARDED_VIDEO) != 0) autoCacheRewarded = enabled
        }

        override fun setLogLevel(level: com.appodeal.ads.utils.Log.LogLevel) {}

        override fun setInterstitialCallbacks(callbacks: InterstitialCallbacks) {
            capturedInterstitialCallbacks = callbacks
        }

        override fun setRewardedVideoCallbacks(callbacks: RewardedVideoCallbacks) {
            capturedRewardedCallbacks = callbacks
        }

        override fun initialize(
            context: Context,
            appKey: String,
            adTypes: Int,
            callback: ApdInitializationCallback
        ) {
            initCalledCount++
            capturedInitCallback = callback
        }

        override fun isInitialized(adType: Int): Boolean = when (adType) {
            Appodeal.INTERSTITIAL -> interstitialInitialized
            Appodeal.REWARDED_VIDEO -> rewardedInitialized
            else -> interstitialInitialized && rewardedInitialized
        }

        override fun isLoaded(adType: Int): Boolean = when (adType) {
            Appodeal.INTERSTITIAL -> interstitialLoaded
            Appodeal.REWARDED_VIDEO -> rewardedLoaded
            else -> false
        }

        override fun cache(activity: Activity, adTypes: Int) {
            cacheCalls.add(adTypes)
        }

        override fun show(activity: Activity, adType: Int): Boolean {
            if (adType == Appodeal.INTERSTITIAL && interstitialLoaded) {
                shownAdTypes.add(Appodeal.INTERSTITIAL)
                interstitialLoaded = false
                if (autoFireOnShownForInterstitial) {
                    capturedInterstitialCallbacks?.onInterstitialShown()
                }
                return true
            }
            if (adType == Appodeal.REWARDED_VIDEO && rewardedLoaded) {
                shownAdTypes.add(Appodeal.REWARDED_VIDEO)
                rewardedLoaded = false
                if (autoFireOnShownForRewarded) {
                    capturedRewardedCallbacks?.onRewardedVideoShown()
                }
                return true
            }
            return false
        }

        override fun startTestActivity(activity: Activity) {}

        fun completeInit() {
            interstitialInitialized = true
            rewardedInitialized = true
            capturedInitCallback?.onInitializationFinished(null)
        }

        fun simulateInterstitialLoaded() {
            interstitialLoaded = true
            capturedInterstitialCallbacks?.onInterstitialLoaded(false)
        }

        fun simulateRewardedLoaded() {
            rewardedLoaded = true
            capturedRewardedCallbacks?.onRewardedVideoLoaded(false)
        }
    }

    private fun idleMainLooper(advanceMs: Long = 0L) {
        val shadowLooper = Shadows.shadowOf(Looper.getMainLooper())
        if (advanceMs > 0L) {
            shadowLooper.idleFor(Duration.ofMillis(advanceMs))
        } else {
            shadowLooper.idle()
        }
    }

    private fun ensureOnlineNetwork(context: Context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        }
    }

    @After
    fun tearDown() {
        AdManager.resetForTesting(RealAppodealGateway)
        idleMainLooper()
    }

    @Test
    fun `1_startup_shows_long_rewarded_ad_immediately_once_and_never_repeats`() {
        var virtualNow = 10_000L
        val fakeSdk = FakeAdSdkGateway()
        AdManager.resetForTesting(gateway = fakeSdk, clock = { virtualNow }, voluntarySupportOnly = false)

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()

        // Mirrors MainActivity.onCreate + onResume sequence
        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        idleMainLooper()

        assertEquals("Production ads must keep testing=false", false, fakeSdk.testingFlag)
        assertTrue("Interstitial auto-cache must be enabled", fakeSdk.autoCacheInterstitial)
        assertTrue("Rewarded auto-cache must be enabled", fakeSdk.autoCacheRewarded)
        assertEquals(0, fakeSdk.shownAdTypes.size)

        // LONG Rewarded Video finishes loading at t = +1s -> MUST show IMMEDIATELY (no 5s wait)
        virtualNow += 1_000L
        fakeSdk.simulateRewardedLoaded()
        idleMainLooper(250L)

        assertEquals(
            "Startup must immediately show LONG Rewarded Video once loaded",
            listOf(Appodeal.REWARDED_VIDEO),
            fakeSdk.shownAdTypes
        )

        // User closes the Rewarded Video and returns to MainActivity — MUST NOT repeat!
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoClosed(true)
        idleMainLooper()

        virtualNow += 15_000L
        fakeSdk.simulateRewardedLoaded()
        fakeSdk.simulateInterstitialLoaded()
        AdManager.onResume(activity)
        AdManager.onWindowFocusChanged(activity, true)
        idleMainLooper(1_000L)

        assertEquals(
            "Startup ad must never repeat back-to-back in the same session",
            1,
            fakeSdk.shownAdTypes.size
        )
    }

    @Test
    fun `2_startup_falls_back_to_interstitial_after_5s_or_rewarded_failure_when_no_long_ad`() {
        var virtualNow = 20_000L
        val fakeSdk = FakeAdSdkGateway()
        AdManager.resetForTesting(gateway = fakeSdk, clock = { virtualNow }, voluntarySupportOnly = false)

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()

        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        idleMainLooper()

        // Interstitial loads at t = +2s, while Rewarded Video is NOT loaded yet -> wait for long ad first
        virtualNow += 2_000L
        fakeSdk.simulateInterstitialLoaded()
        idleMainLooper(500L)

        assertEquals(
            "During first 5 seconds, should prioritize waiting for LONG Rewarded Video first",
            0,
            fakeSdk.shownAdTypes.size
        )

        // Advance past 5-second window (t = +5.2s) -> fallback to Interstitial so an ad still displays
        virtualNow += 3_200L
        idleMainLooper(500L)

        assertEquals(
            "After 5 seconds without Rewarded Video, must show Interstitial fallback immediately",
            listOf(Appodeal.INTERSTITIAL),
            fakeSdk.shownAdTypes
        )

        // Closing ad must NOT trigger another ad
        fakeSdk.capturedInterstitialCallbacks?.onInterstitialClosed()
        virtualNow += 2_000L
        fakeSdk.simulateRewardedLoaded()
        idleMainLooper(600L)

        assertEquals("Only one startup ad should show per app open", 1, fakeSdk.shownAdTypes.size)
    }

    @Test
    fun `3_startup_recovers_within_4s_when_show_returns_true_silently_without_onShown`() {
        var virtualNow = 30_000L
        val fakeSdk = FakeAdSdkGateway().apply {
            // Simulate silent failure: show() returns true, but network never fires onRewardedVideoShown()
            autoFireOnShownForRewarded = false
            autoFireOnShownForInterstitial = true
        }
        AdManager.resetForTesting(gateway = fakeSdk, clock = { virtualNow }, voluntarySupportOnly = false)

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()

        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        idleMainLooper()

        // Both ads loaded; LONG Rewarded Video attempts to show first but silently fails to display
        fakeSdk.interstitialLoaded = true
        fakeSdk.simulateRewardedLoaded()
        idleMainLooper(250L)

        assertEquals(listOf(Appodeal.REWARDED_VIDEO), fakeSdk.shownAdTypes)

        // Advance 4.1 seconds -> confirmation guard must unstick and show Interstitial fallback
        virtualNow += 4_100L
        idleMainLooper(4_100L)

        assertEquals(
            "4-second confirmation guard must recover from silent show failure and display fallback ad",
            listOf(Appodeal.REWARDED_VIDEO, Appodeal.INTERSTITIAL),
            fakeSdk.shownAdTypes
        )
    }

    @Test
    fun `4_feature_unlock_prioritizes_long_rewarded_video_and_unlocks_linking_settings`() {
        var virtualNow = 40_000L
        val fakeSdk = FakeAdSdkGateway()
        AdManager.resetForTesting(gateway = fakeSdk, clock = { virtualNow }, voluntarySupportOnly = false)

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()

        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        idleMainLooper()

        // Complete startup LONG ad first so app is in normal post-startup state
        fakeSdk.simulateRewardedLoaded()
        idleMainLooper(250L)
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoClosed(true)
        idleMainLooper()
        fakeSdk.shownAdTypes.clear()

        // Both formats are ready when user clicks "إعدادات الربط والمزامنة"
        fakeSdk.interstitialLoaded = true
        fakeSdk.rewardedLoaded = true

        var featureUnlocked = false
        AdManager.showAdForFeature(activity, "إعدادات الربط والمزامنة") {
            featureUnlocked = true
        }
        idleMainLooper()

        assertEquals(
            "Feature unlock must prioritize LONG Rewarded Video over short Interstitial",
            listOf(Appodeal.REWARDED_VIDEO),
            fakeSdk.shownAdTypes
        )
        assertFalse("Feature should unlock only after watching the rewarded ad", featureUnlocked)

        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoFinished(1.0, "reward")
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoClosed(true)
        idleMainLooper()

        assertTrue("Feature must unlock once rewarded video finishes", featureUnlocked)
    }

    @Test
    fun `5_feature_unlock_never_shows_timeout_error_and_keeps_retrying_until_ad_loads`() {
        var virtualNow = 50_000L
        val fakeSdk = FakeAdSdkGateway()
        AdManager.resetForTesting(gateway = fakeSdk, clock = { virtualNow }, voluntarySupportOnly = false)

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()
        ensureOnlineNetwork(activity)

        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        idleMainLooper()

        // Finish startup LONG ad first
        fakeSdk.simulateRewardedLoaded()
        idleMainLooper(250L)
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoClosed(true)
        idleMainLooper()
        fakeSdk.shownAdTypes.clear()
        fakeSdk.cacheCalls.clear()

        // Even if ApdInitializationCallback is slow/stalled, user taps Linking & Sync with no ad loaded yet
        var featureUnlocked = false
        AdManager.showAdForFeature(activity, "إعدادات الربط والمزامنة") {
            featureUnlocked = true
        }
        idleMainLooper()

        assertTrue("Must show loading overlay while fetching ad", AdManager.isAdLoading.value)
        assertEquals("جاري تحميل إعلان المكافأة...", AdManager.adStatusMessage.value)
        assertFalse(
            "Must NEVER show 'تعذر تحميل الإعلان' failure message",
            AdManager.adStatusMessage.value!!.contains("تعذر")
        )

        // Simulate initial fill failure & 16 seconds passing — must keep retrying continuously
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoFailedToLoad()
        virtualNow += 16_000L
        idleMainLooper(16_000L)

        assertTrue("Must STILL be trying after 16s without giving up", AdManager.isAdLoading.value)
        assertFalse(
            "Must still NEVER display 'تعذر'",
            AdManager.adStatusMessage.value.orEmpty().contains("تعذر")
        )
        assertTrue(
            "Manual retry cache() must fire after failure/12s fallback even if init callback stalled",
            fakeSdk.cacheCalls.contains(Appodeal.REWARDED_VIDEO)
        )

        // Now Rewarded Video loads — must show immediately and clear loading state
        fakeSdk.simulateRewardedLoaded()
        idleMainLooper(400L)

        assertEquals(listOf(Appodeal.REWARDED_VIDEO), fakeSdk.shownAdTypes)
        assertFalse("Loading overlay must dismiss once ad shows", AdManager.isAdLoading.value)

        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoFinished(1.0, "reward")
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoClosed(true)
        idleMainLooper()

        assertTrue("Feature must unlock after delayed ad completes", featureUnlocked)
    }

    @Test
    fun `6_real_appodeal_sdk_initializes_cleanly_with_ads_enabled_on_clean_device`() {
        AdManager.resetForTesting(RealAppodealGateway)

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()

        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        idleMainLooper(500L)

        assertFalse("Build must NOT be ad-free", AdManager.isBuildAdFree)
        assertFalse("Clean device must NOT be VIP ad-free", AdManager.isVipAdFree.value)
        assertFalse("Promo code must NOT be active on clean device", PromoCodeManager.refreshLocalStatus(activity))
        assertFalse("Production ad mode must keep isTestAdMode=false", AdManager.isTestAdMode.value)
        assertTrue(
            "Real Appodeal SDK must have Interstitial auto-cache enabled",
            Appodeal.isAutoCacheEnabled(Appodeal.INTERSTITIAL)
        )
        assertTrue(
            "Real Appodeal SDK must have Rewarded Video auto-cache enabled",
            Appodeal.isAutoCacheEnabled(Appodeal.REWARDED_VIDEO)
        )
    }

    @Test
    fun `7_default_mode_never_shows_automatic_startup_card_limit_or_feature_ads`() {
        var virtualNow = 60_000L
        val fakeSdk = FakeAdSdkGateway()
        AdManager.resetForTesting(gateway = fakeSdk, clock = { virtualNow }) // default voluntarySupportOnly = true

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()

        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        AdManager.onWindowFocusChanged(activity, true)
        idleMainLooper()

        fakeSdk.simulateRewardedLoaded()
        fakeSdk.simulateInterstitialLoaded()
        virtualNow += 10_000L
        idleMainLooper(1_000L)

        assertEquals("Default mode must show ZERO automatic startup ads", emptyList<Int>(), fakeSdk.shownAdTypes)
        assertTrue("Default mode must allow adding cards freely without ad wall", AdManager.canAddCard(50))

        var featureProceeded = false
        AdManager.showAdForFeature(activity, "النسخ الاحتياطي") {
            featureProceeded = true
        }
        idleMainLooper()

        assertTrue("Features must open immediately without forced ads", featureProceeded)
        assertEquals("Feature access must not trigger forced ads", emptyList<Int>(), fakeSdk.shownAdTypes)
    }

    @Test
    fun `8_support_me_button_plays_voluntary_ads_repeatedly_and_tracks_count`() {
        var virtualNow = 70_000L
        val fakeSdk = FakeAdSdkGateway()
        AdManager.resetForTesting(gateway = fakeSdk, clock = { virtualNow }) // default voluntarySupportOnly = true

        val controller = Robolectric.buildActivity(FakeMainActivity::class.java)
            .create()
            .start()
            .resume()
            .visible()
        val activity = controller.get()

        AdManager.onActivityCreated(activity)
        AdManager.initialize(activity)
        AdManager.onResume(activity)
        idleMainLooper()

        fakeSdk.rewardedLoaded = true
        var firstFinished = false
        AdManager.watchSupportAd(activity) { watched ->
            firstFinished = watched
        }
        idleMainLooper()

        assertEquals(listOf(Appodeal.REWARDED_VIDEO), fakeSdk.shownAdTypes)
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoFinished(1.0, "reward")
        fakeSdk.capturedRewardedCallbacks?.onRewardedVideoClosed(true)
        idleMainLooper()

        assertTrue("First voluntary support ad must complete", firstFinished)
        assertEquals(1, AdManager.supportAdsWatchedCount.value)

        // User taps Support Me again to watch a second ad (Interstitial fallback when Rewarded isn't ready)
        fakeSdk.interstitialLoaded = true
        var secondFinished = false
        AdManager.watchSupportAd(activity) { watched ->
            secondFinished = watched
        }
        virtualNow += 5_200L
        idleMainLooper(5_200L)

        assertEquals(listOf(Appodeal.REWARDED_VIDEO, Appodeal.INTERSTITIAL), fakeSdk.shownAdTypes)
        fakeSdk.capturedInterstitialCallbacks?.onInterstitialClosed()
        idleMainLooper()

        assertTrue("Second voluntary support ad must complete", secondFinished)
        assertEquals(2, AdManager.supportAdsWatchedCount.value)
    }
}
