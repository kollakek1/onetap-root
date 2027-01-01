package com.onetap.root.ui.model

import androidx.compose.runtime.Immutable
import java.util.Locale

/** User-selectable theme mode. */
enum class ThemeMode {
    /** Follow the system dark theme setting. */
    SYSTEM,
    LIGHT,
    DARK,
}

/** In-app interface language. Independent from the system locale. */
enum class AppLanguage(val tag: String) {
    RU("ru"),
    EN("en"),
    ;

    companion object {
        /** Maps a BCP-47 language tag ("ru", "ru-RU", "en") to an [AppLanguage]; unknown → [EN]. */
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: EN

        /** Picks Russian for Russian-speaking system locales, English otherwise. */
        fun fromLocale(locale: Locale = Locale.getDefault()): AppLanguage =
            if (locale.language.equals("ru", ignoreCase = true)) RU else EN
    }
}

/**
 * App-level preferences owned by the host (MainActivity / ViewModel) and persisted there.
 * The UI only renders them and reports requested changes through [OneTapRootActions].
 */
@Immutable
data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Material You dynamic color on Android 12+; ignored on older releases. */
    val dynamicColor: Boolean = true,
    val language: AppLanguage = AppLanguage.fromLocale(),
    /** Start OneTap Root automatically after boot and obtain root in the background. */
    val autoRootOnBoot: Boolean = false,
    /** Immediately soft-reboot Android userspace after root is obtained. */
    val softRebootAfterRoot: Boolean = false,
    /** Host-owned: POST_NOTIFICATIONS state on Android 13+ (always true below 13). */
    val notificationPermissionGranted: Boolean = true,
)

/**
 * All events the UI can send upstream. The host wires these to the core layer / persistence.
 * Every callback has a no-op default so previews and partial integrations stay simple.
 */
@Immutable
data class OneTapRootActions(
    /** User confirmed the dialog and the pipeline may start. */
    val onStartRoot: () -> Unit = {},
    /** User asked to stop the in-flight run (only offered when [HomeUiState.canCancel]). */
    val onCancelRoot: () -> Unit = {},
    /** User dismissed the result card on Home (the status badge keeps the current status). */
    val onDismissResult: () -> Unit = {},
    /** User requested a fresh device snapshot. */
    val onRefreshDevice: () -> Unit = {},
    /** User cleared the log console. */
    val onClearLog: () -> Unit = {},
    /** User cleared the history list. */
    val onClearHistory: () -> Unit = {},
    val onThemeModeChange: (ThemeMode) -> Unit = {},
    val onDynamicColorChange: (Boolean) -> Unit = {},
    val onLanguageChange: (AppLanguage) -> Unit = {},
    /** Enables or disables automatic root after boot. */
    val onAutoRootOnBootChange: (Boolean) -> Unit = {},
    /** Enables or disables soft reboot right after root is obtained. */
    val onSoftRebootAfterRootChange: (Boolean) -> Unit = {},
    /** Triggers the Shizuku runtime-permission dialog (or waits for the binder first). */
    val onRequestShizukuPermission: () -> Unit = {},
    /** Re-checks Shizuku installed/binder/permission state. */
    val onRefreshShizuku: () -> Unit = {},
    /** Rescans installed Xposed modules (and their Vector state when root is active). */
    val onRefreshModules: () -> Unit = {},
    /** Enables installed Xposed modules in Vector, grants their scopes and soft-reboots. */
    val onConnectModules: () -> Unit = {},
    /** Enables or disables one module in Vector. */
    val onSetModuleEnabled: (packageName: String, enabled: Boolean) -> Unit = { _, _ -> },
    /** Overwrites the Vector scope list of one module. */
    val onSetModuleScopes: (packageName: String, scopes: List<String>) -> Unit = { _, _ -> },
    /** Requests a clean userspace soft reboot to apply module/scope changes. */
    val onRebootAndroid: () -> Unit = {},
    /** Rescans installed apps and their KernelSU root grants. */
    val onRefreshRootAccess: () -> Unit = {},
    /** Grants or revokes KernelSU root for one app. */
    val onSetAppRootAccess: (packageName: String, uid: Int, granted: Boolean) -> Unit = { _, _, _ -> },
    /** Installs the bundled official KernelSU Manager APK. */
    val onInstallKsuManager: () -> Unit = {},
)
