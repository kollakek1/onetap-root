package com.onetap.root.core.engine

import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.TargetSpec

/** Fine-grained events emitted by [RootEngine.run] while the pipeline executes. */
sealed interface RootEvent {
    /**
     * Pipeline stage entered. [RootStage.FAILED] is emitted right before a failure result
     * (the responsible pipeline step is carried by [RootRunResult.Failure.error]` .stage`);
     * [RootStage.DONE] is emitted right before a success result.
     */
    data class Stage(val stage: RootStage, val detail: String? = null) : RootEvent

    /** Absolute progress 0f..1f, monotonically non-decreasing within a run. */
    data class Progress(val fraction: Float) : RootEvent

    /** One classified log line. */
    data class Log(val level: LogLevel, val text: String) : RootEvent

    /** KASLR slide (`0x...`) obtained from the read-only leak. */
    data class Slide(val slide: String) : RootEvent

    /** Emitted once the exploit chain has been launched (boot is consumed). */
    data object BootConsumed : RootEvent
}

/** Terminal result of [RootEngine.run]. Cancellation propagates as `CancellationException`. */
sealed interface RootRunResult {
    data class Success(
        val rootIdOutput: String,
        val slide: String?,
        val selinuxEnforcing: Boolean,
    ) : RootRunResult

    data class Failure(
        val error: RootError,
        val bootConsumed: Boolean,
    ) : RootRunResult
}

/**
 * Executes the full one-tap root pipeline and reports progress through [onEvent].
 *
 * Contract:
 * - `run` is main-safe and cancellable. On cancellation it throws `CancellationException`
 *   and emits no result; if [RootEvent.BootConsumed] was already emitted, the exploit chain
 *   keeps running in the background and must not be killed (reboot to retry).
 * - Every non-cancellation failure returns [RootRunResult.Failure] with a stable
 *   [RootError.code] and the responsible [RootStage].
 * - No real process is started unless a production [com.onetap.root.core.shell.ShellExecutor]
 *   is wired; tests use `FakeShellExecutor`.
 */
fun interface RootEngine {
    suspend fun run(onEvent: (RootEvent) -> Unit): RootRunResult
}

/**
 * Tunables of [DefaultRootEngine]. Defaults match the validated working chain
 * (`stage_new.sh` + `wacom99491` + `ko_bound.ko`/`hd_bound.ko`) on PD2425 17.2.15.3.
 */
data class RootEngineConfig(
    val target: TargetSpec = TargetSpec.IQOO_NEO_10_PD2425,
    val workRoot: String = PayloadContract.DEFAULT_ROOT,
    /** Read-only leak attempts before giving up (safe to retry, nothing is written). */
    val leakAttempts: Int = 3,
    val leakRetryDelayMs: Long = 1_000L,
    val leakTimeoutMs: Long = 35_000L,
    val probeTimeoutMs: Long = 20_000L,
    val shortTimeoutMs: Long = 10_000L,
    val launchTimeoutMs: Long = 8_000L,
    /** Overall wait for `chain.done` (native run caps itself at ~90 s child wait + 30 s gate). */
    val chainTimeoutMs: Long = 6 * 60_000L,
    val pollIntervalMs: Long = 900L,
    val verifyAttempts: Int = 18,
    val verifyIntervalMs: Long = 1_000L,
    val suTimeoutMs: Long = 8_000L,
    /** Tail window used to poll `chain.log`. */
    val logTailBytes: Int = 128 * 1024,
    /** Probe gate: wait until uptime reaches this many seconds (0 = disabled). */
    val minUptimeSec: Long = 45L,
    /** Probe gate: minimum MemAvailable in KB (0 = disabled). */
    val minMemAvailableKb: Long = 1_000_000L,
    /** Short path written into the LKM instead of `/data/system/packages.list`. */
    val pklShort: String = KoBindParams.DEFAULT_PKL_SHORT,
) {
    init {
        PayloadContract.validateRoot(workRoot)
        require(leakAttempts >= 1) { "leakAttempts must be >= 1" }
        require(verifyAttempts >= 1) { "verifyAttempts must be >= 1" }
        require(chainTimeoutMs > 0) { "chainTimeoutMs must be > 0" }
        require(pollIntervalMs > 0) { "pollIntervalMs must be > 0" }
    }
}
