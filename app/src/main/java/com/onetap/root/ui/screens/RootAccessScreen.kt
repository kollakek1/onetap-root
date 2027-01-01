package com.onetap.root.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.OneTapRootActions
import com.onetap.root.ui.model.RootAccessAppUi
import com.onetap.root.ui.model.RootAccessUiPhase
import com.onetap.root.ui.model.RootAccessUiState
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.text.OneTapStrings
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.OneTapSpacing
import com.onetap.root.ui.theme.extendedColors

/**
 * Full app root-access manager: installs/crowns the bundled KernelSU Manager, lists every
 * installed app with a root switch and shows how many apps currently have KernelSU root.
 */
@Composable
fun RootAccessScreen(
    state: RootAccessUiState,
    modulePackages: Set<String>,
    actions: OneTapRootActions,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val filtered = state.apps.filter { app ->
        q.isEmpty() || app.label.contains(q, ignoreCase = true) || app.packageName.contains(q, ignoreCase = true)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = OneTapSpacing.maxContentWidth),
            contentPadding = PaddingValues(
                start = OneTapSpacing.screenHorizontal,
                end = OneTapSpacing.screenHorizontal,
                top = OneTapSpacing.tiny,
                bottom = OneTapSpacing.xxLarge,
            ),
            verticalArrangement = Arrangement.spacedBy(OneTapSpacing.small),
        ) {
            item(key = "header") {
                RootAccessHeaderCard(
                    state = state,
                    strings = strings,
                    onRefresh = actions.onRefreshRootAccess,
                    onInstallManager = actions.onInstallKsuManager,
                )
            }
            if (state.rootActive && state.managerInstalled && !state.available && !state.isLoading) {
                item(key = "unavailable") {
                    WarningBanner(strings.rootAccessUnavailable)
                }
            }
            if (state.error != null) {
                item(key = "error") {
                    ErrorBanner(strings.rootAccessError(state.error))
                }
            }
            item(key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(strings.rootAccessSearch) },
                        shape = MaterialTheme.shapes.medium,
                    )
                    Text(
                        text = strings.rootAccessGrantedCount(state.grantedCount),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = if (state.isLoading) strings.modulesLoading else strings.rootAccessEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            } else {
                items(filtered, key = { it.packageName }) { app ->
                    RootAccessAppRow(
                        app = app,
                        isModule = app.packageName in modulePackages,
                        state = state,
                        strings = strings,
                        onToggle = { actions.onSetAppRootAccess(app.packageName, app.uid, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RootAccessHeaderCard(
    state: RootAccessUiState,
    strings: OneTapStrings,
    onRefresh: () -> Unit,
    onInstallManager: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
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
                        .background(scheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OneTapIcons.Key,
                        contentDescription = null,
                        tint = scheme.onTertiaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.rootAccessTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = strings.rootAccessDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = scheme.primary,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    IconButton(onClick = onRefresh, enabled = !state.isBusy) {
                        Icon(
                            imageVector = OneTapIcons.Refresh,
                            contentDescription = strings.modulesRefresh,
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(
                    text = if (state.rootActive) strings.modulesRootActive else strings.modulesRootInactive,
                    color = if (state.rootActive) extended.success else extended.warning,
                )
                Pill(
                    text = if (state.managerInstalled) {
                        strings.rootAccessManagerInstalled(state.managerVersion ?: "—")
                    } else {
                        strings.rootAccessManagerMissing
                    },
                    color = if (state.managerInstalled) extended.success else extended.warning,
                )
            }

            if (!state.rootActive) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = strings.rootAccessRootRequired,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else if (!state.managerInstalled) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = strings.rootAccessManagerNeeded,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onInstallManager,
                    enabled = state.canInstallManager,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.installingManager) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = scheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = OneTapIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.installingManager) strings.rootAccessManagerInstalling else strings.rootAccessManagerInstall,
                    )
                }
            }
        }
    }
}

@Composable
private fun RootAccessAppRow(
    app: RootAccessAppUi,
    isModule: Boolean,
    state: RootAccessUiState,
    strings: OneTapStrings,
    onToggle: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val busy = state.busyPackage == app.packageName

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isModule) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = OneTapShapesTokens.pill,
                            color = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = strings.rootAccessBadgeXposed,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (app.granted) {
                    Text(
                        text = strings.rootAccessGrantedBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.success,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = scheme.primary,
                    strokeWidth = 2.5.dp,
                )
            } else {
                Switch(
                    checked = app.granted,
                    onCheckedChange = onToggle,
                    enabled = state.canManage,
                )
            }
        }
    }
}

@Composable
private fun Pill(text: String, color: Color) {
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
private fun WarningBanner(text: String) {
    val extended = MaterialTheme.extendedColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = extended.warningContainer,
        contentColor = extended.onWarningContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(14.dp),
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

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

private val previewRootAccess = RootAccessUiState(
    phase = RootAccessUiPhase.READY,
    rootActive = true,
    managerInstalled = true,
    managerVersion = "v3.3.2",
    available = true,
    canManage = true,
    apps = listOf(
        RootAccessAppUi("zrx.zeroxware.originRE", "ZeroXware", 10029, granted = true),
        RootAccessAppUi("com.LiquidVivo", "LiquidVivo", 10154, granted = false),
        RootAccessAppUi("com.zhiliaoapp.musically", "TikTok", 10404, granted = false),
    ),
)

@Preview(name = "Root access · RU · light", showBackground = true, widthDp = 400, heightDp = 900, locale = "ru")
@Composable
private fun RootAccessLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        RootAccessScreen(
            state = previewRootAccess,
            modulePackages = setOf("zrx.zeroxware.originRE", "com.LiquidVivo"),
            actions = OneTapRootActions(),
        )
    }
}
