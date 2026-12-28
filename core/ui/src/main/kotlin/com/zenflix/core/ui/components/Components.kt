package com.zenflix.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.zenflix.core.model.CaptionStylePrefs
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.WatchProgress
import com.zenflix.core.network.ImageUrlResolver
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
                    BadgePill(text = "4K", containerColor = Color.Black.copy(alpha = 0.72f), textColor = ZenflixColors.Secondary)
                }
                if (card.isAnime) {
                    BadgePill(text = "ANIME", containerColor = Color.Black.copy(alpha = 0.72f), textColor = Color.White)
                }
            }

            if (card.rating != null && card.rating!! > 0.0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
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

@Composable
fun BadgePill(
    text: String,
    containerColor: Color = ZenflixColors.SurfaceElevated,
    textColor: Color = ZenflixColors.OnSurface,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(5.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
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
