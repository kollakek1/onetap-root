package com.onetap.root.core.shell

import com.onetap.root.core.model.TargetSpec
import java.security.MessageDigest

/**
 * Deterministic in-memory [ShellExecutor] for unit tests and Compose previews.
 *
 * It models just enough of the device shell to drive [com.onetap.root.core.engine.DefaultRootEngine]:
 * - a virtual file system for [writeFile] / [readFile] (boot markers, chain.log, chain.done, ...)
 * - a command log ([commands]) so tests can assert which commands were issued
 * - built-in answers for `uname -r`, `getenforce`, `/proc/modules`, `su -c id`, `sha256sum`
 * - programmable per-command rules ([onCommand]); later registrations win over earlier
 *   ones and over the built-ins.
 *
 * It never spawns processes and never touches the real file system.
 */
class FakeShellExecutor(
    var deviceProps: Map<String, String> = defaultDeviceProps(),
    var kernelRelease: String = TargetSpec.KERNEL_PD2425_17_2_15_3,
    var selinuxMode: String = "Enforcing",
    var rootActive: Boolean = false,
    var available: Boolean = true,
    var bootId: String = "fake-boot-id-0001",
    var bootIdReadable: Boolean = true,
    var suIdOutput: String = DEFAULT_SU_ID_OUTPUT,
    var modulesContent: String = "",
) : ShellExecutor {

    private data class Rule(
        val match: (String) -> Boolean,
        val handler: (String) -> ShellResult,
    )

    private val lock = Any()
    private val rules = ArrayList<Rule>()
    private val files = LinkedHashMap<String, ByteArray>()
    private val fileModes = HashMap<String, Int>()
    private val commandLog = ArrayList<String>()

    /** Optional suspending hook invoked before any handling (latency / cancellation tests). */
    var beforeCommand: (suspend (String) -> Unit)? = null

    /** Commands received by [exec], in order. */
    val commands: List<String>
        get() = synchronized(lock) { commandLog.toList() }

    /** Snapshot of the virtual file system written through [writeFile] / [putFile]. */
    val filesSnapshot: Map<String, ByteArray>
        get() = synchronized(lock) { LinkedHashMap(files) }

    val fileModesSnapshot: Map<String, Int>
        get() = synchronized(lock) { HashMap(fileModes) }

    fun clearCommands() {
        synchronized(lock) { commandLog.clear() }
    }

    fun fileText(path: String): String? = synchronized(lock) { files[path]?.toString(Charsets.UTF_8) }

    fun fileBytes(path: String): ByteArray? = synchronized(lock) { files[path]?.copyOf() }

    fun fileMode(path: String): Int? = synchronized(lock) { fileModes[path] }

    fun putFile(path: String, content: String, mode: Int = ShellExecutor.DEFAULT_FILE_MODE) {
        putFile(path, content.toByteArray(Charsets.UTF_8), mode)
    }

    fun putFile(path: String, content: ByteArray, mode: Int = ShellExecutor.DEFAULT_FILE_MODE) {
        synchronized(lock) {
            files[path] = content.copyOf()
            fileModes[path] = mode
        }
    }

    fun removeFile(path: String) {
        synchronized(lock) {
            files.remove(path)
            fileModes.remove(path)
        }
    }

    /** Register a handler for commands matching [match]; the latest matching rule wins. */
    fun onCommand(match: (String) -> Boolean, handler: (String) -> ShellResult) {
        synchronized(lock) { rules.add(Rule(match, handler)) }
    }

    /** Register a handler for commands starting with [prefix]. */
    fun onCommandPrefix(prefix: String, handler: (String) -> ShellResult) =
        onCommand({ it.startsWith(prefix) }, handler)

    /** Register a handler for commands containing [needle]. */
    fun onCommandContaining(needle: String, handler: (String) -> ShellResult) =
        onCommand({ it.contains(needle) }, handler)

    /** Register a static answer for commands containing [needle]. */
    fun onOutputContaining(needle: String, output: String, exitCode: Int = 0) =
        onCommandContaining(needle) { ShellResult(exitCode, output) }

    override suspend fun isAvailable(): Boolean = available

    override suspend fun exec(command: String, timeoutMs: Long): ShellResult {
        synchronized(lock) { commandLog.add(command) }
        beforeCommand?.invoke(command)
        if (!available) return ShellResult(ShellResult.EXIT_UNAVAILABLE, "fake: shell unavailable")
        val rule = synchronized(lock) { rules.lastOrNull { it.match(command) } }
        if (rule != null) return rule.handler(command)
        return builtin(command)
    }

    override suspend fun readFile(path: String, maxBytes: Int): String {
        if (path == BOOT_ID_PATH) {
            return if (bootIdReadable) bootId else ""
        }
        val bytes = synchronized(lock) { files[path] } ?: return ""
        val cap = maxBytes.coerceAtLeast(1)
        val start = (bytes.size - cap).coerceAtLeast(0)
        return String(bytes, start, bytes.size - start, Charsets.UTF_8)
    }

    override suspend fun writeFile(path: String, bytes: ByteArray, mode: Int): Boolean {
        synchronized(lock) { commandLog.add("[write] $path") }
        if (!available) return false
        putFile(path, bytes, mode)
        return true
    }

    override suspend fun isRootActive(): Boolean = available && rootActive

    override suspend fun readDeviceProps(): Map<String, String> = if (available) deviceProps else emptyMap()

    private fun builtin(command: String): ShellResult {
        val trimmed = command.trim()
        return when {
            trimmed == "uname -r" || trimmed.contains("uname -r") -> ShellResult.ok("$kernelRelease\n")
            trimmed == "getenforce" -> ShellResult.ok("$selinuxMode\n")
            trimmed.contains("/proc/modules") -> ShellResult.ok(modulesContent)
            trimmed.contains("-c id") -> if (rootActive) ShellResult.ok(suIdOutput) else ShellResult(1, "")
            trimmed.startsWith("sha256sum") -> sha256sum(trimmed)
            else -> ShellResult.ok("")
        }
    }

    private fun sha256sum(command: String): ShellResult {
        val quoted = Regex("'([^']+)'").findAll(command).map { it.groupValues[1] }.toList()
        val lines = ArrayList<String>()
        quoted.forEach { path ->
            val bytes = synchronized(lock) { files[path] }
            if (bytes != null) lines.add("${sha256Hex(bytes)}  $path")
        }
        if (lines.isEmpty()) return ShellResult(1, "")
        return ShellResult.ok(lines.joinToString("\n", postfix = "\n"))
    }

    companion object {
        const val BOOT_ID_PATH = "/proc/sys/kernel/random/boot_id"
        const val DEFAULT_SU_ID_OUTPUT = "uid=0(root) gid=0(root) groups=0(root) context=u:r:su:s0\n"

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        fun sha256Bytes(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

        fun defaultDeviceProps(
            model: String = "V2425A",
            device: String = "PD2425",
            marketName: String = "iQOO Neo10",
            release: String = "17",
            sdk: Int = 37,
        ): Map<String, String> = linkedMapOf(
            "ro.product.manufacturer" to "vivo",
            "ro.product.model" to model,
            "ro.product.device" to device,
            "ro.product.name" to device,
            "ro.vivo.market.name" to marketName,
            "ro.vivo.os.version" to "7",
            "ro.build.version.release" to release,
            "ro.build.version.sdk" to sdk.toString(),
            "ro.build.fingerprint" to "vivo/$device/$device:17/TP1A.261005.001/17.2.15.3:user/release-keys",
            "ro.build.display.id" to "PD2425_A_17.2.15.3.W10",
        )
    }
}
