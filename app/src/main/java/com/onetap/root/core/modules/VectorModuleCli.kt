package com.onetap.root.core.modules

import com.onetap.root.core.model.VectorState
import com.onetap.root.core.shell.ShellExecutor
import com.onetap.root.core.shell.ShellQuote
import com.onetap.root.core.shell.ShellResult
import kotlinx.coroutines.delay

/**
 * Root-side wrapper around the Vector (NeoZygisk + libxposed) CLI.
 *
 * Every command runs through [ShellExecutor] as uid 2000 and escalates with `su -c` (the same
 * transport the root pipeline uses for its `su -c id` verification). Commands are quoted with
 * [ShellQuote] so package names can never break out of the shell invocation.
 *
 * On a fresh temporary-root boot the KernelSU late-load does not run module service scripts, so
 * `vectord` is not started yet and CLI commands fail with "connection refused". [ensureReady]
 * launches `/data/adb/modules/zygisk_vector/service.sh` with root and waits for the daemon to
 * answer before management commands are sent.
 */
class VectorModuleCli(
    private val shell: ShellExecutor,
    private val cliPath: String = CLI_PATH,
    private val pollAttempts: Int = 12,
    private val pollIntervalMs: Long = 350L,
) {
    /** True when the underlying Shizuku shell transport is usable right now. */
    suspend fun isShellAvailable(): Boolean = shell.isAvailable()

    /** True when the CLI binary exists on the device (checked with root). */
    suspend fun isBinaryPresent(): Boolean {
        val inner = "[ -x ${ShellQuote.quote(cliPath)} ] && echo $MARKER_AVAILABLE"
        val result = shell.exec(rootCommand(inner), SHORT_TIMEOUT_MS)
        return result.output.contains(MARKER_AVAILABLE)
    }

    /** Framework status shown at the top of the module manager. Null when the CLI call failed. */
    suspend fun status(): VectorStatus? {
        val result = shell.exec(rootCommand("${ShellQuote.quote(cliPath)} status"), SHORT_TIMEOUT_MS)
        if (!result.isSuccess) return null
        val map = LinkedHashMap<String, String>()
        result.output.lineSequence().forEach { line ->
            val idx = line.indexOf(": ")
            if (idx > 0) map[line.substring(0, idx).trim()] = line.substring(idx + 2).trim()
        }
        val version = map["Framework Version"] ?: return null
        return VectorStatus(
            frameworkVersion = version,
            apiVersion = map["API Version"],
            enabledModules = map["Enabled Modules"]?.toIntOrNull(),
        )
    }

    /** Checks CLI binary and daemon liveness without starting anything. */
    suspend fun probe(): VectorProbe {
        if (!isBinaryPresent()) return VectorProbe(VectorState.CLI_MISSING)
        val status = status() ?: return VectorProbe(VectorState.DAEMON_NOT_RUNNING)
        return VectorProbe(VectorState.READY, status)
    }

    /**
     * Returns a ready Vector probe, starting the daemon through its KernelSU `service.sh` when
     * the CLI exists but the daemon is not running (the usual state right after temporary root).
     */
    suspend fun ensureReady(): VectorProbe {
        val first = probe()
        if (first.state != VectorState.DAEMON_NOT_RUNNING) return first

        val dir = cliPath.substringBeforeLast('/', missingDelimiterValue = "")
        val servicePath = if (dir.isEmpty()) "service.sh" else "$dir/service.sh"
        val inner = "setsid sh ${ShellQuote.quote(servicePath)} </dev/null >/data/local/tmp/onetap_vectord.log 2>&1 &"
        shell.exec(rootCommand(inner), START_TIMEOUT_MS)

        repeat(pollAttempts.coerceAtLeast(1)) {
            if (pollIntervalMs > 0) delay(pollIntervalMs)
            val status = status()
            if (status != null) return VectorProbe(VectorState.READY, status)
        }
        return VectorProbe(VectorState.DAEMON_NOT_RUNNING)
    }

    /** True when the Vector CLI and daemon both respond. */
    suspend fun isAvailable(): Boolean = probe().state == VectorState.READY

    /** Enables or disables one module in Vector. */
    suspend fun setEnabled(packageName: String, enabled: Boolean): OperationResult {
        val verb = if (enabled) "enable" else "disable"
        val inner = "${ShellQuote.quote(cliPath)} modules $verb ${ShellQuote.quote(packageName)}"
        val result = shell.exec(rootCommand(inner), SHORT_TIMEOUT_MS)
        if (!result.isSuccess) {
            return OperationResult(false, friendlyError(result.output, result.exitCode))
        }
        if (hasFailedEntries(result.output)) {
            return OperationResult(false, result.output.trim())
        }
        return OperationResult(true)
    }

    /**
     * Overwrites the module scope with exactly [scopes] (`scope set`). An empty list removes all
     * currently assigned scopes with `scope rm` (the CLI refuses an empty `scope set`).
     */
    suspend fun setScopes(packageName: String, scopes: List<String>): OperationResult {
        val desired = scopes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (desired.isEmpty()) {
            val current = listScopes(packageName)
            if (current.isEmpty()) return OperationResult(true)
            for (chunk in current.chunked(MAX_SCOPES_PER_CALL)) {
                val args = chunk.joinToString(" ") { ShellQuote.quote(it) }
                val inner = "${ShellQuote.quote(cliPath)} scope rm ${ShellQuote.quote(packageName)} $args"
                val result = shell.exec(rootCommand(inner), SHORT_TIMEOUT_MS)
                if (!result.isSuccess) {
                    return OperationResult(false, friendlyError(result.output, result.exitCode))
                }
            }
            return OperationResult(true)
        }
        val args = desired.joinToString(" ") { ShellQuote.quote(it) }
        val inner = "${ShellQuote.quote(cliPath)} scope set ${ShellQuote.quote(packageName)} $args"
        val result = shell.exec(rootCommand(inner), SCOPE_SET_TIMEOUT_MS)
        if (!result.isSuccess) {
            return OperationResult(false, friendlyError(result.output, result.exitCode))
        }
        return OperationResult(true)
    }

    /** Vector module table: package → enabled. Returns null when the CLI call failed. */
    suspend fun listModules(): Map<String, Boolean>? {
        val result = shell.exec(rootCommand("${ShellQuote.quote(cliPath)} modules ls"), SHORT_TIMEOUT_MS)
        if (!result.isSuccess) return null
        return parseModulesList(result.output)
    }

    /** Scopes currently assigned to [packageName] in Vector. */
    suspend fun listScopes(packageName: String): List<String> {
        val inner = "${ShellQuote.quote(cliPath)} scope ls ${ShellQuote.quote(packageName)}"
        val result = shell.exec(rootCommand(inner), SHORT_TIMEOUT_MS)
        if (!result.isSuccess) return emptyList()
        return parseScopeList(result.output)
    }

    /** Enables one module in Vector. */
    suspend fun enable(packageName: String): ShellResult {
        val inner = "${ShellQuote.quote(cliPath)} modules enable ${ShellQuote.quote(packageName)}"
        return shell.exec(rootCommand(inner), SHORT_TIMEOUT_MS)
    }

    /** Adds [scopes] to a module's scope list (batched to keep command lines short). */
    suspend fun addScopes(packageName: String, scopes: List<String>): ScopeAddResult {
        var added = 0
        var failure: String? = null
        for (chunk in scopes.chunked(MAX_SCOPES_PER_CALL)) {
            val args = chunk.joinToString(" ") { ShellQuote.quote(it) }
            val inner = "${ShellQuote.quote(cliPath)} scope add ${ShellQuote.quote(packageName)} $args"
            val result = shell.exec(rootCommand(inner), SHORT_TIMEOUT_MS)
            if (!result.isSuccess) {
                failure = friendlyError(result.output, result.exitCode)
                break
            }
            added += parseAddedCount(result.output) ?: chunk.size
        }
        return ScopeAddResult(added, failure)
    }

    /**
     * Kills stale Vector/Zygisk daemons and performs a KernelSU userspace soft reboot, which
     * preserves temporary root and `ro.*` properties while re-launching zygote/system_server so
     * enabled modules are injected into the fresh system processes.
     */
    suspend fun cleanSoftReboot(): SoftRebootResult {
        val result = shell.exec(rootCommand(SOFT_REBOOT_SCRIPT), REBOOT_TIMEOUT_MS)
        val requested = result.output.contains(MARKER_SOFT_REBOOT) || result.isSuccess || result.isTimeout
        return SoftRebootResult(result, requested)
    }

    private fun rootCommand(inner: String): String = "su -c ${ShellQuote.quote(inner)} 2>&1"

    private fun friendlyError(output: String, exitCode: Int): String {
        val text = output.trim()
        return when {
            text.contains("Connection refused", ignoreCase = true) ->
                "Vector daemon is not running (connection refused). Restart Android (soft reboot) and try again."
            text.isNotEmpty() -> text
            else -> "exit $exitCode"
        }
    }

    data class ScopeAddResult(val added: Int, val failure: String?)
    data class SoftRebootResult(val result: ShellResult, val requested: Boolean)

    companion object {
        const val CLI_PATH = "/data/adb/modules/zygisk_vector/cli"
        const val MARKER_AVAILABLE = "ONETAP_VECTOR_OK"
        const val MARKER_SOFT_REBOOT = "ONETAP_SOFT_REBOOT"

        private const val SHORT_TIMEOUT_MS = 12_000L
        private const val SCOPE_SET_TIMEOUT_MS = 20_000L
        private const val START_TIMEOUT_MS = 8_000L
        private const val REBOOT_TIMEOUT_MS = 10_000L
        private const val MAX_SCOPES_PER_CALL = 24

        private const val SOFT_REBOOT_SCRIPT =
            "for n in vectord zygisk-ptrace64 zygiskd64; do p=\$(pidof \"\$n\" 2>/dev/null); " +
                "[ -n \"\$p\" ] && kill -9 \$p 2>/dev/null; done; " +
                "echo $MARKER_SOFT_REBOOT; " +
                "if [ -x /data/adb/ksud ]; then /data/adb/ksud soft-reboot; " +
                "else setprop ctl.restart zygote; fi"

        /** Parses `cli modules ls` (PACKAGE UID STATUS) into package → enabled. */
        fun parseModulesList(output: String): Map<String, Boolean> {
            val result = LinkedHashMap<String, Boolean>()
            output.lineSequence().forEach { raw ->
                val parts = raw.trim().split(Regex("\\s+"))
                if (parts.size < 3) return@forEach
                val pkg = parts[0]
                val status = parts[2].lowercase()
                if (!pkg.contains('.') || (status != "enabled" && status != "disabled")) return@forEach
                result[pkg] = status == "enabled"
            }
            return result
        }

        /** Parses `cli scope ls <pkg>` (APP_PACKAGE USER_ID) into a package list. */
        fun parseScopeList(output: String): List<String> {
            val result = LinkedHashSet<String>()
            output.lineSequence().forEach { raw ->
                val parts = raw.trim().split(Regex("\\s+"))
                if (parts.size < 2) return@forEach
                val pkg = parts[0]
                val userId = parts[1].toIntOrNull() ?: return@forEach
                if (pkg.contains('.') || pkg == "android") result.add(pkg)
            }
            return result.toList()
        }

        /** Extracts `N` from "Successfully appended N apps ..."; null when the line is absent. */
        fun parseAddedCount(output: String): Int? =
            Regex("Successfully appended (\\d+) apps").find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()

        /** True when the CLI output reports at least one entry under `Failed: [...]`. */
        fun hasFailedEntries(output: String): Boolean {
            val match = Regex("Failed:\\s*\\[([^\\]]*)\\]").find(output) ?: return false
            return match.groupValues[1].isNotBlank()
        }
    }
}

/** Parsed `vector-cli status` summary. */
data class VectorStatus(
    val frameworkVersion: String,
    val apiVersion: String?,
    val enabledModules: Int?,
)

/** Result of probing the Vector CLI/daemon. */
data class VectorProbe(
    val state: VectorState,
    val status: VectorStatus? = null,
)

/** Outcome of a single management operation (enable/disable, scope overwrite). */
data class OperationResult(
    val success: Boolean,
    val message: String? = null,
)
