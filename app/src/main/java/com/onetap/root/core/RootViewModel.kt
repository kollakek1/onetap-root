package com.onetap.root.core

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.onetap.root.core.auto.AutoRootRuntime
import com.onetap.root.core.data.DeviceInfoProvider
import com.onetap.root.core.data.InMemorySettingsStore
import com.onetap.root.core.data.ReadyShizukuStatusProvider
import com.onetap.root.core.data.RootSessionStore
import com.onetap.root.core.data.SettingsStore
import com.onetap.root.core.data.ShizukuStatusProvider
import com.onetap.root.core.engine.RootEngine
import com.onetap.root.core.engine.RootEvent
import com.onetap.root.core.engine.RootRunResult
import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.AppSettings
import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.LogLine
import com.onetap.root.core.model.ModulesPhase
import com.onetap.root.core.model.ModulesState
import com.onetap.root.core.model.RootAccessApp
import com.onetap.root.core.model.RootAccessPhase
import com.onetap.root.core.model.RootAccessState
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.RootStatus
import com.onetap.root.core.model.RootSteps
import com.onetap.root.core.model.RootUiState
import com.onetap.root.core.model.ShizukuStage
import com.onetap.root.core.model.ShizukuState
import com.onetap.root.core.model.ThemeMode
import com.onetap.root.core.modules.ModuleActionResult
import com.onetap.root.core.modules.RootGrantController
import com.onetap.root.core.modules.XposedModuleController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state holder of the single root screen (no Compose dependencies).
 *
 * Exposes one immutable [state] (`StateFlow<RootUiState>`) and a small imperative API:
 * [refreshDevice], [startRoot], [cancel], [reset], [setThemeMode], [setLanguage].
 *
 * Threading / lifetime:
 * - All work runs in [viewModelScope] (or an injected test scope via the internal constructor);
 *   no `GlobalScope`, no work in `init` — the UI calls [refreshDevice] from its first frame
 *   (`LaunchedEffect(Unit) { viewModel.refreshDevice() }`).
 * - [cancel] stops the engine coroutine. Before the chain is launched this only aborts
 *   read-only work; after [RootUiState.bootConsumed] the detached exploit chain keeps running
 *   and the UI tells the user to reboot.
 * - State changes are atomic (`MutableStateFlow.update { it.copy(...) }`).
 */
