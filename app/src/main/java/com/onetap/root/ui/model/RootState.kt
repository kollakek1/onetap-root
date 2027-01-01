package com.onetap.root.ui.model

import androidx.compose.runtime.Immutable

/**
 * Stages of the One Tap Root pipeline, in execution order.
 *
 * The UI never talks to the exploit engine directly: the core layer reports progress by
 * publishing a [HomeUiState] whose [HomeUiState.steps] carry one [RootStepState] per stage.
 */
enum class RootStage(val index: Int) {
    /** Device / build / kernel / SELinux pre-checks. */
    DEVICE_CHECK(0),

    /** Kernel calibration: symbol offsets and kernel structures. */
    KERNEL_CALIBRATION(1),

    /** CVE-2026-99491 Wacom use-after-free chain. */
    UAF_CHAIN(2),

    /** Opening the vendor gate, SELinux switches to permissive. */
    VENDOR_GATE(3),

    /** Loading the temporary KernelSU LKM. */
    KERNELSU_LOAD(4),

    /** Verifying `su` and KernelSU status. */
    ROOT_VERIFY(5),
    ;

    /** 1-based human step number of this stage. */
    val stepNumber: Int get() = index + 1

    companion object {
        /** Total number of stages (6). */
        const val COUNT: Int = 6

        /** All stages in execution order. */
        val ordered: List<RootStage> = listOf(
            DEVICE_CHECK,
            KERNEL_CALIBRATION,
            UAF_CHAIN,
            VENDOR_GATE,
            KERNELSU_LOAD,
            ROOT_VERIFY,
        )

        /** Returns the stage for a 0-based index, or `null` when out of range. */
        fun fromIndex(index: Int): RootStage? = ordered.getOrNull(index)
    }
}

/** Status of a single pipeline stage. */
enum class StepStatus {
    PENDING,
    ACTIVE,
    DONE,
    FAILED,
    SKIPPED,
}

/**
 * Immutable state of one pipeline step.
 *
 * @property stage which pipeline stage this step represents.
 * @property status current status of the step.
 * @property detail optional technical detail shown instead of the default stage description
 *   (for example the concrete failure text reported by the core layer).
 * @property durationMillis optional measured duration in milliseconds.
 */
@Immutable
data class RootStepState(
    val stage: RootStage,
    val status: StepStatus = StepStatus.PENDING,
    val detail: String? = null,
    val durationMillis: Long? = null,
)

/** Overall state of the root run. */
enum class RootRunStatus {
    /** Nothing has been started, or the device returned to a clean state after reboot. */
    IDLE,

    /** The pipeline is executing. */
    RUNNING,

    /** Root is active until the next reboot. */
    SUCCESS,

    /** The pipeline stopped with an error (see [HomeUiState.result]). */
    FAILURE,

    /** The user cancelled the run. */
    CANCELLED,
}

/**
 * Why the launch button is currently unavailable. Only used for the supporting line of the
 * disabled hero button when [HomeUiState.canStartRoot] is `false`.
 */
enum class StartBlockedReason {
    /** No specific reason known — generic "unavailable right now" copy. */
    NONE,

    /** The device or build is not on the supported list. */
    DEVICE_UNSUPPORTED,

    /** This boot was already used for an exploit attempt; a reboot is required before retrying. */
    REBOOT_REQUIRED,

    /** Root is already active in this boot. */
    ROOT_ACTIVE,

    /** Shizuku is not installed, not running or has not granted permission yet. */
    SHIZUKU_REQUIRED,
}

/** Shizuku readiness states shown by the setup wizard and the Home status card. */
enum class ShizukuStatus {
    CHECKING,
    NOT_INSTALLED,
    NOT_RUNNING,
    NO_PERMISSION,
    READY,
    UNSUPPORTED,
    UNKNOWN,
}

/** Shizuku snapshot rendered by the UI. */
@Immutable
data class ShizukuUiState(
    val status: ShizukuStatus = ShizukuStatus.READY,
    val installed: Boolean = true,
    val binderAlive: Boolean = true,
    val permissionGranted: Boolean = true,
    val version: Int? = null,
) {
    val isReady: Boolean get() = status == ShizukuStatus.READY
    val needsSetup: Boolean
        get() = status == ShizukuStatus.NOT_INSTALLED || status == ShizukuStatus.NOT_RUNNING ||
            status == ShizukuStatus.NO_PERMISSION || status == ShizukuStatus.UNSUPPORTED
}

/** Outcome of a finished (or interrupted) run, also used for history entries. */
enum class RootOutcome {
    SUCCESS,
    FAILURE,
    CANCELLED,
}

