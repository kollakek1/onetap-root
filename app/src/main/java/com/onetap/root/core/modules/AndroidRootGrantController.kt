package com.onetap.root.core.modules

import android.content.Context
import android.content.pm.PackageManager
import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.RootAccessApp
import com.onetap.root.core.shell.ShellExecutor
import com.onetap.root.core.shell.ShellQuote
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Production [RootGrantController]: talks to the bundled `ksu_grant` helper through the Shizuku
 * shell and reads the installed app list from [PackageManager].
 */
class AndroidRootGrantController(
    context: Context,
    private val shell: ShellExecutor,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RootGrantController {
    private val appContext = context.applicationContext
    private val helperAsset = "ksu_grant"
    private val managerAsset = "ksu_manager.apk"

    @Volatile
    private var helperStaged = false

    override suspend fun scan(rootActive: Boolean): RootAccessScan {
        val pm = appContext.packageManager
        val manager = managerInfo(pm)
        val apps = installedApps(pm)
        if (!rootActive) {
            return RootAccessScan(
                apps = apps,
                managerInstalled = manager != null,
                managerVersion = manager?.versionName,
                available = false,
            )
        }
        if (manager == null || manager.appid <= 0) {
            return RootAccessScan(
                apps = apps,
                managerInstalled = false,
                available = false,
                error = "KernelSU Manager is not installed",
            )
        }
        if (!ensureHelper()) {
            return RootAccessScan(
                apps = apps,
                managerInstalled = true,
                managerVersion = manager.versionName,
                available = false,
                error = "Failed to stage ksu_grant helper",
            )
        }
        val result = runHelper("snapshot ${manager.appid}")
        if (!isOk(result.output)) {
            return RootAccessScan(
                apps = apps,
                managerInstalled = true,
                managerVersion = manager.versionName,
                available = false,
                error = helperError(result.output, "KernelSU Manager is not crowned yet; restart Android (soft reboot) or re-run One Tap Root"),
            )
        }
        val allowed = parseSnapshot(result.output)
        return RootAccessScan(
            apps = apps.map { app -> app.copy(granted = app.uid in allowed) },
            managerInstalled = true,
            managerVersion = manager.versionName,
            available = true,
        )
    }

    override suspend fun setGranted(packageName: String, uid: Int, granted: Boolean): ModuleActionResult {
        val manager = managerInfo(appContext.packageManager)
            ?: return ModuleActionResult(false, "KernelSU Manager is not installed")
        if (!ensureHelper()) return ModuleActionResult(false, "Failed to stage ksu_grant helper")
        val verb = if (granted) "grant" else "revoke"
        val result = runHelper("$verb ${manager.appid} $uid ${ShellQuote.quote(packageName)}")
        return if (isOk(result.output)) {
            ModuleActionResult(true)
        } else {
            ModuleActionResult(
                false,
                helperError(
                    result.output,
                    "KernelSU refused the profile change; restart Android (soft reboot) or re-run One Tap Root",
                ),
            )
        }
    }

    override suspend fun grantPackages(
        packages: List<String>,
        onLog: (LogLevel, String) -> Unit,
    ): List<String> {
        val pm = appContext.packageManager
        val manager = managerInfo(pm)
        if (manager == null) {
            onLog(LogLevel.WARN, "KernelSU Manager is not installed; app root grants are skipped")
            return emptyList()
        }
        if (!ensureHelper()) {
            onLog(LogLevel.WARN, "Failed to stage ksu_grant helper; app root grants are skipped")
            return emptyList()
        }
        val granted = ArrayList<String>()
        for (pkg in packages.distinct()) {
            val uid = uidOf(pm, pkg) ?: continue
            val result = setGranted(pkg, uid, granted = true)
            if (result.success) {
                granted.add(pkg)
            } else {
                onLog(LogLevel.WARN, "Root grant failed for $pkg: ${result.message}")
            }
        }
        if (granted.isNotEmpty()) {
            onLog(LogLevel.SUCCESS, "Root granted: ${granted.joinToString()}")
        }
        return granted
    }

    override suspend fun installManager(): ModuleActionResult {
        val bytes = withContext(ioDispatcher) {
            runCatching { appContext.assets.open("payload/$managerAsset").use { it.readBytes() } }.getOrNull()
        } ?: return ModuleActionResult(false, "Bundled KernelSU Manager APK is missing")
        if (!shell.writeFile(MANAGER_PATH, bytes, ShellExecutor.MODE_EXECUTABLE)) {
            return ModuleActionResult(false, "Failed to stage KernelSU Manager APK")
        }
        val result = shell.exec(
            "su -c ${ShellQuote.quote("pm install -r ${ShellQuote.quote(MANAGER_PATH)}")} 2>&1",
            INSTALL_TIMEOUT_MS,
        )
        val out = result.output.trim()
        return if (result.isSuccess && out.contains("Success", ignoreCase = true)) {
            ModuleActionResult(true)
        } else {
            ModuleActionResult(false, out.ifEmpty { "pm install exited ${result.exitCode}" })
        }
    }

    // ---------------------------------------------------------------- helpers

    private data class ManagerInfo(val appid: Int, val versionName: String?)

    private fun managerInfo(pm: PackageManager): ManagerInfo? {
        val info = runCatching { pm.getPackageInfo(MANAGER_PACKAGE, 0) }.getOrNull() ?: return null
        val uid = info.applicationInfo?.uid ?: return null
        return ManagerInfo(appid = uid % 100000, versionName = info.versionName)
    }

    private fun installedApps(pm: PackageManager): List<RootAccessApp> {
        val packages = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
        return packages.asSequence()
            .mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val pkg = pkgInfo.packageName
                if (pkg == appContext.packageName || pkg == MANAGER_PACKAGE) return@mapNotNull null
                val uid = appInfo.uid
                if (uid < 10000) return@mapNotNull null
                val label = runCatching { appInfo.loadLabel(pm).toString().trim() }.getOrDefault("")
                RootAccessApp(
                    packageName = pkg,
                    label = label.ifEmpty { pkg },
                    uid = uid,
                )
            }
            .sortedWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.packageName }))
            .toList()
    }

    private fun uidOf(pm: PackageManager, packageName: String): Int? =
        runCatching { pm.getPackageInfo(packageName, 0).applicationInfo?.uid }.getOrNull()
            ?.takeIf { it >= 10000 }

    private suspend fun ensureHelper(): Boolean {
        if (helperStaged) return true
        val bytes = withContext(ioDispatcher) {
            runCatching { appContext.assets.open("payload/$helperAsset").use { it.readBytes() } }.getOrNull()
        } ?: return false
        val ok = shell.writeFile(HELPER_PATH, bytes, ShellExecutor.MODE_EXECUTABLE)
        if (ok) helperStaged = true
        return ok
    }

    private suspend fun runHelper(args: String) =
        shell.exec("su -c ${ShellQuote.quote("$HELPER_PATH $args")} 2>&1", HELPER_TIMEOUT_MS)

    private fun isOk(output: String): Boolean = output.lineSequence().any { it.trim().startsWith("OK ") }

    private fun helperError(output: String, fallback: String): String {
        val line = output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("ERR:") }
        return line?.removePrefix("ERR:")?.takeIf { it.isNotBlank() } ?: fallback
    }

    companion object {
        const val MANAGER_PACKAGE = "me.weishu.kernelsu"
        const val HELPER_PATH = "/data/local/tmp/onetap_ksu_grant"
        const val MANAGER_PATH = "/data/local/tmp/onetap_ksu_manager.apk"
        private const val HELPER_TIMEOUT_MS = 15_000L
        private const val INSTALL_TIMEOUT_MS = 90_000L

        /** Parses `ALLOW <uid>` lines from the helper's `snapshot` output. */
        fun parseSnapshot(output: String): Set<Int> =
            output.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("ALLOW ") }
                .mapNotNull { it.removePrefix("ALLOW ").trim().toIntOrNull() }
                .toSet()
    }
}
