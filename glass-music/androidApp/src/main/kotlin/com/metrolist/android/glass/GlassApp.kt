package com.metrolist.android.glass

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.android.App
import com.metrolist.android.locale.AppLocale
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.playback.SongDownloadManager
import com.metrolist.android.playback.resolveIncomingPlaybackSong
import com.metrolist.android.ui.IncomingDestination
import com.metrolist.android.ui.screens.LoginScreen
import com.metrolist.android.ui.theme.MetrolistTheme
import com.metrolist.android.ui.toIncomingDestination
import com.metrolist.android.viewmodels.LibraryViewModel
import com.metrolist.android.viewmodels.PlaybackViewModel
import com.metrolist.shared.auth.AuthManager
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.KIND_DOWNLOAD
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.home
import com.metrolist.shared.generated.resources.library
import com.metrolist.shared.generated.resources.search
import com.metrolist.shared.generated.resources.settings
import com.metrolist.shared.generated.resources.youtube_music
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.model.toSongItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.applyContentRegion
import com.metrolist.shared.ui.TokenLoginScreen
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.glass.glassGroup
import com.metrolist.shared.ui.glass.glassSource
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.GlassLevel
import com.metrolist.shared.ui.theme.resolveThemeSeedColor
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

enum class GlassTab(
    val label: StringResource,
    val icon: ImageVector,
) {
    HOME(Res.string.home, MetrolistIcons.Filled.Home),
    SEARCH(Res.string.search, MetrolistIcons.Filled.Search),
    LIBRARY(Res.string.library, MetrolistIcons.Filled.LibraryMusic),
    SETTINGS(Res.string.settings, MetrolistIcons.Filled.Settings),
}

private enum class GlassPage { LOGIN, TOKEN_LOGIN }

/**
 * Glass Music's own interface. It drives the same playback engine, extraction, downloads and library
 * database as before; only what is drawn on screen is new.
 */
