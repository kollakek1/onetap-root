package com.onetap.root.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootResultParserTest {

    // ---------------------------------------------------------------- slide

    @Test
    fun `normalizeSlide accepts aligned non-zero slides and normalises case and zeros`() {
        assertEquals("0x23bb000000", RootResultParser.normalizeSlide("0x23bb000000"))
        assertEquals("0x23bb000000", RootResultParser.normalizeSlide("0X23BB000000"))
        assertEquals("0x23bb000000", RootResultParser.normalizeSlide("  0x00000023bb000000  "))
        assertEquals("0x200000", RootResultParser.normalizeSlide("0x200000"))
    }

    @Test
    fun `normalizeSlide rejects zero misaligned malformed and oversized values`() {
        assertNull(RootResultParser.normalizeSlide("0x0"))
        assertNull(RootResultParser.normalizeSlide("0x0000000000000000"))
        assertNull(RootResultParser.normalizeSlide("0x23bb000001")) // not 2 MiB aligned
        assertNull(RootResultParser.normalizeSlide("0x200001"))
        assertNull(RootResultParser.normalizeSlide("23bb000000")) // missing 0x
        assertNull(RootResultParser.normalizeSlide("0x"))
        assertNull(RootResultParser.normalizeSlide("0xzz"))
        assertNull(RootResultParser.normalizeSlide("0x1234567890abcdef0")) // 17 digits
        assertNull(RootResultParser.normalizeSlide("0xffffffffffffffff")) // low 21 bits set
        assertNull(RootResultParser.normalizeSlide(""))
    }

    @Test
    fun `parseSlide extracts P99491_SLIDE from leak output`() {
        val out = "[  120.100] [+] tracefs(raw): timers=512\n[  120.100] [+] slide=0x23bb000000\nP99491_SLIDE=0x23bb000000\n"
        assertEquals("0x23bb000000", RootResultParser.parseSlide(out))
        assertEquals("0x23bb000000", RootResultParser.parseSlide("P99491_SLIDE=0X23BB000000"))
        assertNull(RootResultParser.parseSlide("P99491_LEAK_FAIL\n"))
        assertNull(RootResultParser.parseSlide("P99491_SLIDE=0x23bb000001")) // misaligned -> rejected
        assertNull(RootResultParser.parseSlide(""))
    }

    @Test
    fun `parseSlideLong converts validated slide to Long`() {
        assertEquals(0x23BB000000L, RootResultParser.parseSlideLong("0x23bb000000"))
        assertEquals(0x23BB000000L, RootResultParser.parseSlideLong("0X23BB000000"))
        assertNull(RootResultParser.parseSlideLong("0x0"))
        assertNull(RootResultParser.parseSlideLong("0x23bb000001"))
        assertNull(RootResultParser.parseSlideLong("nonsense"))
    }

    // ---------------------------------------------------------------- run verdict / chain markers

    @Test
    fun `parseRunVerdict picks the last native verdict marker`() {
        assertEquals(RunVerdict.OK, RootResultParser.parseRunVerdict(TestExploit.CHAIN_LOG_OK))
        assertEquals(RunVerdict.FAIL, RootResultParser.parseRunVerdict(TestExploit.CHAIN_LOG_GATE_FAILED))
        assertEquals(RunVerdict.PARKED, RootResultParser.parseRunVerdict("[!] run failed after cred patch\nP99491_RUN_PARKED\n"))
        assertEquals(RunVerdict.TIMEOUT, RootResultParser.parseRunVerdict("P99491_RUN_TIMEOUT\n"))
        assertEquals(RunVerdict.NONE, RootResultParser.parseRunVerdict("CHAIN_START\n"))
        assertEquals(RunVerdict.PARKED, RootResultParser.parseRunVerdict("P99491_RUN_FAIL\nP99491_RUN_PARKED\n"))
    }

    @Test
    fun `parseChainCode and parseIntMarker parse runner exit codes`() {
        assertEquals(0, RootResultParser.parseChainCode("CHAIN_EXIT code=0\n"))
        assertEquals(20, RootResultParser.parseChainCode("CHAIN_RESULT code=20 module not live"))
        assertEquals(-1, RootResultParser.parseChainCode("CHAIN_RESULT code=-1"))
        assertNull(RootResultParser.parseChainCode("nothing"))

        assertEquals(0, RootResultParser.parseIntMarker("0\n"))
        assertEquals(20, RootResultParser.parseIntMarker(" 20 "))
        assertEquals(30, RootResultParser.parseIntMarker("30"))
        assertNull(RootResultParser.parseIntMarker(""))
        assertNull(RootResultParser.parseIntMarker("abc"))
        assertNull(RootResultParser.parseIntMarker("1 2"))
    }

    // ---------------------------------------------------------------- probe

    @Test
    fun `parseProbeKv parses key value lines and ignores bracketed logs`() {
        val kv = RootResultParser.parseProbeKv(TestExploit.probeOk())
        assertEquals(TestExploit.RELEASE, kv["release"])
        assertEquals("2000", kv["uid"])
        assertEquals("u:r:shell:s0", kv["context"])
        assertEquals("4000000", kv["mem_available_kb_exact"])
        assertFalse(kv.containsKey("[result] READY (environment)"))
    }

    @Test
    fun `probeEligible requires shell uid 2000 tracefs uhid enforcing and release match`() {
        val kv = RootResultParser.parseProbeKv(TestExploit.probeOk())
        assertTrue(RootResultParser.probeEligible(kv, TestExploit.RELEASE))

        assertFalse(RootResultParser.probeEligible(kv, "6.1.999-other"))
        assertFalse(RootResultParser.probeEligible(kv + ("uid" to "0"), TestExploit.RELEASE))
        assertFalse(RootResultParser.probeEligible(kv + ("page_size" to "16384"), TestExploit.RELEASE))
        assertFalse(RootResultParser.probeEligible(kv + ("uhid_rw" to "0"), TestExploit.RELEASE))
        assertFalse(RootResultParser.probeEligible(kv + ("tracefs_rw" to "0"), TestExploit.RELEASE))
        assertFalse(RootResultParser.probeEligible(kv + ("selinux_enforce_file" to "0"), TestExploit.RELEASE))
        assertFalse(RootResultParser.probeEligible(kv + ("context" to "u:r:su:s0"), TestExploit.RELEASE))
        assertFalse(RootResultParser.probeEligible(emptyMap(), TestExploit.RELEASE))
    }

    // ---------------------------------------------------------------- root / modules

    @Test
    fun `isRootIdOutput accepts only uid=0(root)`() {
        assertTrue(RootResultParser.isRootIdOutput("uid=0(root) gid=0(root) groups=0(root) context=u:r:su:s0\n"))
        assertTrue(RootResultParser.isRootIdOutput("uid=0(root)"))
        assertFalse(RootResultParser.isRootIdOutput("uid=2000(shell) gid=2000(shell) groups=2000(shell) context=u:r:shell:s0"))
        assertFalse(RootResultParser.isRootIdOutput("euid=0(root) uid=2000(shell)"))
        assertFalse(RootResultParser.isRootIdOutput(""))
        assertFalse(RootResultParser.isRootIdOutput("su: not found"))
    }

    @Test
    fun `module liveness recognises Live kernelsu and renamed vfcs_sec but not Loading`() {
        assertTrue(RootResultParser.isModuleLive(TestExploit.MODULES_LIVE))
        assertTrue(RootResultParser.isModuleLive("vfcs_sec 123456 0 - Live 0x0000000000000000 (O)\n"))
        assertFalse(RootResultParser.isModuleLive("kernelsu 487920 0 - Loading 0x0000000000000000 (O)\n"))
        assertFalse(RootResultParser.isModuleLive("other_mod 1 0 - Live 0x0 (O)\n"))
        assertFalse(RootResultParser.isModuleLive(""))
        // Present even while Loading.
        assertTrue(RootResultParser.isModulePresent("kernelsu 487920 0 - Loading 0x0 (O)\n"))
        assertTrue(RootResultParser.isModulePresent(TestExploit.MODULES_LIVE))
        assertFalse(RootResultParser.isModulePresent(""))
    }

    // ---------------------------------------------------------------- sha256sum

    @Test
    fun `parseSha256Sum maps paths to lowercase digests`() {
        val h1 = "a".repeat(64)
        val h2 = "B".repeat(64)
        val out = "$h1  /data/local/tmp/onetap/work/ko_bound.ko\n$h2 *tools/wacom99491\nmalformed line\n"
        val map = RootResultParser.parseSha256Sum(out)
        assertEquals(h1, map["/data/local/tmp/onetap/work/ko_bound.ko"])
        assertEquals("b".repeat(64), map["tools/wacom99491"])
        assertEquals(2, map.size)
    }
}
