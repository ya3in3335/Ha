package com.metrolist.android.glass

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.glass_like
import com.metrolist.shared.generated.resources.glass_minimize_player
import com.metrolist.shared.generated.resources.glass_unlike
import com.metrolist.shared.generated.resources.lyrics
import com.metrolist.shared.generated.resources.lyrics_auto_scroll_btn
import com.metrolist.shared.generated.resources.lyrics_not_found
import com.metrolist.shared.generated.resources.lyrics_provided_by
import com.metrolist.shared.generated.resources.sleep_timer
import com.metrolist.shared.generated.resources.next
import com.metrolist.shared.generated.resources.now_playing
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.previous
import com.metrolist.shared.generated.resources.queue
import com.metrolist.shared.generated.resources.repeat
import com.metrolist.shared.generated.resources.shuffle
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.components.SleepTimerDialog
import com.metrolist.shared.ui.components.lyrics.LyricsView
import com.metrolist.shared.viewmodels.PlayerViewModel
import org.koin.compose.koinInject
import com.metrolist.shared.ui.glass.GlassLayer
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.glass.glassSource
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.GlassLevel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/** Playback controls keep their meaning in every language: previous is always on the left. */
@Composable
private fun NeverMirrored(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

/**
 * Swipe sideways to skip. The content follows the finger and springs back, or flies off and the
 * next song comes in. Always measured left-to-right, like the buttons.
 */
@Composable
private fun Modifier.swipeToSkip(
    connection: PlayerConnection,
    threshold: Float,
    offset: Animatable<Float, *>,
): Modifier {
    val scope = rememberCoroutineScope()
    return pointerInput(connection) {
        detectHorizontalDragGestures(
            onDragEnd = {
                val value = offset.value
                scope.launch {
                    when {
                        value < -threshold && connection.canSkipNext.value -> connection.skipToNext()
                        value > threshold && connection.canSkipPrevious.value -> connection.skipToPrevious()
                    }
                    offset.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 400f))
                }
            },
            onDragCancel = { scope.launch { offset.animateTo(0f) } },
        ) { change, amount ->
            change.consume()
            scope.launch { offset.snapTo(offset.value + amount) }
        }
    }
}

