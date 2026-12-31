package com.onetap.root.core.engine

import com.onetap.root.core.data.FakeDeviceInfoProvider
import com.onetap.root.core.data.MapPayloadSource
import com.onetap.root.core.data.PayloadSource
import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.RootStepState
import com.onetap.root.core.shell.FakeShellExecutor
import com.onetap.root.core.shell.ShellExecutor
import com.onetap.root.core.shell.ShellResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections

class DefaultRootEngineTest {

    // ---------------------------------------------------------------- harness

    private class Harness(
        payload: Map<String, ByteArray> = TestExploit.bindablePayload(),
        val shell: FakeShellExecutor = FakeShellExecutor(),
        baseConfig: RootEngineConfig = TestExploit.engineConfig(),
        val provider: FakeDeviceInfoProvider = FakeDeviceInfoProvider(),
        payloadSource: PayloadSource = MapPayloadSource(payload),
    ) {
        val config: RootEngineConfig = baseConfig
        val engine = DefaultRootEngine(
            shell = shell,
            payload = payloadSource,
            deviceInfoProvider = provider,
            config = config,
            computeDispatcher = Dispatchers.Unconfined,
        )
        val events: MutableList<RootEvent> = Collections.synchronizedList(ArrayList())
        val logEvents: List<RootEvent.Log> get() = events.filterIsInstance<RootEvent.Log>()
        val stageEvents: List<RootStage> get() = events.filterIsInstance<RootEvent.Stage>().map { it.stage }
        val bootConsumedEvents: Int get() = events.count { it is RootEvent.BootConsumed }

        var probeOutput: String = TestExploit.probeOk()
        var leakOutputs: ArrayDeque<String> = ArrayDeque(listOf(TestExploit.LEAK_OK))
        var chainLog: String = TestExploit.CHAIN_LOG_OK
        var chainDone: String? = "0"
        var launchExit: Int = 0
        var launchOutput: String = "${PayloadContract.LAUNCH_MARKER}\n"
        var onLaunched: (() -> Unit)? = null

        init {
            shell.onCommandContaining(" probe --profile") { ShellResult.ok(probeOutput) }
            shell.onCommandContaining(" leak --profile") {
                ShellResult.ok(leakOutputs.removeFirstOrNull() ?: "P99491_LEAK_FAIL\n")
            }
            shell.onCommandContaining("setsid sh -c") {
                shell.putFile("${TestExploit.WORK_DIR}/chain.log", chainLog)
                chainDone?.let { shell.putFile("${TestExploit.WORK_DIR}/chain.done", "$it\n") }
                onLaunched?.invoke()
                ShellResult(launchExit, launchOutput)
            }
        }

        suspend fun run(): RootRunResult = engine.run { event -> events.add(event) }

        fun logsText(): String = logEvents.joinToString("\n") { it.text }
    }

    private fun RootRunResult.failure(): RootRunResult.Failure = this as? RootRunResult.Failure
        ?: throw AssertionError("expected Failure, got $this")

    private fun RootRunResult.success(): RootRunResult.Success = this as? RootRunResult.Success
        ?: throw AssertionError("expected Success, got $this")

    private fun assertProgressMonotonic(h: Harness) {
        var last = -1f
        h.events.filterIsInstance<RootEvent.Progress>().forEach {
            assertTrue("progress went backwards: ${it.fraction} < $last", it.fraction >= last)
            last = it.fraction
        }
    }

    // ---------------------------------------------------------------- happy paths

