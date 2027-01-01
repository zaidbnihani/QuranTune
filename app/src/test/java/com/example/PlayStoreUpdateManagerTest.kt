package com.example

import com.example.utils.PlayStoreUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayStoreUpdateManagerTest {

    @Test
    fun compareVersions_handlesNewerEqualAndOlderVersions() {
        assertTrue(PlayStoreUpdateManager.compareVersions("2.9.6", "2.9.5") > 0)
        assertTrue(PlayStoreUpdateManager.compareVersions("3.0", "2.9.9") > 0)
        assertTrue(PlayStoreUpdateManager.compareVersions("2.10.0", "2.9.5") > 0)
        assertEquals(0, PlayStoreUpdateManager.compareVersions("2.9.5", "2.9.5"))
        assertEquals(0, PlayStoreUpdateManager.compareVersions("2.9.5.0", "2.9.5"))
        assertTrue(PlayStoreUpdateManager.compareVersions("2.9.4", "2.9.5") < 0)
    }

    @Test
    fun extractPlayStoreVersionName_parsesAllSupportedPatterns() {
        val afInitHtml = """<script>AF_initDataCallback({data:[[["2.9.8"]]]});</script>"""
        assertEquals("2.9.8", PlayStoreUpdateManager.extractPlayStoreVersionName(afInitHtml))

        val jsonLdHtml = """{"@type":"SoftwareApplication","softwareVersion":"3.1.0"}"""
        assertEquals("3.1.0", PlayStoreUpdateManager.extractPlayStoreVersionName(jsonLdHtml))

        val variesHtml = """{"softwareVersion":"Varies with device"}"""
        assertNull(PlayStoreUpdateManager.extractPlayStoreVersionName(variesHtml))
    }

    @Test
    fun buildPlayStoreIntents_usePackageNameCorrectly() {
        val pkg = "com.aistudio.quranplayer.shmrzp"
        val marketIntent = PlayStoreUpdateManager.buildPlayStoreMarketIntent(pkg)
        assertEquals("market://details?id=$pkg", marketIntent.dataString)
        assertEquals("com.android.vending", marketIntent.`package`)

        val webIntent = PlayStoreUpdateManager.buildPlayStoreWebIntent(pkg)
        assertEquals("https://play.google.com/store/apps/details?id=$pkg", webIntent.dataString)
    }
}
