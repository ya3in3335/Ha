package com.jeeb.app.ui.screens.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.R
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.ui.components.EmptyState
import com.jeeb.app.ui.components.ErrorText
import com.jeeb.app.ui.components.JeebTopBar
import com.jeeb.app.ui.components.ListCard
import com.jeeb.app.ui.components.LoadingBox

@Composable
fun ListsScreen(
    onOpenList: (String, String) -> Unit,
    onCreateList: (String) -> Unit,
    onSearch: () -> Unit,
    vm: ListsViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val archive by vm.archive.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(tab) { if (tab == 1 && archive.items.isEmpty()) vm.loadArchive(reset = true) }

    Scaffold(
        topBar = {
            JeebTopBar(stringResource(R.string.lists_title), actions = {
                IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
            })
        },
        floatingActionButton = {
            if (ui.canCreate && tab == 0) ExtendedFloatingActionButton(
                onClick = { onCreateList(ui.workspaceId) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(stringResource(R.string.list_new)) },
            )
        },
    ) { p ->
        Column(Modifier.padding(p)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.lists_active)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.lists_archived)) })
            }
            if (tab == 0) {
                if (!ui.loaded) { LoadingBox(); return@Column }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListFilter.entries.forEach { f ->
                        FilterChip(
                            selected = ui.filter == f, onClick = { vm.setFilter(f) },
                            label = {
                                Text(when (f) {
                                    ListFilter.ALL -> stringResource(R.string.all)
                                    ListFilter.OPEN -> ListStatus.OPEN.labelAr
                                    ListFilter.IN_PROGRESS -> ListStatus.IN_PROGRESS.labelAr
                                    ListFilter.COMPLETED -> ListStatus.COMPLETED.labelAr
                                })
                            },
                        )
                    }
                }
                if (ui.active.isEmpty()) EmptyState(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.lists_empty))
                LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(ui.active, key = { it.list.id }) { s ->
                        ListCard(s.list, s.total, s.done, ui.members[s.list.createdBy]?.username, onClick = { onOpenList(ui.workspaceId, s.list.id) })
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (archive.items.isEmpty() && !archive.loading && archive.error == null) {
                        item { EmptyState(Icons.Outlined.Archive, stringResource(R.string.lists_archive_empty)) }
                    }
                    items(archive.items, key = { it.id }) { l ->
                        ListCard(l, null, null, ui.members[l.createdBy]?.username, onClick = { onOpenList(ui.workspaceId, l.id) })
                    }
                    item {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            ErrorText(archive.error)
                            when {
                                archive.loading -> CircularProgressIndicator()
                                archive.error != null -> OutlinedButton(onClick = { vm.loadArchive() }) { Text(stringResource(R.string.retry)) }
                                !archive.endReached && archive.items.isNotEmpty() -> OutlinedButton(onClick = { vm.loadArchive() }) { Text(stringResource(R.string.load_more)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