class RootViewModel internal constructor(
    private val engine: RootEngine,
    private val deviceInfoProvider: DeviceInfoProvider,
    private val settingsStore: SettingsStore,
    private val scopeOverride: CoroutineScope?,
    private val shizukuStatusProvider: ShizukuStatusProvider = ReadyShizukuStatusProvider,
    private val moduleController: XposedModuleController? = null,
    private val rootSessionStore: RootSessionStore? = null,
    private val rootGrantController: RootGrantController? = null,
    private val clock: () -> Long,
) : ViewModel() {

    /** Production constructor: uses [viewModelScope] and the system clock. */
    constructor(
        engine: RootEngine,
        deviceInfoProvider: DeviceInfoProvider,
        settingsStore: SettingsStore = InMemorySettingsStore(),
        moduleController: XposedModuleController? = null,
        rootSessionStore: RootSessionStore? = null,
        rootGrantController: RootGrantController? = null,
    ) : this(
        engine,
        deviceInfoProvider,
        settingsStore,
        null,
        ReadyShizukuStatusProvider,
        moduleController,
        rootSessionStore,
        rootGrantController,
        System::currentTimeMillis,
    )

    private val scope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private val _state = MutableStateFlow(RootUiState(settings = settingsStore.load()))

    /** Single source of truth for the root screen. */
    val state: StateFlow<RootUiState> = _state.asStateFlow()

    private var runJob: Job? = null
    private var refreshJob: Job? = null
    private var shizukuJob: Job? = null
    private var runToken: Long = 0
    private var modulesRefreshJob: Job? = null
    private var modulesConnectJob: Job? = null
    private var modulesActionJob: Job? = null
    private var autoRebootJob: Job? = null
    private var modulesToken: Long = 0
    private var rootAccessJob: Job? = null
    private var rootAccessActionJob: Job? = null
    private var rootAccessToken: Long = 0

    /**
     * Re-reads the device snapshot (properties, kernel, SELinux, root state) in the
     * background. Call on first composition and after returning from background.
     */
    fun refreshDevice() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            _state.update { it.copy(deviceLoading = true) }
            val info = try {
                deviceInfoProvider.load()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
            _state.update { st ->
                // Temporary root lives until the kernel reboots, so a root session already
                // observed in this process or marked for the current boot_id must never be
                // downgraded by a transient probe failure.
                val bootId = rootSessionStore?.readBootId()
                val markedForBoot = rootSessionStore?.isMarkedForBoot(bootId) == true
                val rootActive = info?.rootActive == true || st.isRootActive || markedForBoot
                val device = (info ?: st.device)?.copy(rootActive = rootActive)
                st.copy(device = device, deviceLoading = false)
            }
            // Rescan modules and app root grants after the device snapshot is up to date so the
            // managers know whether root is active and can reach Vector/KernelSU.
            refreshModules()
            refreshRootAccess()
        }
    }

    /**
     * Re-checks Shizuku availability (installed / binder alive / permission granted).
     * Drives the onboarding checklist, the Home status card and the launch-button gate.
     */
    fun refreshShizuku() {
        shizukuJob?.cancel()
        shizukuJob = scope.launch {
            _state.update { st ->
                if (st.shizuku.stage == ShizukuStage.UNKNOWN) {
                    st.copy(
                        shizuku = st.shizuku.copy(stage = ShizukuStage.CHECKING),
                        shizukuLoading = true,
                    )
                } else {
                    // Keep the last known stage while refreshing to avoid UI flicker during polling.
                    st.copy(shizukuLoading = true)
                }
            }
            val result = try {
                shizukuStatusProvider.check()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ShizukuState(stage = ShizukuStage.UNKNOWN, checkedAtMillis = clock())
            }
            _state.update { it.copy(shizuku = result, shizukuLoading = false) }
        }
    }

    /**
     * Starts the one-tap pipeline. No-op when already running, already rooted, or when this
     * boot was already consumed by a previous attempt (a warning is logged in those cases).
     */
    fun startRoot() {
        val snapshot = _state.value
        if (snapshot.isRunning) return
        if (AutoRootRuntime.isRunning) {
            // The boot foreground service is already running the pipeline in this process.
            appendLog(LogLevel.WARN, "Auto root is already running in the background; wait for it to finish.")
            return
        }
        if (snapshot.isRootActive) {
            appendLog(LogLevel.INFO, "Root session is already active; nothing to do.")
            return
        }
        if (snapshot.bootConsumed) {
            appendLog(LogLevel.WARN, "This boot was already used for an attempt; reboot before retrying.")
            return
        }
        if (snapshot.shizuku.blocksRoot) {
            appendLog(LogLevel.WARN, "Shizuku is not ready (${snapshot.shizuku.stage}); complete Shizuku setup first.")
            return
        }
        val token = ++runToken
        runJob?.cancel()
        runJob = null
        val startedAt = clock()
        _state.update { st ->
            st.copy(
                status = RootStatus.RUNNING,
                stage = RootStage.IDLE,
                steps = RootSteps.initial(),
                progress = 0f,
                slide = null,
                error = null,
                bootConsumed = false,
                resultDismissed = false,
                logs = listOf(LogLine(startedAt, LogLevel.INFO, "Starting one-tap root…")),
            )
        }
        runJob = scope.launch {
            try {
                val result = engine.run { event -> if (token == runToken) handleEvent(event) }
                if (token == runToken) handleResult(result)
            } catch (e: CancellationException) {
                // cancel()/reset()/a new startRoot() already reset the state for this token.
                throw e
            } catch (t: Throwable) {
                if (token == runToken) handleUnexpected(t)
            }
        }
    }

    /**
     * Cancels the running pipeline. Safe before boot consumption (read-only work is aborted,
     * the run returns to IDLE and can be started again). After boot consumption the detached
     * exploit chain is NOT killed; the state returns to IDLE with `bootConsumed == true`,
     * which disables restart until the device is rebooted.
     */
    fun cancel() {
        val job = runJob
        if (job == null && _state.value.status != RootStatus.RUNNING) return
        runToken++
        runJob = null
        job?.cancel()
        val consumed = _state.value.bootConsumed
        _state.update {
            it.copy(
                status = RootStatus.IDLE,
                stage = RootStage.IDLE,
                steps = RootSteps.initial(),
                progress = 0f,
                error = null,
            )
        }
        appendLog(
            LogLevel.WARN,
            if (consumed) {
                "Cancelled by user. The exploit chain was already launched and may still be running — " +
                    "do NOT retry or kill processes; reboot the device."
            } else {
                "Cancelled by user. Nothing was written to the kernel; safe to retry."
            },
        )
    }

    /**
     * Resets the run state to IDLE (cancelling any active run) and clears logs, error, slide
     * and the in-memory `bootConsumed` flag. Device info and settings are kept.
     */
    fun reset() {
        runToken++
        runJob?.cancel()
        runJob = null
        refreshJob?.cancel()
        refreshJob = null
        modulesRefreshJob?.cancel()
        modulesRefreshJob = null
        modulesConnectJob?.cancel()
        modulesConnectJob = null
        modulesActionJob?.cancel()
        modulesActionJob = null
        autoRebootJob?.cancel()
        autoRebootJob = null
        modulesToken++
        rootAccessJob?.cancel()
        rootAccessJob = null
        rootAccessActionJob?.cancel()
        rootAccessActionJob = null
        rootAccessToken++
        _state.update { st ->
            st.copy(
                status = RootStatus.IDLE,
                stage = RootStage.IDLE,
                steps = RootSteps.initial(),
                progress = 0f,
                slide = null,
                error = null,
                bootConsumed = false,
                logs = emptyList(),
                deviceLoading = false,
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }

    fun setLanguage(language: AppLanguage) = updateSettings { it.copy(language = language) }

    /** Persists the "Auto root after reboot" toggle (opt-in, default off). */
    fun setAutoRootOnBoot(enabled: Boolean) = updateSettings { it.copy(autoRootOnBoot = enabled) }

    /** Persists the "Soft reboot after root" toggle (opt-in, default off). */
    fun setSoftRebootAfterRoot(enabled: Boolean) = updateSettings { it.copy(softRebootAfterRoot = enabled) }

    /** Hides the result card for the current finished run (state itself is kept). */
    fun dismissResult() {
        _state.update { it.copy(resultDismissed = true) }
    }

    /** Clears the log console without touching the run state. */
    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }

    /**
     * Rescans installed Xposed modules. Without an active root session only the installed list
     * is refreshed (Vector state is unknown until `su` works); with root active the Vector
     * enable flags and assigned scopes are read as well.
     */
    fun refreshModules() {
        val controller = moduleController ?: return
        if (_state.value.modules.isBusy) return
        modulesRefreshJob?.cancel()
        val token = modulesToken
        modulesRefreshJob = scope.launch {
            val rootActive = _state.value.isRootActive
            _state.update { st ->
                st.copy(modules = st.modules.copy(phase = ModulesPhase.LOADING, error = null, lastActionError = null))
            }
            val scan = try {
                controller.scan(rootActive)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (token == modulesToken) {
                    val message = "Module scan failed: ${t.message ?: t.javaClass.simpleName}"
                    _state.update { st ->
                        st.copy(modules = st.modules.copy(phase = ModulesPhase.ERROR, error = message))
                    }
                }
                return@launch
            }
            if (token != modulesToken) return@launch
            _state.update { st ->
                st.copy(
                    modules = ModulesState(
                        phase = ModulesPhase.READY,
                        modules = scan.modules,
                        vectorAvailable = scan.vectorAvailable,
                        vectorVersion = scan.vectorVersion,
                        availableScopes = scan.availableScopes,
                        // Keep soft-reboot flags: a rescan triggered right after success must
                        // not wipe "soft reboot requested" set by the automatic post-root reboot.
                        rebootRequested = st.modules.rebootRequested,
                        pendingReboot = st.modules.pendingReboot,
                        rebooting = st.modules.rebooting,
                    ),
                )
            }
        }
    }

    /**
     * Enables or disables one module in Vector. Requires an active root session and a reachable
     * Vector CLI; the result is written to the log and reflected in [ModulesState.modules].
     */
    fun setModuleEnabled(packageName: String, enabled: Boolean) {
        val controller = moduleController ?: return
        val snapshot = _state.value
        if (!snapshot.isRootActive) {
            appendLog(LogLevel.WARN, "Root is not active: run One Tap Root before changing Vector modules.")
            return
        }
        if (snapshot.modules.vectorAvailable != true) {
            appendLog(LogLevel.WARN, "Vector is not available; cannot change $packageName.")
            return
        }
        if (snapshot.modules.isBusy) return
        modulesRefreshJob?.cancel()
        modulesConnectJob?.cancel()
        val token = ++modulesToken
        _state.update { st ->
            st.copy(
                modules = st.modules.copy(
                    busyPackage = packageName,
                    lastActionError = null,
                    error = null,
                    phase = ModulesPhase.READY,
                ),
            )
        }
        modulesActionJob = scope.launch {
            val result = try {
                controller.setModuleEnabled(packageName, enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ModuleActionResult(false, t.message ?: t.javaClass.simpleName)
            }
            if (token != modulesToken) return@launch
            if (result.success) {
                appendLog(LogLevel.INFO, "${if (enabled) "Enabled" else "Disabled"} $packageName in Vector")
                _state.update { st ->
                    st.copy(
                        modules = st.modules.copy(
                            busyPackage = null,
                            pendingReboot = true,
                            lastActionError = null,
                            modules = st.modules.modules.map { module ->
                                if (module.packageName == packageName) module.copy(enabledInVector = enabled) else module
                            },
                        ),
                    )
                }
            } else {
                val message = result.message?.takeIf { it.isNotBlank() } ?: "Vector command failed"
                appendLog(LogLevel.WARN, "Failed to change $packageName: $message")
                _state.update { st ->
                    st.copy(modules = st.modules.copy(busyPackage = null, lastActionError = message))
                }
            }
        }
    }

    /**
     * Overwrites the Vector scope list of one module with exactly [scopes]. An empty list clears
     * the scope; a static-scope module only accepts the packages it claims.
     */
    fun setModuleScopes(packageName: String, scopes: List<String>) {
        val controller = moduleController ?: return
        val snapshot = _state.value
        if (!snapshot.isRootActive) {
            appendLog(LogLevel.WARN, "Root is not active: run One Tap Root before editing scopes.")
            return
        }
        if (snapshot.modules.vectorAvailable != true) {
            appendLog(LogLevel.WARN, "Vector is not available; cannot edit scope of $packageName.")
            return
        }
        if (snapshot.modules.isBusy) return
        val desired = scopes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        modulesRefreshJob?.cancel()
        modulesConnectJob?.cancel()
        val token = ++modulesToken
        _state.update { st ->
            st.copy(
                modules = st.modules.copy(
                    busyPackage = packageName,
                    lastActionError = null,
                    error = null,
                    phase = ModulesPhase.READY,
                ),
            )
        }
        modulesActionJob = scope.launch {
            val result = try {
                controller.setModuleScopes(packageName, desired)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ModuleActionResult(false, t.message ?: t.javaClass.simpleName)
            }
            if (token != modulesToken) return@launch
            if (result.success) {
                appendLog(LogLevel.INFO, "Scope saved for $packageName (${desired.size} apps)")
                _state.update { st ->
                    st.copy(
                        modules = st.modules.copy(
                            busyPackage = null,
                            pendingReboot = true,
                            lastActionError = null,
                            modules = st.modules.modules.map { module ->
                                if (module.packageName == packageName) {
                                    module.copy(assignedScopes = desired)
                                } else {
                                    module
                                }
                            },
                        ),
                    )
                }
            } else {
                val message = result.message?.takeIf { it.isNotBlank() } ?: "Vector command failed"
                appendLog(LogLevel.WARN, "Failed to save scope of $packageName: $message")
                _state.update { st ->
                    st.copy(modules = st.modules.copy(busyPackage = null, lastActionError = message))
                }
            }
        }
    }

    /** Requests a clean userspace soft reboot (stale Vector/Zygisk daemons are killed first). */
    fun rebootAndroid() {
        val controller = moduleController ?: return
        val snapshot = _state.value
        if (!snapshot.isRootActive) {
            appendLog(LogLevel.WARN, "Root is not active: soft reboot from OneTap requires an active root session.")
            return
        }
        if (snapshot.modules.isBusy) return
        modulesRefreshJob?.cancel()
        val token = ++modulesToken
        appendLog(LogLevel.INFO, "Requesting clean soft reboot…")
        _state.update { st ->
            st.copy(
                modules = st.modules.copy(
                    rebooting = true,
                    lastActionError = null,
                    rebootRequested = false,
                ),
            )
        }
        modulesActionJob = scope.launch {
            val requested = try {
                controller.softReboot()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (token != modulesToken) return@launch
            _state.update { st ->
                st.copy(
                    modules = st.modules.copy(
                        rebooting = false,
                        rebootRequested = requested,
                        pendingReboot = if (requested) false else st.modules.pendingReboot,
                        lastActionError = if (requested) null else "Soft reboot command failed",
                    ),
                )
            }
            appendLog(
                if (requested) LogLevel.SUCCESS else LogLevel.WARN,
                if (requested) "Soft reboot requested (root is preserved)" else "Soft reboot failed",
            )
        }
    }

    /**
     * Rescans installed apps and their KernelSU root grants. Without active root only the app list
     * and manager installation state are reported; with root the helper snapshot fills grants.
     */
    fun refreshRootAccess() {
        val controller = rootGrantController ?: return
        if (_state.value.rootAccess.isBusy) return
        rootAccessJob?.cancel()
        val token = rootAccessToken
        rootAccessJob = scope.launch {
            val rootActive = _state.value.isRootActive
            _state.update { st ->
                st.copy(rootAccess = st.rootAccess.copy(phase = RootAccessPhase.LOADING, error = null))
            }
            val scan = try {
                controller.scan(rootActive)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (token == rootAccessToken) {
                    _state.update { st ->
                        st.copy(
                            rootAccess = st.rootAccess.copy(
                                phase = RootAccessPhase.ERROR,
                                error = "Root access scan failed: ${t.message ?: t.javaClass.simpleName}",
                            ),
                        )
                    }
                }
                return@launch
            }
            if (token != rootAccessToken) return@launch
            _state.update { st ->
                st.copy(
                    rootAccess = RootAccessState(
                        phase = RootAccessPhase.READY,
                        apps = scan.apps,
                        managerInstalled = scan.managerInstalled,
                        managerVersion = scan.managerVersion,
                        available = scan.available,
                        error = scan.error,
                    ),
                )
            }
        }
    }

    /** Grants or revokes KernelSU root for one installed app. */
    fun setAppRootAccess(packageName: String, uid: Int, granted: Boolean) {
        val controller = rootGrantController ?: return
        val snapshot = _state.value
        if (!snapshot.isRootActive) {
            appendLog(LogLevel.WARN, "Root is not active: run One Tap Root before changing app root grants.")
            return
        }
        if (snapshot.rootAccess.isBusy) return
        rootAccessJob?.cancel()
        val token = ++rootAccessToken
        _state.update { st ->
            st.copy(rootAccess = st.rootAccess.copy(busyPackage = packageName, error = null))
        }
        rootAccessActionJob = scope.launch {
            val result = try {
                controller.setGranted(packageName, uid, granted)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ModuleActionResult(false, t.message ?: t.javaClass.simpleName)
            }
            if (token != rootAccessToken) return@launch
            if (result.success) {
                appendLog(LogLevel.INFO, "${if (granted) "Granted root to" else "Revoked root from"} $packageName")
                _state.update { st ->
                    st.copy(
                        rootAccess = st.rootAccess.copy(
                            busyPackage = null,
                            error = null,
                            apps = st.rootAccess.apps.map { app ->
                                if (app.uid == uid) app.copy(granted = granted) else app
                            },
                        ),
                    )
                }
            } else {
                val message = result.message?.takeIf { it.isNotBlank() } ?: "KernelSU rejected the change"
                appendLog(LogLevel.WARN, "Root access change failed for $packageName: $message")
                _state.update { st ->
                    st.copy(rootAccess = st.rootAccess.copy(busyPackage = null, error = message))
                }
            }
        }
    }

    /** Installs the bundled official KernelSU Manager APK so the kernel can crown it. */
    fun installKernelSuManager() {
        val controller = rootGrantController ?: return
        val snapshot = _state.value
        if (!snapshot.isRootActive) {
            appendLog(LogLevel.WARN, "Root is not active: run One Tap Root before installing KernelSU Manager.")
            return
        }
        if (snapshot.rootAccess.isBusy) return
        rootAccessJob?.cancel()
        val token = ++rootAccessToken
        appendLog(LogLevel.INFO, "Installing bundled KernelSU Manager…")
        _state.update { st ->
            st.copy(rootAccess = st.rootAccess.copy(installingManager = true, error = null))
        }
        rootAccessActionJob = scope.launch {
            val result = try {
                controller.installManager()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ModuleActionResult(false, t.message ?: t.javaClass.simpleName)
            }
            if (token != rootAccessToken) return@launch
            if (result.success) {
                appendLog(LogLevel.SUCCESS, "KernelSU Manager installed")
                _state.update { st -> st.copy(rootAccess = st.rootAccess.copy(installingManager = false)) }
                refreshRootAccess()
            } else {
                val message = result.message?.takeIf { it.isNotBlank() } ?: "KernelSU Manager install failed"
                appendLog(LogLevel.WARN, "KernelSU Manager install failed: $message")
                _state.update { st ->
                    st.copy(rootAccess = st.rootAccess.copy(installingManager = false, error = message))
                }
            }
        }
    }

    /**
     * One-tap "connect modules to system": enables every installed module in Vector, adds the
     * scopes it requests, grants KernelSU root to module apps, and requests a clean userspace soft
     * reboot (root + `ro.*` props survive). Feature switches inside the modules are never touched.
     */
    fun connectModules() {
        val controller = moduleController ?: return
        val snapshot = _state.value
        if (!snapshot.isRootActive) {
            appendLog(LogLevel.WARN, "Root is not active: run One Tap Root before connecting Xposed modules.")
            return
        }
        if (snapshot.modules.isBusy) return
        if (snapshot.modules.modules.isEmpty()) {
            appendLog(LogLevel.WARN, "No supported Xposed modules installed.")
            return
        }
        modulesRefreshJob?.cancel()
        modulesConnectJob?.cancel()
        val token = ++modulesToken
        appendLog(LogLevel.INFO, "Connecting Xposed modules to system (Vector enable + scopes + app root + clean soft reboot)…")
        _state.update { st ->
            st.copy(
                modules = st.modules.copy(
                    phase = ModulesPhase.APPLYING,
                    error = null,
                    lastActionError = null,
                    appliedModules = 0,
                    addedScopes = 0,
                    rebootRequested = false,
                ),
            )
        }
        modulesConnectJob = scope.launch {
            try {
                val result = controller.connect(softReboot = false) { level, text -> appendLog(level, text) }
                if (token != modulesToken) return@launch
                val failures = result.failures.toMutableList()
                val modulePackages = _state.value.modules.modules.map { it.packageName }
                val grantController = rootGrantController
                if (grantController != null && modulePackages.isNotEmpty()) {
                    val granted = try {
                        grantController.grantPackages(modulePackages) { level, text -> appendLog(level, text) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        appendLog(LogLevel.WARN, "Root grant step failed: ${t.message ?: t.javaClass.simpleName}")
                        emptyList()
                    }
                    if (granted.isNotEmpty()) {
                        appendLog(LogLevel.INFO, "Root access granted to ${granted.size} module app(s)")
                    }
                }
                var rebootRequested = false
                if (result.appliedModules > 0) {
                    appendLog(LogLevel.INFO, "Clean soft reboot to inject modules into system processes…")
                    rebootRequested = try {
                        controller.softReboot()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        appendLog(LogLevel.WARN, "Soft reboot failed: ${t.message ?: t.javaClass.simpleName}")
                        false
                    }
                    if (rebootRequested) {
                        appendLog(LogLevel.SUCCESS, "Soft reboot requested (temporary root is preserved)")
                    } else {
                        failures.add("Soft reboot failed")
                        appendLog(LogLevel.WARN, "Soft reboot failed")
                    }
                }
                if (token != modulesToken) return@launch
                failures.forEach { appendLog(LogLevel.WARN, it) }
                _state.update { st ->
                    st.copy(
                        modules = st.modules.copy(
                            phase = if (failures.isEmpty()) ModulesPhase.DONE else ModulesPhase.ERROR,
                            appliedModules = result.appliedModules,
                            addedScopes = result.addedScopes,
                            rebootRequested = rebootRequested,
                            pendingReboot = result.appliedModules > 0 && !rebootRequested,
                            error = failures.takeIf { it.isNotEmpty() }?.joinToString("; "),
                        ),
                    )
                }
                appendLog(
                    if (failures.isEmpty()) LogLevel.SUCCESS else LogLevel.WARN,
                    "Modules connected: ${result.appliedModules}, scopes added: ${result.addedScopes}" +
                        if (rebootRequested) ", soft reboot requested" else "",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (token == modulesToken) {
                    val message = "Module setup failed: ${t.message ?: t.javaClass.simpleName}"
                    appendLog(LogLevel.ERROR, message)
                    _state.update { st ->
                        st.copy(modules = st.modules.copy(phase = ModulesPhase.ERROR, error = message))
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- internals

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = _state.value.settings
        val updated = transform(current)
        if (updated == current) return
        settingsStore.save(updated)
        _state.update { it.copy(settings = updated) }
    }

    private fun handleEvent(event: RootEvent) {
        when (event) {
            is RootEvent.Stage -> _state.update { st ->
                val steps = when (event.stage) {
                    RootStage.DONE -> RootSteps.forStage(RootStage.DONE, event.detail, st.steps)
                    RootStage.FAILED -> st.steps // failed step is resolved from the error in handleResult
                    else -> RootSteps.forStage(event.stage, event.detail, st.steps)
                }
                val base = RootSteps.progressFor(event.stage)
                val progress = when {
                    event.stage == RootStage.FAILED -> st.progress
                    base != null -> maxOf(st.progress, base)
                    else -> st.progress
                }
                st.copy(stage = event.stage, steps = steps, progress = progress)
            }
            is RootEvent.Progress -> _state.update { st ->
                st.copy(progress = maxOf(st.progress, event.fraction.coerceIn(0f, 1f)))
            }
            is RootEvent.Log -> appendLog(event.level, event.text)
            is RootEvent.Slide -> _state.update { it.copy(slide = event.slide) }
            RootEvent.BootConsumed -> _state.update { it.copy(bootConsumed = true) }
        }
    }

    private fun handleResult(result: RootRunResult) {
        runJob = null
        when (result) {
            is RootRunResult.Success -> {
                val idLine = result.rootIdOutput.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
                _state.update { st ->
                    st.copy(
                        status = RootStatus.SUCCESS,
                        stage = RootStage.DONE,
                        steps = RootSteps.forStage(RootStage.DONE, previous = st.steps),
                        progress = 1f,
                        error = null,
                        bootConsumed = true,
                        resultDismissed = false,
                        slide = result.slide ?: st.slide,
                        device = st.device?.copy(rootActive = true, selinuxEnforcing = result.selinuxEnforcing),
                    )
                }
                appendLog(
                    LogLevel.SUCCESS,
                    "Root active (temporary until reboot)" + if (idLine != null) ": $idLine" else "",
                )
                rootSessionStore?.readBootId()?.let { rootSessionStore.markRootActive(it) }
                refreshDevice()
                // Optional opt-in: immediately soft-reboot Android userspace so KernelSU module
                // scripts, AOD, Vector and Xposed modules are picked up (root survives).
                requestSoftRebootAfterRoot()
            }
            is RootRunResult.Failure -> {
                val error = result.error
                _state.update { st ->
                    val steps = if (error.stage.isPipelineStep) {
                        RootSteps.forFailure(error.stage, error.message, st.steps)
                    } else {
                        st.steps
                    }
                    st.copy(
                        status = RootStatus.ERROR,
                        stage = RootStage.FAILED,
                        steps = steps,
                        error = error,
                        bootConsumed = result.bootConsumed || st.bootConsumed,
                        resultDismissed = false,
                    )
                }
                if (error.code == RootErrorCode.ALREADY_ROOTED || error.code == RootErrorCode.ALREADY_ATTEMPTED) {
                    refreshDevice()
                }
            }
        }
    }

    /**
     * Opt-in automation: after a successful manual run, immediately request the clean userspace
     * soft reboot (kills stale Vector/Zygisk daemons, then `ksud soft-reboot` via Shizuku). Root
     * and the success state are preserved if the reboot command fails. No-op for the default
     * settings and for runs that did not reach SUCCESS (already-rooted no-ops never get here).
     */
    private fun requestSoftRebootAfterRoot() {
        val controller = moduleController ?: return
        if (!_state.value.settings.softRebootAfterRoot) return
        val token = modulesToken
        autoRebootJob?.cancel()
        appendLog(LogLevel.INFO, "Root obtained. Soft-rebooting Android…")
        _state.update { st ->
            st.copy(
                modules = st.modules.copy(
                    rebooting = true,
                    lastActionError = null,
                    rebootRequested = false,
                ),
            )
        }
        autoRebootJob = scope.launch {
            val requested = try {
                controller.softReboot()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (token != modulesToken) return@launch
            _state.update { st ->
                st.copy(
                    modules = st.modules.copy(
                        rebooting = false,
                        rebootRequested = requested,
                        pendingReboot = if (requested) false else st.modules.pendingReboot,
                        lastActionError = if (requested) null else "Soft reboot command failed",
                    ),
                )
            }
            appendLog(
                if (requested) LogLevel.SUCCESS else LogLevel.WARN,
                if (requested) {
                    "Soft reboot requested (root is preserved)"
                } else {
                    "Soft reboot failed (root stays active; reboot Android manually if needed)"
                },
            )
        }
    }

    private fun handleUnexpected(t: Throwable) {
        runJob = null
        val consumed = _state.value.bootConsumed
        val error = RootError(
            code = RootErrorCode.UNKNOWN,
            message = "Unexpected failure: ${t.javaClass.simpleName}: ${t.message.orEmpty()}",
            stage = RootStage.IDLE,
            retryable = !consumed,
        )
        appendLog(LogLevel.ERROR, error.message)
        _state.update { it.copy(status = RootStatus.ERROR, stage = RootStage.FAILED, error = error) }
    }

    private fun appendLog(level: LogLevel, text: String) {
        if (text.isBlank()) return
        val now = clock()
        val newLines = text.trimEnd('\n').split('\n').map { LogLine(now, level, it.trimEnd('\r')) }
        _state.update { st -> st.copy(logs = (st.logs + newLines).takeLast(RootUiState.MAX_LOG_LINES)) }
    }
}
