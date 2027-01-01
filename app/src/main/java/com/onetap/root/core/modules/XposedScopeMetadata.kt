package com.onetap.root.core.modules

import java.io.File
import java.util.zip.ZipFile

/**
 * Reads requested LSPosed/libxposed scopes and module properties from module APK metadata.
 *
 * Supported metadata (libxposed API 101/102 and legacy Xposed conventions):
 * - `META-INF/xposed/module.prop` (`key=value`, e.g. `staticScope=true`) — module marker
 * - `META-INF/xposed/java_init.list` — module marker
 * - `META-INF/xposed/scope.list` (static scope list)
 * - `assets/xposed_init` — legacy Xposed module marker
 * - `assets/xposed_scope` (legacy requested scope list)
 *
 * Scope entries are kept verbatim: Vector's `system` entry is the system_server scope alias and
 * must not be rewritten to `android` (static-scope claims compare the literal names).
 */
object XposedScopeMetadata {
    const val ENTRY_SCOPE_LIST = "META-INF/xposed/scope.list"
    const val ENTRY_LEGACY_SCOPE = "assets/xposed_scope"
    const val ENTRY_MODULE_PROP = "META-INF/xposed/module.prop"
    const val ENTRY_JAVA_INIT = "META-INF/xposed/java_init.list"
    const val ENTRY_LEGACY_INIT = "assets/xposed_init"

    private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    private val SINGLE_LABEL_SCOPES = setOf("system", "android")

    /** Scope list, flags and markers parsed from an APK's Xposed metadata. */
    data class XposedApkMetadata(
        val scopes: List<String> = emptyList(),
        val staticScope: Boolean = false,
        val isXposedModule: Boolean = false,
        val moduleName: String? = null,
    )

    /** Normalises raw metadata lines into a stable, de-duplicated package list. */
    fun parse(lines: Sequence<String>): List<String> {
        val result = LinkedHashSet<String>()
        lines.forEach { raw ->
            val token = raw.trim()
            if (token.isEmpty() || token.startsWith("#")) return@forEach
            if (token in SINGLE_LABEL_SCOPES || PACKAGE_NAME.matches(token)) result.add(token)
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
     * Reads scope lists, markers and `staticScope` from an APK file. Returns empty metadata when
     * the APK cannot be opened or is not an Xposed module.
     */
    fun readMetadata(apk: File): XposedApkMetadata {
        if (!apk.isFile) return XposedApkMetadata()
        return try {
            ZipFile(apk).use { zip ->
                val hasProp = zip.getEntry(ENTRY_MODULE_PROP) != null
                val hasJavaInit = zip.getEntry(ENTRY_JAVA_INIT) != null
                val hasLegacyInit = zip.getEntry(ENTRY_LEGACY_INIT) != null
                val scopeEntries = listOf(ENTRY_SCOPE_LIST, ENTRY_LEGACY_SCOPE).filter { zip.getEntry(it) != null }
                if (!hasProp && !hasJavaInit && !hasLegacyInit && scopeEntries.isEmpty()) {
                    return XposedApkMetadata()
                }
                val lines = ArrayList<String>()
                for (entryName in scopeEntries) {
                    zip.getInputStream(zip.getEntry(entryName)).bufferedReader(Charsets.UTF_8).use { reader ->
                        reader.forEachLine { lines.add(it) }
                    }
                }
                val props = if (hasProp) {
                    val propLines = ArrayList<String>()
                    zip.getInputStream(zip.getEntry(ENTRY_MODULE_PROP)).bufferedReader(Charsets.UTF_8).use { reader ->
                        reader.forEachLine { propLines.add(it) }
                    }
                    parseProperties(propLines.asSequence())
                } else {
                    emptyMap()
                }
                XposedApkMetadata(
                    scopes = parse(lines.asSequence()),
                    staticScope = props["staticScope"]?.equals("true", ignoreCase = true) == true,
                    isXposedModule = true,
                    moduleName = props["name"]?.takeIf { it.isNotBlank() },
                )
            }
        } catch (_: Exception) {
            XposedApkMetadata()
        }
    }

    /** Convenience wrapper returning only the scope list. */
    fun readFromApk(apk: File): List<String> = readMetadata(apk).scopes
}
