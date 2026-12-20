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
import com.jeeb.app.ui.theme.JeebTheme
import com.jeeb.app.update.ForcedUpdateScreen
import com.jeeb.app.update.UpdateManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val appViewModel: AppViewModel by viewModels()
    @Inject lateinit var updates: UpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Without google-services.json the app runs in demo mode (local sample data, clearly labelled).
        splash.setKeepOnScreenCondition { appViewModel.gate.value == Gate.Loading }
        handleIntent(intent)
        setContent {
            val theme by appViewModel.theme.collectAsStateWithLifecycle()
            val update by updates.state.collectAsStateWithLifecycle()
            JeebTheme(theme) {
                Box(Modifier.fillMaxSize()) {
                    JeebRoot(appViewModel)
                    // Mandatory update card on top of everything whenever a newer version is published.
                    update.info?.let { info ->
                        ForcedUpdateScreen(info, update.phase, onUpdate = updates::startUpdate, onBrowser = updates::openInBrowser)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updates.check()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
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
        if (intent.getStringExtra(EXTRA_TYPE) == "support") appViewModel.onOpenSupport()
        else if (intent.getStringExtra(EXTRA_TYPE) == "workspaceInvite") appViewModel.onOpenInvites()
        else if (!ws.isNullOrBlank() && !list.isNullOrBlank()) appViewModel.onOpenList(ws, list)
    }

    companion object {
        const val EXTRA_WORKSPACE_ID = "workspaceId"
        const val EXTRA_LIST_ID = "listId"
        const val EXTRA_TYPE = "type"
    }
}
