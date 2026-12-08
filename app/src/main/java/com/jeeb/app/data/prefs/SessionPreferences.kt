package com.jeeb.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "jeeb_session")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Singleton
class SessionPreferences @Inject constructor(@ApplicationContext private val context: Context) {
    private val activeWs = stringPreferencesKey("active_workspace")
    private val inviteToken = stringPreferencesKey("pending_invite_token")
    private val theme = stringPreferencesKey("theme_mode")
    private val profileUid = stringPreferencesKey("profile_uid")
    private val profileUsername = stringPreferencesKey("profile_username")
    private val profileName = stringPreferencesKey("profile_name")
    private val profilePhoto = stringPreferencesKey("profile_photo")
    private val profileEmail = stringPreferencesKey("profile_email")

    val activeWorkspaceId: Flow<String?> = context.dataStore.data.map { it[activeWs] }.distinctUntilChanged()
    val pendingInviteToken: Flow<String?> = context.dataStore.data.map { it[inviteToken] }.distinctUntilChanged()
    val themeMode: Flow<ThemeMode> = context.dataStore.data
        .map { p -> ThemeMode.entries.firstOrNull { it.name == p[theme] } ?: ThemeMode.SYSTEM }
        .distinctUntilChanged()

    suspend fun setActiveWorkspace(id: String?) = context.dataStore.edit {
        if (id == null) it.remove(activeWs) else it[activeWs] = id
    }

    suspend fun setPendingInviteToken(token: String?) = context.dataStore.edit {
        if (token == null) it.remove(inviteToken) else it[inviteToken] = token
    }

    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[theme] = mode.name }

    /** Last known profile — lets a returning user open the app offline. */
    data class CachedProfile(val uid: String, val username: String, val displayName: String?, val photoUrl: String?, val email: String?)

    suspend fun cachedProfile(uid: String): CachedProfile? {
        val p = context.dataStore.data.first()
        if (p[profileUid] != uid) return null
        val username = p[profileUsername] ?: return null
        return CachedProfile(uid, username, p[profileName], p[profilePhoto], p[profileEmail])
    }

    suspend fun cacheProfile(c: CachedProfile) = context.dataStore.edit {
        it[profileUid] = c.uid
        it[profileUsername] = c.username
        if (c.displayName != null) it[profileName] = c.displayName else it.remove(profileName)
        if (c.photoUrl != null) it[profilePhoto] = c.photoUrl else it.remove(profilePhoto)
        if (c.email != null) it[profileEmail] = c.email else it.remove(profileEmail)
    }

    suspend fun clearSession() = context.dataStore.edit {
        it.remove(activeWs); it.remove(inviteToken)
        it.remove(profileUid); it.remove(profileUsername); it.remove(profileName); it.remove(profilePhoto); it.remove(profileEmail)
    }
}
