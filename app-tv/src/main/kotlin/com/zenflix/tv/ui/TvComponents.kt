@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.zenflix.tv.ui

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.zenflix.core.model.EpisodeItem
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.UserProfile
import com.zenflix.core.model.WatchProgress
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.profileAvatarColor
import com.zenflix.core.ui.components.rememberShimmerBrush
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.AppUpdateUiState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

val LocalTvTopBarClearance = compositionLocalOf { 0.dp }

@OptIn(ExperimentalFoundationApi::class)
internal fun tvBringIntoViewSpec(
    topPaddingPx: Float = 0f,
    bottomPaddingPx: Float = 24f
): BringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float
    ): Float {
        if (containerSize <= 0f) return 0f
        val paddedStart = topPaddingPx.coerceAtMost(containerSize * 0.25f)
        val paddedEnd = (containerSize - bottomPaddingPx).coerceAtLeast(paddedStart + 1f)
        val trailingEdge = offset + size
        return when {
            offset >= paddedStart && trailingEdge <= paddedEnd -> 0f
            size >= (paddedEnd - paddedStart) && offset <= paddedStart && trailingEdge >= containerSize -> 0f
            offset < paddedStart -> offset - paddedStart
            else -> trailingEdge - paddedEnd
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal val TvViewportBringIntoViewSpec = tvBringIntoViewSpec(topPaddingPx = 0f, bottomPaddingPx = 0f)

data class TvNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

@Immutable
data class TvMetrics(
    val isCompact: Boolean,
    val isUltraWide: Boolean,
    val horizontalPadding: Dp,
    val topBarClearance: Dp,
    val heroHeight: Dp,
    val detailHeroHeight: Dp,
    val heroContentMaxWidth: Dp,
    val posterWidth: Dp,
    val continueWidth: Dp,
    val gridMinCellWidth: Dp
)

@Composable
fun rememberTvMetrics(configuration: Configuration = LocalConfiguration.current): TvMetrics {
    val w = configuration.screenWidthDp
    val h = configuration.screenHeightDp
    return remember(w, h) {
        val compact = w < 860 || h < 480
        val ultraWide = w >= 1120
        TvMetrics(
            isCompact = compact,
            isUltraWide = ultraWide,
            horizontalPadding = when {
                w < 740 -> 30.dp
                ultraWide -> 56.dp
                else -> 48.dp
            },
            topBarClearance = if (compact) 68.dp else 76.dp,
            heroHeight = when {
                h < 420 -> 230.dp
                h < 500 -> 290.dp
                h < 620 -> 340.dp
                else -> 410.dp
            },
            detailHeroHeight = when {
                h < 420 -> 240.dp
                h < 500 -> 300.dp
                h < 620 -> 355.dp
                else -> 425.dp
            },
            heroContentMaxWidth = when {
                compact -> 460.dp
                ultraWide -> 680.dp
                else -> 580.dp
            },
            posterWidth = when {
                w < 740 -> 124.dp
                ultraWide -> 156.dp
                else -> 142.dp
            },
            continueWidth = when {
                w < 740 -> 212.dp
                ultraWide -> 276.dp
                else -> 248.dp
            },
            gridMinCellWidth = when {
                w < 740 -> 134.dp
                ultraWide -> 164.dp
                else -> 148.dp
            }
        )
    }
}

@Composable
fun TvFloatingTopBar(
    tabs: List<TvNavTab>,
    selectedIdx: Int,
    activeProfile: UserProfile,
    updateState: AppUpdateUiState,
    hazeState: HazeState,
    metrics: TvMetrics,
    onSelectTab: (String) -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    tabFocusRequesters: List<FocusRequester> = emptyList(),
    onMoveDownToContent: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isLite = LocalLiteMode.current
    val glassTint = Color(0xFF0E1420).copy(alpha = if (isLite) 0.92f else 0.68f)
    val rimBrush = remember {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.06f)
            )
        )
    }
    val interceptDown = Modifier.onPreviewKeyEvent { ev ->
        if (ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN &&
            ev.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
        ) {
            onMoveDownToContent()
            true
        } else {
            false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.80f),
                    0.7f to Color.Black.copy(alpha = 0.35f),
                    1f to Color.Transparent
                )
            )
            .padding(
                horizontal = metrics.horizontalPadding,
                vertical = if (metrics.isCompact) 10.dp else 14.dp
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Brand + Kids tag
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ZENFLIX",
                    color = ZenflixColors.Primary,
                    fontSize = if (metrics.isCompact) 18.sp else 22.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                if (activeProfile.isKids) {
                    BadgePill(
                        text = "KIDS",
                        containerColor = ZenflixColors.Secondary,
                        textColor = Color.Black
                    )
                }
            }

            // Center: Floating frosted-glass navigation capsule
            Row(
                modifier = Modifier
                    .shadow(
                        elevation = 16.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.65f),
                        spotColor = Color.Black.copy(alpha = 0.65f)
                    )
                    .clip(CircleShape)
                    .hazeEffect(state = hazeState) {
                        blurEnabled = !isLite
                        blurRadius = 22.dp
                        noiseFactor = 0.06f
                        tints = listOf(HazeTint(glassTint))
                        fallbackTint = HazeTint(Color(0xFF0E1420).copy(alpha = 0.92f))
                    }
                    .border(width = 1.dp, brush = rimBrush, shape = CircleShape)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val isSelected = selectedIdx == idx
                    val focusReqModifier = tabFocusRequesters.getOrNull(idx)?.let { Modifier.focusRequester(it) } ?: Modifier
                    Surface(
                        onClick = { onSelectTab(tab.route) },
                        shape = ClickableSurfaceDefaults.shape(CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                            contentColor = if (isSelected) Color.White else ZenflixColors.OnSurfaceMuted,
                            focusedContainerColor = if (isSelected) ZenflixColors.Primary else Color.White.copy(alpha = 0.24f),
                            focusedContentColor = Color.White
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = if (isSelected) {
                                Border(BorderStroke(0.75.dp, ZenflixColors.Primary.copy(alpha = 0.65f)))
                            } else {
                                Border.None
                            },
                            focusedBorder = Border(BorderStroke(2.dp, Color.White))
                        ),
                        modifier = focusReqModifier.then(interceptDown)
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (metrics.isCompact) 12.dp else 16.dp,
                                vertical = if (metrics.isCompact) 7.dp else 8.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.icon,
                                contentDescription = null,
                                modifier = Modifier.size(if (metrics.isCompact) 16.dp else 18.dp)
                            )
                            Text(
                                text = tab.label,
                                fontSize = if (metrics.isCompact) 12.sp else 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Right: Update pill + Active Profile avatar pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                updateState.latestInfo?.let { info ->
                    OutlinedButton(
                        onClick = onOpenUpdateDialog,
                        colors = tvGlassButtonColors(),
                        border = OutlinedButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, ZenflixColors.Secondary.copy(alpha = 0.5f))),
                            focusedBorder = Border(BorderStroke(2.dp, Color.White))
                        ),
                        modifier = interceptDown
                    ) {
                        Box {
                            Icon(
                                imageVector = ZenflixIcons.UpdateAvailable,
                                contentDescription = "Update ${info.versionTag}",
                                tint = ZenflixColors.Secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(ZenflixColors.Primary)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(info.versionTag, fontSize = 12.sp)
                    }
                }

                Surface(
                    onClick = onOpenProfiles,
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = ZenflixColors.Surface.copy(alpha = 0.80f),
                        contentColor = Color.White,
                        focusedContainerColor = ZenflixColors.SurfaceElevated,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))),
                        focusedBorder = Border(BorderStroke(2.dp, Color.White))
                    ),
                    modifier = interceptDown
                ) {
                    Row(
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp, end = if (metrics.isCompact) 8.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .zenflixGlass(
                                    shape = CircleShape,
                                    alpha = 0.96f,
                                    borderAlphaTop = 0.30f,
                                    borderAlphaBottom = 0.08f,
                                    baseColor = profileAvatarColor(activeProfile)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = activeProfile.name.take(1).uppercase(),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (!metrics.isCompact) {
                            Text(
                                text = activeProfile.name,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun tvPrimaryButtonColors(
    containerColor: Color = ZenflixColors.Primary,
    contentColor: Color = Color.White
) = ButtonDefaults.colors(
    containerColor = containerColor,
    contentColor = contentColor,
    focusedContainerColor = Color.White,
    focusedContentColor = Color.Black
)

@Composable
fun tvGlassButtonColors(isActive: Boolean = false) = OutlinedButtonDefaults.colors(
    containerColor = if (isActive) {
        ZenflixColors.Primary.copy(alpha = 0.34f)
    } else {
        ZenflixColors.SurfaceElevated.copy(alpha = 0.88f)
    },
    contentColor = Color.White,
    focusedContainerColor = Color.White,
    focusedContentColor = Color.Black
)

@Composable
fun tvGlassButtonBorder(isActive: Boolean = false) = OutlinedButtonDefaults.border(
    border = Border(
        BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) ZenflixColors.Secondary.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.28f)
        )
    ),
    focusedBorder = Border(BorderStroke(2.dp, Color.White))
)

@Composable
fun TvGlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = FilterChipDefaults.shape(RoundedCornerShape(10.dp)),
        scale = FilterChipDefaults.scale(focusedScale = 1.06f),
        colors = FilterChipDefaults.colors(
            containerColor = ZenflixColors.SurfaceElevated.copy(alpha = 0.80f),
            contentColor = ZenflixColors.OnSurface,
            focusedContainerColor = Color.White.copy(alpha = 0.22f),
            focusedContentColor = Color.White,
            selectedContainerColor = ZenflixColors.Primary,
            selectedContentColor = Color.White,
            focusedSelectedContainerColor = ZenflixColors.Primary,
            focusedSelectedContentColor = Color.White
        ),
        border = FilterChipDefaults.border(
            border = Border(BorderStroke(0.9.dp, Color.White.copy(alpha = 0.16f))),
            focusedBorder = Border(BorderStroke(2.dp, Color.White)),
            selectedBorder = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.30f))),
            focusedSelectedBorder = Border(BorderStroke(2.dp, Color.White))
        ),
        leadingIcon = leadingIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
            }
        },
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun TvFocusPosterCard(
    card: TitleCard,
    onClick: () -> Unit,
    rankNumber: Int? = null,
    widthDp: Dp = 142.dp,
    fillWidth: Boolean = false,
    modifier: Modifier = Modifier
) {
    val posterUrl = remember(card.poster) { ImageUrlResolver.resolvePoster(card.poster, 360) }
    val placeholder = remember(card.poster?.h) {
        parseHexColorOrDefault(card.poster?.h, ZenflixColors.SurfaceCard)
    }
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.9.dp, Color.White.copy(alpha = 0.10f))),
            focusedBorder = Border(BorderStroke(2.dp, Color.White))
        ),
        colors = CardDefaults.colors(
            containerColor = ZenflixColors.SurfaceCard,
            focusedContainerColor = ZenflixColors.SurfaceElevated
        ),
        modifier = modifier.then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(widthDp))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(placeholder)
            ) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-left 4K / Anime glass pills
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (card.isUhd) {
                        BadgePill(
                            text = "4K",
                            containerColor = Color(0xFF0A0F1A).copy(alpha = 0.78f),
                            textColor = ZenflixColors.Secondary
                        )
                    }
                    if (card.isAnime) {
                        BadgePill(
                            text = "ANIME",
                            containerColor = Color(0xFF0A0F1A).copy(alpha = 0.78f),
                            textColor = Color.White
                        )
                    }
                }

                // Top-right glass rating pill
                if (card.rating != null && card.rating!! > 0.0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .zenflixGlass(
                                shape = RoundedCornerShape(7.dp),
                                alpha = 0.74f,
                                borderAlphaTop = 0.24f,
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

                // Bottom-left rank ribbon
                if (rankNumber != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .background(ZenflixColors.Primary, RoundedCornerShape(topEnd = 10.dp))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "#$rankNumber",
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = card.title,
                    color = ZenflixColors.OnSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    card.year.takeIf { it > 0 }?.toString(),
                    when {
                        card.isSeries && card.seasonCount > 0 -> "${card.seasonCount}S"
                        card.isSeries -> "Series"
                        card.runtimeMinutes > 0 -> "${card.runtimeMinutes}m"
                        else -> null
                    }
                ).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun TvContinueWatchingCard(
    cw: WatchProgress,
    card: TitleCard,
    widthDp: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val img = remember(card.backdrop, card.poster) {
        ImageUrlResolver.resolveBackdrop(card.backdrop, 560)
            ?: ImageUrlResolver.resolvePoster(card.poster, 360)
    }
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.9.dp, Color.White.copy(alpha = 0.12f))),
            focusedBorder = Border(BorderStroke(2.dp, Color.White))
        ),
        colors = CardDefaults.colors(
            containerColor = ZenflixColors.SurfaceCard,
            focusedContainerColor = ZenflixColors.SurfaceElevated
        ),
        modifier = modifier.width(widthDp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                AsyncImage(
                    model = img,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(38.dp)
                        .zenflixGlass(
                            shape = CircleShape,
                            alpha = 0.72f,
                            baseColor = Color.Black
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = ZenflixIcons.Play,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                LinearProgressIndicator(
                    progress = { cw.progressFraction.coerceIn(0f, 1f) },
                    color = ZenflixColors.Primary,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = card.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${if (cw.episodeKey == "m") "Movie" else cw.episodeKey.uppercase()} · ${cw.remainingMinutes}m left",
                    color = ZenflixColors.Secondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun TvEpisodeCard(
    episode: EpisodeItem,
    progressFraction: Float?,
    fallbackBackdropUrl: String?,
    widthDp: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stillUrl = remember(episode.still, fallbackBackdropUrl) {
        ImageUrlResolver.resolveBackdrop(episode.still, 480) ?: fallbackBackdropUrl
    }
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.9.dp, Color.White.copy(alpha = 0.12f))),
            focusedBorder = Border(BorderStroke(2.dp, Color.White))
        ),
        colors = CardDefaults.colors(
            containerColor = ZenflixColors.SurfaceCard,
            focusedContainerColor = ZenflixColors.SurfaceElevated
        ),
        modifier = modifier.width(widthDp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                AsyncImage(
                    model = stillUrl,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.80f))
                        )
                )
                BadgePill(
                    text = "E${episode.number}",
                    containerColor = Color.Black.copy(alpha = 0.72f),
                    textColor = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                )
                if (progressFraction != null && progressFraction > 0f) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = ZenflixColors.Primary,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = "E${episode.number} · ${episode.title.ifBlank { "Episode ${episode.number}" }}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (episode.overview.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = episode.overview,
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun TvHomeSkeleton(metrics: TvMetrics) {
    val brush = rememberShimmerBrush()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        userScrollEnabled = false,
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.heroHeight)
                    .background(brush)
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = metrics.horizontalPadding, vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.width(240.dp).height(34.dp).clip(RoundedCornerShape(8.dp)).background(ZenflixColors.SurfaceElevated))
                    Box(Modifier.width(340.dp).height(16.dp).clip(RoundedCornerShape(6.dp)).background(ZenflixColors.SurfaceElevated))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.width(108.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).background(ZenflixColors.SurfaceElevated))
                        Box(Modifier.width(120.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).background(ZenflixColors.SurfaceElevated))
                    }
                }
            }
        }
        items(2) {
            Column(Modifier.padding(top = 20.dp)) {
                Box(
                    Modifier
                        .padding(horizontal = metrics.horizontalPadding, vertical = 10.dp)
                        .width(160.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(brush)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    userScrollEnabled = false
                ) {
                    items(6) {
                        Column(Modifier.width(metrics.posterWidth)) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(brush)
                            )
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth(0.75f).height(13.dp).clip(RoundedCornerShape(4.dp)).background(brush))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvPosterGridSkeleton(metrics: TvMetrics, count: Int = 12) {
    val brush = rememberShimmerBrush()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(metrics.gridMinCellWidth),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
        userScrollEnabled = false,
        modifier = Modifier.fillMaxSize()
    ) {
        items(count) {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(brush)
                )
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.75f).height(13.dp).clip(RoundedCornerShape(4.dp)).background(brush))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth(0.45f).height(11.dp).clip(RoundedCornerShape(4.dp)).background(brush))
            }
        }
    }
}
