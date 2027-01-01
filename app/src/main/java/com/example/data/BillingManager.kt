package com.example.data

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.android.billingclient.api.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages Google Play In-App Billing for Subscriptions.
 * Product ID: "remove_ads_from_the_app"
 * Base Plan ID: "remove-ads-from-the-app" (1 Month Prepaid)
 * Fallback Legacy Product ID: "remove_ads_monthly"
 *
 * Automatically verifies subscription on startup, verifies cryptographic signatures
 * against the Google Play Licensing Public Key, acknowledges purchases,
 * and enables unlimited card creation & VIP Ad-Free mode in AdManager.
 */
object BillingManager : PurchasesUpdatedListener {
    private const val TAG = "BillingManager"

    // Google Play Console Product & Plan IDs
    const val PRODUCT_ID_REMOVE_ADS = "remove_ads_from_the_app"
    const val PRODUCT_ID_REMOVE_ADS_LEGACY = "remove_ads_monthly"
    const val BASE_PLAN_ID_REMOVE_ADS = "remove-ads-from-the-app"

    // Base64 RSA Public Key for Google Play Licensing
    const val GOOGLE_PLAY_PUBLIC_KEY =
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA5EJleOi1RbAf2lREveKFdG8PtrdXfnIpfEpHSKsASoCYrCc7J4j4rP08dma/sfMXP42qfAZk26w8dayUGCq2R9gSg9w6DSyVEs44wzWhabEakT+hshVxvGI8H/zMaa8Ez5qzOY78FVzzTfeXBENN2HI2h7mwGtsi/9kz/xKachPNQ/qXHkuC26xl0l1/k6o9QyLWx9OUSGLkXyTevyiPUNHFcbgpl0qypDE6of2oEcRu252d2CqMZtdNgD8Y6XJa1O5ZPi+3t7f7P59YSrXNAaxMpabzMlSFazrEaO5TaN+F8ZRbfaYhK+wVs/ksCcn3/lTZMke9i5OwiceMVH/ewwIDAQAB"

    private const val PREFS_NAME = "quran_billing_prefs"
    private const val KEY_IS_SUBSCRIBED = "is_monthly_subscribed_ad_free"
    private const val KEY_LAST_PURCHASE_TOKEN = "last_purchase_token"

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var billingClient: BillingClient? = null
    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null

    // Subscription status
    private val _isSubscribed = MutableStateFlow(false)
    val isSubscribed: StateFlow<Boolean> = _isSubscribed.asStateFlow()

    // Billing client connection readiness
    private val _isBillingReady = MutableStateFlow(false)
    val isBillingReady: StateFlow<Boolean> = _isBillingReady.asStateFlow()

    // Subscription details from Google Play Store
    private val _productDetails = MutableStateFlow<ProductDetails?>(null)
    val productDetails: StateFlow<ProductDetails?> = _productDetails.asStateFlow()

    // Formatted localized price (defaults to 2.50 د.أ / شهرياً)
    private val _formattedPrice = MutableStateFlow<String?>("2.50 د.أ / شهرياً")
    val formattedPrice: StateFlow<String?> = _formattedPrice.asStateFlow()

    // Status or feedback message
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun initialize(context: Context) {
        if (appContext != null && billingClient != null) {
            checkActivePurchases()
            return
        }
        val app = context.applicationContext
        appContext = app
        prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Load cached subscription state
        val cachedSubscribed = prefs?.getBoolean(KEY_IS_SUBSCRIBED, false) ?: false
        if (cachedSubscribed) {
            _isSubscribed.value = true
            AdManager.setVipAdFree(true)
        }

        buildBillingClient(app)
        startConnection()
    }

    private fun buildBillingClient(context: Context) {
        val pendingParams = PendingPurchasesParams.newBuilder()
            .enableOneTimeProducts()
            .build()

        billingClient = BillingClient.newBuilder(context)
            .setListener(this)
            .enablePendingPurchases(pendingParams)
            .build()
    }

    fun startConnection(onReady: (() -> Unit)? = null) {
        val client = billingClient ?: return
        if (client.isReady) {
            _isBillingReady.value = true
            querySubscriptionProductDetails()
            checkActivePurchases()
            onReady?.invoke()
            return
        }

        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.d(TAG, "BillingClient connected successfully")
                    _isBillingReady.value = true
                    querySubscriptionProductDetails()
                    checkActivePurchases()
                    onReady?.invoke()
                } else {
                    Log.w(TAG, "Billing setup failed with code: ${billingResult.responseCode} - ${billingResult.debugMessage}")
                    _isBillingReady.value = false
                    scheduleReconnect()
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w(TAG, "Billing service disconnected, will retry...")
                _isBillingReady.value = false
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        scope.launch {
            delay(5000L)
            val client = billingClient
            if (client != null && !client.isReady) {
                startConnection()
            }
        }
    }

