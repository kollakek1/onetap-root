package com.onetap.root.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayloadContractTest {

    // ---------------------------------------------------------------- layout

    @Test
    fun `contract lists the expected payload files with destinations and modes`() {
        val expected = mapOf(
            "wacom99491" to ("tools/wacom99491" to 0x1ED),
            "target.conf" to ("work/target.conf" to 0x1A4),
            "ksyms.txt" to ("work/ksyms.txt" to 0x1A4),
            "ksud" to ("work/ksud" to 0x1ED),
            "stage.sh" to ("work/stage.sh" to 0x1ED),
            "ko_src.ko" to ("work/ko_src.ko" to 0x1A4),
            "hd_src.ko" to ("work/hd_src.ko" to 0x1A4),
            "ko.properties" to ("work/ko.properties" to 0x1A4),
            "ko_bound.ko" to ("work/ko_bound.ko" to 0x1A4),
            "hd_bound.ko" to ("work/hd_bound.ko" to 0x1A4),
        )
        expected.forEach { (name, destMode) ->
            val file = PayloadContract.find(name)
            assertNotNull("missing contract entry for $name", file)
            assertEquals(destMode.first, file!!.destination)
            assertEquals("mode for $name", destMode.second, file.mode)
        }
        assertEquals(PayloadFileKind.DERIVED, PayloadContract.find("ko_bound.ko")!!.kind)
        assertEquals(PayloadFileKind.DERIVED, PayloadContract.find("hd_bound.ko")!!.kind)
        assertEquals(PayloadFileKind.INPUT, PayloadContract.find("ko_src.ko")!!.kind)
        assertEquals(
            listOf("wacom99491", "target.conf", "ksyms.txt", "ksud", "stage.sh"),
            PayloadContract.requiredInputNames,
        )
        assertEquals("${TestExploit.ROOT_DIR}/tools/wacom99491", PayloadContract.destinationFor("wacom99491"))
        assertNull(PayloadContract.destinationFor("not-a-file"))
    }

    @Test
    fun `validateRoot rejects quotes whitespace and traversal`() {
        assertEquals("/data/local/tmp/onetap", PayloadContract.validateRoot("/data/local/tmp/onetap"))
        listOf("relative/path", "/data/../etc", "/data/local/tmp/one tap", "/data/x'; rm -rf /", "").forEach { bad ->
            try {
                PayloadContract.validateRoot(bad)
                throw AssertionError("expected rejection for '$bad'")
            } catch (expected: IllegalArgumentException) {
                // ok
            }
        }
    }

    // ---------------------------------------------------------------- binding group / missing

    @Test
    fun `bindingMode prefers on-device inputs and falls back to prebound`() {
        assertEquals(BindingMode.ON_DEVICE_BIND, PayloadContract.bindingMode(TestExploit.bindablePayload().keys))
        assertEquals(BindingMode.PREBOUND, PayloadContract.bindingMode(TestExploit.preboundPayload().keys))
        assertEquals(
            BindingMode.ON_DEVICE_BIND,
            PayloadContract.bindingMode(TestExploit.preboundPayload().keys + TestExploit.bindablePayload().keys),
        )
        assertNull(PayloadContract.bindingMode(setOf("wacom99491", "ko_src.ko")))
    }

    @Test
    fun `missingRequired accepts complete payloads and reports what is absent`() {
        assertTrue(PayloadContract.missingRequired(TestExploit.bindablePayload().keys).isEmpty())
        assertTrue(PayloadContract.missingRequired(TestExploit.preboundPayload().keys).isEmpty())

        // Missing a required input.
        val noStage = TestExploit.bindablePayload().keys - "stage.sh"
        assertTrue(PayloadContract.missingRequired(noStage).contains("stage.sh"))

        // Binding group entirely missing.
        val noBinding = TestExploit.bindablePayload().keys - setOf("ko_src.ko", "hd_src.ko")
        val missing = PayloadContract.missingRequired(noBinding)
        assertTrue(missing.any { it.contains("ko_bound.ko") })

        // On-device binding without ko.properties.
        val noProps = TestExploit.bindablePayload().keys - "ko.properties"
        assertTrue(PayloadContract.missingRequired(noProps).any { it.startsWith("ko.properties") })

        // Prebound without hd.cfg.
        val noCfg = TestExploit.preboundPayload().keys - "hd.cfg"
        assertTrue(PayloadContract.missingRequired(noCfg).any { it.startsWith("hd.cfg") })
    }

    // ---------------------------------------------------------------- validation

    @Test
    fun `fixtures pass validation for every payload file`() {
        TestExploit.bindablePayload().forEach { (name, bytes) ->
            val problems = PayloadContract.validate(name, bytes)
            assertTrue("$name: $problems", problems.isEmpty())
        }
        TestExploit.preboundPayload().forEach { (name, bytes) ->
            val problems = PayloadContract.validate(name, bytes)
            assertTrue("$name: $problems", problems.isEmpty())
        }
    }

    @Test
    fun `validate checks ELF class endianness type and machine for binaries and KOs`() {
        // Executable AArch64 ELF is valid for wacom/ksud.
        assertTrue(PayloadContract.validate("wacom99491", ElfFixtures.bareElf(2048, type = 3)).isEmpty())
        assertTrue(PayloadContract.validate("ksud", ElfFixtures.bareElf(256, type = 3)).isEmpty())
        // Relocatable AArch64 ELF is valid for KOs.
        assertTrue(PayloadContract.validate("ko_src.ko", ElfFixtures.bareElf(128, type = 1)).isEmpty())
        assertTrue(PayloadContract.validate("ko_bound.ko", ElfFixtures.bareElf(128, type = 1)).isEmpty())
        // Wrong class.
        val elf32 = ElfFixtures.bareElf(2048, type = 3).also { it[4] = 1 }
        assertTrue(PayloadContract.validate("wacom99491", elf32).any { it.contains("ELF64") })
        // Wrong endianness.
        val bigEndian = ElfFixtures.bareElf(2048, type = 3).also { it[5] = 2 }
        assertTrue(PayloadContract.validate("wacom99491", bigEndian).any { it.contains("little-endian") })
        // Wrong machine (x86-64).
        assertTrue(PayloadContract.validate("wacom99491", ElfFixtures.bareElf(2048, type = 3, machine = 62)).any { it.contains("AArch64") })
        // Executable where a .ko is expected.
        assertTrue(PayloadContract.validate("ko_src.ko", ElfFixtures.bareElf(128, type = 3)).any { it.contains("ET_REL") })
        // Relocatable where an executable is expected.
        assertTrue(PayloadContract.validate("wacom99491", ElfFixtures.bareElf(2048, type = 1)).any { it.contains("executable") })
        // Not an ELF at all.
        assertTrue(PayloadContract.validate("ksud", ByteArray(64) { 0x41 }).any { it.contains("not an ELF") })
        assertTrue(PayloadContract.validate("ksud", ByteArray(8)).any { it.contains("too small") })
        // Suspiciously small wacom.
        assertTrue(PayloadContract.validate("wacom99491", ElfFixtures.bareElf(128, type = 3)).any { it.contains("suspiciously small") })
        // Unknown payload name.
        assertTrue(PayloadContract.validate("random.bin", ByteArray(64)).any { it.contains("unknown payload file") })
    }

    @Test
    fun `validateTargetConf requires key=value lines and all critical profile keys`() {
        assertTrue(PayloadContract.validate("target.conf", TestExploit.targetConf().toByteArray()).isEmpty())
        val noRelease = TestExploit.targetConf().lineSequence().filterNot { it.startsWith("release=") || it.startsWith("tag=") }.joinToString("\n")
        val problems = PayloadContract.validate("target.conf", noRelease.toByteArray())
        assertTrue(problems.any { it.contains("release") })

        val badLine = TestExploit.targetConf() + "this is not a key value line\n"
        assertTrue(PayloadContract.validate("target.conf", badLine.toByteArray()).any { it.contains("expected key=value") })

        val noKptr = TestExploit.targetConf().lineSequence()
            .filterNot { it.startsWith("sym_kptr_restrict=") }.joinToString("\n")
        assertTrue(PayloadContract.validate("target.conf", noKptr.toByteArray()).any { it.contains("sym_kptr_restrict") })
        assertTrue(PayloadContract.validate("target.conf", ByteArray(0)).any { it.contains("missing required keys") })
    }

    @Test
    fun `validateKsyms requires enough well formed symbol lines`() {
        assertTrue(PayloadContract.validate("ksyms.txt", TestExploit.ksymsText().toByteArray()).isEmpty())
        // Only comments -> too few.
        assertTrue(PayloadContract.validate("ksyms.txt", "# header\n".toByteArray()).any { it.contains("too few symbols") })
        // Malformed line reported with a sample.
        val bad = TestExploit.ksymsText() + "broken_symbol_line\n"
        val problems = PayloadContract.validate("ksyms.txt", bad.toByteArray())
        assertTrue(problems.any { it.contains("malformed") && it.contains("broken_symbol_line") })
        // Bad hex length.
        assertTrue(PayloadContract.validate("ksyms.txt", TestExploit.ksymsText(extra = mapOf("x" to 1L), filler = 120).replace("filler_sym_0=0x", "filler_sym_0=0x1").toByteArray()).isNotEmpty())
    }

    @Test
    fun `validateStageScript enforces the gated working script markers`() {
        assertTrue(PayloadContract.validate("stage.sh", TestExploit.STAGE_SCRIPT.toByteArray()).isEmpty())
        PayloadContract.REQUIRED_STAGE_MARKERS.forEach { marker ->
            val stripped = TestExploit.STAGE_SCRIPT.replace(marker, "")
            val problems = PayloadContract.validate("stage.sh", stripped.toByteArray())
            assertTrue("removing '$marker' must be detected", problems.any { it.contains(marker) })
        }
        assertTrue(PayloadContract.validate("stage.sh", ByteArray(0)).any { it.contains("empty") })
    }

    @Test
    fun `validate ko properties and hd cfg`() {
        assertTrue(PayloadContract.validate("ko.properties", TestExploit.koProps().toByteArray()).isEmpty())
        assertTrue(PayloadContract.validate("ko.properties", "no entries here\n".toByteArray()).any { it.contains("expected key=value") })
        assertTrue(PayloadContract.validate("ko.properties", ByteArray(0)).any { it.contains("no key=value entries") })

        assertTrue(PayloadContract.validate("hd.cfg", "cfg_off=1024\n".toByteArray()).isEmpty())
        assertTrue(PayloadContract.validate("hd.cfg", "cfg_off=-1\n".toByteArray()).isNotEmpty())
        assertTrue(PayloadContract.validate("hd.cfg", "offset=1\n".toByteArray()).isNotEmpty())
        assertEquals(1024, PayloadContract.parseCfgOffset("cfg_off=1024\n"))
        assertNull(PayloadContract.parseCfgOffset("nope"))
    }

    // ---------------------------------------------------------------- commands

    @Test
    fun `prepareDirsCommand keeps state dir and locks permissions`() {
        val cmd = PayloadContract.prepareDirsCommand()
        assertTrue(cmd.contains("rm -rf '/data/local/tmp/onetap/tools' '/data/local/tmp/onetap/work'"))
        assertFalse(cmd.contains("rm -rf '/data/local/tmp/onetap/state'"))
        assertTrue(cmd.contains("mkdir -p '/data/local/tmp/onetap/tools' '/data/local/tmp/onetap/work' '/data/local/tmp/onetap/state'"))
        assertTrue(cmd.contains("chmod 700 '/data/local/tmp/onetap'"))
    }

    @Test
    fun `probe and leak commands put the mode before --profile and quote paths`() {
        val probe = PayloadContract.probeCommand()
        assertEquals(
            "'/data/local/tmp/onetap/tools/wacom99491' probe --profile '/data/local/tmp/onetap/work/target.conf' 2>&1",
            probe,
        )
        val leak = PayloadContract.leakCommand()
        assertEquals(
            "'/data/local/tmp/onetap/tools/wacom99491' leak --profile '/data/local/tmp/onetap/work/target.conf' 2>&1",
            leak,
        )
        assertTrue(leak.indexOf(" leak ") < leak.indexOf("--profile"))
        assertTrue(PayloadContract.rootIdCommand().contains("su -c id"))
        assertTrue(PayloadContract.rootIdCommand().contains("/data/adb/ksu/bin/su"))
    }

    @Test
    fun `runnerScript runs the single shot chain and records its exit code`() {
        val script = PayloadContract.runnerScript()
        assertTrue(script.startsWith("#!/system/bin/sh\n"))
        assertTrue(script.contains("W=/data/local/tmp/onetap/work"))
        assertTrue(script.contains("TOOLS=/data/local/tmp/onetap/tools"))
        assertTrue(script.contains("\"\$TOOLS/wacom99491\" run --profile \"\$W/target.conf\" --stage \"\$W/stage.sh\" --expect-slide \"\$SLIDE\""))
        assertTrue(script.contains("chain.done.tmp"))
        assertTrue(script.contains("chain.done"))
        assertTrue(script.contains("chain.status"))
        assertTrue(script.contains("CHAIN_START"))
        assertTrue(script.contains("CHAIN_EXIT code=\$rc"))
        assertTrue(script.contains("exit \"\$rc\""))
    }

    @Test
    fun `launchCommand detaches the runner via setsid and echoes the launch marker`() {
        val cmd = PayloadContract.launchCommand()
        assertTrue(cmd, cmd.startsWith("cd '/data/local/tmp/onetap/work' && rm -f "))
        assertTrue(cmd.contains("setsid sh -c 'sh \"/data/local/tmp/onetap/work/runner.sh\" >\"/data/local/tmp/onetap/work/chain.log\" 2>&1 </dev/null &'"))
        assertTrue(cmd.endsWith("&& echo ${PayloadContract.LAUNCH_MARKER}"))
        assertTrue(cmd.contains("chain.done"))
    }

    @Test
    fun `sha256Command quotes every path and hdCfgContent is parseable`() {
        assertEquals(
            "sha256sum '/a b/c' '/d/e' 2>/dev/null",
            PayloadContract.sha256Command(listOf("/a b/c", "/d/e")),
        )
        assertEquals("cfg_off=2048\n", PayloadContract.hdCfgContent(2048))
        assertEquals(2048, PayloadContract.parseCfgOffset(PayloadContract.hdCfgContent(2048)))
    }
}
