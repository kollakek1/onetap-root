package com.onetap.root.core.bridge

import com.onetap.root.core.RootViewModel
import com.onetap.root.core.data.FakeDeviceInfoProvider
import com.onetap.root.core.data.InMemorySettingsStore
import com.onetap.root.core.engine.RootEngine
import com.onetap.root.core.engine.RootRunResult
import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.AppSettings
import com.onetap.root.core.model.DeviceInfo
import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.LogLine
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.RootStatus
import com.onetap.root.core.model.RootSteps
import com.onetap.root.core.model.RootUiState
import com.onetap.root.core.model.ShizukuStage
import com.onetap.root.core.model.ShizukuState
import com.onetap.root.core.model.TargetSpec
import com.onetap.root.core.model.ThemeMode
import com.onetap.root.ui.model.AppLanguage as UiLanguage
import com.onetap.root.ui.model.LogLevel as UiLogLevel
import com.onetap.root.ui.model.RootOutcome as UiRootOutcome
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.model.RootStage as UiStage
import com.onetap.root.ui.model.SelinuxStatus
import com.onetap.root.ui.model.ShizukuStatus as UiShizukuStatus
import com.onetap.root.ui.model.StartBlockedReason
import com.onetap.root.ui.model.StepStatus
import com.onetap.root.ui.model.ThemeMode as UiThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiBridgeTest {

    private fun supportedDevice(rootActive: Boolean = false) = DeviceInfo(
        manufacturer = "vivo",
        model = "V2425A",
        device = "PD2425",
        androidRelease = "17",
        sdk = 37,
        kernelRelease = TargetSpec.KERNEL_PD2425_17_2_15_3,
        buildFingerprint = "fp",
        selinuxEnforcing = true,
        rootActive = rootActive,
        marketName = "iQOO Neo10",
        buildDisplay = "PD2425_A_17.2.15.3.W10",
    )

    @Test
    fun `idle state maps to pending steps and blocks start until a supported device is loaded`() {
        val empty = UiBridge.toHomeUiState(RootUiState())
        assertNull(empty.device)
        assertEquals(RootRunStatus.IDLE, empty.runStatus)
        assertEquals(6, empty.steps.size)
        assertTrue(empty.steps.all { it.status == StepStatus.PENDING })
        assertNull(empty.progress)
        assertTrue(empty.logs.isEmpty())
        assertNull(empty.result)
        assertFalse(empty.canStartRoot)
        assertEquals(StartBlockedReason.DEVICE_UNSUPPORTED, empty.startBlockedReason)
        assertFalse(empty.canCancel)

        val ready = UiBridge.toHomeUiState(RootUiState(device = supportedDevice()))
        val device = ready.device!!
        assertEquals("iQOO Neo10", device.model)
        assertEquals("vivo", device.manufacturer)
        assertEquals("PD2425", device.deviceCode)
        assertEquals("17", device.androidRelease)
        assertEquals(37, device.sdkInt)
        assertEquals("PD2425_A_17.2.15.3.W10", device.buildDisplay)
        assertEquals(TargetSpec.KERNEL_PD2425_17_2_15_3, device.kernelVersion)
        assertEquals(SelinuxStatus.ENFORCING, device.selinux)
        assertEquals(true, device.supported)
        assertTrue(ready.canStartRoot)
        assertEquals(StartBlockedReason.NONE, ready.startBlockedReason)

        val unsupported = UiBridge.toHomeUiState(
            RootUiState(device = supportedDevice().copy(model = "V2500A", device = "PD2500", marketName = "iQOO Neo11")),
        )
        assertEquals(false, unsupported.device!!.supported)
        assertFalse(unsupported.canStartRoot)
        assertEquals(StartBlockedReason.DEVICE_UNSUPPORTED, unsupported.startBlockedReason)
    }

    @Test
    fun `running state maps stage steps progress logs and cancel capability`() {
        val state = RootUiState(
            status = RootStatus.RUNNING,
            stage = RootStage.VENDOR_GATE,
            steps = RootSteps.forStage(RootStage.VENDOR_GATE, "opening gate"),
            progress = 0.72f,
            logs = listOf(
                LogLine(1000L, LogLevel.DEBUG, "d"),
                LogLine(1001L, LogLevel.INFO, "i"),
                LogLine(1002L, LogLevel.WARN, "w"),
                LogLine(1003L, LogLevel.ERROR, "e"),
                LogLine(1004L, LogLevel.SUCCESS, "s"),
            ),
            device = supportedDevice(),
        )
        val ui = UiBridge.toHomeUiState(state)
        assertEquals(RootRunStatus.RUNNING, ui.runStatus)
        assertEquals(
            listOf(
                StepStatus.DONE, StepStatus.DONE, StepStatus.DONE,
                StepStatus.ACTIVE, StepStatus.PENDING, StepStatus.PENDING,
            ),
            ui.steps.map { it.status },
        )
        assertEquals(
            listOf(
                UiStage.DEVICE_CHECK, UiStage.KERNEL_CALIBRATION, UiStage.UAF_CHAIN,
                UiStage.VENDOR_GATE, UiStage.KERNELSU_LOAD, UiStage.ROOT_VERIFY,
            ),
            ui.steps.map { it.stage },
        )
        assertEquals("opening gate", ui.steps[3].detail)
        assertEquals(0.72f, ui.progress)
        assertEquals(
            listOf(UiLogLevel.INFO, UiLogLevel.INFO, UiLogLevel.WARNING, UiLogLevel.ERROR, UiLogLevel.SUCCESS),
            ui.logs.map { it.level },
        )
        assertEquals(listOf("d", "i", "w", "e", "s"), ui.logs.map { it.text })
        assertNull(ui.result)
        assertFalse(ui.canStartRoot)
        assertTrue(ui.canCancel)
        assertEquals(UiStage.VENDOR_GATE, ui.currentStage)
        assertEquals(3, ui.activeStepIndex)
    }

    @Test
    fun `failure after gate maps to FAILURE with failed stage and reboot reason`() {
        val state = RootUiState(
            status = RootStatus.ERROR,
            stage = RootStage.FAILED,
            steps = RootSteps.forFailure(RootStage.VENDOR_GATE, "gate closed"),
            progress = 0.705f,
            logs = listOf(LogLine(4242L, LogLevel.ERROR, "gate closed")),
            device = supportedDevice(),
            error = RootError(RootErrorCode.GATE_FAILED, "gate closed", RootStage.VENDOR_GATE, retryable = false),
            bootConsumed = true,
        )
        val ui = UiBridge.toHomeUiState(state)
        assertEquals(RootRunStatus.FAILURE, ui.runStatus)
        assertEquals(0.705f, ui.progress)
        assertEquals(
            listOf(
                StepStatus.DONE, StepStatus.DONE, StepStatus.DONE,
                StepStatus.FAILED, StepStatus.PENDING, StepStatus.PENDING,
            ),
            ui.steps.map { it.status },
        )
        val result = ui.result!!
        assertEquals(UiRootOutcome.FAILURE, result.outcome)
        assertEquals(UiStage.VENDOR_GATE, result.failedStage)
        assertEquals(4242L, result.timestampMillis)
        assertNull(result.title)
        assertNull(result.message)
        assertFalse(ui.canStartRoot)
        assertEquals(StartBlockedReason.REBOOT_REQUIRED, ui.startBlockedReason)
        assertFalse(ui.canCancel)

        // Dismissing the result card hides it without changing the run status.
        val dismissed = UiBridge.toHomeUiState(state.copy(resultDismissed = true))
        assertNull(dismissed.result)
        assertEquals(RootRunStatus.FAILURE, dismissed.runStatus)
    }

    @Test
    fun `success maps to SUCCESS with done steps root active reason and full progress`() {
        val state = RootUiState(
            status = RootStatus.SUCCESS,
            stage = RootStage.DONE,
            steps = RootSteps.forStage(RootStage.DONE),
            progress = 1f,
            logs = listOf(LogLine(777L, LogLevel.SUCCESS, "STAGE_OK")),
            device = supportedDevice(rootActive = true),
            bootConsumed = true,
        )
        val ui = UiBridge.toHomeUiState(state)
        assertEquals(RootRunStatus.SUCCESS, ui.runStatus)
        assertEquals(1f, ui.progress)
        assertTrue(ui.steps.all { it.status == StepStatus.DONE })
        assertEquals(UiRootOutcome.SUCCESS, ui.result!!.outcome)
        assertNull(ui.result!!.failedStage)
        assertEquals(777L, ui.result!!.timestampMillis)
        assertFalse(ui.canStartRoot)
        assertEquals(StartBlockedReason.ROOT_ACTIVE, ui.startBlockedReason)
    }

    @Test
    fun `retryable failure keeps start enabled and maps the failed calibration step`() {
        val state = RootUiState(
            status = RootStatus.ERROR,
            stage = RootStage.FAILED,
            steps = RootSteps.forFailure(RootStage.CALIBRATION, "probe failed"),
            progress = 0.13f,
            device = supportedDevice(),
            error = RootError(RootErrorCode.PROBE_FAILED, "probe failed", RootStage.CALIBRATION, retryable = true),
            bootConsumed = false,
        )
        val ui = UiBridge.toHomeUiState(state)
        assertEquals(RootRunStatus.FAILURE, ui.runStatus)
        assertTrue(ui.canStartRoot)
        assertEquals(StartBlockedReason.NONE, ui.startBlockedReason)
        assertTrue(ui.canStart) // FAILURE + canStartRoot -> retry allowed
        assertEquals(UiStage.KERNEL_CALIBRATION, ui.result!!.failedStage)
        assertEquals(StepStatus.FAILED, ui.steps[1].status)
    }

    @Test
    fun `preferences and enum conversions handle system and zh languages`() {
        val prefs = UiBridge.toAppPreferences(AppSettings(ThemeMode.DARK, AppLanguage.EN), dynamicColor = false)
        assertEquals(UiThemeMode.DARK, prefs.themeMode)
        assertEquals(UiLanguage.EN, prefs.language)
        assertFalse(prefs.dynamicColor)

        assertEquals(UiLanguage.RU, UiBridge.toUiLanguage(AppLanguage.RU))
        assertEquals(UiLanguage.EN, UiBridge.toUiLanguage(AppLanguage.ZH))
        assertEquals(UiLanguage.fromLocale(), UiBridge.toUiLanguage(AppLanguage.SYSTEM))
        assertEquals(AppLanguage.RU, UiBridge.toCoreLanguage(UiLanguage.RU))
        assertEquals(AppLanguage.EN, UiBridge.toCoreLanguage(UiLanguage.EN))

        UiThemeMode.entries.forEach { uiMode ->
            assertEquals(uiMode, UiBridge.toUiThemeMode(UiBridge.toCoreThemeMode(uiMode)))
        }
        assertNull(UiBridge.toUiStage(RootStage.DONE))
        assertNull(UiBridge.toUiStage(RootStage.IDLE))
        assertEquals(UiStage.KERNELSU_LOAD, UiBridge.toUiStage(RootStage.LOAD_KERNELSU))
        assertEquals(UiStage.ROOT_VERIFY, UiBridge.toUiStage(RootStage.VERIFY))
    }

    @Test
    fun `preferences map automation flags and notification permission with safe defaults`() {
        val defaults = UiBridge.toAppPreferences(AppSettings())
        assertFalse(defaults.autoRootOnBoot)
        assertFalse(defaults.softRebootAfterRoot)
        assertTrue(defaults.notificationPermissionGranted)
        assertTrue(defaults.dynamicColor)

        val prefs = UiBridge.toAppPreferences(
            AppSettings(
                themeMode = ThemeMode.DARK,
                language = AppLanguage.EN,
                autoRootOnBoot = true,
                softRebootAfterRoot = true,
            ),
            dynamicColor = false,
            notificationPermissionGranted = false,
        )
        assertEquals(UiThemeMode.DARK, prefs.themeMode)
        assertEquals(UiLanguage.EN, prefs.language)
        assertFalse(prefs.dynamicColor)
        assertTrue(prefs.autoRootOnBoot)
        assertTrue(prefs.softRebootAfterRoot)
        assertFalse(prefs.notificationPermissionGranted)

        // Source compatibility: the old 2-argument call still compiles and defaults to granted.
        val legacy = UiBridge.toAppPreferences(AppSettings(autoRootOnBoot = true), false)
        assertTrue(legacy.autoRootOnBoot)
        assertFalse(legacy.softRebootAfterRoot)
        assertTrue(legacy.notificationPermissionGranted)
    }

    @Test
    fun `actions bind view model methods and host callbacks`() {
        val store = InMemorySettingsStore()
        val provider = FakeDeviceInfoProvider()
        val engine = RootEngine { onEvent ->
            RootRunResult.Failure(
                RootError(RootErrorCode.SHIZUKU_UNAVAILABLE, "no shizuku", RootStage.IDLE, retryable = true),
                bootConsumed = false,
            )
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = RootViewModel(engine, provider, store, scope) { 1_000L }

        var historyCleared = false
        var dynamicColor = true
        val actions = UiBridge.actions(
            viewModel = vm,
            onClearHistory = { historyCleared = true },
            onDynamicColorChange = { dynamicColor = it },
        )

        actions.onRefreshDevice()
        assertNotNull(UiBridge.toHomeUiState(vm.state.value).device)

        actions.onStartRoot()
        assertEquals(RootStatus.ERROR, vm.state.value.status)
        val failed = UiBridge.toHomeUiState(vm.state.value)
        assertEquals(RootRunStatus.FAILURE, failed.runStatus)
        assertNotNull(failed.result)
        assertNull(failed.result!!.failedStage) // failure before any pipeline step

        actions.onDismissResult()
        assertNull(UiBridge.toHomeUiState(vm.state.value).result)

        actions.onClearLog()
        assertTrue(vm.state.value.logs.isEmpty())

        actions.onThemeModeChange(UiThemeMode.DARK)
        actions.onLanguageChange(UiLanguage.RU)
        val prefs = UiBridge.toAppPreferences(vm.state.value.settings, dynamicColor)
        assertEquals(UiThemeMode.DARK, prefs.themeMode)
        assertEquals(UiLanguage.RU, prefs.language)
        assertEquals(ThemeMode.DARK, store.load().themeMode)
        assertEquals(AppLanguage.RU, store.load().language)

        actions.onDynamicColorChange(false)
        assertFalse(dynamicColor)
        actions.onClearHistory()
        assertTrue(historyCleared)
        actions.onCancelRoot() // no-op when idle, must not throw

        // Automation toggles are bound to the ViewModel and persist via the settings store.
        actions.onAutoRootOnBootChange(true)
        actions.onSoftRebootAfterRootChange(true)
        assertTrue(vm.state.value.settings.autoRootOnBoot)
        assertTrue(vm.state.value.settings.softRebootAfterRoot)
        assertTrue(store.load().autoRootOnBoot)
        assertTrue(store.load().softRebootAfterRoot)
        val withAutomation = UiBridge.toAppPreferences(vm.state.value.settings, dynamicColor)
        assertTrue(withAutomation.autoRootOnBoot)
        assertTrue(withAutomation.softRebootAfterRoot)
    }

    @Test
    fun `actions allow the host to own the auto root toggle callback`() {
        val store = InMemorySettingsStore()
        val vm = RootViewModel(
            RootEngine { RootRunResult.Failure(RootError(RootErrorCode.UNKNOWN, "x"), false) },
            FakeDeviceInfoProvider(),
            store,
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        ) { 1_000L }
        var hooked: Boolean? = null
        val actions = UiBridge.actions(
            viewModel = vm,
            onAutoRootOnBootChange = { enabled ->
                hooked = enabled
                vm.setAutoRootOnBoot(enabled)
            },
            onSoftRebootAfterRootChange = { vm.setSoftRebootAfterRoot(it) },
        )
        actions.onAutoRootOnBootChange(true)
        assertEquals(true, hooked)
        assertTrue(store.load().autoRootOnBoot)
        actions.onSoftRebootAfterRootChange(true)
        assertTrue(store.load().softRebootAfterRoot)
    }

    @Test
    fun `shizuku readiness maps to setup state and blocks start when not ready`() {
        val notRunning = RootUiState(
            device = supportedDevice(),
            shizuku = ShizukuState(
                stage = ShizukuStage.NOT_RUNNING,
                installed = true,
                binderAlive = false,
                permissionGranted = false,
            ),
        )
        val blocked = UiBridge.toHomeUiState(notRunning)
        assertEquals(UiShizukuStatus.NOT_RUNNING, blocked.shizuku.status)
        assertFalse(blocked.shizuku.isReady)
        assertTrue(blocked.shizuku.needsSetup)
        assertFalse(blocked.canStartRoot)
        assertEquals(StartBlockedReason.SHIZUKU_REQUIRED, blocked.startBlockedReason)

        val readyState = RootUiState(
            device = supportedDevice(),
            shizuku = ShizukuState(
                stage = ShizukuStage.READY,
                installed = true,
                binderAlive = true,
                permissionGranted = true,
                version = 13,
            ),
        )
        val ready = UiBridge.toHomeUiState(readyState)
        assertEquals(UiShizukuStatus.READY, ready.shizuku.status)
        assertTrue(ready.shizuku.isReady)
        assertEquals(13, ready.shizuku.version)
        assertTrue(ready.canStartRoot)
        assertEquals(StartBlockedReason.NONE, ready.startBlockedReason)

        val unknown = UiBridge.toHomeUiState(RootUiState(device = supportedDevice()))
        assertEquals(UiShizukuStatus.CHECKING, unknown.shizuku.status)
        assertFalse(unknown.shizuku.needsSetup)
        assertTrue(unknown.canStartRoot)
    }

    @Test
    fun `modules state maps to UI and gates connect on root and vector`() {
        val module = com.onetap.root.core.model.XposedModule(
            packageName = "io.github.doctor1911.originhooks",
            displayName = "OriginHooks",
            requestedScopes = listOf("android", "com.android.systemui", "com.vivo.aod"),
            enabledInVector = true,
            assignedScopes = listOf("android", "com.android.systemui", "com.extra"),
        )
        val ready = RootUiState(
            device = supportedDevice(rootActive = true),
            modules = com.onetap.root.core.model.ModulesState(
                phase = com.onetap.root.core.model.ModulesPhase.READY,
                modules = listOf(module),
                vectorAvailable = true,
            ),
        )
        val mapped = UiBridge.toHomeUiState(ready).modules
        assertEquals(com.onetap.root.ui.model.ModulesUiPhase.READY, mapped.phase)
        assertTrue(mapped.canConnect)
        assertTrue(mapped.rootActive)
        assertEquals(true, mapped.vectorAvailable)
        val row = mapped.modules.single()
        assertEquals("OriginHooks", row.displayName)
        assertEquals(3, row.scopeCount)
        assertEquals(3, row.assignedScopeCount)
        assertEquals(listOf("com.vivo.aod"), row.missingRequestedScopes)
        assertEquals(true, row.enabledInVector)
        assertEquals(module.requestedScopes, row.requestedScopes)
        assertEquals(module.assignedScopes, row.assignedScopes)

        val noRoot = ready.copy(
            device = supportedDevice(rootActive = false),
            modules = ready.modules.copy(vectorAvailable = null),
        )
        assertFalse(UiBridge.toHomeUiState(noRoot).modules.canConnect)
        assertFalse(UiBridge.toHomeUiState(noRoot).modules.rootActive)

        val applying = ready.copy(
            modules = ready.modules.copy(phase = com.onetap.root.core.model.ModulesPhase.APPLYING),
        )
        assertFalse(UiBridge.toHomeUiState(applying).modules.canConnect)
        assertEquals(com.onetap.root.ui.model.ModulesUiPhase.APPLYING, UiBridge.toHomeUiState(applying).modules.phase)

        val noVector = ready.copy(modules = ready.modules.copy(vectorAvailable = false))
        assertFalse(UiBridge.toHomeUiState(noVector).modules.canConnect)
    }
}
