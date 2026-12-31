package com.onetap.root.core.shell

/**
 * Result of a shell command executed through a [ShellExecutor].
 *
 * Negative [exitCode] values are transport-level outcomes produced by the executor
 * itself (timeout, unavailable); real process exit codes are non-negative.
 */
data class ShellResult(
    val exitCode: Int,
    val output: String,
) {
    val isSuccess: Boolean get() = exitCode == EXIT_OK
    val isTimeout: Boolean get() = exitCode == EXIT_TIMEOUT
    val isCancelled: Boolean get() = exitCode == EXIT_CANCELLED
    val isUnavailable: Boolean get() = exitCode == EXIT_UNAVAILABLE

    companion object {
        const val EXIT_OK = 0
        /** Process could not be started / IO error in the transport. */
        const val EXIT_TRANSPORT_ERROR = -1
        /** Command exceeded its timeout and was terminated (if it was a local process). */
        const val EXIT_TIMEOUT = -2
        /** Reserved; coroutine cancellation normally propagates as CancellationException. */
        const val EXIT_CANCELLED = -3
        /** Shizuku binder is dead / permission not granted / API not on classpath. */
        const val EXIT_UNAVAILABLE = -4

        fun ok(output: String = ""): ShellResult = ShellResult(EXIT_OK, output)
        fun failed(output: String, exitCode: Int = 1): ShellResult = ShellResult(exitCode, output)
    }
}

/**
 * Transport seam for every privileged shell operation of the engine.
 *
 * The production implementation is [ShizukuShellExecutor] (uid 2000 shell via Shizuku);
 * tests and previews use [FakeShellExecutor]. All functions are main-safe: callers may
 * invoke them from any dispatcher, implementations move blocking work to an injected
 * IO dispatcher. Cancellation is cooperative and propagates as `CancellationException`.
 */
interface ShellExecutor {
    /** True when the transport is usable right now (binder alive + permission granted). */
    suspend fun isAvailable(): Boolean

    /**
     * Wait up to [timeoutMs] for the transport to become available. Default implementation
     * only checks [isAvailable] once; implementations backed by a binding lifecycle may
     * poll. Must not show UI (no permission dialogs).
     */
    suspend fun ensureAvailable(timeoutMs: Long = 5_000L): Boolean = isAvailable()

    /**
     * Run [command] with `sh -c`, capturing merged stdout/stderr. If [timeoutMs] > 0 the
     * process is terminated after the timeout and [ShellResult.EXIT_TIMEOUT] is returned;
     * caller cancellation propagates.
     */
    suspend fun exec(command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ShellResult

    /**
     * Read at most the last [maxBytes] of a file (tail semantics, works for procfs).
     * Returns an empty string when the file is missing/unreadable. Never throws for a
     * missing file.
     */
    suspend fun readFile(path: String, maxBytes: Int = DEFAULT_READ_BYTES): String

    /**
     * Atomically write [bytes] to [path] with chmod [mode] (octal int, e.g. 0x1A4 = 0644).
     * Returns true only when the file was written and chmod-ed successfully.
     */
    suspend fun writeFile(path: String, bytes: ByteArray, mode: Int = DEFAULT_FILE_MODE): Boolean

    /** True when `su -c id` from the shell uid returns `uid=0(root)`. */
    suspend fun isRootActive(): Boolean

    /**
     * Read the device properties needed for [com.onetap.root.core.model.DeviceInfo].
     * Keys follow Android property names (`ro.product.model`, `ro.build.fingerprint`, ...).
     * Missing properties are simply absent from the map.
     */
    suspend fun readDeviceProps(): Map<String, String>

    companion object {
        const val DEFAULT_TIMEOUT_MS = 15_000L
        const val DEFAULT_READ_BYTES = 64 * 1024
        /** 0644 */
        const val DEFAULT_FILE_MODE = 0x1A4
        /** 0755 */
        const val MODE_EXECUTABLE = 0x1ED
    }
}
