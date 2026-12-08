package com.jeeb.app.ui.screens.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jeeb.app.R
import com.jeeb.app.ui.theme.JeebGreen
import kotlinx.coroutines.delay

@Composable
fun AppLogo(size: Int = 96) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size / 3.5).dp)).background(JeebGreen), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size((size * 1.35).dp))
    }
}

/** Shown while auth/profile state resolves (the system splash covers the very first frames). */
@Composable
fun SplashContent() {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(6000); slow = true }
    Column(
        Modifier.fillMaxSize().background(JeebGreen).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        AppLogo(112)
        Text(stringResource(R.string.app_name), color = Color.White, style = MaterialTheme.typography.headlineSmall)
        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
        if (slow) Text(stringResource(R.string.offline_first_launch), color = Color.White.copy(alpha = .85f), textAlign = TextAlign.Center)
    }
}

@Composable
fun FirebaseNotConfiguredScreen() {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        AppLogo()
        Text(stringResource(R.string.firebase_missing_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.firebase_missing_body), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
