package com.onetap.root.core.model

/** UI theme preference persisted by the settings store. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** UI language preference persisted by the settings store. */
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    RU("ru"),
    EN("en"),
    ZH("zh"),
}

/** Persistent user preferences (theme, language and automation toggles). */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    /** Start the exploit automatically after boot (foreground service, progress notification). */
    val autoRootOnBoot: Boolean = false,
    /** Run a clean userspace soft reboot right after temporary root is obtained. */
    val softRebootAfterRoot: Boolean = false,
)
