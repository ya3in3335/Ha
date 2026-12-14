package com.metrolist.android.glass

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
            val likedIds by GlassLikes.ids.collectAsStateWithLifecycle()

            LaunchedEffect(connection) { connection.refreshPersistedPreview() }

            var tab by rememberSaveable { mutableStateOf(GlassTab.HOME) }
            val stack = remember { mutableStateListOf<GlassRoute>() }
            var playerOpen by rememberSaveable { mutableStateOf(false) }
            var pendingSearch by remember { mutableStateOf<String?>(null) }
            var menuSong by remember { mutableStateOf<SongItem?>(null) }

            fun selectTab(target: GlassTab) {
                stack.clear()
                tab = target
            }

            fun push(route: GlassRoute) {
                playerOpen = false
                stack.add(route)
            }

            fun search(query: String) {
                pendingSearch = query
                selectTab(GlassTab.SEARCH)
            }

            val actions =
                remember(connection) {
                    GlassActions(
                        playSongs = { songs, index ->
                            // One song plays with its radio after it; a list plays as that list.
                            if (songs.size == 1) connection.playSong(songs[index], "") else connection.playQueue(songs, index)
                        },
                        shuffleSongs = { songs, title -> connection.shuffleQueue(songs, title) },
                        openItem = { item ->
                            when (item) {
                                is SongItem -> connection.playSong(item, "")
                                is EpisodeItem -> connection.playSong(item.toSongItem(), "")
                                is AlbumItem -> push(GlassRoute.Album(item.id))
                                is PlaylistItem -> push(GlassRoute.Playlist(item.id, item.thumbnail))
                                is ArtistItem -> push(GlassRoute.Artist(item.id))
                                else -> search(item.title)
                            }
                        },
                        openArtist = { id -> push(GlassRoute.Artist(id)) },
                        search = ::search,
                        showSongMenu = { menuSong = it },
                    )
                }

            // Links, widgets and shortcuts that open the app.
            val fallbackArtist = stringResource(Res.string.youtube_music)
            LaunchedEffect(incomingIntent) {
                val intent = incomingIntent ?: return@LaunchedEffect
                when (val destination = intent.toIncomingDestination()) {
                    IncomingDestination.Home -> selectTab(GlassTab.HOME)
                    IncomingDestination.Library -> selectTab(GlassTab.LIBRARY)
                    IncomingDestination.Downloads -> push(GlassRoute.Downloads)
                    IncomingDestination.Settings -> selectTab(GlassTab.SETTINGS)
                    IncomingDestination.Login -> push(GlassRoute.Login)
                    IncomingDestination.Player -> playerOpen = true
                    is IncomingDestination.Search -> search(destination.query.orEmpty())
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
                        if (songs.isNotEmpty()) connection.playQueue(songs, finite = true) else search(destination.query)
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
                    is IncomingDestination.Album -> push(GlassRoute.Album(destination.id))
                    is IncomingDestination.Playlist -> push(GlassRoute.Playlist(destination.id, null))
                    is IncomingDestination.Artist -> push(GlassRoute.Artist(destination.id))
                    else -> Unit
                }
                onIncomingIntentConsumed(intent)
            }

            BackHandler(enabled = playerOpen || stack.isNotEmpty() || tab != GlassTab.HOME) {
                when {
                    playerOpen -> playerOpen = false
                    stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
                    else -> selectTab(GlassTab.HOME)
                }
            }

            CompositionLocalProvider(
                LocalPlayerConnection provides connection,
                LocalGlassActions provides actions,
                LocalGlassDownloadedIds provides downloadedIds,
                LocalGlassLikedIds provides likedIds,
                LocalGlassCurrentSongId provides currentSong?.id,
            ) {
                val density = LocalDensity.current
                var barsHeight by remember { mutableStateOf(0.dp) }
                val contentPadding = PaddingValues(bottom = barsHeight + 12.dp)
                val top = stack.lastOrNull()
                val showBars = top != GlassRoute.Login && top != GlassRoute.TokenLogin
                val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

                Box(Modifier.fillMaxSize()) {
                    // L0 and the screens: everything here is what the glass bars blur and refract.
                    Box(Modifier.fillMaxSize().glassSource()) {
                        GlassBackdrop(currentSong?.thumbnail)
                        AnimatedContent(
                            targetState = top ?: tab,
                            transitionSpec = {
                                (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.96f)) togetherWith fadeOut(tween(160))
                            },
                            label = "screen",
                        ) { screen ->
                            when (screen) {
                                GlassTab.HOME -> GlassHomeScreen(contentPadding, onOpenSettings = { selectTab(GlassTab.SETTINGS) })
                                GlassTab.SEARCH -> GlassSearchScreen(contentPadding, pendingSearch) { pendingSearch = null }
                                GlassTab.LIBRARY ->
                                    GlassLibraryScreen(
                                        contentPadding,
                                        onOpenLiked = { push(GlassRoute.Liked) },
                                        onOpenDownloads = { push(GlassRoute.Downloads) },
                                        onOpenSettings = { selectTab(GlassTab.SETTINGS) },
                                    )
                                GlassTab.SETTINGS -> GlassSettingsScreen(contentPadding, onOpenLogin = { push(GlassRoute.Login) })
                                is GlassRoute.Album -> GlassAlbumScreen(screen.id, contentPadding, back)
                                is GlassRoute.Playlist -> GlassPlaylistScreen(screen.id, screen.thumbnail, contentPadding, back)
                                is GlassRoute.Artist -> GlassArtistScreen(screen.id, contentPadding, back)
                                GlassRoute.Liked -> GlassLikedScreen(contentPadding, back)
                                GlassRoute.Downloads -> GlassDownloadsScreen(contentPadding, back)
                                GlassRoute.Login ->
                                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                                        LoginScreen(onNavigateBack = back, onNavigateToTokenLogin = { push(GlassRoute.TokenLogin) })
                                    }
                                GlassRoute.TokenLogin ->
                                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                                        TokenLoginScreen(onNavigateBack = back)
                                    }
                            }
                        }
                    }

                    // L2: the mini player and the navigation pill, melting together when close.
                    AnimatedVisibility(
                        visible = showBars,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Column(
                            Modifier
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
                            GlassNavigationBar(selected = tab, onSelect = ::selectTab)
                        }
                    }

                    // L3: the full player slides over everything.
                    AnimatedVisibility(
                        visible = playerOpen && currentSong != null,
                        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it },
                        exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 500f)) { it },
                    ) {
                        GlassFullPlayer(
                            connection,
                            onClose = { playerOpen = false },
                            onOpenArtist = { id -> push(GlassRoute.Artist(id)) },
                        )
                    }
                }

                menuSong?.let { song ->
                    val downloaded = song.id in downloadedIds
                    GlassSongMenu(
                        song = song,
                        isDownloaded = downloaded,
                        isLiked = song.id in likedIds,
                        onDismiss = { menuSong = null },
                        onToggleLike = { GlassLikes.toggle(song) },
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

/**
 * Glass Music's palette. Surfaces are neutral graphite (or clean white in light mode) so the colour
 * comes from two places only: the artwork of what is playing, and the green accent.
 */
private object GlassPalette {
    val Accent = Color(0xFF1DB954)
    val AccentLight = Color(0xFF169C46)

    val DarkSurface = Color(0xFF121212)
    val DarkContainers = listOf(Color(0xFF0B0B0B), Color(0xFF181818), Color(0xFF1F1F1F), Color(0xFF282828), Color(0xFF333333))
    val DarkOnSurface = Color(0xFFFFFFFF)
    val DarkOnSurfaceVariant = Color(0xFFB3B3B3)
    val DarkTertiary = Color(0xFF509BF5)

    val LightSurface = Color(0xFFFFFFFF)
    val LightContainers = listOf(Color(0xFFFFFFFF), Color(0xFFF7F7F7), Color(0xFFF0F0F0), Color(0xFFE9E9E9), Color(0xFFE1E1E1))
    val LightOnSurface = Color(0xFF121212)
    val LightOnSurfaceVariant = Color(0xFF5E5E5E)
    val LightTertiary = Color(0xFF2E77D0)
}

@Composable
private fun GlassAccentTheme(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val containers = if (dark) GlassPalette.DarkContainers else GlassPalette.LightContainers
    val surface = if (dark) GlassPalette.DarkSurface else GlassPalette.LightSurface
    val onSurface = if (dark) GlassPalette.DarkOnSurface else GlassPalette.LightOnSurface
    val onSurfaceVariant = if (dark) GlassPalette.DarkOnSurfaceVariant else GlassPalette.LightOnSurfaceVariant
    val colors =
        scheme.copy(
            primary = if (dark) GlassPalette.Accent else GlassPalette.AccentLight,
            onPrimary = if (dark) Color.Black else Color.White,
            secondaryContainer = if (dark) GlassPalette.Accent else GlassPalette.AccentLight,
            onSecondaryContainer = if (dark) Color.Black else Color.White,
            tertiary = if (dark) GlassPalette.DarkTertiary else GlassPalette.LightTertiary,
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = containers[3],
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLowest = containers[0],
            surfaceContainerLow = containers[1],
            surfaceContainer = containers[2],
            surfaceContainerHigh = containers[3],
            surfaceContainerHighest = containers[4],
            outline = onSurfaceVariant.copy(alpha = 0.5f),
            outlineVariant = onSurfaceVariant.copy(alpha = 0.2f),
        )
    MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        // Text and icons without an explicit colour follow the surface, never the platform's black.
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content)
    }
}

/** The floating L2 navigation pill. The selected tab widens and shows its name. */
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
            .padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassTab.entries.forEach { entry ->
            val isSelected = entry == selected
            val weight by animateFloatAsState(if (isSelected) 1.9f else 1f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "tabWeight")
            val background by animateColorAsState(
                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                label = "tabColor",
            )
            val content = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .bouncyClick(onClick = { onSelect(entry) })
                    .clip(CircleShape)
                    .background(background),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(entry.icon, contentDescription = stringResource(entry.label), tint = content, modifier = Modifier.size(22.dp))
                AnimatedVisibility(visible = isSelected, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    Text(
                        stringResource(entry.label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

/** Pages opened on top of a tab. */
private sealed interface GlassRoute {
    data class Album(
        val id: String,
    ) : GlassRoute

    data class Playlist(
        val id: String,
        val thumbnail: String?,
    ) : GlassRoute

    data class Artist(
        val id: String,
    ) : GlassRoute

    data object Liked : GlassRoute

    data object Downloads : GlassRoute

    data object Login : GlassRoute

    data object TokenLogin : GlassRoute
}
