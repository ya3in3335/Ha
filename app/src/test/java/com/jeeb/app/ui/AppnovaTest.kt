package com.jeeb.app.ui

import com.jeeb.app.domain.model.PlanTier
import com.jeeb.app.domain.model.Plans
import com.jeeb.app.domain.model.WorkspacePlan
import com.jeeb.app.domain.model.isPaidActive
import com.jeeb.app.ui.screens.appnova.AppnovaContent
import com.jeeb.app.ui.screens.appnova.orderText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppnovaTest {
    private val now = 1_800_000_000_000L
    private val day = Plans.DAY_MS

    @Test fun bannerShowsOnlyUntilTheAdminAcceptsTheWorkspaceAsPaid() {
        assertFalse(WorkspacePlan().isPaidActive(now)) // free
        assertFalse(WorkspacePlan(PlanTier.TRADER, now + 10 * day, trial = true).isPaidActive(now)) // trial
        assertFalse(WorkspacePlan(PlanTier.TRADER, now - day, paidOnce = true).isPaidActive(now)) // expired
        assertTrue(WorkspacePlan(PlanTier.TRADER, now + 300 * day, paidOnce = true).isPaidActive(now))
        assertTrue(WorkspacePlan(PlanTier.BUSINESS, now + 30 * day, gift = true).isPaidActive(now))
        assertTrue(WorkspacePlan(PlanTier.DELIVERY, now + 30 * day, paidOnce = true).isPaidActive(now))
    }

    @Test fun bundledSiteContentParses() {
        val c = AppnovaContent.parse(File("src/main/assets/appnova/content.json").readText(), File("src/main/assets/appnova/apps.json").readText())
        assertEquals("Appnova", c.name)
        assertEquals(6, c.services.size)
        assertTrue(c.services.all { it.title.isNotBlank() && it.desc.isNotBlank() })
        assertEquals(4, c.process.size)
        assertTrue(c.testimonials.isNotEmpty())
        assertTrue(c.apps.isNotEmpty() && c.apps.all { it.name.isNotBlank() })
        assertTrue(c.apps.mapNotNull { it.download }.all { it.startsWith("https://") })
        assertEquals("10%", c.partners!!.commission)
        assertEquals(AppnovaContent.DEFAULT_VIDEOS, c.videos)
        assertEquals("https://wa.me/appnovadz", c.contact.whatsappUrl())
        assertEquals("contact@appnovadz.com", c.contact.email)
    }

    @Test fun statsShowOnlyRealNumbers() {
        val old = """{"stats":[{"id":"s1","value":48,"suffix":"+","label":{"ar":"مشروع منجز"}},{"id":"s2","value":32,"suffix":"+","label":{"ar":"عميل سعيد"}},
            {"id":"s3","value":6,"label":{"ar":"سنوات خبرة"}},{"id":"s4","value":99,"suffix":"%","label":{"ar":"نسبة الالتزام"}}]}"""
        assertEquals(
            listOf(AppnovaContent.Stat("6", "مشاريع منجزة"), AppnovaContent.Stat("4", "عملاء"), AppnovaContent.Stat("99%", "نسبة الالتزام")),
            AppnovaContent.parse(old, null).stats,
        )
        val bundled = File("src/main/assets/appnova/content.json").readText()
        assertFalse(bundled.contains("خبرة") || bundled.contains("48") && bundled.contains("مشروعاً"))
    }

    @Test fun siteCanListItsOwnVideos() {
        val json = """{"brand":{"name":"Appnova"},"videos":[{"title":{"ar":"إعلان"},"url":"/assets/video/ad.mp4","poster":"assets/img/p.jpg","orientation":"landscape"}]}"""
        val v = AppnovaContent.parse(json, null).videos.single()
        assertEquals("https://appnovadz.com/assets/video/ad.mp4", v.url)
        assertEquals("https://appnovadz.com/assets/img/p.jpg", v.poster)
        assertFalse(v.vertical)
    }

    @Test fun whatsappRequestCarriesTheForm() {
        val t = orderText(" أحمد ", "0555 12 34 56", "موقع / متجر", "متجر للملابس")
        assertTrue(t.contains("الاسم: أحمد\n") && t.contains("الهاتف: 0555 12 34 56") && t.contains("نوع المشروع: موقع / متجر") && t.contains("من تطبيق جيب"))
        val url = AppnovaContent.Contact(whatsapp = "+213 555 12 34 56").whatsappUrl("hi there")!!
        assertEquals("https://wa.me/213555123456?text=hi%20there", url)
    }
}
