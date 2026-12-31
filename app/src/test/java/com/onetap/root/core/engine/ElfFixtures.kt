package com.onetap.root.core.engine

import java.io.ByteArrayOutputStream

/**
 * Builds minimal but spec-conformant ELF64 little-endian AArch64 relocatable objects for
 * KoBinder / PayloadContract tests (no external files needed).
 */
object ElfFixtures {
    const val SHT_PROGBITS = 1
    const val SHT_SYMTAB = 2
    const val SHT_STRTAB = 3
    const val SHT_NOBITS = 8

    class Sec(
        val name: String,
        val type: Int = SHT_PROGBITS,
        val data: ByteArray = ByteArray(0),
        val flags: Long = 0,
        val align: Long = 1,
        val sizeOverride: Long? = null,
    )

    class Sym(
        val name: String,
        val shndx: Int,
        val value: Long = 0,
        val size: Long = 0,
    )

    class Built(
        val bytes: ByteArray,
        val sectionIndex: Map<String, Int>,
        val sectionOffset: Map<String, Int>,
        val sectionSize: Map<String, Int>,
        val shoff: Int,
        val shentsize: Int,
        val shnum: Int,
    )

    /**
     * Sections order: 0 = NULL, 1..n = [payloadSections], then `.symtab`, `.strtab`,
     * `.shstrtab`. Symbol `shndx` therefore refers directly to the 1-based payload index.
     */
    fun build(payload: List<Sec>, symbols: List<Sym>): Built {
        val secs = ArrayList<Sec>()
        secs.add(Sec("", type = 0))
        secs.addAll(payload)
        val symtabIdx = secs.size
        val strtabIdx = symtabIdx + 1
        val shstrIdx = strtabIdx + 1

        // String table + symbol table.
        val strtab = ByteArrayOutputStream()
        strtab.write(0)
        val nameOffsets = HashMap<String, Int>()
        fun intern(name: String): Int {
            if (name.isEmpty()) return 0
            nameOffsets[name]?.let { return it }
            val off = strtab.size()
            strtab.write(name.toByteArray(Charsets.ISO_8859_1))
            strtab.write(0)
            nameOffsets[name] = off
            return off
        }

        val symtab = ByteArrayOutputStream()
        symtab.write(ByteArray(24)) // STN_UNDEF
        var firstGlobal = 1
        val symBytes = ArrayList<ByteArray>()
        for ((i, sym) in symbols.withIndex()) {
            val nameOff = intern(sym.name)
            if (i == 0 && sym.shndx != 0) firstGlobal = 1
            val entry = ByteArray(24)
            putU32(entry, 0, nameOff)
            entry[4] = 0x10 // STB_GLOBAL, STT_NOTYPE
            putU16(entry, 6, sym.shndx)
            putU64(entry, 8, sym.value)
            putU64(entry, 16, sym.size)
            symBytes.add(entry)
        }
        symBytes.forEach { symtab.write(it) }

        secs.add(Sec(".symtab", SHT_SYMTAB, symtab.toByteArray(), align = 8, sizeOverride = null))
        secs.add(Sec(".strtab", SHT_STRTAB, strtab.toByteArray(), align = 1))
        // .shstrtab built last, needs its own name; pre-compute names with a placeholder.
        val names = secs.map { it.name } + ".shstrtab"
        val shstr = ByteArrayOutputStream()
        shstr.write(0)
        val secNameOff = ArrayList<Int>()
        names.forEach { n ->
            if (n.isEmpty()) {
                secNameOff.add(0)
            } else {
                secNameOff.add(shstr.size())
                shstr.write(n.toByteArray(Charsets.ISO_8859_1))
                shstr.write(0)
            }
        }
        secs.add(Sec(".shstrtab", SHT_STRTAB, shstr.toByteArray(), align = 1))

        // Layout.
        val offsets = IntArray(secs.size)
        var cursor = 64
        for (i in secs.indices) {
            val sec = secs[i]
            val align = maxOf(1, sec.align.toInt())
            cursor = (cursor + align - 1) / align * align
            offsets[i] = cursor
            if (i != 0 && sec.type != SHT_NOBITS) cursor += sec.data.size
        }
        val shoff = (cursor + 7) / 8 * 8
        val shnum = secs.size
        val total = shoff + shnum * 64
        val out = ByteArray(total)

        // ELF header.
        out[0] = 0x7f; out[1] = 'E'.code.toByte(); out[2] = 'L'.code.toByte(); out[3] = 'F'.code.toByte()
        out[4] = 2; out[5] = 1; out[6] = 1
        putU16(out, 16, 1) // ET_REL
        putU16(out, 18, 183) // EM_AARCH64
        putU32(out, 20, 1)
        putU64(out, 0x28, shoff.toLong())
        putU16(out, 0x34, 64)
        putU16(out, 0x3A, 64)
        putU16(out, 0x3C, shnum)
        putU16(out, 0x3E, shstrIdx)

        val sizes = IntArray(secs.size)
        for (i in secs.indices) {
            val sec = secs[i]
            if (i != 0 && sec.type != SHT_NOBITS) sec.data.copyInto(out, offsets[i])
            sizes[i] = if (i == 0) 0 else (sec.sizeOverride ?: sec.data.size.toLong()).toInt()
            val sh = shoff + i * 64
            putU32(out, sh, secNameOff[i])
            putU32(out, sh + 4, sec.type)
            putU64(out, sh + 8, sec.flags)
            putU64(out, sh + 0x18, offsets[i].toLong())
            putU64(out, sh + 0x20, sizes[i].toLong())
            putU32(out, sh + 0x28, if (i == symtabIdx) strtabIdx else 0)
            putU32(out, sh + 0x2C, if (i == symtabIdx) firstGlobal else 0)
            putU64(out, sh + 0x30, sec.align)
            putU64(out, sh + 0x38, if (i == symtabIdx) 24 else 0)
        }

        val sectionIndex = HashMap<String, Int>()
        val sectionOffset = HashMap<String, Int>()
        val sectionSize = HashMap<String, Int>()
        for (i in 1 until secs.size) {
            if (secs[i].name.isEmpty()) continue
            sectionIndex[secs[i].name] = i
            sectionOffset[secs[i].name] = offsets[i]
            sectionSize[secs[i].name] = sizes[i]
        }
        return Built(out, sectionIndex, sectionOffset, sectionSize, shoff, 64, shnum)
    }

