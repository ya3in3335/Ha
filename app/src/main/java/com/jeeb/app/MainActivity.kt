package com.jeeb.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jeeb.app.data.repository.InvitationRepositoryImpl
import com.jeeb.app.ui.AppViewModel
import com.jeeb.app.ui.Gate
import com.jeeb.app.ui.JeebRoot
import com.jeeb.app.ui.screens.setup.FirebaseNotConfiguredScreen
import com.jeeb.app.ui.theme.JeebTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val firebaseReady by lazy { (application as JeebApplication).firebaseReady }
    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (!firebaseReady) {
            setContent { JeebTheme { FirebaseNotConfiguredScreen() } }
            return
        }
        splash.setKeepOnScreenCondition { appViewModel.gate.value == Gate.Loading }
        handleIntent(intent)
        setContent {
            val theme by appViewModel.theme.collectAsStateWithLifecycle()
            JeebTheme(theme) { JeebRoot(appViewModel) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (firebaseReady) handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        intent.data?.let { uri ->
            // https://<host>/invite/<token>  or  jeeb://invite/<token>
            val raw = if (uri.scheme == "jeeb") "/invite/" + uri.path.orEmpty().trimStart('/') else uri.toString()
            InvitationRepositoryImpl.extractToken(raw)?.let { appViewModel.onInviteToken(it) }
        }
        val ws = intent.getStringExtra(EXTRA_WORKSPACE_ID)
        val list = intent.getStringExtra(EXTRA_LIST_ID)
        if (!ws.isNullOrBlank() && !list.isNullOrBlank()) appViewModel.onOpenList(ws, list)
    }

    companion object {
        const val EXTRA_WORKSPACE_ID = "workspaceId"
        const val EXTRA_LIST_ID = "listId"
    }
}
