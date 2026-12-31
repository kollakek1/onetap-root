package com.onetap.root.core.engine

/**
 * On-device Kotlin port of the host-side KO binding tools (`tools/patch_ko.js`,
 * `tools/bind_helper.js`, which in turn replicate VivoRoot's `KoPatch99491.patch()` and
 * `KoPatch99491.bindHelper()`).
 *
 * Why on device: the KASLR slide changes on every boot, and every undefined symbol of the
 * KernelSU LKM / `vrhd.ko` must be resolved to `link_time_addr + slide` before
 * `finit_module`. Shipping pre-bound KOs only works for replaying a known slide.
 *
 * The class is pure JVM code (no Android API), operates on in-memory byte arrays and is
 * covered by unit tests with synthetic ELF64 relocatable objects.
 *
 * @throws KoBindException on any structural or semantic problem (fail closed)
 */
class KoBinder {

    // ---------------------------------------------------------------- public API

    /**
     * Parses `ksyms.txt` (`name=0xhex` per line, `#` comments, CRLF tolerated).
     * Later duplicates win, matching the JavaScript reference (`Map.set`).
     */
    fun parseKsyms(text: String): Map<String, Long> {
        val map = HashMap<String, Long>(131_072)
        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val eq = line.indexOf('=')
            if (eq <= 0) return@forEach
            val value = line.substring(eq + 1).trim()
            if (!value.startsWith("0x", ignoreCase = true)) return@forEach
            val hex = value.substring(2)
            if (hex.isEmpty() || hex.length > 16 || !hex.all { it.isHexDigit() }) return@forEach
            val addr = hex.toULong(16).toLong()
            map[line.substring(0, eq).trim()] = addr
        }
        return map
    }

    /**
     * Binds the KernelSU LKM: resolves undefined symbols (`SHN_ABS`, `addr + slide`),
     * replaces the `/data/system/packages.list` literal with `params.pklShort`, adjusts
     * cred uid/euid offsets read/write sites if the LKM was built for another offset, and
     * rewrites `.modinfo` with the exact target `vermagic` (appending a new modinfo blob
     * and relocating the section header table, as the kernel requires the original
     * allocation-free layout).
     */
    fun bindKernelSu(
        koSrc: ByteArray,
        syms: Map<String, Long>,
        slide: Long,
        params: KoBindParams,
    ): KoBindResult {
        val original = koSrc.copyOf()
        val elf = ElfImage.parse(original)
        val modinfo = elf.byName[".modinfo"] ?: throw KoBindException("missing .modinfo")
        val symtab = elf.byName[".symtab"] ?: throw KoBindException("missing .symtab")
        val text = elf.byName[".text"] ?: throw KoBindException("missing .text")
        elf.byName["__versions"]?.let { versions ->
            if (versions.size != 0) throw KoBindException("__versions non-empty")
        }
        val strtab = elf.strtabOf(symtab)

        val w = original.copyOf()

        // 1. Bind undefined symbols.
        var patchedSymbols = 0
        val missing = ArrayList<String>()
        var pos = 0
        while (pos + SYM_ENTRY_SIZE <= symtab.size) {
            val e = symtab.off + pos
            val nameOff = readU32(w, e)
            val shndx = readU16(w, e + 6)
            if (shndx == SHN_UNDEF && nameOff != 0) {
                val name = cstr(w, strtab.off + nameOff, strtab.off + strtab.size, "symbol")
                val addr = syms[name]
                if (addr == null) {
                    missing.add(name)
                } else {
                    writeU16(w, e + 6, SHN_ABS)
                    writeU64(w, e + 8, addr + slide)
                    patchedSymbols++
                }
            }
            pos += SYM_ENTRY_SIZE
        }
        if (missing.isNotEmpty()) {
            throw KoBindException("unresolved symbols: " + missing.take(8).joinToString(","))
        }

        // 2. Replace the packages.list literal with the short path.
        val pklPos = indexOf(w, OLD_PKL)
        if (pklPos < 0) throw KoBindException("packages.list literal not found")
        w.fill(0, pklPos, pklPos + OLD_PKL.size)
        val shortBytes = params.pklShort.toByteArray(Charsets.US_ASCII)
        if (pklPos + shortBytes.size + 1 > w.size) throw KoBindException("pklShort does not fit")
        shortBytes.copyInto(w, pklPos)
        w[pklPos + shortBytes.size] = 0
        if (indexOf(w, OLD_PKL) >= 0) throw KoBindException("old packages.list literal still present")

        // 3. Cred uid/euid offset fix-up (only when the LKM was built with another offset).
        val koUidOff = detectKoUidOffset(w, text.off, text.off + text.size, params)
        val koEuidOff = koUidOff + 0x10
        val credDelta = params.credUidOff - koUidOff
        var readSidePatched = 0
        var writeSidePatched = 0
        if (credDelta != 0) {
            val tStart = text.off
            val tEnd = text.off + text.size
            // 3a. Read side: LDR Xt, [Xn, #taskCredOff/taskRealCredOff] followed by LDR/STR Wt, [Xs, #imm].
            var i = tStart
            while (i + 4 <= tEnd) {
                val ins = readU32(w, i)
                if ((ins and MASK_HI) == LDR_X) {
                    val imm = ((ins ushr 10) and 0xFFF) * 8
                    if (imm == params.taskCredOff || imm == params.taskRealCredOff) {
                        val rt = ins and 0x1F
                        val lastJ = minOf(i + 20, tEnd - 4)
                        var j = i + 4
                        while (j <= lastJ) {
                            val ww = readU32(w, j)
                            if ((ww and MASK_HI) == LDR_W && ((ww ushr 5) and 0x1F) == rt) {
                                val wimm = ((ww ushr 10) and 0xFFF) * 4
                                val newImm = when (wimm) {
                                    koUidOff -> params.credUidOff
                                    koEuidOff -> params.credEuidOff
                                    else -> -1
                                }
                                if (newImm >= 0 && newImm % 4 == 0 && newImm / 4 < 4096) {
                                    writeU32(w, j, (ww and IMM12_MASK.inv()) or ((newImm / 4) shl 10))
                                    readSidePatched++
                                }
                            }
                            j += 4
                        }
                    }
                }
                i += 4
            }

            // 3b. Write side: stores inside escape_with_root_profile using X21 (current cred).
            val symOff = findDefinedSymbol(w, symtab, strtab, "escape_with_root_profile")
            if (symOff >= 0) {
                val shndx = readU16(w, symOff + 6)
                val symVal = readU64(w, symOff + 8)
                val symSize = readU64(w, symOff + 16)
                val owner = elf.sections.getOrNull(shndx)
                if (owner != null && owner.name == ".text" && symSize > 0 && symVal >= 0 && symVal < text.size) {
                    val base = tStart + symVal.toInt()
                    val span = minOf(symSize, (text.size - symVal).toLong())
                    val end = minOf(minOf(tEnd.toLong(), base + span).toInt(), w.size)
                    var off = base
                    while (off + 4 <= end) {
                        val ins = readU32(w, off)
                        if ((ins and MASK_STR) == VAL_STR) {
                            val size = (ins ushr 30) and 3
                            if (size == 2 || size == 3) {
                                val is64 = size == 3
                                val imm = ((ins ushr 10) and 0xFFF) * (if (is64) 8 else 4)
                                val rn = (ins ushr 5) and 0x1F
                                val opc = (ins ushr 22) and 3
                                if (rn == 21 && imm >= koUidOff && imm <= koUidOff + 0x44) {
                                    val newImm = imm + credDelta
                                    if (newImm >= 0 && newImm % 4 == 0 && newImm / 4 < 4096) {
                                        if (is64 && opc == 0) {
                                            writeU32(
                                                w, off,
                                                STR_W_IMM_BASE or ((newImm / 4) shl 10) or (21 shl 5) or (ins and 0x1F),
                                            )
                                            writeSidePatched++
                                        } else if (!is64) {
                                            writeU32(w, off, (ins and IMM12_MASK.inv()) or ((newImm / 4) shl 10))
                                            writeSidePatched++
                                        }
                                    }
                                }
                            }
                        }
                        off += 4
                    }
                }
            }
            if (readSidePatched == 0 && writeSidePatched == 0) {
                throw KoBindException("cred offset fix-up needed (delta=$credDelta) but no sites were patched")
            }
        }

        // 4. Rewrite modinfo (exact vermagic) and relocate the section header table.
        val out = rebuildModinfo(original, w, elf, modinfo, params.vermagic, requireLicense = false)
        if (indexOf(out, OLD_PKL) >= 0) throw KoBindException("old packages.list literal still present in output")

        return KoBindResult(
            output = out,
            patchedSymbols = patchedSymbols,
            readSidePatched = readSidePatched,
            writeSidePatched = writeSidePatched,
            koUidOffset = koUidOff,
            koEuidOffset = koEuidOff,
            credDelta = credDelta,
        )
    }

    /**
     * Binds the `vrhd.ko` helper: resolves its undefined symbols (`aarch64_insn_patch_text`),
     * locates `vrhd_cfg` (64-byte `.data` struct) and returns its file offset for `hd.cfg`,
     * rewrites `.modinfo` with the target vermagic, sets `.gnu.linkonce.this_module`
     * `sh_size` to `moduleSize` (target `sizeof(struct module)`) and `sh_addralign` to 64,
     * and neutralises `__versions`.
     */
    fun bindHelper(
        hdSrc: ByteArray,
        syms: Map<String, Long>,
        slide: Long,
        vermagic: String,
        moduleSize: Int,
        koBound: ByteArray,
    ): HelperBindResult {
        val d = hdSrc.copyOf()
        val elf = ElfImage.parse(d)
        val symtab = elf.byName[".symtab"] ?: throw KoBindException("missing .symtab")
        val modinfo = elf.byName[".modinfo"] ?: throw KoBindException("missing .modinfo")
        val thisMod = elf.byName[".gnu.linkonce.this_module"]
            ?: throw KoBindException("missing .gnu.linkonce.this_module")
        val strtab = elf.strtabOf(symtab)

        val out = d.copyOf()
        var cfgOff = -1
        var totalUndefined = 0
        var patched = 0
        val missing = ArrayList<String>()

        var pos = 0
        while (pos + SYM_ENTRY_SIZE <= symtab.size) {
            val e = symtab.off + pos
            val nameOff = readU32(out, e)
            val shndx = readU16(out, e + 6)
            if (nameOff != 0) {
                val name = cstr(out, strtab.off + nameOff, strtab.off + strtab.size, "symbol")
                if (shndx == SHN_UNDEF) {
                    totalUndefined++
                    val addr = syms[name]
                    if (addr == null) {
                        missing.add(name)
                    } else {
                        writeU16(out, e + 6, SHN_ABS)
                        writeU64(out, e + 8, addr + slide)
                        patched++
                    }
                } else if (name == "vrhd_cfg") {
                    val symVal = readU64(out, e + 8)
                    val symSize = readU64(out, e + 16)
                    if (symSize != VRHD_CFG_SIZE) throw KoBindException("vrhd_cfg size != 64: $symSize")
                    val sec = elf.sections.getOrNull(shndx) ?: throw KoBindException("vrhd_cfg section OOB")
                    val off = sec.off.toLong() + symVal
                    if (symVal < 0 || off < 0 || off + VRHD_CFG_SIZE > out.size) {
                        throw KoBindException("vrhd_cfg offset out of range")
                    }
                    cfgOff = off.toInt()
                }
            }
            pos += SYM_ENTRY_SIZE
        }
        if (missing.isNotEmpty() || totalUndefined == 0 || patched != totalUndefined) {
            throw KoBindException(
                "symbol binding failed: undefined=$totalUndefined patched=$patched missing=${missing.take(8)}",
            )
        }
        if (cfgOff < 0) throw KoBindException("vrhd_cfg not found")

        // The kernel module loader checks vermagic + license; keep all other modinfo entries.
        val final = rebuildModinfo(d, out, elf, modinfo, vermagic, requireLicense = true)

        // .gnu.linkonce.this_module: sh_size = sizeof(struct module), sh_addralign = 64.
        val tmShdr = readU64(final, 0x28).toInt() + thisMod.idx * elf.shentsize
        writeU64(final, tmShdr + 0x20, moduleSize.toLong() and 0xFFFFFFFFL)
        writeU64(final, tmShdr + 0x30, 64L)

        // __versions is intentionally emptied (the helper never touches versioned CRCs).
        elf.byName["__versions"]?.let { versions ->
            val sh = readU64(final, 0x28).toInt() + versions.idx * elf.shentsize
            writeU64(final, sh + 0x08, readU64(final, sh + 0x08) or 2L)
            writeU64(final, sh + 0x20, 0L)
        }

        return HelperBindResult(
            output = final,
            cfgOffset = cfgOff,
            patchedSymbols = patched,
            undefinedSymbols = totalUndefined,
        )
    }

    // ---------------------------------------------------------------- internals

    private fun detectKoUidOffset(w: ByteArray, tStart: Int, tEnd: Int, params: KoBindParams): Int {
        var c4 = 0
        var c8 = 0
        var i = tStart
        while (i + 4 <= tEnd) {
            val ins = readU32(w, i)
            if ((ins and MASK_HI) == LDR_X) {
                val imm = ((ins ushr 10) and 0xFFF) * 8
                if (imm == params.taskCredOff || imm == params.taskRealCredOff) {
                    val rt = ins and 0x1F
                    val lastJ = minOf(i + 20, tEnd - 4)
                    var j = i + 4
                    while (j <= lastJ) {
                        val ins2 = readU32(w, j)
                        if ((ins2 and MASK_HI) == LDR_W && ((ins2 ushr 5) and 0x1F) == rt) {
                            val wimm = ((ins2 ushr 10) and 0xFFF) * 4
                            if (wimm == 4) c4++ else if (wimm == 8) c8++
                        }
                        j += 4
                    }
                }
            }
            i += 4
        }
        val maxCount = maxOf(c4, c8)
        if (maxCount == 0 || (maxCount < 3 && params.credUidOff != 4 && params.credUidOff != 8)) {
            throw KoBindException("cannot detect ko cred uid offset (c4=$c4 c8=$c8)")
        }
        if (maxCount < 3) return params.credUidOff
        if (c4 > c8) return 4
        if (c8 > c4) return 8
        return if (params.credUidOff == 4 || params.credUidOff == 8) params.credUidOff else 4
    }

    private fun findDefinedSymbol(w: ByteArray, symtab: Section, strtab: Section, wanted: String): Int {
        var pos = 0
        while (pos + SYM_ENTRY_SIZE <= symtab.size) {
            val e = symtab.off + pos
            if (readU16(w, e + 6) != SHN_UNDEF) {
                val nameOff = readU32(w, e)
                if (nameOff != 0 && cstr(w, strtab.off + nameOff, strtab.off + strtab.size, "defined symbol") == wanted) {
                    return e
                }
            }
            pos += SYM_ENTRY_SIZE
        }
        return -1
    }

    /**
     * Builds the output image with a fresh `.modinfo` blob appended at an 8-byte boundary and
     * the section header table relocated to the end (same layout as `patch_ko.js` /
     * `bind_helper.js`): the kernel keeps the original `.modinfo` area for `struct module`
     * and reads `modinfo_attrs` from the relocated header.
     */
    private fun rebuildModinfo(
        original: ByteArray,
        working: ByteArray,
        elf: ElfImage,
        modinfo: Section,
        vermagic: String,
        requireLicense: Boolean,
    ): ByteArray {
        val entries = ArrayList<String>()
        val miOff = modinfo.off
        val miSize = modinfo.size
        var pos = 0
        while (pos < miSize) {
            var end = pos
            while (end < miSize && original[miOff + end] != 0.toByte()) end++
            if (end > pos) {
                val entry = String(original, miOff + pos, end - pos, Charsets.ISO_8859_1)
                if (!entry.startsWith("vermagic=") && !entry.startsWith("scmversion=")) entries.add(entry)
            }
            pos = if (end < miSize) end + 1 else miSize
        }
        entries.add("vermagic=$vermagic")
        val modinfoBytes = buildModinfo(entries)
        if (modinfoBytes.size > miSize + 1024) throw KoBindException("new modinfo too large")
        if (requireLicense) {
            val text = String(modinfoBytes, Charsets.ISO_8859_1)
            if (!text.contains("license=GPL\u0000") && !text.contains("license=Dual")) {
                throw KoBindException("license missing in modinfo")
            }
        }

        val origSize = working.size
        val appendOff = align8(origSize)
        val newShoff = align8(appendOff + modinfoBytes.size)
        val shTableBytes = elf.shentsize * elf.shnum
        val out = ByteArray(newShoff + shTableBytes)
        working.copyInto(out, 0, 0, origSize)
        modinfoBytes.copyInto(out, appendOff)
        original.copyInto(out, newShoff, elf.shoff, elf.shoff + shTableBytes)
        writeU64(out, 0x28, newShoff.toLong())
        val miShdr = newShoff + modinfo.idx * elf.shentsize
        writeU64(out, miShdr + 0x18, appendOff.toLong())
        writeU64(out, miShdr + 0x20, modinfoBytes.size.toLong())

        // Self-check: exact vermagic string present with NUL terminator.
        val expected = "vermagic=$vermagic\u0000".toByteArray(Charsets.ISO_8859_1)
        if (indexOf(out, expected) < 0) throw KoBindException("vermagic self-check failed")
        return out
    }

    private fun buildModinfo(entries: List<String>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        entries.forEach { entry ->
            out.write(entry.toByteArray(Charsets.ISO_8859_1))
            out.write(0)
        }
        return out.toByteArray()
    }

    private class Section(
        val idx: Int,
        val nameOff: Int,
        val type: Int,
        val flags: Long,
        val off: Int,
        val size: Int,
        val link: Int,
        val info: Int,
        val align: Long,
        val entsize: Long,
    ) {
        var name: String = ""
    }

    private class ElfImage(
        val sections: List<Section>,
        val shoff: Int,
        val shentsize: Int,
        val shnum: Int,
        val shstrndx: Int,
        val byName: Map<String, Section>,
    ) {
        fun strtabOf(symtab: Section): Section {
            val strtab = sections.getOrNull(symtab.link) ?: throw KoBindException("bad .symtab strtab link")
            if (strtab.type == SHT_NOBITS || strtab.size == 0) throw KoBindException("bad strtab")
            return strtab
        }

        companion object {
            fun parse(d: ByteArray): ElfImage {
                if (d.size < 64) throw KoBindException("not ELF64 LE ET_REL AArch64: too small")
                if (d[0] != 0x7f.toByte() || d[1] != 'E'.code.toByte() ||
                    d[2] != 'L'.code.toByte() || d[3] != 'F'.code.toByte() ||
                    (d[4].toInt() and 0xFF) != 2 || (d[5].toInt() and 0xFF) != 1 ||
                    readU16(d, 16) != 1 || readU16(d, 18) != 183
                ) {
                    throw KoBindException("not ELF64 LE ET_REL AArch64")
                }
                val shoffL = readU64(d, 0x28)
                if (shoffL < 0 || shoffL > Int.MAX_VALUE) throw KoBindException("bad section header offset")
                val shoff = shoffL.toInt()
                val shentsize = readU16(d, 0x3A)
                val shnum = readU16(d, 0x3C)
                val shstrndx = readU16(d, 0x3E)
                if (shentsize < 64 || shnum < 1 || shnum > 4096 || shstrndx >= shnum) {
                    throw KoBindException("bad section header table")
                }
                val shTableBytes = shentsize.toLong() * shnum
                if (shoff + shTableBytes > d.size) throw KoBindException("section table OOB")

                val list = ArrayList<Section>(shnum)
                for (i in 0 until shnum) {
                    val o = shoff + i * shentsize
                    list.add(
                        Section(
                            idx = i,
                            nameOff = readU32(d, o),
                            type = readU32(d, o + 4),
                            flags = readU64(d, o + 8),
                            off = toIntOffset(readU64(d, o + 0x18), "section offset"),
                            size = toIntOffset(readU64(d, o + 0x20), "section size"),
                            link = readU32(d, o + 0x28),
                            info = readU32(d, o + 0x2C),
                            align = readU64(d, o + 0x30),
                            entsize = readU64(d, o + 0x38),
                        ),
                    )
                }
                val shstr = list[shstrndx]
                if (shstr.type == SHT_NOBITS) throw KoBindException("bad shstrtab")
                list.forEach { s ->
                    s.name = cstr(d, shstr.off + s.nameOff, shstr.off + shstr.size, "section")
                }
                val byName = LinkedHashMap<String, Section>()
                list.forEach { byName[it.name] = it } // later sections win, like the JS reference
                return ElfImage(list, shoff, shentsize, shnum, shstrndx, byName)
            }

            private fun toIntOffset(value: Long, what: String): Int {
                if (value < 0 || value > Int.MAX_VALUE) throw KoBindException("$what out of range: $value")
                return value.toInt()
            }
        }
    }

    companion object {
        private const val SYM_ENTRY_SIZE = 24
        private const val SHT_NOBITS = 8
        private const val SHN_UNDEF = 0
        private const val SHN_ABS = 0xFFF1
        private const val VRHD_CFG_SIZE = 64L

        private const val OLD_PKL_PATH = "/data/system/packages.list"
        private val OLD_PKL: ByteArray = (OLD_PKL_PATH + "\u0000").toByteArray(Charsets.ISO_8859_1)

        private val LDR_X = 0xF9400000.toInt()
        private val LDR_W = 0xB9400000.toInt()
        private val MASK_HI = 0xFFC00000.toInt()
        private val MASK_STR = 0x3B000000
        private val VAL_STR = 0x39000000
        private val IMM12_MASK = 0xFFF shl 10
        private val STR_W_IMM_BASE = 0xB9000000.toInt()

        private fun align8(value: Int): Int = (value + 7) and 7.inv()

        private fun Char.isHexDigit(): Boolean =
            this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

        private fun readU16(b: ByteArray, off: Int): Int =
            (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

        private fun readU32(b: ByteArray, off: Int): Int =
            (b[off].toInt() and 0xFF) or
                ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16) or
                ((b[off + 3].toInt() and 0xFF) shl 24)

        private fun readU64(b: ByteArray, off: Int): Long {
            var result = 0L
            for (i in 0 until 8) {
                result = result or ((b[off + i].toLong() and 0xFFL) shl (8 * i))
            }
            return result
        }

        private fun writeU16(b: ByteArray, off: Int, value: Int) {
            b[off] = (value and 0xFF).toByte()
            b[off + 1] = ((value ushr 8) and 0xFF).toByte()
        }

        private fun writeU32(b: ByteArray, off: Int, value: Int) {
            b[off] = (value and 0xFF).toByte()
            b[off + 1] = ((value ushr 8) and 0xFF).toByte()
            b[off + 2] = ((value ushr 16) and 0xFF).toByte()
            b[off + 3] = ((value ushr 24) and 0xFF).toByte()
        }

        private fun writeU64(b: ByteArray, off: Int, value: Long) {
            for (i in 0 until 8) {
                b[off + i] = ((value ushr (8 * i)) and 0xFFL).toByte()
            }
        }

        private fun cstr(b: ByteArray, start: Int, maxEnd: Int, what: String): String {
            if (start < 0 || start >= maxEnd || maxEnd > b.size) {
                throw KoBindException("$what name OOB $start")
            }
            var end = start
            while (end < maxEnd && b[end] != 0.toByte()) end++
            if (end >= maxEnd) throw KoBindException("$what unterminated")
            return String(b, start, end - start, Charsets.ISO_8859_1)
        }

        private fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int = 0): Int {
            if (needle.isEmpty()) return from.coerceAtMost(haystack.size)
            val last = haystack.size - needle.size
            var i = from.coerceAtLeast(0)
            outer@ while (i <= last) {
                var j = 0
                while (j < needle.size) {
                    if (haystack[i + j] != needle[j]) {
                        i++
                        continue@outer
                    }
                    j++
                }
                return i
            }
            return -1
        }
    }
}

/** Result of [KoBinder.bindKernelSu]. */
data class KoBindResult(
    val output: ByteArray,
    val patchedSymbols: Int,
    val readSidePatched: Int,
    val writeSidePatched: Int,
    val koUidOffset: Int,
    val koEuidOffset: Int,
    val credDelta: Int,
)

/** Result of [KoBinder.bindHelper]. */
data class HelperBindResult(
    val output: ByteArray,
    val cfgOffset: Int,
    val patchedSymbols: Int,
    val undefinedSymbols: Int,
)

/** Fail-closed binding error with a diagnostic message. */
class KoBindException(message: String) : Exception(message)
