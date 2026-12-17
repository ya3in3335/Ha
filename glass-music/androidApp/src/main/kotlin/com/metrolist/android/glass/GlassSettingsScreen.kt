package com.metrolist.android.glass

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.metrolist.android.extensions.findActivity
import com.metrolist.android.locale.AppLocale
import com.metrolist.android.locale.rememberAppLanguageChoices
import com.metrolist.shared.auth.AuthManager
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.account
import com.metrolist.shared.generated.resources.action_login
import com.metrolist.shared.generated.resources.app_language
import com.metrolist.shared.generated.resources.audio_quality
import com.metrolist.shared.generated.resources.audio_quality_auto
import com.metrolist.shared.generated.resources.audio_quality_high
import com.metrolist.shared.generated.resources.audio_quality_low
import com.metrolist.shared.generated.resources.glass_appearance
import com.metrolist.shared.generated.resources.glass_intensity
import com.metrolist.shared.generated.resources.glass_intensity_auto
import com.metrolist.shared.generated.resources.glass_intensity_description
import com.metrolist.shared.generated.resources.glass_intensity_full
import com.metrolist.shared.generated.resources.glass_intensity_light
import com.metrolist.shared.generated.resources.glass_intensity_off
import com.metrolist.shared.generated.resources.glass_likes_backup
import com.metrolist.shared.generated.resources.glass_likes_backup_done
import com.metrolist.shared.generated.resources.glass_likes_backup_hint
import com.metrolist.shared.generated.resources.glass_likes_restore
import com.metrolist.shared.generated.resources.glass_likes_restore_failed
import com.metrolist.shared.generated.resources.glass_likes_restore_hint
import com.metrolist.shared.generated.resources.glass_likes_restored
import com.metrolist.shared.generated.resources.glass_likes_section
import com.metrolist.shared.generated.resources.glass_playback
import com.metrolist.shared.generated.resources.glass_sign_in_hint
import com.metrolist.shared.generated.resources.glass_signed_in_as
import com.metrolist.shared.generated.resources.glass_theme_system
import com.metrolist.shared.generated.resources.logout
import com.metrolist.shared.generated.resources.settings
import com.metrolist.shared.generated.resources.theme_mode
import com.metrolist.shared.generated.resources.theme_mode_dark
import com.metrolist.shared.generated.resources.theme_mode_light
import com.metrolist.shared.settings.GlassIntensity
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.settings.ThemeMode
import com.metrolist.shared.ui.glass.glass
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.settings.SettingsChoice
import com.metrolist.shared.ui.theme.GlassLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
fun GlassSettingsScreen(
    contentPadding: PaddingValues,
    onOpenLogin: () -> Unit,
) {
    val settings = Settings.shared
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var openChoice by remember { mutableStateOf<GlassChoiceSpec?>(null) }

    val themeChoices =
        listOf(
            SettingsChoice(ThemeMode.AUTO.name, stringResource(Res.string.glass_theme_system)),
            SettingsChoice(ThemeMode.LIGHT.name, stringResource(Res.string.theme_mode_light)),
            SettingsChoice(ThemeMode.DARK.name, stringResource(Res.string.theme_mode_dark)),
        )
    val glassChoices =
        listOf(
            SettingsChoice(GlassIntensity.AUTO.name, stringResource(Res.string.glass_intensity_auto)),
            SettingsChoice(GlassIntensity.FULL.name, stringResource(Res.string.glass_intensity_full)),
            SettingsChoice(GlassIntensity.LIGHT.name, stringResource(Res.string.glass_intensity_light)),
            SettingsChoice(GlassIntensity.OFF.name, stringResource(Res.string.glass_intensity_off)),
        )
    val qualityChoices =
        listOf(
            SettingsChoice("LOW", stringResource(Res.string.audio_quality_low)),
            SettingsChoice("AUTO", stringResource(Res.string.audio_quality_auto)),
            SettingsChoice("HIGH", stringResource(Res.string.audio_quality_high)),
        )
    val languageChoices = rememberAppLanguageChoices()

    // Likes live only on this device; a backup file lets them survive a reinstall or a new phone.
    var likesStatus by remember { mutableStateOf<LikesStatus?>(null) }
    val backupLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val saved =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(GlassLikes.export().toByteArray()) } != null
                        }.getOrDefault(false)
                    }
                likesStatus = if (saved) LikesStatus.Saved else LikesStatus.Failed
            }
        }
    val restoreLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val text =
                    withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
                    }
                likesStatus = text?.let(GlassLikes::import)?.let { LikesStatus.Restored(it) } ?: LikesStatus.Failed
            }
        }

    val themeTitle = stringResource(Res.string.theme_mode)
    val glassTitle = stringResource(Res.string.glass_intensity)
    val glassDescription = stringResource(Res.string.glass_intensity_description)
    val languageTitle = stringResource(Res.string.app_language)
    val qualityTitle = stringResource(Res.string.audio_quality)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(bottom = contentPadding.calculateBottomPadding()),
    ) {
        Text(
            text = stringResource(Res.string.settings),
            style = glassDisplayStyle(),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
        )

        GlassSectionTitle(stringResource(Res.string.account))
        GlassSettingsGroup {
            val accountName = settings.accountName
            if (accountName.isNotBlank()) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassAvatar(settings.accountThumbnail, onClick = {}, size = 56.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(Res.string.glass_signed_in_as, accountName),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        settings.accountEmail.ifBlank { null }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                GlassSettingRow(
                    icon = MetrolistIcons.AutoMirrored.Filled.Logout,
                    title = stringResource(Res.string.logout),
                    onClick = { scope.launch { AuthManager().clearAllCredentials() } },
                )
            } else {
                GlassSettingRow(
                    icon = MetrolistIcons.AutoMirrored.Filled.Login,
                    title = stringResource(Res.string.action_login),
                    value = stringResource(Res.string.glass_sign_in_hint),
                    onClick = onOpenLogin,
                )
            }
        }

        GlassSectionTitle(stringResource(Res.string.glass_appearance))
        GlassSettingsGroup {
            GlassSettingRow(
                icon = MetrolistIcons.Outlined.DarkMode,
                title = themeTitle,
                value = themeChoices.labelOf(settings.themeMode.name),
                onClick = {
                    openChoice =
                        GlassChoiceSpec(themeTitle, themeChoices, settings.themeMode.name) { id ->
                            ThemeMode.entries.firstOrNull { it.name == id }?.let { settings.themeMode = it }
                        }
                },
            )
            GlassSettingRow(
                icon = MetrolistIcons.Outlined.AutoAwesome,
                title = glassTitle,
                value = glassChoices.labelOf(settings.glassIntensity.name),
                onClick = {
                    openChoice =
                        GlassChoiceSpec(glassTitle, glassChoices, settings.glassIntensity.name, glassDescription) { id ->
                            GlassIntensity.entries.firstOrNull { it.name == id }?.let { settings.glassIntensity = it }
                        }
                },
            )
            GlassSettingRow(
                icon = MetrolistIcons.Outlined.Language,
                title = languageTitle,
                value = languageChoices.labelOf(settings.appLanguage),
                onClick = {
                    openChoice =
                        GlassChoiceSpec(languageTitle, languageChoices, settings.appLanguage) { id ->
                            settings.appLanguage = id
                            AppLocale.applySelection(context, id)
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                context.findActivity()?.recreate()
                            }
                        }
                },
            )
        }

        GlassSectionTitle(stringResource(Res.string.glass_playback))
        GlassSettingsGroup {
            GlassSettingRow(
                icon = MetrolistIcons.Filled.Headphones,
                title = qualityTitle,
                value = qualityChoices.labelOf(settings.audioQuality),
                onClick = {
                    openChoice =
                        GlassChoiceSpec(qualityTitle, qualityChoices, settings.audioQuality) { id -> settings.audioQuality = id }
                },
            )
        }

        GlassSectionTitle(stringResource(Res.string.glass_likes_section))
        GlassSettingsGroup {
            val backupFileName = stringResource(Res.string.glass_likes_section)
            GlassSettingRow(
                icon = MetrolistIcons.Outlined.Backup,
                title = stringResource(Res.string.glass_likes_backup),
                value =
                    if (likesStatus == LikesStatus.Saved) {
                        stringResource(Res.string.glass_likes_backup_done)
                    } else {
                        stringResource(Res.string.glass_likes_backup_hint)
                    },
                onClick = { backupLauncher.launch("$backupFileName.json") },
            )
            GlassSettingRow(
                icon = MetrolistIcons.Outlined.SettingsBackupRestore,
                title = stringResource(Res.string.glass_likes_restore),
                value =
                    when (val status = likesStatus) {
                        is LikesStatus.Restored -> stringResource(Res.string.glass_likes_restored, status.added)
                        LikesStatus.Failed -> stringResource(Res.string.glass_likes_restore_failed)
                        else -> stringResource(Res.string.glass_likes_restore_hint)
                    },
                onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            )
        }
    }

    openChoice?.let { spec ->
        GlassChoiceDialog(spec, onDismiss = { openChoice = null })
    }
}

private sealed interface LikesStatus {
    data object Saved : LikesStatus

    data object Failed : LikesStatus

    data class Restored(
        val added: Int,
    ) : LikesStatus
}

private fun List<SettingsChoice>.labelOf(id: String): String? = firstOrNull { it.id == id }?.label

private class GlassChoiceSpec(
    val title: String,
    val choices: List<SettingsChoice>,
    val selected: String,
    val description: String? = null,
    val onSelect: (String) -> Unit,
)

/** Settings groups scroll with the page, so they are static L1 glass, never live blur. */
@Composable
private fun GlassSettingsGroup(content: @Composable () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .glass(GlassLevel.L1, RoundedCornerShape(24.dp), live = false)
            .padding(vertical = 6.dp),
    ) {
        content()
    }
}

@Composable
private fun GlassSettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.bouncyClick(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            value?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GlassChoiceDialog(
    spec: GlassChoiceSpec,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(GlassLevel.L3, live = false)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            Text(
                spec.title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            spec.description?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
                )
            }
            spec.choices.forEach { choice ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            spec.onSelect(choice.id)
                            onDismiss()
                        }.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = choice.id == spec.selected, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
