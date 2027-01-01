package com.onetap.root.core.bridge

import com.onetap.root.core.RootViewModel
import com.onetap.root.core.model.AppLanguage as CoreLanguage
import com.onetap.root.core.model.AppSettings
import com.onetap.root.core.model.DeviceInfo as CoreDeviceInfo
import com.onetap.root.core.model.LogLevel as CoreLogLevel
import com.onetap.root.core.model.ModulesPhase as CoreModulesPhase
import com.onetap.root.core.model.ModulesState as CoreModulesState
import com.onetap.root.core.model.RootAccessPhase as CoreRootAccessPhase
import com.onetap.root.core.model.RootAccessState as CoreRootAccessState
import com.onetap.root.core.model.RootStage as CoreStage
import com.onetap.root.core.model.RootStatus
import com.onetap.root.core.model.RootStepState as CoreStepState
import com.onetap.root.core.model.RootUiState
import com.onetap.root.core.model.ShizukuStage as CoreShizukuStage
import com.onetap.root.core.model.ShizukuState as CoreShizukuState
import com.onetap.root.core.model.TargetSpec
import com.onetap.root.core.model.ThemeMode as CoreThemeMode
import com.onetap.root.core.model.VectorState as CoreVectorState
import com.onetap.root.ui.model.AppLanguage as UiLanguage
import com.onetap.root.ui.model.AppPreferences
import com.onetap.root.ui.model.DeviceInfo as UiDeviceInfo
import com.onetap.root.ui.model.HomeUiState
import com.onetap.root.ui.model.LogEntry
import com.onetap.root.ui.model.LogLevel as UiLogLevel
import com.onetap.root.ui.model.ModulesUiPhase
import com.onetap.root.ui.model.ModulesUiState as UiModulesState
import com.onetap.root.ui.model.OneTapRootActions
import com.onetap.root.ui.model.RootAccessAppUi
import com.onetap.root.ui.model.RootAccessUiPhase
import com.onetap.root.ui.model.RootAccessUiState
import com.onetap.root.ui.model.RootOutcome as UiRootOutcome
import com.onetap.root.ui.model.RootResult as UiRootResult
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.model.RootStage as UiStage
import com.onetap.root.ui.model.RootStepState as UiStepState
import com.onetap.root.ui.model.ScopeAppUi
import com.onetap.root.ui.model.SelinuxStatus
import com.onetap.root.ui.model.ShizukuStatus as UiShizukuStatus
import com.onetap.root.ui.model.ShizukuUiState
import com.onetap.root.ui.model.StartBlockedReason
import com.onetap.root.ui.model.StepStatus
import com.onetap.root.ui.model.ThemeMode as UiThemeMode
import com.onetap.root.ui.model.VectorUiState
import com.onetap.root.ui.model.XposedModuleUi

/**
 * Host-facing bridge between the core state ([RootUiState], [RootViewModel]) and the
 * Compose UI contract (`com.onetap.root.ui.model.HomeUiState` / `OneTapRootActions`).
 *
 * The UI package is intentionally independent of the core package; this file lives in the
 * core module and is the only place that knows both models. Typical wiring in `MainActivity`:
 *
 * ```
 * val vm: RootViewModel = viewModel { RootCore.createViewModel(applicationContext) }
 * val coreState by vm.state.collectAsStateWithLifecycle()
 * var dynamicColor by rememberSaveable { mutableStateOf(true) }
 * OneTapRootApp(
 *     state = UiBridge.toHomeUiState(coreState),
 *     preferences = UiBridge.toAppPreferences(coreState.settings, dynamicColor),
 *     actions = UiBridge.actions(vm, onDynamicColorChange = { dynamicColor = it }),
 * )
 * LaunchedEffect(Unit) { vm.refreshDevice() }
 * ```
 *
 * History (`HomeUiState.history`) is not persisted by the core yet: pass it via
 * [toHomeUiState]'s `history` parameter when a history store exists.
 */
object UiBridge {

    // ---------------------------------------------------------------- state mapping

