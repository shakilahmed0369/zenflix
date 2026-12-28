package com.zenflix.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

class WebVttParserTest {

    @Test
    fun `parses webvtt cues and resolves active cue with timing delay`() {
        val vtt = """
            WEBVTT

            00:00:05.000 --> 00:00:08.500
            <i>Hello world</i>

            00:00:10.000 --> 00:00:12.000
            Line one
            Line two
        """.trimIndent()

        val cues = WebVttParser.parse(vtt)
        assertEquals(2, cues.size)
        assertEquals("Hello world", cues[0].text)
        assertEquals("Line one\nLine two", cues[1].text)

        assertEquals("Hello world", WebVttParser.findActiveCue(cues, 6_000L, 0L))
        // With +2s delay, 6s playback hits 4s subtitle time (nothing), 8s hits 6s subtitle time ("Hello world")
        assertEquals("", WebVttParser.findActiveCue(cues, 6_000L, 2_000L))
        assertEquals("Hello world", WebVttParser.findActiveCue(cues, 8_000L, 2_000L))
    }
}
