package com.metrolist.shared.ui.settings

import androidx.compose.runtime.Composable
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.glass_intensity
import com.metrolist.shared.generated.resources.glass_intensity_auto
import com.metrolist.shared.generated.resources.glass_intensity_description
import com.metrolist.shared.generated.resources.glass_intensity_full
import com.metrolist.shared.generated.resources.glass_intensity_light
import com.metrolist.shared.generated.resources.glass_intensity_off
import com.metrolist.shared.settings.GlassIntensity
import com.metrolist.shared.settings.Settings
import org.jetbrains.compose.resources.stringResource

/** "Glass intensity": overrides the glass tier the app picks automatically for this device. */
@Composable
internal fun SettingsGroupRegistryBuilder.glassIntensityChoice(settings: Settings) {
    val choices =
        listOf(
            SettingsChoice(GlassIntensity.AUTO.name, stringResource(Res.string.glass_intensity_auto)),
            SettingsChoice(GlassIntensity.FULL.name, stringResource(Res.string.glass_intensity_full)),
            SettingsChoice(GlassIntensity.LIGHT.name, stringResource(Res.string.glass_intensity_light)),
            SettingsChoice(GlassIntensity.OFF.name, stringResource(Res.string.glass_intensity_off)),
        )
    val selected = settings.glassIntensity.name
    choice(
        id = "glassIntensity",
        title = stringResource(Res.string.glass_intensity),
        description = stringResource(Res.string.glass_intensity_description),
        valueLabel = choices.firstOrNull { it.id == selected }?.label,
        choices = choices,
        selectedChoiceId = selected,
    ) { id ->
        GlassIntensity.entries.firstOrNull { it.name == id }?.let { settings.glassIntensity = it }
    }
}
