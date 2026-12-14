package com.metrolist.android.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.android.viewmodels.HomeViewModel
import com.metrolist.android.viewmodels.SearchViewModel
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.glass_browse_all
import com.metrolist.shared.generated.resources.glass_search_empty
import com.metrolist.shared.generated.resources.retry
import com.metrolist.shared.generated.resources.search
import com.metrolist.shared.generated.resources.search_history
import com.metrolist.shared.generated.resources.search_no_results
import com.metrolist.shared.generated.resources.search_placeholder
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.GlassLevel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.absoluteValue

/**
 * @param externalQuery a query to run as soon as the screen opens, from an artist tap or a shared link.
 */
@Composable
fun GlassSearchScreen(
    contentPadding: PaddingValues,
    externalQuery: String?,
    onExternalQueryConsumed: () -> Unit,
) {
    val viewModel: SearchViewModel = koinViewModel()
    val homeViewModel: HomeViewModel = koinViewModel()
    val state by viewModel.shared.uiState.collectAsStateWithLifecycle()
    val homeState by homeViewModel.shared.uiState.collectAsStateWithLifecycle()
    val actions = LocalGlassActions.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(0.dp) }

    LaunchedEffect(Unit) { viewModel.shared.refreshSearchHistory() }
    LaunchedEffect(externalQuery) {
        if (externalQuery != null) {
            viewModel.shared.searchQuery(externalQuery)
            onExternalQueryConsumed()
        }
    }

    fun submit(query: String) {
        focusManager.clearFocus()
        viewModel.shared.searchQuery(query)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = barHeight, bottom = contentPadding.calculateBottomPadding()),
        ) {
            when {
                !state.isQuerySubmitted && state.query.isBlank() -> {
                    if (state.searchHistory.isNotEmpty()) {
                        item(key = "history") {
                            GlassSectionTitle(stringResource(Res.string.search_history))
                            FlowRow(
                                Modifier.padding(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.searchHistory.take(12).forEach { query ->
                                    GlassPill(query, selected = false, onClick = { submit(query) }, icon = MetrolistIcons.Filled.History)
                                }
                            }
                        }
                    }
                    val genres = homeState.moodsAndGenres
                    if (genres.isEmpty()) {
                        if (state.searchHistory.isEmpty()) {
                            item(key = "hint") { GlassEmptyState(stringResource(Res.string.glass_search_empty)) }
                        }
                    } else {
                        item(key = "browse") {
                            GlassSectionTitle(stringResource(Res.string.glass_browse_all))
                            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                genres.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { genre ->
                                            GenreTile(genre.name, Modifier.weight(1f)) { submit(genre.name) }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                !state.isQuerySubmitted -> {
                    val suggestions = state.searchSuggestions
                    items(suggestions?.queries.orEmpty(), key = { "suggestion_$it" }) { query ->
                        QueryRow(query, MetrolistIcons.Filled.Search) { submit(query) }
                    }
                    resultItems("suggested", suggestions?.recommendedItems.orEmpty(), actions)
                }

                state.isSearching -> {
                    item(key = "searching") { GlassLoading() }
                }

                state.searchFailed -> {
                    item(key = "failed") {
                        GlassEmptyState(
                            text = stringResource(Res.string.search_no_results),
                            action = { GlassPill(stringResource(Res.string.retry), selected = true, onClick = { submit(state.query) }) },
                        )
                    }
                }

                else -> {
                    val summaries = state.searchSummary?.summaries.orEmpty().filter { it.items.isNotEmpty() }
                    if (summaries.isEmpty()) {
                        item(key = "none") { GlassEmptyState(stringResource(Res.string.search_no_results)) }
                    }
                    summaries.forEachIndexed { index, summary ->
                        item(key = "summary_title_$index") { GlassSectionTitle(summary.title) }
                        if (summary.isTopResult) {
                            val top = summary.items.first()
                            item(key = "top_$index") {
                                GlassHeroCard(
                                    item = top,
                                    label = summary.title,
                                    onClick = { actions.openItem(top) },
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                            resultItems("summary_$index", summary.items.drop(1), actions)
                        } else {
                            resultItems("summary_$index", summary.items, actions)
                        }
                    }
                }
            }
        }

        // Title and field float over the results; the field is an L2 glass pill.
        Column(
            Modifier
                .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 8.dp),
        ) {
            Text(
                stringResource(Res.string.search),
                style = glassDisplayStyle(),
                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .glass(GlassLevel.L2, CircleShape)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MetrolistIcons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.query.isEmpty()) {
                        Text(
                            stringResource(Res.string.search_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = viewModel.shared::onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(state.query) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.shared.searchQuery("") }) {
                        Icon(MetrolistIcons.Filled.Clear, contentDescription = null)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.resultItems(
    prefix: String,
    items: List<YTItem>,
    actions: GlassActions,
) {
    itemsIndexed(items, key = { index, item -> "${prefix}_${index}_${item.id}" }) { _, item ->
        GlassItemRow(
            item = item,
            onClick = { if (item is SongItem) actions.playSongs(listOf(item), 0) else actions.openItem(item) },
            onLongClick = (item as? SongItem)?.let { song -> { actions.showSongMenu(song) } },
        )
    }
}

/** A colourful genre tile; its hue comes from the name, so each genre keeps its colour. */
@Composable
private fun GenreTile(
    name: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val hue = (name.hashCode().absoluteValue % 360).toFloat()
    val start = Color.hsv(hue, 0.7f, 0.75f)
    val end = Color.hsv((hue + 40f) % 360f, 0.8f, 0.5f)
    Box(
        modifier
            .height(96.dp)
            .bouncyClick(onClick = onClick)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(start, end)))
            .padding(14.dp),
    ) {
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QueryRow(
    query: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .bouncyClick(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(18.dp))
        Text(query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
