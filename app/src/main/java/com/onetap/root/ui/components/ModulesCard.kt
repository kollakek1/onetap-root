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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.ModulesUiPhase
import com.onetap.root.ui.model.ModulesUiState
import com.onetap.root.ui.model.VectorUiState
import com.onetap.root.ui.model.XposedModuleUi
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.extendedColors

/**
 * Home card for connecting installed Xposed modules to the system in one tap.
 *
 * It shows the modules detected on the device, their Vector state and a single action that
 * enables them in Vector, adds the scopes they request and performs a clean soft reboot.
 * Tweak switches inside the modules are never touched.
 */
@Composable
fun ModulesCard(
    modules: ModulesUiState,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onOpenModules: () -> Unit = {},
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(OneTapShapesTokens.iconBadge)
                        .background(scheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OneTapIcons.AutoAwesome,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.modulesTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = strings.modulesDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(4.dp))
                if (modules.isLoading) {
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
                    IconButton(onClick = onRefresh, enabled = !modules.isBusy) {
                        Icon(
                            imageVector = OneTapIcons.Refresh,
                            contentDescription = strings.modulesRefresh,
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = scheme.outlineVariant)
            Spacer(Modifier.height(12.dp))

            when {
                modules.modules.isNotEmpty() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        modules.modules.forEach { module -> ModuleRow(module) }
                    }
                }
                modules.isLoading -> {
                    Text(
                        text = strings.modulesLoading,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                else -> {
                    Text(
                        text = strings.modulesEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            if (modules.phase == ModulesUiPhase.ERROR && modules.error != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = strings.modulesFailed(modules.error),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
            } else if (modules.phase == ModulesUiPhase.DONE) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = strings.modulesDone(modules.appliedModules, modules.addedScopes),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = extended.success,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (modules.rebootRequested) strings.modulesRebooting else strings.modulesDoneNoReboot,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else if (modules.modules.isNotEmpty() && !modules.rootActive && !modules.isApplying) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = strings.modulesRootRequired,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else if (modules.vectorAvailable == false && !modules.isApplying) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (modules.vectorState == VectorUiState.DAEMON_NOT_RUNNING) {
                        strings.modulesVectorDaemonMissingDesc
                    } else {
                        strings.modulesVectorMissing
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.warning,
                )
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onConnect,
                enabled = modules.canConnect && !modules.isApplying,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (modules.isApplying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = LocalContentColor.current,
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
                Text(
                    text = if (modules.isApplying) strings.modulesActionConnecting else strings.modulesActionConnect,
                )
            }
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = onOpenModules,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(strings.modulesOpenManage)
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = OneTapIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ModuleRow(module: XposedModuleUi) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors

    val statusColor: Color
    val statusText: String
    when (module.enabledInVector) {
        true -> {
            statusColor = extended.success
            statusText = strings.modulesScopeStatus(module.assignedScopeCount, module.scopeCount)
        }
        false -> {
            statusColor = extended.warning
            statusText = "${strings.modulesDisabledStatus} · ${strings.modulesScopesRequested(module.scopeCount)}"
        }
        null -> {
            statusColor = scheme.onSurfaceVariant
            statusText = "${strings.modulesUnknownStatus} · ${strings.modulesScopesRequested(module.scopeCount)}"
        }
    }

    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(statusColor),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = module.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = module.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

private val previewModules = ModulesUiState(
    phase = ModulesUiPhase.READY,
    rootActive = true,
    vectorAvailable = true,
    canConnect = true,
    modules = listOf(
        XposedModuleUi(
            packageName = "io.github.doctor1911.originhooks",
            displayName = "OriginHooks",
            requestedScopes = List(16) { "scope.$it" },
            assignedScopes = List(16) { "scope.$it" },
            enabledInVector = true,
        ),
        XposedModuleUi(
            packageName = "com.LiquidVivo",
            displayName = "LiquidVivo",
            requestedScopes = List(21) { "scope.$it" },
            assignedScopes = emptyList(),
            enabledInVector = false,
        ),
        XposedModuleUi(
            packageName = "zrx.zeroxware.originRE",
            displayName = "OriginRE",
            requestedScopes = List(22) { "scope.$it" },
            assignedScopes = List(22) { "scope.$it" },
            enabledInVector = true,
        ),
    ),
)

@Preview(name = "Modules · ready · RU · light", showBackground = true, widthDp = 400, heightDp = 520, locale = "ru")
@Composable
private fun ModulesReadyLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        ModulesCard(modules = previewModules, onConnect = {}, onRefresh = {})
    }
}

@Preview(name = "Modules · ready · EN · dark", showBackground = true, widthDp = 400, heightDp = 520)
@Composable
private fun ModulesReadyDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.EN) {
        ModulesCard(modules = previewModules, onConnect = {}, onRefresh = {})
    }
}
