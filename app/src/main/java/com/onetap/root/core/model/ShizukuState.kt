package com.onetap.root.core.model

/** Result of the Shizuku readiness check shown by the onboarding / setup flow. */
enum class ShizukuStage {
    /** Not checked yet. */
    UNKNOWN,

    /** Check in progress. */
    CHECKING,

    /** Shizuku app is not installed on this device. */
    NOT_INSTALLED,

    /** Shizuku is installed but its binder is not running. */
    NOT_RUNNING,

    /** Shizuku is running, but OneTap Root has no permission yet. */
    NO_PERMISSION,

    /** Shizuku binder is alive, supported and permission is granted. */
    READY,

    /** Installed Shizuku is older than v11 (unsupported API). */
    UNSUPPORTED,
    ;

    /** True for states where Setup has to explain what to do next. */
    val needsSetup: Boolean
        get() = this == NOT_INSTALLED || this == NOT_RUNNING || this == NO_PERMISSION || this == UNSUPPORTED
}

/**
 * Snapshot of Shizuku availability for the setup wizard and the Home status card.
 *
 * @property stage coarse state that drives the UI copy and primary action
 * @property installed Shizuku package is installed (or its binder is alive)
 * @property binderAlive `Shizuku.pingBinder()`
 * @property permissionGranted `Shizuku.checkSelfPermission() == GRANTED`
 * @property version Shizuku server version when the binder is alive (e.g. 13)
 * @property checkedAtMillis epoch millis of the last check (0 = never checked)
 */
data class ShizukuState(
    val stage: ShizukuStage = ShizukuStage.UNKNOWN,
    val installed: Boolean = false,
    val binderAlive: Boolean = false,
    val permissionGranted: Boolean = false,
    val version: Int? = null,
    val checkedAtMillis: Long = 0L,
) {
    val isReady: Boolean get() = stage == ShizukuStage.READY

    /** True when the state is definitively not ready and the launch button should be blocked. */
    val blocksRoot: Boolean
        get() = stage == ShizukuStage.NOT_INSTALLED || stage == ShizukuStage.NOT_RUNNING ||
            stage == ShizukuStage.NO_PERMISSION || stage == ShizukuStage.UNSUPPORTED
}
