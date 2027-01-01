package com.onetap.root.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.components.OneTapIcons
import com.onetap.root.ui.components.ScopeEditorDialog
import com.onetap.root.ui.components.SectionHeader
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.ModulesUiPhase
import com.onetap.root.ui.model.ModulesUiState
import com.onetap.root.ui.model.OneTapRootActions
import com.onetap.root.ui.model.ScopeAppUi
import com.onetap.root.ui.model.VectorUiState
import com.onetap.root.ui.model.XposedModuleUi
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.text.OneTapStrings
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.OneTapSpacing
import com.onetap.root.ui.theme.extendedColors

/**
 * Full Xposed module manager: Vector status, per-module enable switches, scope editor
 * (requested + all installed apps, searchable), grant-requested shortcut, one-tap connect-all
 * and clean soft reboot. Purely state-driven; all mutations leave through [actions].
 */
@Composable
fun ModulesScreen(
    state: ModulesUiState,
    actions: OneTapRootActions,
    onOpenHome: () -> Unit = {},
    onOpenRootAccess: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    var editingPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val editingModule = state.modules.firstOrNull { it.packageName == editingPackage }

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
            VectorStatusCard(
                modules = state,
                strings = strings,
                actions = actions,
                onOpenHome = onOpenHome,
                onOpenRootAccess = onOpenRootAccess,
            )

            if (state.error != null) {
                ErrorBanner(text = strings.modulesFailed(state.error))
            }
            if (state.lastActionError != null) {
                ErrorBanner(text = strings.modulesActionFailed(state.lastActionError))
            }
            if (state.pendingReboot) {
                PendingRebootCard(
                    modules = state,
                    strings = strings,
                    onReboot = actions.onRebootAndroid,
                )
            }

            SectionHeader(
                title = strings.modulesTitle,
                supportingText = strings.modulesManageSubtitle,
                icon = OneTapIcons.Code,
            )

            when {
                state.modules.isNotEmpty() -> {
                    state.modules.forEach { module ->
                        ModuleManageCard(
                            module = module,
                            modules = state,
                            strings = strings,
                            onToggle = { actions.onSetModuleEnabled(module.packageName, it) },
                            onEditScopes = { editingPackage = module.packageName },
                            onGrantRequested = {
                                actions.onSetModuleScopes(
                                    module.packageName,
                                    (module.assignedScopes + module.requestedScopes).distinct(),
                                )
                            },
                        )
                    }
                }
                state.isLoading -> {
                    InfoCard(text = strings.modulesLoading, showProgress = true)
                }
                else -> {
                    InfoCard(text = strings.modulesEmpty)
                }
            }

            Button(
                onClick = actions.onConnectModules,
                enabled = state.canConnect,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isApplying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = OneTapIcons.VerifiedUser,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(if (state.isApplying) strings.modulesActionConnecting else strings.modulesConnectAll)
            }

            OutlinedButton(
                onClick = actions.onRebootAndroid,
                enabled = state.canReboot,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.rebooting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = OneTapIcons.Restart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(if (state.rebooting) strings.modulesSoftRebooting else strings.modulesSoftReboot)
            }
        }
    }

    if (editingModule != null) {
        ScopeEditorDialog(
            module = editingModule,
            availableScopes = state.availableScopes,
            onDismiss = { editingPackage = null },
            onSave = { scopes -> actions.onSetModuleScopes(editingModule.packageName, scopes) },
        )
    }
}

@Composable
private fun VectorStatusCard(
    modules: ModulesUiState,
    strings: OneTapStrings,
    actions: OneTapRootActions,
    onOpenHome: () -> Unit,
    onOpenRootAccess: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val rootActive = modules.rootActive
    val vectorMissing = rootActive && modules.vectorAvailable == false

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
                        .size(46.dp)
                        .clip(OneTapShapesTokens.iconBadge)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OneTapIcons.AutoAwesome,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.modulesVectorTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                    )
                    val subtitle = when {
                        !rootActive -> strings.modulesRootInactive
                        vectorMissing && modules.vectorState == VectorUiState.DAEMON_NOT_RUNNING ->
                            strings.modulesVectorDaemonMissingDesc
                        vectorMissing -> strings.modulesVectorMissing
                        modules.vectorVersion != null -> strings.modulesVectorVersion(modules.vectorVersion)
                        modules.vectorAvailable == true -> strings.modulesVectorTitle
                        else -> strings.modulesLoading
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (modules.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = scheme.primary,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    IconButton(onClick = actions.onRefreshModules, enabled = !modules.isBusy) {
                        Icon(
                            imageVector = OneTapIcons.Refresh,
                            contentDescription = strings.modulesRefresh,
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            StatusPill(
                text = if (rootActive) strings.modulesRootActive else strings.modulesRootInactive,
                color = if (rootActive) extended.success else extended.warning,
            )

            when {
                !rootActive -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = strings.modulesRootInactiveDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onOpenHome) {
                        Icon(
                            imageVector = OneTapIcons.Home,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.navHome)
                    }
                }
                vectorMissing -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (modules.vectorState == VectorUiState.DAEMON_NOT_RUNNING) {
                            strings.modulesVectorDaemonMissingDesc
                        } else {
                            strings.modulesVectorMissingDesc
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.warning,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenRootAccess,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = OneTapIcons.Key,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(strings.rootAccessTitle)
            }
        }
    }
}

