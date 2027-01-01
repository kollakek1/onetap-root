package com.onetap.root.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.components.OneTapIcons
import com.onetap.root.ui.components.SectionHeader
import com.onetap.root.ui.components.SettingDivider
import com.onetap.root.ui.components.SettingRow
import com.onetap.root.ui.components.SettingsGroupCard
import com.onetap.root.ui.components.WarningCard
import com.onetap.root.ui.components.WarningTone
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.AppPreferences
import com.onetap.root.ui.model.ThemeMode
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapSpacing
import com.onetap.root.ui.theme.isDynamicColorAvailable

/**
 * Settings: appearance (theme mode + Material You dynamic color), language (applied immediately),
 * automation (auto root after reboot + soft reboot after root, both opt-in / off by default) and
 * security notes. Stateless — the host persists preferences and feeds them back.
 */
@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onAutoRootOnBootChange: (Boolean) -> Unit = {},
    onSoftRebootAfterRootChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val dynamicAvailable = isDynamicColorAvailable
    val dynamicEnabled = dynamicAvailable && preferences.dynamicColor

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = OneTapSpacing.maxContentWidth)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OneTapSpacing.screenHorizontal)
                .padding(top = OneTapSpacing.tiny, bottom = OneTapSpacing.xxLarge),
            verticalArrangement = Arrangement.spacedBy(OneTapSpacing.small),
        ) {
            // ---- Appearance ----
            SectionHeader(
                title = strings.settingsAppearance,
                icon = OneTapIcons.Palette,
                modifier = Modifier.padding(top = OneTapSpacing.tiny),
            )

            SettingsGroupCard {
                ThemeOptionRow(
                    title = strings.settingsThemeSystem,
                    subtitle = strings.settingsThemeSystemDesc,
                    icon = OneTapIcons.BrightnessAuto,
                    selected = preferences.themeMode == ThemeMode.SYSTEM,
                    onClick = { onThemeModeChange(ThemeMode.SYSTEM) },
                )
                SettingDivider()
                ThemeOptionRow(
                    title = strings.settingsThemeLight,
                    subtitle = strings.settingsThemeLightDesc,
                    icon = OneTapIcons.LightMode,
                    selected = preferences.themeMode == ThemeMode.LIGHT,
                    onClick = { onThemeModeChange(ThemeMode.LIGHT) },
                )
                SettingDivider()
                ThemeOptionRow(
                    title = strings.settingsThemeDark,
                    subtitle = strings.settingsThemeDarkDesc,
                    icon = OneTapIcons.DarkMode,
                    selected = preferences.themeMode == ThemeMode.DARK,
                    onClick = { onThemeModeChange(ThemeMode.DARK) },
                )
                SettingDivider()
                SettingRow(
                    title = strings.settingsDynamicColor,
                    subtitle = when {
                        !dynamicAvailable -> strings.settingsDynamicUnavailableDesc
                        dynamicEnabled -> strings.settingsDynamicOnDesc
                        else -> strings.settingsDynamicOffDesc
                    },
                    icon = OneTapIcons.AutoAwesome,
                    enabled = dynamicAvailable,
                    modifier = Modifier.toggleable(
                        value = dynamicEnabled,
                        enabled = dynamicAvailable,
                        role = Role.Switch,
                        onValueChange = onDynamicColorChange,
                    ),
                    trailing = {
                        Switch(
                            checked = dynamicEnabled,
                            onCheckedChange = null,
                            enabled = dynamicAvailable,
                        )
                    },
                )
                SettingDivider()
                PaletteSwatches()
            }

            // ---- Language ----
            Spacer(Modifier.size(OneTapSpacing.micro))
            SectionHeader(
                title = strings.settingsLanguage,
                icon = OneTapIcons.Translate,
                supportingText = strings.settingsLanguageDesc,
            )

            SettingsGroupCard {
                LanguageOptionRow(
                    title = strings.languageRussian,
                    selected = preferences.language == AppLanguage.RU,
                    onClick = { onLanguageChange(AppLanguage.RU) },
                )
                SettingDivider()
                LanguageOptionRow(
                    title = strings.languageEnglish,
                    selected = preferences.language == AppLanguage.EN,
                    onClick = { onLanguageChange(AppLanguage.EN) },
                )
            }

            // ---- Automation (opt-in, both off by default) ----
            Spacer(Modifier.size(OneTapSpacing.micro))
            SectionHeader(
                title = strings.settingsAutomation,
                icon = OneTapIcons.Restart,
            )

            SettingsGroupCard {
                SettingRow(
                    title = strings.settingsAutoRoot,
                    subtitle = if (preferences.notificationPermissionGranted) {
                        strings.settingsAutoRootDesc
                    } else {
                        strings.settingsAutoRootDesc + "\n" + strings.settingsAutoRootNotificationsOff
                    },
                    icon = OneTapIcons.Bolt,
                    modifier = Modifier.toggleable(
                        value = preferences.autoRootOnBoot,
                        role = Role.Switch,
                        onValueChange = onAutoRootOnBootChange,
                    ),
                    trailing = {
                        Switch(
                            checked = preferences.autoRootOnBoot,
                            onCheckedChange = null,
                        )
                    },
                )
                SettingDivider()
                SettingRow(
                    title = strings.settingsSoftReboot,
                    subtitle = strings.settingsSoftRebootDesc,
                    icon = OneTapIcons.Restart,
                    modifier = Modifier.toggleable(
                        value = preferences.softRebootAfterRoot,
                        role = Role.Switch,
                        onValueChange = onSoftRebootAfterRootChange,
                    ),
                    trailing = {
                        Switch(
                            checked = preferences.softRebootAfterRoot,
                            onCheckedChange = null,
                        )
                    },
                )
            }

            WarningCard(
                title = strings.settingsAutoRootHintTitle,
                messages = listOf(
                    strings.settingsAutoRootHintShizuku,
                    strings.settingsAutoRootHintAutostart,
                ),
                tone = WarningTone.INFO,
                icon = OneTapIcons.Info,
            )

            // ---- Security notes ----
            Spacer(Modifier.size(OneTapSpacing.micro))
            WarningCard(
                title = strings.settingsSecurity,
                messages = listOf(
                    strings.settingsSecReboot,
                    strings.settingsSecBootloader,
                    strings.settingsSecTrust,
                ),
                tone = WarningTone.INFO,
                icon = OneTapIcons.Shield,
            )
        }
    }
}

