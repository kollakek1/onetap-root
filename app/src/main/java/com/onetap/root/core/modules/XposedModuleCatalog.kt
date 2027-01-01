package com.onetap.root.core.modules

import android.content.Context
import android.content.pm.PackageManager
import com.onetap.root.core.model.ScopeAppOption
import com.onetap.root.core.model.XposedModule
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Discovers installed Xposed modules, the scopes they request and apps available as scopes. */
interface XposedModuleCatalog {
    suspend fun installedModules(): List<XposedModule>

    /** Installed apps (the `system` framework scope is pinned by the scope editor itself). */
    suspend fun availableScopeApps(): List<ScopeAppOption>
}

/**
 * Production catalog: dynamically detects every installed Xposed/libxposed module by inspecting
 * each APK's libxposed metadata files (module.prop, java_init.list, scope.list) and legacy
 * assets/xposed_init / assets/xposed_scope markers, so modules installed after OneTap
 * (or unknown to [XposedModuleRegistry]) are discovered too. Results are cached per package and
 * invalidated when the package's `lastUpdateTime` changes.
 */
class AndroidXposedModuleCatalog(
    context: Context,
    private val registry: List<KnownXposedModule> = XposedModuleRegistry.known,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : XposedModuleCatalog {
    private val appContext = context.applicationContext

    private data class CacheEntry(
        val stamp: Long,
        val module: XposedModule?,
    )

    private val cache = LinkedHashMap<String, CacheEntry>()

    override suspend fun installedModules(): List<XposedModule> = withContext(ioDispatcher) {
        val pm = appContext.packageManager
        val packages = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
        val knownByPackage = registry.associateBy { it.packageName }
        val detected = ArrayList<XposedModule>()

        for (pkgInfo in packages) {
            val pkg = pkgInfo.packageName
            if (pkg == appContext.packageName) continue
            val appInfo = pkgInfo.applicationInfo ?: continue
            val stamp = pkgInfo.lastUpdateTime
            val cached = synchronized(cache) { cache[pkg] }
            val module = if (cached != null && cached.stamp == stamp) {
                cached.module
            } else {
                val resolved = detectModule(pm, pkg, appInfo.sourceDir, knownByPackage[pkg])
                synchronized(cache) { cache[pkg] = CacheEntry(stamp, resolved) }
                resolved
            }
            if (module != null) detected.add(module)
        }
        detected.sortedWith(
            compareBy({ it.displayName.lowercase(Locale.ROOT) }, { it.packageName }),
        )
    }

    private fun detectModule(
        pm: PackageManager,
        packageName: String,
        sourceDir: String?,
        known: KnownXposedModule?,
    ): XposedModule? {
        val apk = sourceDir?.let(::File) ?: return null
        val metadata = XposedScopeMetadata.readMetadata(apk)
        if (!metadata.isXposedModule && known == null) return null
        val label = runCatching {
            pm.getPackageInfo(packageName, 0).applicationInfo?.loadLabel(pm)?.toString()?.trim()
        }.getOrNull().orEmpty()
        val displayName = known?.displayName?.takeIf { it.isNotBlank() }
            ?: metadata.moduleName?.takeIf { it.isNotBlank() }
            ?: label.ifEmpty { packageName }
        val scopes = (metadata.scopes + known?.fallbackScopes.orEmpty()).distinct()
        return XposedModule(
            packageName = packageName,
            displayName = displayName,
            requestedScopes = scopes,
            staticScope = metadata.staticScope,
        )
    }

    override suspend fun availableScopeApps(): List<ScopeAppOption> = withContext(ioDispatcher) {
        val pm = appContext.packageManager
        val apps = try {
            pm.getInstalledApplications(0)
        } catch (_: Exception) {
            emptyList()
        }
        apps.asSequence()
            .filter { it.packageName != "android" && it.packageName != "system" }
            .map { info ->
                val label = runCatching { info.loadLabel(pm).toString().trim() }.getOrDefault("")
                ScopeAppOption(
                    packageName = info.packageName,
                    label = label.ifEmpty { info.packageName },
                    installed = true,
                )
            }
            .sortedWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.packageName }))
            .toList()
    }
}
