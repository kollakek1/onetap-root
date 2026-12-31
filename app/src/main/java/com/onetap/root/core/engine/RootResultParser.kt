package com.onetap.root.core.engine

import com.onetap.root.core.shell.RootIdentity

/** Final marker printed by `wacom99491 run`. */
enum class RunVerdict {
    OK,
    FAIL,
    PARKED,
    TIMEOUT,
    NONE,
}

/**
 * Pure parsers for every machine-readable marker produced by the payload
 * (`wacom99491`, `stage.sh`, `runner.sh`, toybox tools).
 *
 * All functions are total: malformed input yields `null` / empty results, never an exception.
 */
object RootResultParser {

    /** KASLR slide must be non-zero and 2 MiB aligned (same rule as the native harness). */
    const val SLIDE_ALIGN_MASK: Long = 0x1FFFFFL

    private val SLIDE_REGEX = Regex("""P99491_SLIDE=(0[xX][0-9a-fA-F]+)""")
    private val MODULE_LIVE_REGEX = Regex("""(?m)^(?:kernelsu|vfcs_sec)\s+\d+\s+\d+\s+-\s+Live\b""")
    private val MODULE_PRESENT_REGEX = Regex("""(?m)^(?:kernelsu|vfcs_sec)\s+\S""")
    private val SHA_LINE_REGEX = Regex("""^([0-9a-fA-F]{64})\s+\*?(.+)$""")
    private val CHAIN_CODE_REGEX = Regex("""CHAIN_(?:RESULT|EXIT)\s+code=(-?\d+)""")
    private val INT_REGEX = Regex("""-?\d+""")

    /**
     * Validate and normalise a slide string (`0x...`). Returns lowercase `0x`-prefixed hex
     * without redundant leading zeros, or null when the value is malformed, zero or not
     * 2 MiB aligned.
     */
    fun normalizeSlide(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("0x", ignoreCase = true)) return null
        val hex = trimmed.substring(2)
        if (hex.isEmpty() || hex.length > 16 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val value = hex.toULongOrNull(16) ?: return null
        if (value == 0UL) return null
        if ((value and SLIDE_ALIGN_MASK.toULong()) != 0UL) return null
        return "0x" + hex.lowercase().trimStart('0').ifEmpty { "0" }
    }

    /** Parses `P99491_SLIDE=0x...` from `wacom99491 leak` output. */
    fun parseSlide(output: String): String? =
        SLIDE_REGEX.find(output)?.groupValues?.getOrNull(1)?.let { normalizeSlide(it) }

    /** Numeric value of a validated slide, or null. */
    fun parseSlideLong(raw: String): Long? {
        val normalized = normalizeSlide(raw) ?: return null
        val value = normalized.removePrefix("0x").toLongOrNull(16) ?: return null
        return value.takeIf { it > 0L }
    }

    /** Last `P99491_RUN_*` verdict printed in [log]. */
    fun parseRunVerdict(log: String): RunVerdict {
        var verdict = RunVerdict.NONE
        log.lineSequence().forEach { line ->
            when {
                line.contains("P99491_RUN_OK") -> verdict = RunVerdict.OK
                line.contains("P99491_RUN_FAIL") -> verdict = RunVerdict.FAIL
                line.contains("P99491_RUN_PARKED") -> verdict = RunVerdict.PARKED
                line.contains("P99491_RUN_TIMEOUT") -> verdict = RunVerdict.TIMEOUT
            }
        }
        return verdict
    }

    /** Parses `CHAIN_RESULT code=N` / `CHAIN_EXIT code=N` (runner status line). */
    fun parseChainCode(text: String): Int? = CHAIN_CODE_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()

    /** Parses `key=value` lines of `wacom99491 probe` output (bracketed log lines ignored). */
    fun parseProbeKv(output: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        output.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("[")) return@forEach
            val eq = line.indexOf('=')
            if (eq <= 0) return@forEach
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trim()
            if (key.isNotEmpty()) result[key] = value
        }
        return result
    }

    /**
     * Read-only probe eligibility (mirrors VivoRoot `Cve99491.probeEligible`):
     * shell uid 2000, 4 KiB pages, uhid + tracefs writable, SELinux enforce file readable
     * as `1`, `u:r:shell:s0` context and matching kernel release.
     */
    fun probeEligible(kv: Map<String, String>, expectedRelease: String): Boolean =
        kv["release"] == expectedRelease &&
            kv["expected_release"] == expectedRelease &&
            kv["uid"] == "2000" &&
            kv["page_size"] == "4096" &&
            kv["uhid_rw"] == "1" &&
            kv["tracefs_rw"] == "1" &&
            kv["selinux_enforce_file"] == "1" &&
            kv["context"].orEmpty().startsWith("u:r:shell:s0")

    /** True when `id` output reports uid 0 as root (`uid=0(root)`). */
    fun isRootIdOutput(output: String): Boolean = RootIdentity.isRootIdOutput(output)

    /** True when `/proc/modules` contains a live `kernelsu` (or renamed `vfcs_sec`) module. */
    fun isModuleLive(procModules: String): Boolean = MODULE_LIVE_REGEX.containsMatchIn(procModules)

    /** True when `/proc/modules` lists a `kernelsu` / `vfcs_sec` entry (any state). */
    fun isModulePresent(procModules: String): Boolean = MODULE_PRESENT_REGEX.containsMatchIn(procModules)

    /** Parses the integer stored in `chain.done` (exit code of `wacom99491 run`). */
    fun parseIntMarker(text: String): Int? =
        text.trim().lineSequence().firstOrNull()?.trim()?.takeIf { INT_REGEX.matches(it) }?.toIntOrNull()

    /** Parses `sha256sum` output into `path -> lowercase hex digest`. */
    fun parseSha256Sum(output: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        output.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            val match = SHA_LINE_REGEX.matchEntire(line) ?: return@forEach
            result[match.groupValues[2].trim()] = match.groupValues[1].lowercase()
        }
        return result
    }
}