/** The mini player: a floating L2 capsule with a progress ring around play; swipe it to skip. */
@Composable
fun GlassMiniPlayer(
    connection: PlayerConnection,
    song: SongItem,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPlaying by connection.isPlaying.collectAsStateWithLifecycle()
    val progress by connection.progress.collectAsStateWithLifecycle()
    val tone by rememberArtworkColor(song.thumbnail)
    val offset = remember { Animatable(0f) }
    val density = LocalDensity.current
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .glass(GlassLevel.L2, shape)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(tone.copy(alpha = 0.35f), Color.Transparent)))
            .swipeToSkip(connection, with(density) { 72.dp.toPx() }, offset)
            .bouncyClick(onClick = onOpen),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = offset.value
                    alpha = 1f - (abs(offset.value) / 600f).coerceIn(0f, 0.6f)
                }.padding(start = 8.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassArtwork(song.thumbnail, 52.dp, shape = RoundedCornerShape(16.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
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
            Box(
                Modifier.size(48.dp).bouncyClick(onClick = connection::togglePlayPause),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    strokeWidth = 3.dp,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                )
                Icon(
                    if (isPlaying) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/**
 * The full player. It is its own glass stack: the whole screen glows in the artwork's colour and the
 * control panel refracts that glow. Swipe the cover to skip, drag down to close.
 */
@Composable
fun GlassFullPlayer(
    connection: PlayerConnection,
    onClose: () -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val song by connection.currentSong.collectAsStateWithLifecycle()
    val current = song ?: return
    val isPlaying by connection.isPlaying.collectAsStateWithLifecycle()
    val tone by rememberArtworkColor(current.thumbnail)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismiss = remember { Animatable(0f) }
    val swipe = remember { Animatable(0f) }
    var body by remember { mutableStateOf(PlayerBody.ARTWORK) }
    var showSleepTimer by remember { mutableStateOf(false) }
    val sleepTimer by connection.sleepTimerState.collectAsStateWithLifecycle()
    val artworkScale by animateFloatAsState(if (isPlaying) 1f else 0.86f, spring(dampingRatio = 0.6f, stiffness = 300f), label = "cover")
    val closeThreshold = with(density) { 160.dp.toPx() }

    GlassLayer {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dismiss.value.coerceAtLeast(0f) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (dismiss.value > closeThreshold) onClose() else dismiss.animateTo(0f, spring(dampingRatio = 0.8f))
                            }
                        },
                        onDragCancel = { scope.launch { dismiss.animateTo(0f) } },
                    ) { change, amount ->
                        change.consume()
                        scope.launch { dismiss.snapTo((dismiss.value + amount).coerceAtLeast(0f)) }
                    }
                },
        ) {
            // L0 of the player: the artwork colour, the blurred cover over it, all sampled by the glass.
            Box(
                Modifier
                    .fillMaxSize()
                    .glassSource()
                    .background(
                        Brush.verticalGradient(
                            listOf(tone.asBackgroundTone(), MaterialTheme.colorScheme.surface),
                        ),
                    ),
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    AsyncImage(
                        model = artworkAt(current.thumbnail, 360),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.45f,
                        modifier = Modifier.fillMaxSize().blur(90.dp),
                    )
                }
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassRoundButton(MetrolistIcons.Rounded.KeyboardArrowDown, stringResource(Res.string.glass_minimize_player), onClose)
                    Text(
                        stringResource(Res.string.now_playing).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    GlassRoundButton(
                        MetrolistIcons.Outlined.Bedtime,
                        stringResource(Res.string.sleep_timer),
                        onClick = { showSleepTimer = true },
                        active = sleepTimer.isActive,
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassRoundButton(
                        MetrolistIcons.Outlined.Lyrics,
                        stringResource(Res.string.lyrics),
                        onClick = { body = body.toggle(PlayerBody.LYRICS) },
                        active = body == PlayerBody.LYRICS,
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassRoundButton(
                        MetrolistIcons.AutoMirrored.Filled.QueueMusic,
                        stringResource(Res.string.queue),
                        onClick = { body = body.toggle(PlayerBody.QUEUE) },
                        active = body == PlayerBody.QUEUE,
                    )
                }

                AnimatedContent(
                    targetState = body,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "playerBody",
                ) { shown ->
                    if (shown == PlayerBody.QUEUE) {
                        GlassQueue(connection, Modifier.fillMaxSize().padding(vertical = 12.dp))
                    } else if (shown == PlayerBody.LYRICS) {
                        GlassLyrics(Modifier.fillMaxSize().padding(vertical = 12.dp))
                    } else {
                        NeverMirrored {
                            BoxWithConstraints(
                                Modifier
                                    .fillMaxSize()
                                    .swipeToSkip(connection, with(density) { 90.dp.toPx() }, swipe),
                                contentAlignment = Alignment.Center,
                            ) {
                                val side = minOf(maxWidth, maxHeight)
                                GlassArtwork(
                                    url = artworkAt(current.thumbnail, 1080),
                                    size = side,
                                    shape = RoundedCornerShape(32.dp),
                                    elevated = true,
                                    modifier =
                                        Modifier.bouncyClick(onClick = { body = PlayerBody.LYRICS }).graphicsLayer {
                                            translationX = swipe.value
                                            rotationZ = swipe.value / 60f
                                            scaleX = artworkScale
                                            scaleY = artworkScale
                                        },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            current.title,
                            style = glassHeadlineStyle().copy(fontSize = glassHeadlineStyle().fontSize * 1.15f),
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().basicMarquee(),
                        )
                        val artistId = current.artists.firstOrNull()?.id
                        Text(
                            current.artists.names(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (artistId != null) Modifier.bouncyClick(onClick = { onOpenArtist(artistId) }) else Modifier,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    LikeButton(current)
                }
                Spacer(Modifier.height(16.dp))
                GlassControls(connection, Modifier.padding(bottom = 12.dp))
            }
        }
    }

    if (showSleepTimer) {
        SleepTimerDialog(
            state = sleepTimer,
            onDismiss = { showSleepTimer = false },
            onStart = connection::startSleepTimer,
            onStopAfterCurrentSong = connection::stopAfterCurrentSong,
            onCancelTimer = connection::cancelSleepTimer,
        )
    }
}

private enum class PlayerBody {
    ARTWORK,
    LYRICS,
    QUEUE,
    ;

    /** Tapping the open panel's button again goes back to the cover. */
    fun toggle(target: PlayerBody) = if (this == target) ARTWORK else target
}

/**
 * Synced lyrics from the engine's own lyrics providers, drawn by its [LyricsView]. Tap a line to
 * jump there. Loaded only while this panel is open.
 */
@Composable
private fun GlassLyrics(modifier: Modifier = Modifier) {
    val viewModel = koinInject<PlayerViewModel>()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val song = state.currentSong
    LaunchedEffect(song?.id) {
        if (song != null) viewModel.loadLyrics(song)
    }
    val providedBy = state.lyricsProvider?.let { stringResource(Res.string.lyrics_provided_by, it) }
    LyricsView(
        noLyricsText = stringResource(Res.string.lyrics_not_found),
        autoScrollText = stringResource(Res.string.lyrics_auto_scroll_btn),
        lyricsProvidedBy = { name -> providedBy?.takeIf { name == state.lyricsProvider } ?: name },
        lyrics = state.lyrics,
        songwriters = state.lyricsSongwriters,
        agents = state.lyricsAgents,
        provider = state.lyricsProvider,
        lyricsMeta = state.lyricsMeta,
        translationProgress = state.lyricsTranslationProgress,
        currentPositionFlow = viewModel.currentPosition,
        positionReader = viewModel::currentPositionMs,
        playbackSpeed = viewModel.playbackSpeed.collectAsStateWithLifecycle().value,
        timingOffsetMs = state.lyricsOffsetMs,
        lyricsRetimed = state.mvLyricsRetimed,
        isPlaying = state.isPlaying,
        onSeek = viewModel::seekToPosition,
        isLoading = state.isLyricsLoading,
        textColor = MaterialTheme.colorScheme.onSurface,
        songId = song?.id,
        isLiquidBackground = false,
        modifier = modifier,
    )
}

/** Saves the song on this device only (see [GlassLikes]); the heart pops when it fills. */
@Composable
private fun LikeButton(song: SongItem) {
    val likedIds by GlassLikes.ids.collectAsStateWithLifecycle()
    val liked = song.id in likedIds
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .size(52.dp)
            .bouncyClick(onClick = {
                GlassLikes.toggle(song)
                if (!liked) {
                    scope.launch {
                        pop.snapTo(0.6f)
                        pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f))
                    }
                }
            }),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (liked) MetrolistIcons.Filled.Favorite else MetrolistIcons.Filled.FavoriteBorder,
            contentDescription = stringResource(if (liked) Res.string.glass_unlike else Res.string.glass_like),
            tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier.size(30.dp).graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                },
        )
    }
}

