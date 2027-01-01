package com.onetap.root.core.modules

import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.VectorState

/**
 * Production [XposedModuleController]: [catalog] discovers installed modules/apps via
 * PackageManager, [cli] drives Vector's CLI through the shared Shizuku shell and starts the
 * Vector daemon through its service script when temporary root did not run module services.
 */
class AndroidXposedModuleController(
    private val catalog: XposedModuleCatalog,
    private val cli: VectorModuleCli,
) : XposedModuleController {

    override suspend fun scan(rootActive: Boolean): XposedModuleScan {
        val installed = catalog.installedModules()
        val apps = catalog.availableScopeApps()
        if (!rootActive || !cli.isShellAvailable()) {
            return XposedModuleScan(
                modules = installed,
                vectorAvailable = null,
                vectorState = VectorState.UNKNOWN,
                availableScopes = apps,
            )
        }
        val probe = cli.ensureReady()
        if (probe.state != VectorState.READY) {
            return XposedModuleScan(
                modules = installed,
                vectorAvailable = false,
                vectorState = probe.state,
                availableScopes = apps,
            )
        }
        val table = cli.listModules().orEmpty()
        val status = probe.status
        val modules = installed.map { module ->
            val enabled = table[module.packageName] == true
            module.copy(
                enabledInVector = enabled,
                assignedScopes = cli.listScopes(module.packageName),
            )
        }
        return XposedModuleScan(
            modules = modules,
            vectorAvailable = true,
            vectorVersion = status?.let { s ->
                if (s.apiVersion != null) "${s.frameworkVersion} · API ${s.apiVersion}" else s.frameworkVersion
            },
            availableScopes = apps,
            vectorState = VectorState.READY,
        )
    }

    override suspend fun connect(
        softReboot: Boolean,
        onLog: (LogLevel, String) -> Unit,
    ): XposedModuleConnectResult {
        val modules = catalog.installedModules()
        if (modules.isEmpty()) {
            return XposedModuleConnectResult(
                appliedModules = 0,
                addedScopes = 0,
                rebootRequested = false,
                failures = listOf("No supported Xposed modules installed"),
            )
        }
        if (!cli.isShellAvailable()) {
            return XposedModuleConnectResult(
                appliedModules = 0,
                addedScopes = 0,
                rebootRequested = false,
                failures = listOf("Shizuku shell is not available"),
            )
        }
        val probe = cli.ensureReady()
        if (probe.state != VectorState.READY) {
            return XposedModuleConnectResult(
                appliedModules = 0,
                addedScopes = 0,
                rebootRequested = false,
                failures = listOf(unavailableMessage(probe.state)),
            )
        }

        var applied = 0
        var added = 0
        val failures = ArrayList<String>()

        for (module in modules) {
            val name = module.displayName
            val pkg = module.packageName
            onLog(LogLevel.INFO, "Connecting $name ($pkg)…")

            val enableResult = cli.enable(pkg)
            val enableOk = enableResult.isSuccess && !VectorModuleCli.hasFailedEntries(enableResult.output)
            if (!enableOk) {
                val reason = enableResult.output.trim().ifEmpty { "exit ${enableResult.exitCode}" }
                failures.add("$name: enable failed: $reason")
                onLog(LogLevel.WARN, "$name: Vector enable failed: $reason")
                continue
            }
            applied++

            val existing = cli.listScopes(pkg).toSet()
            val missing = module.requestedScopes.filter { it !in existing }
            if (missing.isEmpty()) {
                onLog(LogLevel.INFO, "$name: enabled, requested scopes already present (${module.requestedScopes.size})")
                continue
            }
            val addResult = cli.addScopes(pkg, missing)
            added += addResult.added
            if (addResult.failure != null) {
                failures.add("$name: scope add failed: ${addResult.failure}")
                onLog(LogLevel.WARN, "$name: scope add failed: ${addResult.failure}")
            } else {
                onLog(LogLevel.INFO, "$name: enabled, scopes added: ${addResult.added}")
            }
        }

        var rebootRequested = false
        if (softReboot && applied > 0) {
            onLog(LogLevel.INFO, "Clean soft reboot to inject modules into system processes…")
            val requested = cli.cleanSoftReboot().requested
            rebootRequested = requested
            if (!requested) {
                failures.add("Soft reboot failed")
                onLog(LogLevel.WARN, "Soft reboot failed")
            } else {
                onLog(LogLevel.SUCCESS, "Soft reboot requested (temporary root is preserved)")
            }
        }

        return XposedModuleConnectResult(
            appliedModules = applied,
            addedScopes = added,
            rebootRequested = rebootRequested,
            failures = failures,
        )
    }

    override suspend fun setModuleEnabled(packageName: String, enabled: Boolean): ModuleActionResult {
        val failure = ensureVectorReady()
        if (failure != null) return ModuleActionResult(false, failure)
        val result = cli.setEnabled(packageName, enabled)
        return ModuleActionResult(result.success, result.message)
    }

    override suspend fun setModuleScopes(packageName: String, scopes: List<String>): ModuleActionResult {
        val failure = ensureVectorReady()
        if (failure != null) return ModuleActionResult(false, failure)
        val result = cli.setScopes(packageName, scopes)
        return ModuleActionResult(result.success, result.message)
    }

    override suspend fun softReboot(): Boolean = cli.cleanSoftReboot().requested

    /** Returns null when Vector is ready, otherwise a human-readable failure reason. */
    private suspend fun ensureVectorReady(): String? {
        if (!cli.isShellAvailable()) return "Shizuku shell is not available"
        val probe = cli.ensureReady()
        return if (probe.state == VectorState.READY) null else unavailableMessage(probe.state)
    }

    private fun unavailableMessage(state: VectorState): String = when (state) {
        VectorState.CLI_MISSING -> "Vector CLI not found at ${VectorModuleCli.CLI_PATH}"
        VectorState.DAEMON_NOT_RUNNING ->
            "Vector daemon is not running (connection refused). Soft reboot Android to start it."
        VectorState.UNKNOWN, VectorState.READY -> "Vector is unavailable"
    }
}
