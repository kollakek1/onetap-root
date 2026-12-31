package com.onetap.root.core.shell

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

class ShizukuShellExecutorTest {

    // ---------------------------------------------------------------- fakes

    private class FakeTransport(
        var binderAlive: Boolean = true,
        var permission: Boolean = true,
        var handler: (Array<String>) -> Process? = { null },
    ) : ShizukuTransport {
        val permissionRequests = ArrayList<Int>()
        val startedCommands = ArrayList<Array<String>>()
        override val isBinderAlive: Boolean get() = binderAlive
        override val hasPermission: Boolean get() = binderAlive && permission
        override fun requestPermission(requestCode: Int) {
            permissionRequests.add(requestCode)
        }
        override fun startProcess(command: Array<String>, env: Array<String>?, dir: String?): Process? {
            startedCommands.add(command)
            return handler(command)
        }
    }

    private class FakeProcess(
        private val stdout: ByteArray = ByteArray(0),
        private val stderr: ByteArray = ByteArray(0),
        private val exitCode: Int = 0,
        private val blockWait: Boolean = false,
        private val stdinSink: ByteArrayOutputStream? = null,
        private val onDestroy: (() -> Unit)? = null,
    ) : Process() {
        @Volatile var destroyed = false
        @Volatile var destroyedCount = 0
        private val out = ByteArrayInputStream(stdout)
        private val err = ByteArrayInputStream(stderr)
        private val latch = CountDownLatch(if (blockWait) 1 else 0)
        private val stdin = ByteArrayOutputStream()

        override fun getOutputStream(): OutputStream = stdin
        override fun getInputStream(): InputStream = out
        override fun getErrorStream(): InputStream = err

        override fun waitFor(): Int {
            latch.await()
            runCatching { if (stdinSink != null) stdinSink.write(stdin.toByteArray()) }
            return exitCode
        }

        override fun waitFor(timeout: Long, unit: java.util.concurrent.TimeUnit): Boolean = !blockWait

        override fun exitValue(): Int = if (latch.count == 0L) exitCode else throw IllegalThreadStateException()

        override fun destroy() {
            destroyed = true
            destroyedCount++
            runCatching { if (stdinSink != null) stdinSink.write(stdin.toByteArray()) }
            latch.countDown()
        }

        override fun isAlive(): Boolean = latch.count > 0L && !destroyed
    }

    private fun out(text: String) = text.toByteArray(Charsets.UTF_8)

    private fun executor(transport: FakeTransport) = ShizukuShellExecutor(transport, Dispatchers.IO)

    // ---------------------------------------------------------------- availability

    @Test
    fun `isAvailable reflects binder and permission`() {
        runBlocking {
            assertTrue(executor(FakeTransport(binderAlive = true, permission = true)).isAvailable())
            assertFalse(executor(FakeTransport(binderAlive = true, permission = false)).isAvailable())
            assertFalse(executor(FakeTransport(binderAlive = false, permission = true)).isAvailable())
        }
    }

    @Test
    fun `reflective transport fails closed when Shizuku is absent or not running`() {
        val transport = ReflectiveShizukuTransport()
        assertFalse(transport.isBinderAlive)
        assertFalse(transport.hasPermission)
        assertNull(transport.startProcess(arrayOf("sh", "-c", "id"), null, null))
        transport.requestPermission(1) // must never throw
    }

    @Test
    fun `requestPermission delegates to the transport`() {
        val transport = FakeTransport()
        executor(transport).requestPermission(42)
        assertEquals(listOf(42), transport.permissionRequests)
    }

    // ---------------------------------------------------------------- exec

    @Test
    fun `exec runs sh -c captures stdout stderr and exit code`() = runBlocking {
        val transport = FakeTransport(handler = { FakeProcess(stdout = out("hello\n"), stderr = out("[!] warn\n"), exitCode = 3) })
        val result = executor(transport).exec("echo hi", 1_000L)
        assertEquals(3, result.exitCode)
        assertTrue(result.output.contains("hello"))
        assertTrue(result.output.contains("[!] warn"))
        assertArrayEquals(arrayOf("sh", "-c", "echo hi"), transport.startedCommands.single())
    }

