package com.zenflix.core.network

import com.zenflix.core.model.ImageAsset
import kotlin.math.abs

object ImageUrlResolver {
    private const val FLICX_ORIGIN = "https://fli.cx"
    private const val ANILIST_COVER_BASE = "https://s4.anilist.co/file/anilistcdn/media/anime/cover"

    fun resolvePoster(asset: ImageAsset?, targetWidthPx: Int = 360): String? =
        resolve(asset, targetWidthPx, isLogo = false)

    fun resolveBackdrop(asset: ImageAsset?, targetWidthPx: Int = 800): String? =
        resolve(asset, targetWidthPx, isLogo = false)

    fun resolveLogo(asset: ImageAsset?, targetWidthPx: Int = 400): String? =
        resolve(asset, targetWidthPx, isLogo = true)

    fun resolve(asset: ImageAsset?, targetWidthPx: Int, isLogo: Boolean = false): String? {
        if (asset == null) return null
        val width = pickWidth(asset.w, asset.j, targetWidthPx)
        val x = asset.x
        if (!x.isNullOrBlank()) {
            val u = asset.u ?: return null
            return when (x) {
                "ap", "apb" -> {
                    val bucket = if (x == "apb") {
                        if (width <= 780) 780 else 1280
                    } else {
                        if (width <= 230) 230 else 460
                    }
                    "$FLICX_ORIGIN/art/ap/$u-$bucket.webp"
                }
                "tm" -> "https://image.tmdb.org/t/p/w$width$u"
                "im" -> "https://m.media-amazon.com/images/M/${u}._V1_QL80_UX${width}_.jpg"
                "mh" -> {
                    val size = when {
                        width <= 300 -> "small"
                        width <= 500 -> "medium"
                        else -> "large"
                    }
                    "https://images.metahub.space/${u.replace("{s}", size)}"
                }
                "al" -> {
                    val sizeDir = if (width <= 230) "medium" else "large"
                    "$ANILIST_COVER_BASE/$sizeDir/$u"
                }
                "url" -> u
                else -> u
            }
        }

        val b = asset.b ?: return null
        val ext = if (isLogo) "png" else "webp"
        return "$FLICX_ORIGIN/img/$b-$width.$ext"
    }

    private fun pickWidth(available: List<Int>, fallback: Int, target: Int): Int {
        if (available.isEmpty()) return if (fallback > 0) fallback else target
        val sorted = available.sorted()
        return sorted.firstOrNull { it >= target }
            ?: sorted.minByOrNull { abs(it - target) }
            ?: fallback
    }
}
