package com.onetap.root.core.modules

import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.RootAccessApp

/** Result of scanning installed apps and their KernelSU root grant state. */
data class RootAccessScan(
    val apps: List<RootAccessApp>,
    val managerInstalled: Boolean,
    val managerVersion: String? = null,
    val available: Boolean = false,
    val error: String? = null,
)

/**
 * Grants KernelSU root (`allow_su` app profile) to installed apps.
 *
 * KernelSU only lets its crowned manager app id call `SET_APP_PROFILE`. The bundled native helper
 * temporarily becomes that manager uid in a private mount namespace, installs the KernelSU driver
 * fd through the reboot-magic kprobe and writes the app profile. The official KernelSU Manager
 * APK is bundled as an asset so the kernel can crown it; the user does not need to configure it.
 */
interface RootGrantController {
    suspend fun scan(rootActive: Boolean): RootAccessScan

    suspend fun setGranted(packageName: String, uid: Int, granted: Boolean): ModuleActionResult

    /** Grants root to all installed packages from [packages]; returns the ones granted now. */
    suspend fun grantPackages(
        packages: List<String>,
        onLog: (LogLevel, String) -> Unit = { _, _ -> },
    ): List<String>

    /** Installs/updates the bundled official KernelSU Manager APK (needed for manager crown). */
    suspend fun installManager(): ModuleActionResult
}
