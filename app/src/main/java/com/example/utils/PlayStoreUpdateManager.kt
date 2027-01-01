package com.example.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import com.example.BuildConfig
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpdateAvailable(
        val packageName: String,
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latestVersionName: String?,
        val latestVersionCode: Int?,
        val source: String
    ) : UpdateCheckState()
    data class UpToDate(
        val packageName: String,
        val currentVersionName: String,
        val currentVersionCode: Int
    ) : UpdateCheckState()
    data class Error(
        val packageName: String,
        val currentVersionName: String,
        val message: String
    ) : UpdateCheckState()
}

object PlayStoreUpdateManager {
    private const val TAG = "PlayStoreUpdateManager"
    private const val AUTO_CHECK_INTERVAL_MS = 15 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isChecking = AtomicBoolean(false)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val _updateState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    private val _showUpdatePage = MutableStateFlow(false)
    val showUpdatePage: StateFlow<Boolean> = _showUpdatePage.asStateFlow()

    @Volatile
    private var lastCheckTimestampMs: Long = 0L

    @Volatile
    private var dismissedVersionKey: String? = null

    private val versionFormatRegex = Regex("""^\d+(?:\.\d+){1,3}$""")
    private val playStoreVersionPatterns = listOf(
        Regex("""\[\[\["(\d+(?:\.\d+){1,3})"]]]"""),
        Regex(""""softwareVersion"\s*:\s*"(\d+(?:\.\d+){1,3})""""),
        Regex("""Current Version</div><span[^>]*><div[^>]*><span[^>]*>(\d+(?:\.\d+){1,3})</span>""")
    )

    internal fun extractPlayStoreVersionName(html: String): String? {
        if (html.isBlank()) return null
        for (pattern in playStoreVersionPatterns) {
            val match = pattern.find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!match.isNullOrEmpty() && versionFormatRegex.matches(match)) {
                return match
            }
        }
        return null
    }

    internal fun compareVersions(remote: String, local: String): Int {
        val remoteParts = remote.trim().split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val localParts = local.trim().split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }

