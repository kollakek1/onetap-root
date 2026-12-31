package com.onetap.root.ui.previews

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.DeviceInfo
import com.onetap.root.ui.model.HomeUiState
import com.onetap.root.ui.model.LogEntry
import com.onetap.root.ui.model.LogLevel
import com.onetap.root.ui.model.RootOutcome
import com.onetap.root.ui.model.RootResult
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.model.RootStage
import com.onetap.root.ui.model.RootStepState
import com.onetap.root.ui.model.SelinuxStatus
import com.onetap.root.ui.model.StepStatus
import com.onetap.root.ui.model.ThemeMode
import com.onetap.root.ui.theme.OneTapRootTheme

/**
 * Deterministic preview wrapper: forces light/dark mode, disables dynamic color (so previews
 * always show the brand fallback palette), selects the language and paints the M3 background.
 */
@Composable
fun OneTapPreview(
    darkTheme: Boolean,
    language: AppLanguage = AppLanguage.RU,
    content: @Composable () -> Unit,
) {
    OneTapRootTheme(
        themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT,
        dynamicColor = false,
        language = language,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            content()
        }
    }
}

/** Realistic sample data for `@Preview` functions only. Never used at runtime. */
object PreviewData {

    private fun steps(
        vararg statuses: Pair<StepStatus, Long?>,
    ): List<RootStepState> = RootStage.ordered.mapIndexed { index, stage ->
        val pair = statuses.getOrNull(index)
        RootStepState(
            stage = stage,
            status = pair?.first ?: StepStatus.PENDING,
            durationMillis = pair?.second,
        )
    }

    val device = DeviceInfo(
        model = "iQOO Neo10",
        manufacturer = "iQOO",
        deviceCode = "V2425A (PD2425)",
        androidRelease = "17",
        sdkInt = 37,
        buildDisplay = "PD2425_A_17.2.15.3.W10",
        kernelVersion = "6.1.172-android14-11-maybe-dirty",
        selinux = SelinuxStatus.ENFORCING,
        supported = true,
    )

    val unsupportedDevice = DeviceInfo(
        model = "vivo X100 Pro",
        manufacturer = "vivo",
        deviceCode = "V2324A",
        androidRelease = "16",
        sdkInt = 36,
        buildDisplay = "PD2324_A_16.1.9.1.W10",
        kernelVersion = "6.1.75-android14-11-g1234abcd",
        selinux = SelinuxStatus.ENFORCING,
        supported = false,
    )

    val startingLogs = listOf(
        LogEntry("stage 1/6 · device check", LogLevel.INFO),
        LogEntry("model: iQOO Neo10 (PD2425) · build PD2425_A_17.2.15.3.W10", LogLevel.INFO),
        LogEntry("kernel: 6.1.172-android14-11-maybe-dirty", LogLevel.INFO),
        LogEntry("selinux: Enforcing", LogLevel.INFO),
        LogEntry("device is supported", LogLevel.SUCCESS),
        LogEntry("stage 2/6 · kernel calibration", LogLevel.INFO),
        LogEntry("resolving kallsyms offsets…", LogLevel.INFO),
        LogEntry("stage 3/6 · UAF chain", LogLevel.INFO),
        LogEntry("$ /data/local/tmp/onetap --stage=uaf", LogLevel.COMMAND),
        LogEntry("opening /dev/wacom0", LogLevel.INFO),
    )

    val fullLogs = startingLogs + listOf(
        LogEntry("wacom UAF triggered, reclaiming object", LogLevel.SUCCESS),
        LogEntry("stage 4/6 · opening vendor gate", LogLevel.INFO),
        LogEntry("setenforce 0 → selinux: Permissive", LogLevel.SUCCESS),
        LogEntry("stage 5/6 · loading KernelSU", LogLevel.INFO),
        LogEntry("$ insmod kernelsu.ko", LogLevel.COMMAND),
        LogEntry("kernelsu: loaded (temporary)", LogLevel.SUCCESS),
        LogEntry("stage 6/6 · root check", LogLevel.INFO),
        LogEntry("$ su -c id", LogLevel.COMMAND),
        LogEntry("uid=0(root) gid=0(root) context=u:r:su:s0", LogLevel.SUCCESS),
        LogEntry("root obtained until reboot", LogLevel.SUCCESS),
    )

    val failureLogs = startingLogs.take(8) + listOf(
        LogEntry("wacom device not found: /dev/wacom0", LogLevel.ERROR),
        LogEntry("aborting: UAF chain failed", LogLevel.ERROR),
    )

    val idleState = HomeUiState(
        device = device,
        runStatus = RootRunStatus.IDLE,
    )

    val runningState = HomeUiState(
        device = device,
        runStatus = RootRunStatus.RUNNING,
        steps = steps(
            StepStatus.DONE to 1_240L,
            StepStatus.DONE to 2_830L,
            StepStatus.ACTIVE to null,
        ),
        logs = startingLogs,
        canCancel = true,
    )

    val successState = HomeUiState(
        device = device,
        runStatus = RootRunStatus.SUCCESS,
        steps = steps(
            StepStatus.DONE to 1_240L,
            StepStatus.DONE to 2_830L,
            StepStatus.DONE to 4_510L,
            StepStatus.DONE to 1_980L,
            StepStatus.DONE to 3_650L,
            StepStatus.DONE to 4_210L,
        ),
        logs = fullLogs,
        result = RootResult(
            outcome = RootOutcome.SUCCESS,
            durationMillis = 18_420L,
            timestampMillis = 1_797_000_000_000L,
            ksuVersion = "v1.0.1",
        ),
    )

    val successStateWithPermissive = successState.copy(
        device = device.copy(selinux = SelinuxStatus.PERMISSIVE),
    )

    val failureState = HomeUiState(
        device = device,
        runStatus = RootRunStatus.FAILURE,
        steps = steps(
            StepStatus.DONE to 1_240L,
            StepStatus.DONE to 2_830L,
            StepStatus.FAILED to 4_120L,
        ),
        logs = failureLogs,
        result = RootResult(
            outcome = RootOutcome.FAILURE,
            failedStage = RootStage.UAF_CHAIN,
            durationMillis = 8_190L,
            timestampMillis = 1_797_000_000_000L,
        ),
    )

    val history = listOf(
        RootResult(
            outcome = RootOutcome.SUCCESS,
            durationMillis = 18_420L,
            timestampMillis = 1_797_000_000_000L,
            ksuVersion = "v1.0.1",
        ),
        RootResult(
            outcome = RootOutcome.FAILURE,
            failedStage = RootStage.UAF_CHAIN,
            durationMillis = 8_190L,
            timestampMillis = 1_796_900_000_000L,
        ),
        RootResult(
            outcome = RootOutcome.CANCELLED,
            durationMillis = 3_200L,
            timestampMillis = 1_796_800_000_000L,
        ),
    )
}
