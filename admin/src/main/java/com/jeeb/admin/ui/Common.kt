package com.jeeb.admin.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jeeb.admin.AdminRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val Blue = Color(0xFF1D3FBF)
val Navy = Color(0xFF0B1E5B)
val Green = Color(0xFF1E9E5A)
val Amber = Color(0xFFE59A10)
val Red = Color(0xFFD9343B)

@Composable
fun AdminTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) darkColorScheme(primary = Color(0xFF8FA6FF), secondary = Amber)
        else lightColorScheme(primary = Blue, secondary = Amber, background = Color(0xFFF4F6FB), surface = Color.White),
        content = content,
    )
}

/** Repository + snackbar shared by every screen. */
class Ctx(val repo: AdminRepo, val snackbar: SnackbarHostState, val scope: CoroutineScope) {
    /** Runs [block], shows its error in Arabic; [done] message on success. */
    fun run(done: String? = null, onFinally: () -> Unit = {}, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                if (done != null) snackbar.showSnackbar(done)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { snackbar.showSnackbar(errorText(e)) }
            finally { onFinally() }
        }
    }
}

val LocalCtx = compositionLocalOf<Ctx> { error("no ctx") }

fun errorText(e: Throwable): String {
    val m = e.message.orEmpty()
    return when {
        "PERMISSION_DENIED" in m -> "مرفوض من القواعد: هل بريدك مسجّل كمالك ونُشرت القواعد؟"
        m.any { it in '؀'..'ۿ' } -> m
        "UNAVAILABLE" in m || "network" in m.lowercase() -> "تحقق من الإنترنت"
        else -> "خطأ: ${m.take(120)}"
    }
}

@Composable
fun Section(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) =
    OutlinedTextField(value, { v -> onChange(v.filter { it.isDigit() }.take(7)) }, modifier, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))

@Composable
fun Pill(text: String, color: Color) {
    Text(text, Modifier.padding(0.dp), color = color, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
}
