package com.zenflix.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.DownloadStatus
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaProgress
import com.zenflix.core.model.UserProfile
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.ContinueWatchingCard
import com.zenflix.core.ui.components.ListRowsSkeleton
import com.zenflix.core.ui.components.PosterCard
import com.zenflix.core.ui.components.ZenflixFilterPill
import com.zenflix.core.ui.components.ZenflixSegmentedTabs
import com.zenflix.core.ui.components.profileAvatarColor
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalBottomOverlayPadding
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.vm.AppUpdateUiState
import com.zenflix.core.ui.vm.FranchisesViewModel
import com.zenflix.core.ui.vm.LibraryViewModel
import com.zenflix.core.ui.vm.ScheduleViewModel
import com.zenflix.core.ui.vm.TonightViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MobileLibraryScreen(
    vm: LibraryViewModel,
    onOpenTitle: (String) -> Unit,
    onPlayOffline: (String) -> Unit,
    onOpenManga: (MangaCard) -> Unit = {},
    onOpenMangaReader: (MangaProgress) -> Unit = {},
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onOpenUpdate: () -> Unit = {}
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var mediaTypeTab by remember { mutableIntStateOf(0) } // 0 = Videos, 1 = Comics
    var videoSubTab by remember { mutableIntStateOf(0) } // 0 = Watching, 1 = Saved, 2 = Lists, 3 = History, 4 = Downloads
    var comicSubTab by remember { mutableIntStateOf(0) } // 0 = Reading, 1 = Saved, 2 = History
    var selectedFolder by remember { mutableStateOf<LibraryFolder?>(null) }
    var showCreateListDialog by remember { mutableStateOf(false) }

    val bottomClearance = LocalBottomOverlayPadding.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
    ) {
        MobileAccountTopHeader(
            title = "Library & Local Data",
            state = state,
            updateState = updateState,
            vm = vm,
            onOpenUpdate = onOpenUpdate
        )

        ZenflixSegmentedTabs(
            tabs = listOf("Videos", "Comics"),
            selectedIndex = mediaTypeTab,
            onSelect = { mediaTypeTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        if (mediaTypeTab == 0) {
            val videoSubTabs = listOf(
                "Watching (${state.continueWatching.size})",
                "Saved (${state.libraryItems.size})",
                "Lists (${state.customLists.size})",
                "History (${state.history.size})",
                "Downloads (${state.downloads.size})"
            )
            LazyRow(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(videoSubTabs.indices.toList()) { idx ->
                    ZenflixFilterPill(
                        label = videoSubTabs[idx],
                        selected = videoSubTab == idx,
                        onClick = { videoSubTab = idx }
                    )
                }
            }

            when (videoSubTab) {
                0 -> {
                    val watchingSaved = remember(state.libraryItems) {
                        state.libraryItems.filter { it.folder == LibraryFolder.WATCHING }
                    }
                    if (state.continueWatching.isEmpty() && watchingSaved.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                            Text("No videos in progress yet.", color = ZenflixColors.OnSurfaceMuted)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (state.continueWatching.isNotEmpty()) {
                                item(key = "cw_header") {
                                    Text(
                                        "Currently Watching",
                                        color = ZenflixColors.Secondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                                item(key = "cw_row") {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(state.continueWatching, key = { "${it.titleId}_${it.episodeKey}" }) { progress ->
                                            ContinueWatchingCard(
                                                item = progress,
                                                onClick = { onOpenTitle(progress.titleId) }
                                            )
                                        }
                                    }
                                }
                            }
                            if (watchingSaved.isNotEmpty()) {
                                item(key = "watching_saved_header") {
                                    Text(
                                        "In Watching Folder (${watchingSaved.size})",
                                        color = ZenflixColors.Secondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                                item(key = "watching_saved_row") {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(watchingSaved, key = { it.titleId }) { entry ->
                                            entry.titleSnapshot?.let { card ->
                                                PosterCard(card = card, onClick = { onOpenTitle(card.id) }, widthDp = 116)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Saved Library Folders
                    LazyRow(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            ZenflixFilterPill(
                                label = "All (${state.libraryItems.size})",
                                selected = selectedFolder == null,
                                onClick = { selectedFolder = null }
                            )
                        }
                        items(LibraryFolder.entries) { f ->
                            val cnt = state.libraryItems.count { it.folder == f }
                            ZenflixFilterPill(
                                label = "${f.label} ($cnt)",
                                selected = selectedFolder == f,
                                onClick = { selectedFolder = f }
                            )
                        }
                    }

                    val filtered = state.libraryItems.filter { selectedFolder == null || it.folder == selectedFolder }
                    if (filtered.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                            Text("No titles saved here yet.", color = ZenflixColors.OnSurfaceMuted)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(112.dp),
                            contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(filtered, key = { it.titleId }) { entry ->
                                entry.titleSnapshot?.let { card ->
                                    PosterCard(card = card, onClick = { onOpenTitle(card.id) }, widthDp = 120)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    // Custom Lists
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        Button(onClick = { showCreateListDialog = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(ZenflixIcons.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Create Custom List")
                        }
                        Spacer(Modifier.height(12.dp))
                        if (state.customLists.isEmpty()) {
                            Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                                Text("No custom lists created yet.", color = ZenflixColors.OnSurfaceMuted)
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = bottomClearance + 16.dp)
                            ) {
                                items(state.customLists, key = { it.id }) { list ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ZenflixColors.Surface)
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(list.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text("${list.itemIds.size} titles", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                                        }
                                        IconButton(onClick = { vm.deleteCustomList(list.id) }) {
                                            Icon(ZenflixIcons.Delete, contentDescription = "Delete", tint = ZenflixColors.OnSurfaceMuted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    // Video Watch History
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        if (state.history.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = vm::clearHistory) { Text("Clear History", color = Color(0xFFFF6B6B)) }
                            }
                        }
                        if (state.history.isEmpty()) {
                            Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                                Text("No video watch history yet.", color = ZenflixColors.OnSurfaceMuted)
                            }
                        } else {
                            val fmt = remember { SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()) }
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(top = 6.dp, bottom = bottomClearance + 16.dp)
                            ) {
                                items(state.history, key = { it.id }) { h ->
                                    val card = h.titleSnapshot
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ZenflixColors.Surface)
                                            .clickable { onOpenTitle(h.titleId) }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(card?.title ?: h.titleId, color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "${if (h.episodeKey == "m") "Movie" else h.episodeKey.uppercase()} · ${h.percent}% · ${fmt.format(Date(h.watchedAt))}",
                                                color = ZenflixColors.OnSurfaceMuted,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                4 -> {
                    // Offline Downloads
                    if (state.downloads.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                            Text("No offline downloads yet.", color = ZenflixColors.OnSurfaceMuted)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = bottomClearance + 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.downloads, key = { it.id }) { dl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ZenflixColors.Surface)
                                        .clickable(enabled = dl.status == DownloadStatus.COMPLETED) {
                                            onPlayOffline(dl.titleId)
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(dl.titleName, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text(dl.fileName, color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Spacer(Modifier.height(6.dp))
                                        if (dl.status == DownloadStatus.DOWNLOADING || dl.status == DownloadStatus.QUEUED) {
                                            LinearProgressIndicator(
                                                progress = { dl.progressPercent / 100f },
                                                modifier = Modifier.fillMaxWidth().height(4.dp)
                                            )
                                            Text("${dl.progressPercent}% (${dl.downloadedBytes / (1024 * 1024)} MB)", color = ZenflixColors.Secondary, fontSize = 11.sp)
                                        } else {
                                            Text(dl.status.name, color = if (dl.status == DownloadStatus.COMPLETED) ZenflixColors.Green else Color(0xFFFF6B6B), fontSize = 11.sp)
                                        }
                                    }
                                    if (dl.status == DownloadStatus.COMPLETED) {
                                        IconButton(onClick = { onPlayOffline(dl.titleId) }) {
                                            Icon(ZenflixIcons.Play, contentDescription = "Play offline", tint = ZenflixColors.Green)
                                        }
                                    }
                                    IconButton(onClick = { vm.deleteDownload(dl.id) }) {
                                        Icon(ZenflixIcons.Delete, contentDescription = "Delete", tint = ZenflixColors.OnSurfaceMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val comicSubTabs = listOf(
                "Reading (${state.mangaProgress.size})",
                "Saved (${state.savedManga.size})",
                "History (${state.mangaProgress.size})"
            )
            LazyRow(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(comicSubTabs.indices.toList()) { idx ->
                    ZenflixFilterPill(
                        label = comicSubTabs[idx],
                        selected = comicSubTab == idx,
                        onClick = { comicSubTab = idx }
                    )
                }
            }

            when (comicSubTab) {
                0 -> {
                    // Currently Reading Comics
                    if (state.mangaProgress.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                            Text("No comics in progress yet.", color = ZenflixColors.OnSurfaceMuted)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.mangaProgress, key = { "reading_${it.mangaKey}" }) { progress ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ZenflixColors.Surface)
                                        .clickable { onOpenMangaReader(progress) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MangaCover(
                                        card = progress.manga,
                                        modifier = Modifier
                                            .width(56.dp)
                                            .height(78.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = progress.manga.title,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = progress.chapterTitle,
                                            color = ZenflixColors.OnSurfaceMuted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { progress.progressFraction },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp)),
                                            color = ZenflixColors.Primary,
                                            trackColor = ZenflixColors.SurfaceElevated
                                        )
                                        val pctText = if (progress.pageCount > 0) {
                                            "${(progress.progressFraction * 100).roundToInt()}% · Pg ${progress.pageIndex + 1}/${progress.pageCount} · ${progress.manga.providerLabel}"
                                        } else {
                                            progress.manga.providerLabel
                                        }
                                        Text(
                                            text = pctText,
                                            color = ZenflixColors.OnSurfaceMuted,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    IconButton(onClick = { onOpenManga(progress.manga) }) {
                                        Icon(ZenflixIcons.BookOpen, contentDescription = "Comic details", tint = ZenflixColors.Secondary)
                                    }
                                    IconButton(onClick = { vm.removeMangaProgress(progress.mangaKey) }) {
                                        Icon(ZenflixIcons.Delete, contentDescription = "Remove progress", tint = ZenflixColors.OnSurfaceMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Saved Comics
                    if (state.savedManga.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                            Text("No saved comics yet.", color = ZenflixColors.OnSurfaceMuted)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.savedManga, key = { "saved_manga_${it.mangaKey}" }) { saved ->
                                MangaPosterCard(
                                    card = saved.manga,
                                    onClick = { onOpenManga(saved.manga) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                2 -> {
                    // Comic Reading History
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        if (state.mangaProgress.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = vm::clearMangaHistory) { Text("Clear History", color = Color(0xFFFF6B6B)) }
                            }
                        }
                        if (state.mangaProgress.isEmpty()) {
                            Box(Modifier.fillMaxSize().padding(bottom = bottomClearance), contentAlignment = Alignment.Center) {
                                Text("No comic reading history yet.", color = ZenflixColors.OnSurfaceMuted)
                            }
                        } else {
                            val fmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(top = 6.dp, bottom = bottomClearance + 16.dp)
                            ) {
                                items(state.mangaProgress, key = { "hist_manga_${it.mangaKey}" }) { progress ->
                                    val pct = if (progress.pageCount > 0) "${(progress.progressFraction * 100).roundToInt()}%" else "Started"
                                    val dateStr = if (progress.updatedAt > 0L) " · ${fmt.format(Date(progress.updatedAt))}" else ""
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ZenflixColors.Surface)
                                            .clickable { onOpenManga(progress.manga) }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        MangaCover(
                                            card = progress.manga,
                                            modifier = Modifier
                                                .width(42.dp)
                                                .height(58.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = progress.manga.title,
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${progress.chapterTitle} · $pct · ${progress.manga.providerLabel}$dateStr",
                                                color = ZenflixColors.OnSurfaceMuted,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateListDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateListDialog = false },
            title = { Text("New Custom List") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("List name") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { if (name.isNotBlank()) vm.createCustomList(name); showCreateListDialog = false }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateListDialog = false }) { Text("Cancel") } }
        )
    }
}

/**
 * Dedicated Settings destination separated from Library & Local Data and reachable directly
 * from the bottom navigation bar.
 */
@Composable
fun MobileSettingsScreen(
    vm: LibraryViewModel,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckUpdates: () -> Unit = {},
    onOpenUpdate: () -> Unit = {}
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAnimeProvidersDialog by remember { mutableStateOf(false) }
    var showAnimeTokensDialog by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()?.let { vm.importBackupJson(it) }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val payload = vm.exportBackupJson()
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(payload) }
            }
        }
    }

    val bottomClearance = LocalBottomOverlayPadding.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
    ) {
        MobileAccountTopHeader(
            title = "Settings",
            state = state,
            updateState = updateState,
            vm = vm,
            onOpenUpdate = onOpenUpdate
        )

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text("Performance & Compatibility", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LiteGraphicsMode.entries) { mode ->
                        ZenflixFilterPill(
                            label = mode.label,
                            selected = state.settings.liteGraphicsMode == mode,
                            onClick = { vm.setLiteMode(mode) }
                        )
                    }
                }
            }
            item {
                SettingSwitchRow("Prefer Dub for Anime", state.settings.preferDubForAnime) { checked ->
                    vm.updateSettings { it.copy(preferDubForAnime = checked) }
                }
                if (!state.activeProfile.isKids) {
                    SettingSwitchRow("Allow Adult Anime Sources", state.settings.allowAdultAnimeSources) { checked ->
                        vm.updateSettings { it.copy(allowAdultAnimeSources = checked) }
                    }
                }
                SettingSwitchRow("Auto-Skip Intro", state.settings.autoSkipIntro) { checked ->
                    vm.updateSettings { it.copy(autoSkipIntro = checked) }
                }
                SettingSwitchRow("Auto-Skip Credits", state.settings.autoSkipCredits) { checked ->
                    vm.updateSettings { it.copy(autoSkipCredits = checked) }
                }
                SettingSwitchRow("Auto-Play Next Episode", state.settings.autoPlayNext) { checked ->
                    vm.updateSettings { it.copy(autoPlayNext = checked) }
                }
            }
            item {
                val selectable = remember(state.settings.allowAdultAnimeSources, state.activeProfile.isKids) {
                    AnimeProviderCatalog.selectableProviders(
                        includeAdult = state.settings.allowAdultAnimeSources && !state.activeProfile.isKids
                    )
                }
                val enabledCount = selectable.count { it.id !in state.settings.disabledAnimeProviders }
                Text("Anime Sources & Providers ($enabledCount/${selectable.size} active)", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ZenflixFilterPill(
                            label = "Auto Best",
                            selected = state.settings.preferredAnimeProvider == null,
                            onClick = { vm.updateSettings { it.copy(preferredAnimeProvider = null) } }
                        )
                    }
                    items(selectable.take(10), key = { it.id }) { desc ->
                        ZenflixFilterPill(
                            label = desc.label,
                            selected = state.settings.preferredAnimeProvider == desc.id,
                            onClick = {
                                vm.updateSettings {
                                    it.copy(preferredAnimeProvider = if (it.preferredAnimeProvider == desc.id) null else desc.id)
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { showAnimeProvidersDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("Manage All Providers", color = Color.White, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { showAnimeTokensDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("Kartoons / Rift Keys", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
            item {
                Text("Comic Reading Language", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MangaLanguageCatalog.options, key = { it.code }) { opt ->
                        ZenflixFilterPill(
                            label = opt.label,
                            selected = MangaLanguageCatalog.normalize(state.settings.preferredMangaLanguage) == opt.code,
                            onClick = {
                                vm.updateSettings { it.copy(preferredMangaLanguage = opt.code) }
                            }
                        )
                    }
                }
            }
            item {
                Text("Local Data Backup (No Login Needed)", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { exportLauncher.launch("zenflix-backup.json") }, modifier = Modifier.weight(1f)) {
                        Text("Export JSON")
                    }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }, modifier = Modifier.weight(1f)) {
                        Text("Import JSON", color = Color.White)
                    }
                }
            }
            item {
                Text("App Version & Updates", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zenflixGlass(
                            shape = RoundedCornerShape(12.dp),
                            alpha = 0.84f,
                            borderAlphaTop = 0.16f,
                            borderAlphaBottom = 0.04f,
                            borderWidthDp = 0.75f
                        )
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Zenflix v${updateState.currentVersion}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        updateState.statusText?.let { status ->
                            Text(status, color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = onCheckUpdates,
                        enabled = !updateState.isChecking
                    ) {
                        Text(if (updateState.isChecking) "Checking..." else "Check for Updates", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (showAnimeProvidersDialog) {
        val list = remember(state.settings.allowAdultAnimeSources, state.activeProfile.isKids) {
            AnimeProviderCatalog.selectableProviders(
                includeAdult = state.settings.allowAdultAnimeSources && !state.activeProfile.isKids
            )
        }
        AlertDialog(
            onDismissRequest = { showAnimeProvidersDialog = false },
            title = { Text("Anime Providers (${list.size})") },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { it.id }) { desc ->
                        val enabled = desc.id !in state.settings.disabledAnimeProviders
                        val tags = listOfNotNull(
                            desc.backend.name.lowercase().replaceFirstChar { it.uppercase() },
                            desc.declaredLanguage,
                            if (desc.requiresWebView) "WebView" else null,
                            if (desc.adultOnly) "18+" else null
                        ).joinToString(" • ")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ZenflixColors.SurfaceElevated)
                                .clickable {
                                    vm.updateSettings { cur ->
                                        val next = cur.disabledAnimeProviders.toMutableSet()
                                        if (enabled) next.add(desc.id) else next.remove(desc.id)
                                        cur.copy(disabledAnimeProviders = next)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(desc.label, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                Text(tags, color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { on ->
                                    vm.updateSettings { cur ->
                                        val next = cur.disabledAnimeProviders.toMutableSet()
                                        if (on) next.remove(desc.id) else next.add(desc.id)
                                        cur.copy(disabledAnimeProviders = next)
                                    }
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAnimeProvidersDialog = false }) { Text("Done") }
            }
        )
    }

    if (showAnimeTokensDialog) {
        var kartoonsTok by remember { mutableStateOf(state.settings.kartoonsAccountToken) }
        var riftKey by remember { mutableStateOf(state.settings.riftFirebaseApiKey) }
        AlertDialog(
            onDismissRequest = { showAnimeTokensDialog = false },
            title = { Text("Provider Credentials (Optional)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Kartoons requires your own account token(s). AnimeRift uses its gateway fallback unless a Firebase API key is supplied.",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = kartoonsTok,
                        onValueChange = { kartoonsTok = it },
                        label = { Text("Kartoons Token(s)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = riftKey,
                        onValueChange = { riftKey = it },
                        label = { Text("AnimeRift Firebase Key") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.updateSettings {
                        it.copy(
                            kartoonsAccountToken = kartoonsTok.trim(),
                            riftFirebaseApiKey = riftKey.trim()
                        )
                    }
                    showAnimeTokensDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAnimeTokensDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MobileAccountTopHeader(
    title: String,
    state: com.zenflix.core.ui.vm.LibraryUiState,
    updateState: AppUpdateUiState,
    vm: LibraryViewModel,
    onOpenUpdate: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var showProfileDialog by remember { mutableStateOf(false) }
    var pinPromptProfile by remember { mutableStateOf<UserProfile?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (updateState.latestInfo != null) {
                IconButton(onClick = onOpenUpdate) {
                    BadgedBox(
                        badge = {
                            Badge(containerColor = ZenflixColors.Primary)
                        }
                    ) {
                        Icon(
                            imageVector = ZenflixIcons.UpdateAvailable,
                            contentDescription = "Update ${updateState.latestInfo?.versionTag} available",
                            tint = ZenflixColors.Secondary
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .zenflixGlass(
                        shape = CircleShape,
                        alpha = 0.80f,
                        baseColor = ZenflixColors.SurfaceElevated
                    )
                    .clickable { showProfileDialog = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(profileAvatarColor(state.activeProfile)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(state.activeProfile.name.take(1).uppercase(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(6.dp))
                Text(state.activeProfile.name, color = Color.White, fontSize = 12.sp)
            }
        }
    }

    if (showProfileDialog) {
        var newName by remember { mutableStateOf("") }
        var isKids by remember { mutableStateOf(false) }
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text("Local Profiles (${state.profiles.size}/5)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.profiles.forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (p.id == state.activeProfile.id) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else ZenflixColors.SurfaceElevated)
                                .clickable {
                                    if (state.activeProfile.isKids && state.activeProfile.hasPin && !p.isKids) {
                                        pinPromptProfile = p
                                    } else {
                                        vm.switchProfile(p.id)
                                        showProfileDialog = false
                                    }
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, fontWeight = FontWeight.SemiBold)
                                if (p.isKids) {
                                    Spacer(Modifier.width(6.dp))
                                    BadgePill("KIDS ${p.kidMaxAge}+", textColor = ZenflixColors.Secondary)
                                }
                                if (p.hasPin) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(ZenflixIcons.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                }
                            }
                            if (state.profiles.size > 1 && p.id != "main") {
                                IconButton(onClick = { vm.deleteProfile(p.id) }, modifier = Modifier.size(24.dp)) {
                                    Icon(ZenflixIcons.Delete, contentDescription = "Delete")
                                }
                            }
                        }
                    }

                    if (state.profiles.size < 5) {
                        OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("New profile name") }, singleLine = true)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isKids, onCheckedChange = { isKids = it })
                            Text("Kids Profile (12+ limit)")
                        }
                        if (isKids) {
                            OutlinedTextField(
                                value = pin,
                                onValueChange = { pin = it.take(6) },
                                label = { Text("Exit PIN (4 digits)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true
                            )
                        }
                        Button(onClick = {
                            if (newName.isNotBlank()) {
                                vm.createProfile(newName, if (isKids) 12 else null, if (isKids) pin else null)
                                newName = ""; pin = ""; isKids = false
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Add Profile") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showProfileDialog = false }) { Text("Close") } }
        )
    }

    pinPromptProfile?.let { targetProfile ->
        var enteredPin by remember { mutableStateOf("") }
        var pinErr by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pinPromptProfile = null },
            title = { Text("Enter Kids Exit PIN") },
            text = {
                Column {
                    OutlinedTextField(
                        value = enteredPin,
                        onValueChange = { enteredPin = it; pinErr = false },
                        label = { Text("PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = pinErr
                    )
                    if (pinErr) Text("Incorrect PIN", color = Color(0xFFFF6B6B), fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        if (vm.verifyPin(state.activeProfile.id, enteredPin)) {
                            vm.switchProfile(targetProfile.id)
                            pinPromptProfile = null
                            showProfileDialog = false
                        } else {
                            pinErr = true
                        }
                    }
                }) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { pinPromptProfile = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun MobileDiscoverHubScreen(
    scheduleVm: ScheduleViewModel,
    tonightVm: TonightViewModel,
    franchisesVm: FranchisesViewModel,
    onOpenTitle: (String) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(ZenflixColors.Background)) {
        ZenflixSegmentedTabs(
            tabs = listOf("Tonight", "Schedule", "Franchises"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)
        )
        when (tab) {
            0 -> MobileTonightTab(tonightVm, onOpenTitle)
            1 -> MobileScheduleTab(scheduleVm, onOpenTitle)
            2 -> MobileFranchisesTab(franchisesVm, onOpenTitle)
        }
    }
}

@Composable
private fun MobileTonightTab(vm: TonightViewModel, onOpenTitle: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val bottomClearance = LocalBottomOverlayPadding.current
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("What to watch tonight?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Button(onClick = vm::rollPicks) {
                Icon(ZenflixIcons.Dice, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Spin 5")
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)) {
            items(listOf("" to "Any Mood", "thrilling" to "Thrilling", "funny" to "Funny", "warm" to "Feel-Good", "scary" to "Scary", "smart" to "Smart")) { (k, label) ->
                ZenflixFilterPill(label = label, selected = state.mood == k, onClick = { vm.setMood(k) })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(null to "Any time", 90 to "< 1.5h", 120 to "< 2h", 180 to "< 3h")) { (mins, label) ->
                ZenflixFilterPill(label = label, selected = state.maxMinutes == mins, onClick = { vm.setMaxMinutes(mins) })
            }
        }
        Spacer(Modifier.height(14.dp))
        if (state.isLoading) {
            ListRowsSkeleton(rowCount = 5, showThumb = true, bottomClearance = bottomClearance)
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = bottomClearance + 20.dp)
            ) {
                items(state.picks, key = { it.id }) { card ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zenflixGlass(
                                shape = RoundedCornerShape(12.dp),
                                alpha = 0.86f,
                                borderAlphaTop = 0.14f,
                                borderAlphaBottom = 0.04f,
                                borderWidthDp = 0.75f
                            )
                            .clickable { onOpenTitle(card.id) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = ImageUrlResolver.resolvePoster(card.poster, 240),
                            contentDescription = card.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(64.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(card.title, color = Color.White, fontWeight = FontWeight.Bold)
                            Text("${card.year} · ${card.genres.take(2).joinToString(" · ")}", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                            card.rating?.let { Text("★ %.1f".format(it), color = ZenflixColors.Gold, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileScheduleTab(vm: ScheduleViewModel, onOpenTitle: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val bottomClearance = LocalBottomOverlayPadding.current
    val filtered = state.allEntries.filter { state.selectedKind.isEmpty() || it.kind == state.selectedKind }.take(100)
    Column(Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(listOf("" to "All", "episode" to "TV", "anime" to "Anime", "digital" to "Digital", "theatre" to "Theatres")) { (k, label) ->
                ZenflixFilterPill(label = label, selected = state.selectedKind == k, onClick = { vm.setKind(k) })
            }
        }
        if (state.isLoading) {
            ListRowsSkeleton(rowCount = 7, showThumb = false, bottomClearance = bottomClearance, horizontalPadding = 16.dp)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zenflixGlass(
                                shape = RoundedCornerShape(10.dp),
                                alpha = 0.86f,
                                borderAlphaTop = 0.14f,
                                borderAlphaBottom = 0.04f,
                                borderWidthDp = 0.75f
                            )
                            .clickable { onOpenTitle(entry.title.id) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.title.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val epLabel = if (entry.season > 0) "S${entry.season} E${entry.episode} ${entry.episodeName}" else entry.kind.uppercase()
                            Text(epLabel.trim(), color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                        }
                        BadgePill(entry.dateStr ?: entry.kind.uppercase(), textColor = ZenflixColors.Secondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileFranchisesTab(vm: FranchisesViewModel, onOpenTitle: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val bottomClearance = LocalBottomOverlayPadding.current
    val detail = state.selectedDetail
    if (detail != null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.loadFranchises() }) {
                        Icon(ZenflixIcons.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Text(detail.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                Button(onClick = { vm.addAllToLibrary(detail) }) { Text("Add All") }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(112.dp),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(detail.titles, key = { it.id }) { card ->
                    PosterCard(card = card, onClick = { onOpenTitle(card.id) }, widthDp = 120)
                }
            }
        }
    } else {
        if (state.isLoading) {
            ListRowsSkeleton(rowCount = 7, showThumb = false, bottomClearance = bottomClearance, horizontalPadding = 16.dp)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.franchises, key = { it.slug }) { fran ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zenflixGlass(
                                shape = RoundedCornerShape(12.dp),
                                alpha = 0.86f,
                                borderAlphaTop = 0.14f,
                                borderAlphaBottom = 0.04f,
                                borderWidthDp = 0.75f
                            )
                            .clickable { vm.openFranchise(fran.slug) }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(fran.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        if (fran.titleCount > 0) BadgePill("${fran.titleCount} titles")
                    }
                }
            }
        }
    }
}
