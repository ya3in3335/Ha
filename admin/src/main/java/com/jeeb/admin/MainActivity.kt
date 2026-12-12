package com.jeeb.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.jeeb.admin.ui.AdminRoot
import com.jeeb.admin.ui.AdminTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AdminTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { AdminRoot() }
            }
        }
    }
}
