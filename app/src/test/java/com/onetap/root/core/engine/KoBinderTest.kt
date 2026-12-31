package com.onetap.root.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.charset.StandardCharsets

class KoBinderTest {

    private val binder = KoBinder()
    private val params = KoBindParams(
        vermagic = TestExploit.VERMAGIC,
        moduleSize = TestExploit.MODULE_SIZE,
        credUidOff = 8,
        credEuidOff = 24,
        taskCredOff = 0x838,
        taskRealCredOff = 0x830,
        pklShort = TestExploit.PKL_SHORT,
    )

    // ---------------------------------------------------------------- parseKsyms

    @Test
    fun `parseKsyms handles comments CRLF hex unsigned addresses and last duplicate wins`() {
        val text = "# header comment\r\n" +
            "alpha=0xffffffc008000000\r\n" +
            "\r\n" +
            "beta=0x1234\n" +
            "not a symbol line\n" +
            "gamma=0xZZ\n" +
            "alpha=0xffffffc008000100\n" +
            "toolong=0x1234567890abcdef0\n"
        val syms = binder.parseKsyms(text)
        assertEquals(2, syms.size)
        assertEquals(0xFFFFFFC008000100uL.toLong(), syms["alpha"])
        assertEquals(0x1234L, syms["beta"])
        assertFalse(syms.containsKey("gamma"))
        assertFalse(syms.containsKey("toolong"))
    }

    // ---------------------------------------------------------------- bindKernelSu

    @Test
    fun `bindKernelSu resolves symbols replaces pkl literal and rewrites vermagic`() {
        val src = TestExploit.buildKernelSuKo(pairsOffset = 8)
        val result = binder.bindKernelSu(src, TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, params)

        assertEquals(2, result.patchedSymbols)
        assertEquals(0, result.credDelta)
        assertEquals(8, result.koUidOffset)
        assertEquals(24, result.koEuidOffset)
        assertEquals(0, result.readSidePatched)
        assertEquals(0, result.writeSidePatched)
        assertTrue("output must grow (modinfo append + relocated shdr)", result.output.size > src.size)

        // Output is still a structurally valid ELF64 relocatable AArch64 object.
        val elfProblems = PayloadContract.validateElf("ko_bound.ko", result.output, relocatable = true)
        assertTrue(elfProblems.toString(), elfProblems.isEmpty())

        // Old packages.list literal is gone; the short path is present and NUL-terminated.
        assertTrue(TestExploit.indexOf(result.output, TestExploit.OLD_PKL.toByteArray()) < 0)
        val shortPos = TestExploit.indexOf(result.output, TestExploit.PKL_SHORT.toByteArray())
        assertTrue(shortPos > 0)
        assertEquals(0.toByte(), result.output[shortPos + TestExploit.PKL_SHORT.length])

        // New vermagic is NUL-terminated inside the appended modinfo.
        val vermagic = "vermagic=${TestExploit.VERMAGIC}\u0000".toByteArray(StandardCharsets.ISO_8859_1)
        assertTrue(TestExploit.indexOf(result.output, vermagic) > 0)
        assertTrue(TestExploit.indexOf(result.output, "license=GPL\u0000".toByteArray()) > 0)
        // The relocated .modinfo section header points at the new blob (old blob stays dead in place).
        val newModinfo = findSection(result.output, ".modinfo")
        val newModinfoText = String(result.output, newModinfo.offset, newModinfo.size, StandardCharsets.ISO_8859_1)
        assertTrue(newModinfoText.contains("vermagic=${TestExploit.VERMAGIC}\u0000"))
        assertFalse(newModinfoText.contains("stale-vermagic"))
        assertTrue(newModinfo.offset >= src.size)

        // Relocated section header table sits at e_shoff and ends at EOF.
        val shoff = ElfFixtures.u64(result.output, 0x28).toInt()
        val shnum = ElfFixtures.u16(result.output, 0x3C)
        assertEquals(result.output.size, shoff + shnum * 64)

        // Undefined symbols are now SHN_ABS with addr + slide.
        val symtab = findSection(result.output, ".symtab")
        val strtab = findSection(result.output, ".strtab")
        val values = readSymbols(result.output, symtab, strtab)
        assertEquals(0xFFF1, values.getValue("kallsyms_lookup_name").shndx)
        assertEquals(TestExploit.KALLSYMS_LOOKUP + TestExploit.SLIDE_LONG, values.getValue("kallsyms_lookup_name").value)
        assertEquals(0xFFF1, values.getValue("commit_creds").shndx)
        assertEquals(TestExploit.COMMIT_CREDS + TestExploit.SLIDE_LONG, values.getValue("commit_creds").value)
        // Already-defined symbol is untouched.
        assertEquals(1, values.getValue("init_module").shndx)
        assertEquals(0L, values.getValue("init_module").value)

        // Original working copy edits are preserved in the output prefix.
        assertTrue(result.output.copyOfRange(0, 16).contentEquals(src.copyOfRange(0, 16)))
    }