    internal fun buildPlayStoreMarketIntent(packageName: String): Intent {
        return Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
            setPackage("com.android.vending")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    internal fun buildPlayStoreWebIntent(packageName: String): Intent {
        return Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openAppInPlayStore(context: Context, packageName: String = context.packageName) {
        try {
            context.startActivity(buildPlayStoreMarketIntent(packageName))
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(buildPlayStoreWebIntent(packageName))
            } catch (e: Exception) {
                Toast.makeText(context, "تعذر فتح متجر Google Play", Toast.LENGTH_SHORT).show()
                Log.e(TAG, "Failed to open Play Store web page", e)
            }
        } catch (e: Exception) {
            try {
                context.startActivity(buildPlayStoreWebIntent(packageName))
            } catch (_: Exception) {
                Toast.makeText(context, "تعذر فتح متجر Google Play", Toast.LENGTH_SHORT).show()
                Log.e(TAG, "Failed to open Play Store", e)
            }
        }
    }

    fun openUpdatePageManually(context: Context) {
        _showUpdatePage.value = true
        checkForUpdates(context, force = true)
    }

    fun dismissUpdatePage() {
        val current = _updateState.value
        if (current is UpdateCheckState.UpdateAvailable) {
            dismissedVersionKey = buildVersionKey(current.latestVersionName, current.latestVersionCode)
        }
        _showUpdatePage.value = false
    }

    fun checkForUpdates(context: Context, force: Boolean = false) {
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckTimestampMs < AUTO_CHECK_INTERVAL_MS && _updateState.value !is UpdateCheckState.Idle) {
            return
        }
        if (!isChecking.compareAndSet(false, true)) return

        lastCheckTimestampMs = now
        val pkgName = appContext.packageName
        val currentVersionName = BuildConfig.VERSION_NAME
        val currentVersionCode = BuildConfig.VERSION_CODE

        if (force) {
            _updateState.value = UpdateCheckState.Checking
        }

        try {
            val appUpdateManager = AppUpdateManagerFactory.create(appContext)
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
                        val availableCode = info.availableVersionCode()
                        val availableState = UpdateCheckState.UpdateAvailable(
                            packageName = pkgName,
                            currentVersionName = currentVersionName,
                            currentVersionCode = currentVersionCode,
                            latestVersionName = null,
                            latestVersionCode = availableCode,
                            source = "google_play_api"
                        )
                        _updateState.value = availableState
                        maybeShowAutoUpdatePage(availableState.latestVersionName, availableCode, force)

                        // Optionally enrich with published version name by package name
                        scope.launch {
                            val remoteName = fetchVersionFromPlayStorePage(pkgName)
                            if (remoteName != null) {
                                _updateState.value = availableState.copy(latestVersionName = remoteName)
                            }
                            isChecking.set(false)
                        }
                    } else {
                        scope.launch {
                            checkPlayStoreListingFallback(
                                packageName = pkgName,
                                currentVersionName = currentVersionName,
                                currentVersionCode = currentVersionCode,
                                force = force,
                                treatNotFoundAsUpToDate = true
                            )
                        }
                    }
                }
                .addOnFailureListener { e ->
                    Log.d(TAG, "Play In-App Update API unavailable, falling back to package lookup: ${e.message}")
                    scope.launch {
                        checkPlayStoreListingFallback(
                            packageName = pkgName,
                            currentVersionName = currentVersionName,
                            currentVersionCode = currentVersionCode,
                            force = force,
                            treatNotFoundAsUpToDate = false
                        )
                    }
                }
        } catch (e: Exception) {
            Log.d(TAG, "Play In-App Update API error, falling back to package lookup: ${e.message}")
            scope.launch {
                checkPlayStoreListingFallback(
                    packageName = pkgName,
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                    force = force,
                    treatNotFoundAsUpToDate = false
                )
            }
        }
    }

    private fun checkPlayStoreListingFallback(
        packageName: String,
        currentVersionName: String,
        currentVersionCode: Int,
        force: Boolean,
        treatNotFoundAsUpToDate: Boolean
    ) {
        try {
            val remoteVersion = fetchVersionFromPlayStorePage(packageName)
            when {
                remoteVersion != null && compareVersions(remoteVersion, currentVersionName) > 0 -> {
                    val state = UpdateCheckState.UpdateAvailable(
                        packageName = packageName,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode,
                        latestVersionName = remoteVersion,
                        latestVersionCode = null,
                        source = "play_store_page"
                    )
                    _updateState.value = state
                    maybeShowAutoUpdatePage(remoteVersion, null, force)
                }
                remoteVersion != null || treatNotFoundAsUpToDate -> {
                    _updateState.value = UpdateCheckState.UpToDate(
                        packageName = packageName,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode
                    )
                }
                force -> {
                    _updateState.value = UpdateCheckState.UpToDate(
                        packageName = packageName,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode
                    )
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Play Store package check failed: ${e.message}")
            if (force) {
                _updateState.value = UpdateCheckState.Error(
                    packageName = packageName,
                    currentVersionName = currentVersionName,
                    message = "تعذر التحقق من متجر Google Play حالياً. يرجى التأكد من الاتصال بالإنترنت."
                )
            }
        } finally {
            isChecking.set(false)
        }
    }

    private fun fetchVersionFromPlayStorePage(packageName: String): String? {
        val url = "https://play.google.com/store/apps/details?id=${Uri.encode(packageName)}&hl=en&gl=US"
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.d(TAG, "Play Store returned HTTP ${response.code} for $packageName")
                return null
            }
            val body = response.body?.string().orEmpty()
            return extractPlayStoreVersionName(body)
        }
    }

    private fun maybeShowAutoUpdatePage(versionName: String?, versionCode: Int?, force: Boolean) {
        val key = buildVersionKey(versionName, versionCode)
        if (force || dismissedVersionKey != key) {
            _showUpdatePage.value = true
        }
    }

    private fun buildVersionKey(versionName: String?, versionCode: Int?): String {
        return "${versionName.orEmpty()}_${versionCode ?: -1}"
    }
}
