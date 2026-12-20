package com.jeeb.app.domain

import com.jeeb.app.domain.model.Customer
import com.jeeb.app.domain.model.CustomerDraft
import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.Plans
import com.jeeb.app.domain.model.WorkspaceKind
import com.jeeb.app.domain.model.WorkspacePlan
import com.jeeb.app.ui.screens.delivery.CustomersViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryTest {
    private val now = 1_800_000_000_000L
    private val ok = CustomerDraft("مطعم الياسمين", "0555 12 34 56", "باب الزوار", "", 36.72, 3.18)

    @Test fun `customer drafts follow the security rules`() {
        assertNull(CustomerDraft.problem(ok))
        assertNull(CustomerDraft.problem(ok.copy(phone = "", lat = null, lng = null)))
        assertNotNull(CustomerDraft.problem(ok.copy(name = "  ")))
        assertNotNull(CustomerDraft.problem(ok.copy(name = "x".repeat(81))))
        assertNotNull(CustomerDraft.problem(ok.copy(phone = "abc")))
        assertNotNull(CustomerDraft.problem(ok.copy(lng = null)))
        assertNotNull(CustomerDraft.problem(ok.copy(lat = 95.0)))
        assertNotNull(CustomerDraft.problem(ok.copy(notes = "n".repeat(501))))
    }

    @Test fun `delivery companies see their own plan only, and it opens customers while it runs`() {
        assertEquals(listOf(PlanTier.FREE, PlanTier.DELIVERY), Plans.tiersFor(WorkspaceKind.DELIVERY))
        assertFalse(PlanTier.DELIVERY in Plans.tiersFor(WorkspaceKind.SHOP))
        val running = WorkspacePlan(PlanTier.DELIVERY, now + Plans.DAY_MS, kind = WorkspaceKind.DELIVERY)
        assertTrue(running.deliveryActive(now))
        assertFalse(running.copy(until = now - 1).deliveryActive(now))
        assertFalse(running.copy(kind = WorkspaceKind.SHOP).deliveryActive(now))
        assertFalse(WorkspacePlan(kind = WorkspaceKind.DELIVERY).deliveryActive(now))
        assertEquals(WorkspaceKind.SHOP, WorkspaceKind.from(null))
        assertEquals(WorkspaceKind.DELIVERY, WorkspaceKind.from("delivery"))
    }

    @Test fun `search finds customers by name, address or phone digits`() {
        fun c(id: String, name: String, phone: String, address: String) =
            Customer(id, "ws", name, phone, address, "", null, null, "u", null, null, null)
        val list = listOf(c("1", "مطعم الياسمين", "0555 12 34 56", "باب الزوار"), c("2", "مخبزة الأمل", "0770-45-67-89", "بئر مراد رايس"))
        assertEquals(listOf("1"), CustomersViewModel.filter(list, "الياسمين").map { it.id })
        assertEquals(listOf("2"), CustomersViewModel.filter(list, "مراد").map { it.id })
        assertEquals(listOf("2"), CustomersViewModel.filter(list, "0770 45").map { it.id })
        assertEquals(2, CustomersViewModel.filter(list, " ").size)
    }
}
