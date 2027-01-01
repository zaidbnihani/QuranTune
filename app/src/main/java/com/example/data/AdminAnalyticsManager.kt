package com.example.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AdminStats(
    val dailyAppOpens: Long = 0L,
    val dailyActiveUsers: Long = 0L,
    val dailyAdWatches: Long = 0L,
    val monthlyAppOpens: Long = 0L,
    val monthlyActiveUsers: Long = 0L,
    val monthlyAdWatches: Long = 0L,
    val totalAppOpens: Long = 0L,
    val totalAdWatches: Long = 0L,
    val onlineUsersCount: Long = 1L,
    val estimatedDailyEarningsUsd: Double = 0.0,
    val estimatedMonthlyEarningsUsd: Double = 0.0
)

object AdminAnalyticsManager {
    private const val TAG = "AdminAnalyticsManager"
    private const val PREFS_NAME = "app_analytics_prefs"

    private const val KEY_DEVICE_ID = "stat_unique_device_id"
    private const val KEY_FIRST_SEEN = "stat_first_seen_ts"
    private const val KEY_TOTAL_OPENS = "stat_total_opens"
    private const val KEY_TOTAL_ADS = "stat_total_ads"
    private const val KEY_DAILY_OPENS = "stat_daily_opens"
    private const val KEY_DAILY_USERS = "stat_daily_users"
    private const val KEY_DAILY_ADS = "stat_daily_ads"
    private const val KEY_DAILY_REWARDED = "stat_daily_rewarded"
    private const val KEY_DAILY_APP_OPEN_ADS = "stat_daily_app_open_ads"
    private const val KEY_MONTHLY_OPENS = "stat_monthly_opens"
    private const val KEY_MONTHLY_USERS = "stat_monthly_users"
    private const val KEY_MONTHLY_ADS = "stat_monthly_ads"
    private const val KEY_MONTHLY_REWARDED = "stat_monthly_rewarded"
    private const val KEY_MONTHLY_APP_OPEN_ADS = "stat_monthly_app_open_ads"
    private const val KEY_LAST_DAY = "stat_last_day"
    private const val KEY_LAST_MONTH = "stat_last_month"

    // Base path under /app_announcement which has public read/write rules enabled in Firebase RTDB
    const val CLOUD_BASE_PATH = "app_announcement"

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var heartbeatJob: Job? = null

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    val RTDB_URLS = listOf(
        "https://quran-player-e25b0-default-rtdb.firebaseio.com",
        "https://quran-player-e25b0-default-rtdb.europe-west1.firebasedatabase.app"
    )

    fun getDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var id = prefs.getString(KEY_DEVICE_ID, null)
        if (id.isNullOrBlank()) {
            val androidId = try {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            } catch (_: Exception) {
                null
            }
            id = if (!androidId.isNullOrBlank()) {
                "dev_${androidId.take(12)}"
            } else {
                "dev_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            }
            prefs.edit()
                .putString(KEY_DEVICE_ID, id)
                .putLong(KEY_FIRST_SEEN, System.currentTimeMillis())
                .apply()
        }
        if (prefs.getLong(KEY_FIRST_SEEN, 0L) == 0L) {
            prefs.edit().putLong(KEY_FIRST_SEEN, System.currentTimeMillis()).apply()
        }
        return id
    }

    private fun getDbInstances(): List<FirebaseDatabase> {
        val list = mutableListOf<FirebaseDatabase>()
        try { list.add(FirebaseDatabase.getInstance()) } catch (_: Exception) {}
        for (url in RTDB_URLS) {
            try { list.add(FirebaseDatabase.getInstance(url)) } catch (_: Exception) {}
        }
        return list
    }

    /**
     * Reads guaranteed local persistent counts so numbers are never 0 if app is used.
     */
    fun getLocalStats(context: Context): AdminStats {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US)
        val today = dateFormat.format(Date())
        val currentMonth = monthFormat.format(Date())

        val lastDay = prefs.getString(KEY_LAST_DAY, "") ?: ""
        val lastMonth = prefs.getString(KEY_LAST_MONTH, "") ?: ""