@Composable
private fun ThemeOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    SettingRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        selected = selected,
        onClick = onClick,
        trailing = { RadioButton(selected = selected, onClick = null) },
    )
}

@Composable
private fun LanguageOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    SettingRow(
        title = title,
        selected = selected,
        onClick = onClick,
        trailing = { RadioButton(selected = selected, onClick = null) },
    )
}

/** Live preview of the active colour scheme: shows what toggling dynamic color changes. */
@Composable
private fun PaletteSwatches(modifier: Modifier = Modifier) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val swatches: List<Color> = listOf(
        scheme.primary,
        scheme.secondary,
        scheme.tertiary,
        scheme.primaryContainer,
        scheme.secondaryContainer,
        scheme.tertiaryContainer,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = strings.settingsPalette,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            swatches.forEach { color ->
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(1.dp, scheme.outlineVariant, CircleShape),
                )
            }
        }
    }
}

@Preview(name = "Settings · RU · light", showBackground = true, widthDp = 400, heightDp = 1500, locale = "ru")
@Composable
private fun SettingsLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        SettingsScreen(
            preferences = AppPreferences(
                themeMode = ThemeMode.SYSTEM,
                dynamicColor = true,
                language = AppLanguage.RU,
                autoRootOnBoot = true,
                softRebootAfterRoot = true,
                notificationPermissionGranted = false,
            ),
            onThemeModeChange = {},
            onDynamicColorChange = {},
            onLanguageChange = {},
            onAutoRootOnBootChange = {},
            onSoftRebootAfterRootChange = {},
        )
    }
}

@Preview(name = "Settings · RU · dark", showBackground = true, widthDp = 400, heightDp = 1500, locale = "ru")
@Composable
private fun SettingsDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        SettingsScreen(
            preferences = AppPreferences(themeMode = ThemeMode.DARK, dynamicColor = false, language = AppLanguage.RU),
            onThemeModeChange = {},
            onDynamicColorChange = {},
            onLanguageChange = {},
            onAutoRootOnBootChange = {},
            onSoftRebootAfterRootChange = {},
        )
    }
}

@Preview(name = "Settings · EN · light", showBackground = true, widthDp = 400, heightDp = 1500)
@Composable
private fun SettingsEnglishPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.EN) {
        SettingsScreen(
            preferences = AppPreferences(themeMode = ThemeMode.LIGHT, dynamicColor = true, language = AppLanguage.EN),
            onThemeModeChange = {},
            onDynamicColorChange = {},
            onLanguageChange = {},
            onAutoRootOnBootChange = {},
            onSoftRebootAfterRootChange = {},
        )
    }
}
