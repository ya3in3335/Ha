package com.jeeb.admin.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.jeeb.admin.AdminRepo
import com.jeeb.admin.BuildConfig
import com.jeeb.admin.Owner
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private sealed interface Gate {
    data object Checking : Gate
    data object SignedOut : Gate
    data class Denied(val email: String, val notRegistered: Boolean) : Gate
    data object Ok : Gate
}

@Composable
fun AdminRoot(openChat: String? = null, onChatOpened: () -> Unit = {}) {
    if (!BuildConfig.FIREBASE_CONFIGURED) return Message(
        "التطبيق غير مُعدّ بعد",
        "هذه النسخة بُنيت بلا إعداد Firebase. شغّل في Cloud Shell:\nbash ~/Ha/scripts/cloudshell-admin.sh <بريدك>\nثم حمّل النسخة الجديدة من GitHub.",
    )
    val auth = remember { FirebaseAuth.getInstance() }
    val repo = remember { AdminRepo() }
    var user by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(Unit) {
        val l = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(l)
        onDispose { auth.removeAuthStateListener(l) }
    }
    var gate by remember { mutableStateOf<Gate>(Gate.Checking) }
    LaunchedEffect(user?.uid) {
        val u: FirebaseUser? = user
        gate = when {
            u == null -> Gate.SignedOut
            !Owner.allowed(u.email, BuildConfig.OWNER_EMAIL_SHA256) -> { auth.signOut(); Gate.Denied(u.email.orEmpty(), false) }
            !repo.isRegisteredOwner(u.email!!) -> Gate.Denied(u.email!!, true)
            else -> Gate.Ok
        }
    }
    when (val g = gate) {
        Gate.Checking -> Loading()
        Gate.SignedOut, is Gate.Denied -> LoginScreen(g as? Gate.Denied, onSignedOut = { auth.signOut() })
        Gate.Ok -> {
            // This phone gets a notification whenever a customer writes (needs the Jeeb server).
            LaunchedEffect(user?.uid) { runCatching { repo.registerDevice() } }
            MainScreen(repo, openChat, onChatOpened, onSignOut = { auth.signOut() })
        }
    }
}

@Composable
private fun Message(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(body, textAlign = TextAlign.Center)
    }
}

@Composable
private fun LoginScreen(denied: Gate.Denied?, onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Navy, Blue))), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("🔑", style = MaterialTheme.typography.displayMedium)
            Text("جيب — تطبيق المالك", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("الدخول مسموح لحساب المالك فقط", color = Color.White.copy(alpha = .8f))
            Button(
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        error = runCatching { signIn(context) }.exceptionOrNull()?.let { e ->
                            if (e is androidx.credentials.exceptions.GetCredentialCancellationException) null else "تعذّر الدخول: ${e.message?.take(120)}"
                        }
                        busy = false
                    }
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Blue),
            ) { Text("الدخول بحساب Google", fontWeight = FontWeight.Bold) }
            val msg = error ?: denied?.let {
                if (it.notRegistered) "${it.email} غير مسجّل كمالك في Firebase.\nشغّل: bash ~/Ha/scripts/cloudshell-admin.sh ${it.email}"
                else "الحساب ${it.email} غير مسموح له. ادخل بحساب المالك."
            }
            if (msg != null) Text(msg, color = Color(0xFFFFD7D7), textAlign = TextAlign.Center)
            if (denied?.notRegistered == true) TextButton(onSignedOut) { Text("تبديل الحساب", color = Color.White) }
        }
    }
}

private suspend fun signIn(context: Context) {
    val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    require(id != 0) { "default_web_client_id غير موجود (فعّل Google في Firebase Auth)" }
    val option = GetGoogleIdOption.Builder().setServerClientId(context.getString(id)).setFilterByAuthorizedAccounts(false).build()
    val result = CredentialManager.create(context).getCredential(context, GetCredentialRequest.Builder().addCredentialOption(option).build())
    val token = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
    FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
}

private enum class Tab(val label: String) { DASH("الرئيسية"), SUPPORT("الدعم"), SHOPS("المحلات"), OFFERS("العروض"), MORE("المزيد") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(repo: AdminRepo, openChat: String?, onChatOpened: () -> Unit, onSignOut: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ctx = remember { Ctx(repo, snackbar, scope) }
    var tab by rememberSaveable { mutableStateOf(Tab.DASH) }
    var chat by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(openChat) { if (openChat != null) { chat = openChat; onChatOpened() } }
    val threads by remember { repo.threads() }.collectAsState(initial = emptyList())
    val unread = threads.count { it.unread }
    BackHandler(chat != null || tab != Tab.DASH) { if (chat != null) chat = null else tab = Tab.DASH }
    CompositionLocalProvider(LocalCtx provides ctx) {
        val open = chat
        if (open != null) {
            ChatScreen(open, threads.firstOrNull { it.uid == open }?.username.orEmpty(), onBack = { chat = null })
            return@CompositionLocalProvider
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (tab == Tab.DASH) "جيب — لوحة المالك" else tab.label, fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy, titleContentColor = Color.White),
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t, onClick = { tab = t }, label = { Text(t.label) },
                            icon = {
                                val icon = when (t) {
                                    Tab.DASH -> Icons.Outlined.Dashboard; Tab.SUPPORT -> Icons.Outlined.Forum; Tab.SHOPS -> Icons.Outlined.Storefront
                                    Tab.OFFERS -> Icons.Outlined.LocalOffer; Tab.MORE -> Icons.Outlined.MoreHoriz
                                }
                                if (t == Tab.SUPPORT && unread > 0) BadgedBox(badge = { Badge { Text("$unread") } }) { Icon(icon, null) }
                                else Icon(icon, null, Modifier.size(24.dp))
                            },
                        )
                    }
                }
            },
        ) { p ->
            Box(Modifier.padding(p)) {
                when (tab) {
                    Tab.DASH -> DashboardScreen(onSupport = { tab = Tab.SUPPORT })
                    Tab.SUPPORT -> InboxScreen(threads, onOpen = { chat = it })
                    Tab.SHOPS -> ShopsScreen()
                    Tab.OFFERS -> OffersScreen()
                    Tab.MORE -> MoreScreen(onSignOut)
                }
            }
        }
    }
}