@Composable
private fun ModuleManageCard(
    module: XposedModuleUi,
    modules: ModulesUiState,
    strings: OneTapStrings,
    onToggle: (Boolean) -> Unit,
    onEditScopes: () -> Unit,
    onGrantRequested: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val busy = modules.busyPackage == module.packageName
    val editable = modules.canManage && module.enabledInVector != null
    val unknown = module.enabledInVector == null
    val enabled = module.enabledInVector == true

    val (statusText, statusColor) = when (module.enabledInVector) {
        true -> strings.modulesEnabledInVector to extended.success
        false -> strings.modulesDisabledInVector to extended.warning
        null -> strings.modulesUnknownStatus to scheme.onSurfaceVariant
    }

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
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(OneTapShapesTokens.iconBadge)
                        .background(scheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OneTapIcons.Code,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = module.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = module.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = scheme.primary,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Switch(
                        checked = enabled,
                        onCheckedChange = onToggle,
                        enabled = editable && !modules.isBusy,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = if (unknown) {
                    strings.modulesScopesRequested(module.scopeCount)
                } else {
                    strings.modulesScopesSummary(module.assignedScopeCount, module.scopeCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )

            if (module.staticScope) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.modulesStaticScopeNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEditScopes,
                    enabled = editable && !modules.isBusy,
                ) {
                    Text(strings.modulesActionEditScopes)
                }
                val missing = module.missingRequestedScopes
                if (missing.isNotEmpty() && !unknown) {
                    TextButton(
                        onClick = onGrantRequested,
                        enabled = editable && !modules.isBusy,
                    ) {
                        Text(strings.modulesGrantRequested(missing.size))
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingRebootCard(
    modules: ModulesUiState,
    strings: OneTapStrings,
    onReboot: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = extended.infoContainer,
        contentColor = extended.onInfoContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = strings.modulesPendingReboot,
                style = MaterialTheme.typography.bodySmall,
                color = extended.onInfoContainer,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onReboot,
                enabled = modules.canReboot,
            ) {
                Icon(
                    imageVector = OneTapIcons.Restart,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(if (modules.rebooting) strings.modulesSoftRebooting else strings.modulesSoftReboot)
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Surface(
        shape = OneTapShapesTokens.pill,
        color = color.copy(alpha = 0.14f),
        contentColor = color,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ErrorBanner(text: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = scheme.errorContainer,
        contentColor = scheme.onErrorContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun InfoCard(text: String, showProgress: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showProgress) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = scheme.primary,
                    strokeWidth = 2.5.dp,
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

private val previewModulesState = ModulesUiState(
    phase = ModulesUiPhase.READY,
    rootActive = true,
    vectorAvailable = true,
    vectorVersion = "2.2 · API 102",
    canConnect = true,
    canReboot = true,
    modules = listOf(
        XposedModuleUi(
            packageName = "io.github.doctor1911.originhooks",
            displayName = "OriginHooks",
            requestedScopes = listOf("android", "com.android.systemui", "com.bbk.launcher2", "com.vivo.aod"),
            assignedScopes = listOf("android", "com.android.systemui"),
            enabledInVector = true,
        ),
        XposedModuleUi(
            packageName = "com.LiquidVivo",
            displayName = "LiquidVivo",
            requestedScopes = listOf("android", "com.android.systemui"),
            assignedScopes = listOf("android", "com.android.systemui"),
            enabledInVector = false,
            staticScope = true,
        ),
        XposedModuleUi(
            packageName = "zrx.zeroxware.originRE",
            displayName = "OriginRE",
            requestedScopes = listOf("android", "com.android.systemui"),
            assignedScopes = emptyList(),
            enabledInVector = true,
        ),
    ),
    availableScopes = listOf(
        ScopeAppUi("com.android.systemui", "System UI"),
        ScopeAppUi("com.android.settings", "Settings"),
        ScopeAppUi("com.bbk.launcher2", "Launcher"),
        ScopeAppUi("com.zhiliaoapp.musically", "TikTok"),
    ),
)

@Preview(name = "Modules screen · RU · light", showBackground = true, widthDp = 400, heightDp = 1200, locale = "ru")
@Composable
private fun ModulesScreenLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        ModulesScreen(
            state = previewModulesState,
            actions = OneTapRootActions(),
        )
    }
}

@Preview(name = "Modules screen · RU · dark", showBackground = true, widthDp = 400, heightDp = 1200, locale = "ru")
@Composable
private fun ModulesScreenDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        ModulesScreen(
            state = previewModulesState,
            actions = OneTapRootActions(),
        )
    }
}
