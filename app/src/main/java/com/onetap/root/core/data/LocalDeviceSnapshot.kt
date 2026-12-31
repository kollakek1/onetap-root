package com.onetap.root.core.data

/**
 * Device facts readable inside the app sandbox without Shizuku / shell access.
 *
 * `ShellDeviceInfoProvider` uses this as a base snapshot and overlays values read through the
 * shell (uid 2000 via Shizuku) when available. This keeps the device card useful even when
 * Shizuku is not installed, not running or permission has not been granted yet.
 *
 * Plain data class (no Android imports) so it can be constructed in JVM unit tests.
 */
data class LocalDeviceSnapshot(
    val manufacturer: String = "",
    val model: String = "",
    val device: String = "",
    val androidRelease: String = "",
    val sdk: Int = 0,
    val kernelRelease: String = "",
    val buildFingerprint: String = "",
    val buildDisplay: String = "",
    val marketName: String = "",
    /** `true` = Enforcing, `false` = Permissive/Disabled, `null` = could not be read locally. */
    val selinuxEnforcing: Boolean? = null,
) {
    val isLoaded: Boolean
        get() = model.isNotBlank() || device.isNotBlank() || kernelRelease.isNotBlank()
}
