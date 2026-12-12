package com.jeeb.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {
    private val now = 1_800_000_000_000L
    private val cfg = Config(launchUsed = 12)

    @Test fun priceMatchesTheShopApp() {
        val shop = Shop("ws", "محل", "u")
        assertEquals(1900, Pricing.price(cfg, shop, Tier.TRADER, Period.YEAR, now))       // launch
        assertEquals(290, Pricing.price(cfg, shop, Tier.TRADER, Period.MONTH, now))
        assertEquals(2900, Pricing.price(cfg.copy(launchUsed = 100), shop, Tier.TRADER, Period.YEAR, now))
        assertEquals(1900, Pricing.price(cfg.copy(launchUsed = 100), shop.copy(launchLocked = true), Tier.TRADER, Period.YEAR, now))
        // 20% sale then 10% partner: 790 → 632 → 568.8 → 569
        val sale = cfg.copy(salePct = 20, saleUntil = now + DAY)
        assertEquals(569, Pricing.price(sale, shop.copy(partnerCode = "GROS16"), Tier.BUSINESS, Period.MONTH, now))
        assertEquals(790, Pricing.price(cfg.copy(salePct = 20, saleUntil = now - 1), shop, Tier.BUSINESS, Period.MONTH, now))
    }

    @Test fun grantExtendsSameTierAndAddsReferralBonusOnce() {
        val active = Shop("ws", "محل", "u", Tier.TRADER, now + 10 * DAY, paidOnce = true, launchLocked = true)
        val g = Grant.compute(active, Tier.TRADER, Period.MONTH, 290, cfg, now, referrerFound = true)
        assertEquals(now + 40 * DAY, g.until)
        assertFalse(g.launch)

        val newShop = Shop("ws", "محل", "u", Tier.TRADER, now + 5 * DAY, trial = true, referredBy = "K7Q2MX")
        val first = Grant.compute(newShop, Tier.TRADER, Period.YEAR, 1900, cfg, now, referrerFound = true)
        assertEquals(now + 5 * DAY + 395 * DAY, first.until)                                  // trial days kept + 365 + 30
        assertTrue(first.launch && first.firstPayment)

        val other = Grant.compute(newShop, Tier.BUSINESS, Period.MONTH, 790, cfg, now, referrerFound = false)
        assertEquals(now + 30 * DAY, other.until)
    }

    @Test fun referrerAndStatus() {
        val expired = Shop("r", "صديق", "u2", Tier.TRADER, now - DAY)
        assertEquals(Tier.TRADER to now + 30 * DAY, Grant.referrerUntil(expired, now))
        val biz = Shop("r", "صديق", "u2", Tier.BUSINESS, now + DAY)
        assertEquals(Tier.BUSINESS to now + 31 * DAY, Grant.referrerUntil(biz, now))
        assertEquals("مجاني", expired.status(now))
        assertEquals("أعمال · 🎁 هدية · مدى الحياة", Shop("g", "x", null, Tier.BUSINESS, LIFETIME, gift = true).status(now))
    }

    @Test fun ownerCheckAndPhone() {
        val hash = Owner.sha256("owner@example.com")
        assertTrue(Owner.allowed(" Owner@Example.com ", hash))
        assertFalse(Owner.allowed("intruder@example.com", hash))
        assertFalse(Owner.allowed(null, hash))
        assertEquals("213555123456", Owner.phone("0555 12 34 56"))
        assertEquals("213555123456", Owner.phone("+213 555 12 34 56"))
        assertEquals("", Owner.phone("12"))
    }
}
