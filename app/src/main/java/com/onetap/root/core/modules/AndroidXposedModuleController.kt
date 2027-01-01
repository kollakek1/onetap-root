package com.onetap.root.core.modules

import com.onetap.root.core.model.LogLevel

/**
 * Production [XposedModuleController]: [catalog] discovers installed modules/apps via
 * PackageManager, [cli] drives Vector's CLI through the shared Shizuku shell.
 */
class AndroidXposedModuleController(
    private val catalog: XposedModuleCatalog,
    private val cli: VectorModuleCli,
) : XposedModuleController {

    override suspend fun scan(rootActive: Boolean): XposedModuleScan {
        val installed = catalog.installedModules()
        val apps = catalog.availableScopeApps()
        if (!rootActive) {
            return XposedModuleScan(
                modules = installed,
                vectorAvailable = null,
                availableScopes = apps,
            )
        }
        if (!cli.isAvailable()) {
            return XposedModuleScan(
                modules = installed,
                vectorAvailable = false,
                availableScopes = apps,
            )
        }
        val table = cli.listModules().orEmpty()
        val status = cli.status()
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
        if (!cli.isAvailable()) {
            return XposedModuleConnectResult(
                appliedModules = 0,
                addedScopes = 0,
                rebootRequested = false,
                failures = listOf("Vector CLI not found at ${VectorModuleCli.CLI_PATH}"),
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
        if (!cli.isAvailable()) return ModuleActionResult(false, "Vector CLI not found at ${VectorModuleCli.CLI_PATH}")
        val result = cli.setEnabled(packageName, enabled)
        return ModuleActionResult(result.success, result.message)
    }

    override suspend fun setModuleScopes(packageName: String, scopes: List<String>): ModuleActionResult {
        if (!cli.isAvailable()) return ModuleActionResult(false, "Vector CLI not found at ${VectorModuleCli.CLI_PATH}")
        val result = cli.setScopes(packageName, scopes)
        return ModuleActionResult(result.success, result.message)
    }

    override suspend fun softReboot(): Boolean = cli.cleanSoftReboot().requested
}
