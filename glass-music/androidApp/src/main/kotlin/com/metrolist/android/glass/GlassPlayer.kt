package com.metrolist.android.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.glass_minimize_player
import com.metrolist.shared.generated.resources.next
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.previous
import com.metrolist.shared.generated.resources.queue
import com.metrolist.shared.generated.resources.repeat
import com.metrolist.shared.generated.resources.shuffle
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.glass.GlassLayer
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.glass.glassSource
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.GlassLevel
import org.jetbrains.compose.resources.stringResource

/** Playback controls keep their meaning in every language: previous is always on the left. */
@Composable
private fun NeverMirrored(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

/** The mini player: an L2 glass bar above the navigation pill. */
@Composable
fun GlassMiniPlayer(
    connection: PlayerConnection,
    song: SongItem,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPlaying by connection.isPlaying.collectAsStateWithLifecycle()
    val progress by connection.progress.collectAsStateWithLifecycle()
    val canSkipNext by connection.canSkipNext.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .fillMaxWidth()
            .glass(GlassLevel.L2, shape)
            .clickable(onClick = onOpen),
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassArtwork(song.thumbnail, 44.dp, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artists.names(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            NeverMirrored {
                Row {
                    IconButton(onClick = connection::togglePlayPause) {
                        Icon(
                            if (isPlaying) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                        )
                    }
                    IconButton(onClick = connection::skipToNext, enabled = canSkipNext) {
                        Icon(MetrolistIcons.Rounded.SkipNext, contentDescription = stringResource(Res.string.next))
                    }
                }
            }
        }
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 6.dp).height(3.dp),
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
    }
}

/** The full player. It is its own glass stack, so its panels refract the artwork behind them. */
@Composable
fun GlassFullPlayer(
    connection: PlayerConnection,
    onClose: () -> Unit,
) {
    val song by connection.currentSong.collectAsStateWithLifecycle()
    val current = song ?: return
    GlassLayer {
        Box(Modifier.fillMaxSize()) {
            GlassBackdrop(current.thumbnail, Modifier.glassSource())
            var showQueue by remember { mutableStateOf(false) }
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.glass(GlassLevel.L2, CircleShape)) {
                        Icon(MetrolistIcons.Rounded.KeyboardArrowDown, contentDescription = stringResource(Res.string.glass_minimize_player))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { showQueue = !showQueue },
                        modifier = Modifier.glass(GlassLevel.L2, CircleShape),
                    ) {
                        Icon(MetrolistIcons.AutoMirrored.Filled.QueueMusic, contentDescription = stringResource(Res.string.queue))
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (showQueue) {
                        GlassQueue(connection, Modifier.fillMaxSize().padding(vertical = 12.dp))
                    } else {
                        BoxWithConstraints(contentAlignment = Alignment.Center) {
                            val side = minOf(maxWidth, maxHeight)
                            GlassArtwork(current.thumbnail, side, shape = RoundedCornerShape(28.dp))
                        }
                    }
                }

                GlassControls(connection, current, Modifier.padding(bottom = 12.dp))
            }
        }
    }
}

@Composable
private fun GlassControls(
    connection: PlayerConnection,
    song: SongItem,
    modifier: Modifier = Modifier,
) {
    val isPlaying by connection.isPlaying.collectAsStateWithLifecycle()
    val position by connection.currentPosition.collectAsStateWithLifecycle()
    val duration by connection.duration.collectAsStateWithLifecycle()
    val canSkipPrevious by connection.canSkipPrevious.collectAsStateWithLifecycle()
    val canSkipNext by connection.canSkipNext.collectAsStateWithLifecycle()
    val shuffle by connection.shuffleModeEnabled.collectAsStateWithLifecycle()
    val repeatMode by connection.repeatMode.collectAsStateWithLifecycle()
    var seeking by remember { mutableStateOf<Float?>(null) }

    Column(
        modifier
            .fillMaxWidth()
            .glass(GlassLevel.L3)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text(
            song.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            song.artists.names(),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        NeverMirrored {
            Column {
                val total = duration.coerceAtLeast(1L).toFloat()
                Slider(
                    value = seeking ?: (position / total).coerceIn(0f, 1f),
                    onValueChange = { seeking = it },
                    onValueChangeFinished = {
                        seeking?.let { connection.seekTo((it * total).toLong()) }
                        seeking = null
                    },
                    colors =
                        SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                )
                Row(Modifier.fillMaxWidth()) {
                    val shown = seeking?.let { (it * total).toLong() } ?: position
                    Text(formatTime(shown), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text(formatTime(duration), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = connection::toggleShuffle) {
                        Icon(
                            MetrolistIcons.Rounded.Shuffle,
                            contentDescription = stringResource(Res.string.shuffle),
                            tint = if (shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = connection::skipToPrevious, enabled = canSkipPrevious, modifier = Modifier.size(56.dp)) {
                        Icon(MetrolistIcons.Rounded.SkipPrevious, stringResource(Res.string.previous), Modifier.size(34.dp))
                    }
                    FilledIconButton(
                        onClick = connection::togglePlayPause,
                        modifier = Modifier.size(72.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(),
                    ) {
                        Icon(
                            if (isPlaying) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    IconButton(onClick = connection::skipToNext, enabled = canSkipNext, modifier = Modifier.size(56.dp)) {
                        Icon(MetrolistIcons.Rounded.SkipNext, stringResource(Res.string.next), Modifier.size(34.dp))
                    }
                    IconButton(onClick = connection::cycleRepeatMode) {
                        Icon(
                            if (repeatMode == Player.REPEAT_MODE_ONE) MetrolistIcons.Rounded.RepeatOne else MetrolistIcons.Rounded.Repeat,
                            contentDescription = stringResource(Res.string.repeat),
                            tint =
                                if (repeatMode == Player.REPEAT_MODE_OFF) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                        )
                    }
                }
            }
        }
    }
}

/** The queue inside the player. It scrolls, so it sits on a static L1 panel instead of live glass. */
@Composable
private fun GlassQueue(
    connection: PlayerConnection,
    modifier: Modifier = Modifier,
) {
    val queue by connection.queueSongs.collectAsStateWithLifecycle()
    val currentIndex by connection.currentMediaItemIndex.collectAsStateWithLifecycle()
    LazyColumn(modifier.glass(GlassLevel.L1, live = false), contentPadding = PaddingValues(vertical = 8.dp)) {
        itemsIndexed(queue, key = { index, song -> "queue_${index}_${song.id}" }) { index, song ->
            GlassItemRow(
                item = song,
                onClick = { if (index != currentIndex) connection.skipToQueueItem(index) },
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
