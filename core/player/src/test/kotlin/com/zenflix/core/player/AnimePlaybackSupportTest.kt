package com.zenflix.core.player

import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimePlaybackSupportTest {

    @Test
    fun webVttParserParsesAssDialoguesAndStripsOverrides() {
        val ass = """
            [Script Info]
            Title: Test Episode

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.50,0:00:04.25,Default,,0,0,0,,{\i1}Hello\NWorld{\i0}
            Dialogue: 0,0:00:05.00,0:00:07.00,Default,,0,0,0,,Line two
        """.trimIndent()

        val cues = WebVttParser.parse(ass)
        assertEquals(2, cues.size)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(4_250L, cues[0].endMs)
        assertEquals("Hello\nWorld", cues[0].text)
        assertEquals(5_000L, cues[1].startMs)
        assertEquals("Line two", cues[1].text)
    }

    @Test
    fun rewriteKwikPlaylistIvsInjectsDeterministicSegmentIvs() {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-KEY:METHOD=AES-128,URI="https://vault-01.kwik.cx/key/abc"
            #EXTINF:4.0,
            https://vault-01.kwik.cx/hls/segment-0-v1-a1.jpg
            #EXTINF:4.0,
            https://vault-01.kwik.cx/hls/segment-15-v1-a1.jpg
        """.trimIndent()

        val rewritten = AnimeStreamDataSource.rewriteKwikPlaylistIvs(playlist)
        assertNotNull(rewritten)
        assertTrue(rewritten!!.contains("IV=0x00000000000000000000000000000000"))
        assertTrue(rewritten.contains("IV=0x0000000000000000000000000000000f"))
    }

    @Test
    fun parseUniqueStreamKeyAndDecodeFlixcloudPlaylistWork() {
        val keyBytes = AnimeStreamDataSource.parseUniqueStreamKey(
            "uniquestream:00112233445566778899aabbccddeeff"
        )
        assertNotNull(keyBytes)
        assertEquals(16, keyBytes!!.size)
        assertArrayEquals(
            byteArrayOf(0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte(), 0x99.toByte(), 0xaa.toByte(), 0xbb.toByte(), 0xcc.toByte(), 0xdd.toByte(), 0xee.toByte(), 0xff.toByte()),
            keyBytes
        )
        assertNull(AnimeStreamDataSource.parseUniqueStreamKey("not-a-key"))

        val plainM3u8 = "#EXTM3U\n#EXTINF:5.0,\nseg0.png\n".toByteArray(Charsets.UTF_8)
        val xorKey = byteArrayOf(0x13, 0x57, 0x9b.toByte(), 0xdf.toByte())
        val encoded = ByteArray(plainM3u8.size) { i ->
            (plainM3u8[i].toInt() xor xorKey[i % xorKey.size].toInt()).toByte()
        }.toByteString().base64().toByteArray(Charsets.UTF_8)
        val decoded = AnimeStreamDataSource.decodeFlixcloudPlaylist(
            encoded,
            xorKey.toByteString().base64()
        )
        assertNotNull(decoded)
        assertEquals(plainM3u8.toString(Charsets.UTF_8), decoded!!.toString(Charsets.UTF_8))
    }
}
