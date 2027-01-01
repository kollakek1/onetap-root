package com.onetap.root.core.modules

import java.io.File
import java.util.zip.ZipFile

/**
 * Reads requested LSPosed/libxposed scopes and module properties from module APK metadata.
 *
 * Supported metadata (libxposed API 101/102 conventions):
 * - `META-INF/xposed/scope.list` (static scope list)
 * - `assets/xposed_scope` (legacy requested scope list)
 * - `META-INF/xposed/module.prop` (`key=value`, e.g. `staticScope=true`)
 *
 * `system` is LSPosed's alias for the Android framework package and is normalised to `android`,
 * which is the package name Vector stores in its scope table.
 */
object XposedScopeMetadata {
    const val ENTRY_SCOPE_LIST = "META-INF/xposed/scope.list"
    const val ENTRY_LEGACY_SCOPE = "assets/xposed_scope"
    const val ENTRY_MODULE_PROP = "META-INF/xposed/module.prop"

    private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    /** Scope list plus flags parsed from an APK's libxposed metadata. */
    data class XposedApkMetadata(
        val scopes: List<String> = emptyList(),
        val staticScope: Boolean = false,
    )

    /** Normalises raw metadata lines into a stable, de-duplicated package list. */
    fun parse(lines: Sequence<String>): List<String> {
        val result = LinkedHashSet<String>()
        lines.forEach { raw ->
            val token = raw.trim()
            if (token.isEmpty() || token.startsWith("#")) return@forEach
            val pkg = if (token == "system") "android" else token
            if (pkg == "android" || PACKAGE_NAME.matches(pkg)) result.add(pkg)
        }
        return result.toList()
    }

    /** Parses `key=value` lines of `module.prop` into a map. */
    fun parseProperties(lines: Sequence<String>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        lines.forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val eq = line.indexOf('=')
            if (eq <= 0) return@forEach
            result[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
        }
        return result
    }

    /**
     * Reads scope lists and `staticScope` from an APK file. Returns empty metadata when the APK
     * cannot be opened or has no metadata (callers fall back to the registry).
     */
    fun readMetadata(apk: File): XposedApkMetadata {
        if (!apk.isFile) return XposedApkMetadata()
        return try {
            ZipFile(apk).use { zip ->
                val lines = ArrayList<String>()
                for (entryName in listOf(ENTRY_SCOPE_LIST, ENTRY_LEGACY_SCOPE)) {
                    val entry = zip.getEntry(entryName) ?: continue
                    zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { reader ->
                        reader.forEachLine { lines.add(it) }
                    }
                }
                val props = zip.getEntry(ENTRY_MODULE_PROP)?.let { entry ->
                    val propLines = ArrayList<String>()
                    zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { reader ->
                        reader.forEachLine { propLines.add(it) }
                    }
                    parseProperties(propLines.asSequence())
                }.orEmpty()
                XposedApkMetadata(
                    scopes = parse(lines.asSequence()),
                    staticScope = props["staticScope"]?.equals("true", ignoreCase = true) == true,
                )
            }
        } catch (_: Exception) {
            XposedApkMetadata()
        }
    }

    /** Convenience wrapper returning only the scope list. */
    fun readFromApk(apk: File): List<String> = readMetadata(apk).scopes
}
