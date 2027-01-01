package com.onetap.root.core.shell

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.util.Base64

/**
 * [ShellExecutor] implementation that runs every command as uid 2000 through Shizuku.
 *
 * Design notes:
 * - No compile-time Shizuku dependency: all SDK access goes through [ShizukuTransport]
 *   (default [ReflectiveShizukuTransport]).
 * - Blocking waits use [runInterruptible]; on timeout or cancellation the local process
 *   handle is destroyed and `CancellationException` is rethrown.
 * - [writeFile] streams bytes into `cat > tmp` (efficient for multi-MB `ksud`) with a
 *   chunked base64 fallback when the streaming path fails.
 * - Never falls back to running commands as the app uid: without Shizuku every call
 *   fails closed with [ShellResult.EXIT_UNAVAILABLE].
 */
class ShizukuShellExecutor(
    private val transport: ShizukuTransport = ReflectiveShizukuTransport(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ShellExecutor {

    override suspend fun isAvailable(): Boolean =
        runCatching { transport.isBinderAlive && transport.hasPermission }.getOrDefault(false)

    /** Show the Shizuku permission dialog (call from an Activity/UI flow). */
    fun requestPermission(requestCode: Int = REQUEST_CODE) {
        runCatching { transport.requestPermission(requestCode) }
    }

    override suspend fun exec(command: String, timeoutMs: Long): ShellResult {
        if (!transport.isBinderAlive) {
            return ShellResult(ShellResult.EXIT_UNAVAILABLE, "shizuku: binder is not running")
        }
        return withContext(ioDispatcher) { runCommand(command, timeoutMs) }
    }

    override suspend fun readFile(path: String, maxBytes: Int): String {
        val cap = maxBytes.coerceAtLeast(1)
        val result = exec("tail -c $cap ${ShellQuote.quote(path)} 2>/dev/null", READ_TIMEOUT_MS)
        return if (result.exitCode < 0) "" else result.output
    }

    override suspend fun writeFile(path: String, bytes: ByteArray, mode: Int): Boolean {
        if (path.isEmpty() || !transport.isBinderAlive) return false
        return withContext(ioDispatcher) {
            if (writeStreaming(path, bytes, mode)) return@withContext true
            writeChunkedBase64(path, bytes, mode)
        }
    }

    override suspend fun isRootActive(): Boolean {
        if (!transport.isBinderAlive) return false
        // Two attempts: right after the exploit stage the freshly loaded KernelSU may be slow to
        // answer the first `su -c id`, and a single timeout must not make the app "forget" root.
        repeat(2) { attempt ->
            val result = exec(ROOT_CHECK_COMMAND, ROOT_CHECK_TIMEOUT_MS)
            if (result.isSuccess && RootIdentity.isRootIdOutput(result.output)) return true
            if (result.isUnavailable) return false
            if (attempt == 0) delay(300)
        }
        return false
    }

    override suspend fun readDeviceProps(): Map<String, String> {
        val keys = DEVICE_PROP_KEYS.joinToString(" ") { ShellQuote.quote(it) }
        val command = "for k in $keys; do printf '%s=' \"\$k\" 2>/dev/null; getprop \"\$k\" 2>/dev/null; done"
        val result = exec(command, PROPS_TIMEOUT_MS)
        return parseProps(result.output)
    }

    private suspend fun runCommand(command: String, timeoutMs: Long): ShellResult {
        val process = try {
            transport.startProcess(arrayOf("sh", "-c", command), null, null)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return ShellResult(ShellResult.EXIT_UNAVAILABLE, "shizuku: ${t.javaClass.simpleName}: ${t.message.orEmpty()}")
        } ?: return ShellResult(
            ShellResult.EXIT_UNAVAILABLE,
            "shizuku: process not started (binder dead, permission not granted or API missing)",
        )

        val output = StringBuilder()
        val stdoutPump = pump(process.inputStream, output)
        val stderrPump = pump(process.errorStream, output)
        return try {
            val exit = if (timeoutMs > 0) {
                withTimeoutOrNull(timeoutMs) { runInterruptible(ioDispatcher) { process.waitFor() } }
            } else {
                runInterruptible(ioDispatcher) { process.waitFor() }
            }
            if (exit == null) {
                runCatching { process.destroy() }
                stdoutPump.join(PUMP_JOIN_TIMEOUT_MS)
                stderrPump.join(PUMP_JOIN_TIMEOUT_MS)
                ShellResult(
                    ShellResult.EXIT_TIMEOUT,
                    synchronized(output) { output.toString() } + "\n[timeout after ${timeoutMs}ms]",
                )
            } else {
                stdoutPump.join(PUMP_JOIN_TIMEOUT_MS)
                stderrPump.join(PUMP_JOIN_TIMEOUT_MS)
                ShellResult(exit, synchronized(output) { output.toString() })
            }
        } catch (e: CancellationException) {
            runCatching { process.destroy() }
            throw e
        }
    }

    private suspend fun writeStreaming(path: String, bytes: ByteArray, mode: Int): Boolean {
        val tmp = "$path.onetap-tmp"
        val command = "cat > ${ShellQuote.quote(tmp)} && chmod ${mode.toString(8)} ${ShellQuote.quote(tmp)} " +
            "&& mv -f ${ShellQuote.quote(tmp)} ${ShellQuote.quote(path)}"
        val process = try {
            transport.startProcess(arrayOf("sh", "-c", command), null, null)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        } ?: return false

        val output = StringBuilder()
        val stdoutPump = pump(process.inputStream, output)
        val stderrPump = pump(process.errorStream, output)
        return try {
            val exit = withTimeoutOrNull(WRITE_TIMEOUT_MS) {
                runInterruptible(ioDispatcher) {
                    process.outputStream.use { stream -> stream.write(bytes) }
                }
                runInterruptible(ioDispatcher) { process.waitFor() }
            }
            if (exit == null) runCatching { process.destroy() }
            stdoutPump.join(PUMP_JOIN_TIMEOUT_MS)
            stderrPump.join(PUMP_JOIN_TIMEOUT_MS)
            exit == 0
        } catch (e: CancellationException) {
            runCatching { process.destroy() }
            throw e
        } catch (t: Throwable) {
            runCatching { process.destroy() }
            false
        }
    }

    /** Fallback for transports where stdin streaming is unreliable: chunked base64 append. */
    private suspend fun writeChunkedBase64(path: String, bytes: ByteArray, mode: Int): Boolean {
        val tmpB64 = "$path.onetap-b64"
        val tmpOut = "$path.onetap-tmp"
        val q = ShellQuote::quote
        if (!exec(": > ${q(tmpB64)}", 10_000L).isSuccess) return false

        // 48 KiB raw = 65536 base64 chars (multiple of 4 → safe to split on raw boundaries).
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + B64_RAW_CHUNK, bytes.size)
            val encoded = Base64.getEncoder().encodeToString(bytes.copyOfRange(offset, end))
            val append = exec("printf '%s' '$encoded' >> ${q(tmpB64)}", 15_000L)
            if (!append.isSuccess) return false
            offset = end
        }
        val finish = exec(
            "base64 -d < ${q(tmpB64)} > ${q(tmpOut)} && chmod ${mode.toString(8)} ${q(tmpOut)} " +
                "&& mv -f ${q(tmpOut)} ${q(path)}; rc=\$?; rm -f ${q(tmpB64)} ${q(tmpOut)}; exit \$rc",
            30_000L,
        )
        return finish.isSuccess
    }

    private fun pump(input: InputStream, sink: StringBuilder): Thread {
        val thread = Thread {
            runCatching {
                input.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(4096)
                    while (true) {
                        val read = reader.read(buffer)
                        if (read < 0) break
                        synchronized(sink) { sink.append(buffer, 0, read) }
                    }
                }
            }
        }
        thread.isDaemon = true
        thread.name = "onetap-shell-pump"
        thread.start()
        return thread
    }

    companion object {
        const val REQUEST_CODE = 1001
        const val ROOT_CHECK_COMMAND =
            "(su -c id 2>/dev/null || /system/bin/su -c id 2>/dev/null || /data/adb/ksu/bin/su -c id 2>/dev/null) 2>/dev/null"

        private const val ROOT_CHECK_TIMEOUT_MS = 12_000L
        private const val READ_TIMEOUT_MS = 8_000L
        private const val PROPS_TIMEOUT_MS = 10_000L
        private const val WRITE_TIMEOUT_MS = 60_000L
        private const val PUMP_JOIN_TIMEOUT_MS = 1_000L
        private const val B64_RAW_CHUNK = 48 * 1024

        /** Properties read by [readDeviceProps]; keep in sync with DeviceInfo fields. */
        val DEVICE_PROP_KEYS: List<String> = listOf(
            "ro.product.manufacturer",
            "ro.product.model",
            "ro.product.device",
            "ro.product.name",
            "ro.vivo.market.name",
            "ro.vivo.os.version",
            "ro.build.version.release",
            "ro.build.version.sdk",
            "ro.build.fingerprint",
            "ro.build.display.id",
        )

        /** Parses `key=value` lines printed by the device-properties command. */
        fun parseProps(output: String): Map<String, String> {
            val result = LinkedHashMap<String, String>()
            output.lineSequence().forEach { raw ->
                val line = raw.trimEnd('\r')
                val eq = line.indexOf('=')
                if (eq <= 0) return@forEach
                val key = line.substring(0, eq).trim()
                val value = line.substring(eq + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) result[key] = value
            }
            return result
        }
    }
}
