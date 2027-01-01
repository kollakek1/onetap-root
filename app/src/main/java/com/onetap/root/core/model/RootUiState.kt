package com.onetap.root.core.model

/** Visual level of a log line; the UI maps it to colours/icons. */
enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
    SUCCESS,
}

/**
 * One line in the run log.
 *
 * @property time wall-clock timestamp in epoch milliseconds (`System.currentTimeMillis()`)
 * @property level classified severity
 * @property text line content without trailing newline
 */
data class LogLine(
    val time: Long,
    val level: LogLevel,
    val text: String,
)

/** Coarse status of the root flow. */
enum class RootStatus {
    IDLE,
    RUNNING,
    SUCCESS,
    ERROR,
}

/**
 * Stable, localisable error identifiers. The UI should map [RootError.code] to its own
 * string resources; [RootError.message] is an English fallback for logs/diagnostics.
 */
enum class RootErrorCode {
    /** Shizuku binder is not running or the app has no permission. */
    SHIZUKU_UNAVAILABLE,

    /** Model/device is not the supported iQOO Neo10 (PD2425 / V2425A). */
    UNSUPPORTED_DEVICE,

    /** `uname -r` does not match the calibrated kernel release. */
    UNSUPPORTED_KERNEL,

    /** SELinux is not Enforcing at the start of the run. */
    SELINUX_NOT_ENFORCING,

    /** KernelSU module is already loaded / `su` already works in this boot. */
    ALREADY_ROOTED,

    /** This boot was already used for an exploit attempt (marker matches boot_id). */
    ALREADY_ATTEMPTED,

    /** Cannot read `/proc/sys/kernel/random/boot_id`. */
    BOOT_ID_UNREADABLE,

    /** One or more required payload files are missing. */
    PAYLOAD_MISSING,

    /** A payload file failed validation (ELF header, profile keys, stage.sh markers...). */
    PAYLOAD_INVALID,

    /** Writing files to `/data/local/tmp/...` failed or checksum mismatch. */
    STAGING_FAILED,

    /** Calibration files are for another kernel release. */
    CALIBRATION_MISMATCH,

    /** Read-only environment probe (uid/uhid/tracefs/SELinux/uptime/memory) failed. */
    PROBE_FAILED,

    /** Read-only KASLR slide leak failed; nothing was written, retry is safe. */
    SLIDE_LEAK_FAILED,

    /** On-device KO binding (KernelSU LKM / vrhd helper) failed; boot not consumed. */
    KO_BIND_FAILED,

    /** Launching the detached chain runner failed; boot was reserved, reboot needed. */
    CHAIN_LAUNCH_FAILED,

    /** Native chain reported `P99491_RUN_FAIL` or exited non-zero before gate/load. */
    EXPLOIT_FAILED,

    /** Native chain parked after cred patch (`P99491_RUN_PARKED`); do NOT kill processes. */
    EXPLOIT_PARKED,

    /** Vendor module-load gate could not be opened (`[gate]` stage). */
    GATE_FAILED,

    /** KernelSU LKM did not load / did not become live. */
    LOAD_KERNELSU_FAILED,

    /** SELinux did not return to Enforcing after the stage script. */
    ENFORCE_RESTORE_FAILED,

    /** Chain finished but `kernelsu` Live + `su` uid=0 + Enforcing were not all verified. */
    VERIFY_FAILED,

    /** Chain did not finish within the configured timeout. */
    TIMEOUT,

    /** Reserved for the ViewModel (engine itself never returns this). */
    CANCELLED,

    /** Unexpected exception inside the engine. */
    UNKNOWN,
}

/**
 * Error details attached to [RootUiState.error] when [RootStatus.ERROR].
 *
 * @property code stable identifier for UI string mapping
 * @property message English fallback message (also written to the log)
 * @property stage pipeline stage where the failure happened; [RootStage.IDLE] when the run
 *   failed before any pipeline step (e.g. Shizuku unavailable)
 * @property retryable true when retrying in the same boot is safe (kernel untouched)
 * @property detail optional extra diagnostic text (tail of probe/chain output)
 */
data class RootError(
    val code: RootErrorCode,
    val message: String,
    val stage: RootStage = RootStage.IDLE,
    val retryable: Boolean = false,
    val detail: String? = null,
)

/**
 * Complete, immutable UI state of the root screen. Single source of truth for the UI:
 * render [steps], [progress], [status], [error], [logs] and [device] directly.
 */
data class RootUiState(
    val status: RootStatus = RootStatus.IDLE,
    val stage: RootStage = RootStage.IDLE,
    val steps: List<RootStep> = RootSteps.initial(),
    /** 0f..1f; monotonically non-decreasing during a run, 1f on success. */
    val progress: Float = 0f,
    /** Run log, oldest first, capped to [MAX_LOG_LINES]. */
    val logs: List<LogLine> = emptyList(),
    val device: DeviceInfo? = null,
    /** True while [com.onetap.root.core.RootViewModel.refreshDevice] is loading. */
    val deviceLoading: Boolean = false,
    /** Shizuku readiness (checked on every resume and driven by the setup wizard). */
    val shizuku: ShizukuState = ShizukuState(),
    /** True while [com.onetap.root.core.RootViewModel.refreshShizuku] is checking. */
    val shizukuLoading: Boolean = false,
    /** KASLR slide (`0x...`) once the read-only leak succeeded, else null. */
    val slide: String? = null,
    val error: RootError? = null,
    /**
     * True once the exploit chain has been launched in this boot. From that moment a retry
     * in the same boot is forbidden: the user must reboot (or finish successfully).
     */
    val bootConsumed: Boolean = false,
    /** True after the UI dismissed the result card (`RootViewModel.dismissResult()`). */
    val resultDismissed: Boolean = false,
    val settings: AppSettings = AppSettings(),
    /** Xposed modules detected on the device and their "connect to system" flow state. */
    val modules: ModulesState = ModulesState(),
    /** KernelSU root grants for installed apps. */
    val rootAccess: RootAccessState = RootAccessState(),
) {
    val isRunning: Boolean
        get() = status == RootStatus.RUNNING

    /** True when `su -c id` from the shell already returns uid=0. */
    val isRootActive: Boolean
        get() = device?.rootActive == true

    /** Whether the "start" button should be enabled. */
    val canStart: Boolean
        get() = status != RootStatus.RUNNING && !bootConsumed && !isRootActive

    /** Pipeline step that failed, if any (for highlighting [steps]). */
    val failedStage: RootStage?
        get() = error?.stage?.takeIf { it.isPipelineStep }

    /** Latest log line, handy for a compact status line. */
    val lastLog: LogLine?
        get() = logs.lastOrNull()

    companion object {
        const val MAX_LOG_LINES = 600
    }
}