@Composable
fun GlassApp(
    incomingIntent: Intent?,
    incomingPlaybackSong: Deferred<SongItem>?,
    onIncomingIntentConsumed: (Intent) -> Unit,
) {
    val context = LocalContext.current

    // Engine set-up the previous interface did on start: session, content region, library sync, network watch.
    LaunchedEffect(Unit) {
        val authManager = AuthManager()
        authManager.restorePersistedSession()
        authManager.restoreSession()
    }
    LifecycleStartEffect(Unit) {
        App.instance.playbackNetworkMonitor.refresh()
        onStopOrDispose { }
    }
    GlobalYouTube.applyContentRegion(
        contentCountry = Settings.shared.contentCountry,
        contentLanguage = Settings.shared.contentLanguage,
        systemLocale = AppLocale.systemLocale(context),
    )

    val playbackViewModel: PlaybackViewModel = koinViewModel()
    val libraryViewModel: LibraryViewModel = koinViewModel()
    LaunchedEffect(Settings.shared.dataSyncId, Settings.shared.accountEmail, Settings.shared.innerTubeAuthUser) {
        libraryViewModel.shared.refresh(force = false)
    }

    // Normal colours: the system wallpaper palette, or the song artwork when that option is on.
    val materialYouEnabled = Settings.shared.materialYouEnabled
    val songArtworkColorsEnabled = materialYouEnabled && Settings.shared.dynamicTheme
    Settings.shared.systemInDarkTheme = isSystemInDarkTheme()
    val darkTheme = Settings.shared.getCurrentThemeIsDark()
    val artworkSeedColor =
        playbackViewModel.seedColor
            .collectAsState()
            .value
            .takeIf { songArtworkColorsEnabled }

    MetrolistTheme(
        darkTheme = darkTheme,
        dynamicColor = materialYouEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && artworkSeedColor == null,
        themeColor =
            resolveThemeSeedColor(
                materialYouEnabled = materialYouEnabled,
                songArtworkColorsEnabled = songArtworkColorsEnabled,
                selectedThemeColor = Settings.shared.selectedThemeColor,
                artworkSeedColor = artworkSeedColor,
            ),
        themeColorFromArtwork = artworkSeedColor != null,
        pureBlack = Settings.shared.isPureBlackTheme(darkTheme),
    ) {
        GlassAccentTheme {
            val connection = playbackViewModel.playerConnection
            val scope = rememberCoroutineScope()
            val downloadManager: SongDownloadManager = koinInject()
            val database: MusicDatabase = koinInject()
            val downloadedIds by remember(database) {
                database.dao().cachedAudioIdsByKind(KIND_DOWNLOAD).distinctUntilChanged().map { it.toSet() }
            }.collectAsStateWithLifecycle(initialValue = emptySet())
            val currentSong by connection.currentSong.collectAsStateWithLifecycle()

            LaunchedEffect(connection) { connection.refreshPersistedPreview() }

            var tab by rememberSaveable { mutableStateOf(GlassTab.HOME) }
            var libraryTab by rememberSaveable { mutableStateOf(GlassLibraryTab.COLLECTION) }
            var page by rememberSaveable { mutableStateOf<GlassPage?>(null) }
            var playerOpen by rememberSaveable { mutableStateOf(false) }
            var pendingSearch by remember { mutableStateOf<String?>(null) }
            var menuSong by remember { mutableStateOf<SongItem?>(null) }

            val actions =
                remember(connection) {
                    GlassActions(
                        playSongs = { songs, index ->
                            // One song plays with its radio after it; a list plays as that list.
                            if (songs.size == 1) connection.playSong(songs[index], "") else connection.playQueue(songs, index)
                        },
                        openItem = { item ->
                            openItem(item, connection) { query ->
                                pendingSearch = query
                                tab = GlassTab.SEARCH
                            }
                        },
                        showSongMenu = { menuSong = it },
                    )
                }

            // Links, widgets and shortcuts that open the app.
            val fallbackArtist = stringResource(Res.string.youtube_music)
            LaunchedEffect(incomingIntent) {
                val intent = incomingIntent ?: return@LaunchedEffect
                when (val destination = intent.toIncomingDestination()) {
                    IncomingDestination.Home -> tab = GlassTab.HOME
                    IncomingDestination.Library -> {
                        libraryTab = GlassLibraryTab.COLLECTION
                        tab = GlassTab.LIBRARY
                    }
                    IncomingDestination.Downloads -> {
                        libraryTab = GlassLibraryTab.DOWNLOADS
                        tab = GlassTab.LIBRARY
                    }
                    IncomingDestination.Settings -> tab = GlassTab.SETTINGS
                    IncomingDestination.Login -> page = GlassPage.LOGIN
                    IncomingDestination.Player -> playerOpen = true
                    is IncomingDestination.Search -> {
                        pendingSearch = destination.query
                        tab = GlassTab.SEARCH
                    }
                    is IncomingDestination.PlaySearch -> {
                        val songs =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    GlobalYouTubeRepository.instance
                                        .searchFiltered(destination.query, SearchFilter.SONG)
                                        .items
                                        .filterIsInstance<SongItem>()
                                }.getOrDefault(emptyList())
                            }
                        if (songs.isNotEmpty()) {
                            connection.playQueue(songs, finite = true)
                        } else {
                            pendingSearch = destination.query
                            tab = GlassTab.SEARCH
                        }
                    }
                    is IncomingDestination.PlayVideo -> {
                        val song =
                            incomingPlaybackSong?.await() ?: resolveIncomingPlaybackSong(
                                videoId = destination.videoId,
                                fallbackArtist = fallbackArtist,
                                loadMetadata = GlobalYouTubeRepository.instance::getSongMetadata,
                                loadPlayerInformation = GlobalYouTubeRepository.instance::getSongPlayerInformation,
                            )
                        connection.playSong(song, "", startPositionMs = destination.startPositionMs)
                    }
                    is IncomingDestination.Album -> connection.playAlbum(destination.id, "")
                    is IncomingDestination.Playlist -> connection.playPlaylist(destination.id, "")
                    else -> Unit
                }
                onIncomingIntentConsumed(intent)
            }

            BackHandler(enabled = playerOpen || page != null || tab != GlassTab.HOME) {
                when {
                    playerOpen -> playerOpen = false
                    page != null -> page = null
                    else -> tab = GlassTab.HOME
                }
            }

            CompositionLocalProvider(
                LocalPlayerConnection provides connection,
                LocalGlassActions provides actions,
                LocalGlassDownloadedIds provides downloadedIds,
                LocalGlassCurrentSongId provides currentSong?.id,
            ) {
                val density = LocalDensity.current
                var barsHeight by remember { mutableStateOf(0.dp) }
                val contentPadding = PaddingValues(bottom = barsHeight + 12.dp)

                Box(Modifier.fillMaxSize()) {
                    // L0 and the screens: everything here is what the glass bars blur and refract.
                    Box(Modifier.fillMaxSize().glassSource()) {
                        GlassBackdrop(currentSong?.thumbnail)
                        when (page) {
                            GlassPage.LOGIN -> {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                                    LoginScreen(
                                        onNavigateBack = { page = null },
                                        onNavigateToTokenLogin = { page = GlassPage.TOKEN_LOGIN },
                                    )
                                }
                            }

                            GlassPage.TOKEN_LOGIN -> {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                                    TokenLoginScreen(onNavigateBack = { page = GlassPage.LOGIN })
                                }
                            }

                            null -> {
                                when (tab) {
                                    GlassTab.HOME -> {
                                        Box(Modifier.statusBarsPadding()) { GlassHomeScreen(contentPadding) }
                                    }

                                    GlassTab.SEARCH -> {
                                        GlassSearchScreen(contentPadding, pendingSearch) { pendingSearch = null }
                                    }

                                    GlassTab.LIBRARY -> {
                                        GlassLibraryScreen(contentPadding, libraryTab)
                                    }

                                    GlassTab.SETTINGS -> {
                                        GlassSettingsScreen(contentPadding, onOpenLogin = { page = GlassPage.LOGIN })
                                    }
                                }
                            }
                        }
                    }

                    // L2: the mini player and the navigation pill, melting together when close.
                    if (page == null) {
                        Column(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .onSizeChanged { barsHeight = with(density) { it.height.toDp() } }
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .glassGroup(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            currentSong?.let { song ->
                                GlassMiniPlayer(connection, song, onOpen = { playerOpen = true })
                            }
                            GlassNavigationBar(selected = tab, onSelect = { tab = it })
                        }
                    }

                    // L3: the full player slides over everything.
                    AnimatedVisibility(
                        visible = playerOpen && currentSong != null,
                        enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = 500f)) { it },
                        exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 600f)) { it },
                    ) {
                        GlassFullPlayer(connection, onClose = { playerOpen = false })
                    }
                }

                menuSong?.let { song ->
                    val downloaded = song.id in downloadedIds
                    GlassSongMenu(
                        song = song,
                        isDownloaded = downloaded,
                        onDismiss = { menuSong = null },
                        onPlayNext = { connection.playNext(song) },
                        onAddToQueue = { connection.addToQueue(song, playNext = false) },
                        onToggleDownload = {
                            scope.launch {
                                if (downloaded) downloadManager.removeDownload(song) else downloadManager.download(song)
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Spotify-style green on everything that marks "active": buttons, selected tabs, the playing song. */
private val GlassAccent = Color(0xFF1DB954)

@Composable
private fun GlassAccentTheme(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme =
            scheme.copy(
                primary = GlassAccent,
                onPrimary = Color.Black,
                secondaryContainer = GlassAccent,
                onSecondaryContainer = Color.Black,
            ),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

private fun openItem(
    item: YTItem,
    connection: PlayerConnection,
    searchFor: (String) -> Unit,
) {
    when (item) {
        is SongItem -> connection.playSong(item, "")
        is EpisodeItem -> connection.playSong(item.toSongItem(), "")
        is AlbumItem -> connection.playAlbum(item.id, item.title)
        is PlaylistItem -> connection.playPlaylist(item.id, item.title)
        is ArtistItem -> searchFor(item.title)
        else -> searchFor(item.title)
    }
}

/** The floating L2 navigation pill. */
@Composable
private fun GlassNavigationBar(
    selected: GlassTab,
    onSelect: (GlassTab) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .glass(GlassLevel.L2, CircleShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassTab.entries.forEach { entry ->
            val isSelected = entry == selected
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, CircleShape)
                    .clickable { onSelect(entry) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    entry.icon,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    stringResource(entry.label),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