    @Test
    fun `happy path with on-device binding reaches SUCCESS and stages all artifacts`() = runBlocking {
        val h = Harness()
        h.onLaunched = {
            h.shell.modulesContent = TestExploit.MODULES_LIVE
            h.shell.rootActive = true
        }

        val result = h.run().success()

        assertEquals(TestExploit.SLIDE, result.slide)
        assertTrue(result.selinuxEnforcing)
        assertTrue(result.rootIdOutput.contains("uid=0(root)"))

        // Stage sequence in order, ending with DONE.
        val stages = h.stageEvents
        val expectedPrefix = listOf(
            RootStage.DEVICE_CHECK,
            RootStage.CALIBRATION,
            RootStage.UAF_CHAIN,
            RootStage.VENDOR_GATE,
            RootStage.LOAD_KERNELSU,
            RootStage.VERIFY,
            RootStage.DONE,
        )
        assertEquals(expectedPrefix, stages.distinct())
        assertEquals(1, h.bootConsumedEvents)
        assertProgressMonotonic(h)
        assertEquals(1f, h.events.filterIsInstance<RootEvent.Progress>().last().fraction)
        assertTrue(h.events.filterIsInstance<RootEvent.Slide>().any { it.slide == TestExploit.SLIDE })

        // Logs reflect the chain output with sensible severities.
        val logs = h.logsText()
        assertTrue(logs.contains("STAGE_OK"))
        assertTrue(logs.contains("P99491_RUN_OK"))
        assertTrue(h.logEvents.any { it.text == "STAGE_OK" && it.level == LogLevel.SUCCESS })
        assertTrue(h.logEvents.any { it.text.contains("selinux permissive window confirmed") })
        assertTrue(h.logEvents.none { it.level == LogLevel.ERROR })

        // Staged payload + derived artifacts.
        val f = h.shell.filesSnapshot
        assertEquals(0x1ED, h.shell.fileMode("${TestExploit.TOOLS_DIR}/wacom99491"))
        assertEquals(0x1ED, h.shell.fileMode("${TestExploit.WORK_DIR}/stage.sh"))
        assertEquals(0x1ED, h.shell.fileMode("${TestExploit.WORK_DIR}/runner.sh"))
        assertEquals(0x1ED, h.shell.fileMode("${TestExploit.WORK_DIR}/ksud"))
        assertEquals(TestExploit.SLIDE + "\n", h.shell.fileText("${TestExploit.WORK_DIR}/slide.txt"))
        assertEquals("fake-boot-id-0001\n", h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        assertEquals("fake-boot-id-0001\n", h.shell.fileText("${TestExploit.STATE_DIR}/boot.loaded"))

        val koBound = h.shell.fileBytes("${TestExploit.WORK_DIR}/ko_bound.ko")!!
        val hdBound = h.shell.fileBytes("${TestExploit.WORK_DIR}/hd_bound.ko")!!
        assertTrue(PayloadContract.validateElf("ko_bound.ko", koBound, relocatable = true).isEmpty())
        assertTrue(PayloadContract.validateElf("hd_bound.ko", hdBound, relocatable = true).isEmpty())
        assertTrue(koBound.size > TestExploit.buildKernelSuKo().size) // grew by appended modinfo + relocated shdr
        assertEquals("cfg_off=112\n", h.shell.fileText("${TestExploit.WORK_DIR}/hd.cfg")) // .data @ 0x50 + vrhd_cfg @ 0x20
        assertTrue(h.shell.fileBytes("${TestExploit.WORK_DIR}/ko.sha.bin")!!.contentEquals(FakeShellExecutor.sha256Bytes(koBound)))
        assertTrue(h.shell.fileBytes("${TestExploit.WORK_DIR}/hd.sha.bin")!!.contentEquals(FakeShellExecutor.sha256Bytes(hdBound)))
        assertTrue(h.logsText().contains("ko_bound.ko bound: ksyms="))

        // runner.sh is the single-shot wrapper.
        val runner = h.shell.fileText("${TestExploit.WORK_DIR}/runner.sh")!!
        assertTrue(runner.contains("wacom99491\" run --profile"))
        assertTrue(runner.contains("--expect-slide"))

        // Commands: probe, leak, launch; never a kill.
        val cmds = h.shell.commands
        assertTrue(cmds.any { it.contains(" probe --profile ") })
        assertTrue(cmds.any { it.contains(" leak --profile ") })
        assertTrue(cmds.any { it.contains("setsid sh -c") })
        assertTrue(cmds.none { it.contains("kill") })
    }

    @Test
    fun `prebound payload skips on-device binding and uses payload hd_cfg`() = runBlocking {
        val h = Harness(TestExploit.preboundPayload())
        h.onLaunched = {
            h.shell.modulesContent = TestExploit.MODULES_LIVE
            h.shell.rootActive = true
        }

        h.run().success()

        val files = h.shell.filesSnapshot
        assertEquals("cfg_off=1024\n", h.shell.fileText("${TestExploit.WORK_DIR}/hd.cfg"))
        assertEquals(32, files.getValue("${TestExploit.WORK_DIR}/ko.sha.bin").size)
        assertEquals(32, files.getValue("${TestExploit.WORK_DIR}/hd.sha.bin").size)
        assertTrue(h.logsText().contains("pre-bound KO images"))
        assertFalse(h.logsText().contains("ko_bound.ko bound: ksyms="))
        assertTrue(files.containsKey("${TestExploit.WORK_DIR}/runner.sh"))
    }

    // ---------------------------------------------------------------- device guards

    @Test
    fun `unsupported kernel fails closed before anything is staged`() = runBlocking {
        val h = Harness(provider = FakeDeviceInfoProvider().apply { info = info.copy(kernelRelease = "6.1.999-other") })
        val failure = h.run().failure()
        assertEquals(RootErrorCode.UNSUPPORTED_KERNEL, failure.error.code)
        assertEquals(RootStage.DEVICE_CHECK, failure.error.stage)
        assertFalse(failure.error.retryable)
        assertFalse(failure.bootConsumed)
        assertTrue(h.shell.filesSnapshot.isEmpty())
        assertTrue(h.shell.commands.isEmpty())
        assertEquals(listOf(RootStage.DEVICE_CHECK, RootStage.FAILED), h.stageEvents)
    }

    @Test
    fun `unsupported model fails closed`() = runBlocking {
        val h = Harness(
            provider = FakeDeviceInfoProvider().apply {
                info = info.copy(model = "V2500A", device = "PD2500", marketName = "iQOO Neo11")
            },
        )
        val failure = h.run().failure()
        assertEquals(RootErrorCode.UNSUPPORTED_DEVICE, failure.error.code)
        assertEquals(RootStage.DEVICE_CHECK, failure.error.stage)
        assertFalse(failure.error.retryable)
    }

    @Test
    fun `selinux not enforcing fails closed`() = runBlocking {
        val h = Harness(provider = FakeDeviceInfoProvider().apply { info = info.copy(selinuxEnforcing = false) })
        val failure = h.run().failure()
        assertEquals(RootErrorCode.SELINUX_NOT_ENFORCING, failure.error.code)
        assertFalse(failure.bootConsumed)
    }

    @Test
    fun `already rooted or module already loaded is reported as ALREADY_ROOTED`() = runBlocking {
        val rooted = Harness(provider = FakeDeviceInfoProvider().apply { info = info.copy(rootActive = true) })
        assertEquals(RootErrorCode.ALREADY_ROOTED, rooted.run().failure().error.code)

        val loaded = Harness(shell = FakeShellExecutor(modulesContent = TestExploit.MODULES_LIVE))
        val failure = loaded.run().failure()
        assertEquals(RootErrorCode.ALREADY_ROOTED, failure.error.code)
        assertFalse(failure.bootConsumed)
    }

    @Test
    fun `unavailable shizuku fails at IDLE and is retryable`() = runBlocking {
        val h = Harness(shell = FakeShellExecutor(available = false))
        val failure = h.run().failure()
        assertEquals(RootErrorCode.SHIZUKU_UNAVAILABLE, failure.error.code)
        assertEquals(RootStage.IDLE, failure.error.stage)
        assertTrue(failure.error.retryable)
        assertFalse(failure.bootConsumed)
        assertEquals(listOf(RootStage.FAILED), h.stageEvents)
    }

    @Test
    fun `boot already attempted this boot is refused and marks bootConsumed`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.putFile("${TestExploit.STATE_DIR}/boot.attempted", shell.bootId + "\n")
        val h = Harness(shell = shell)
        val failure = h.run().failure()
        assertEquals(RootErrorCode.ALREADY_ATTEMPTED, failure.error.code)
        assertEquals(RootStage.DEVICE_CHECK, failure.error.stage)
        assertFalse(failure.error.retryable)
        assertTrue(failure.bootConsumed)
        // Only the read-only module check ran; nothing was staged, probed, leaked or launched.
        assertTrue(h.shell.commands.none { it.contains(" probe ") || it.contains(" leak ") || it.contains("setsid") })
        assertTrue(h.shell.commands.all { it.contains("/proc/modules") })

        // Legacy poison marker from a previous tool attempt in the same boot.
        val shell2 = FakeShellExecutor()
        shell2.putFile(DefaultRootEngine.LEGACY_POISON_MARKER, shell2.bootId)
        val failure2 = Harness(shell = shell2).run().failure()
        assertEquals(RootErrorCode.ALREADY_ATTEMPTED, failure2.error.code)
        assertTrue(failure2.bootConsumed)

        // Marker from another boot does not block.
        val shell3 = FakeShellExecutor()
        shell3.putFile("${TestExploit.STATE_DIR}/boot.attempted", "older-boot-id\n")
        val h3 = Harness(shell = shell3)
        h3.onLaunched = { h3.shell.modulesContent = TestExploit.MODULES_LIVE; h3.shell.rootActive = true }
        h3.run().success()
        Unit
    }

