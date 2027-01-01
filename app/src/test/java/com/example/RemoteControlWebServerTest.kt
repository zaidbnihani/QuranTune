package com.example

import com.example.data.QuranCard
import com.example.data.RemoteControlWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteControlWebServerTest {

    @Test
    fun buildUrlsForIps_formatsLocalHttpUrlsWithPort() {
        val urls = RemoteControlWebServer.buildUrlsForIps(
            listOf("192.168.1.24", "192.168.1.24", "10.0.0.5"),
            8080
        )
        assertEquals(listOf("http://192.168.1.24:8080", "http://10.0.0.5:8080"), urls)
    }

    @Test
    fun buildStateJson_serializesCardsAndPlaybackState() {
        val card = QuranCard(
            id = 7,
            title = "سورة الكهف",
            clipboardText = "18",
            scheduledHour = 6,
            scheduledMinute = 30,
            scheduledPeriod = "مساءً"
        )
        val json = RemoteControlWebServer.buildStateJson(
            cards = listOf(card),
            isPlaying = true,
            isPaused = false,
            playingCardId = "7",
            playingTitle = "سورة الكهف",
            syncLabel = "سورة الكهف (14:20:05.000)",
            hotspotCount = 3,
            masterVolume = 0.8f
        )

        assertTrue(json.getBoolean("isPlaying"))
        assertEquals("7", json.getString("playingCardId"))
        assertEquals(3, json.getInt("hotspotCount"))
        val arr = json.getJSONArray("cards")
        assertEquals(1, arr.length())
        assertEquals("سورة الكهف", arr.getJSONObject(0).getString("title"))
        assertEquals(7, arr.getJSONObject(0).getInt("id"))
    }

    @Test
    fun webRemoteHtml_matchesAppThemeAndExcludesSettingsUi() {
        val html = RemoteControlWebServer.buildWebRemoteHtml()
        assertTrue(html.contains("#041A0F"))
        assertTrue(html.contains("#D4AF37"))
        assertTrue(html.contains("إيقاف التلاوة"))
        assertTrue(html.contains("/api/play"))
        assertTrue(html.contains("/api/stop"))
        assertFalse(html.contains("تصدير وإصدار النسخة الكاملة"))
    }
}
