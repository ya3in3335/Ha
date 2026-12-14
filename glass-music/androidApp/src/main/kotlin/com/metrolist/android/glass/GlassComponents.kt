package com.metrolist.android.glass

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.metrolist.android.ui.theme.extractThemeColor
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_download
import com.metrolist.shared.generated.resources.add_to_queue
import com.metrolist.shared.generated.resources.glass_like
import com.metrolist.shared.generated.resources.glass_unlike
import com.metrolist.shared.generated.resources.play_next
import com.metrolist.shared.generated.resources.remove_download
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.GlassLevel
import com.metrolist.shared.utils.artworkColors
import com.metrolist.shared.utils.sizedArtworkUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** What a tap or long press on any item does; provided once by [GlassApp]. */
@Immutable
class GlassActions(
    val playSongs: (songs: List<SongItem>, startIndex: Int) -> Unit,
    val shuffleSongs: (songs: List<SongItem>, title: String?) -> Unit,
    val openItem: (YTItem) -> Unit,
    val openArtist: (id: String) -> Unit,
    val search: (query: String) -> Unit,
    val showSongMenu: (SongItem) -> Unit,
)

val LocalGlassActions =
    staticCompositionLocalOf<GlassActions> { error("GlassActions are provided by GlassApp") }

/** Ids of songs stored for offline listening, so rows can mark them. */
val LocalGlassDownloadedIds = staticCompositionLocalOf<Set<String>> { emptySet() }

/** Ids of songs liked on this device ([GlassLikes]), so rows can mark them. */
val LocalGlassLikedIds = staticCompositionLocalOf<Set<String>> { emptySet() }

/** Id of the song now playing, so rows can highlight it. */
val LocalGlassCurrentSongId = staticCompositionLocalOf<String?> { null }

/** Large display type: tight tracking, heavy weight. */
@Composable
internal fun glassDisplayStyle() =
    MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black)

@Composable
internal fun glassHeadlineStyle() =
    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)

internal fun List<ArtistTiny>.names(): String = joinToString { it.name }

internal fun YTItem.subtitle(): String? =
    when (this) {
        is SongItem -> artists.names()
        is AlbumItem -> listOfNotNull(artists.names().ifBlank { null }, year).joinToString(" · ")
        is ArtistItem -> subscribers
        is PlaylistItem -> author
        else -> null
    }?.ifBlank { null }

/** A sharper copy of a thumbnail for large artwork; small thumbnails stay as they are. */
internal fun artworkAt(
    url: String?,
    px: Int,
): String? = url?.let { sizedArtworkUrl(it, px) }

/**
 * The dominant colour of an artwork, animated when it changes. The background of the player, the
 * detail headers and the app glow all follow it, so every song tints the whole interface.
 */
@Composable
fun rememberArtworkColor(
    url: String?,
    fallback: Color = MaterialTheme.colorScheme.primary,
): State<Color> {
    val loader: ImageLoader = koinInject()
    val context = LocalContext.current
    var extracted by remember(url) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        extracted =
            try {
                val request = ImageRequest.Builder(context).artworkColors(url).allowHardware(false).build()
                val result = loader.execute(request)
                if (result is SuccessResult) withContext(Dispatchers.Default) { result.image.toBitmap().extractThemeColor() } else null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
    }
    return animateColorAsState(extracted ?: fallback, tween(700), label = "artworkColor")
}

/** The artwork colour pushed down to a background tone that keeps white or black text readable. */
@Composable
internal fun Color.asBackgroundTone(): Color {
    val surface = MaterialTheme.colorScheme.surface
    return if (surface.luminance() < 0.5f) lerp(this, Color.Black, 0.55f) else lerp(this, Color.White, 0.7f)
}

/** Cards shrink slightly while pressed and spring back: the whole interface feels physical. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.bouncyClick(
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.55f, stiffness = 600f), label = "press")
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }.combinedClickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
}

/** L0: the opaque screen background, lit by a glow in the colour of what is playing. */
@Composable
fun GlassBackdrop(
    artwork: String?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val glow by rememberArtworkColor(artwork, scheme.primary)
    Box(modifier.fillMaxSize().background(scheme.surface)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = 0.38f), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = 1600f,
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(scheme.tertiary.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(2000f, 2600f),
                        radius = 1700f,
                    ),
                ),
        )
        if (artwork != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.18f,
                modifier = Modifier.fillMaxSize().blur(100.dp),
            )
        }
    }
}

@Composable
fun GlassArtwork(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(size / 7),
    elevated: Boolean = false,
) {
    Box(
        modifier
            .size(size)
            .then(if (elevated) Modifier.shadow(24.dp, shape, ambientColor = Color.Black, spotColor = Color.Black) else Modifier)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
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
        style = glassHeadlineStyle(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp),
    )
}

