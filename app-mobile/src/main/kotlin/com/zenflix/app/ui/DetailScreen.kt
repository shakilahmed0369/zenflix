package com.zenflix.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.zenflix.core.model.EpisodeItem
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.model.SeasonItem
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.PosterCard
import com.zenflix.core.ui.components.ZenflixFilterPill
import com.zenflix.core.ui.components.formatDurationMinutes
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.ZenflixTypography
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.DetailViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileDetailScreen(
    vm: DetailViewModel,
    onBack: () -> Unit,
    onPlay: (titleId: String, season: Int?, episode: Int?) -> Unit,
    onOpenTitle: (String) -> Unit,
    onOpenFranchise: (String) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isLite = LocalLiteMode.current

    var showLibrarySheet by remember { mutableStateOf(false) }
    var showFilesSheet by remember { mutableStateOf(false) }
    var showRateDialog by remember { mutableStateOf(false) }
    var showHeatmapDialog by remember { mutableStateOf(false) }
    var episodeRangeIdx by remember(state.selectedSeason) { mutableIntStateOf(0) }

    if (state.isLoading && state.bundle == null) {
        Box(Modifier.fillMaxSize().background(ZenflixColors.Background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val bundle = state.bundle
    if (bundle == null) {
        Column(
            Modifier.fillMaxSize().background(ZenflixColors.Background).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(state.error ?: "Unable to load title", color = Color.White)
            Spacer(Modifier.height(12.dp))
            Button(onClick = vm::load) { Text("Retry") }
        }
        return
    }

    val data = bundle.data
    val card = data.row
    val accent = parseHexColorOrDefault(card.accentHex, MaterialTheme.colorScheme.primary)
    val deepBg = parseHexColorOrDefault(data.deep, ZenflixColors.Background)
    val backdropUrl = ImageUrlResolver.resolveBackdrop(data.art ?: card.backdrop, 1280)
        ?: ImageUrlResolver.resolvePoster(card.poster, 480)
    val logoUrl = ImageUrlResolver.resolveLogo(card.logo, 400)
    val currentSeason = data.seasons.firstOrNull { it.number == state.selectedSeason }

    Box(Modifier.fillMaxSize().background(ZenflixColors.Background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Hero Backdrop + Title Logo + Play CTA
            item(key = "detail_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(370.dp)
                ) {
                    AsyncImage(
                        model = backdropUrl,
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.35f),
                                    0.45f to Color.Transparent,
                                    1f to if (isLite) ZenflixColors.Background else deepBg
                                )
                            )
                    )

                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .zenflixGlass(
                                shape = CircleShape,
                                alpha = 0.62f,
                                borderAlphaTop = 0.26f,
                                baseColor = Color(0xFF0A0F1A)
                            )
                    ) {
                        Icon(ZenflixIcons.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        if (logoUrl != null) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = card.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .height(64.dp)
                                    .width(240.dp)
                            )
                        } else {
                            Text(
                                text = card.title,
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        // Metadata & Badges row
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (card.year > 0) {
                                Text("${card.year}", color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
                            }
                            if (card.runtimeMinutes > 0 && !card.isSeries) {
                                Text(formatDurationMinutes(card.runtimeMinutes), color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
                            }
                            if (card.isSeries && card.seasonCount > 0) {
                                val sLabel = if (card.seasonCount == 1) "1 Season" else "${card.seasonCount} Seasons"
                                Text(sLabel, color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
                            }
                            card.rating?.let { r ->
                                BadgePill("★ %.1f".format(r), textColor = ZenflixColors.Gold)
                            }
                            card.rt?.let { BadgePill("RT $it%", textColor = Color(0xFFFF7A7A)) }
                            card.mc?.let { BadgePill("MC $it", textColor = ZenflixColors.Green) }
                            if (card.isUhd) BadgePill("4K UHD", textColor = ZenflixColors.Secondary)
                            card.age?.takeIf { it > 0 }?.let { BadgePill("$it+") }
                        }

                        Spacer(Modifier.height(12.dp))

                        // Primary Play Button + Actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    onPlay(vm.titleId, state.smartPlay.season, state.smartPlay.episode)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(ZenflixIcons.Play, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Column {
                                    Text(state.smartPlay.buttonLabel, fontWeight = FontWeight.Bold)
                                    if (state.smartPlay.subLabel.isNotBlank()) {
                                        Text(state.smartPlay.subLabel, fontSize = 10.sp)
                                    }
                                }
                            }

                            IconButton(
                                onClick = { showLibrarySheet = true },
                                modifier = Modifier.zenflixGlass(
                                    shape = CircleShape,
                                    alpha = 0.80f,
                                    baseColor = ZenflixColors.SurfaceElevated
                                )
                            ) {
                                Icon(
                                    imageVector = if (state.libraryEntry != null) ZenflixIcons.Check else ZenflixIcons.BookmarkAdd,
                                    contentDescription = "Library",
                                    tint = if (state.libraryEntry != null) accent else Color.White
                                )
                            }

                            IconButton(
                                onClick = vm::toggleLike,
                                modifier = Modifier.zenflixGlass(
                                    shape = CircleShape,
                                    alpha = 0.80f,
                                    baseColor = ZenflixColors.SurfaceElevated
                                )
                            ) {
                                val liked = state.ratingReview?.liked == true
                                Icon(
                                    imageVector = if (liked) ZenflixIcons.HeartFill else ZenflixIcons.Heart,
                                    contentDescription = "Like",
                                    tint = if (liked) Color(0xFFFF5252) else Color.White
                                )
                            }

                            IconButton(
                                onClick = {
                                    vm.loadDirectFiles()
                                    showFilesSheet = true
                                },
                                modifier = Modifier.zenflixGlass(
                                    shape = CircleShape,
                                    alpha = 0.80f,
                                    baseColor = ZenflixColors.SurfaceElevated
                                )
                            ) {
                                Icon(ZenflixIcons.Download, contentDescription = "Downloads & Multi-Audio Files", tint = Color.White)
                            }
                        }
                    }
                }
            }

            // Storyline + Genres + Actions (Trailer, Rate, Franchise)
            item(key = "story") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    if (data.story.isNotBlank()) {
                        Text(data.story, color = ZenflixColors.OnSurface, fontSize = 14.sp, lineHeight = 20.sp)
                        Spacer(Modifier.height(10.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (bundle.trailers.isNotEmpty()) {
                            OutlinedButton(onClick = {
                                val yt = bundle.trailers.first().youtubeId
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$yt")))
                                }
                            }) {
                                Icon(ZenflixIcons.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Trailer", color = Color.White)
                            }
                        }
                        OutlinedButton(onClick = { showRateDialog = true }) {
                            Icon(ZenflixIcons.Star, contentDescription = null, tint = ZenflixColors.Gold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            val myScore = state.ratingReview?.score
                            Text(if (myScore != null) "Rated $myScore/10" else "Rate / Note", color = Color.White)
                        }
                        if (bundle.franchiseSlug != null && bundle.franchiseName != null) {
                            OutlinedButton(onClick = { onOpenFranchise(bundle.franchiseSlug!!) }) {
                                Text(bundle.franchiseName!!, color = ZenflixColors.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (bundle.tags.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(bundle.tags.take(10)) { tag ->
                                ZenflixFilterPill(label = tag, selected = false, onClick = {})
                            }
                        }
                    }
                }
            }

            // Episode Guide (Series & Anime)
            if (data.seasons.isNotEmpty() && currentSeason != null) {
                item(key = "seasons_bar") {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Episodes", style = ZenflixTypography.RailTitle)
                            Row {
                                IconButton(onClick = { showHeatmapDialog = true }) {
                                    Icon(ZenflixIcons.GridView, contentDescription = "Rating Heatmap", tint = ZenflixColors.Secondary)
                                }
                                IconButton(onClick = vm::toggleSpoilerGuard) {
                                    Icon(
                                        ZenflixIcons.EyeSlash,
                                        contentDescription = "Spoiler Guard",
                                        tint = if (state.spoilerGuard) accent else ZenflixColors.OnSurfaceMuted
                                    )
                                }
                                TextButton(onClick = vm::toggleEpisodeRowsMode) {
                                    Text(if (state.episodeRowsMode) "Cards" else "Compact")
                                }
                            }
                        }

                        // Season Selector
                        LazyRow(
                            contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(data.seasons) { s ->
                                ZenflixFilterPill(
                                    label = "Season ${s.number}",
                                    selected = s.number == currentSeason.number,
                                    onClick = { vm.selectSeason(s.number) },
                                    selectedTint = accent
                                )
                            }
                        }

                        // Range Pagination for huge Anime series (50 eps per page)
                        val chunkSize = 50
                        if (currentSeason.eps.size > chunkSize) {
                            val pageCount = (currentSeason.eps.size + chunkSize - 1) / chunkSize
                            LazyRow(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(pageCount) { idx ->
                                    val from = idx * chunkSize + 1
                                    val to = minOf((idx + 1) * chunkSize, currentSeason.eps.size)
                                    ZenflixFilterPill(
                                        label = "$from–$to",
                                        selected = episodeRangeIdx == idx,
                                        onClick = { episodeRangeIdx = idx }
                                    )
                                }
                            }
                        }
                    }
                }

                val epsChunk = currentSeason.eps.drop(episodeRangeIdx * 50).take(50)
                items(epsChunk, key = { "${currentSeason.number}_${it.number}" }) { ep ->
                    val epKey = "s${currentSeason.number}e${ep.number}"
                    val prog = state.progressMap[epKey]
                    val isWatched = prog?.isCompleted == true
                    val hideSpoilers = state.spoilerGuard && !isWatched

                    EpisodeRowCard(
                        seasonNumber = currentSeason.number,
                        episode = ep,
                        progress = prog?.progressFraction ?: 0f,
                        isWatched = isWatched,
                        hideSpoilers = hideSpoilers,
                        compact = state.episodeRowsMode,
                        onPlay = { onPlay(vm.titleId, currentSeason.number, ep.number) },
                        onToggleWatched = { vm.toggleEpisodeWatched(currentSeason.number, ep) }
                    )
                }
            }

            // Cast & Crew
            if (bundle.cast.isNotEmpty()) {
                item(key = "cast") {
                    Column(modifier = Modifier.padding(top = 18.dp)) {
                        Text("Cast", style = ZenflixTypography.RailTitle, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(bundle.cast) { member ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(86.dp)
                                ) {
                                    AsyncImage(
                                        model = ImageUrlResolver.resolvePoster(member.photo, 185),
                                        contentDescription = member.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(CircleShape)
                                            .background(ZenflixColors.SurfaceElevated)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(member.name, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (member.part.isNotBlank()) {
                                        Text(member.part, color = ZenflixColors.OnSurfaceMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // More Like This
            if (bundle.similar.isNotEmpty()) {
                item(key = "similar") {
                    Column(modifier = Modifier.padding(top = 18.dp)) {
                        Text("More Like This", style = ZenflixTypography.RailTitle, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(bundle.similar, key = { it.id }) { sim ->
                                PosterCard(card = sim, onClick = { onOpenTitle(sim.id) })
                            }
                        }
                    }
                }
            }
        }
    }

    // Library Folder + Custom Lists Sheet
    if (showLibrarySheet) {
        ModalBottomSheet(onDismissRequest = { showLibrarySheet = false }, containerColor = ZenflixColors.Surface) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Save to Library", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                LibraryFolder.entries.forEach { folder ->
                    val selected = state.libraryEntry?.folder == folder
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) accent.copy(alpha = 0.2f) else ZenflixColors.SurfaceElevated)
                            .clickable { vm.setLibraryFolder(folder); showLibrarySheet = false }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(folder.label, color = Color.White)
                        if (selected) Icon(ZenflixIcons.Check, contentDescription = null, tint = accent)
                    }
                }
                if (state.libraryEntry != null) {
                    TextButton(onClick = { vm.setLibraryFolder(null); showLibrarySheet = false }) {
                        Text("Remove from Library", color = Color(0xFFFF6B6B))
                    }
                }
                if (state.customLists.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Custom Lists", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                    state.customLists.forEach { list ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ZenflixColors.SurfaceElevated)
                                .clickable { vm.addToCustomList(list.id); showLibrarySheet = false }
                                .padding(12.dp)
                        ) {
                            Text(list.name, color = Color.White)
                        }
                    }
                }
            }
        }
    }

    // Direct Multi-Audio Releases & Offline Downloads Sheet
    if (showFilesSheet) {
        ModalBottomSheet(onDismissRequest = { showFilesSheet = false }, containerColor = ZenflixColors.Surface) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Direct Multi-Audio Files & Downloads", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                if (state.isLoadingFiles) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (state.directFiles.isEmpty()) {
                    Text("No direct release files found for this title.", color = ZenflixColors.OnSurfaceMuted)
                } else {
                    LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.directFiles) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ZenflixColors.SurfaceElevated)
                                    .clickable {
                                        if (entry.isDirectory) {
                                            vm.loadDirectFiles(entry.url)
                                        } else if (entry.url.startsWith("https://", ignoreCase = true)) {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.url)))
                                            }
                                            showFilesSheet = false
                                        }
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.name, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val meta = (listOfNotNull(entry.resolution.takeIf { it.isNotBlank() }, entry.sizeLabel.takeIf { it.isNotBlank() }) + entry.audioTags)
                                        .joinToString(" · ")
                                    if (meta.isNotBlank()) {
                                        Text(meta, color = ZenflixColors.Secondary, fontSize = 11.sp)
                                    }
                                }
                                if (!entry.isDirectory) {
                                    Icon(ZenflixIcons.Download, contentDescription = "Download", tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Star Rating & Personal Note Dialog
    if (showRateDialog) {
        var sliderScore by remember { mutableFloatStateOf((state.ratingReview?.score ?: 8).toFloat()) }
        var noteText by remember { mutableStateOf(state.ratingReview?.note.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showRateDialog = false },
            title = { Text("Rate & Note (Local)") },
            text = {
                Column {
                    Text("Score: ${sliderScore.toInt()} / 10", fontWeight = FontWeight.Bold)
                    Slider(value = sliderScore, onValueChange = { sliderScore = it }, valueRange = 1f..10f, steps = 8)
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Personal note") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.saveRatingAndNote(sliderScore.toInt(), noteText); showRateDialog = false }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRateDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Episode Rating Heatmap Dialog
    if (showHeatmapDialog) {
        AlertDialog(
            onDismissRequest = { showHeatmapDialog = false },
            title = { Text("Episode Rating Heatmap") },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(data.seasons) { season ->
                        Column {
                            Text("Season ${season.number}", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                            Spacer(Modifier.height(4.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(season.eps) { ep ->
                                    val r = ep.rating ?: 0.0
                                    val bg = when {
                                        r >= 9.0 -> Color(0xFF16A34A)
                                        r >= 8.0 -> Color(0xFF22C55E)
                                        r >= 7.0 -> Color(0xFFEAB308)
                                        r > 0.0 -> Color(0xFFEF4444)
                                        else -> ZenflixColors.SurfaceElevated
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(bg)
                                            .clickable {
                                                showHeatmapDialog = false
                                                onPlay(vm.titleId, season.number, ep.number)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (r > 0.0) "%.1f".format(r) else "${ep.number}",
                                            color = Color.Black,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHeatmapDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun EpisodeRowCard(
    seasonNumber: Int,
    episode: EpisodeItem,
    progress: Float,
    isWatched: Boolean,
    hideSpoilers: Boolean,
    compact: Boolean,
    onPlay: () -> Unit,
    onToggleWatched: () -> Unit
) {
    val stillUrl = ImageUrlResolver.resolveBackdrop(episode.still, 480)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .zenflixGlass(
                shape = RoundedCornerShape(12.dp),
                alpha = 0.85f,
                borderAlphaTop = 0.14f,
                borderAlphaBottom = 0.04f,
                borderWidthDp = 0.75f
            )
            .clickable(onClick = onPlay)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!compact && stillUrl != null) {
            Box(
                modifier = Modifier
                    .width(124.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ZenflixColors.SurfaceCard)
            ) {
                AsyncImage(
                    model = stillUrl,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = if (hideSpoilers) Modifier.fillMaxSize().blur(12.dp) else Modifier.fillMaxSize()
                )
                if (progress > 0f && !isWatched) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = "E${episode.number} · ${episode.title.ifBlank { "Episode ${episode.number}" }}",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                episode.airDate.takeIf { it.isNotBlank() },
                if (!hideSpoilers) episode.rating?.takeIf { it > 0 }?.let { "★ %.1f".format(it) } else null
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
            }
            if (!compact && episode.overview.isNotBlank()) {
                Text(
                    text = if (hideSpoilers) "Spoiler hidden — tap Spoiler Guard to reveal" else episode.overview,
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        IconButton(onClick = onToggleWatched) {
            Icon(
                imageVector = ZenflixIcons.CheckCircle,
                contentDescription = "Mark watched",
                tint = if (isWatched) ZenflixColors.Green else ZenflixColors.OnSurfaceMuted.copy(alpha = 0.45f)
            )
        }
    }
}