    /** Minimal valid ELF header for PayloadContract tests (executable or relocatable). */
    fun bareElf(size: Int, type: Int, machine: Int = 183): ByteArray {
        val b = ByteArray(size)
        b[0] = 0x7f; b[1] = 'E'.code.toByte(); b[2] = 'L'.code.toByte(); b[3] = 'F'.code.toByte()
        b[4] = 2; b[5] = 1; b[6] = 1
        putU16(b, 16, type)
        putU16(b, 18, machine)
        putU32(b, 20, 1)
        return b
    }

    fun putU16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    fun putU32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte(); b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    fun putU64(b: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) b[off + i] = ((v ushr (8 * i)) and 0xFFL).toByte()
    }

    fun u16(b: ByteArray, off: Int): Int = (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    fun u32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)

    fun u64(b: ByteArray, off: Int): Long {
        var r = 0L
        for (i in 0 until 8) r = r or ((b[off + i].toLong() and 0xFFL) shl (8 * i))
        return r
    }

    /** Index of the section named [name] in the (possibly relocated) section header table. */
    fun indexSection(elf: ByteArray, name: String): Int {
        val shoff = u64(elf, 0x28).toInt()
        val shentsize = u16(elf, 0x3A)
        val shnum = u16(elf, 0x3C)
        val shstrndx = u16(elf, 0x3E)
        val shstr = shoff + shstrndx * shentsize
        val strOff = u64(elf, shstr + 0x18).toInt()
        val strSize = u64(elf, shstr + 0x20).toInt()
        for (i in 0 until shnum) {
            val sh = shoff + i * shentsize
            val nameOff = u32(elf, sh)
            var end = strOff + nameOff
            val lim = strOff + strSize
            while (end < lim && elf[end] != 0.toByte()) end++
            val n = String(elf, strOff + nameOff, end - strOff - nameOff, Charsets.ISO_8859_1)
            if (n == name) return i
        }
        throw IllegalArgumentException("section not found: $name")
    }

    fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int = 0): Int {
        val last = haystack.size - needle.size
        var i = from
        outer@ while (i <= last) {
            var j = 0
            while (j < needle.size) {
                if (haystack[i + j] != needle[j]) { i++; continue@outer }
                j++
            }
            return i
        }
        return -1
    }
}
