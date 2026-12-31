package com.onetap.root.core

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.onetap.root.core.data.DeviceInfoProvider
import com.onetap.root.core.data.InMemorySettingsStore
import com.onetap.root.core.data.ReadyShizukuStatusProvider
import com.onetap.root.core.data.SettingsStore
import com.onetap.root.core.data.ShizukuStatusProvider
import com.onetap.root.core.engine.RootEngine
import com.onetap.root.core.engine.RootEvent
import com.onetap.root.core.engine.RootRunResult
import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.AppSettings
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
import com.onetap.root.core.model.ThemeMode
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
    private val clock: () -> Long,
) : ViewModel() {

    /** Production constructor: uses [viewModelScope] and the system clock. */
    constructor(
        engine: RootEngine,
        deviceInfoProvider: DeviceInfoProvider,
        settingsStore: SettingsStore = InMemorySettingsStore(),
    ) : this(engine, deviceInfoProvider, settingsStore, null, ReadyShizukuStatusProvider, System::currentTimeMillis)

    private val scope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private val _state = MutableStateFlow(RootUiState(settings = settingsStore.load()))

    /** Single source of truth for the root screen. */
    val state: StateFlow<RootUiState> = _state.asStateFlow()

    private var runJob: Job? = null
    private var refreshJob: Job? = null
    private var shizukuJob: Job? = null
    private var runToken: Long = 0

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
            _state.update { st -> st.copy(device = info ?: st.device, deviceLoading = false) }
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

    /** Hides the result card for the current finished run (state itself is kept). */
    fun dismissResult() {
        _state.update { it.copy(resultDismissed = true) }
    }

    /** Clears the log console without touching the run state. */
    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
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
                refreshDevice()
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
