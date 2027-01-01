package com.onetap.root.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.components.BrandMark
import com.onetap.root.ui.components.OneTapIcons
import com.onetap.root.ui.components.RootStatusBadge
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.AppPreferences
import com.onetap.root.ui.model.HomeUiState
import com.onetap.root.ui.model.OneTapRootActions
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.model.ThemeMode
import com.onetap.root.ui.previews.PreviewData
import com.onetap.root.ui.screens.AboutScreen
import com.onetap.root.ui.screens.HistoryScreen
import com.onetap.root.ui.screens.HomeScreen
import com.onetap.root.ui.screens.ModulesScreen
import com.onetap.root.ui.screens.RootAccessScreen
import com.onetap.root.ui.screens.SettingsScreen
import com.onetap.root.ui.screens.ShizukuSetupScreen
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapRootTheme
import kotlinx.coroutines.launch

/** Top-level destinations of the app. SETUP is a full-screen onboarding wizard without bottom nav. */
private enum class AppDestination { HOME, MODULES, ROOT_ACCESS, HISTORY, SETTINGS, ABOUT, SETUP }

private val NavDestinations = listOf(
    AppDestination.HOME,
    AppDestination.MODULES,
    AppDestination.HISTORY,
    AppDestination.SETTINGS,
    AppDestination.ABOUT,
)

/**
 * Root composable of OneTap Root.
 *
 * Stateless with respect to business logic: it renders [state] and [preferences] and forwards all
 * user intents through [actions]. Only purely presentational state lives here (selected tab,
 * expanded/collapsed log console, snackbar visibility).
 *
 * The host (MainActivity + ViewModel) is expected to:
 * 1. call `enableEdgeToEdge()` before `setContent` (already done in the scaffold MainActivity);
 * 2. collect its state into [HomeUiState] and [AppPreferences];
 * 3. pass [OneTapRootActions] that update the core layer / persisted preferences.
 *
 * @param modifier standard modifier applied to the root [Scaffold].
 */
