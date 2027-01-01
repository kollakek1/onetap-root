package com.onetap.root.core.modules

import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.ScopeAppOption
import com.onetap.root.core.model.VectorState
import com.onetap.root.core.model.XposedModule

/** Result of scanning installed modules, available apps and (when root is active) Vector state. */
data class XposedModuleScan(
    val modules: List<XposedModule>,
    val vectorAvailable: Boolean?,
    val vectorVersion: String? = null,
    val availableScopes: List<ScopeAppOption> = emptyList(),
    val vectorState: VectorState = VectorState.UNKNOWN,
)

/** Result of enabling modules in Vector, adding scopes and requesting a clean soft reboot. */
data class XposedModuleConnectResult(
    val appliedModules: Int,
    val addedScopes: Int,
    val rebootRequested: Boolean,
    val failures: List<String> = emptyList(),
)

/** Result of one module management operation (enable/disable, scope overwrite). */
data class ModuleActionResult(
    val success: Boolean,
    val message: String? = null,
)

/**
 * Full Xposed module management through Vector: scan modules/scopes, enable or disable one
 * module, overwrite a module's scope list, one-tap connect-all and clean userspace soft reboot.
 * Feature switches inside the modules themselves are never touched.
 */
interface XposedModuleController {
    suspend fun scan(rootActive: Boolean): XposedModuleScan

    suspend fun connect(
        softReboot: Boolean = true,
        onLog: (LogLevel, String) -> Unit = { _, _ -> },
    ): XposedModuleConnectResult

    suspend fun setModuleEnabled(packageName: String, enabled: Boolean): ModuleActionResult

    suspend fun setModuleScopes(packageName: String, scopes: List<String>): ModuleActionResult

    /** Kills stale Vector/Zygisk daemons and requests a soft reboot; true when it was started. */
    suspend fun softReboot(): Boolean
}
