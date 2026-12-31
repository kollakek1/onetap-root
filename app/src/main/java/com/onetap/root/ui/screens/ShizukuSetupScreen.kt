package com.onetap.root.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.components.OneTapIcons
import com.onetap.root.ui.components.WarningCard
import com.onetap.root.ui.components.WarningTone
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.OneTapRootActions
import com.onetap.root.ui.model.ShizukuStatus
import com.onetap.root.ui.model.ShizukuUiState
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.text.OneTapStrings
import com.onetap.root.ui.theme.OneTapSpacing
import com.onetap.root.ui.theme.extendedColors
import kotlinx.coroutines.delay

/**
 * Material 3 onboarding wizard for Shizuku.
 *
 * Shown automatically on first launch when Shizuku is missing, not running or not permitted,
 * and reopenable from the Home Shizuku card. It explains *why* Shizuku is required, shows a
 * live status card with the exact next action, and walks through the three setup steps
 * (install → start → allow access). While visible it polls the state every 2 seconds so the
 * status flips to "ready" as soon as the user returns from Shizuku.
 */
@Composable
fun ShizukuSetupScreen(
    shizuku: ShizukuUiState,
    actions: OneTapRootActions,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var adbCopied by remember { mutableStateOf(false) }

    // Live polling while the wizard is on screen (Shizuku may be started in another app).
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000)
            actions.onRefreshShizuku()
        }
    }
    LaunchedEffect(adbCopied) {
        if (adbCopied) {
            delay(2_200)
            adbCopied = false
        }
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
            SetupIntro(strings = strings)

            ShizukuStatusCard(
                shizuku = shizuku,
                strings = strings,
                onInstall = { context.installShizuku() },
                onOpenShizuku = { context.openShizuku() },
                onOpenWireless = { context.openWirelessDebugging() },
                onRequestPermission = actions.onRequestShizukuPermission,
                onRefresh = actions.onRefreshShizuku,
                onContinue = onContinue,
            )

            WarningCard(
                title = strings.shizukuWhyTitle,
                messages = listOf(strings.shizukuWhyBody),
                tone = WarningTone.INFO,
                icon = OneTapIcons.Key,
            )

            Text(
                text = strings.shizukuStepsTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
            )

            val step1Done = shizuku.installed || shizuku.binderAlive || shizuku.isReady
            val step2Done = shizuku.binderAlive || shizuku.isReady
            val step3Done = shizuku.isReady
            val activeStep = when {
                !step1Done -> 1
                !step2Done -> 2
                !step3Done -> 3
                else -> 0
            }

            SetupStep(
                number = 1,
                title = strings.shizukuStep1Title,
                description = strings.shizukuStep1Desc,
                done = step1Done,
                active = activeStep == 1,
            ) {
                if (shizuku.status == ShizukuStatus.NOT_INSTALLED) {
                    Button(
                        onClick = { context.installShizuku() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(OneTapIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.shizukuActionInstall)
                    }
                }
            }

            SetupStep(
                number = 2,
                title = strings.shizukuStep2Title,
                description = strings.shizukuStep2Desc,
                done = step2Done,
                active = activeStep == 2,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.extendedColors.codeBackground,
                    contentColor = MaterialTheme.extendedColors.codeForeground,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = strings.shizukuAdbCommand,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.extendedColors.codeForeground,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                FilledTonalButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(strings.shizukuAdbCommand))
                        adbCopied = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = if (adbCopied) OneTapIcons.Check else OneTapIcons.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (adbCopied) strings.shizukuAdbCopied else strings.shizukuCopyAdb,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = { context.openWirelessDebugging() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(OneTapIcons.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.shizukuActionWireless,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            SetupStep(
                number = 3,
                title = strings.shizukuStep3Title,
                description = strings.shizukuStep3Desc,
                done = step3Done,
                active = activeStep == 3,
            ) {
                when {
                    shizuku.status == ShizukuStatus.NO_PERMISSION -> {
                        Button(
                            onClick = actions.onRequestShizukuPermission,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(OneTapIcons.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.shizukuActionGrant)
                        }
                    }
                    shizuku.status == ShizukuStatus.READY -> {
                        Button(
                            onClick = onContinue,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(OneTapIcons.TaskAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.shizukuActionContinue)
                        }
                    }
                }
            }

            if (!shizuku.isReady && onBack != null) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(strings.shizukuActionLater)
                }
            }

            Row(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = OneTapIcons.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.shizukuNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SetupIntro(strings: OneTapStrings) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = OneTapIcons.Key,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.size(14.dp))
        Text(
            text = strings.shizukuSetupTitle,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = strings.shizukuSetupSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun ShizukuStatusCard(
    shizuku: ShizukuUiState,
    strings: OneTapStrings,
    onInstall: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenWireless: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onContinue: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val status = shizuku.status
    val container: Color
    val content: Color
    val icon: ImageVector
    when (status) {
        ShizukuStatus.READY -> {
            container = extended.successContainer
            content = extended.onSuccessContainer
            icon = OneTapIcons.VerifiedUser
        }
        ShizukuStatus.CHECKING, ShizukuStatus.UNKNOWN -> {
            container = scheme.surfaceContainerHigh
            content = scheme.onSurfaceVariant
            icon = OneTapIcons.Refresh
        }
        ShizukuStatus.NO_PERMISSION -> {
            container = scheme.primaryContainer
            content = scheme.onPrimaryContainer
            icon = OneTapIcons.Key
        }
        ShizukuStatus.NOT_INSTALLED -> {
            container = extended.warningContainer
            content = extended.onWarningContainer
            icon = OneTapIcons.Download
        }
        ShizukuStatus.NOT_RUNNING -> {
            container = extended.warningContainer
            content = extended.onWarningContainer
            icon = OneTapIcons.DeveloperMode
        }
        ShizukuStatus.UNSUPPORTED -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
            icon = OneTapIcons.Warning
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(content.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (status == ShizukuStatus.CHECKING || status == ShizukuStatus.UNKNOWN) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = content,
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = content,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.shizukuTitle(status),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = content,
                    )
                    Spacer(Modifier.size(3.dp))
                    Text(
                        text = strings.shizukuDescription(status),
                        style = MaterialTheme.typography.bodyMedium,
                        color = content.copy(alpha = 0.86f),
                    )
                    if (status == ShizukuStatus.READY && shizuku.version != null) {
                        Spacer(Modifier.size(4.dp))
                        Text(
                            text = strings.shizukuVersion(shizuku.version),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = content,
                        )
                    }
                }
            }

            Spacer(Modifier.size(16.dp))

            when (status) {
                ShizukuStatus.READY -> {
                    Button(
                        onClick = onContinue,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(OneTapIcons.TaskAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.shizukuActionContinue)
                    }
                }
                ShizukuStatus.NO_PERMISSION -> {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(OneTapIcons.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.shizukuActionGrant)
                    }
                    Spacer(Modifier.size(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(onClick = onOpenShizuku, modifier = Modifier.weight(1f)) {
                            Text(strings.shizukuActionOpen, maxLines = 1)
                        }
                        TextButton(onClick = onRefresh, modifier = Modifier.weight(1f)) {
                            Text(strings.shizukuActionRefresh, maxLines = 1)
                        }
                    }
                }
                ShizukuStatus.NOT_INSTALLED, ShizukuStatus.UNSUPPORTED -> {
                    Button(
                        onClick = onInstall,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(OneTapIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.shizukuActionInstall)
                    }
                    Spacer(Modifier.size(8.dp))
                    OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                        Icon(OneTapIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.shizukuActionRefresh)
                    }
                }
                ShizukuStatus.NOT_RUNNING -> {
                    Button(
                        onClick = onOpenShizuku,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(OneTapIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.shizukuActionOpen)
                    }
                    Spacer(Modifier.size(8.dp))
                    FilledTonalButton(onClick = onOpenWireless, modifier = Modifier.fillMaxWidth()) {
                        Icon(OneTapIcons.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.shizukuActionWireless)
                    }
                    Spacer(Modifier.size(4.dp))
                    TextButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                        Icon(OneTapIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.shizukuActionRefresh)
                    }
                }
                ShizukuStatus.CHECKING, ShizukuStatus.UNKNOWN -> Unit
            }
        }
    }
}

