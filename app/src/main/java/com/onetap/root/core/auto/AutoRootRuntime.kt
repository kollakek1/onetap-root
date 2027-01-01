package com.onetap.root.core.auto

import com.onetap.root.core.model.RootStage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/** Coarse status of the background auto-root flow. */
enum class AutoRootStatus {
    IDLE,
    WAITING_SHIZUKU,
    RUNNING,
    SOFT_REBOOTING,
    SUCCESS,
    FAILURE,
    SKIPPED,
    ALREADY_ROOTED,
}

/** Observable snapshot published by [AutoRootCoordinator] while it works. */
data class AutoRootSnapshot(
    val active: Boolean = false,
    val status: AutoRootStatus = AutoRootStatus.IDLE,
    val stage: RootStage? = null,
    val progress: Float = 0f,
)

/**
 * Process-wide state of the auto-root run.
 *
 * - [isRunning] is the double-run gate checked by the foreground service (acquired with
 *   [tryBegin], released with [end]) and by `RootViewModel.startRoot()` so a manual run can
 *   never launch a second engine while the boot service is working.
 * - [snapshot] mirrors the current stage/progress for optional in-app awareness.
 */
object AutoRootRuntime {
    private val running = AtomicBoolean(false)
    private val _snapshot = MutableStateFlow(AutoRootSnapshot())

    val snapshot: StateFlow<AutoRootSnapshot> = _snapshot.asStateFlow()

    val isRunning: Boolean
        get() = running.get()

    /** Acquires the process-wide auto-root gate; false when another run already holds it. */
    fun tryBegin(): Boolean = running.compareAndSet(false, true)

    /** Publishes a progress/status snapshot. */
    fun publish(snapshot: AutoRootSnapshot) {
        _snapshot.value = snapshot
    }

    /** Releases the gate and resets the snapshot. Safe to call when not held. */
    fun end() {
        running.set(false)
        _snapshot.value = AutoRootSnapshot()
    }

    /** Test helper: force-release the gate and clear the snapshot. */
    fun reset() = end()
}
