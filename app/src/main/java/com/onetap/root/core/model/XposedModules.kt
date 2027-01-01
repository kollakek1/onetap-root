package com.onetap.root.core.model

/** Phase of the Xposed module management flow. */
enum class ModulesPhase {
    IDLE,
    LOADING,
    READY,
    APPLYING,
    DONE,
    ERROR,
}

/**
 * One installed Xposed module detected on the device.
 *
 * @property packageName Android package of the module (also its Vector module id).
 * @property displayName human-readable name shown in the UI.
 * @property requestedScopes packages the module asks to be injected into (system → android).
 * @property enabledInVector Vector enable flag; `null` when unknown (no root / no Vector).
 * @property assignedScopes scopes currently stored in Vector; `null` when unknown.
 * @property staticScope true when the module fixes its scope in metadata (`staticScope=true`),
 *   so Vector rejects any package beyond [requestedScopes].
 */
data class XposedModule(
    val packageName: String,
    val displayName: String,
    val requestedScopes: List<String>,
    val enabledInVector: Boolean? = null,
    val assignedScopes: List<String>? = null,
    val staticScope: Boolean = false,
)

/** An app that can be granted as an Xposed injection scope. */
data class ScopeAppOption(
    val packageName: String,
    val label: String,
    val installed: Boolean = true,
)

/** Reachability of the Vector daemon/CLI. */
enum class VectorState {
    /** Not checked yet (root inactive or Shizuku unavailable). */
    UNKNOWN,

    /** CLI and daemon both respond. */
    READY,

    /** The CLI binary was not found at /data/adb/modules/zygisk_vector/cli. */
    CLI_MISSING,

    /** The CLI exists but the Vector daemon is not running (connection refused). */
    DAEMON_NOT_RUNNING,
}

/**
 * State of the Xposed module management flow.
 *
 * Management only touches Vector configuration (enable/disable modules, edit scopes) and can
 * perform a clean userspace soft reboot. Tweak/feature switches inside the modules themselves are
 * never changed.
 */
data class ModulesState(
    val phase: ModulesPhase = ModulesPhase.IDLE,
    val modules: List<XposedModule> = emptyList(),
    /** Whether the Vector CLI is reachable; `null` = not checked yet (root inactive). */
    val vectorAvailable: Boolean? = null,
    val vectorState: VectorState = VectorState.UNKNOWN,
    val vectorVersion: String? = null,
    /** Installed apps offered by the scope editor (labels resolved via PackageManager). */
    val availableScopes: List<ScopeAppOption> = emptyList(),
    val appliedModules: Int = 0,
    val addedScopes: Int = 0,
    val rebootRequested: Boolean = false,
    /** True after a successful module/scope edit until the next soft reboot. */
    val pendingReboot: Boolean = false,
    /** Package whose enable/scope operation is currently running, if any. */
    val busyPackage: String? = null,
    /** True while a clean soft reboot is being requested. */
    val rebooting: Boolean = false,
    val error: String? = null,
    val lastActionError: String? = null,
) {
    val isApplying: Boolean get() = phase == ModulesPhase.APPLYING
    val isBusy: Boolean get() = busyPackage != null || phase == ModulesPhase.APPLYING || rebooting
}
