package com.jeeb.app.domain

import com.jeeb.app.domain.model.BillingConfig
import com.jeeb.app.domain.model.BillingPeriod
import com.jeeb.app.domain.model.LimitKind
import com.jeeb.app.domain.model.LimitReachedException
import com.jeeb.app.domain.model.PlanNudges
import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.PlanUsage
import com.jeeb.app.domain.model.Plans
import com.jeeb.app.domain.model.ReferralCodes
import com.jeeb.app.domain.model.WorkspacePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlansTest {
    private val day = Plans.DAY_MS
    private val now = 1_800_000_000_000L
    private val cfg = BillingConfig()

    @Test fun expiredPlanFallsBackToFree() {
        assertEquals(PlanTier.TRADER, WorkspacePlan(PlanTier.TRADER, now + day).effective(now))
        assertEquals(PlanTier.FREE, WorkspacePlan(PlanTier.TRADER, now - 1).effective(now))
        assertEquals(PlanTier.FREE, WorkspacePlan(PlanTier.BUSINESS, null).effective(now))
        assertEquals(2, WorkspacePlan(PlanTier.TRADER, now + day + 1).daysLeft(now))
        assertEquals(0, WorkspacePlan(PlanTier.TRADER, now - day).daysLeft(now))
    }

    @Test fun pricesMatchTheServer() {
        assertEquals(290, Plans.price(cfg, PlanTier.TRADER, BillingPeriod.MONTH, null))
        assertEquals(1900, Plans.price(cfg, PlanTier.TRADER, BillingPeriod.YEAR, null)) // launch places left
        assertEquals(7900, Plans.price(cfg, PlanTier.BUSINESS, BillingPeriod.YEAR, null))
        val soldOut = cfg.copy(launchUsed = 100)
        assertEquals(2900, Plans.price(soldOut, PlanTier.TRADER, BillingPeriod.YEAR, null))
        // A shop that locked the launch price keeps it after places run out.
        assertEquals(1900, Plans.price(soldOut, PlanTier.TRADER, BillingPeriod.YEAR, WorkspacePlan(launchLocked = true)))
        // Partner (wholesaler) code: 10% off, rounded up.
        assertEquals(261, Plans.price(cfg, PlanTier.TRADER, BillingPeriod.MONTH, WorkspacePlan(partnerCode = "GROS1")))
        assertEquals(0, Plans.price(cfg, PlanTier.FREE, BillingPeriod.YEAR, null))
        assertEquals(2, Plans.yearlySavingMonths(cfg, PlanTier.TRADER))
        // Owner's sale (same numbers as billing/test): 30 % until tomorrow, then gone.
        val sale = cfg.copy(salePctRaw = 30, saleUntil = now + day)
        assertEquals(203, Plans.price(sale, PlanTier.TRADER, BillingPeriod.MONTH, null, now))
        assertEquals(183, Plans.price(sale, PlanTier.TRADER, BillingPeriod.MONTH, WorkspacePlan(partnerCode = "G"), now))
        assertEquals(290, Plans.price(sale, PlanTier.TRADER, BillingPeriod.MONTH, null, now + 2 * day))
        // Dollars: cents, no DZD launch price; same numbers as billing/test.
        assertEquals(3900, Plans.price(cfg, PlanTier.TRADER, BillingPeriod.YEAR, null, now, com.jeeb.app.domain.model.Currency.USD))
        assertEquals("$39", com.jeeb.app.domain.model.Currency.USD.format(3900))
        assertEquals("$3.25", com.jeeb.app.domain.model.Currency.USD.format(325))
        assertTrue(WorkspacePlan(PlanTier.BUSINESS, java.time.Instant.parse("2100-01-01T00:00:00Z").toEpochMilli(), gift = true).isLifetime)
    }

    @Test fun limitsBlockOnlyAtTheLimit() {
        val usage = PlanUsage(members = 3, branches = 1, openLists = 5)
        PlanNudges.check(PlanTier.FREE, usage, LimitKind.BRANCHES)
        val e = runCatching { PlanNudges.check(PlanTier.FREE, usage, LimitKind.MEMBERS) }.exceptionOrNull()
        assertTrue(e is LimitReachedException && e.max == 3)
        PlanNudges.check(PlanTier.TRADER, usage, LimitKind.OPEN_LISTS)
        assertTrue(runCatching { PlanNudges.check(PlanTier.TRADER, usage.copy(members = 10), LimitKind.MEMBERS) }.isFailure)
        PlanNudges.check(PlanTier.BUSINESS, PlanUsage(999, 999, 999), LimitKind.MEMBERS)
    }

    @Test fun nudgePicksTheTightestLimit() {
        assertNull(PlanNudges.pick(PlanTier.FREE, PlanUsage(1, 0, 2)))
        val n = PlanNudges.pick(PlanTier.FREE, PlanUsage(2, 2, 4))!!
        assertEquals(LimitKind.BRANCHES, n.kind)
        assertTrue(n.atLimit)
        assertNull(PlanNudges.pick(PlanTier.TRADER, PlanUsage(5, 50, 50)))
    }

    @Test fun codesAreNormalised() {
        assertEquals("K7Q2MX", ReferralCodes.normalize(" k7q-2mx "))
        assertEquals("AB12", ReferralCodes.normalize("ab١٢"))
        val c = ReferralCodes.generate()
        assertTrue(ReferralCodes.PATTERN.matches(c))
        assertFalse(c.contains('O') || c.contains('0') || c.contains('I') || c.contains('1'))
    }

    @Test fun codeOnlyBeforeFirstPayment() {
        assertTrue(WorkspacePlan().canEnterCode)
        assertFalse(WorkspacePlan(paidOnce = true).canEnterCode)
        assertFalse(WorkspacePlan(referredBy = "AAAAAA").canEnterCode)
    }

    @Test fun offersDisappearOnceAPlanIsActivated() {
        val sale = cfg.copy(salePctRaw = 20, promo = "عرض")
        fun ui(p: WorkspacePlan) = com.jeeb.app.ui.screens.plans.PlansUi(loading = false, plan = p, config = sale, now = now)
        val free = ui(WorkspacePlan())
        assertTrue(free.showOffer); assertTrue(free.showLaunch)
        val trial = ui(WorkspacePlan(PlanTier.TRADER, now + 10 * day, trial = true))
        assertTrue(trial.showOffer); assertTrue(trial.showLaunch)
        // activated from the admin app: trader, business, gift or a delivery company — no more offers
        listOf(
            WorkspacePlan(PlanTier.TRADER, now + 365 * day, paidOnce = true),
            WorkspacePlan(PlanTier.BUSINESS, now + 30 * day, paidOnce = true),
            WorkspacePlan(PlanTier.TRADER, now + 30 * day, gift = true),
            WorkspacePlan(PlanTier.DELIVERY, now + 30 * day, paidOnce = true, kind = com.jeeb.app.domain.model.WorkspaceKind.DELIVERY),
        ).forEach { p -> val u = ui(p); assertFalse(u.showOffer); assertFalse(u.showLaunch) }
        // expired: back to free, the offers come back
        val expired = ui(WorkspacePlan(PlanTier.TRADER, now - day, paidOnce = true))
        assertTrue(expired.showOffer); assertTrue(expired.showLaunch)
    }
}
