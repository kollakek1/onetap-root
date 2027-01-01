package com.onetap.root.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.components.ConfirmRootDialog
import com.onetap.root.ui.components.DeviceCard
import com.onetap.root.ui.components.LogConsole
import com.onetap.root.ui.components.ModulesCard
import com.onetap.root.ui.components.OneTapIcons
import com.onetap.root.ui.components.OneTapRootButton
import com.onetap.root.ui.components.OneTapRootButtonTone
import com.onetap.root.ui.components.ResultCard
import com.onetap.root.ui.components.RootProgressTimeline
import com.onetap.root.ui.components.ShizukuCard
import com.onetap.root.ui.components.WarningCard
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.HomeUiState
import com.onetap.root.ui.model.OneTapRootActions
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.model.RootStage
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.previews.PreviewData
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.text.OneTapStrings
import com.onetap.root.ui.theme.OneTapSpacing

/**
 * Home dashboard: the whole one-tap flow lives on this single screen.
 *
 * Order: device snapshot → safety warning → hero action → result (when finished) → progress
 * timeline → collapsible log console. Purely state-driven: every value comes from [state] and
 * every event leaves through [actions].
 *
 * @param logExpanded hoisted expand/collapse state of the log console so it survives tab changes.
 * @param onCopyLog called with the plain-text log when the user taps "Copy".
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    actions: OneTapRootActions,
    modifier: Modifier = Modifier,
    logExpanded: Boolean = true,
    onLogExpandedChange: (Boolean) -> Unit = {},
    onOpenSetup: () -> Unit = {},
    onOpenModules: () -> Unit = {},
    onCopyLog: (String) -> Unit = {},
) {
    val strings = LocalStrings.current
    var showConfirmDialog by rememberSaveable { mutableStateOf(false) }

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
            DeviceCard(
                device = state.device,
                isLoading = state.isDeviceLoading,
                onRefresh = actions.onRefreshDevice,
            )

            ShizukuCard(
                shizuku = state.shizuku,
                onOpenSetup = onOpenSetup,
                onRequestPermission = actions.onRequestShizukuPermission,
            )

            WarningCard(
                title = strings.warningTitle,
                messages = listOf(
                    strings.warningReboot,
                    strings.warningBootloader,
                    strings.warningData,
                ),
            )

            HeroSection(
                state = state,
                strings = strings,
                onHeroClick = { if (state.canStart) showConfirmDialog = true },
                onCancelClick = actions.onCancelRoot,
            )

            val result = state.result
            if (result != null && !state.isRunning) {
                ResultCard(
                    result = result,
                    onDismiss = actions.onDismissResult,
                )
            }

            ModulesCard(
                modules = state.modules,
                onConnect = actions.onConnectModules,
                onRefresh = actions.onRefreshModules,
                onOpenModules = onOpenModules,
            )

            RootProgressTimeline(state = state)

            LogConsole(
                entries = state.logs,
                expanded = logExpanded,
                onExpandedChange = onLogExpandedChange,
                onCopy = {
                    onCopyLog(state.logs.joinToString(separator = "\n") { it.text })
                },
                onClear = actions.onClearLog,
            )
        }
    }

    if (showConfirmDialog) {
        ConfirmRootDialog(
            deviceName = state.device?.model,
            onConfirm = {
                showConfirmDialog = false
                actions.onStartRoot()
            },
            onDismiss = { showConfirmDialog = false },
        )
    }
}

/**
 * Maps [HomeUiState.runStatus] onto the single hero action:
 * Idle → "One Tap Root"; Running → spinner + current stage + optional Stop; Success → locked
 * green "Root is active"; Failure → "Try again"; Cancelled → idle-labelled start.
 */
