package com.jeeb.app.domain

import com.google.common.truth.Truth.assertThat
import com.jeeb.app.domain.model.Member
import com.jeeb.app.domain.model.Permission
import com.jeeb.app.domain.model.Role
import org.junit.Test

class PermissionTest {
    private fun member(role: Role, perms: Set<Permission>) = Member("u", "user", null, null, role, perms, null)

    @Test fun `admins implicitly hold every permission`() {
        val admin = member(Role.ADMIN, emptySet())
        Permission.entries.forEach { assertThat(admin.has(it)).isTrue() }
    }

    @Test fun `members never get admin rights automatically`() {
        val m = member(Role.MEMBER, Permission.memberDefaults)
        assertThat(m.has(Permission.MANAGE_BRANCHES)).isFalse()
        assertThat(m.has(Permission.DELETE_ITEMS)).isFalse()
        assertThat(m.has(Permission.VIEW_ACTIVITY)).isFalse()
        assertThat(m.has(Permission.ADD_ITEMS)).isTrue()
    }

    @Test fun `permission map round trip`() {
        val set = setOf(Permission.ADD_ITEMS, Permission.VIEW_ACTIVITY)
        val map = Permission.toMap(set)
        assertThat(map).hasSize(Permission.entries.size)
        assertThat(Permission.fromMap(map)).isEqualTo(set)
    }
}
