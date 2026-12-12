package com.jeeb.app.domain.usecase

import com.jeeb.app.domain.model.LimitKind
import com.jeeb.app.domain.model.LimitReachedException
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.PlanNudges
import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.PlanUsage
import com.jeeb.app.domain.model.ShoppingList
import com.jeeb.app.domain.repository.BranchRepository
import com.jeeb.app.domain.repository.ListRepository
import com.jeeb.app.domain.repository.PlanRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

fun List<ShoppingList>.openCount(): Int = count { !it.archived && (it.status == ListStatus.OPEN || it.status == ListStatus.IN_PROGRESS) }

/**
 * Checks plan limits before creating members (invitations), branches and lists.
 * Enforced in the app (the free Spark backend has no server code to count documents).
 * When a limit is hit, [prompts] tells the root UI to show the upgrade dialog.
 */
@Singleton
class PlanGuard @Inject constructor(
    private val plans: PlanRepository,
    private val workspaces: WorkspaceRepository,
    private val branches: BranchRepository,
    private val lists: ListRepository,
) {
    private val _prompts = MutableSharedFlow<LimitReachedException>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val prompts: SharedFlow<LimitReachedException> = _prompts.asSharedFlow()

    fun usage(ws: String): Flow<PlanUsage> = combine(workspaces.members(ws), branches.branches(ws), lists.activeLists(ws)) { m, b, l ->
        PlanUsage(m.size, b.size, l.openCount())
    }

    /** Throws [LimitReachedException] (and raises the upgrade prompt) when one more [kind] is over the plan. */
    suspend fun check(ws: String, kind: LimitKind) {
        // Unknown plan (e.g. offline before the first sync) → don't block the shop.
        val tier = withTimeoutOrNull(3_000) { plans.plan(ws).first().effective() } ?: return
        if (tier == PlanTier.BUSINESS) return
        val usage = usage(ws).first()
        try {
            PlanNudges.check(tier, usage, kind)
        } catch (e: LimitReachedException) {
            _prompts.tryEmit(e)
            throw e
        }
    }
}
