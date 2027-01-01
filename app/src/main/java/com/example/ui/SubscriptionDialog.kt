package com.example.ui

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BillingManager
import com.example.data.PromoCodeManager
import com.example.data.PromoRedeemResult
import kotlinx.coroutines.launch

/**
 * SubscriptionDialog styled to match Google Play Console setup + 7-Day Promo Code redemption:
 * Product ID: remove_ads_from_the_app
 * Base Plan: remove-ads-from-the-app (شهر واحد بالدفع المسبق)
 * Promo Code: 7-day ad-removal code support
 */
@Composable
fun SubscriptionDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()

    val isSubscribed by BillingManager.isSubscribed.collectAsStateWithLifecycle()
    val formattedPrice by BillingManager.formattedPrice.collectAsStateWithLifecycle()
    val isPromoActive by PromoCodeManager.isPromoActive.collectAsStateWithLifecycle()
    val promoRemainingMillis by PromoCodeManager.remainingMillis.collectAsStateWithLifecycle()

    var isProcessingPurchase by remember { mutableStateOf(false) }
    var isProcessingRestore by remember { mutableStateOf(false) }

    var promoCodeInput by remember { mutableStateOf("") }
    var isRedeemingPromo by remember { mutableStateOf(false) }
    var promoFeedbackText by remember { mutableStateOf<String?>(null) }
    var promoFeedbackSuccess by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        PromoCodeManager.refreshLocalStatus(context)
    }

    val displayPrice = formattedPrice ?: "2.50 د.أ / شهرياً"
    val isAnyAdFreeActive = isSubscribed || isPromoActive

    Dialog(
        onDismissRequest = {
            if (!isProcessingPurchase && !isProcessingRestore && !isRedeemingPromo) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 440.dp)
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
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Header matching Settings Dialog with Star Icon
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isAnyAdFreeActive) Icons.Default.CheckCircle else Icons.Default.Star,
                                    contentDescription = null,
                                    tint = if (isAnyAdFreeActive) Color(0xFF81C784) else Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        isSubscribed -> "الاشتراك نشط (VIP)"
                                        isPromoActive -> "إزالة الإعلانات مفعّلة بالكود"
                                        else -> "إزالة الإعلانات من التطبيق"
                                    },
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFD4AF37)
                                )
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                            }
                        }

                        // Active 7-Day Promo Banner if redeemed
                        if (isPromoActive && !isSubscribed) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF1B5E20).copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, Color(0xFF81C784).copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CardGiftcard,
                                        contentDescription = null,
                                        tint = Color(0xFFFFDF7A),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "كود إزالة الإعلانات مفعّل حالياً ✓",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF81C784)
                                        )
                                        Text(
                                            text = "${PromoCodeManager.formatRemainingArabic(promoRemainingMillis)} • بدون إعلانات وبطاقات بلا حدود",
                                            fontSize = 11.5.sp,
                                            color = Color.White.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                        }

                        // Promo Code Redemption Card (7-Day Ad-Removal Code)
                        if (!isSubscribed) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF072315),
                                border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.CardGiftcard,
                                            contentDescription = null,
                                            tint = Color(0xFFD4AF37),
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "لديك كود إزالة الإعلانات؟",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFFDF7A)
                                        )
                                    }

                                    Text(
                                        text = "أدخل كود التفعيل لإزالة الإعلانات وفتح جميع البطاقات:",
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.78f),
                                        lineHeight = 18.sp
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = promoCodeInput,
                                            onValueChange = {
                                                promoCodeInput = it
                                                promoFeedbackText = null
                                            },
                                            placeholder = {
                                                Text(
                                                    "اكتب الكود هنا...",
                                                    fontSize = 13.sp,
                                                    color = Color.White.copy(alpha = 0.45f)
                                                )
                                            },
                                            singleLine = true,
                                            enabled = !isRedeemingPromo,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("promo_code_input"),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = Color(0xFFD4AF37),
                                                unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                                focusedTextColor = Color.White,
                                                unfocusedTextColor = Color.White,
                                                cursorColor = Color(0xFFD4AF37)
                                            )
                                        )

                                        Button(
                                            onClick = {
                                                if (promoCodeInput.isBlank()) {
                                                    promoFeedbackSuccess = false
                                                    promoFeedbackText = "يرجى كتابة الكود أولاً."
                                                    return@Button
                                                }
                                                isRedeemingPromo = true
                                                promoFeedbackText = null
                                                coroutineScope.launch {
                                                    val result = PromoCodeManager.redeemCode(context, promoCodeInput)
                                                    isRedeemingPromo = false
                                                    when (result) {
                                                        is PromoRedeemResult.Success -> {
                                                            promoFeedbackSuccess = true
                                                            promoFeedbackText = result.message
                                                            promoCodeInput = ""
                                                            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                                        }
                                                        is PromoRedeemResult.Expired -> {
                                                            promoFeedbackSuccess = false
                                                            promoFeedbackText = result.message
                                                        }
                                                        is PromoRedeemResult.AlreadyUsed -> {
                                                            promoFeedbackSuccess = false
                                                            promoFeedbackText = result.message
                                                        }
                                                        is PromoRedeemResult.Invalid -> {
                                                            promoFeedbackSuccess = false
                                                            promoFeedbackText = result.message
                                                        }
                                                        is PromoRedeemResult.NetworkError -> {
                                                            promoFeedbackSuccess = false
                                                            promoFeedbackText = result.message
                                                        }
                                                    }
                                                }
                                            },
                                            enabled = !isRedeemingPromo,
                                            modifier = Modifier
                                                .height(52.dp)
                                                .testTag("redeem_promo_button"),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFFD4AF37),
                                                contentColor = Color.Black
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp)
                                        ) {
                                            if (isRedeemingPromo) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    color = Color.Black,
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text(
                                                    text = "تفعيل",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp
                                                )
                                            }
                                        }
                                    }

                                    if (promoFeedbackText != null) {
                                        Text(
                                            text = promoFeedbackText!!,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (promoFeedbackSuccess) Color(0xFF81C784) else Color(0xFFFF8A80),
                                            lineHeight = 18.sp
                                        )
                                    }
                                }
                            }
                        }

                        // Detailed explanation paragraph matching Settings Dialog style
                        Text(
                            text = "أو اشترك رسمياً عبر Google Play لفتح كافة مزايا التطبيق بشكل مستمر دون أي انقطاع:",
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            lineHeight = 20.sp
                        )

                        // Subscription Plan Info Card
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "إزالة الإعلانات من التطبيق",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "شهر واحد (1) وبالدفع المُسبَق",
                                            fontSize = 11.5.sp,
                                            color = Color(0xFF81C784),
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFFD4AF37).copy(alpha = 0.2f),
                                        border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = displayPrice,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFFDF7A),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = "باقة دفع مسبق شهرية بدون التزامات • يتم الدفع بأمان تام عبر متجر Google Play.",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.75f),
                                    lineHeight = 18.sp
                                )

                                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                                SimpleFeatureRow("إنشاء بطاقات وتلاوات قرآنية بلا حدود")
                                SimpleFeatureRow("إزالة جميع الإعلانات نهائياً من التطبيق")
                                SimpleFeatureRow("استماع وتلاوة قرآنية نقية دون أي إعلانات فتح أو مكافأة")
                                SimpleFeatureRow("استعادة اشتراكك في أي وقت على أي جهاز بنفس الحساب")
                            }
                        }

                        // 1. Subscribe Now Button
                        if (!isSubscribed) {
                            Button(
                                onClick = {
                                    if (activity != null) {
                                        isProcessingPurchase = true
                                        BillingManager.launchSubscriptionPurchase(activity) { _, errorMsg ->
                                            isProcessingPurchase = false
                                            if (errorMsg != null) {
                                                Toast.makeText(context, errorMsg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                },
                                enabled = !isProcessingPurchase && !isProcessingRestore && !isRedeemingPromo,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("subscribe_now_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD4AF37).copy(alpha = 0.22f),
                                    contentColor = Color(0xFFD4AF37)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.6f))
                            ) {
                                if (isProcessingPurchase) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = Color(0xFFD4AF37),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("جاري الاتصال بـ Google Play...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                } else {
                                    Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color(0xFFD4AF37))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("الاشتراك الآن ($displayPrice)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }
                        }

                        // 2. Restore Purchases Button
                        Button(
                            onClick = {
                                isProcessingRestore = true
                                BillingManager.restorePurchases { success, msg ->
                                    isProcessingRestore = false
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    if (success) {
                                        onDismiss()
                                    }
                                }
                            },
                            enabled = !isProcessingRestore && !isProcessingPurchase && !isRedeemingPromo,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("restore_purchases_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            if (isProcessingRestore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("جاري التحقق واستعادة الاشتراك...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("استعادة المشتريات السابقة", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }

                        // 3. Close Button
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.06f),
                                contentColor = Color.White.copy(alpha = 0.8f)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
                        ) {
                            Text("إغلاق", fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleFeatureRow(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color(0xFFD4AF37).copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = Color(0xFFFFDF7A),
                modifier = Modifier.size(13.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            fontSize = 12.5.sp,
            color = Color.White.copy(alpha = 0.9f),
            fontWeight = FontWeight.Medium
        )
    }
}
