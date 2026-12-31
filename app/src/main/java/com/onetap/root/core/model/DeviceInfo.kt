package com.onetap.root.core.model

/**
 * Immutable snapshot of the device state relevant to the OneTap Root flow.
 *
 * Everything here is plain data (no Android types) so it can be produced by
 * [com.onetap.root.core.data.DeviceInfoProvider] fakes in unit tests and rendered
 * directly by the UI layer.
 *
 * @property manufacturer value of `ro.product.manufacturer` (e.g. "vivo")
 * @property model value of `ro.product.model` (e.g. "V2425A")
 * @property device value of `ro.product.device` (e.g. "PD2425")
 * @property androidRelease value of `ro.build.version.release` (e.g. "17")
 * @property sdk value of `ro.build.version.sdk` (e.g. 37)
 * @property kernelRelease value of `uname -r` (e.g. "6.1.172-android14-11-maybe-dirty")
 * @property buildFingerprint value of `ro.build.fingerprint`
 * @property selinuxEnforcing `getenforce` == "Enforcing" (or `/sys/fs/selinux/enforce` == 1)
 * @property rootActive `su -c id` from the shell uid (2000) returns `uid=0(root)`
 * @property marketName optional `ro.vivo.market.name` (e.g. "iQOO Neo10")
 * @property buildDisplay optional `ro.build.display.id` (e.g. "PD2425_A_17.2.15.3.W10")
 */
data class DeviceInfo(
    val manufacturer: String = "",
    val model: String = "",
    val device: String = "",
    val androidRelease: String = "",
    val sdk: Int = 0,
    val kernelRelease: String = "",
    val buildFingerprint: String = "",
    val selinuxEnforcing: Boolean = false,
    val rootActive: Boolean = false,
    val marketName: String = "",
    val buildDisplay: String = "",
    /** False when SELinux state could not be read yet (neither locally nor through Shizuku). */
    val selinuxKnown: Boolean = true,
) {
    /** True when at least the kernel release or the model could be read. */
    val isLoaded: Boolean
        get() = kernelRelease.isNotBlank() || model.isNotBlank() || device.isNotBlank()

    /** Human readable model label, e.g. "iQOO Neo10 (V2425A / PD2425)". */
    val displayName: String
        get() {
            val ids = listOf(model, device).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val suffix = if (ids.isEmpty()) "" else " (${ids.joinToString(" / ")})"
            val base = marketName.trim().ifEmpty { ids.firstOrNull() ?: manufacturer.trim().ifEmpty { "Unknown device" } }
            return base + if (marketName.isNotBlank()) suffix else ""
        }
}
