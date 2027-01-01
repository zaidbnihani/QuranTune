package com.example.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class PromoRedeemResult {
    data class Success(val message: String, val expiresAtMillis: Long) : PromoRedeemResult()
    data class Expired(val message: String) : PromoRedeemResult()
    data class AlreadyUsed(val message: String) : PromoRedeemResult()
    data class Invalid(val message: String) : PromoRedeemResult()
    data class NetworkError(val message: String) : PromoRedeemResult()
}

/**
 * Manages the 7-day Ad-Removal Promo Code ("QURAN7"):
 * 1. Global redemption window is strictly 7 days (tracked in Firebase RTDB with trusted HTTP server Date).
 *    After 7 days, any new user attempting to enter the code receives an Expired response.
 * 2. Upon valid redemption, removes ads & unlocks VIP features for 7 full days for that user,
 *    and automatically expires after 7 days.
 */
object PromoCodeManager {
    private const val TAG = "PromoCodeManager"

    // Official 7-Day Ad-Removal Promo Code
    const val ACTIVE_PROMO_CODE = "QURAN7"
    const val LIFETIME_PROMO_CODE = "QURANVIP"
    const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L
    const val LIFETIME_EXPIRES_AT = Long.MAX_VALUE

    private const val RTDB_PROMO_BASE_URL =
        "https://quran-player-e25b0-default-rtdb.firebaseio.com/app_announcement/promo_codes"

    private const val PREFS_NAME = "quran_promo_prefs"
    private const val KEY_PROMO_EXPIRES_AT = "promo_ad_free_until"
    private const val KEY_PROMO_ACTIVATED_SERVER_TIME = "promo_activated_server_time"
    private const val KEY_PROMO_ACTIVATED_ELAPSED = "promo_activated_elapsed"
    private const val KEY_PROMO_CODE_USED = "promo_code_used"
    private const val KEY_REDEEMED_CODES = "redeemed_codes_set"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val _isPromoActive = MutableStateFlow(false)
    val isPromoActive: StateFlow<Boolean> = _isPromoActive.asStateFlow()

    private val _remainingMillis = MutableStateFlow(0L)
    val remainingMillis: StateFlow<Long> = _remainingMillis.asStateFlow()

    private val _activeCodeLabel = MutableStateFlow<String?>(null)
    val activeCodeLabel: StateFlow<String?> = _activeCodeLabel.asStateFlow()

    private fun normalizeCode(raw: String): String {
        val arabicToLatin = mapOf(
            '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
            '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9'
        )
        return raw.trim()
            .map { arabicToLatin[it] ?: it }
            .joinToString("")
            .replace(" ", "")
            .replace("-", "")
            .uppercase()
    }

    /**
     * Synchronous check for whether the user's 7-day promo ad-free period is currently active.
     */
    fun refreshLocalStatus(context: Context, trustedNowMillis: Long? = null): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val expiresAt = prefs.getLong(KEY_PROMO_EXPIRES_AT, 0L)
        if (expiresAt <= 0L) {
            _isPromoActive.value = false
            _remainingMillis.value = 0L
            _activeCodeLabel.value = null
            return false
        }

        if (expiresAt == LIFETIME_EXPIRES_AT) {
            _isPromoActive.value = true
            _remainingMillis.value = LIFETIME_EXPIRES_AT
            _activeCodeLabel.value = prefs.getString(KEY_PROMO_CODE_USED, LIFETIME_PROMO_CODE)
            return true
        }

        // Compute best-effort current time protecting against backward clock tampering within same boot
        val activatedServerTime = prefs.getLong(KEY_PROMO_ACTIVATED_SERVER_TIME, 0L)
        val activatedElapsed = prefs.getLong(KEY_PROMO_ACTIVATED_ELAPSED, 0L)
        val currentElapsed = SystemClock.elapsedRealtime()
        val monotonicEstimate = if (activatedServerTime > 0L && currentElapsed >= activatedElapsed) {
            activatedServerTime + (currentElapsed - activatedElapsed)
        } else {
            0L
        }