    @Test
    fun `exec fails closed when binder is dead process is null or start throws`() = runBlocking {
        val dead = executor(FakeTransport(binderAlive = false))
        val r1 = dead.exec("id")
        assertEquals(ShellResult.EXIT_UNAVAILABLE, r1.exitCode)
        assertTrue(r1.isUnavailable)
        assertTrue(r1.output.contains("binder"))

        val noProcess = executor(FakeTransport(handler = { null }))
        val r2 = noProcess.exec("id")
        assertEquals(ShellResult.EXIT_UNAVAILABLE, r2.exitCode)
        assertTrue(r2.output.contains("process not started"))

        val throwing = executor(FakeTransport(handler = { throw SecurityException("permission denied") }))
        val r3 = throwing.exec("id")
        assertEquals(ShellResult.EXIT_UNAVAILABLE, r3.exitCode)
        assertTrue(r3.output.contains("SecurityException"))
    }

    @Test
    fun `exec timeout destroys the process and returns EXIT_TIMEOUT`() = runBlocking {
        val process = FakeProcess(blockWait = true, exitCode = 0)
        val transport = FakeTransport(handler = { process })
        val started = System.nanoTime()
        val result = executor(transport).exec("sleep 100", 60L)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(ShellResult.EXIT_TIMEOUT, result.exitCode)
        assertTrue(result.isTimeout)
        assertTrue(result.output.contains("[timeout after 60ms]"))
        assertTrue(process.destroyed)
        assertTrue("elapsed ${elapsedMs}ms", elapsedMs >= 40)
    }

    @Test
    fun `exec cancellation destroys the process and propagates CancellationException`() = runBlocking {
        val process = FakeProcess(blockWait = true)
        val transport = FakeTransport(handler = { process })
        val ex = executor(transport)
        var cancelled = false
        val job = launch(Dispatchers.Default) {
            try {
                ex.exec("sleep 100", 10_000L)
            } catch (e: CancellationException) {
                cancelled = true
            }
        }
        withTimeout(5_000) {
            while (transport.startedCommands.isEmpty()) delay(5)
        }
        delay(50) // let the executor reach waitFor
        job.cancel()
        withTimeout(5_000) { job.join() }
        assertTrue(cancelled)
        assertTrue(process.destroyed)
    }

    // ---------------------------------------------------------------- files

    @Test
    fun `readFile tails with quoted path and returns empty when unavailable`() = runBlocking {
        val transport = FakeTransport(handler = { FakeProcess(stdout = out("tail-output"), exitCode = 0) })
        val text = executor(transport).readFile("/data/local/tmp/a b/chain.log", 128)
        assertEquals("tail-output", text)
        val cmd = transport.startedCommands.single()
        assertEquals("sh", cmd[0])
        assertEquals("tail -c 128 '/data/local/tmp/a b/chain.log' 2>/dev/null", cmd[2])

        val dead = executor(FakeTransport(binderAlive = false))
        assertEquals("", dead.readFile("/x", 10))
    }

    @Test
    fun `writeFile streams bytes into a temp file and renames with the requested mode`() = runBlocking {
        val captured = ByteArrayOutputStream()
        val transport = FakeTransport(handler = { FakeProcess(exitCode = 0, stdinSink = captured) })
        val bytes = ByteArray(200_000) { (it * 31).toByte() }

        val ok = executor(transport).writeFile("/data/local/tmp/onetap/work/ko_bound.ko", bytes, 0x1A4)

        assertTrue(ok)
        assertTrue(captured.toByteArray().contentEquals(bytes))
        val cmd = transport.startedCommands.single()[2]
        assertTrue(cmd, cmd.startsWith("cat > '/data/local/tmp/onetap/work/ko_bound.ko.onetap-tmp'"))
        assertTrue(cmd, cmd.contains("chmod 644 '/data/local/tmp/onetap/work/ko_bound.ko.onetap-tmp'"))
        assertTrue(cmd, cmd.endsWith("mv -f '/data/local/tmp/onetap/work/ko_bound.ko.onetap-tmp' '/data/local/tmp/onetap/work/ko_bound.ko'"))
    }

    @Test
    fun `writeFile fails closed when the transport cannot start any process`() = runBlocking {
        val transport = FakeTransport(handler = { null })
        assertFalse(executor(transport).writeFile("/data/local/tmp/x", byteArrayOf(1, 2, 3), 0x1ED))
        assertFalse(executor(FakeTransport(binderAlive = false)).writeFile("/data/local/tmp/x", byteArrayOf(1), 0x1A4))
    }

