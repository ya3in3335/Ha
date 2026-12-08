package com.jeeb.app.domain

import com.google.common.truth.Truth.assertThat
import com.jeeb.app.domain.usecase.UsernameValidator
import com.jeeb.app.domain.usecase.UsernameValidator.Error
import org.junit.Test

class UsernameValidatorTest {
    @Test fun `accepts valid usernames from the spec`() {
        listOf("ahmed_store", "user2026", "manager_01", "Ahmed_Store").forEach {
            assertThat(UsernameValidator.validate(it)).isNull()
        }
    }

    @Test fun `rejects empty and blank`() {
        assertThat(UsernameValidator.validate("")).isEqualTo(Error.EMPTY)
        assertThat(UsernameValidator.validate("   ")).isEqualTo(Error.EMPTY)
    }

    @Test fun `enforces length`() {
        assertThat(UsernameValidator.validate("ab")).isEqualTo(Error.TOO_SHORT)
        assertThat(UsernameValidator.validate("a".repeat(21))).isEqualTo(Error.TOO_LONG)
    }

    @Test fun `rejects non latin characters and spaces`() {
        assertThat(UsernameValidator.validate("أحمد")).isEqualTo(Error.INVALID_CHARS)
        assertThat(UsernameValidator.validate("ahmed-store")).isEqualTo(Error.INVALID_CHARS)
        assertThat(UsernameValidator.validate("ahmed store")).isEqualTo(Error.INVALID_CHARS)
    }

    @Test fun `must start with a letter and use underscores sensibly`() {
        assertThat(UsernameValidator.validate("1ahmed")).isEqualTo(Error.MUST_START_WITH_LETTER)
        assertThat(UsernameValidator.validate("_ahmed")).isEqualTo(Error.MUST_START_WITH_LETTER)
        assertThat(UsernameValidator.validate("ahmed_")).isEqualTo(Error.INVALID_UNDERSCORE)
        assertThat(UsernameValidator.validate("ah__med")).isEqualTo(Error.INVALID_UNDERSCORE)
    }

    @Test fun `reserved names are blocked case-insensitively`() {
        listOf("admin", "ADMIN", "Support", "system", "admin_01").forEach {
            assertThat(UsernameValidator.validate(it)).isEqualTo(Error.RESERVED)
        }
    }

    @Test fun `normalization lowercases and trims`() {
        assertThat(UsernameValidator.normalize("  Ahmed_Store ")).isEqualTo("ahmed_store")
    }
}
