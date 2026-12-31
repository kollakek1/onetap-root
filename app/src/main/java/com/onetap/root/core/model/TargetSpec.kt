package com.onetap.root.core.model

/**
 * Target device profile this build of the app knows how to root.
 *
 * The kernel release is the hard gate: the `target.conf` profile is calibrated for
 * an exact kernel build, so a mismatch must fail closed before anything is staged.
 * Model aliases are matched against any of `model`, `device`, `marketName`.
 */
data class TargetSpec(
    val kernelRelease: String,
    val displayName: String,
    val modelAliases: Set<String>,
    val manufacturerAliases: Set<String> = setOf("vivo", "iqoo"),
) {
    fun matchesManufacturer(device: DeviceInfo): Boolean {
        val manufacturer = device.manufacturer.trim()
        if (manufacturer.isEmpty()) return true // unknown manufacturer is not a hard fail
        return manufacturerAliases.any { it.equals(manufacturer, ignoreCase = true) }
    }

    fun matchesModel(device: DeviceInfo): Boolean {
        val candidates = listOf(device.model, device.device, device.marketName)
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return false
        val aliases = modelAliases.map { it.trim().uppercase() }.toSet()
        return candidates.any { it in aliases }
    }

    fun matchesKernel(device: DeviceInfo): Boolean = device.kernelRelease.trim() == kernelRelease

    companion object {
        /** Kernel release of build PD2425_A_17.2.15.3.W10 (OriginOS 7 / Android 17). */
        const val KERNEL_PD2425_17_2_15_3 = "6.1.172-android14-11-maybe-dirty"

        /** iQOO Neo10 (PD2425 / V2425A), OriginOS 7, build PD2425_A_17.2.15.3.W10. */
        val IQOO_NEO_10_PD2425 = TargetSpec(
            kernelRelease = KERNEL_PD2425_17_2_15_3,
            displayName = "iQOO Neo10 (PD2425 / V2425A)",
            modelAliases = setOf("PD2425", "V2425A", "iQOO Neo10", "iQOO Neo10 5G"),
        )
    }
}