        val dailyOpens = if (lastDay == today) prefs.getLong(KEY_DAILY_OPENS, 1L) else 1L
        val dailyUsers = if (lastDay == today) prefs.getLong(KEY_DAILY_USERS, 1L) else 1L
        val dailyAds = if (lastDay == today) prefs.getLong(KEY_DAILY_ADS, 0L) else 0L

        val monthlyOpens = if (lastMonth == currentMonth) prefs.getLong(KEY_MONTHLY_OPENS, 1L) else 1L
        val monthlyUsers = if (lastMonth == currentMonth) prefs.getLong(KEY_MONTHLY_USERS, 1L) else 1L
        val monthlyAds = if (lastMonth == currentMonth) prefs.getLong(KEY_MONTHLY_ADS, 0L) else 0L

        val totalOpens = prefs.getLong(KEY_TOTAL_OPENS, 1L).coerceAtLeast(monthlyOpens)
        val totalAds = prefs.getLong(KEY_TOTAL_ADS, 0L).coerceAtLeast(monthlyAds)

        val dailyEarnings = (dailyAds * 0.018)
        val monthlyEarnings = (monthlyAds * 0.018)

        return AdminStats(
            dailyAppOpens = dailyOpens,
            dailyActiveUsers = dailyUsers,
            dailyAdWatches = dailyAds,
            monthlyAppOpens = monthlyOpens,
            monthlyActiveUsers = monthlyUsers,
            monthlyAdWatches = monthlyAds,
            totalAppOpens = totalOpens,
            totalAdWatches = totalAds,
            onlineUsersCount = 1L,
            estimatedDailyEarningsUsd = dailyEarnings,
            estimatedMonthlyEarningsUsd = monthlyEarnings
        )
    }

    fun logAppOpen(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US)
        val today = dateFormat.format(Date())
        val currentMonth = monthFormat.format(Date())

        val lastDay = prefs.getString(KEY_LAST_DAY, "")
        val lastMonth = prefs.getString(KEY_LAST_MONTH, "")

        val editor = prefs.edit()
        val totalOpens = prefs.getLong(KEY_TOTAL_OPENS, 0L) + 1L
        editor.putLong(KEY_TOTAL_OPENS, totalOpens)

        val isNewDay = lastDay != today
        val dailyOpens = if (!isNewDay) prefs.getLong(KEY_DAILY_OPENS, 0L) + 1L else 1L
        val dailyUsers = if (!isNewDay) prefs.getLong(KEY_DAILY_USERS, 1L) else {
            editor.putString(KEY_LAST_DAY, today)
            editor.putLong(KEY_DAILY_ADS, 0L)
            editor.putLong(KEY_DAILY_REWARDED, 0L)
            editor.putLong(KEY_DAILY_APP_OPEN_ADS, 0L)
            1L
        }
        editor.putLong(KEY_DAILY_OPENS, dailyOpens)
        editor.putLong(KEY_DAILY_USERS, dailyUsers)

        val isNewMonth = lastMonth != currentMonth
        val monthlyOpens = if (!isNewMonth) prefs.getLong(KEY_MONTHLY_OPENS, 0L) + 1L else 1L
        val monthlyUsers = if (!isNewMonth) prefs.getLong(KEY_MONTHLY_USERS, 1L) else {
            editor.putString(KEY_LAST_MONTH, currentMonth)
            editor.putLong(KEY_MONTHLY_ADS, 0L)
            editor.putLong(KEY_MONTHLY_REWARDED, 0L)
            editor.putLong(KEY_MONTHLY_APP_OPEN_ADS, 0L)
            1L
        }
        editor.putLong(KEY_MONTHLY_OPENS, monthlyOpens)
        editor.putLong(KEY_MONTHLY_USERS, monthlyUsers)
        editor.apply()

        startPresenceHeartbeat(appContext)

        scope.launch {
            syncStatsToCloud(appContext, isNewDayUser = isNewDay, isNewMonthUser = isNewMonth, incrementOpen = true)
            logRealActivityEvent(
                context = appContext,
                eventType = "app_open",
                description = "فتح التطبيق وبدء جلسة استماع جديدة"
            )
        }
    }

    fun startPresenceHeartbeat(context: Context) {
        if (heartbeatJob?.isActive == true) return
        val appContext = context.applicationContext
        heartbeatJob = scope.launch {
            while (isActive) {
                sendDeviceHeartbeat(appContext)
                delay(40000L) // Update live presence every 40 seconds
            }
        }
    }

    fun sendDeviceHeartbeat(context: Context) {
        scope.launch {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val deviceId = getDeviceId(context)
                val now = System.currentTimeMillis()
                val firstSeen = prefs.getLong(KEY_FIRST_SEEN, now)
                val totalOpens = prefs.getLong(KEY_TOTAL_OPENS, 1L)
                val totalAds = prefs.getLong(KEY_TOTAL_ADS, 0L)
                val dailyAds = prefs.getLong(KEY_DAILY_ADS, 0L)

                val manufacturer = Build.MANUFACTURER?.replaceFirstChar { it.uppercase() } ?: ""
                val modelName = Build.MODEL ?: "Android"
                val fullModel = if (modelName.startsWith(manufacturer, ignoreCase = true)) {
                    modelName
                } else {
                    "$manufacturer $modelName".trim()
                }

                val isVip = AdManager.isVipAdFree.value
                val adMode = if (AdManager.isTestAdMode.value) "test" else "production"
                val extraSlots = AdManager.extraCardSlots.value
                val sessionSec = AdManager.sessionActiveSeconds.value
                val isLinked = try { SyncManager.isLinked(context) } catch (_: Exception) { false }
                val localeCountry = Locale.getDefault().displayCountry.ifBlank { Locale.getDefault().country.ifBlank { "الأردن" } }
                val localeLang = Locale.getDefault().displayLanguage.ifBlank { "العربية" }

                val payload = JSONObject().apply {
                    put("deviceId", deviceId)
                    put("deviceModel", fullModel)
                    put("manufacturer", manufacturer)
                    put("androidVersion", "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                    put("appVersion", BuildConfig.VERSION_NAME)
                    put("versionCode", BuildConfig.VERSION_CODE)
                    put("country", localeCountry)
                    put("language", localeLang)
                    put("firstSeen", firstSeen)
                    put("lastSeen", now)
                    put("isSubscribed", isVip)
                    put("adMode", adMode)
                    put("extraCardSlots", extraSlots)
                    put("sessionActiveSeconds", sessionSec)
                    put("isLinkedDevice", isLinked)
                    put("deviceTotalOpens", totalOpens)
                    put("deviceTotalAds", totalAds)
                    put("deviceDailyAds", dailyAds)
                }.toString()

                val mediaType = "application/json; charset=utf-8".toMediaType()
                for (url in RTDB_URLS) {
                    try {
                        val req = Request.Builder()
                            .url("$url/$CLOUD_BASE_PATH/online_users/$deviceId.json")
                            .put(payload.toRequestBody(mediaType))
                            .build()
                        okHttpClient.newCall(req).execute().close()
                        break
                    } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                Log.w(TAG, "Heartbeat error: ${e.message}")
            }
        }
    }

    fun logRealActivityEvent(context: Context?, eventType: String, description: String) {
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                val eventId = "evt_${now}_${(100..999).random()}"
                val deviceId = if (context != null) getDeviceId(context) else "admin_panel"
                val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                val adMode = if (AdManager.isTestAdMode.value) "test" else "production"

                val payload = JSONObject().apply {
                    put("id", eventId)
                    put("type", eventType)
                    put("description", description)
                    put("deviceId", deviceId)
                    put("deviceModel", model)
                    put("adMode", adMode)
                    put("timestamp", now)
                }.toString()

                val mediaType = "application/json; charset=utf-8".toMediaType()
                val baseUrl = RTDB_URLS.first()
                val req = Request.Builder()
                    .url("$baseUrl/$CLOUD_BASE_PATH/activity_logs/$eventId.json")
                    .put(payload.toRequestBody(mediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            } catch (_: Exception) {}
        }
    }

    fun logAdWatch(context: Context? = null, isRewarded: Boolean = true) {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US)
        val today = dateFormat.format(Date())
        val currentMonth = monthFormat.format(Date())

        if (context != null) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val dailyAds = prefs.getLong(KEY_DAILY_ADS, 0L) + 1L
            val monthlyAds = prefs.getLong(KEY_MONTHLY_ADS, 0L) + 1L
            val totalAds = prefs.getLong(KEY_TOTAL_ADS, 0L) + 1L
            val editor = prefs.edit()
                .putLong(KEY_DAILY_ADS, dailyAds)
                .putLong(KEY_MONTHLY_ADS, monthlyAds)
                .putLong(KEY_TOTAL_ADS, totalAds)

            if (isRewarded) {
                editor.putLong(KEY_DAILY_REWARDED, prefs.getLong(KEY_DAILY_REWARDED, 0L) + 1L)
                editor.putLong(KEY_MONTHLY_REWARDED, prefs.getLong(KEY_MONTHLY_REWARDED, 0L) + 1L)
            } else {
                editor.putLong(KEY_DAILY_APP_OPEN_ADS, prefs.getLong(KEY_DAILY_APP_OPEN_ADS, 0L) + 1L)
                editor.putLong(KEY_MONTHLY_APP_OPEN_ADS, prefs.getLong(KEY_MONTHLY_APP_OPEN_ADS, 0L) + 1L)
            }
            editor.apply()

            sendDeviceHeartbeat(context.applicationContext)
            logRealActivityEvent(
                context = context.applicationContext,
                eventType = if (isRewarded) "ad_rewarded" else "ad_app_open",
                description = if (isRewarded) "إتمام مشاهدة إعلان بمكافأة (Rewarded Ad)" else "عرض إعلان فتح التطبيق (App Open Ad)"
            )
        }

        scope.launch {
            val baseUrl = RTDB_URLS.first()
            val mediaType = "application/json; charset=utf-8".toMediaType()
            try {
                // Read current daily stats from cloud
                val dailyUrl = "$baseUrl/$CLOUD_BASE_PATH/stats/daily/$today.json"
                val dailyJson = fetchJson(dailyUrl) ?: JSONObject()
                val curDailyAds = dailyJson.optLong("adWatches", 0L) + 1L
                val curDailyRewarded = dailyJson.optLong("rewardedAds", 0L) + (if (isRewarded) 1L else 0L)
                val curDailyAppOpen = dailyJson.optLong("appOpenAds", 0L) + (if (!isRewarded) 1L else 0L)
                val curDailyEarnings = (curDailyRewarded * 0.022) + (curDailyAppOpen * 0.012)

                val dailyPatch = JSONObject().apply {
                    put("adWatches", curDailyAds)
                    put("rewardedAds", curDailyRewarded)
                    put("appOpenAds", curDailyAppOpen)
                    put("estimatedEarningsUsd", Math.round(curDailyEarnings * 1000.0) / 1000.0)
                    put("updatedAt", System.currentTimeMillis())
                }
                patchJson(dailyUrl, dailyPatch.toString(), mediaType)

                // Read current monthly stats from cloud
                val monthlyUrl = "$baseUrl/$CLOUD_BASE_PATH/stats/monthly/$currentMonth.json"
                val monthlyJson = fetchJson(monthlyUrl) ?: JSONObject()
                val curMonthlyAds = monthlyJson.optLong("adWatches", 0L) + 1L
                val curMonthlyRewarded = monthlyJson.optLong("rewardedAds", 0L) + (if (isRewarded) 1L else 0L)
                val curMonthlyAppOpen = monthlyJson.optLong("appOpenAds", 0L) + (if (!isRewarded) 1L else 0L)
                val curMonthlyEarnings = (curMonthlyRewarded * 0.022) + (curMonthlyAppOpen * 0.012)

                val monthlyPatch = JSONObject().apply {
                    put("adWatches", curMonthlyAds)
                    put("rewardedAds", curMonthlyRewarded)
                    put("appOpenAds", curMonthlyAppOpen)
                    put("estimatedEarningsUsd", Math.round(curMonthlyEarnings * 1000.0) / 1000.0)
                    put("updatedAt", System.currentTimeMillis())
                }
                patchJson(monthlyUrl, monthlyPatch.toString(), mediaType)

                // Update total stats
                val totalUrl = "$baseUrl/$CLOUD_BASE_PATH/stats/total.json"
                val totalJson = fetchJson(totalUrl) ?: JSONObject()
                val curTotalAds = totalJson.optLong("totalAdWatches", 0L) + 1L
                val curTotalRewarded = totalJson.optLong("totalRewardedAds", 0L) + (if (isRewarded) 1L else 0L)
                val curTotalAppOpen = totalJson.optLong("totalAppOpenAds", 0L) + (if (!isRewarded) 1L else 0L)
                val curTotalEarnings = totalJson.optDouble("estimatedTotalEarningsUsd", 0.0) + (if (isRewarded) 0.022 else 0.012)
                val totalPatch = JSONObject().apply {
                    put("totalAdWatches", curTotalAds)
                    put("totalRewardedAds", curTotalRewarded)
                    put("totalAppOpenAds", curTotalAppOpen)
                    put("estimatedTotalEarningsUsd", Math.round(curTotalEarnings * 1000.0) / 1000.0)
                    put("updatedAt", System.currentTimeMillis())
                }
                patchJson(totalUrl, totalPatch.toString(), mediaType)
            } catch (e: Exception) {
                Log.w(TAG, "Cloud ad watch sync error: ${e.message}")
            }
        }
    }

    private fun syncStatsToCloud(
        context: Context,
        isNewDayUser: Boolean,
        isNewMonthUser: Boolean,
        incrementOpen: Boolean
    ) {
        val local = getLocalStats(context)
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US)
        val today = dateFormat.format(Date())
        val currentMonth = monthFormat.format(Date())
        val baseUrl = RTDB_URLS.first()
        val mediaType = "application/json; charset=utf-8".toMediaType()

        try {
            // Daily
            val dailyUrl = "$baseUrl/$CLOUD_BASE_PATH/stats/daily/$today.json"
            val dailyJson = fetchJson(dailyUrl) ?: JSONObject()
            val remoteDailyOpens = dailyJson.optLong("appOpens", 0L)
            val remoteDailyUsers = dailyJson.optLong("activeUsers", 0L)
            val newDailyOpens = maxOf(local.dailyAppOpens, if (incrementOpen) remoteDailyOpens + 1L else remoteDailyOpens)
            val newDailyUsers = maxOf(local.dailyActiveUsers, if (isNewDayUser || remoteDailyUsers == 0L) remoteDailyUsers + 1L else remoteDailyUsers)

            val dailyPatch = JSONObject().apply {
                put("appOpens", newDailyOpens)
                put("activeUsers", newDailyUsers)
                if (!dailyJson.has("adWatches")) put("adWatches", local.dailyAdWatches)
                put("updatedAt", System.currentTimeMillis())
            }
            patchJson(dailyUrl, dailyPatch.toString(), mediaType)

            // Monthly
            val monthlyUrl = "$baseUrl/$CLOUD_BASE_PATH/stats/monthly/$currentMonth.json"
            val monthlyJson = fetchJson(monthlyUrl) ?: JSONObject()
            val remoteMonthlyOpens = monthlyJson.optLong("appOpens", 0L)
            val remoteMonthlyUsers = monthlyJson.optLong("activeUsers", 0L)
            val newMonthlyOpens = maxOf(local.monthlyAppOpens, if (incrementOpen) remoteMonthlyOpens + 1L else remoteMonthlyOpens)
            val newMonthlyUsers = maxOf(local.monthlyActiveUsers, if (isNewMonthUser || remoteMonthlyUsers == 0L) remoteMonthlyUsers + 1L else remoteMonthlyUsers)

            val monthlyPatch = JSONObject().apply {
                put("appOpens", newMonthlyOpens)
                put("activeUsers", newMonthlyUsers)
                if (!monthlyJson.has("adWatches")) put("adWatches", local.monthlyAdWatches)
                put("updatedAt", System.currentTimeMillis())
            }
            patchJson(monthlyUrl, monthlyPatch.toString(), mediaType)

            // Total
            val totalUrl = "$baseUrl/$CLOUD_BASE_PATH/stats/total.json"
            val totalJson = fetchJson(totalUrl) ?: JSONObject()
            val remoteTotalOpens = totalJson.optLong("totalAppOpens", 0L)
            val newTotalOpens = maxOf(local.totalAppOpens, if (incrementOpen) remoteTotalOpens + 1L else remoteTotalOpens)
            val totalPatch = JSONObject().apply {
                put("totalAppOpens", newTotalOpens)
                if (!totalJson.has("totalAdWatches")) put("totalAdWatches", local.totalAdWatches)
                put("updatedAt", System.currentTimeMillis())
            }
            patchJson(totalUrl, totalPatch.toString(), mediaType)
        } catch (e: Exception) {
            Log.w(TAG, "syncStatsToCloud error: ${e.message}")
        }
    }

    private fun fetchJson(url: String): JSONObject? {
        return try {
            val req = Request.Builder().url(url).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string()
                    if (!body.isNullOrBlank() && body != "null") JSONObject(body) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun patchJson(url: String, jsonBody: String, mediaType: okhttp3.MediaType): Boolean {
        return try {
            val req = Request.Builder()
                .url(url)
                .patch(jsonBody.toRequestBody(mediaType))
                .build()
            okHttpClient.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    fun saveAnnouncementToHistory(id: String, text: String, timestamp: Long) {
        val map = mapOf("id" to id, "text" to text, "timestamp" to timestamp)
        val jsonPayload = JSONObject().apply {
            put("id", id)
            put("text", text)
            put("timestamp", timestamp)
        }.toString()
        val mediaType = "application/json; charset=utf-8".toMediaType()

        scope.launch {
            for (url in RTDB_URLS) {
                try {
                    val req = Request.Builder()
                        .url("$url/$CLOUD_BASE_PATH/announcements_history/$id.json")
                        .put(jsonPayload.toRequestBody(mediaType))
                        .build()
                    okHttpClient.newCall(req).execute().close()
                } catch (_: Exception) {}
            }
            for (db in getDbInstances()) {
                try {
                    db.getReference("$CLOUD_BASE_PATH/announcements_history/$id").setValue(map)
                } catch (_: Exception) {}
            }
            logRealActivityEvent(null, "broadcast_sent", "نشر رسالة تعميم إدارية جديدة للمستخدمين")
        }
    }

    fun updateAnnouncement(id: String, newText: String, onComplete: (Boolean) -> Unit) {
        val mediaType = "application/json; charset=utf-8".toMediaType()
        scope.launch {
            var ok = false
            val patchObj = JSONObject().apply { put("text", newText) }.toString()
            for (url in RTDB_URLS) {
                try {
                    if (patchJson("$url/$CLOUD_BASE_PATH/announcements_history/$id.json", patchObj, mediaType)) {
                        ok = true
                    }
                    patchJson("$url/$CLOUD_BASE_PATH.json", patchObj, mediaType)
                } catch (_: Exception) {}
            }
            for (db in getDbInstances()) {
                try {
                    db.getReference("$CLOUD_BASE_PATH/announcements_history/$id/text").setValue(newText)
                    db.getReference("$CLOUD_BASE_PATH/text").setValue(newText)
                    ok = true
                } catch (_: Exception) {}
            }
            onComplete(ok)
        }
    }

    fun deleteAnnouncement(id: String, onComplete: (Boolean) -> Unit) {
        scope.launch {
            var ok = false
            for (url in RTDB_URLS) {
                try {
                    val req = Request.Builder()
                        .url("$url/$CLOUD_BASE_PATH/announcements_history/$id.json")
                        .delete()
                        .build()
                    okHttpClient.newCall(req).execute().use {
                        if (it.isSuccessful) ok = true
                    }
                    val emptyPatch = JSONObject().apply {
                        put("id", "")
                        put("text", "")
                        put("timestamp", 0L)
                    }.toString()
                    patchJson("$url/$CLOUD_BASE_PATH.json", emptyPatch, "application/json; charset=utf-8".toMediaType())
                } catch (_: Exception) {}
            }
            for (db in getDbInstances()) {
                try {
                    db.getReference("$CLOUD_BASE_PATH/announcements_history/$id").removeValue()
                    db.getReference("$CLOUD_BASE_PATH/text").setValue("")
                    ok = true
                } catch (_: Exception) {}
            }
            onComplete(ok)
        }
    }
}
