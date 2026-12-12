package com.jeeb.app.data.messaging

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A notification that arrives by push and from the in-app listener drops down only once. */
class PushDedupTest {
    @Test fun sameIdShownOnce() {
        val id = "n_${System.nanoTime()}"
        assertTrue(LocalNotifier.firstTime(id))
        assertFalse(LocalNotifier.firstTime(id))
        assertTrue(LocalNotifier.firstTime("$id-other"))
    }

    @Test fun forgetsOldIds() {
        val first = "old_${System.nanoTime()}"
        LocalNotifier.firstTime(first)
        repeat(250) { LocalNotifier.firstTime("fill_${System.nanoTime()}_$it") }
        assertTrue(LocalNotifier.firstTime(first))
    }
}
