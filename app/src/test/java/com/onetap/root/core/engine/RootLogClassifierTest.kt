package com.onetap.root.core.engine

import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootLogClassifierTest {

    // ---------------------------------------------------------------- severity

    @Test
    fun `levelOf marks failures as ERROR`() {
        listOf(
            "[!] kernel 6.1.0 does not exactly match profile 6.1.172",
            "[stage] gate rc=13",
            "[stage] loadko rc=1",
            "[stage] SELinux did not return to Enforcing",
            "P99491_RUN_FAIL",
            "P99491_RUN_PARKED",
            "P99491_RUN_TIMEOUT",
            "P99491_LEAK_FAIL",
            "[gate] module-load gate still closed (init_module returns EPERM); refusing module load",
            "[gate-mode] gate_open_all rc=-1",
            "[stage] vendor gate open failed; restoring Enforcing",
            "[hd] vrhd helper load failed rc=1",
            "insmod: failed to load /data/local/tmp/junk.ko: Operation not permitted",
        ).forEach { line ->
            assertEquals("expected ERROR for: $line", LogLevel.ERROR, RootLogClassifier.levelOf(line))
        }
    }

    @Test
    fun `levelOf marks progress and verify markers as SUCCESS`() {
        listOf(
            "[+] tracefs(raw): timers=512 site=0xffffffe3c31a28f8 records=512",
            "[+] cred: child=17270 cred=0xffffff88380ce840 task=0xffffff8970363f00 site_low=0xe9760 recs=3",
            "[+] selinux permissive window confirmed (initialized preserved)",
            "[stage] kernelsu module Live:",
            "[stage] after enforce restore: file=1 getenforce=Enforcing",
            "STAGE_OK",
            "P99491_RUN_OK",
            "kernelsu_live=true",
            "uid=0(root) gid=0(root) groups=0(root)",
        ).forEach { line ->
            assertEquals("expected SUCCESS for: $line", LogLevel.SUCCESS, RootLogClassifier.levelOf(line))
        }
    }

    @Test
    fun `levelOf separates WARN DEBUG and INFO`() {
        assertEquals(LogLevel.WARN, RootLogClassifier.levelOf("sha256sum unavailable; skipping on-device checksum verification"))
        assertEquals(LogLevel.WARN, RootLogClassifier.levelOf("[stage] WARN: cp ksud to /data/adb/ksud failed"))
        assertEquals(LogLevel.WARN, RootLogClassifier.levelOf("[gate] bsp_security write_hash open skipped errno=2 (not present on build)"))
        assertEquals(LogLevel.DEBUG, RootLogClassifier.levelOf("[*] uaf: 3 input_dev candidate(s), touch node /dev/input/event10"))
        assertEquals(LogLevel.INFO, RootLogClassifier.levelOf("[stage] start uid=0 euid=0 ctx=u:r:shell:s0 getenforce=Permissive"))
        assertEquals(LogLevel.INFO, RootLogClassifier.levelOf("[stage] gate rc=0"))
        assertEquals(LogLevel.INFO, RootLogClassifier.levelOf("CHAIN_START uid=2000 slide=0x23bb000000"))
        assertEquals(LogLevel.DEBUG, RootLogClassifier.levelOf(""))
    }

    // ---------------------------------------------------------------- stage detection

    @Test
    fun `detectStage maps chain markers to pipeline stages`() {
        assertEquals(RootStage.UAF_CHAIN, RootLogClassifier.detectStage("CHAIN_START uid=2000 slide=0x23bb000000"))
        assertEquals(RootStage.UAF_CHAIN, RootLogClassifier.detectStage("[  131.202] [+] tracefs(raw): timers=512"))
        assertEquals(RootStage.UAF_CHAIN, RootLogClassifier.detectStage("[  131.256] [cred] attempt=0 child=17270"))
        assertEquals(RootStage.UAF_CHAIN, RootLogClassifier.detectStage("[+] selinux permissive window confirmed (initialized preserved)"))
        assertEquals(RootStage.UAF_CHAIN, RootLogClassifier.detectStage("[stage] start uid=0 euid=0 ctx=u:r:shell:s0 getenforce=Permissive"))
        assertEquals(RootStage.VENDOR_GATE, RootLogClassifier.detectStage("[stage] root-side vendor gate open"))
        assertEquals(RootStage.VENDOR_GATE, RootLogClassifier.detectStage("[  142.251] [gate-mode] uid=0 euid=0"))
        assertEquals(RootStage.VENDOR_GATE, RootLogClassifier.detectStage("[  142.854] [gate] module_notify_list head=0 verified"))
        assertEquals(RootStage.VENDOR_GATE, RootLogClassifier.detectStage("[stage] gate rc=0"))
        assertEquals(RootStage.VENDOR_GATE, RootLogClassifier.detectStage("[  154.987] [hd] load_module kprobe pre_handler zeroed and verified"))
        assertEquals(RootStage.LOAD_KERNELSU, RootLogClassifier.detectStage("[stage] calling finit_module via loadko"))
        assertEquals(RootStage.LOAD_KERNELSU, RootLogClassifier.detectStage("[  180.000] [load] init_module(/data/local/tmp/onetap/work/ko_bound.ko, 487920 bytes)"))
        assertEquals(RootStage.LOAD_KERNELSU, RootLogClassifier.detectStage("[stage] loadko rc=0"))
        assertEquals(RootStage.LOAD_KERNELSU, RootLogClassifier.detectStage("[stage] kernelsu module Live:"))
        assertEquals(RootStage.VERIFY, RootLogClassifier.detectStage("[stage] after enforce restore: file=1 getenforce=Enforcing"))
        assertEquals(RootStage.VERIFY, RootLogClassifier.detectStage("STAGE_OK"))
        assertEquals(RootStage.VERIFY, RootLogClassifier.detectStage("[child] stage script exit=0"))
        assertEquals(RootStage.VERIFY, RootLogClassifier.detectStage("P99491_RUN_OK"))
        assertEquals(RootStage.UAF_CHAIN, RootLogClassifier.detectStage("[*] uaf: 3 input_dev candidate(s)"))
        assertNull(RootLogClassifier.detectStage("random info line"))
        assertNull(RootLogClassifier.detectStage(""))
    }

    @Test
    fun `every line of the successful chain log is classified without ERROR and advances stages monotonically`() {
        var index = 0
        var lastStep = RootStage.UAF_CHAIN
        RootLogClassifier.detectStage("CHAIN_START")
        TestExploit.CHAIN_LOG_OK.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            assertFalse("unexpected ERROR for: $line", RootLogClassifier.levelOf(line) == LogLevel.ERROR)
            val detected = RootLogClassifier.detectStage(line)
            if (detected != null) {
                assertTrue("stage went backwards at: $line", detected.stepIndex >= lastStep.stepIndex)
                lastStep = detected
                index++
            }
        }
        assertTrue("expected stage transitions", index >= 4)
        assertEquals(RootStage.VERIFY, lastStep)
    }

    // ---------------------------------------------------------------- outcome

    @Test
    fun `outcome SUCCESS needs verified state even when log looks fine`() {
        assertEquals(
            RootOutcome.SUCCESS,
            RootLogClassifier.outcome(TestExploit.CHAIN_LOG_OK, 0, moduleLive = true, rootActive = true, selinuxEnforcing = true),
        )
        // Tail truncated: no markers but all checks passed.
        assertEquals(
            RootOutcome.SUCCESS,
            RootLogClassifier.outcome("", 0, moduleLive = true, rootActive = true, selinuxEnforcing = true),
        )
        // Markers say OK, but checks failed -> VERIFY_FAILED.
        assertEquals(
            RootOutcome.VERIFY_FAILED,
            RootLogClassifier.outcome(TestExploit.CHAIN_LOG_OK, 0, moduleLive = true, rootActive = false, selinuxEnforcing = true),
        )
        assertEquals(
            RootOutcome.VERIFY_FAILED,
            RootLogClassifier.outcome(TestExploit.CHAIN_LOG_OK, 0, moduleLive = false, rootActive = false, selinuxEnforcing = true),
        )
        // SELinux not restored -> ENFORCE_FAILED.
        assertEquals(
            RootOutcome.ENFORCE_FAILED,
            RootLogClassifier.outcome(TestExploit.CHAIN_LOG_OK, 0, moduleLive = true, rootActive = true, selinuxEnforcing = false),
        )
    }

    @Test
    fun `outcome distinguishes gate failure from generic exploit failure`() {
        assertEquals(
            RootOutcome.GATE_FAILED,
            RootLogClassifier.outcome(TestExploit.CHAIN_LOG_GATE_FAILED, 20, moduleLive = false, rootActive = false, selinuxEnforcing = true),
        )
        // Gate failure marker wins even when a parked marker is also present.
        assertEquals(
            RootOutcome.GATE_FAILED,
            RootLogClassifier.outcome("P99491_RUN_PARKED\n[gate] module-load gate still closed", 30),
        )
        // Same failure without gate markers -> generic FAILED.
        assertEquals(
            RootOutcome.FAILED,
            RootLogClassifier.outcome("[stage] full cap_bset missing; refusing module load\nP99491_RUN_FAIL", 20, false, false, true),
        )
        assertEquals(RootOutcome.FAILED, RootLogClassifier.outcome("no markers", 10))
    }

    @Test
    fun `outcome classifies parked load-fail enforce-fail and timeout`() {
        assertEquals(
            RootOutcome.PARKED,
            RootLogClassifier.outcome("[!] run failed after cred patch; child left parked (do NOT kill)\nP99491_RUN_PARKED", 30, false, false, true),
        )
        assertEquals(
            RootOutcome.LOAD_FAILED,
            RootLogClassifier.outcome("[stage] loadko rc=1\n[stage] kernelsu module did not become live\nP99491_RUN_FAIL", 20, false, false, true),
        )
        assertEquals(
            RootOutcome.LOAD_FAILED,
            RootLogClassifier.outcome("[stage] loadko rc=1\n[stage] kernelsu module did not become live", 20),
        )
        assertEquals(
            RootOutcome.ENFORCE_FAILED,
            RootLogClassifier.outcome("[stage] SELinux did not return to Enforcing\n", 23),
        )
        assertEquals(RootOutcome.TIMEOUT, RootLogClassifier.outcome("", 62))
        assertEquals(RootOutcome.TIMEOUT, RootLogClassifier.outcome("P99491_RUN_TIMEOUT\n", 0))
        assertEquals(RootOutcome.RUNNING, RootLogClassifier.outcome("CHAIN_START\n", null))
    }

    // ---------------------------------------------------------------- diagnose

    @Test
    fun `diagnose maps outcomes to stable error codes stages and retryability`() {
        RootLogClassifier.diagnose(RootOutcome.GATE_FAILED, RootStage.UAF_CHAIN, 20).let {
            assertEquals(RootErrorCode.GATE_FAILED, it.code)
            assertEquals(RootStage.VENDOR_GATE, it.stage)
            assertFalse(it.retryable)
        }
        RootLogClassifier.diagnose(RootOutcome.LOAD_FAILED, RootStage.UAF_CHAIN, 20).let {
            assertEquals(RootErrorCode.LOAD_KERNELSU_FAILED, it.code)
            assertEquals(RootStage.LOAD_KERNELSU, it.stage)
            assertFalse(it.retryable)
        }
        RootLogClassifier.diagnose(RootOutcome.ENFORCE_FAILED, RootStage.UAF_CHAIN, 0).let {
            assertEquals(RootErrorCode.ENFORCE_RESTORE_FAILED, it.code)
            assertEquals(RootStage.VERIFY, it.stage)
            assertFalse(it.retryable)
        }
        RootLogClassifier.diagnose(RootOutcome.PARKED, RootStage.UAF_CHAIN, 30).let {
            assertEquals(RootErrorCode.EXPLOIT_PARKED, it.code)
            assertEquals(RootStage.UAF_CHAIN, it.stage)
            assertFalse(it.retryable)
            assertTrue(it.message.contains("Do NOT kill"))
        }
        RootLogClassifier.diagnose(RootOutcome.FAILED, RootStage.UAF_CHAIN, 20).let {
            assertEquals(RootErrorCode.EXPLOIT_FAILED, it.code)
            assertEquals(RootStage.UAF_CHAIN, it.stage)
            assertTrue(it.message.contains("run: chain finished without verified root"))
        }
        RootLogClassifier.diagnose(RootOutcome.FAILED, RootStage.VENDOR_GATE, 20).let {
            assertEquals(RootStage.VENDOR_GATE, it.stage)
        }
        RootLogClassifier.diagnose(RootOutcome.VERIFY_FAILED, RootStage.UAF_CHAIN, 0).let {
            assertEquals(RootErrorCode.VERIFY_FAILED, it.code)
            assertEquals(RootStage.VERIFY, it.stage)
        }
        RootLogClassifier.diagnose(RootOutcome.TIMEOUT, RootStage.LOAD_KERNELSU, null).let {
            assertEquals(RootErrorCode.TIMEOUT, it.code)
            assertEquals(RootStage.LOAD_KERNELSU, it.stage)
            assertFalse(it.retryable)
        }
        RootLogClassifier.diagnose(RootOutcome.TIMEOUT, RootStage.VERIFY, null).let {
            assertEquals(RootStage.UAF_CHAIN, it.stage)
        }
    }

    @Test
    fun `exit code descriptions cover stage and native codes`() {
        assertEquals("stage: vendor gate open failed", ExitCodes.describe(ExitCodes.STAGE_GATE_OPEN_FAILED))
        assertEquals("run: parked after cred patch (do not kill processes)", ExitCodes.describe(ExitCodes.RUN_PARKED))
        assertTrue(ExitCodes.describe(999).contains("999"))
    }
}
