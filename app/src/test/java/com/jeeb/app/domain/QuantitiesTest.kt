package com.jeeb.app.domain

import com.google.common.truth.Truth.assertThat
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.Quantities
import org.junit.Test

class QuantitiesTest {
    @Test fun `remaining is computed automatically - spec example 20 minus 12 is 8`() {
        assertThat(Quantities.remaining(20.0, 12.0)).isEqualTo(8.0)
    }

    @Test fun `remaining never goes negative`() {
        assertThat(Quantities.remaining(5.0, 9.0)).isEqualTo(0.0)
    }

    @Test fun `status follows received quantity`() {
        assertThat(Quantities.statusForReceived(20.0, 12.0, ItemStatus.ORDERED)).isEqualTo(ItemStatus.PARTIAL)
        assertThat(Quantities.statusForReceived(20.0, 20.0, ItemStatus.PARTIAL)).isEqualTo(ItemStatus.RECEIVED)
        assertThat(Quantities.statusForReceived(20.0, 0.0, ItemStatus.PARTIAL)).isEqualTo(ItemStatus.ORDERED)
        assertThat(Quantities.statusForReceived(20.0, 0.0, ItemStatus.PREPARING)).isEqualTo(ItemStatus.PREPARING)
    }

    @Test fun `formatting trims useless decimals`() {
        assertThat(Quantities.format(20.0)).isEqualTo("20")
        assertThat(Quantities.format(2.5)).isEqualTo("2.5")
        assertThat(Quantities.format(0.25)).isEqualTo("0.25")
    }
}
