package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdManager
import com.example.data.PromoCodeManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PromoCodeRobolectricTest {

    @Test
    fun lifetimePromo_formatsAsForeverAndNeverExpires() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = context.getSharedPreferences("quran_promo_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        assertEquals("مفعّل للأبد", PromoCodeManager.formatRemainingArabic(PromoCodeManager.LIFETIME_EXPIRES_AT))

        prefs.edit()
            .putLong("promo_ad_free_until", PromoCodeManager.LIFETIME_EXPIRES_AT)
            .putString("promo_code_used", PromoCodeManager.LIFETIME_PROMO_CODE)
            .commit()

        val hundredYearsLater = System.currentTimeMillis() + (100L * 365L * 24L * 60L * 60L * 1000L)
        assertTrue(PromoCodeManager.refreshLocalStatus(context, hundredYearsLater))
        assertTrue(PromoCodeManager.isPromoActive.value)
        assertEquals(PromoCodeManager.LIFETIME_EXPIRES_AT, PromoCodeManager.remainingMillis.value)
        assertEquals(PromoCodeManager.LIFETIME_PROMO_CODE, PromoCodeManager.activeCodeLabel.value)

        AdManager.refreshVipStatus(context)
        assertTrue(AdManager.isVipAdFree.value)

        prefs.edit().clear().commit()
        assertFalse(PromoCodeManager.refreshLocalStatus(context))
    }

    @Test
    fun finitePromo_expiresNormallyAfterDuration() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = context.getSharedPreferences("quran_promo_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val now = System.currentTimeMillis()
        val sevenDaysLater = now + PromoCodeManager.SEVEN_DAYS_MS
        prefs.edit()
            .putLong("promo_ad_free_until", sevenDaysLater)
            .putString("promo_code_used", PromoCodeManager.ACTIVE_PROMO_CODE)
            .commit()

        assertTrue(PromoCodeManager.refreshLocalStatus(context, now + 1000L))
        assertFalse(PromoCodeManager.refreshLocalStatus(context, sevenDaysLater + 1000L))
        assertFalse(PromoCodeManager.isPromoActive.value)
    }

    @Test
    fun quranProLifetime_persistsForeverAndFormatsArabic() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = context.getSharedPreferences("quran_promo_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        prefs.edit()
            .putLong("promo_ad_free_until", PromoCodeManager.LIFETIME_EXPIRES_AT)
            .putString("promo_code_used", "QURANPRO")
            .commit()

        assertTrue(PromoCodeManager.verifyWithServerTime(context))
        assertTrue(PromoCodeManager.isPromoActive.value)
        assertEquals("QURANPRO", PromoCodeManager.activeCodeLabel.value)
        assertEquals("مفعّل للأبد", PromoCodeManager.formatRemainingArabic(PromoCodeManager.remainingMillis.value))

        AdManager.refreshVipStatus(context)
        assertTrue(AdManager.isVipAdFree.value)
    }

    @Test
    fun moreAppsIntent_targetsPlayStorePublisherSearch() {
        val intent = buildMoreAppsIntent()
        assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
        assertEquals("com.android.vending", intent.`package`)
        assertEquals("https://play.google.com/store/search?q=pub:zaidbnihani&c=apps", intent.dataString)
    }
}