@Composable
fun OneTapRootApp(
    state: HomeUiState,
    preferences: AppPreferences,
    actions: OneTapRootActions,
    modifier: Modifier = Modifier,
) {
    var destination by rememberSaveable { mutableStateOf(AppDestination.HOME) }
    var logExpanded by rememberSaveable { mutableStateOf(true) }
    var autoSetupHandled by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    // First launch / not-ready Shizuku: open the setup wizard automatically once.
    LaunchedEffect(state.shizuku.status) {
        if (!autoSetupHandled && state.shizuku.needsSetup) {
            autoSetupHandled = true
            destination = AppDestination.SETUP
        }
    }

    OneTapRootTheme(
        themeMode = preferences.themeMode,
        dynamicColor = preferences.dynamicColor,
        language = preferences.language,
    ) {
        val strings = LocalStrings.current
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                OneTapTopBar(
                    destination = destination,
                    runStatus = state.runStatus,
                    onBack = { destination = AppDestination.HOME },
                )
            },
            bottomBar = {
                if (destination != AppDestination.SETUP) {
                    OneTapNavigationBar(
                        current = destination,
                        onSelect = { destination = it },
                    )
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (destination) {
                    AppDestination.HOME -> HomeScreen(
                        state = state,
                        actions = actions,
                        logExpanded = logExpanded,
                        onLogExpandedChange = { logExpanded = it },
                        onOpenSetup = { destination = AppDestination.SETUP },
                        onOpenModules = { destination = AppDestination.MODULES },
                        onCopyLog = { text ->
                            clipboard.setText(AnnotatedString(text))
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(
                                    message = strings.logCopied,
                                    duration = SnackbarDuration.Short,
                                )
                            }
                        },
                    )

                    AppDestination.MODULES -> ModulesScreen(
                        state = state.modules,
                        actions = actions,
                        onOpenHome = { destination = AppDestination.HOME },
                        onOpenRootAccess = { destination = AppDestination.ROOT_ACCESS },
                        modifier = Modifier.fillMaxSize(),
                    )

                    AppDestination.ROOT_ACCESS -> RootAccessScreen(
                        state = state.rootAccess,
                        modulePackages = state.modules.modules.map { it.packageName }.toSet(),
                        actions = actions,
                        modifier = Modifier.fillMaxSize(),
                    )

                    AppDestination.SETUP -> ShizukuSetupScreen(
                        shizuku = state.shizuku,
                        actions = actions,
                        onContinue = { destination = AppDestination.HOME },
                        onBack = { destination = AppDestination.HOME },
                        modifier = Modifier.fillMaxSize(),
                    )

                    AppDestination.HISTORY -> HistoryScreen(
                        history = state.history,
                        onClearHistory = actions.onClearHistory,
                    )

                    AppDestination.SETTINGS -> SettingsScreen(
                        preferences = preferences,
                        onThemeModeChange = actions.onThemeModeChange,
                        onDynamicColorChange = actions.onDynamicColorChange,
                        onLanguageChange = actions.onLanguageChange,
                        onAutoRootOnBootChange = actions.onAutoRootOnBootChange,
                        onSoftRebootAfterRootChange = actions.onSoftRebootAfterRootChange,
                    )

                    AppDestination.ABOUT -> AboutScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OneTapTopBar(
    destination: AppDestination,
    runStatus: RootRunStatus,
    onBack: () -> Unit,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme

    TopAppBar(
        navigationIcon = {
            if (destination == AppDestination.SETUP || destination == AppDestination.ROOT_ACCESS) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = OneTapIcons.ArrowBack,
                        contentDescription = strings.actionCancel,
                    )
                }
            }
        },
        title = {
            if (destination == AppDestination.HOME) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.titleLarge,
                            color = scheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = strings.tagline,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Text(
                    text = when (destination) {
                        AppDestination.MODULES -> strings.navModules
                        AppDestination.ROOT_ACCESS -> strings.rootAccessTitle
                        AppDestination.HISTORY -> strings.navHistory
                        AppDestination.SETTINGS -> strings.navSettings
                        AppDestination.ABOUT -> strings.navAbout
                        AppDestination.SETUP -> strings.shizukuSetupTitle
                        AppDestination.HOME -> strings.appName
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            if (destination == AppDestination.HOME) {
                RootStatusBadge(
                    status = runStatus,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = scheme.background,
            scrolledContainerColor = scheme.surfaceContainer,
            titleContentColor = scheme.onBackground,
            actionIconContentColor = scheme.onSurfaceVariant,
        ),
    )
}

@Composable
private fun OneTapNavigationBar(
    current: AppDestination,
    onSelect: (AppDestination) -> Unit,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme

    NavigationBar(containerColor = scheme.surfaceContainer) {
        NavDestinations.forEach { destination ->
            val label = when (destination) {
                AppDestination.HOME -> strings.navHome
                AppDestination.MODULES -> strings.navModules
                AppDestination.ROOT_ACCESS -> strings.rootAccessTitle
                AppDestination.HISTORY -> strings.navHistory
                AppDestination.SETTINGS -> strings.navSettings
                AppDestination.ABOUT -> strings.navAbout
                AppDestination.SETUP -> strings.shizukuSetupTitle
            }
            val icon: ImageVector = when (destination) {
                AppDestination.HOME -> OneTapIcons.Home
                AppDestination.MODULES -> OneTapIcons.AutoAwesome
                AppDestination.ROOT_ACCESS -> OneTapIcons.Key
                AppDestination.HISTORY -> OneTapIcons.History
                AppDestination.SETTINGS -> OneTapIcons.Settings
                AppDestination.ABOUT -> OneTapIcons.Info
                AppDestination.SETUP -> OneTapIcons.Key
            }
            NavigationBarItem(
                selected = current == destination,
                onClick = { onSelect(destination) },
                icon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                    )
                },
                label = {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = scheme.onSecondaryContainer,
                    selectedTextColor = scheme.onSurface,
                    indicatorColor = scheme.secondaryContainer,
                    unselectedIconColor = scheme.onSurfaceVariant,
                    unselectedTextColor = scheme.onSurfaceVariant,
                ),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// App-level previews (light / dark, RU)
// ---------------------------------------------------------------------------------------------

private val previewActions = OneTapRootActions()

@Preview(name = "App · idle · RU · light", showBackground = true, widthDp = 400, heightDp = 860, locale = "ru")
@Composable
private fun AppIdleLightPreview() {
    OneTapRootApp(
        state = PreviewData.idleState,
        preferences = AppPreferences(
            themeMode = ThemeMode.LIGHT,
            dynamicColor = false,
            language = AppLanguage.RU,
        ),
        actions = previewActions,
    )
}

@Preview(name = "App · success · RU · dark", showBackground = true, widthDp = 400, heightDp = 860, locale = "ru")
@Composable
private fun AppSuccessDarkPreview() {
    OneTapRootApp(
        state = PreviewData.successStateWithPermissive,
        preferences = AppPreferences(
            themeMode = ThemeMode.DARK,
            dynamicColor = false,
            language = AppLanguage.RU,
        ),
        actions = previewActions,
    )
}

@Preview(name = "App · running · EN · dark", showBackground = true, widthDp = 400, heightDp = 860)
@Composable
private fun AppRunningEnglishDarkPreview() {
    OneTapRootApp(
        state = PreviewData.runningState,
        preferences = AppPreferences(
            themeMode = ThemeMode.DARK,
            dynamicColor = false,
            language = AppLanguage.EN,
        ),
        actions = previewActions,
    )
}