    @Test
    fun `bindKernelSu reports unresolved symbols`() {
        val src = TestExploit.buildKernelSuKo()
        val syms = mapOf("kallsyms_lookup_name" to TestExploit.KALLSYMS_LOOKUP)
        try {
            binder.bindKernelSu(src, syms, TestExploit.SLIDE_LONG, params)
            fail("expected KoBindException")
        } catch (e: KoBindException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("unresolved symbols"))
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("commit_creds"))
        }
    }

    @Test
    fun `bindKernelSu rejects non-ELF and missing packages list literal`() {
        try {
            binder.bindKernelSu(ByteArray(128), TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, params)
            fail("expected KoBindException")
        } catch (e: KoBindException) {
            assertTrue(e.message.orEmpty().contains("ELF64"))
        }

        // ELF without the packages.list literal in .text.
        val built = ElfFixtures.build(
            payload = listOf(
                ElfFixtures.Sec(".text", data = ByteArray(64) { 0x1F }, flags = 6, align = 4),
                ElfFixtures.Sec(".modinfo", data = "license=GPL\u0000".toByteArray(Charsets.ISO_8859_1)),
            ),
            symbols = listOf(ElfFixtures.Sym("commit_creds", 0)),
        )
        try {
            binder.bindKernelSu(built.bytes, TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, params)
            fail("expected KoBindException")
        } catch (e: KoBindException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("packages.list literal not found"))
        }
    }

    @Test
    fun `bindKernelSu patches cred uid and euid sites when KO was built for another offset`() {
        // LKM built with cred uid at offset 4 (euid 20), target needs 8 (euid 24) -> delta 4.
        val src = TestExploit.buildKernelSuKo(pairsOffset = 4, withEscapeSymbol = true)
        val result = binder.bindKernelSu(src, TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, params)

        assertEquals(4, result.koUidOffset)
        assertEquals(20, result.koEuidOffset)
        assertEquals(4, result.credDelta)
        assertTrue("read-side sites must be patched, got ${result.readSidePatched}", result.readSidePatched >= 3)
        assertEquals(1, result.writeSidePatched)

        // First read-side LDR W (text offset 4) now uses imm 8 (8/4=2 in bits 21..10).
        val text = findSection(result.output, ".text")
        val patchedRead = ElfFixtures.u32(result.output, text.offset + 4)
        assertEquals(0xB9400000.toInt() and 0xFFC00000.toInt(), patchedRead and 0xFFC00000.toInt())
        assertEquals(8 / 4, (patchedRead ushr 10) and 0xFFF)

        // The STR W0,[X21,#4] inside escape_with_root_profile now stores at #8 (bits 21..10 = 2).
        val textBytes = result.output.copyOfRange(text.offset, text.offset + text.size)
        var strInsn = -1
        var i = 0
        while (i + 4 <= textBytes.size) {
            val ins = ElfFixtures.u32(textBytes, i)
            if ((ins and 0xFFC00000.toInt()) == 0xB9000000.toInt()) strInsn = ins
            i += 4
        }
        // Expect the patched store: 0xb9000000 | (2 << 10) | (21 << 5).
        assertEquals(0xB9000000.toInt() or (2 shl 10) or (21 shl 5), strInsn)
    }

    @Test
    fun `bindKernelSu refuses to guess the cred uid offset when detection is inconclusive`() {
        val src = TestExploit.buildKernelSuKo(pairsOffset = 12)
        try {
            binder.bindKernelSu(src, TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, params.copy(credUidOff = 12, credEuidOff = 28))
            fail("expected KoBindException")
        } catch (e: KoBindException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("cannot detect ko cred uid offset"))
        }
    }

    // ---------------------------------------------------------------- bindHelper

    @Test
    fun `bindHelper binds aarch64_insn_patch_text locates vrhd_cfg and resizes this_module`() {
        val src = TestExploit.buildHelperKo(cfgOffsetInData = 0x20)
        val result = binder.bindHelper(src, TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, TestExploit.VERMAGIC, TestExploit.MODULE_SIZE, ByteArray(16))

        assertEquals(1, result.patchedSymbols)
        assertEquals(1, result.undefinedSymbols)

        val data = findSection(src, ".data")
        assertEquals(data.offset + 0x20, result.cfgOffset)
        assertTrue(PayloadContract.validateElf("hd_bound.ko", result.output, relocatable = true, minSize = 64).isEmpty())

        val vermagic = "vermagic=${TestExploit.VERMAGIC}\u0000".toByteArray(StandardCharsets.ISO_8859_1)
        assertTrue(TestExploit.indexOf(result.output, vermagic) > 0)
        assertTrue(TestExploit.indexOf(result.output, "license=GPL\u0000".toByteArray()) > 0)
        val newModinfo = findSection(result.output, ".modinfo")
        val newModinfoText = String(result.output, newModinfo.offset, newModinfo.size, StandardCharsets.ISO_8859_1)
        assertFalse(newModinfoText.contains("stale-vermagic"))
        assertTrue(newModinfo.offset >= src.size)

        // Symbol bound to addr + slide.
        val symtab = findSection(result.output, ".symtab")
        val strtab = findSection(result.output, ".strtab")
        val symbols = readSymbols(result.output, symtab, strtab)
        assertEquals(0xFFF1, symbols.getValue("aarch64_insn_patch_text").shndx)
        assertEquals(TestExploit.PATCH_TEXT + TestExploit.SLIDE_LONG, symbols.getValue("aarch64_insn_patch_text").value)

        // Relocated section headers: this_module sh_size = sizeof(struct module), align 64.
        val shoff = ElfFixtures.u64(result.output, 0x28).toInt()
        val thisModIdx = TestExploit.let { ElfFixtures.indexSection(src, ".gnu.linkonce.this_module") }
        val tm = shoff + thisModIdx * 64
        assertEquals(TestExploit.MODULE_SIZE.toLong(), ElfFixtures.u64(result.output, tm + 0x20))
        assertEquals(64L, ElfFixtures.u64(result.output, tm + 0x30))

        // __versions neutralised: sh_size = 0 and SHF_ALLOC (0x2) set.
        val versionsIdx = ElfFixtures.indexSection(src, "__versions")
        val vs = shoff + versionsIdx * 64
        assertEquals(0L, ElfFixtures.u64(result.output, vs + 0x20))
        assertTrue((ElfFixtures.u64(result.output, vs + 0x8) and 2L) != 0L)
    }

    @Test
    fun `bindHelper requires GPL license and vrhd_cfg of 64 bytes`() {
        try {
            binder.bindHelper(TestExploit.buildHelperKo(license = "Proprietary"), TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, TestExploit.VERMAGIC, 1088, ByteArray(0))
            fail("expected KoBindException")
        } catch (e: KoBindException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("license missing"))
        }
        try {
            binder.bindHelper(TestExploit.buildHelperKo(cfgSize = 32), TestExploit.defaultKsyms(), TestExploit.SLIDE_LONG, TestExploit.VERMAGIC, 1088, ByteArray(0))
            fail("expected KoBindException")
        } catch (e: KoBindException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("vrhd_cfg size"))
        }
        try {
            binder.bindHelper(TestExploit.buildHelperKo(), emptyMap(), TestExploit.SLIDE_LONG, TestExploit.VERMAGIC, 1088, ByteArray(0))
            fail("expected KoBindException")
        } catch (e: KoBindException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("symbol binding failed"))
        }
    }

    // ---------------------------------------------------------------- helpers

    private class SectionHeader(val offset: Int, val size: Int, val shoff: Int)

    private fun findSection(elf: ByteArray, name: String): SectionHeader {
        val idx = ElfFixtures.indexSection(elf, name)
        val shoff = ElfFixtures.u64(elf, 0x28).toInt()
        val sh = shoff + idx * 64
        return SectionHeader(
            offset = ElfFixtures.u64(elf, sh + 0x18).toInt(),
            size = ElfFixtures.u64(elf, sh + 0x20).toInt(),
            shoff = shoff,
        )
    }

    private class SymValue(val shndx: Int, val value: Long)

    private fun readSymbols(elf: ByteArray, symtab: SectionHeader, strtab: SectionHeader): Map<String, SymValue> {
        val out = HashMap<String, SymValue>()
        var pos = 0
        while (pos + 24 <= symtab.size) {
            val e = symtab.offset + pos
            val nameOff = ElfFixtures.u32(elf, e)
            val shndx = ElfFixtures.u16(elf, e + 6)
            val value = ElfFixtures.u64(elf, e + 8)
            if (nameOff != 0) {
                var end = strtab.offset + nameOff
                while (elf[end] != 0.toByte()) end++
                val name = String(elf, strtab.offset + nameOff, end - strtab.offset - nameOff, StandardCharsets.ISO_8859_1)
                out[name] = SymValue(shndx, value)
            }
            pos += 24
        }
        return out
    }
}
