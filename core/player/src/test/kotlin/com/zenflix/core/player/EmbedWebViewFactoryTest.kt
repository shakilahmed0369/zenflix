package com.zenflix.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

class EmbedWebViewFactoryTest {

    @Test
    fun `buildEmbedLoadUrl adds startAt only for VidSrc embeds`() {
        assertEquals(
            "https://vidsrc.sh/embed/movie/tt1300854?ds_lang=en&startAt=120",
            EmbedWebViewFactory.buildEmbedLoadUrl(
                "https://vidsrc.sh/embed/movie/tt1300854?ds_lang=en",
                120_400L
            )
        )
        val beamcube = "https://embed.beamcube.top/embed/movie/tt0133093"
        assertEquals(beamcube, EmbedWebViewFactory.buildEmbedLoadUrl(beamcube, 120_400L))
        assertEquals(beamcube, EmbedWebViewFactory.buildEmbedLoadUrl(beamcube, 0L))
    }
}
