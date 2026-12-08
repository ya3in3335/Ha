package com.jeeb.app.data.repository

import com.jeeb.app.data.sync.WorkspaceSyncManager
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthUidProvider @Inject constructor(sync: WorkspaceSyncManager) {
    val uid: Flow<String?> = sync.authUid
}
