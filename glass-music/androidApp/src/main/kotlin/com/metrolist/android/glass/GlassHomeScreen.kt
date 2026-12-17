package com.metrolist.android.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.android.viewmodels.HomeViewModel
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.glass_all
import com.metrolist.shared.generated.resources.glass_featured
import com.metrolist.shared.generated.resources.glass_greeting_afternoon
import com.metrolist.shared.generated.resources.glass_greeting_evening
import com.metrolist.shared.generated.resources.glass_greeting_morning
import com.metrolist.shared.generated.resources.glass_home_empty
import com.metrolist.shared.generated.resources.glass_jump_back_in
import com.metrolist.shared.generated.resources.glass_likes_section
import com.metrolist.shared.generated.resources.home_load_failed
import com.metrolist.shared.generated.resources.quick_picks
import com.metrolist.shared.generated.resources.retry
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import java.util.Calendar

private const val SHORTCUTS = 8
private const val QUICK_PICK_ROWS = 4
private const val LIKED_SHELF_SIZE = 12

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassHomeScreen(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
) {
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
    val shortcuts =
        state.speedDialItems
            .ifEmpty { state.keepListening }
            .ifEmpty { quickPicks.drop(1) }
            .take(SHORTCUTS)
    val sections = state.sections.filter { it.items.isNotEmpty() }
    val featured = quickPicks.firstOrNull() ?: sections.firstOrNull()?.items?.firstOrNull()
    val hasContent = quickPicks.isNotEmpty() || sections.isNotEmpty() || shortcuts.isNotEmpty()

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            viewModel.shared.refresh { refreshing = false }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        val liked by GlassLikes.songs.collectAsStateWithLifecycle()
        LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            item(key = "header") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(greeting(), style = glassDisplayStyle(), modifier = Modifier.weight(1f))
                    GlassAvatar(Settings.shared.accountThumbnail, onClick = onOpenSettings)
                }
            }

            if (state.chips.isNotEmpty()) {
                item(key = "chips") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            GlassPill(stringResource(Res.string.glass_all), state.selectedChip == null, { viewModel.shared.toggleChip(null) })
                        }
                        items(state.chips) { chip ->
                            GlassPill(chip.title, state.selectedChip == chip, { viewModel.shared.toggleChip(chip) })
                        }
                    }
                }
            }

            if (shortcuts.isNotEmpty()) {
                item(key = "shortcuts") {
                    GlassSectionTitle(stringResource(Res.string.glass_jump_back_in))
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shortcuts.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { item ->
                                    GlassShortcutTile(
                                        item = item,
                                        onClick = { actions.openItem(item) },
                                        onLongClick = (item as? SongItem)?.let { song -> { actions.showSongMenu(song) } },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (liked.isNotEmpty()) {
                item(key = "liked") {
                    GlassSectionTitle(stringResource(Res.string.glass_likes_section))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(liked.take(LIKED_SHELF_SIZE)) { index, song ->
                            GlassItemCard(
                                item = song,
                                onClick = { actions.playSongs(liked, index) },
                                onLongClick = { actions.showSongMenu(song) },
                                size = 140.dp,
                            )
                        }
                    }
                }
            }

            featured?.let { item ->
                item(key = "featured") {
                    Spacer(Modifier.height(20.dp))
                    GlassHeroCard(
                        item = item,
                        label = stringResource(Res.string.glass_featured),
                        onClick = {
                            if (item is SongItem && quickPicks.isNotEmpty()) actions.playSongs(quickPicks, 0) else actions.openItem(item)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            if (quickPicks.size > 1) {
                item(key = "quick") {
                    GlassSectionTitle(stringResource(Res.string.quick_picks))
                    val columns = quickPicks.chunked(QUICK_PICK_ROWS)
                    LazyRow(contentPadding = PaddingValues(horizontal = 4.dp)) {
                        itemsIndexed(columns) { columnIndex, column ->
                            Column(Modifier.width(320.dp)) {
                                column.forEachIndexed { rowIndex, song ->
                                    GlassItemRow(
                                        item = song,
                                        onClick = { actions.playSongs(quickPicks, columnIndex * QUICK_PICK_ROWS + rowIndex) },
                                        onLongClick = { actions.showSongMenu(song) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            sections.forEachIndexed { sectionIndex, section ->
                item(key = "section_$sectionIndex") {
                    GlassSectionTitle(section.title)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                    item(key = "loading") { GlassLoading() }
                }

                !hasContent -> {
                    item(key = "empty") {
                        GlassEmptyState(
                            text = stringResource(if (state.error != null) Res.string.home_load_failed else Res.string.glass_home_empty),
                            action = {
                                GlassPill(stringResource(Res.string.retry), selected = true, onClick = { viewModel.shared.refresh {} })
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun greeting(): String {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    return stringResource(
        when (hour) {
            in 5..11 -> Res.string.glass_greeting_morning
            in 12..17 -> Res.string.glass_greeting_afternoon
            else -> Res.string.glass_greeting_evening
        },
    )
}