@Composable
private fun HeroSection(
    state: HomeUiState,
    strings: OneTapStrings,
    onHeroClick: () -> Unit,
    onCancelClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state.runStatus) {
            RootRunStatus.RUNNING -> {
                val stage = state.currentStage
                val stageLine = if (stage != null) {
                    strings.heroStepOf(
                        step = stage.stepNumber,
                        total = RootStage.COUNT,
                        stageTitle = strings.stageTitle(stage),
                    )
                } else {
                    strings.heroRunningSupport
                }
                OneTapRootButton(
                    text = strings.heroRunning,
                    supportingText = stageLine,
                    loadingText = strings.heroRunning,
                    loadingSupportingText = stageLine,
                    isLoading = true,
                    enabled = false,
                    onClick = onHeroClick,
                )
                if (state.canCancel) {
                    Spacer(Modifier.size(4.dp))
                    TextButton(onClick = onCancelClick) {
                        Icon(
                            imageVector = OneTapIcons.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.actionStop)
                    }
                }
            }

            RootRunStatus.SUCCESS -> {
                OneTapRootButton(
                    text = strings.heroSuccess,
                    supportingText = strings.heroSuccessSupport,
                    icon = OneTapIcons.CheckCircle,
                    enabled = false,
                    tone = OneTapRootButtonTone.SUCCESS,
                    onClick = {},
                )
            }

            RootRunStatus.FAILURE -> {
                OneTapRootButton(
                    text = strings.heroRetry,
                    supportingText = if (state.canStartRoot) {
                        strings.heroRetrySupport
                    } else {
                        strings.heroBlockedSupport(state.startBlockedReason)
                    },
                    icon = OneTapIcons.Restart,
                    enabled = state.canStart,
                    onClick = onHeroClick,
                )
            }

            RootRunStatus.CANCELLED -> {
                OneTapRootButton(
                    text = strings.heroStart,
                    supportingText = if (state.canStartRoot) {
                        strings.heroCancelledSupport
                    } else {
                        strings.heroBlockedSupport(state.startBlockedReason)
                    },
                    icon = OneTapIcons.Bolt,
                    enabled = state.canStart,
                    onClick = onHeroClick,
                )
            }

            RootRunStatus.IDLE -> {
                OneTapRootButton(
                    text = strings.heroStart,
                    supportingText = if (state.canStartRoot) {
                        strings.heroStartSupport
                    } else {
                        strings.heroBlockedSupport(state.startBlockedReason)
                    },
                    icon = OneTapIcons.Bolt,
                    enabled = state.canStart,
                    onClick = onHeroClick,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

@Preview(name = "Home · idle · RU · light", showBackground = true, widthDp = 400, heightDp = 1100, locale = "ru")
@Composable
private fun HomeIdleLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        HomeScreen(state = PreviewData.idleState, actions = OneTapRootActions())
    }
}

@Preview(name = "Home · idle · RU · dark", showBackground = true, widthDp = 400, heightDp = 1100, locale = "ru")
@Composable
private fun HomeIdleDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        HomeScreen(state = PreviewData.idleState, actions = OneTapRootActions())
    }
}

@Preview(name = "Home · running · RU · light", showBackground = true, widthDp = 400, heightDp = 1250, locale = "ru")
@Composable
private fun HomeRunningLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        HomeScreen(state = PreviewData.runningState, actions = OneTapRootActions())
    }
}

@Preview(name = "Home · success · RU · dark", showBackground = true, widthDp = 400, heightDp = 1350, locale = "ru")
@Composable
private fun HomeSuccessDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        HomeScreen(state = PreviewData.successStateWithPermissive, actions = OneTapRootActions())
    }
}

@Preview(name = "Home · failure · EN · light", showBackground = true, widthDp = 400, heightDp = 1400)
@Composable
private fun HomeFailureEnglishPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.EN) {
        HomeScreen(state = PreviewData.failureState, actions = OneTapRootActions())
    }
}

@Preview(name = "Home · failure · RU · dark", showBackground = true, widthDp = 400, heightDp = 1400, locale = "ru")
@Composable
private fun HomeFailureDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        HomeScreen(state = PreviewData.failureState, actions = OneTapRootActions())
    }
}