    /** Maps the immutable core state into the UI's [HomeUiState]. */
    fun toHomeUiState(
        state: RootUiState,
        history: List<UiRootResult> = emptyList(),
        target: TargetSpec = TargetSpec.IQOO_NEO_10_PD2425,
    ): HomeUiState {
        val device = state.device?.takeIf { it.isLoaded }?.let { mapDevice(it, target) }
        val supported = device?.supported == true
        val shizuku = mapShizuku(state.shizuku, state.shizukuLoading)
        val blockedReason = when {
            state.isRunning -> StartBlockedReason.NONE
            state.isRootActive -> StartBlockedReason.ROOT_ACTIVE
            state.bootConsumed -> StartBlockedReason.REBOOT_REQUIRED
            !supported -> StartBlockedReason.DEVICE_UNSUPPORTED
            state.shizuku.blocksRoot -> StartBlockedReason.SHIZUKU_REQUIRED
            else -> StartBlockedReason.NONE
        }
        return HomeUiState(
            device = device,
            isDeviceLoading = state.deviceLoading,
            shizuku = shizuku,
            runStatus = mapStatus(state.status),
            steps = state.steps.map { step ->
                UiStepState(
                    stage = toUiStage(step.stage) ?: UiStage.DEVICE_CHECK,
                    status = mapStepState(step.state),
                    detail = step.detail,
                )
            },
            progress = when (state.status) {
                RootStatus.IDLE -> null
                RootStatus.SUCCESS -> 1f
                else -> state.progress
            },
            logs = state.logs.map { LogEntry(text = it.text, level = mapLogLevel(it.level)) },
            result = if (state.resultDismissed) null else mapResult(state),
            canStartRoot = state.canStart && supported && !state.shizuku.blocksRoot,
            startBlockedReason = blockedReason,
            canCancel = state.isRunning,
            history = history,
            modules = mapModules(state.modules, state.isRootActive, state.isRunning),
            rootAccess = mapRootAccess(state.rootAccess, state.isRootActive, state.isRunning),
        )
    }

    /**
     * Maps core settings into the UI's [AppPreferences]. [dynamicColor] and
     * [notificationPermissionGranted] are host-owned runtime facts.
     */
    fun toAppPreferences(
        settings: AppSettings,
        dynamicColor: Boolean = true,
        notificationPermissionGranted: Boolean = true,
    ): AppPreferences =
        AppPreferences(
            themeMode = toUiThemeMode(settings.themeMode),
            dynamicColor = dynamicColor,
            language = toUiLanguage(settings.language),
            autoRootOnBoot = settings.autoRootOnBoot,
            softRebootAfterRoot = settings.softRebootAfterRoot,
            notificationPermissionGranted = notificationPermissionGranted,
        )

    /**
     * Builds [OneTapRootActions] bound to [viewModel]; host callbacks can override defaults.
     *
     * When [onAutoRootOnBootChange] is supplied the host owns applying the toggle (it must call
     * `viewModel.setAutoRootOnBoot` itself); the default binds straight to the ViewModel.
     */
    fun actions(
        viewModel: RootViewModel,
        onClearHistory: () -> Unit = {},
        onDynamicColorChange: (Boolean) -> Unit = {},
        onThemeModeChange: ((UiThemeMode) -> Unit)? = null,
        onLanguageChange: ((UiLanguage) -> Unit)? = null,
        onRequestShizukuPermission: () -> Unit = {},
        onAutoRootOnBootChange: ((Boolean) -> Unit)? = null,
        onSoftRebootAfterRootChange: ((Boolean) -> Unit)? = null,
    ): OneTapRootActions = OneTapRootActions(
        onStartRoot = viewModel::startRoot,
        onCancelRoot = viewModel::cancel,
        onDismissResult = viewModel::dismissResult,
        onRefreshDevice = viewModel::refreshDevice,
        onClearLog = viewModel::clearLogs,
        onClearHistory = onClearHistory,
        onThemeModeChange = onThemeModeChange ?: { viewModel.setThemeMode(toCoreThemeMode(it)) },
        onDynamicColorChange = onDynamicColorChange,
        onLanguageChange = onLanguageChange ?: { viewModel.setLanguage(toCoreLanguage(it)) },
        onAutoRootOnBootChange = onAutoRootOnBootChange ?: viewModel::setAutoRootOnBoot,
        onSoftRebootAfterRootChange = onSoftRebootAfterRootChange ?: viewModel::setSoftRebootAfterRoot,
        onRequestShizukuPermission = onRequestShizukuPermission,
        onRefreshShizuku = viewModel::refreshShizuku,
        onRefreshModules = viewModel::refreshModules,
        onConnectModules = viewModel::connectModules,
        onSetModuleEnabled = viewModel::setModuleEnabled,
        onSetModuleScopes = viewModel::setModuleScopes,
        onRebootAndroid = viewModel::rebootAndroid,
        onRefreshRootAccess = viewModel::refreshRootAccess,
        onSetAppRootAccess = viewModel::setAppRootAccess,
        onInstallKsuManager = viewModel::installKernelSuManager,
    )

    // ---------------------------------------------------------------- enum conversions

    /** Core pipeline stage → UI stage; null for IDLE/DONE/FAILED (not steps in the UI). */
    fun toUiStage(stage: CoreStage): UiStage? = when (stage) {
        CoreStage.DEVICE_CHECK -> UiStage.DEVICE_CHECK
        CoreStage.CALIBRATION -> UiStage.KERNEL_CALIBRATION
        CoreStage.UAF_CHAIN -> UiStage.UAF_CHAIN
        CoreStage.VENDOR_GATE -> UiStage.VENDOR_GATE
        CoreStage.LOAD_KERNELSU -> UiStage.KERNELSU_LOAD
        CoreStage.VERIFY -> UiStage.ROOT_VERIFY
        CoreStage.IDLE, CoreStage.DONE, CoreStage.FAILED -> null
    }