@Composable
private fun SetupStep(
    number: Int,
    title: String,
    description: String,
    done: Boolean,
    active: Boolean,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val indicatorContainer = when {
        done -> extended.successContainer
        active -> scheme.primaryContainer
        else -> scheme.surfaceContainerHighest
    }
    val indicatorContent = when {
        done -> extended.onSuccessContainer
        active -> scheme.onPrimaryContainer
        else -> scheme.onSurfaceVariant
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(indicatorContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) {
                        Icon(
                            imageVector = OneTapIcons.Check,
                            contentDescription = null,
                            tint = indicatorContent,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Text(
                            text = number.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = indicatorContent,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (done) scheme.onSurfaceVariant else scheme.onSurface,
                    )
                    Spacer(Modifier.size(3.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Column(
                modifier = Modifier.padding(start = 46.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// External intents (best-effort, safe on previews and devices without a browser/Play Store)
// ---------------------------------------------------------------------------------------------

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
private const val SHIZUKU_WEB = "https://shizuku.rikka.app/download/"

private fun Context.launchFirst(intents: List<Intent>) {
    for (intent in intents) {
        val started = runCatching {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
        if (started) return
    }
}

private fun Context.installShizuku() {
    launchFirst(
        listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE")),
            Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_WEB)),
        )
    )
}

private fun Context.openShizuku() {
    val launch = runCatching { packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE) }.getOrNull()
    val intents = buildList {
        if (launch != null) add(launch)
        add(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE")))
        add(Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_WEB)))
    }
    launchFirst(intents)
}

private fun Context.openWirelessDebugging() {
    launchFirst(
        listOf(
            Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS"),
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
        )
    )
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

@Preview(name = "Setup · permission required · RU · light", showBackground = true, widthDp = 400, heightDp = 1500, locale = "ru")
@Composable
private fun SetupPermissionLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        ShizukuSetupScreen(
            shizuku = ShizukuUiState(
                status = ShizukuStatus.NO_PERMISSION,
                installed = true,
                binderAlive = true,
                permissionGranted = false,
                version = 13,
            ),
            actions = OneTapRootActions(),
            onContinue = {},
            onBack = {},
        )
    }
}

@Preview(name = "Setup · not installed · RU · dark", showBackground = true, widthDp = 400, heightDp = 1500, locale = "ru")
@Composable
private fun SetupNotInstalledDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        ShizukuSetupScreen(
            shizuku = ShizukuUiState(
                status = ShizukuStatus.NOT_INSTALLED,
                installed = false,
                binderAlive = false,
                permissionGranted = false,
            ),
            actions = OneTapRootActions(),
            onContinue = {},
            onBack = {},
        )
    }
}

@Preview(name = "Setup · not running · EN · light", showBackground = true, widthDp = 400, heightDp = 1500)
@Composable
private fun SetupNotRunningEnglishPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.EN) {
        ShizukuSetupScreen(
            shizuku = ShizukuUiState(
                status = ShizukuStatus.NOT_RUNNING,
                installed = true,
                binderAlive = false,
                permissionGranted = false,
            ),
            actions = OneTapRootActions(),
            onContinue = {},
            onBack = {},
        )
    }
}

@Preview(name = "Setup · ready · RU · dark", showBackground = true, widthDp = 400, heightDp = 1500, locale = "ru")
@Composable
private fun SetupReadyDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        ShizukuSetupScreen(
            shizuku = ShizukuUiState(
                status = ShizukuStatus.READY,
                installed = true,
                binderAlive = true,
                permissionGranted = true,
                version = 13,
            ),
            actions = OneTapRootActions(),
            onContinue = {},
            onBack = {},
        )
    }
}
