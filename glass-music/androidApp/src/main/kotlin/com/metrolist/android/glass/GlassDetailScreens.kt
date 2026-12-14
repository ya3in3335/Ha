package com.metrolist.android.glass

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.metrolist.android.playback.SongDownloadManager
import com.metrolist.android.viewmodels.AlbumViewModel
import com.metrolist.android.viewmodels.ArtistViewModel
import com.metrolist.android.viewmodels.PlaylistViewModel
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_download
import com.metrolist.shared.generated.resources.downloads
import com.metrolist.shared.generated.resources.glass_downloads_empty
import com.metrolist.shared.generated.resources.glass_liked_empty
import com.metrolist.shared.generated.resources.liked_songs
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.shuffle
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.GlassLevel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Composable
fun GlassAlbumScreen(
    albumId: String,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val viewModel: AlbumViewModel = koinViewModel(key = "glass_album_$albumId", parameters = { parametersOf(albumId) })
    val actions = LocalGlassActions.current
    val page by viewModel.shared.albumPage
    val loading by viewModel.shared.isLoading
    val album = page?.album
    val songs = page?.songs.orEmpty()
    CollectionPage(
        title = album?.title.orEmpty(),
        subtitle = album?.let { listOfNotNull(it.artists.names().ifBlank { null }, it.year).joinToString(" · ") },
        artwork = album?.thumbnail,
        songs = songs,
        loading = loading && songs.isEmpty(),
        numbered = true,
        contentPadding = contentPadding,
        onBack = onBack,
        onArtistClick = album?.artists?.firstOrNull()?.id?.let { id -> { actions.openArtist(id) } },
    )
}

@Composable
fun GlassPlaylistScreen(
    playlistId: String,
    thumbnail: String?,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val viewModel: PlaylistViewModel =
        koinViewModel(key = "glass_playlist_$playlistId", parameters = { parametersOf(playlistId, thumbnail) })
    val info by viewModel.playlistInfo
    val songs by viewModel.songs
    val loading by viewModel.isLoading
    CollectionPage(
        title = info?.title.orEmpty(),
        subtitle = info?.author,
        artwork = info?.thumbnail ?: thumbnail,
        songs = songs,
        loading = loading && songs.isEmpty(),
        numbered = false,
        contentPadding = contentPadding,
        onBack = onBack,
        onNearEnd = { lastVisible -> viewModel.loadMore(lastVisible) },
    )
}

