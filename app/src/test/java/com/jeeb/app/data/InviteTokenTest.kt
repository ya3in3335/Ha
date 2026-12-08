package com.jeeb.app.data

import com.google.common.truth.Truth.assertThat
import com.jeeb.app.data.repository.InvitationRepositoryImpl.Companion.extractToken
import org.junit.Test

class InviteTokenTest {
    private val token = "AbCdEf0123456789_-xyzABCDEFGHIJK"

    @Test fun `extracts token from https link, custom scheme and raw input`() {
        assertThat(extractToken("https://jeeb-app.web.app/invite/$token")).isEqualTo(token)
        assertThat(extractToken("https://jeeb-app.web.app/invite/$token?utm=x")).isEqualTo(token)
        assertThat(extractToken("/invite/$token")).isEqualTo(token)
        assertThat(extractToken("  $token  ")).isEqualTo(token)
    }

    @Test fun `rejects garbage`() {
        assertThat(extractToken("hello")).isNull()
        assertThat(extractToken("https://x/invite/../../etc")).isNull()
        assertThat(extractToken("")).isNull()
    }
}