@Composable
fun GlassEmptyState(
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(72.dp).glass(GlassLevel.L1, CircleShape, live = false),
            contentAlignment = Alignment.Center,
        ) {
            Icon(MetrolistIcons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        action?.invoke()
    }
}

/** A filled pill used for primary actions ("Play") and selected chips. */
@Composable
fun GlassPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
        label = "pill",
    )
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .bouncyClick(onClick = onClick)
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            Icon(it, null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

/** One row of a list. Rows scroll, so they never blur live. */
@Composable
fun GlassItemRow(
    item: YTItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    leading: String? = null,
) {
    val isCurrent = item is SongItem && item.id == LocalGlassCurrentSongId.current
    val isDownloaded = item is SongItem && item.id in LocalGlassDownloadedIds.current
    val isLiked = item is SongItem && item.id in LocalGlassLikedIds.current
    val rowShape = RoundedCornerShape(18.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .bouncyClick(onLongClick = onLongClick, onClick = onClick)
                .clip(rowShape)
                .then(if (isCurrent) Modifier.glass(GlassLevel.L1, rowShape, live = false) else Modifier)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Text(
                leading,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(32.dp),
            )
            Spacer(Modifier.width(8.dp))
        } else {
            GlassArtwork(
                url = item.thumbnail,
                size = 54.dp,
                shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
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
        if (isLiked) {
            Icon(
                MetrolistIcons.Filled.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp).size(18.dp),
            )
        }
        if (isDownloaded) {
            Icon(
                MetrolistIcons.Filled.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp).size(18.dp),
            )
        }
        if (onLongClick != null) {
            Icon(
                MetrolistIcons.Rounded.MoreVert,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp).size(20.dp),
            )
        }
    }
}

/** A card in a horizontal shelf: big artwork, bold title. Artists are round. */
@Composable
fun GlassItemCard(
    item: YTItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    size: Dp = 164.dp,
) {
    val isArtist = item is ArtistItem
    Column(
        modifier = modifier.width(size).bouncyClick(onLongClick = onLongClick, onClick = onClick),
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        GlassArtwork(
            url = artworkAt(item.thumbnail, 360),
            size = size,
            shape = if (isArtist) CircleShape else RoundedCornerShape(22.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
        )
        item.subtitle()?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}

/** Compact tile of the home "jump back in" grid: artwork on the start edge, title beside it. */
@Composable
fun GlassShortcutTile(
    item: YTItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val isCurrent = item is SongItem && item.id == LocalGlassCurrentSongId.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .height(60.dp)
            .bouncyClick(onLongClick = onLongClick, onClick = onClick)
            .glass(GlassLevel.L1, shape, live = false),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassArtwork(item.thumbnail, 60.dp, shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
        Text(
            item.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

/** A wide hero card: the artwork fills it, tinted by its own colour, with a round play button. */
@Composable
fun GlassHeroCard(
    item: YTItem,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tone by rememberArtworkColor(item.thumbnail)
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(1.6f)
            .bouncyClick(onClick = onClick)
            .shadow(20.dp, shape)
            .clip(shape)
            .background(tone.asBackgroundTone()),
    ) {
        AsyncImage(
            model = artworkAt(item.thumbnail, 720),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.25f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.85f),
                    ),
                ),
        )
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.75f),
                )
                Text(
                    item.title,
                    style = glassHeadlineStyle(),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                item.subtitle()?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MetrolistIcons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(32.dp))
            }
        }
    }
}

/** Round avatar of the signed-in account, or a person icon. */
@Composable
fun GlassAvatar(
    url: String?,
    onClick: () -> Unit,
    size: Dp = 40.dp,
) {
    Box(
        Modifier
            .size(size)
            .bouncyClick(onClick = onClick)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNullOrBlank()) {
            Icon(MetrolistIcons.Filled.Person, null, tint = MaterialTheme.colorScheme.onPrimary)
        } else {
            AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Long-press actions for a song, on an L3 panel. A dialog has no backdrop of ours to sample, so it never blurs live. */
@Composable
fun GlassSongMenu(
    song: SongItem,
    isDownloaded: Boolean,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleDownload: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(GlassLevel.L3, live = false)
                .padding(vertical = 16.dp),
        ) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassArtwork(song.thumbnail, 64.dp, elevated = true)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artists.names(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            GlassMenuItem(
                if (isLiked) MetrolistIcons.Filled.Favorite else MetrolistIcons.Filled.FavoriteBorder,
                stringResource(if (isLiked) Res.string.glass_unlike else Res.string.glass_like),
            ) {
                onToggleLike()
                onDismiss()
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

@Composable
private fun GlassMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .bouncyClick(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun GlassLoading() {
    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
    }
}