/**
 * Result of a single root attempt.
 *
 * [title] and [message] are optional overrides produced by the core layer. When they are `null`
 * the UI shows its own localized text for [outcome].
 */
@Immutable
data class RootResult(
    val outcome: RootOutcome,
    val title: String? = null,
    val message: String? = null,
    val failedStage: RootStage? = null,
    val durationMillis: Long? = null,
    /** Epoch milliseconds; `0L` means "unknown" and hides the timestamp. */
    val timestampMillis: Long = 0L,
    val ksuVersion: String? = null,
)

/** Severity of a single log line; drives the terminal colour in the log console. */
enum class LogLevel {
    /** Shell command echoed by the core (`$ ...`). */
    COMMAND,
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

/** One line of the root log. */
@Immutable
data class LogEntry(
    val text: String,
    val level: LogLevel = LogLevel.INFO,
)

/** SELinux mode reported for the device. */
enum class SelinuxStatus {
    ENFORCING,
    PERMISSIVE,
    UNKNOWN,
}

/**
 * Information about the device shown on the Home dashboard.
 *
 * `supported == null` means "not checked yet"; `false` blocks the launch
 * (the core layer is expected to set [HomeUiState.canStartRoot] accordingly).
 */
@Immutable
data class DeviceInfo(
    val model: String,
    val manufacturer: String? = null,
    val deviceCode: String? = null,
    val androidRelease: String? = null,
    val sdkInt: Int? = null,
    val buildDisplay: String? = null,
    val kernelVersion: String? = null,
    val selinux: SelinuxStatus = SelinuxStatus.UNKNOWN,
    val supported: Boolean? = null,
)

/**
 * Complete immutable UI state of the Home dashboard. Everything the UI renders comes from here;
 * the UI itself never imports the core package.
 */
@Immutable
data class HomeUiState(
    val device: DeviceInfo? = null,
    val isDeviceLoading: Boolean = false,
    /** Shizuku readiness; drives the setup banner on Home and the launch gate. */
    val shizuku: ShizukuUiState = ShizukuUiState(),
    val runStatus: RootRunStatus = RootRunStatus.IDLE,
    val steps: List<RootStepState> = RootStage.ordered.map { RootStepState(it) },
    /** Optional fine-grained progress (0f..1f). When `null`, progress is derived from [steps]. */
    val progress: Float? = null,
    val logs: List<LogEntry> = emptyList(),
    val result: RootResult? = null,
    /** Whether the launch button may be used at all (device supported, environment ready). */
    val canStartRoot: Boolean = true,
    /** Explains a disabled launch button in the hero supporting line. */
    val startBlockedReason: StartBlockedReason = StartBlockedReason.NONE,
    /** Whether the core layer supports cancelling an in-flight run. */
    val canCancel: Boolean = false,
    val history: List<RootResult> = emptyList(),
    /** Xposed modules detected on the device and the "connect to system" flow state. */
    val modules: ModulesUiState = ModulesUiState(),
    /** KernelSU app-root grants. */
    val rootAccess: RootAccessUiState = RootAccessUiState(),
) {
    /** Currently executing step, or `null` when nothing is running. */
    val currentStage: RootStage? get() = steps.firstOrNull { it.status == StepStatus.ACTIVE }?.stage

    /** 0-based index of the active step, or `-1`. */
    val activeStepIndex: Int get() = steps.indexOfFirst { it.status == StepStatus.ACTIVE }

    /** Number of steps that finished successfully. */
    val completedSteps: Int get() = steps.count { it.status == StepStatus.DONE }

    /** 0-based index of the step that failed, or `-1`. */
    val failedStepIndex: Int get() = steps.indexOfFirst { it.status == StepStatus.FAILED }

    val isRunning: Boolean get() = runStatus == RootRunStatus.RUNNING

    /** Whether a new run may be started right now. */
    val canStart: Boolean
        get() = canStartRoot && (runStatus == RootRunStatus.IDLE ||
            runStatus == RootRunStatus.FAILURE ||
            runStatus == RootRunStatus.CANCELLED)

    /**
     * Progress in `0f..1f`. Uses [progress] when the core layer provides it, otherwise derives a
     * value from the step statuses (done steps + half a step for the active one).
     */
    val effectiveProgress: Float
        get() {
            progress?.let { return it.coerceIn(0f, 1f) }
            return when (runStatus) {
                RootRunStatus.SUCCESS -> 1f
                RootRunStatus.IDLE -> 0f
                else -> {
                    val total = RootStage.COUNT.toFloat()
                    val halfStep = if (activeStepIndex >= 0) 0.5f else 0f
                    ((completedSteps + halfStep) / total).coerceIn(0f, 1f)
                }
            }
        }
}