@Composable
fun GlassLikedScreen(
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val database: MusicDatabase = koinInject()
    val songs by remember(database) {
        database.dao().likedSongsByCreateDateAsc().map { list -> list.map { it.toSongItem() }.asReversed() }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    CollectionPage(
        title = stringResource(Res.string.liked_songs),
        subtitle = null,
        artwork = null,
        icon = MetrolistIcons.Filled.Favorite,
        songs = songs,
        loading = false,
        numbered = false,
        emptyText = stringResource(Res.string.glass_liked_empty),
        contentPadding = contentPadding,
        onBack = onBack,
    )
}

@Composable
fun GlassDownloadsScreen(
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val database: MusicDatabase = koinInject()
    val songs by remember(database) {
        database.dao().downloadedSongsByCreateDateAsc().map { list -> list.map { it.toSongItem() }.asReversed() }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    CollectionPage(
        title = stringResource(Res.string.downloads),
        subtitle = null,
        artwork = null,
        icon = MetrolistIcons.Filled.Download,
        songs = songs,
        loading = false,
        numbered = false,
        showDownloadAll = false,
        emptyText = stringResource(Res.string.glass_downloads_empty),
        contentPadding = contentPadding,
        onBack = onBack,
    )
}

@Composable
fun GlassArtistScreen(
    artistId: String,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val viewModel: ArtistViewModel = koinViewModel(key = "glass_artist_$artistId", parameters = { parametersOf(artistId) })
    val state by viewModel.shared.uiState.collectAsStateWithLifecycle()
    val actions = LocalGlassActions.current
    val artist = state.artistInfo
    val image = state.appleMusicArtworkUrl ?: artist?.banner ?: artworkAt(artist?.thumbnail, 1080)
    val tone by rememberArtworkColor(artist?.thumbnail)
    val songSections = state.sections.filterValues { items -> items.isNotEmpty() && items.all { it is SongItem } }
    val topSongs = songSections.values.firstOrNull().orEmpty().filterIsInstance<SongItem>()
    val listState = rememberLazyListState()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = contentPadding) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth().aspectRatio(0.95f).background(tone.asBackgroundTone())) {
                    if (image != null) {
                        AsyncImage(
                            model = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier.fillMaxSize().graphicsLayer {
                                    // Parallax: the photo moves at half the scroll speed.
                                    translationY = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset / 2f else 0f
                                },
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0.35f to Color.Transparent,
                                1f to MaterialTheme.colorScheme.surface,
                            ),
                        ),
                    )
                    Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                        Text(
                            artist?.title.orEmpty(),
                            style = glassDisplayStyle().copy(fontSize = glassDisplayStyle().fontSize * 1.3f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        artist?.subscribers?.let {
                            Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (topSongs.isNotEmpty()) {
                item(key = "actions") {
                    ActionRow(
                        onPlay = { actions.playSongs(topSongs, 0) },
                        onShuffle = { actions.shuffleSongs(topSongs, artist?.title) },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
            if (state.isLoading && state.sections.isEmpty()) {
                item(key = "loading") { GlassLoading() }
            }
            state.sections.entries.forEachIndexed { index, (title, items) ->
                if (items.isEmpty()) return@forEachIndexed
                item(key = "artist_title_$index") { GlassSectionTitle(title) }
                if (title in songSections) {
                    val songs = items.filterIsInstance<SongItem>()
                    val shown = songs.take(5)
                    itemsIndexed(shown, key = { i, song -> "artist_${index}_${i}_${song.id}" }) { i, song ->
                        GlassItemRow(
                            item = song,
                            onClick = { actions.playSongs(songs, i) },
                            onLongClick = { actions.showSongMenu(song) },
                        )
                    }
                } else {
                    item(key = "artist_shelf_$index") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(items) { item ->
                                GlassItemCard(item = item, onClick = { actions.openItem(item) }, size = 148.dp)
                            }
                        }
                    }
                }
            }
        }
        BackButton(onBack)
    }
}

/**
 * The shared layout of every song collection: a header tinted by the artwork, a big elevated cover,
 * a bold title and a round play button, then the songs.
 */
@Composable
private fun CollectionPage(
    title: String,
    subtitle: String?,
    artwork: String?,
    songs: List<SongItem>,
    loading: Boolean,
    numbered: Boolean,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    icon: ImageVector? = null,
    showDownloadAll: Boolean = true,
    emptyText: String? = null,
    onArtistClick: (() -> Unit)? = null,
    onNearEnd: ((Int) -> Unit)? = null,
) {
    val actions = LocalGlassActions.current
    val tone by rememberArtworkColor(artwork)
    val downloadManager: SongDownloadManager = koinInject()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    if (onNearEnd != null) {
        val lastVisible by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
        LaunchedEffect(lastVisible) { onNearEnd(lastVisible) }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = contentPadding) {
            item(key = "header") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(tone.asBackgroundTone(), Color.Transparent)))
                        .statusBarsPadding()
                        .padding(top = 56.dp, start = 24.dp, end = 24.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (icon != null) {
                        CoverIcon(icon, RoundedCornerShape(32.dp))
                    } else {
                        GlassArtwork(artworkAt(artwork, 720), 240.dp, shape = RoundedCornerShape(28.dp), elevated = true)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        title,
                        style = glassDisplayStyle(),
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    subtitle?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (onArtistClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier
                                    .padding(top = 6.dp)
                                    .then(if (onArtistClick != null) Modifier.bouncyClick(onClick = onArtistClick) else Modifier),
                        )
                    }
                }
            }
            if (songs.isNotEmpty()) {
                item(key = "actions") {
                    ActionRow(
                        onPlay = { actions.playSongs(songs, 0) },
                        onShuffle = { actions.shuffleSongs(songs, title) },
                        onDownloadAll =
                            if (showDownloadAll) {
                                { scope.launch { downloadManager.downloadAll(songs) } }
                            } else {
                                null
                            },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
                songRows(songs, numbered, actions)
            } else if (loading) {
                item(key = "loading") { GlassLoading() }
            } else if (emptyText != null) {
                item(key = "empty") { GlassEmptyState(emptyText) }
            }
        }
        BackButton(onBack)
    }
}

private fun LazyListScope.songRows(
    songs: List<SongItem>,
    numbered: Boolean,
    actions: GlassActions,
) {
    itemsIndexed(songs, key = { index, song -> "song_${index}_${song.id}" }) { index, song ->
        GlassItemRow(
            item = song,
            onClick = { actions.playSongs(songs, index) },
            onLongClick = { actions.showSongMenu(song) },
            leading = if (numbered) (index + 1).toString() else null,
        )
    }
}

@Composable
private fun ActionRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    onDownloadAll: (() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        onDownloadAll?.let {
            RoundAction(MetrolistIcons.Filled.Download, stringResource(Res.string.action_download), it)
            Spacer(Modifier.width(8.dp))
        }
        RoundAction(MetrolistIcons.Rounded.Shuffle, stringResource(Res.string.shuffle), onShuffle)
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .size(64.dp)
                .bouncyClick(onClick = onPlay)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MetrolistIcons.Rounded.PlayArrow,
                contentDescription = stringResource(Res.string.play),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

@Composable
private fun RoundAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .bouncyClick(onClick = onClick)
            .glass(GlassLevel.L1, CircleShape, live = false),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CoverIcon(
    icon: ImageVector,
    shape: Shape,
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .size(240.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(primary, MaterialTheme.colorScheme.tertiary))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(96.dp))
    }
}

/** A floating L2 glass back button that stays put while the page scrolls under it. */
@Composable
private fun BackButton(onBack: () -> Unit) {
    Box(
        Modifier
            .statusBarsPadding()
            .padding(12.dp)
            .size(44.dp)
            .bouncyClick(onClick = onBack)
            .glass(GlassLevel.L2, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
    }
}
