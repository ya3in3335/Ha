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

class PushTestDescribeTest {
    @Test fun readableResults() {
        assertTrue(PushClient.describe(200, """{"sent":1,"errors":[],"devices":1}""").startsWith("✔"))
        assertTrue(PushClient.describe(200, """{"sent":0,"devices":0,"errors":["x"]}""").contains("غير مسجّل"))
        assertTrue(PushClient.describe(200, """{"sent":0,"devices":2,"errors":["403 PERMISSION_DENIED denied"]}""").contains("403 PERMISSION_DENIED"))
        assertTrue(PushClient.describe(404, "{}").contains("cloudshell-server.sh"))
        assertTrue(PushClient.describe(500, "oops").contains("500"))
    }
}
