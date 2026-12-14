package com.metrolist.android.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.android.viewmodels.SearchViewModel
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.glass_search_empty
import com.metrolist.shared.generated.resources.retry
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
    val state by viewModel.shared.uiState.collectAsStateWithLifecycle()
    val actions = LocalGlassActions.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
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
        val listPadding =
            PaddingValues(
                top = barHeight,
                bottom = contentPadding.calculateBottomPadding(),
            )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
            when {
                !state.isQuerySubmitted && state.query.isBlank() -> {
                    if (state.searchHistory.isEmpty()) {
                        item(key = "hint") { GlassEmptyState(stringResource(Res.string.glass_search_empty)) }
                    } else {
                        item(key = "history_title") { GlassSectionTitle(stringResource(Res.string.search_history)) }
                        items(state.searchHistory, key = { "history_$it" }) { query ->
                            GlassQueryRow(query, MetrolistIcons.Filled.History) { submit(query) }
                        }
                    }
                }

                !state.isQuerySubmitted -> {
                    val suggestions = state.searchSuggestions
                    items(suggestions?.queries.orEmpty(), key = { "suggestion_$it" }) { query ->
                        GlassQueryRow(query, MetrolistIcons.Filled.Search) { submit(query) }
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
                            action = { TextButton(onClick = { submit(state.query) }) { Text(stringResource(Res.string.retry)) } },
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
                        resultItems("summary_$index", summary.items, actions)
                    }
                }
            }
        }

        // The search field floats over the results as an L2 glass pill.
        Row(
            modifier =
                Modifier
                    .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .height(56.dp)
                    .glass(GlassLevel.L2, CircleShape)
                    .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MetrolistIcons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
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

private fun LazyListScope.resultItems(
    prefix: String,
    items: List<YTItem>,
    actions: GlassActions,
) {
    itemsIndexed(items, key = { index, item -> "${prefix}_${index}_${item.id}" }) { _, item ->
        GlassItemRow(
            item = item,
            onClick = {
                if (item is SongItem) actions.playSongs(listOf(item), 0) else actions.openItem(item)
            },
            onLongClick = (item as? SongItem)?.let { song -> { actions.showSongMenu(song) } },
        )
    }
}

@Composable
private fun GlassQueryRow(
    query: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(18.dp))
        Text(query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun GlassLoading() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}
