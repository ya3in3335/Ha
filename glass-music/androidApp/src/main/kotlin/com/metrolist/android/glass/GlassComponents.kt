package com.metrolist.android.glass

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_download
import com.metrolist.shared.generated.resources.add_to_queue
import com.metrolist.shared.generated.resources.play_next
import com.metrolist.shared.generated.resources.remove_download
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.GlassLevel
import org.jetbrains.compose.resources.stringResource

/** What a tap or long press on any item does; provided once by [GlassApp]. */
@Immutable
class GlassActions(
    val playSongs: (songs: List<SongItem>, startIndex: Int) -> Unit,
    val openItem: (YTItem) -> Unit,
    val showSongMenu: (SongItem) -> Unit,
)

val LocalGlassActions =
    staticCompositionLocalOf<GlassActions> { error("GlassActions are provided by GlassApp") }

/** Ids of songs stored for offline listening, so rows can mark them. */
val LocalGlassDownloadedIds = staticCompositionLocalOf<Set<String>> { emptySet() }

/** Id of the song now playing, so rows can highlight it. */
val LocalGlassCurrentSongId = staticCompositionLocalOf<String?> { null }

internal fun List<ArtistTiny>.names(): String = joinToString { it.name }

internal fun YTItem.subtitle(): String? =
    when (this) {
        is SongItem -> artists.names()
        is AlbumItem -> listOfNotNull(artists.names().ifBlank { null }, year).joinToString(" · ")
        is ArtistItem -> subscribers
        is PlaylistItem -> author
        is EpisodeItem -> null
        is PodcastItem -> null
        else -> null
    }?.ifBlank { null }

/** L0: the opaque screen background. Soft light from the theme colours, plus the blurred artwork when the device can blur it. */
@Composable
fun GlassBackdrop(
    artwork: String?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.fillMaxSize().background(scheme.surface)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.radialGradient(
                    listOf(scheme.primaryContainer.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(size.width * 0.15f, size.height * 0.1f),
                    radius = size.maxDimension * 0.6f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(scheme.tertiaryContainer.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(size.width * 0.9f, size.height * 0.75f),
                    radius = size.maxDimension * 0.55f,
                ),
            )
        }
        if (artwork != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.35f,
                modifier = Modifier.fillMaxSize().blur(80.dp),
            )
        }
    }
}

@Composable
fun GlassArtwork(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(size / 6),
) {
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url == null) {
            Icon(MetrolistIcons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun GlassSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun GlassEmptyState(
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        action?.invoke()
    }
}

/** One row of a list: songs, albums, artists or playlists. Rows scroll, so they never blur live. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassItemRow(
    item: YTItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val isCurrent = item is SongItem && item.id == LocalGlassCurrentSongId.current
    val isDownloaded = item is SongItem && item.id in LocalGlassDownloadedIds.current
    val rowShape = RoundedCornerShape(16.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .clip(rowShape)
                .then(if (isCurrent) Modifier.glass(GlassLevel.L1, rowShape, live = false) else Modifier)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassArtwork(
            url = item.thumbnail,
            size = 52.dp,
            shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(10.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.subtitle()?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isDownloaded) {
            Icon(
                MetrolistIcons.Filled.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp).size(18.dp),
            )
        }
    }
}

/** A square card in a horizontal shelf. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassItemCard(
    item: YTItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .width(148.dp)
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(6.dp),
    ) {
        GlassArtwork(
            url = item.thumbnail,
            size = 136.dp,
            shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(16.dp),
        )
        Spacer(Modifier.padding(top = 8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        item.subtitle()?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Long-press actions for a song, on an L3 panel. A dialog has no backdrop of ours to sample, so it never blurs live. */
@Composable
fun GlassSongMenu(
    song: SongItem,
    isDownloaded: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleDownload: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(GlassLevel.L3, live = false)
                .padding(vertical = 12.dp),
        ) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassArtwork(song.thumbnail, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.artists.names(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            GlassMenuItem(MetrolistIcons.AutoMirrored.Filled.PlaylistPlay, stringResource(Res.string.play_next)) {
                onPlayNext()
                onDismiss()
            }
            GlassMenuItem(MetrolistIcons.AutoMirrored.Filled.QueueMusic, stringResource(Res.string.add_to_queue)) {
                onAddToQueue()
                onDismiss()
            }
            GlassMenuItem(
                if (isDownloaded) MetrolistIcons.Filled.Delete else MetrolistIcons.Filled.Download,
                stringResource(if (isDownloaded) Res.string.remove_download else Res.string.action_download),
            ) {
                onToggleDownload()
                onDismiss()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
