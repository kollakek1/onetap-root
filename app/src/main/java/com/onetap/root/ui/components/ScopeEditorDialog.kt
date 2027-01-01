package com.onetap.root.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.ScopeAppUi
import com.onetap.root.ui.model.XposedModuleUi
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings

/**
 * Full-screen-ish scope editor for one Xposed module.
 *
 * - Dynamic-scope modules (`staticScope=false`): the module's requested scopes are pinned on top
 *   and every installed app (plus the `android` system framework) is available below; the list is
 *   searchable by app label or package name.
 * - Static-scope modules (`staticScope=true`): only the apps the module claims in its metadata can
 *   be toggled, because Vector refuses to add anything beyond that list.
 *
 * The dialog is purely presentational: [onSave] receives the ordered package list, the host sends
 * it to Vector and closes the dialog.
 */
@Composable
fun ScopeEditorDialog(
    module: XposedModuleUi,
    availableScopes: List<ScopeAppUi>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme

    var selected by remember(module.packageName) { mutableStateOf(module.assignedScopes.toSet()) }
    var query by rememberSaveable(module.packageName) { mutableStateOf("") }

    val requested = module.requestedScopes
    val requestedSet = remember(requested) { requested.toSet() }
    val installedByPackage = remember(availableScopes) {
        availableScopes.associateBy { it.packageName }
    }

    fun labelFor(pkg: String): String = when {
        pkg == "system" -> strings.modulesScopeSystemFramework
        else -> installedByPackage[pkg]?.label ?: pkg
    }

    fun isInstalled(pkg: String): Boolean =
        pkg == "system" || pkg == "android" || installedByPackage.containsKey(pkg)

    fun matches(pkg: String, label: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return label.contains(q, ignoreCase = true) || pkg.contains(q, ignoreCase = true)
    }

    val requestedFiltered = requested.filter { matches(it, labelFor(it)) }

    // Apps shown in the "all apps" section: system framework first, then installed apps that are
    // not already listed in the requested section (static-scope modules show only requested apps).
    val otherApps: List<ScopeAppUi> = if (module.staticScope) {
        emptyList()
    } else {
        buildList {
            if ("system" !in requestedSet) {
                val systemLabel = strings.modulesScopeSystemFramework
                if (matches("system", systemLabel)) {
                    add(ScopeAppUi("system", systemLabel, installed = true))
                }
            }
            availableScopes.forEach { app ->
                if (app.packageName !in requestedSet && app.packageName != "system" &&
                    app.packageName != "android" && matches(app.packageName, app.label)
                ) {
                    add(app)
                }
            }
        }
    }

    fun toggle(pkg: String, checked: Boolean) {
        selected = if (checked) selected + pkg else selected - pkg
    }

    fun buildOrderedSelection(): List<String> {
        val ordered = ArrayList<String>()
        requested.forEach { if (it in selected) ordered.add(it) }
        if ("system" in selected && "system" !in requestedSet && "system" !in ordered) ordered.add("system")
        availableScopes.forEach { app ->
            if (app.packageName in selected && app.packageName !in ordered) ordered.add(app.packageName)
        }
        // Keep any selected package that is not in the current catalogs (e.g. an uninstalled
        // requested app) so opening and saving never drops it silently.
        selected.forEach { if (it !in ordered && it in requestedSet) ordered.add(it) }
        return ordered
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .padding(10.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = scheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.modulesScopeDialogTitle(module.displayName),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = module.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = OneTapIcons.Close,
                            contentDescription = strings.modulesScopeCancel,
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (module.staticScope) strings.modulesScopeDescStatic else strings.modulesScopeDescDynamic,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.modulesScopeSearch) },
                    shape = MaterialTheme.shapes.medium,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.modulesScopeSelected(selected.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { selected = requested.toSet() }) {
                        Text(strings.modulesScopeResetRequested)
                    }
                    TextButton(onClick = { selected = emptySet() }) {
                        Text(strings.modulesScopeClear)
                    }
                }
                HorizontalDivider(color = scheme.outlineVariant)
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (requestedFiltered.isNotEmpty()) {
                        item(key = "header-requested") {
                            ScopeSectionLabel(strings.modulesScopeSectionRequested(requested.size))
                        }
                        items(requestedFiltered, key = { "req:$it" }) { pkg ->
                            ScopeRow(
                                packageName = pkg,
                                label = labelFor(pkg),
                                installed = isInstalled(pkg),
                                checked = pkg in selected,
                                onCheckedChange = { toggle(pkg, it) },
                            )
                        }
                    }
                    if (otherApps.isNotEmpty()) {
                        item(key = "header-all") {
                            ScopeSectionLabel(strings.modulesScopeSectionAll)
                        }
                        items(otherApps, key = { "all:${it.packageName}" }) { app ->
                            ScopeRow(
                                packageName = app.packageName,
                                label = app.label,
                                installed = app.installed,
                                checked = app.packageName in selected,
                                onCheckedChange = { toggle(app.packageName, it) },
                            )
                        }
                    }
                    if (requestedFiltered.isEmpty() && otherApps.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = strings.modulesScopeNoResults,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = scheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(strings.modulesScopeCancel)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onSave(buildOrderedSelection()); onDismiss() }) {
                        Text(strings.modulesScopeSave(selected.size))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
    )
}

@Composable
private fun ScopeRow(
    packageName: String,
    label: String,
    installed: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (installed) {
                    packageName
                } else {
                    "$packageName · ${strings.modulesScopeNotInstalled}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

private val previewModule = XposedModuleUi(
    packageName = "io.github.doctor1911.originhooks",
    displayName = "OriginHooks",
    requestedScopes = listOf("system", "com.android.systemui", "com.bbk.launcher2", "com.vivo.aod"),
    assignedScopes = listOf("system", "com.android.systemui"),
)

private val previewApps = listOf(
    ScopeAppUi("com.android.systemui", "System UI"),
    ScopeAppUi("com.bbk.launcher2", "Лаунчер"),
    ScopeAppUi("com.android.settings", "Настройки"),
    ScopeAppUi("com.zhiliaoapp.musically", "TikTok"),
    ScopeAppUi("com.vivo.aod", "Always-On Display", installed = false),
)

@Preview(name = "Scope editor · RU · light", showBackground = true, widthDp = 400, heightDp = 800, locale = "ru")
@Composable
private fun ScopeEditorLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        ScopeEditorDialog(
            module = previewModule,
            availableScopes = previewApps,
            onDismiss = {},
            onSave = {},
        )
    }
}