    fun mapStatus(status: RootStatus): RootRunStatus = when (status) {
        RootStatus.IDLE -> RootRunStatus.IDLE
        RootStatus.RUNNING -> RootRunStatus.RUNNING
        RootStatus.SUCCESS -> RootRunStatus.SUCCESS
        RootStatus.ERROR -> RootRunStatus.FAILURE
    }

    fun mapStepState(state: CoreStepState): StepStatus = when (state) {
        CoreStepState.PENDING -> StepStatus.PENDING
        CoreStepState.RUNNING -> StepStatus.ACTIVE
        CoreStepState.DONE -> StepStatus.DONE
        CoreStepState.FAILED -> StepStatus.FAILED
        CoreStepState.SKIPPED -> StepStatus.SKIPPED
    }

    fun mapLogLevel(level: CoreLogLevel): UiLogLevel = when (level) {
        CoreLogLevel.DEBUG -> UiLogLevel.INFO
        CoreLogLevel.INFO -> UiLogLevel.INFO
        CoreLogLevel.WARN -> UiLogLevel.WARNING
        CoreLogLevel.ERROR -> UiLogLevel.ERROR
        CoreLogLevel.SUCCESS -> UiLogLevel.SUCCESS
    }

    fun toCoreThemeMode(mode: UiThemeMode): CoreThemeMode = when (mode) {
        UiThemeMode.SYSTEM -> CoreThemeMode.SYSTEM
        UiThemeMode.LIGHT -> CoreThemeMode.LIGHT
        UiThemeMode.DARK -> CoreThemeMode.DARK
    }

    fun toUiThemeMode(mode: CoreThemeMode): UiThemeMode = when (mode) {
        CoreThemeMode.SYSTEM -> UiThemeMode.SYSTEM
        CoreThemeMode.LIGHT -> UiThemeMode.LIGHT
        CoreThemeMode.DARK -> UiThemeMode.DARK
    }

    fun toCoreLanguage(language: UiLanguage): CoreLanguage = when (language) {
        UiLanguage.RU -> CoreLanguage.RU
        UiLanguage.EN -> CoreLanguage.EN
    }

    /** Core language → UI language; SYSTEM follows the locale, ZH falls back to EN. */
    fun toUiLanguage(language: CoreLanguage): UiLanguage = when (language) {
        CoreLanguage.RU -> UiLanguage.RU
        CoreLanguage.EN -> UiLanguage.EN
        CoreLanguage.ZH -> UiLanguage.EN
        CoreLanguage.SYSTEM -> UiLanguage.fromLocale()
    }

    // ---------------------------------------------------------------- internals

    fun mapShizuku(state: CoreShizukuState, loading: Boolean = false): ShizukuUiState {
        val status = when {
            loading && state.stage != CoreShizukuStage.READY -> UiShizukuStatus.CHECKING
            else -> when (state.stage) {
                CoreShizukuStage.UNKNOWN, CoreShizukuStage.CHECKING -> UiShizukuStatus.CHECKING
                CoreShizukuStage.NOT_INSTALLED -> UiShizukuStatus.NOT_INSTALLED
                CoreShizukuStage.NOT_RUNNING -> UiShizukuStatus.NOT_RUNNING
                CoreShizukuStage.NO_PERMISSION -> UiShizukuStatus.NO_PERMISSION
                CoreShizukuStage.READY -> UiShizukuStatus.READY
                CoreShizukuStage.UNSUPPORTED -> UiShizukuStatus.UNSUPPORTED
            }
        }
        return ShizukuUiState(
            status = status,
            installed = state.installed,
            binderAlive = state.binderAlive,
            permissionGranted = state.permissionGranted,
            version = state.version,
        )
    }

