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

    /** Installed apps (excluding the `android` framework, which the UI pins itself). */
    suspend fun availableScopeApps(): List<ScopeAppOption>
}

/**
 * Production catalog: checks the known module packages through [PackageManager], merges scopes
 * and `staticScope` from APK metadata with the registry fallback, and enumerates installed apps
 * for the scope editor.
 *
 * The manifest declares package-visibility `<queries>` entries for every known module and
 * requests `QUERY_ALL_PACKAGES` so the scope picker can list every installed app on Android 11+.
 */
class AndroidXposedModuleCatalog(
    context: Context,
    private val registry: List<KnownXposedModule> = XposedModuleRegistry.known,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : XposedModuleCatalog {
    private val appContext = context.applicationContext

    override suspend fun installedModules(): List<XposedModule> = withContext(ioDispatcher) {
        val pm = appContext.packageManager
        registry.mapNotNull { spec ->
            val info = try {
                pm.getPackageInfo(spec.packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            } ?: return@mapNotNull null
            val apk = info.applicationInfo?.sourceDir?.let(::File)
            val metadata = apk?.let { XposedScopeMetadata.readMetadata(it) }
            val scopes = (metadata?.scopes.orEmpty() + spec.fallbackScopes).distinct()
            XposedModule(
                packageName = spec.packageName,
                displayName = spec.displayName,
                requestedScopes = scopes,
                staticScope = metadata?.staticScope == true,
            )
        }
    }

    override suspend fun availableScopeApps(): List<ScopeAppOption> = withContext(ioDispatcher) {
        val pm = appContext.packageManager
        val apps = try {
            pm.getInstalledApplications(0)
        } catch (_: Exception) {
            emptyList()
        }
        apps.asSequence()
            .filter { it.packageName != "android" }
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