    /**
     * Queries details for the subscription products from Google Play.
     */
    fun querySubscriptionProductDetails() {
        val client = billingClient
        if (client == null || !client.isReady) return

        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_REMOVE_ADS)
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_REMOVE_ADS_LEGACY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, queryResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                // Find primary product first, then legacy
                val details = queryResult.productDetailsList.firstOrNull { it.productId == PRODUCT_ID_REMOVE_ADS }
                    ?: queryResult.productDetailsList.firstOrNull { it.productId == PRODUCT_ID_REMOVE_ADS_LEGACY }
                    ?: queryResult.productDetailsList.firstOrNull()

                _productDetails.value = details

                if (details != null) {
                    val offer = details.subscriptionOfferDetails?.find { it.basePlanId == BASE_PLAN_ID_REMOVE_ADS }
                        ?: details.subscriptionOfferDetails?.firstOrNull()
                    val pricingPhase = offer?.pricingPhases?.pricingPhaseList?.firstOrNull()
                    val price = pricingPhase?.formattedPrice ?: "2.50 د.أ"
                    _formattedPrice.value = "$price / شهرياً"
                    Log.d(TAG, "Loaded subscription product: ${details.productId}, price: $price, basePlan: ${offer?.basePlanId}")
                } else {
                    Log.d(TAG, "No product details returned for subscription IDs ($PRODUCT_ID_REMOVE_ADS, $PRODUCT_ID_REMOVE_ADS_LEGACY)")
                }
            } else {
                Log.w(TAG, "queryProductDetailsAsync failed: ${billingResult.responseCode} - ${billingResult.debugMessage}")
            }
        }
    }

    /**
     * Checks if user has an active subscription in Google Play.
     */
    fun checkActivePurchases(onComplete: ((Boolean) -> Unit)? = null) {
        val client = billingClient
        if (client == null || !client.isReady) {
            onComplete?.invoke(_isSubscribed.value)
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val activeSubscription = purchases.find { purchase ->
                    val isOurProduct = purchase.products.contains(PRODUCT_ID_REMOVE_ADS) ||
                            purchase.products.contains(PRODUCT_ID_REMOVE_ADS_LEGACY)
                    val isPurchased = purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    val isSignatureValid = Security.verifyPurchase(
                        GOOGLE_PLAY_PUBLIC_KEY,
                        purchase.originalJson,
                        purchase.signature
                    )
                    isOurProduct && isPurchased && isSignatureValid
                }

                if (activeSubscription != null) {
                    Log.d(TAG, "Found active subscription: ${activeSubscription.orderId}")
                    setSubscriptionActive(true, activeSubscription.purchaseToken)
                    if (!activeSubscription.isAcknowledged) {
                        acknowledgePurchase(activeSubscription)
                    }
                    onComplete?.invoke(true)
                } else {
                    Log.d(TAG, "No active verified subscription found")
                    // If previously subscribed through Google Play, revoke unless build default is ad free
                    if (_isSubscribed.value && !AdManager.isBuildAdFree) {
                        setSubscriptionActive(false, null)
                    }
                    onComplete?.invoke(false)
                }
            } else {
                Log.w(TAG, "queryPurchasesAsync failed: ${billingResult.responseCode} - ${billingResult.debugMessage}")
                onComplete?.invoke(_isSubscribed.value)
            }
        }
    }

    private fun setSubscriptionActive(active: Boolean, token: String?) {
        _isSubscribed.value = active
        prefs?.edit()?.apply {
            putBoolean(KEY_IS_SUBSCRIBED, active)
            if (token != null) putString(KEY_LAST_PURCHASE_TOKEN, token)
            apply()
        }

        if (active) {
            // Disable all ads globally and unlock unlimited card slots
            AdManager.setVipAdFree(true)
            _statusMessage.value = "الاشتراك نشط: تم تعطيل جميع الإعلانات وفتح بطاقات غير محدودة بنجاح."
        } else {
            if (!AdManager.isBuildAdFree) {
                AdManager.setVipAdFree(false)
            }
        }
    }

    /**
     * Initiates the purchase flow in the given Activity.
     */
    fun launchSubscriptionPurchase(activity: Activity, onResult: (Boolean, String?) -> Unit) {
        val client = billingClient
        if (client == null || !client.isReady) {
            startConnection {
                launchSubscriptionPurchase(activity, onResult)
            }
            return
        }

        val details = _productDetails.value
        if (details == null) {
            // Try to re-query details first
            val productList = listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRODUCT_ID_REMOVE_ADS)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build(),
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRODUCT_ID_REMOVE_ADS_LEGACY)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            )
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(productList)
                .build()

            client.queryProductDetailsAsync(params) { billingResult, queryResult ->
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    val fetched = queryResult.productDetailsList.firstOrNull { it.productId == PRODUCT_ID_REMOVE_ADS }
                        ?: queryResult.productDetailsList.firstOrNull { it.productId == PRODUCT_ID_REMOVE_ADS_LEGACY }
                        ?: queryResult.productDetailsList.firstOrNull()

                    _productDetails.value = fetched
                    if (fetched != null) {
                        scope.launch {
                            launchFlowInternal(activity, fetched, onResult)
                        }
                    } else {
                        onResult(false, "لم يتم العثور على اشتراك إزالة الإعلانات في Google Play حالياً.")
                    }
                } else {
                    onResult(false, "تعذر الاتصال بمتجر Google Play (${billingResult.responseCode}).")
                }
            }
            return
        }

        launchFlowInternal(activity, details, onResult)
    }

    private fun launchFlowInternal(
        activity: Activity,
        details: ProductDetails,
        onResult: (Boolean, String?) -> Unit
    ) {
        val client = billingClient ?: return
        val offer = details.subscriptionOfferDetails?.find { it.basePlanId == BASE_PLAN_ID_REMOVE_ADS }
            ?: details.subscriptionOfferDetails?.firstOrNull()
        val offerToken = offer?.offerToken ?: ""

        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
                .apply {
                    if (offerToken.isNotEmpty()) {
                        setOfferToken(offerToken)
                    }
                }
                .build()
        )

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        val response = client.launchBillingFlow(activity, flowParams)
        if (response.responseCode == BillingClient.BillingResponseCode.OK) {
            onResult(true, null)
        } else {
            val msg = when (response.responseCode) {
                BillingClient.BillingResponseCode.USER_CANCELED -> "تم إلغاء عملية الشراء."
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                    checkActivePurchases()
                    "أنت مشترك بالفعل في إزالة الإعلانات."
                }
                else -> "فشل بدء عملية الشراء: كود ${response.responseCode}"
            }
            onResult(false, msg)
        }
    }

    /**
     * Restore purchases on user request.
     */
    fun restorePurchases(onComplete: (Boolean, String) -> Unit) {
        val client = billingClient
        if (client == null || !client.isReady) {
            startConnection {
                restorePurchases(onComplete)
            }
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val activeSubscription = purchases.find { purchase ->
                    val isOurProduct = purchase.products.contains(PRODUCT_ID_REMOVE_ADS) ||
                            purchase.products.contains(PRODUCT_ID_REMOVE_ADS_LEGACY)
                    val isPurchased = purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    val isSignatureValid = Security.verifyPurchase(
                        GOOGLE_PLAY_PUBLIC_KEY,
                        purchase.originalJson,
                        purchase.signature
                    )
                    isOurProduct && isPurchased && isSignatureValid
                }

                if (activeSubscription != null) {
                    setSubscriptionActive(true, activeSubscription.purchaseToken)
                    if (!activeSubscription.isAcknowledged) {
                        acknowledgePurchase(activeSubscription)
                    }
                    onComplete(true, "تم استعادة اشتراك إزالة الإعلانات وبطاقات بلا حدود بنجاح!")
                } else {
                    onComplete(false, "لم يتم العثور على اشتراكات نشطة مسجلة بهذا الحساب.")
                }
            } else {
                onComplete(false, "فشل التحقق من الاشتراكات: ${billingResult.debugMessage}")
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    for (purchase in purchases) {
                        handlePurchase(purchase)
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                Log.d(TAG, "User canceled purchase")
                _statusMessage.value = "تم إلغاء الشراء."
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                Log.d(TAG, "Item already owned")
                checkActivePurchases()
            }
            else -> {
                Log.w(TAG, "onPurchasesUpdated error: ${billingResult.responseCode} - ${billingResult.debugMessage}")
                _statusMessage.value = "خطأ في عملية الشراء: ${billingResult.debugMessage}"
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            val isOurProduct = purchase.products.contains(PRODUCT_ID_REMOVE_ADS) ||
                    purchase.products.contains(PRODUCT_ID_REMOVE_ADS_LEGACY)

            if (isOurProduct) {
                val isSignatureValid = Security.verifyPurchase(
                    GOOGLE_PLAY_PUBLIC_KEY,
                    purchase.originalJson,
                    purchase.signature
                )

                if (isSignatureValid) {
                    setSubscriptionActive(true, purchase.purchaseToken)
                    if (!purchase.isAcknowledged) {
                        acknowledgePurchase(purchase)
                    }
                } else {
                    Log.w(TAG, "Received purchase with invalid signature: ${purchase.orderId}")
                }
            }
        } else if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            _statusMessage.value = "عملية الشراء قيد المعالجة من قبل Google Play..."
        }
    }

    private fun acknowledgePurchase(purchase: Purchase) {
        val client = billingClient ?: return
        val acknowledgePurchaseParams = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()

        client.acknowledgePurchase(acknowledgePurchaseParams) { billingResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Purchase acknowledged successfully: ${purchase.orderId}")
            } else {
                Log.w(TAG, "Acknowledge failed: ${billingResult.responseCode} - ${billingResult.debugMessage}")
            }
        }
    }
}
