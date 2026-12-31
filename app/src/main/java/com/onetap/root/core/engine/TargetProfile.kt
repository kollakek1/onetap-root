package com.onetap.root.core.engine

/**
 * Parameters of a `target.conf` + `ko.properties` calibration pair.
 *
 * `values` holds every `key=value` entry of `target.conf` (e.g. `sym_module_notify_list`,
 * `timer_site_low21`, `cred_uid`). The helper offsets needed for KO binding are derived
 * from the same keys the boot.img calibrator writes.
 */
data class TargetProfile(
    val release: String,
    val values: Map<String, String>,
    val vermagic: String? = null,
    val moduleSize: Int? = null,
    val koRelease: String? = null,
) {
    fun value(key: String): String? = values[key]

    /** Parses a hex (`0x...`) or decimal integer value of `target.conf`. */
    fun intValue(key: String): Int? {
        val raw = values[key]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (raw.startsWith("0x", ignoreCase = true)) raw.substring(2).toIntOrNull(16) else raw.toIntOrNull()
    }

    val credUidOff: Int? get() = intValue("cred_uid")
    val credEuidOff: Int? get() = intValue("cred_euid")
    val taskCredOff: Int? get() = intValue("ts_cred")
    val taskRealCredOff: Int? get() = intValue("ts_real_cred")

    /**
     * KO binding parameters, or null when `ko.properties` / `target.conf` lack the values
     * required for on-device binding (`module_size`, `cred_uid`, `cred_euid`, `ts_cred`,
     * `ts_real_cred`). `vermagic` falls back to the PD2425 default derived from `release`.
     */
    fun bindParams(): KoBindParams? {
        val size = moduleSize?.takeIf { it > 0 } ?: return null
        return KoBindParams(
            vermagic = vermagic?.takeIf { it.isNotBlank() } ?: deriveVermagic(release),
            moduleSize = size,
            credUidOff = credUidOff ?: return null,
            credEuidOff = credEuidOff ?: return null,
            taskCredOff = taskCredOff ?: return null,
            taskRealCredOff = taskRealCredOff ?: return null,
        )
    }

    companion object {
        /**
         * Parses `target.conf` (and optional `ko.properties`). Returns null when the file
         * has no usable `release=` line.
         */
        fun parse(targetConfText: String, koPropertiesText: String? = null): TargetProfile? {
            val values = LinkedHashMap<String, String>()
            targetConfText.lineSequence().forEach { raw ->
                val line = raw.trimEnd('\r').trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val eq = line.indexOf('=')
                if (eq <= 0) return@forEach
                values[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
            }
            val release = values["release"]?.takeIf { it.isNotBlank() } ?: return null
            val props = koPropertiesText?.let { parseProperties(it) } ?: emptyMap()
            return TargetProfile(
                release = release,
                values = values,
                vermagic = props["vermagic"]?.takeIf { it.isNotBlank() },
                moduleSize = props["module_size"]?.trim()?.toIntOrNull(),
                koRelease = props["release"]?.trim()?.takeIf { it.isNotBlank() },
            )
        }

        /**
         * Parses `ko.properties`-style `key=value` text. Values keep trailing spaces
         * (vermagic ends with `" vivo "`), only `\r` and comments are stripped.
         */
        fun parseProperties(text: String): Map<String, String> {
            val result = LinkedHashMap<String, String>()
            text.lineSequence().forEach { raw ->
                val line = raw.trimEnd('\r')
                if (line.isBlank() || line.trimStart().startsWith("#")) return@forEach
                val eq = line.indexOf('=')
                if (eq <= 0) return@forEach
                result[line.substring(0, eq).trim()] = line.substring(eq + 1)
            }
            return result
        }

        /** Vermagic of the PD2425 6.1.172 build (note the trailing space before NUL). */
        fun deriveVermagic(release: String): String =
            "$release SMP preempt mod_unload modversions aarch64 vivo "
    }
}

/** Parameters for binding the KernelSU LKM (`ko_bound.ko`) against a slide. */
data class KoBindParams(
    val vermagic: String,
    val moduleSize: Int,
    val credUidOff: Int,
    val credEuidOff: Int,
    val taskCredOff: Int,
    val taskRealCredOff: Int,
    val pklShort: String = DEFAULT_PKL_SHORT,
) {
    companion object {
        /** Short path written into the LKM instead of `/data/system/packages.list`. */
        const val DEFAULT_PKL_SHORT = "/data/local/tmp/p99491"
    }
}