    private fun mapModules(state: CoreModulesState, rootActive: Boolean, running: Boolean): UiModulesState {
        val phase = when (state.phase) {
            CoreModulesPhase.IDLE -> ModulesUiPhase.IDLE
            CoreModulesPhase.LOADING -> ModulesUiPhase.LOADING
            CoreModulesPhase.READY -> ModulesUiPhase.READY
            CoreModulesPhase.APPLYING -> ModulesUiPhase.APPLYING
            CoreModulesPhase.DONE -> ModulesUiPhase.DONE
            CoreModulesPhase.ERROR -> ModulesUiPhase.ERROR
        }
        val vectorReady = state.vectorAvailable == true
        val canConnect = rootActive && !running && vectorReady &&
            state.modules.isNotEmpty() && !state.isBusy
        // Soft reboot only needs root: it is also how the user starts a not-yet-running Vector daemon.
        val canReboot = rootActive && !running && !state.isBusy
        val vectorState = when (state.vectorState) {
            CoreVectorState.UNKNOWN -> VectorUiState.UNKNOWN
            CoreVectorState.READY -> VectorUiState.READY
            CoreVectorState.CLI_MISSING -> VectorUiState.CLI_MISSING
            CoreVectorState.DAEMON_NOT_RUNNING -> VectorUiState.DAEMON_NOT_RUNNING
        }
        return UiModulesState(
            phase = phase,
            modules = state.modules.map { module ->
                XposedModuleUi(
                    packageName = module.packageName,
                    displayName = module.displayName,
                    requestedScopes = module.requestedScopes,
                    assignedScopes = module.assignedScopes.orEmpty(),
                    enabledInVector = module.enabledInVector,
                    staticScope = module.staticScope,
                )
            },
            vectorAvailable = state.vectorAvailable,
            vectorState = vectorState,
            vectorVersion = state.vectorVersion,
            availableScopes = state.availableScopes.map { app ->
                ScopeAppUi(
                    packageName = app.packageName,
                    label = app.label,
                    installed = app.installed,
                )
            },
            rootActive = rootActive,
            canConnect = canConnect,
            canReboot = canReboot,
            appliedModules = state.appliedModules,
            addedScopes = state.addedScopes,
            rebootRequested = state.rebootRequested,
            pendingReboot = state.pendingReboot,
            busyPackage = state.busyPackage,
            rebooting = state.rebooting,
            error = state.error,
            lastActionError = state.lastActionError,
        )
    }

    private fun mapRootAccess(
        state: CoreRootAccessState,
        rootActive: Boolean,
        running: Boolean,
    ): RootAccessUiState {
        val phase = when (state.phase) {
            CoreRootAccessPhase.IDLE -> RootAccessUiPhase.IDLE
            CoreRootAccessPhase.LOADING -> RootAccessUiPhase.LOADING
            CoreRootAccessPhase.READY -> RootAccessUiPhase.READY
            CoreRootAccessPhase.APPLYING -> RootAccessUiPhase.APPLYING
            CoreRootAccessPhase.ERROR -> RootAccessUiPhase.ERROR
        }
        val busy = state.isBusy || running
        return RootAccessUiState(
            phase = phase,
            apps = state.apps.map { app ->
                RootAccessAppUi(
                    packageName = app.packageName,
                    label = app.label,
                    uid = app.uid,
                    granted = app.granted,
                )
            },
            managerInstalled = state.managerInstalled,
            managerVersion = state.managerVersion,
            available = state.available,
            busyPackage = state.busyPackage,
            installingManager = state.installingManager,
            error = state.error,
            rootActive = rootActive,
            canManage = rootActive && state.available && !busy,
            canInstallManager = rootActive && !state.managerInstalled && !busy,
        )
    }

    private fun mapDevice(device: CoreDeviceInfo, target: TargetSpec): UiDeviceInfo = UiDeviceInfo(
        model = device.marketName.ifBlank { device.model }.ifBlank { device.device }.ifBlank { "Unknown" },
        manufacturer = device.manufacturer.takeIf { it.isNotBlank() },
        deviceCode = device.device.takeIf { it.isNotBlank() },
        androidRelease = device.androidRelease.takeIf { it.isNotBlank() },
        sdkInt = device.sdk.takeIf { it > 0 },
        buildDisplay = device.buildDisplay.takeIf { it.isNotBlank() },
        kernelVersion = device.kernelRelease.takeIf { it.isNotBlank() },
        selinux = when {
            !device.selinuxKnown -> SelinuxStatus.UNKNOWN
            device.selinuxEnforcing -> SelinuxStatus.ENFORCING
            else -> SelinuxStatus.PERMISSIVE
        },
        supported = target.matchesManufacturer(device) && target.matchesModel(device) && target.matchesKernel(device),
    )

    private fun mapResult(state: RootUiState): UiRootResult? {
        val timestamp = state.logs.lastOrNull()?.time ?: 0L
        return when (state.status) {
            RootStatus.SUCCESS -> UiRootResult(
                outcome = UiRootOutcome.SUCCESS,
                timestampMillis = timestamp,
            )
            RootStatus.ERROR -> UiRootResult(
                outcome = UiRootOutcome.FAILURE,
                // title/message stay null so the UI renders its own localized copy;
                // the English diagnostic lives in the log and in RootUiState.error.
                failedStage = state.error?.stage?.let { toUiStage(it) },
                timestampMillis = timestamp,
            )
            RootStatus.IDLE, RootStatus.RUNNING -> null
        }
    }
}
