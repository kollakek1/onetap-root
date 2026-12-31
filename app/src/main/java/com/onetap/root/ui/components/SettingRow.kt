package com.onetap.root.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapShapesTokens

/**
 * Single row inside a settings group: optional tonal icon badge, title, supporting line and a
 * trailing slot (RadioButton, Switch, chevron, …).
 *
 * Semantics:
 * - pass [selected] for single-choice rows → the row becomes `selectable(role = RadioButton)`;
 * - pass [onClick] without [selected] → clickable button row;
 * - for toggle rows put `Modifier.toggleable(...)` into [modifier] and pass
 *   `Switch(onCheckedChange = null)` as [trailing] so the whole row is one accessible target.
 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    selected: Boolean? = null,
    onClick: (() -> Unit)? = null,
    role: Role? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme

    val clickModifier: Modifier = when {
        onClick == null -> Modifier
        selected != null -> Modifier.selectable(
            selected = selected,
            enabled = enabled,
            role = role ?: Role.RadioButton,
            onClick = onClick,
        )
        else -> Modifier.clickable(
            enabled = enabled,
            role = role ?: Role.Button,
            onClick = onClick,
        )
    }

    val titleColor: Color = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f)
    val subtitleColor: Color = if (enabled) {
        scheme.onSurfaceVariant
    } else {
        scheme.onSurfaceVariant.copy(alpha = 0.6f)
    }
    val iconContainer: Color = if (selected == true && enabled) {
        scheme.primaryContainer
    } else {
        scheme.surfaceContainerHighest
    }
    val iconTint: Color = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.5f)
        selected == true -> scheme.onPrimaryContainer
        else -> scheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(OneTapShapesTokens.iconBadge)
                    .background(iconContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** Tonal rounded container that groups consecutive [SettingRow]s with [SettingDivider]s. */
@Composable
fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

/** Inset divider between rows of a [SettingsGroupCard]. */
@Composable
fun SettingDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Preview(name = "SettingRow · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun SettingRowLightPreview() {
    OneTapPreview(darkTheme = false) {
        val strings = LocalStrings.current
        SettingsGroupCard(modifier = Modifier.padding(16.dp)) {
            SettingRow(
                title = strings.settingsThemeSystem,
                subtitle = strings.settingsThemeSystemDesc,
                icon = OneTapIcons.BrightnessAuto,
                selected = true,
                onClick = {},
                trailing = { RadioButton(selected = true, onClick = null) },
            )
            SettingDivider()
            SettingRow(
                title = strings.settingsDynamicColor,
                subtitle = strings.settingsDynamicOnDesc,
                icon = OneTapIcons.Palette,
                trailing = { Switch(checked = true, onCheckedChange = null) },
            )
            SettingDivider()
            SettingRow(
                title = strings.aboutLinksTitle,
                subtitle = strings.linkKernelsuGithub,
                icon = OneTapIcons.OpenInNew,
                onClick = {},
                trailing = {
                    Icon(
                        imageVector = OneTapIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
    }
}

@Preview(name = "SettingRow · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun SettingRowDarkPreview() {
    OneTapPreview(darkTheme = true) {
        val strings = LocalStrings.current
        SettingsGroupCard(modifier = Modifier.padding(16.dp)) {
            SettingRow(
                title = strings.settingsThemeDark,
                subtitle = strings.settingsThemeDarkDesc,
                icon = OneTapIcons.DarkMode,
                selected = true,
                onClick = {},
                trailing = { RadioButton(selected = true, onClick = null) },
            )
            SettingDivider()
            SettingRow(
                title = strings.settingsDynamicColor,
                subtitle = strings.settingsDynamicUnavailableDesc,
                icon = OneTapIcons.Palette,
                enabled = false,
                trailing = { Switch(checked = false, onCheckedChange = null, enabled = false) },
            )
        }
    }
}
