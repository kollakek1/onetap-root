package com.onetap.root.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.components.BrandMark
import com.onetap.root.ui.components.OneTapIcons
import com.onetap.root.ui.components.SectionHeader
import com.onetap.root.ui.components.SettingDivider
import com.onetap.root.ui.components.SettingRow
import com.onetap.root.ui.components.SettingsGroupCard
import com.onetap.root.ui.components.WarningCard
import com.onetap.root.ui.components.WarningTone
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.text.OneTapStrings
import com.onetap.root.ui.theme.MonoValueStyle
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.OneTapSpacing

// Static description of the supported target configuration (shown for reference on About).
private const val TARGET_DEVICE = "iQOO Neo10 (PD2425 · V2425A)"
private const val TARGET_OS = "OriginOS 7 · Android 17"
private const val TARGET_BUILD = "PD2425_A_17.2.15.3.W10"
private const val TARGET_KERNEL = "6.1.172-android14-11-maybe-dirty"

// Public project links (credits).
private const val URL_KERNELSU_GITHUB = "https://github.com/tiann/KernelSU"
private const val URL_KERNELSU_SITE = "https://kernelsu.org"

/**
 * About screen: version, the CVE-2026-99491 chain explained in three steps, target device
 * configuration, credits (VivoRoot / YOUIMARK / KernelSU), links and the legal disclaimer.
 */
@Composable
fun AboutScreen(
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val versionName = rememberAppVersion()
    val uriHandler = LocalUriHandler.current
    val openLink: (String) -> Unit = remember(uriHandler) {
        { url -> runCatching { uriHandler.openUri(url) } }
    }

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
            verticalArrangement = Arrangement.spacedBy(OneTapSpacing.medium),
        ) {
            AboutHeader(
                versionLine = strings.version(versionName),
                strings = strings,
            )

            HowItWorksCard(strings = strings)

            TargetDeviceCard(strings = strings)

            SectionHeader(
                title = strings.aboutCreditsTitle,
                icon = OneTapIcons.VerifiedUser,
            )
            SettingsGroupCard {
                CreditRow(
                    name = "VivoRoot",
                    description = strings.creditVivorootDesc,
                    icon = OneTapIcons.Shield,
                )
                SettingDivider()
                CreditRow(
                    name = "YOUIMARK",
                    description = strings.creditYouimarkDesc,
                    icon = OneTapIcons.AutoAwesome,
                )
                SettingDivider()
                CreditRow(
                    name = "KernelSU",
                    description = strings.creditKernelsuDesc,
                    icon = OneTapIcons.Key,
                )
            }

            SectionHeader(
                title = strings.aboutLinksTitle,
                icon = OneTapIcons.OpenInNew,
            )
            SettingsGroupCard {
                LinkRow(
                    title = strings.linkKernelsuGithub,
                    url = "github.com/tiann/KernelSU",
                    strings = strings,
                    onClick = { openLink(URL_KERNELSU_GITHUB) },
                )
                SettingDivider()
                LinkRow(
                    title = strings.linkKernelsuSite,
                    url = "kernelsu.org",
                    strings = strings,
                    onClick = { openLink(URL_KERNELSU_SITE) },
                )
            }

            WarningCard(
                title = strings.aboutDisclaimerTitle,
                messages = listOf(strings.aboutDisclaimerBody),
                tone = WarningTone.WARNING,
                icon = OneTapIcons.Warning,
            )
        }
    }
}

/** Version shown when PackageManager is unavailable (for example in `@Preview` rendering). */
private const val PREVIEW_FALLBACK_VERSION = "0.1.0"

@Composable
private fun rememberAppVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: PREVIEW_FALLBACK_VERSION
    }
}

@Composable
private fun AboutHeader(versionLine: String, strings: OneTapStrings) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = OneTapSpacing.tiny, bottom = OneTapSpacing.micro),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandMark(size = 64.dp)
        Spacer(Modifier.size(14.dp))
        Text(
            text = strings.appName,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(4.dp))
        Text(
            text = versionLine,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = strings.aboutTagline,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HowItWorksCard(strings: OneTapStrings) {
    val scheme = MaterialTheme.colorScheme
    val chain = listOf(
        Triple(1, strings.chainUafTitle, strings.chainUafDesc),
        Triple(2, strings.chainSelinuxTitle, strings.chainSelinuxDesc),
        Triple(3, strings.chainKsuTitle, strings.chainKsuDesc),
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(OneTapShapesTokens.iconBadge)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OneTapIcons.Science,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = strings.aboutWhatTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
            }
            Spacer(Modifier.size(12.dp))
            Text(
                text = strings.aboutWhatBody,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                chain.forEach { (number, title, description) ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(scheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = number.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSecondaryContainer,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                color = scheme.onSurface,
                            )
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetDeviceCard(strings: OneTapStrings) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(OneTapShapesTokens.iconBadge)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OneTapIcons.Smartphone,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = strings.aboutTargetTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
            }
            Spacer(Modifier.size(12.dp))
            AboutInfoRow(label = strings.aboutTargetDevice, value = TARGET_DEVICE)
            AboutInfoRow(label = strings.aboutTargetOs, value = TARGET_OS)
            AboutInfoRow(label = strings.aboutTargetBuild, value = TARGET_BUILD, mono = true)
            AboutInfoRow(label = strings.aboutTargetKernel, value = TARGET_KERNEL, mono = true)
        }
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String, mono: Boolean = false) {
    if (mono) {
        // Long technical values (build id, kernel) get the full card width on their own line so
        // they never break mid-word on narrow screens.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MonoValueStyle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    } else {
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
                    .width(76.dp)
                    .padding(top = 2.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CreditRow(name: String, description: String, icon: ImageVector) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(OneTapShapesTokens.iconBadge)
                .background(scheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun LinkRow(
    title: String,
    url: String,
    strings: OneTapStrings,
    onClick: () -> Unit,
) {
    SettingRow(
        title = title,
        subtitle = url,
        onClick = onClick,
        trailing = {
            Icon(
                imageVector = OneTapIcons.ChevronRight,
                contentDescription = strings.cdOpenLink,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Preview(name = "About · RU · light", showBackground = true, widthDp = 400, heightDp = 1500, locale = "ru")
@Composable
private fun AboutLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        AboutScreen()
    }
}

@Preview(name = "About · RU · dark", showBackground = true, widthDp = 400, heightDp = 1500, locale = "ru")
@Composable
private fun AboutDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        AboutScreen()
    }
}

@Preview(name = "About · EN · dark", showBackground = true, widthDp = 400, heightDp = 1500)
@Composable
private fun AboutEnglishDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.EN) {
        AboutScreen()
    }
}
