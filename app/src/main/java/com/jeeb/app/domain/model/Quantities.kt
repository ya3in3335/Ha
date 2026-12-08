package com.jeeb.app.domain.model

import kotlin.math.max
import kotlin.math.roundToLong

object Quantities {
    /** remaining = quantity − received, never negative. Mirrors the Firestore rule. */
    fun remaining(quantity: Double, received: Double): Double = max(quantity - received, 0.0)

    /** Derives the status implied by a received quantity. */
    fun statusForReceived(quantity: Double, received: Double, current: ItemStatus): ItemStatus = when {
        received <= 0.0 -> if (current == ItemStatus.PARTIAL || current == ItemStatus.RECEIVED) ItemStatus.ORDERED else current
        received >= quantity -> ItemStatus.RECEIVED
        else -> ItemStatus.PARTIAL
    }

    /** "20", "2.5" — trims useless decimals. */
    fun format(value: Double): String =
        if (value == value.roundToLong().toDouble()) value.roundToLong().toString()
        else "%.2f".format(java.util.Locale.US, value).trimEnd('0').trimEnd('.')
}