    @Test
    fun `unreadable boot id is a retryable device check failure`() = runBlocking {
        val h = Harness(shell = FakeShellExecutor(bootIdReadable = false))
        val failure = h.run().failure()
        assertEquals(RootErrorCode.BOOT_ID_UNREADABLE, failure.error.code)
        assertEquals(RootStage.DEVICE_CHECK, failure.error.stage)
        assertTrue(failure.error.retryable)
        assertFalse(failure.bootConsumed)
    }

    // ---------------------------------------------------------------- payload / calibration

    @Test
    fun `missing payload files fail with PAYLOAD_MISSING and do not consume the boot`() = runBlocking {
        val h = Harness(TestExploit.bindablePayload() - "stage.sh")
        val failure = h.run().failure()
        assertEquals(RootErrorCode.PAYLOAD_MISSING, failure.error.code)
        assertEquals(RootStage.CALIBRATION, failure.error.stage)
        assertTrue(failure.error.retryable)
        assertFalse(failure.bootConsumed)
        assertTrue(failure.error.message.contains("stage.sh"))
        assertNull(h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        assertTrue(h.shell.commands.none { it.contains("setsid") })
    }

    @Test
    fun `invalid payload content fails with PAYLOAD_INVALID before any write`() = runBlocking {
        val bad = TestExploit.bindablePayload().toMutableMap()
        bad["wacom99491"] = ByteArray(2048) { 0x41 }
        val h = Harness(bad)
        val failure = h.run().failure()
        assertEquals(RootErrorCode.PAYLOAD_INVALID, failure.error.code)
        assertEquals(RootStage.CALIBRATION, failure.error.stage)
        assertTrue(failure.error.message.contains("wacom99491"))
        assertTrue(failure.error.retryable)
        assertTrue(h.shell.filesSnapshot.isEmpty())
    }

    @Test
    fun `profile release mismatch is CALIBRATION_MISMATCH`() = runBlocking {
        val payload = TestExploit.bindablePayload().toMutableMap()
        payload["target.conf"] = TestExploit.targetConf(release = "6.1.0-other").toByteArray()
        val h = Harness(payload)
        val failure = h.run().failure()
        assertEquals(RootErrorCode.CALIBRATION_MISMATCH, failure.error.code)
        assertEquals(RootStage.CALIBRATION, failure.error.stage)
        assertTrue(failure.error.retryable)
        assertFalse(failure.bootConsumed)
        assertTrue(h.shell.commands.none { it.contains("probe") })
    }

    @Test
    fun `missing binding parameters in ko properties is PAYLOAD_INVALID`() = runBlocking {
        val payload = TestExploit.bindablePayload().toMutableMap()
        payload["ko.properties"] = "module_size=0\nrelease=6.1.172-android14-11-maybe-dirty\nvermagic=x\n".toByteArray()
        val h = Harness(payload)
        val failure = h.run().failure()
        assertEquals(RootErrorCode.PAYLOAD_INVALID, failure.error.code)
        assertTrue(failure.error.message.contains("binding parameters"))
    }

    @Test
    fun `probe failure is retryable and stops before leak`() = runBlocking {
        val h = Harness()
        h.probeOutput = TestExploit.probeOk().replace("uid=2000", "uid=0")
        val failure = h.run().failure()
        assertEquals(RootErrorCode.PROBE_FAILED, failure.error.code)
        assertEquals(RootStage.CALIBRATION, failure.error.stage)
        assertTrue(failure.error.retryable)
        assertFalse(failure.bootConsumed)
        assertTrue(h.shell.commands.none { it.contains(" leak ") })
        assertEquals(listOf(RootStage.DEVICE_CHECK, RootStage.CALIBRATION, RootStage.FAILED), h.stageEvents)
    }

    @Test
    fun `probe resource gates reject fresh boot and low memory as retryable`() = runBlocking {
        val fresh = Harness()
        fresh.probeOutput = TestExploit.probeOk().replace("uptime_sec=200", "uptime_sec=10")
        val f1 = fresh.run().failure()
        assertEquals(RootErrorCode.PROBE_FAILED, f1.error.code)
        assertTrue(f1.error.retryable)
        assertTrue(f1.error.message.contains("uptime"))

        val lowMem = Harness()
        lowMem.probeOutput = TestExploit.probeOk().replace("mem_available_kb_exact=4000000", "mem_available_kb_exact=100000")
        val f2 = lowMem.run().failure()
        assertEquals(RootErrorCode.PROBE_FAILED, f2.error.code)
        assertTrue(f2.error.message.contains("memory"))
        assertTrue(lowMem.shell.commands.none { it.contains(" leak ") })
    }

    // ---------------------------------------------------------------- leak

    @Test
    fun `slide leak retries read-only failures and succeeds on the last attempt`() = runBlocking {
        val h = Harness()
        h.leakOutputs = ArrayDeque(listOf("P99491_LEAK_FAIL\n", "[!] leak: tracefs kmem events unavailable\n", TestExploit.LEAK_OK))
        h.onLaunched = { h.shell.modulesContent = TestExploit.MODULES_LIVE; h.shell.rootActive = true }

        val result = h.run().success()

        assertEquals(TestExploit.SLIDE, result.slide)
        assertEquals(3, h.shell.commands.count { it.contains(" leak --profile ") })
        assertTrue(h.logsText().contains("slide leak attempt 1/3 failed"))
        assertTrue(h.logEvents.any { it.text.contains("slide leak attempt") && it.level == LogLevel.WARN })
    }

    @Test
    fun `slide leak exhaustion is retryable in the same boot`() = runBlocking {
        val h = Harness()
        h.leakOutputs = ArrayDeque(listOf("P99491_LEAK_FAIL\n", "P99491_SLIDE=0x23bb000001\n", "garbage"))
        val failure = h.run().failure()
        assertEquals(RootErrorCode.SLIDE_LEAK_FAILED, failure.error.code)
        assertEquals(RootStage.CALIBRATION, failure.error.stage)
        assertTrue(failure.error.retryable)
        assertFalse(failure.bootConsumed)
        assertEquals(3, h.shell.commands.count { it.contains(" leak --profile ") })
        assertTrue(h.shell.commands.none { it.contains("setsid") })
        assertNull(h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        assertEquals(0, h.bootConsumedEvents)
    }

    // ---------------------------------------------------------------- KO binding

    @Test
    fun `ko binding failure is retryable and does not consume the boot`() = runBlocking {
        val payload = TestExploit.bindablePayload().toMutableMap()
        // ksyms missing commit_creds -> bindKernelSu must fail closed.
        payload["ksyms.txt"] = TestExploit.ksymsText(
            extra = mapOf(
                "kallsyms_lookup_name" to TestExploit.KALLSYMS_LOOKUP,
                "aarch64_insn_patch_text" to TestExploit.PATCH_TEXT,
            ),
        ).toByteArray()
        val h = Harness(payload)
        val failure = h.run().failure()
        assertEquals(RootErrorCode.KO_BIND_FAILED, failure.error.code)
        assertEquals(RootStage.CALIBRATION, failure.error.stage)
        assertTrue(failure.error.retryable)
        assertFalse(failure.bootConsumed)
        assertTrue(failure.error.message.contains("unresolved symbols"))
        assertTrue(failure.error.message.contains("commit_creds"))
        assertTrue(h.shell.commands.none { it.contains("setsid") })
        assertNull(h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        assertEquals(0, h.bootConsumedEvents)
    }

    // ---------------------------------------------------------------- chain outcomes (all consumed)

    @Test
    fun `gate failure is diagnosed as GATE_FAILED at VENDOR_GATE`() = runBlocking {
        val h = Harness()
        h.chainLog = TestExploit.CHAIN_LOG_GATE_FAILED
        h.chainDone = "20"

        val failure = h.run().failure()

        assertEquals(RootErrorCode.GATE_FAILED, failure.error.code)
        assertEquals(RootStage.VENDOR_GATE, failure.error.stage)
        assertFalse(failure.error.retryable)
        assertTrue(failure.bootConsumed)
        assertEquals(1, h.bootConsumedEvents)
        assertTrue(h.stageEvents.contains(RootStage.VENDOR_GATE))
        assertEquals(RootStage.FAILED, h.stageEvents.last())
        assertTrue(h.logEvents.any { it.text.contains("module-load gate still closed") })
        assertEquals("fake-boot-id-0001\n", h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        assertNull(h.shell.fileText("${TestExploit.STATE_DIR}/boot.loaded"))
        assertProgressMonotonic(h)
    }

    @Test
    fun `parked chain is diagnosed as EXPLOIT_PARKED and warns not to kill processes`() = runBlocking {
        val h = Harness()
        h.chainLog = "CHAIN_START uid=2000 slide=0x23bb000000\n[+] selinux permissive window not confirmed\n" +
            "[!] run failed after cred patch; child left parked (do NOT kill); enforce_file=1\nP99491_RUN_PARKED\n"
        h.chainDone = "30"
        val failure = h.run().failure()
        assertEquals(RootErrorCode.EXPLOIT_PARKED, failure.error.code)
        assertEquals(RootStage.UAF_CHAIN, failure.error.stage)
        assertTrue(failure.error.message.contains("Do NOT kill"))
        assertTrue(failure.bootConsumed)
        assertTrue(failure.error.detail.orEmpty().contains("P99491_RUN_PARKED"))
    }

    @Test
    fun `load failure is diagnosed as LOAD_KERNELSU_FAILED`() = runBlocking {
        val h = Harness()
        h.chainLog = """
            CHAIN_START uid=2000 slide=0x23bb000000
            [+] selinux permissive window confirmed (initialized preserved)
            [stage] root-side vendor gate open
            [gate] module_notify_list head=0 verified
            [gate-mode] gate_open_all rc=0
            [stage] gate rc=0
            [stage] calling finit_module via loadko
            [load] init_module(/data/local/tmp/onetap/work/ko_bound.ko, 487920 bytes) r=-1 errno=1 (Operation not permitted)
            [stage] loadko rc=1
            [stage] kernelsu module did not become live
            [stage] after enforce restore: Enforcing
            P99491_RUN_FAIL
        """.trimIndent() + "\n"
        h.chainDone = "20"
        val failure = h.run().failure()
        assertEquals(RootErrorCode.LOAD_KERNELSU_FAILED, failure.error.code)
        assertEquals(RootStage.LOAD_KERNELSU, failure.error.stage)
        assertTrue(h.stageEvents.contains(RootStage.LOAD_KERNELSU))
        assertTrue(failure.bootConsumed)
    }

    @Test
    fun `chain OK but unverified root is VERIFY_FAILED`() = runBlocking {
        // No onLaunched state change: module not live, su not root although the log says OK.
        val h = Harness()
        h.chainLog = TestExploit.CHAIN_LOG_OK
        h.chainDone = "0"
        val failure = h.run().failure()
        assertEquals(RootErrorCode.VERIFY_FAILED, failure.error.code)
        assertEquals(RootStage.VERIFY, failure.error.stage)
        assertFalse(failure.error.retryable)
        assertTrue(failure.bootConsumed)
        assertTrue(h.shell.commands.any { it.contains("-c id") })
    }

    @Test
    fun `module live and su root but SELinux permissive is ENFORCE_RESTORE_FAILED`() = runBlocking {
        val h = Harness()
        h.onLaunched = {
            h.shell.modulesContent = TestExploit.MODULES_LIVE
            h.shell.rootActive = true
            h.shell.selinuxMode = "Permissive"
        }
        h.chainLog = TestExploit.CHAIN_LOG_OK.replace("[stage] after enforce restore: file=1 getenforce=Enforcing", "")
        h.chainDone = "0"
        val failure = h.run().failure()
        assertEquals(RootErrorCode.ENFORCE_RESTORE_FAILED, failure.error.code)
        assertEquals(RootStage.VERIFY, failure.error.stage)
        assertTrue(failure.bootConsumed)
    }

    @Test
    fun `chain timeout is TIMEOUT with boot consumed and no kill`() = runBlocking {
        val h = Harness(baseConfig = TestExploit.engineConfig(timeoutMs = 150L, pollMs = 15L))
        h.chainDone = null
        h.chainLog = "CHAIN_START uid=2000 slide=0x23bb000000\n[  131.256] [cred] attempt=0 child=17270 raw=49152 hits=3 cred=0xffffff88380ce840\n"
        val started = System.nanoTime()
        val failure = h.run().failure()
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(RootErrorCode.TIMEOUT, failure.error.code)
        assertEquals(RootStage.UAF_CHAIN, failure.error.stage)
        assertFalse(failure.error.retryable)
        assertTrue(failure.bootConsumed)
        assertTrue("elapsed ${elapsedMs}ms", elapsedMs >= 120)
        assertTrue(h.logsText().contains("chain.done not found"))
        assertTrue(h.logsText().contains("CHAIN_START"))
        assertTrue(h.shell.commands.none { it.contains("kill") })
        assertNull(h.shell.fileText("${TestExploit.WORK_DIR}/chain.done"))
    }

    @Test
    fun `launch failure reserves the boot and is not retryable`() = runBlocking {
        val h = Harness()
        h.launchOutput = "" // marker missing -> engine treats launch as failed
        val failure = h.run().failure()
        assertEquals(RootErrorCode.CHAIN_LAUNCH_FAILED, failure.error.code)
        assertEquals(RootStage.UAF_CHAIN, failure.error.stage)
        assertFalse(failure.error.retryable)
        assertTrue(failure.bootConsumed)
        assertEquals(1, h.bootConsumedEvents)
        assertEquals("fake-boot-id-0001\n", h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        assertNull(h.shell.fileText("${TestExploit.STATE_DIR}/boot.loaded"))
        assertProgressMonotonic(h)
    }

    @Test
    fun `unexpected payload exception becomes UNKNOWN failure and bootConsumed false`() = runBlocking {
        val throwing = object : PayloadSource {
            override suspend fun names(): Set<String> = throw IllegalStateException("disk on fire")
            override suspend fun read(name: String): ByteArray? = null
        }
        val h = Harness(payloadSource = throwing)
        val failure = h.run().failure()
        assertEquals(RootErrorCode.UNKNOWN, failure.error.code)
        assertFalse(failure.bootConsumed)
        assertTrue(failure.error.retryable)
        assertTrue(failure.error.message.contains("disk on fire"))
        assertTrue(h.stageEvents.last() == RootStage.FAILED)
    }

    // ---------------------------------------------------------------- cancellation

    @Test
    fun `cancellation before boot consumption aborts read-only leak without side effects`() = runBlocking {
        val h = Harness()
        h.shell.beforeCommand = { cmd -> if (cmd.contains(" leak --profile")) awaitCancellation() }

        var cancelled = false
        val job = launch(Dispatchers.Default) {
            try {
                h.run()
            } catch (e: CancellationException) {
                cancelled = true
            }
        }
        withTimeout(5_000) {
            while (h.shell.commands.none { it.contains(" leak --profile") }) delay(5)
        }
        job.cancelAndJoin()

        assertTrue(cancelled)
        assertEquals(0, h.bootConsumedEvents)
        assertNull(h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        assertTrue(h.shell.commands.none { it.contains("setsid") })
        assertTrue(h.shell.filesSnapshot.keys.none { it.contains("boot.attempted") })
    }

    @Test
    fun `cancellation during chain wait emits BootConsumed and leaves the chain untouched`() = runBlocking {
        val h = Harness(baseConfig = TestExploit.engineConfig(timeoutMs = 10_000L, pollMs = 20L))
        h.chainDone = null
        h.chainLog = "CHAIN_START uid=2000 slide=0x23bb000000\n[  131.256] [cred] attempt=0 child=17270 raw=49152 hits=3 cred=0xffffff88380ce840\n"
        val launched = CompletableDeferred<Unit>()
        h.onLaunched = { launched.complete(Unit) }

        var result: Result<RootRunResult>? = null
        val job = launch(Dispatchers.Default) {
            result = runCatching { h.run() }
        }
        withTimeout(5_000) { launched.await() }
        withTimeout(5_000) {
            while (h.logEvents.none { it.text.startsWith("CHAIN_START") }) delay(5)
        }
        val commandsBeforeCancel = h.shell.commands.size
        job.cancelAndJoin()

        assertTrue("engine job must finish as cancelled", result!!.exceptionOrNull() is CancellationException)
        assertEquals(1, h.bootConsumedEvents)
        assertTrue(h.stageEvents.contains(RootStage.UAF_CHAIN))
        assertFalse(h.stageEvents.contains(RootStage.FAILED))
        assertEquals("fake-boot-id-0001\n", h.shell.fileText("${TestExploit.STATE_DIR}/boot.attempted"))
        // Chain was launched detached; its done marker was never fabricated and no kill was issued.
        assertNull(h.shell.fileText("${TestExploit.WORK_DIR}/chain.done"))
        val after = h.shell.commands.drop(commandsBeforeCancel)
        assertTrue(after.none { it.contains("kill") || it.contains("pkill") })
        assertTrue(h.shell.commands.none { it.contains("kill") })
    }
}