        val now = maxOf(
            trustedNowMillis ?: 0L,
            System.currentTimeMillis(),
            monotonicEstimate
        )

        val remaining = expiresAt - now
        return if (remaining > 0L) {
            _isPromoActive.value = true
            _remainingMillis.value = remaining
            _activeCodeLabel.value = prefs.getString(KEY_PROMO_CODE_USED, ACTIVE_PROMO_CODE)
            true
        } else {
            // Promo period has ended — clear active expiration
            prefs.edit()
                .remove(KEY_PROMO_EXPIRES_AT)
                .remove(KEY_PROMO_ACTIVATED_SERVER_TIME)
                .remove(KEY_PROMO_ACTIVATED_ELAPSED)
                .remove(KEY_PROMO_CODE_USED)
                .apply()
            _isPromoActive.value = false
            _remainingMillis.value = 0L
            _activeCodeLabel.value = null
            false
        }
    }

    /**
     * Background check against server HTTP Date to ensure expired promo codes turn off reliably.
     */
    suspend fun verifyWithServerTime(context: Context): Boolean = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val expiresAt = prefs.getLong(KEY_PROMO_EXPIRES_AT, 0L)
        if (expiresAt <= 0L || expiresAt == LIFETIME_EXPIRES_AT) {
            return@withContext refreshLocalStatus(context)
        }
        val serverNow = fetchServerTimeMillis()
        val active = refreshLocalStatus(context, serverNow)
        withContext(Dispatchers.Main) {
            AdManager.refreshVipStatus(context)
        }
        active
    }

    private fun fetchServerTimeMillis(): Long? {
        return try {
            val req = Request.Builder()
                .url("$RTDB_PROMO_BASE_URL/$ACTIVE_PROMO_CODE.json")
                .head()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                resp.headers.getDate("Date")?.time
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch server time: ${e.message}")
            null
        }
    }

    /**
     * Redeems the user-entered promo code.
     * - Checks global 7-day redemption deadline on Firebase RTDB (initializing it on first use).
     * - Rejects expired codes (> 7 days since code creation).
     * - Rejects duplicate redemptions on the same device.
     * - Activates 7 days of Ad-Free experience immediately.
     */
    suspend fun redeemCode(context: Context, rawCode: String): PromoRedeemResult = withContext(Dispatchers.IO) {
        val code = normalizeCode(rawCode)
        if (code.isBlank()) {
            return@withContext PromoRedeemResult.Invalid("يرجى كتابة كود إزالة الإعلانات أولاً.")
        }

        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val usedCodes = prefs.getStringSet(KEY_REDEEMED_CODES, emptySet())?.toMutableSet() ?: mutableSetOf()

        if (usedCodes.contains(code)) {
            val stillActive = refreshLocalStatus(appCtx)
            val msg = if (stillActive) {
                "هذا الكود مفعّل بالفعل على جهازك (${formatRemainingArabic(_remainingMillis.value)})."
            } else {
                "لقد استخدمت هذا الكود مسبقاً على هذا الجهاز وانتهت مدته."
            }
            return@withContext PromoRedeemResult.AlreadyUsed(msg)
        }

        // Query Firebase RTDB for this code (also fetches trusted HTTP server Date header)
        val url = "$RTDB_PROMO_BASE_URL/$code.json"
        var serverNow: Long? = null
        var remoteJson: JSONObject? = null

        try {
            val getReq = Request.Builder().url(url).get().build()
            httpClient.newCall(getReq).execute().use { resp ->
                serverNow = resp.headers.getDate("Date")?.time
                if (!resp.isSuccessful) {
                    return@withContext PromoRedeemResult.NetworkError("تعذر التحقق من الكود حالياً، تأكد من اتصال الإنترنت.")
                }
                val body = resp.body?.string()?.trim()
                if (!body.isNullOrBlank() && body != "null") {
                    remoteJson = JSONObject(body)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Network error redeeming promo code: ${e.message}")
            return@withContext PromoRedeemResult.NetworkError("يرجى الاتصال بالإنترنت للتحقق من صلاحية الكود.")
        }

        val trustedNow = serverNow ?: System.currentTimeMillis()

        // Determine validity window & benefit duration
        val redeemExpiresAt: Long
        val isLifetime: Boolean
        val durationDays: Int
        val benefitDurationMs: Long

        if (remoteJson != null) {
            val isActive = remoteJson!!.optBoolean("active", true)
            redeemExpiresAt = remoteJson!!.optLong("redeemExpiresAt", 0L)
            val rawDays = remoteJson!!.optInt("durationDays", 7)
            isLifetime = remoteJson!!.optBoolean("lifetime", false) || rawDays <= 0 || rawDays >= 36500
            durationDays = if (isLifetime) 0 else rawDays.coerceIn(1, 3650)
            benefitDurationMs = if (isLifetime) 0L else durationDays * 24L * 60L * 60L * 1000L

            if (!isActive || (redeemExpiresAt > 0L && trustedNow > redeemExpiresAt)) {
                return@withContext PromoRedeemResult.Expired(
                    "انتهت صلاحية هذا الكود!"
                )
            }
        } else if (code == ACTIVE_PROMO_CODE) {
            // First-ever activation of the built-in 7-day code: lock global 7-day window in Firebase RTDB
            val newRedeemExpiresAt = trustedNow + SEVEN_DAYS_MS
            redeemExpiresAt = newRedeemExpiresAt
            isLifetime = false
            durationDays = 7
            benefitDurationMs = SEVEN_DAYS_MS

            try {
                val payload = JSONObject().apply {
                    put("code", ACTIVE_PROMO_CODE)
                    put("active", true)
                    put("createdAt", trustedNow)
                    put("redeemExpiresAt", newRedeemExpiresAt)
                    put("durationDays", 7)
                }
                val putReq = Request.Builder()
                    .url(url)
                    .put(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(putReq).execute().use { /* persisted globally */ }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist initial promo window: ${e.message}")
            }
        } else {
            return@withContext PromoRedeemResult.Invalid("الكود غير صحيح. يرجى التأكد من كتابة الكود بشكل سليم.")
        }

        // Activate ad-free experience (forever or for configured duration)
        val userAdFreeUntil = if (isLifetime) LIFETIME_EXPIRES_AT else (trustedNow + benefitDurationMs)
        usedCodes.add(code)

        prefs.edit()
            .putLong(KEY_PROMO_EXPIRES_AT, userAdFreeUntil)
            .putLong(KEY_PROMO_ACTIVATED_SERVER_TIME, trustedNow)
            .putLong(KEY_PROMO_ACTIVATED_ELAPSED, SystemClock.elapsedRealtime())
            .putString(KEY_PROMO_CODE_USED, code)
            .putStringSet(KEY_REDEEMED_CODES, usedCodes)
            .apply()

        refreshLocalStatus(appCtx, trustedNow)

        withContext(Dispatchers.Main) {
            AdManager.refreshVipStatus(appCtx)
        }

        val successMessage = if (isLifetime) {
            "تم تفعيل الكود بنجاح! تم إزالة جميع الإعلانات للأبد."
        } else {
            "تم تفعيل الكود بنجاح! تم إزالة جميع الإعلانات لمدة $durationDays يوماً."
        }

        return@withContext PromoRedeemResult.Success(
            message = successMessage,
            expiresAtMillis = userAdFreeUntil
        )
    }

    fun formatRemainingArabic(remainingMs: Long): String {
        if (remainingMs == LIFETIME_EXPIRES_AT) return "مفعّل للأبد"
        if (remainingMs <= 0L) return "منتهي"
        val totalHours = remainingMs / (60L * 60L * 1000L)
        val days = totalHours / 24L
        val hours = totalHours % 24L
        return when {
            days > 0L && hours > 0L -> "متبقي $days يوم و $hours ساعة"
            days > 0L -> "متبقي $days يوم"
            hours > 0L -> "متبقي $hours ساعة"
            else -> "متبقي أقل من ساعة"
        }
    }
}