    @Test
    fun `writeFile falls back to chunked base64 when streaming fails`() = runBlocking {
        // Streaming process exits non-zero -> executor appends base64 chunks and decodes them.
        val commands = ArrayList<String>()
        val transport = FakeTransport(handler = { argv ->
            val cmd = argv[2]
            commands.add(cmd)
            when {
                cmd.startsWith("cat > ") -> FakeProcess(exitCode = 1)
                cmd.startsWith(": > ") -> FakeProcess(exitCode = 0)
                cmd.startsWith("printf '%s' '") -> FakeProcess(exitCode = 0)
                cmd.startsWith("base64 -d < ") -> FakeProcess(exitCode = 0)
                else -> null
            }
        })
        val bytes = ByteArray(70_000) { (it and 0x7F).toByte() }
        assertTrue(executor(transport).writeFile("/data/local/tmp/onetap/work/ksud", bytes, 0x1ED))
        val appendCmds = commands.filter { it.startsWith("printf '%s' '") }
        assertEquals(2, appendCmds.size) // 70000 = 49152 + 20848 -> two chunks
        val decode = commands.last()
        assertTrue(decode.startsWith("base64 -d < '/data/local/tmp/onetap/work/ksud.onetap-b64'"))
        assertTrue(decode.contains("chmod 755"))
        assertTrue(decode.endsWith("exit \$rc"))
    }

    // ---------------------------------------------------------------- root / props

    @Test
    fun `isRootActive accepts only uid=0(root) from su -c id`() = runBlocking {
        val rootTransport = FakeTransport(handler = { FakeProcess(stdout = out("uid=0(root) gid=0(root) groups=0(root) context=u:r:su:s0\n"), exitCode = 0) })
        assertTrue(executor(rootTransport).isRootActive())
        assertEquals("sh", rootTransport.startedCommands.single()[0])
        assertEquals(ShizukuShellExecutor.ROOT_CHECK_COMMAND, rootTransport.startedCommands.single()[2])

        val shellTransport = FakeTransport(handler = { FakeProcess(stdout = out("uid=2000(shell) gid=2000(shell)\n"), exitCode = 0) })
        assertFalse(executor(shellTransport).isRootActive())

        val deniedTransport = FakeTransport(handler = { FakeProcess(stdout = out(""), exitCode = 127) })
        assertFalse(executor(deniedTransport).isRootActive())

        assertFalse(executor(FakeTransport(binderAlive = false)).isRootActive())
    }

    @Test
    fun `readDeviceProps queries getprop and parses key value output`() = runBlocking {
        val props = "ro.product.manufacturer=vivo\nro.product.model=V2425A\nro.product.device=PD2425\n" +
            "ro.build.version.release=17\nro.build.version.sdk=37\nro.vivo.market.name=iQOO Neo10\n" +
            "ro.build.fingerprint=vivo/PD2425/PD2425:17/TP1A/17.2.15.3:user/release-keys\n"
        val transport = FakeTransport(handler = { FakeProcess(stdout = out(props), exitCode = 0) })
        val map = executor(transport).readDeviceProps()
        assertEquals("V2425A", map["ro.product.model"])
        assertEquals("iQOO Neo10", map["ro.vivo.market.name"])
        assertEquals("17", map["ro.build.version.release"])
        val cmd = transport.startedCommands.single()[2]
        assertTrue(cmd.startsWith("for k in 'ro.product.manufacturer' 'ro.product.model'"))
        assertTrue(cmd.contains("getprop \"\$k\""))
    }

    @Test
    fun `parseProps tolerates CRLF values containing equals and skips empty values`() {
        val map = ShizukuShellExecutor.parseProps(
            "ro.product.model=V2425A\r\n" +
                "ro.build.fingerprint=a/b:17=test\r\n" +
                "ro.empty=\r\n" +
                "no_equals_line\r\n" +
                "=value\n" +
                "\n",
        )
        assertEquals(2, map.size)
        assertEquals("V2425A", map["ro.product.model"])
        assertEquals("a/b:17=test", map["ro.build.fingerprint"])
    }

    @Test
    fun `default constants match the contract`() {
        assertNotNull(ShizukuShellExecutor.DEVICE_PROP_KEYS.firstOrNull { it == "ro.product.model" })
        assertTrue(ShizukuShellExecutor.DEVICE_PROP_KEYS.contains("ro.build.fingerprint"))
        assertEquals(0x1A4, ShellExecutor.DEFAULT_FILE_MODE)
        assertEquals(0x1ED, ShellExecutor.MODE_EXECUTABLE)
        assertTrue(ShellResult.ok("x").isSuccess)
        assertTrue(ShellResult.failed("x", 2).exitCode == 2)
        assertTrue(ShellResult.failed("x", 2).isUnavailable.not())
        assertEquals(-3, ShellResult.EXIT_CANCELLED)
        assertEquals(-4, ShellResult.EXIT_UNAVAILABLE)
    }
}
