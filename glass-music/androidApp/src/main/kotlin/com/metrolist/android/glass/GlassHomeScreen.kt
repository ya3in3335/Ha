package com.metrolist.android.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.android.viewmodels.HomeViewModel
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.glass_home_empty
import com.metrolist.shared.generated.resources.glass_home_greeting
import com.metrolist.shared.generated.resources.home_load_failed
import com.metrolist.shared.generated.resources.quick_picks
import com.metrolist.shared.generated.resources.retry
import com.metrolist.shared.model.SongItem
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val QUICK_PICK_ROWS = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassHomeScreen(contentPadding: PaddingValues) {
    val viewModel: HomeViewModel = koinViewModel()
    val state by viewModel.shared.uiState.collectAsStateWithLifecycle()
    val actions = LocalGlassActions.current
    val listState = rememberLazyListState()
    var refreshing by remember { mutableStateOf(false) }

    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.continuation) {
        if (nearEnd && state.continuation != null && !state.isLoadingMore) viewModel.shared.loadMoreSections()
    }

    val quickPicks = state.quickPicks.ifEmpty { state.keepListening }
    val sections = state.sections.filter { it.items.isNotEmpty() }
    val hasContent = quickPicks.isNotEmpty() || sections.isNotEmpty()

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            viewModel.shared.refresh { refreshing = false }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
            item(key = "greeting") {
                Text(
                    text = stringResource(Res.string.glass_home_greeting),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                )
            }

            if (quickPicks.isNotEmpty()) {
                item(key = "quick_title") { GlassSectionTitle(stringResource(Res.string.quick_picks)) }
                val shown = quickPicks.take(QUICK_PICK_ROWS)
                itemsIndexed(shown, key = { index, song -> "quick_${index}_${song.id}" }) { index, song ->
                    GlassItemRow(
                        item = song,
                        onClick = { actions.playSongs(shown, index) },
                        onLongClick = { actions.showSongMenu(song) },
                    )
                }
            }

            sections.forEachIndexed { sectionIndex, section ->
                item(key = "section_$sectionIndex") {
                    GlassSectionTitle(section.title)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(section.items) { item ->
                            GlassItemCard(
                                item = item,
                                onClick = { actions.openItem(item) },
                                onLongClick = (item as? SongItem)?.let { song -> { actions.showSongMenu(song) } },
                            )
                        }
                    }
                }
            }

            when {
                state.isLoading && !hasContent || state.isLoadingMore -> {
                    item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }

                !hasContent -> {
                    item(key = "empty") {
                        GlassEmptyState(
                            text = stringResource(if (state.error != null) Res.string.home_load_failed else Res.string.glass_home_empty),
                            action = {
                                TextButton(onClick = { viewModel.shared.refresh {} }) { Text(stringResource(Res.string.retry)) }
                            },
                        )
                    }
                }
            }
        }
    }
}
