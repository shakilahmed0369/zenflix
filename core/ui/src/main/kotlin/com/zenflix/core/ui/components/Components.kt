package com.zenflix.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.zenflix.core.model.CaptionStylePrefs
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.UserProfile
import com.zenflix.core.model.WatchProgress
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.parseHexColorOrDefault

@Composable
fun PosterCard(
    card: TitleCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rankNumber: Int? = null,
    widthDp: Int = 128
) {
    val isLite = LocalLiteMode.current
    val context = LocalContext.current
    val posterUrl = remember(card.poster) { ImageUrlResolver.resolvePoster(card.poster, targetWidthPx = 360) }
    val posterRequest = remember(posterUrl, context) {
        ImageRequest.Builder(context)
            .data(posterUrl)
            .size(360, 540)
            .build()
    }
    val placeholderColor = remember(card.poster?.h) {
        parseHexColorOrDefault(card.poster?.h, ZenflixColors.SurfaceCard)
    }

    Column(
        modifier = modifier
            .width(widthDp.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(placeholderColor)
        ) {
            AsyncImage(
                model = posterRequest,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Top badges (4K / Rating)
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (card.isUhd) {
                    BadgePill(text = "4K", containerColor = Color(0xFF0A0F1A).copy(alpha = 0.72f), textColor = ZenflixColors.Secondary)
                }
                if (card.isAnime) {
                    BadgePill(text = "ANIME", containerColor = Color(0xFF0A0F1A).copy(alpha = 0.72f), textColor = Color.White)
                }
            }

            if (card.rating != null && card.rating!! > 0.0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .zenflixGlass(
                            shape = RoundedCornerShape(7.dp),
                            alpha = 0.68f,
                            borderAlphaTop = 0.22f,
                            borderAlphaBottom = 0.06f,
                            baseColor = Color(0xFF0A0F1A)
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = ZenflixIcons.Star,
                        contentDescription = null,
                        tint = ZenflixColors.Gold,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = " %.1f".format(card.rating),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (rankNumber != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .background(
                            if (isLite) Color.Black.copy(alpha = 0.8f)
                            else Color.Black.copy(alpha = 0.65f),
                            RoundedCornerShape(topEnd = 10.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "#$rankNumber",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        Text(
            text = card.title,
            color = ZenflixColors.OnSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
        val metaText = remember(card.id, card.year, card.isSeries, card.seasonCount, card.runtimeMinutes) {
            buildString {
                if (card.year > 0) append(card.year)
                if (card.isSeries && card.seasonCount > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("${card.seasonCount}S")
                } else if (!card.isSeries && card.runtimeMinutes > 0) {
                    if (isNotEmpty()) append(" · ")
                    append(formatDurationMinutes(card.runtimeMinutes))
                }
            }
        }
        if (metaText.isNotBlank()) {
            Text(
                text = metaText,
                color = ZenflixColors.OnSurfaceMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ContinueWatchingCard(
    item: WatchProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val card = item.titleSnapshot ?: return
    val context = LocalContext.current
    val imageUrl = remember(card.backdrop, card.poster) {
        ImageUrlResolver.resolveBackdrop(card.backdrop, 480)
            ?: ImageUrlResolver.resolvePoster(card.poster, 360)
    }
    val imageRequest = remember(imageUrl, context) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(480, 270)
            .build()
    }

    Column(
        modifier = modifier
            .width(210.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(ZenflixColors.SurfaceCard)
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.4f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (item.episodeKey == "m") "Movie" else item.episodeKey.uppercase(),
                        color = ZenflixColors.Secondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${item.remainingMinutes}m left",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp
                    )
                }
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }
        Text(
            text = card.title,
            color = ZenflixColors.OnSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp)
        )
    }
}

/**
 * Applies Zenflix's dark glossy glass surface: a vertical translucent gradient paired with
 * a subtle top-lit hairline rim border matching the floating navigation dock.
 */
@Composable
fun Modifier.zenflixGlass(
    shape: Shape = RoundedCornerShape(12.dp),
    alpha: Float = 0.74f,
    borderAlphaTop: Float = 0.22f,
    borderAlphaBottom: Float = 0.05f,
    borderWidthDp: Float = 0.85f,
    baseColor: Color = ZenflixColors.Surface
): Modifier {
    val isLite = LocalLiteMode.current
    val fillAlpha = if (isLite) (alpha + 0.16f).coerceAtMost(0.95f) else alpha
    return this
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    baseColor.copy(alpha = (fillAlpha + 0.06f).coerceAtMost(0.96f)),
                    baseColor.copy(alpha = fillAlpha)
                )
            ),
            shape = shape
        )
        .border(
            width = borderWidthDp.dp,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = borderAlphaTop),
                    Color.White.copy(alpha = borderAlphaBottom)
                )
            ),
            shape = shape
        )
}

@Composable
fun ZenflixFilterPill(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedTint: Color? = null
) {
    val activeBase = selectedTint ?: ZenflixColors.SurfaceElevated
    Box(
        modifier = modifier
            .heightIn(min = 34.dp)
            .zenflixGlass(
                shape = CircleShape,
                alpha = if (selected) 0.88f else 0.70f,
                borderAlphaTop = if (selected) 0.34f else 0.20f,
                borderAlphaBottom = if (selected) 0.10f else 0.05f,
                borderWidthDp = if (selected) 1.0f else 0.85f,
                baseColor = if (selected) activeBase else ZenflixColors.Surface
            )
            .then(
                if (selected && selectedTint == null) {
                    Modifier.background(Color.White.copy(alpha = 0.08f), CircleShape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else ZenflixColors.OnSurfaceMuted,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            maxLines = 1
        )
    }
}

@Composable
fun ZenflixSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false
) {
    val rowModifier = modifier
        .fillMaxWidth()
        .zenflixGlass(
            shape = CircleShape,
            alpha = 0.78f,
            borderAlphaTop = 0.22f,
            borderAlphaBottom = 0.06f
        )
        .padding(4.dp)
        .let { if (scrollable) it.horizontalScroll(rememberScrollState()) else it }

    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val itemModifier = if (scrollable) Modifier else Modifier.weight(1f)
            Box(
                modifier = itemModifier
                    .heightIn(min = 36.dp)
                    .clip(CircleShape)
                    .then(
                        if (selected) {
                            Modifier.zenflixGlass(
                                shape = CircleShape,
                                alpha = 0.28f,
                                borderAlphaTop = 0.26f,
                                borderAlphaBottom = 0.06f,
                                borderWidthDp = 0.75f,
                                baseColor = Color.White
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(idx) }
                    .padding(horizontal = if (scrollable) 14.dp else 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.White else ZenflixColors.OnSurfaceMuted,
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun BadgePill(
    text: String,
    containerColor: Color = ZenflixColors.SurfaceElevated,
    textColor: Color = ZenflixColors.OnSurface,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .zenflixGlass(
                shape = RoundedCornerShape(7.dp),
                alpha = containerColor.alpha.coerceAtLeast(0.72f),
                borderAlphaTop = 0.20f,
                borderAlphaBottom = 0.05f,
                borderWidthDp = 0.75f,
                baseColor = containerColor.copy(alpha = 1f)
            )
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
fun DualSubtitleOverlay(
    primaryText: String,
    secondaryText: String,
    style: CaptionStylePrefs,
    modifier: Modifier = Modifier
) {
    if (primaryText.isBlank() && secondaryText.isBlank()) return
    val textColor = parseHexColorOrDefault(style.textColorHex, Color.White)
    val bgColor = Color.Black.copy(alpha = style.backgroundOpacity.coerceIn(0f, 0.95f))

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = style.bottomPaddingDp.dp)
    ) {
        if (secondaryText.isNotBlank()) {
            Text(
                text = secondaryText,
                color = ZenflixColors.Secondary,
                fontSize = (style.fontSizeSp * 0.88f).sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(bgColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        if (primaryText.isNotBlank()) {
            Text(
                text = primaryText,
                color = textColor,
                fontSize = style.fontSizeSp.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(bgColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

fun profileAvatarColor(profile: UserProfile): Color =
    if (profile.avatarHue == 357 || (profile.id == "main" && profile.avatarHue == 38)) {
        ZenflixColors.Primary
    } else {
        Color.hsl(profile.avatarHue.toFloat(), 0.6f, 0.45f)
    }

fun formatDurationMinutes(minutes: Int): String {
    if (minutes <= 0) return ""
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
