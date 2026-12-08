package com.jeeb.app.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.jeeb.app.domain.model.Activity
import com.jeeb.app.domain.model.DashboardStats
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Membership
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.domain.repository.ActivityRepository
import com.jeeb.app.domain.repository.ItemRepository
import com.jeeb.app.domain.repository.ListRepository
import com.jeeb.app.domain.repository.NotificationRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.ui.components.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ListSummary(val list: ShoppingList, val total: Int, val done: Int)

data class HomeUi(
    val loading: Boolean = true,
    val workspaceId: String = "",
    val workspaceName: String = "",
    val memberships: List<Membership> = emptyList(),
    val me: Member? = null,
    val stats: DashboardStats = DashboardStats(0, 0, 0, 0),
    val recentLists: List<ListSummary> = emptyList(),
    val activity: List<Activity> = emptyList(),
    val members: List<Member> = emptyList(),
    val unread: Int = 0,
)

fun summarize(lists: List<ShoppingList>, items: List<Item>): List<ListSummary> {
    val byList = items.groupBy { it.listId }
    return lists.map { l -> byList[l.id].orEmpty().let { ListSummary(l, it.size, it.count { i -> i.status.isClosed }) } }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val workspaces: WorkspaceRepository,
    lists: ListRepository,
    items: ItemRepository,
    activity: ActivityRepository,
    notifications: NotificationRepository,
) : BaseViewModel() {

    val ui: StateFlow<HomeUi> = workspaces.activeWorkspaceId.filterNotNull().flatMapLatest { ws ->
        val core = combine(lists.activeLists(ws), items.activeItems(ws), workspaces.members(ws), workspaces.me(ws)) { l, i, m, me ->
            Quad(l, i, m, me)
        }
        combine(core, activity.recent(ws, 6), workspaces.memberships, notifications.unreadCount()) { c, act, memberships, unread ->
            val (l, i, m, me) = c
            val canSeeActivity = me?.has(Permission.VIEW_ACTIVITY) == true
            val openLists = l.filter { it.status != ListStatus.COMPLETED && it.status != ListStatus.CANCELLED }
            val countable = i.filter { it.status != com.jeeb.app.domain.model.ItemStatus.CANCELLED }
            HomeUi(
                loading = false,
                workspaceId = ws,
                workspaceName = memberships.firstOrNull { it.workspaceId == ws }?.workspaceName.orEmpty(),
                memberships = memberships,
                me = me,
                stats = DashboardStats(
                    activeLists = openLists.size,
                    totalItems = countable.size,
                    receivedItems = countable.count { it.status == com.jeeb.app.domain.model.ItemStatus.RECEIVED },
                    pendingItems = countable.count { !it.status.isClosed },
                ),
                recentLists = summarize(l.sortedByDescending { it.updatedAt }.take(5), i),
                activity = if (canSeeActivity) act else emptyList(),
                members = m,
                unread = unread,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUi())

    fun switchWorkspace(id: String) = launchSafely { workspaces.setActiveWorkspace(id) }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