@Composable
private fun GlassRoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    active: Boolean = false,
) {
    Box(
        Modifier
            .size(44.dp)
            .bouncyClick(onClick = onClick)
            .then(
                if (active) {
                    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                } else {
                    Modifier.glass(GlassLevel.L2, CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun GlassControls(
    connection: PlayerConnection,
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

    NeverMirrored {
        Column(
            modifier
                .fillMaxWidth()
                .glass(GlassLevel.L3)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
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
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ControlIcon(
                    MetrolistIcons.Rounded.Shuffle,
                    stringResource(Res.string.shuffle),
                    connection::toggleShuffle,
                    tint = if (shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ControlIcon(
                    MetrolistIcons.Rounded.SkipPrevious,
                    stringResource(Res.string.previous),
                    connection::skipToPrevious,
                    size = 40,
                    enabled = canSkipPrevious,
                )
                Box(
                    Modifier
                        .size(76.dp)
                        .bouncyClick(onClick = connection::togglePlayPause)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "playPause",
                    ) { playing ->
                        Icon(
                            if (playing) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (playing) Res.string.pause else Res.string.play),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(42.dp),
                        )
                    }
                }
                ControlIcon(
                    MetrolistIcons.Rounded.SkipNext,
                    stringResource(Res.string.next),
                    connection::skipToNext,
                    size = 40,
                    enabled = canSkipNext,
                )
                ControlIcon(
                    if (repeatMode == Player.REPEAT_MODE_ONE) MetrolistIcons.Rounded.RepeatOne else MetrolistIcons.Rounded.Repeat,
                    stringResource(Res.string.repeat),
                    connection::cycleRepeatMode,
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

@Composable
private fun ControlIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    size: Int = 26,
    enabled: Boolean = true,
) {
    Box(
        Modifier
            .size((size + 20).dp)
            .then(if (enabled) Modifier.bouncyClick(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(size.dp))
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
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
