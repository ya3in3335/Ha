package com.metrolist.android.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.android.viewmodels.LibraryViewModel
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.albums
import com.metrolist.shared.generated.resources.artists
import com.metrolist.shared.generated.resources.downloads
import com.metrolist.shared.generated.resources.glass_all
import com.metrolist.shared.generated.resources.glass_library_empty
import com.metrolist.shared.generated.resources.glass_your_library
import com.metrolist.shared.generated.resources.liked_songs
import com.metrolist.shared.generated.resources.playlists
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private enum class LibraryFilter(
    val label: StringResource,
    val accepts: (YTItem) -> Boolean,
) {
    ALL(Res.string.glass_all, { true }),
    PLAYLISTS(Res.string.playlists, { it is PlaylistItem }),
    ALBUMS(Res.string.albums, { it is AlbumItem }),
    ARTISTS(Res.string.artists, { it is ArtistItem }),
}

@Composable
fun GlassLibraryScreen(
    contentPadding: PaddingValues,
    onOpenLiked: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val libraryViewModel: LibraryViewModel = koinViewModel()
    val actions = LocalGlassActions.current
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }

    DisposableEffect(libraryViewModel) {
        libraryViewModel.shared.setActive(true)
        onDispose { libraryViewModel.shared.setActive(false) }
    }
    val libraryState by libraryViewModel.shared.uiState.collectAsStateWithLifecycle()
    val items = libraryState.items.filter(filter.accepts)

    LazyColumn(Modifier.statusBarsPadding(), contentPadding = contentPadding) {
        item(key = "header") {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.glass_your_library), style = glassDisplayStyle(), modifier = Modifier.weight(1f))
                GlassAvatar(Settings.shared.accountThumbnail, onClick = onOpenSettings)
            }
        }

        item(key = "pinned") {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PinnedTile(
                    title = stringResource(Res.string.liked_songs),
                    icon = MetrolistIcons.Filled.Favorite,
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onOpenLiked,
                    modifier = Modifier.weight(1f),
                )
                PinnedTile(
                    title = stringResource(Res.string.downloads),
                    icon = MetrolistIcons.Filled.Download,
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = onOpenDownloads,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(LibraryFilter.entries) { entry ->
                    GlassPill(stringResource(entry.label), entry == filter, { filter = entry })
                }
            }
        }

        if (items.isEmpty()) {
            item(key = "empty") {
                if (libraryState.isLoading) GlassLoading() else GlassEmptyState(stringResource(Res.string.glass_library_empty))
            }
        } else {
            itemsIndexed(items, key = { index, item -> "library_${index}_${item.id}" }) { _, item ->
                GlassItemRow(
                    item = item,
                    onClick = { actions.openItem(item) },
                    onLongClick = (item as? SongItem)?.let { song -> { actions.showSongMenu(song) } },
                )
            }
        }
    }
}

/** A big gradient tile for the collections every library has. */
@Composable
private fun PinnedTile(
    title: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .height(120.dp)
            .bouncyClick(onClick = onClick)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(tint, lerp(tint, Color.Black, 0.55f))))
            .padding(16.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(30.dp).align(Alignment.TopStart))
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
    }
}
