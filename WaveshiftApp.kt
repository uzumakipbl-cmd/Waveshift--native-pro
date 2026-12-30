package com.waveshift.nativepro.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.waveshift.nativepro.audio.PlayerUiState
import com.waveshift.nativepro.audio.WaveshiftService
import com.waveshift.nativepro.data.AppThemeMode
import com.waveshift.nativepro.data.MusicRepository
import com.waveshift.nativepro.data.Song
import com.waveshift.nativepro.data.WaveshiftCatalog
import com.waveshift.nativepro.overlay.DynamicIslandOverlay
import java.util.Calendar

private val FEATURED_GRADS = listOf(
    listOf(Color(0xFFFF2E93), Color(0xFFFF6B9D)),
    listOf(Color(0xFF4F46E5), Color(0xFF3B82F6)),
    listOf(Color(0xFFF97316), Color(0xFFF59E0B)),
    listOf(Color(0xFF06B6D4), Color(0xFF10B981)),
    listOf(Color(0xFFA855F7), Color(0xFFEC4899))
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WaveshiftApp(
    allSongs: List<Song>,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRescan: () -> Unit
) {
    val ctx = LocalContext.current
    val player by WaveshiftService.state.collectAsState()

    var themeMode by remember { mutableStateOf(AppThemeMode.OLED_BLACK) }
    var accentIdx by remember { mutableIntStateOf(0) }
    val userAccent = WaveshiftCatalog.accents[accentIdx % WaveshiftCatalog.accents.size].color

    val bgColor by animateColorAsState(
        when (themeMode) {
            AppThemeMode.OLED_BLACK -> Color(0xFF090A0F)
            AppThemeMode.MIDNIGHT -> Color(0xFF0F1424)
            AppThemeMode.LIGHT -> Color(0xFFF6F7FB)
        }, label = "bg"
    )
    val surfaceColor by animateColorAsState(
        when (themeMode) {
            AppThemeMode.OLED_BLACK -> Color(0xFF141722)
            AppThemeMode.MIDNIGHT -> Color(0xFF1A2136)
            AppThemeMode.LIGHT -> Color(0xFFFFFFFF)
        }, label = "surf"
    )
    val inkColor = if (themeMode == AppThemeMode.LIGHT) Color(0xFF111524) else Color(0xFFF7F8FC)
    val muteColor = if (themeMode == AppThemeMode.LIGHT) Color(0xFF667085) else Color(0xFF8C94AD)

    val coverAccent by animateColorAsState(
        targetValue = remember(player.currentArt, userAccent) {
            MusicRepository.extractAccentColor(player.currentArt, userAccent)
        },
        animationSpec = tween(550),
        label = "coverAccent"
    )

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") } // All, Favorites, Cuts
    val favorites = remember { mutableStateListOf<Long>() }
    val selectedIds = remember { mutableStateListOf<Long>() }

    var showFullPlayer by remember { mutableStateOf(false) }
    var showSoundSheet by remember { mutableStateOf(false) }
    var showCutSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    val filteredSongs = remember(allSongs, searchQuery, activeFilter, favorites.size) {
        allSongs.filter { s ->
            val matchFilter = when (activeFilter) {
                "Favorites" -> favorites.contains(s.id)
                "Cuts" -> s.folderName.equals("Waveshift", ignoreCase = true)
                else -> true
            }
            val matchQ = searchQuery.isBlank() ||
                s.title.contains(searchQuery, ignoreCase = true) ||
                s.artist.contains(searchQuery, ignoreCase = true)
            matchFilter && matchQ
        }
    }

    val greeting = remember {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            h < 12 -> "Good Morning"
            h < 17 -> "Good Afternoon"
            else -> "Good Evening"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (!hasPermission) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.MusicNote, null, tint = userAccent, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(16.dp))
                Text("Waveshift Pro", fontSize = 26.sp, fontWeight = FontWeight.Black, color = inkColor)
                Spacer(Modifier.height(8.dp))
                Text("Allow Audio access to load your music library", color = muteColor, fontSize = 14.sp)
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = userAccent)
                ) { Text("Allow Music Access") }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Multi-Select Action Bar OR Top Header
                if (selectedIds.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(surfaceColor)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { selectedIds.clear() }) {
                            Icon(Icons.Rounded.Close, "Cancel", tint = inkColor)
                        }
                        Text("${selectedIds.size} selected", color = inkColor, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        FilterChip(
                            selected = true,
                            onClick = {
                                val picks = selectedIds.mapNotNull { id -> allSongs.find { it.id == id } }
                                WaveshiftService.insertPlayNext(picks)
                                selectedIds.clear()
                            },
                            label = { Text("Play Next") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = userAccent, selectedLabelColor = Color.White)
                        )
                        Spacer(Modifier.width(8.dp))
                        FilterChip(
                            selected = false,
                            onClick = {
                                val picks = selectedIds.mapNotNull { id -> allSongs.find { it.id == id } }
                                WaveshiftService.addToQueue(picks)
                                selectedIds.clear()
                            },
                            label = { Text("Queue") }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(greeting, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = muteColor)
                            Text("Your Library", fontSize = 26.sp, fontWeight = FontWeight.Black, color = inkColor)
                        }
                        IconButton(onClick = { accentIdx = (accentIdx + 1) % WaveshiftCatalog.accents.size }) {
                            Icon(Icons.Rounded.Palette, "Accent", tint = userAccent)
                        }
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(Icons.Rounded.Settings, "Settings", tint = inkColor)
                        }
                    }
                }

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search tracks, artists...", color = muteColor, fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = muteColor) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = surfaceColor,
                        unfocusedContainerColor = surfaceColor,
                        focusedBorderColor = userAccent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = inkColor,
                        unfocusedTextColor = inkColor
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )

                Spacer(Modifier.height(10.dp))

                // Main 120fps LazyColumn
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = if (player.currentSong != null) 96.dp else 20.dp)
                ) {
                    // Quick-Access 4 Cards
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickCard("All Songs", "${allSongs.size}", Icons.Rounded.MusicNote, userAccent, surfaceColor, inkColor, muteColor, activeFilter == "All", Modifier.weight(1f)) { activeFilter = "All" }
                            QuickCard("Favorites", "${favorites.size}", Icons.Rounded.Favorite, Color(0xFFFF3B7F), surfaceColor, inkColor, muteColor, activeFilter == "Favorites", Modifier.weight(1f)) { activeFilter = "Favorites" }
                            QuickCard("My Cuts", "Waveshift", Icons.Rounded.ContentCut, Color(0xFFA855F7), surfaceColor, inkColor, muteColor, activeFilter == "Cuts", Modifier.weight(1f)) { activeFilter = "Cuts" }
                            QuickCard("FX Studio", player.activeMode.name.take(8), Icons.Rounded.Tune, Color(0xFF1ED760), surfaceColor, inkColor, muteColor, false, Modifier.weight(1f)) { showSoundSheet = true }
                        }
                    }

                    // Horizontal Featured Artwork Carousel (Exact Figma Style)
                    if (searchQuery.isBlank() && activeFilter == "All" && allSongs.isNotEmpty()) {
                        item {
                            Text(
                                "Featured",
                                fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = inkColor,
                                modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 8.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val featured = allSongs.take(8)
                                itemsIndexed(featured, key = { _, s -> "feat_${s.id}" }) { idx, song ->
                                    Column(
                                        modifier = Modifier
                                            .width(134.dp)
                                            .clickable { WaveshiftService.playQueue(ctx, allSongs, idx) }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(134.dp)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(Brush.linearGradient(FEATURED_GRADS[idx % FEATURED_GRADS.size])),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(38.dp))
                                            AsyncImage(
                                                model = song.albumArtUri,
                                                contentDescription = song.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(song.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = inkColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(song.artist, fontSize = 11.sp, color = muteColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    // All Tracks Header
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (activeFilter == "All") "All Tracks (${filteredSongs.size})" else "$activeFilter (${filteredSongs.size})",
                                fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = inkColor, modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Shuffle",
                                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = userAccent,
                                modifier = Modifier.clickable {
                                    if (filteredSongs.isNotEmpty()) {
                                        WaveshiftService.playQueue(ctx, filteredSongs.shuffled(), 0)
                                    }
                                }
                            )
                        }
                    }

                    // Song Rows with Real Album Art + Live 3-Bar Equalizer + Long-Press Multi-Select
                    itemsIndexed(filteredSongs, key = { _, s -> s.id }) { idx, song ->
                        val isCurrent = player.currentSong?.id == song.id
                        val isSelected = selectedIds.contains(song.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    when {
                                        isSelected -> userAccent.copy(alpha = 0.20f)
                                        isCurrent -> userAccent.copy(alpha = 0.11f)
                                        else -> Color.Transparent
                                    }
                                )
                                .combinedClickable(
                                    onClick = {
                                        if (selectedIds.isNotEmpty()) {
                                            if (isSelected) selectedIds.remove(song.id) else selectedIds.add(song.id)
                                        } else {
                                            WaveshiftService.playQueue(ctx, filteredSongs, idx)
                                        }
                                    },
                                    onLongClick = {
                                        if (isSelected) selectedIds.remove(song.id) else selectedIds.add(song.id)
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Brush.linearGradient(FEATURED_GRADS[(song.id % FEATURED_GRADS.size).toInt().coerceAtLeast(0)])),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
                                AsyncImage(
                                    model = song.albumArtUri,
                                    contentDescription = song.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isCurrent) {
                                    Box(
                                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        LiveSpectrumBars(isPlaying = player.isPlaying, color = userAccent, barCount = 3)
                                    }
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    fontSize = 15.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isCurrent) userAccent else inkColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${song.artist} · ${formatTimeMs(song.durationMs)}",
                                    fontSize = 12.sp, color = muteColor, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = {
                                if (favorites.contains(song.id)) favorites.remove(song.id) else favorites.add(song.id)
                            }) {
                                Icon(
                                    if (favorites.contains(song.id)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    "Favorite",
                                    tint = if (favorites.contains(song.id)) Color(0xFFFF3B7F) else muteColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Floating Mini Player (with Live 4-Bar Spectrum Wave!)
            val activeSong = player.currentSong
            AnimatedVisibility(
                visible = activeSong != null && !showFullPlayer,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (activeSong != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = surfaceColor,
                        shadowElevation = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                            .clickable { showFullPlayer = true }
                    ) {
                        Column {
                            val prog = if (player.durationMs > 0) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f
                            LinearProgressIndicator(
                                progress = { prog },
                                color = coverAccent,
                                trackColor = Color.Transparent,
                                modifier = Modifier.fillMaxWidth().height(2.5.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = activeSong.albumArtUri,
                                    contentDescription = activeSong.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(userAccent.copy(alpha = 0.25f))
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activeSong.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = inkColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(activeSong.artist, fontSize = 11.5.sp, color = muteColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                LiveSpectrumBars(isPlaying = player.isPlaying, color = coverAccent, barCount = 4, modifier = Modifier.size(22.dp, 15.dp))
                                Spacer(Modifier.width(8.dp))
                                SpringBounceBox(onClick = { WaveshiftService.togglePlayPause() }) {
                                    Box(
                                        modifier = Modifier.size(40.dp).clip(CircleShape).background(coverAccent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play", tint = Color.White)
                                    }
                                }
                                Spacer(Modifier.width(4.dp))
                                IconButton(onClick = { WaveshiftService.skipNext() }) {
                                    Icon(Icons.Rounded.SkipNext, "Next", tint = inkColor)
                                }
                            }
                        }
                    }
                }
            }
        }

        // FULL NOW PLAYING SCREEN (Smooth Spring Slide-Up + Cover-Art Adaptive Gradient + Up Next!)
        AnimatedVisibility(
            visible = showFullPlayer && player.currentSong != null,
            enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = slideOutVertically(tween(240)) { it } + fadeOut()
        ) {
            player.currentSong?.let { song ->
                FullNowPlayingScreen(
                    player = player,
                    song = song,
                    bgColor = bgColor,
                    coverAccent = coverAccent,
                    isFav = favorites.contains(song.id),
                    onToggleFav = { if (favorites.contains(song.id)) favorites.remove(song.id) else favorites.add(song.id) },
                    onClose = { showFullPlayer = false },
                    onOpenSoundFx = { showSoundSheet = true },
                    onOpenCutSave = { showCutSheet = true },
                    onOpenQueue = { showQueueSheet = true },
                    onOpenSettings = { showSettingsSheet = true }
                )
            }
        }
    }

    // 25 SOUND MODES + PRO 5-BAND EQ SHEET
    if (showSoundSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSoundSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = surfaceColor
        ) {
            SoundStudioSheet(player, userAccent, inkColor, muteColor) {
                showSoundSheet = false
                showCutSheet = true
            }
        }
    }

    // CUT & SAVE STUDIO SHEET (Exports Active Sound Mode to Music/Waveshift/ for Alight Motion!)
    if (showCutSheet && player.currentSong != null) {
        ModalBottomSheet(
            onDismissRequest = { showCutSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = surfaceColor
        ) {
            CutSaveStudioSheet(player, userAccent, inkColor, muteColor, onExportDone = onRescan)
        }
    }

    // SETTINGS, THEMES, CROSSFADE, SLEEP TIMER & DYNAMIC ISLAND SHEET
    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = surfaceColor
        ) {
            SettingsSheet(
                player = player,
                themeMode = themeMode,
                accentIdx = accentIdx,
                inkColor = inkColor,
                muteColor = muteColor,
                onThemeChange = { themeMode = it },
                onAccentChange = { accentIdx = it },
                onEnableIsland = {
                    val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    ctx.startActivity(i)
                },
                islandEnabled = DynamicIslandOverlay.canDraw(ctx)
            )
        }
    }

    // QUEUE SHEET
    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }, containerColor = surfaceColor) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Playing Queue (${player.queue.size})", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = inkColor)
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    itemsIndexed(player.queue) { idx, qSong ->
                        val active = idx == player.queueIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    WaveshiftService.playQueue(ctx, player.queue, idx)
                                    showQueueSheet = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${idx + 1}", color = if (active) userAccent else muteColor, modifier = Modifier.width(28.dp), fontWeight = FontWeight.Bold)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(qSong.title, color = if (active) userAccent else inkColor, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(qSong.artist, color = muteColor, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickCard(
    title: String, sub: String, icon: ImageVector, tint: Color,
    surface: Color, ink: Color, mute: Color, selected: Boolean,
    modifier: Modifier, onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(surface)
            .border(1.dp, if (selected) tint else Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(title, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, fontSize = 10.sp, color = mute, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullNowPlayingScreen(
    player: PlayerUiState,
    song: Song,
    bgColor: Color,
    coverAccent: Color,
    isFav: Boolean,
    onToggleFav: () -> Unit,
    onClose: () -> Unit,
    onOpenSoundFx: () -> Unit,
    onOpenCutSave: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSettings: () -> Unit
) {
    // Smooth Apple/Lark subtle scale on play/pause (NO beat-dance jumping!)
    val artScale by animateFloatAsState(
        targetValue = if (player.isPlaying) 1.0f else 0.93f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "artScale"
    )
    var draggingPos by remember { mutableStateOf<Float?>(null) }
    val upNextSong = remember(player.queue, player.queueIndex) {
        if (player.queue.size > 1 && player.queueIndex >= 0) player.queue[(player.queueIndex + 1) % player.queue.size] else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(coverAccent.copy(alpha = 0.45f), coverAccent.copy(alpha = 0.15f), bgColor)
                )
            )
            .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Bar
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.clickable(onClick = onOpenSoundFx)
            ) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(player.activeMode.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.clickable(onClick = onOpenCutSave)
            ) {
                Row(modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ContentCut, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cut", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.weight(0.5f))

        // Animated Album Art Reveal (Crossfade + Subtle Play Scale, ZERO Beat-Dance!)
        AnimatedContent(
            targetState = song.albumArtUri,
            transitionSpec = { (fadeIn(tween(300)) + scaleIn(initialScale = 0.94f, animationSpec = tween(300))) togetherWith fadeOut(tween(200)) },
            label = "artReveal"
        ) { artUri ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .aspectRatio(1f)
                    .scale(artScale)
                    .shadow(24.dp, RoundedCornerShape(24.dp), ambientColor = coverAccent, spotColor = coverAccent)
                    .clip(RoundedCornerShape(24.dp))
                    .background(coverAccent.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(84.dp))
                AsyncImage(model = artUri, contentDescription = song.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }

        Spacer(Modifier.weight(0.5f))

        // Title + Artist + Animated Heart
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    song.title,
                    fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White,
                    maxLines = 1, modifier = Modifier.basicMarquee()
                )
                Spacer(Modifier.height(2.dp))
                Text(song.artist, fontSize = 14.sp, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SpringBounceBox(onClick = onToggleFav, pressedScale = 0.78f) {
                Icon(
                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    "Favorite",
                    tint = if (isFav) Color(0xFFFF3B7F) else Color.White,
                    modifier = Modifier.padding(8.dp).size(26.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // SeekBar + Timestamps
        val dur = player.durationMs.coerceAtLeast(1000L).toFloat()
        val sliderVal = draggingPos ?: player.positionMs.toFloat().coerceIn(0f, dur)
        Slider(
            value = sliderVal,
            onValueChange = { draggingPos = it },
            onValueChangeFinished = {
                draggingPos?.let { WaveshiftService.seek(it.toLong()) }
                draggingPos = null
            },
            valueRange = 0f..dur,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = coverAccent,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(formatTimeMs(sliderVal.toLong()), fontSize = 12.sp, color = Color.White.copy(alpha = 0.72f))
            Spacer(Modifier.weight(1f))
            Text(formatTimeMs(player.durationMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.72f))
        }

        Spacer(Modifier.height(12.dp))

        // Transport Controls (Exact Figma Vibrant Accent Play Circle!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { WaveshiftService.toggleShuffle() }) {
                Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (player.shuffle) coverAccent else Color.White.copy(alpha = 0.65f))
            }
            SpringBounceBox(onClick = { WaveshiftService.skipPrev() }) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            SpringBounceBox(onClick = { WaveshiftService.togglePlayPause() }) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .shadow(18.dp, CircleShape, spotColor = coverAccent)
                        .clip(CircleShape)
                        .background(coverAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }
            SpringBounceBox(onClick = { WaveshiftService.skipNext() }) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            IconButton(onClick = { WaveshiftService.cycleRepeat() }) {
                Icon(
                    if (player.repeatMode == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    "Repeat",
                    tint = if (player.repeatMode > 0) coverAccent else Color.White.copy(alpha = 0.65f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Up Next Preview Strip (Exact Figma Video Feature!)
        if (upNextSong != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { WaveshiftService.skipNext() }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = upNextSong.albumArtUri,
                    contentDescription = upNextSong.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(coverAccent.copy(alpha = 0.25f))
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("UP NEXT", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = coverAccent)
                    Text(upNextSong.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.6f))
            }
        }

        Spacer(Modifier.height(10.dp))

        // Bottom Dock
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            DockAction(Icons.Rounded.Tune, "Modes & EQ", onOpenSoundFx)
            DockAction(Icons.Rounded.ContentCut, "Cut & Save", onOpenCutSave)
            DockAction(Icons.Rounded.Bedtime, if (player.sleepMinutesLeft > 0) "${player.sleepMinutesLeft}m" else "Timer", onOpenSettings)
            DockAction(Icons.Rounded.QueueMusic, "Queue", onOpenQueue)
        }
    }
}

@Composable
private fun DockAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.72f), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SoundStudioSheet(
    player: PlayerUiState, accent: Color, ink: Color, mute: Color, onOpenCut: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0 = 25 Modes, 1 = 5-Band EQ
    val eqLabels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Studio Sound FX", fontSize = 19.sp, fontWeight = FontWeight.Black, color = ink, modifier = Modifier.weight(1f))
            FilterChip(selected = true, onClick = onOpenCut, label = { Text("Cut & Save") })
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("25 Sound Modes") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Pro 5-Band EQ") })
        }
        Spacer(Modifier.height(10.dp))

        if (tab == 0) {
            LazyColumn(modifier = Modifier.height(360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WaveshiftCatalog.soundModes.chunked(2)) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { mode ->
                            val active = player.activeMode.id == mode.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) accent else Color.White.copy(alpha = 0.06f),
                                modifier = Modifier.weight(1f).clickable { WaveshiftService.applySoundMode(mode) }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(mode.name, color = if (active) Color.White else ink, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(mode.category, color = if (active) Color.White.copy(alpha = 0.8f) else mute, fontSize = 11.sp)
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Column(modifier = Modifier.height(360.dp)) {
                eqLabels.forEachIndexed { idx, lbl ->
                    val v = player.eqBands.getOrElse(idx) { 0f }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(lbl, color = ink, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(48.dp))
                        Slider(
                            value = v,
                            onValueChange = { WaveshiftService.updateEqBand(idx, it) },
                            valueRange = -10f..10f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                            modifier = Modifier.weight(1f)
                        )
                        Text("${if (v >= 0) "+" else ""}${v.toInt()}dB", color = mute, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CutSaveStudioSheet(
    player: PlayerUiState, accent: Color, ink: Color, mute: Color, onExportDone: () -> Unit
) {
    val ctx = LocalContext.current
    val song = player.currentSong ?: return
    val totalSec = (player.durationMs / 1000f).coerceAtLeast(5f)
    var startSec by remember(song.id) { mutableStateOf((player.positionMs / 1000f).coerceIn(0f, totalSec - 2f)) }
    var endSec by remember(song.id) { mutableStateOf((startSec + 30f).coerceAtMost(totalSec)) }
    var clipTitle by remember(song.id, player.activeMode.id) {
        mutableStateOf("${song.title.take(36)} (${player.activeMode.name})")
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text("Cut & Save Studio", fontSize = 19.sp, fontWeight = FontWeight.Black, color = ink)
        Text("Active Mode: ${player.activeMode.name} · Saves to Music/Waveshift/", fontSize = 12.sp, color = mute)
        Spacer(Modifier.height(14.dp))

        Text("Start: ${formatTimeMs((startSec * 1000).toLong())}", color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Slider(
            value = startSec,
            onValueChange = { startSec = it.coerceAtMost(endSec - 2f).coerceAtLeast(0f) },
            valueRange = 0f..totalSec,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )

        Text("End: ${formatTimeMs((endSec * 1000).toLong())} (Clip: ${formatTimeMs(((endSec - startSec) * 1000).toLong())})", color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Slider(
            value = endSec,
            onValueChange = { endSec = it.coerceAtLeast(startSec + 2f).coerceAtMost(totalSec) },
            valueRange = 0f..totalSec,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )

        OutlinedTextField(
            value = clipTitle,
            onValueChange = { clipTitle = it },
            label = { Text("Export File Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    WaveshiftService.seek((startSec * 1000).toLong())
                    if (!player.isPlaying) WaveshiftService.togglePlayPause()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f))
            ) { Text("Preview", color = ink) }

            Button(
                onClick = {
                    WaveshiftService.exportActiveClip(ctx, (startSec * 1000).toLong(), (endSec * 1000).toLong(), clipTitle)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = accent)
            ) { Text("Save to Music", color = Color.White) }
        }

        if (player.exportProgress >= 0) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { (player.exportProgress / 100f).coerceIn(0f, 1f) },
                color = accent,
                modifier = Modifier.fillMaxWidth()
            )
            if (player.exportProgress == 100) onExportDone()
        }
        if (player.exportStatus.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(player.exportStatus, fontSize = 12.sp, color = accent)
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun SettingsSheet(
    player: PlayerUiState,
    themeMode: AppThemeMode,
    accentIdx: Int,
    inkColor: Color,
    muteColor: Color,
    onThemeChange: (AppThemeMode) -> Unit,
    onAccentChange: (Int) -> Unit,
    onEnableIsland: () -> Unit,
    islandEnabled: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text("Appearance & Playback", fontSize = 19.sp, fontWeight = FontWeight.Black, color = inkColor)
        Spacer(Modifier.height(12.dp))

        Text("Theme", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = muteColor)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppThemeMode.entries.forEach { m ->
                FilterChip(selected = themeMode == m, onClick = { onThemeChange(m) }, label = { Text(m.label) })
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("Accent Color", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = muteColor)
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(WaveshiftCatalog.accents) { idx, a ->
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(a.color)
                        .border(if (idx == accentIdx) 3.dp else 0.dp, Color.White, CircleShape)
                        .clickable { onAccentChange(idx) }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("Native Crossfade", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = muteColor)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Gapless", 3 to "3s", 5 to "5s", 8 to "8s", 12 to "12s").forEach { (sec, lbl) ->
                FilterChip(selected = player.crossfadeSec == sec, onClick = { WaveshiftService.setCrossfade(sec) }, label = { Text(lbl) })
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Sleep Timer", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = muteColor)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (min, lbl) ->
                FilterChip(selected = player.sleepMinutesLeft == min, onClick = { WaveshiftService.setSleepTimer(min) }, label = { Text(lbl) })
            }
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onEnableIsland,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = WaveshiftCatalog.accents[accentIdx].color)
        ) {
            Text(if (islandEnabled) "Dynamic Island Active ✓ (Manage Permission)" else "Enable Dynamic Island Overlay", color = Color.White)
        }
        Spacer(Modifier.height(20.dp))
    }
}
