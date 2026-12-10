package com.jeeb.app.data

import com.google.firebase.Timestamp
import com.jeeb.app.data.remote.RemoteError
import com.jeeb.app.data.remote.ServerlessBackend
import com.jeeb.app.data.repository.InvitationRepositoryImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class ServerlessBackendTest {
    @Test fun tokensAreUrlSafeUniqueAndAcceptedByLinkParser() {
        val a = ServerlessBackend.newToken()
        val b = ServerlessBackend.newToken()
        assertNotEquals(a, b)
        assertEquals(32, a.length)
        assertEquals(a, InvitationRepositoryImpl.extractToken(ServerlessBackend.inviteLink(a)))
    }

    @Test fun inviteIdIsSha256HexMatchingTheRules() {
        val h = ServerlessBackend.sha256("abc")
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(h))
    }

    @Test fun inviteProblems() {
        val now = System.currentTimeMillis()
        assertNull(ServerlessBackend.inviteProblem("active", null, 2, 1, now))
        assertEquals("تم إلغاء هذه الدعوة", ServerlessBackend.inviteProblem("revoked", null, null, 0, now))
        assertEquals("انتهت صلاحية هذه الدعوة", ServerlessBackend.inviteProblem("active", Timestamp(Date(now - 1)), null, 0, now))
        assertEquals("تم استخدام هذه الدعوة بالحد الأقصى المسموح", ServerlessBackend.inviteProblem("active", null, 2, 2, now))
    }

    @Test fun workspaceNamesAreNormalisedAndBounded() {
        assertEquals("محل الحي", ServerlessBackend.workspaceName("  محل   الحي "))
        assertTrue(runCatching { ServerlessBackend.workspaceName("x") }.exceptionOrNull() is RemoteError)
    }
}
