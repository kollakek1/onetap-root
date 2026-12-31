package com.onetap.root.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.model.DeviceInfo
import com.onetap.root.ui.model.SelinuxStatus
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.previews.PreviewData
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.MonoValueStyle
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.extendedColors

/**
 * Dashboard card with the device snapshot: model, support state, Android version, build id,
 * kernel version and SELinux mode. Values are selectable (long-press to copy) and rendered in
 * monospace so technical users can compare them with the supported configuration.
 *
 * @param device last known device snapshot, or `null` when nothing has been detected yet.
 * @param isLoading `true` while a fresh snapshot is being collected (shows a spinner and
 *   disables the refresh action).
 * @param onRefresh asks the host to re-read the device properties.
 */
@Composable
fun DeviceCard(
    device: DeviceInfo?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            // ---- Header: icon badge, model, vendor/codename, refresh ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(OneTapShapesTokens.iconBadge)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OneTapIcons.Smartphone,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device?.model
                            ?: if (isLoading) strings.deviceLoading else strings.deviceNone,
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = device
                        ?.let { info ->
                            listOfNotNull(info.manufacturer, info.deviceCode)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                        }
                        .orEmpty()
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                if (isLoading) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = scheme.primary,
                            strokeWidth = 2.5.dp,
                        )
                    }
                } else {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = OneTapIcons.Refresh,
                            contentDescription = strings.refreshDevice,
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (device != null) {
                Spacer(Modifier.height(12.dp))
                val (tone, chipText, chipIcon) = when (device.supported) {
                    true -> Triple(StatusTone.SUCCESS, strings.deviceSupported, OneTapIcons.VerifiedUser)
                    false -> Triple(StatusTone.WARNING, strings.deviceUnsupported, OneTapIcons.Warning)
                    null -> Triple(StatusTone.NEUTRAL, strings.deviceUnknownState, OneTapIcons.Info)
                }
                StatusChip(text = chipText, tone = tone, icon = chipIcon)

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = scheme.outlineVariant)
                Spacer(Modifier.height(10.dp))

                val missing = strings.valueMissing
                val androidValue = when {
                    device.androidRelease != null && device.sdkInt != null ->
                        strings.androidValue(device.androidRelease, device.sdkInt)
                    device.androidRelease != null -> device.androidRelease
                    device.sdkInt != null -> "API ${device.sdkInt}"
                    else -> missing
                }
                val selinuxText = when (device.selinux) {
                    SelinuxStatus.ENFORCING -> strings.selinuxEnforcing
                    SelinuxStatus.PERMISSIVE -> strings.selinuxPermissive
                    SelinuxStatus.UNKNOWN -> strings.selinuxUnknown
                }
                val selinuxColor = when (device.selinux) {
                    SelinuxStatus.ENFORCING -> extended.success
                    SelinuxStatus.PERMISSIVE -> extended.warning
                    SelinuxStatus.UNKNOWN -> scheme.onSurfaceVariant
                }

                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SpecRow(label = strings.deviceAndroid, value = androidValue)
                        SpecRow(label = strings.deviceBuild, value = device.buildDisplay ?: missing)
                        SpecRow(label = strings.deviceKernel, value = device.kernelVersion ?: missing)
                        SpecRow(
                            label = strings.deviceSelinux,
                            value = selinuxText,
                            valueColor = selinuxColor,
                            emphasize = true,
                        )
                    }
                }

                if (device.supported == false) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = OneTapIcons.Warning,
                            contentDescription = null,
                            tint = extended.warning,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.deviceNotSupportedNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.warning,
                        )
                    }
                }
            } else if (isLoading) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(OneTapShapesTokens.pill),
                    color = scheme.primary,
                    trackColor = scheme.surfaceContainerHighest,
                )
            }
        }
    }
}

@Composable
private fun SpecRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    emphasize: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(66.dp)
                .padding(top = 1.dp),
        )
        Text(
            text = value,
            style = MonoValueStyle,
            color = valueColor,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(name = "DeviceCard · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun DeviceCardLightPreview() {
    OneTapPreview(darkTheme = false) {
        DeviceCard(
            device = PreviewData.device,
            isLoading = false,
            onRefresh = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "DeviceCard · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun DeviceCardDarkPreview() {
    OneTapPreview(darkTheme = true) {
        DeviceCard(
            device = PreviewData.device,
            isLoading = false,
            onRefresh = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "DeviceCard · unsupported", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun DeviceCardUnsupportedPreview() {
    OneTapPreview(darkTheme = false) {
        DeviceCard(
            device = PreviewData.unsupportedDevice,
            isLoading = false,
            onRefresh = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "DeviceCard · loading", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun DeviceCardLoadingPreview() {
    OneTapPreview(darkTheme = true) {
        DeviceCard(
            device = null,
            isLoading = true,
            onRefresh = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
