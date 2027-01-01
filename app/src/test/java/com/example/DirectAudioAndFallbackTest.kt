package com.example

import com.example.data.DirectAudioRelayServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectAudioAndFallbackTest {

    @Test
    fun buildFallbackSurahUrls_prioritizesDirectUrlAndIncludesMirrors() {
        val direct = "http://192.168.1.10:45823/stream/abc123"
        val urls = DirectAudioRelayServer.buildFallbackSurahUrls(
            reciterId = "https://server11.mp3quran.net/a_jabr/",
            surahNumber = 2,
            directUrl = direct
        )
        assertEquals(direct, urls.first())
        assertTrue(urls.contains("https://server11.mp3quran.net/a_jabr/002.mp3"))
        assertTrue(urls.contains("https://server8.mp3quran.net/afs/002.mp3"))
        // Must not add bare domain root URL
        assertFalse(urls.contains("https://server11.mp3quran.net/002.mp3"))
        assertEquals(urls.distinct().size, urls.size)
    }

    @Test
    fun buildFallbackSurahUrls_addsParentFolderForSubRiwayah() {
        val urls = DirectAudioRelayServer.buildFallbackSurahUrls(
            reciterId = "https://server11.mp3quran.net/a_jabr/Almusshaf-Al-Mojawwad/",
            surahNumber = 18,
            directUrl = null
        )
        assertEquals("https://server11.mp3quran.net/a_jabr/Almusshaf-Al-Mojawwad/018.mp3", urls[0])
        assertEquals("https://server11.mp3quran.net/a_jabr/018.mp3", urls[1])
        assertTrue(urls.contains("https://server8.mp3quran.net/afs/018.mp3"))
    }

    @Test
    fun buildFallbackSurahUrls_recoversWhenReciterIsMissingOrInvalid() {
        val urls = DirectAudioRelayServer.buildFallbackSurahUrls(
            reciterId = null,
            surahNumber = 114,
            directUrl = null
        )
        assertTrue(urls.isNotEmpty())
        assertTrue(urls.all { it.startsWith("https://") && it.endsWith("/114.mp3") })
    }

    @Test
    fun parseByteRange_handlesStandardOpenSuffixAndInvalidRanges() {
        assertEquals(0L to 99L, DirectAudioRelayServer.parseByteRange("bytes=0-99", 1000L))
        assertEquals(500L to 999L, DirectAudioRelayServer.parseByteRange("bytes=500-", 1000L))
        assertEquals(750L to 999L, DirectAudioRelayServer.parseByteRange("bytes=-250", 1000L))
        assertEquals(900L to 999L, DirectAudioRelayServer.parseByteRange("bytes=900-5000", 1000L))
        assertNull(DirectAudioRelayServer.parseByteRange("bytes=-", 1000L))
        assertNull(DirectAudioRelayServer.parseByteRange("bytes=1000-1200", 1000L))
        assertNull(DirectAudioRelayServer.parseByteRange("bytes=200-100", 1000L))
        assertNull(DirectAudioRelayServer.parseByteRange(null, 1000L))
    }
}
