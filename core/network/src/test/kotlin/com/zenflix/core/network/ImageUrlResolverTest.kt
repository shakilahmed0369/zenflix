package com.zenflix.core.network

import com.zenflix.core.model.ImageAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageUrlResolverTest {

    @Test
    fun `resolves local flicx poster and logo assets`() {
        val poster = ImageAsset(b = "p/tt0137523.32f7e4", w = listOf(180, 240, 360, 480, 720), j = 480)
        assertEquals("https://fli.cx/img/p/tt0137523.32f7e4-360.webp", ImageUrlResolver.resolvePoster(poster, 320))

        val logo = ImageAsset(b = "l/tt0137523.a4ae30", w = listOf(200, 400), j = 400)
        assertEquals("https://fli.cx/img/l/tt0137523.a4ae30-400.png", ImageUrlResolver.resolveLogo(logo, 350))
    }

    @Test
    fun `resolves external tmdb imdb metahub anilist and ap assets`() {
        val tm = ImageAsset(x = "tm", u = "/v38qp4bySLTXYu3MF8r5GD51FN3.jpg", w = listOf(300, 780, 1280), j = 1280)
        assertEquals("https://image.tmdb.org/t/p/w780/v38qp4bySLTXYu3MF8r5GD51FN3.jpg", ImageUrlResolver.resolveBackdrop(tm, 700))

        val ap = ImageAsset(x = "ap", u = "abc123", w = listOf(230, 460), j = 460)
        assertEquals("https://fli.cx/art/ap/abc123-230.webp", ImageUrlResolver.resolvePoster(ap, 200))

        val mh = ImageAsset(x = "mh", u = "poster/{s}/tt0137523/img", w = listOf(300, 500), j = 300)
        assertEquals("https://images.metahub.space/poster/small/tt0137523/img", ImageUrlResolver.resolvePoster(mh, 280))

        val al = ImageAsset(x = "al", u = "bx21.jpg", w = listOf(230, 460), j = 460)
        assertEquals("https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21.jpg", ImageUrlResolver.resolvePoster(al, 400))

        assertNull(ImageUrlResolver.resolvePoster(null))
    }
}
