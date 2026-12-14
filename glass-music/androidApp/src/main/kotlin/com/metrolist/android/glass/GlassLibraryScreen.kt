package com.metrolist.android.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.android.viewmodels.LibraryViewModel
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.downloads
import com.metrolist.shared.generated.resources.glass_downloads_empty
import com.metrolist.shared.generated.resources.glass_library_empty
import com.metrolist.shared.generated.resources.glass_liked_empty
import com.metrolist.shared.generated.resources.liked_songs
import com.metrolist.shared.generated.resources.playlists
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.theme.GlassLevel
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

enum class GlassLibraryTab(
    val label: StringResource,
) {
    COLLECTION(Res.string.playlists),
    LIKED(Res.string.liked_songs),
    DOWNLOADS(Res.string.downloads),
}

@Composable
fun GlassLibraryScreen(
    contentPadding: PaddingValues,
    initialTab: GlassLibraryTab,
) {
    val libraryViewModel: LibraryViewModel = koinViewModel()
    val database: MusicDatabase = koinInject()
    val actions = LocalGlassActions.current
    val density = LocalDensity.current
    var tab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    var barHeight by remember { mutableStateOf(0.dp) }

    DisposableEffect(libraryViewModel) {
        libraryViewModel.shared.setActive(true)
        onDispose { libraryViewModel.shared.setActive(false) }
    }

    val libraryState by libraryViewModel.shared.uiState.collectAsStateWithLifecycle()
    val liked by remember(database) {
        database.dao().likedSongsByCreateDateAsc().map { songs -> songs.map { it.toSongItem() }.asReversed() }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val downloaded by remember(database) {
        database.dao().downloadedSongsByCreateDateAsc().map { songs -> songs.map { it.toSongItem() }.asReversed() }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = barHeight, bottom = contentPadding.calculateBottomPadding()),
        ) {
            when (tab) {
                GlassLibraryTab.COLLECTION -> {
                    collectionItems(libraryState.items, libraryState.isLoading, actions)
                }

                GlassLibraryTab.LIKED -> {
                    songItems(liked, Res.string.glass_liked_empty, actions)
                }

                GlassLibraryTab.DOWNLOADS -> {
                    songItems(downloaded, Res.string.glass_downloads_empty, actions)
                }
            }
        }

        // Tabs float over the list as one L2 glass pill.
        Row(
            modifier =
                Modifier
                    .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .glass(GlassLevel.L2, CircleShape)
                    .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GlassLibraryTab.entries.forEach { entry ->
                val selected = entry == tab
                Box(
                    Modifier
                        .weight(1f)
                        .background(
                            if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            CircleShape,
                        ).clickable { tab = entry }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(entry.label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color =
                            if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.collectionItems(
    items: List<YTItem>,
    loading: Boolean,
    actions: GlassActions,
) {
    if (items.isEmpty()) {
        item(key = "collection_empty") {
            if (loading) GlassLoading() else GlassEmptyState(stringResource(Res.string.glass_library_empty))
        }
        return
    }
    itemsIndexed(items, key = { index, item -> "collection_${index}_${item.id}" }) { _, item ->
        GlassItemRow(
            item = item,
            onClick = { actions.openItem(item) },
            onLongClick = (item as? SongItem)?.let { song -> { actions.showSongMenu(song) } },
        )
    }
}

private fun LazyListScope.songItems(
    songs: List<SongItem>,
    empty: StringResource,
    actions: GlassActions,
) {
    if (songs.isEmpty()) {
        item(key = "songs_empty") { GlassEmptyState(stringResource(empty)) }
        return
    }
    itemsIndexed(songs, key = { index, song -> "song_${index}_${song.id}" }) { index, song ->
        GlassItemRow(
            item = song,
            onClick = { actions.playSongs(songs, index) },
            onLongClick = { actions.showSongMenu(song) },
        )
    }
}
