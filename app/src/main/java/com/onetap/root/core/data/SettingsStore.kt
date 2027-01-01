package com.onetap.root.core.data

import android.content.Context
import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.AppSettings
import com.onetap.root.core.model.ThemeMode

/** Persistence for user preferences (theme + language). */
interface SettingsStore {
    fun load(): AppSettings
    fun save(settings: AppSettings)
}

/** Non-persistent store used by tests and previews. */
class InMemorySettingsStore(private var current: AppSettings = AppSettings()) : SettingsStore {
    override fun load(): AppSettings = current

    override fun save(settings: AppSettings) {
        current = settings
    }
}

/** SharedPreferences-backed store for production use. */
class SharedPreferencesSettingsStore(context: Context) : SettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): AppSettings = AppSettings(
        themeMode = parseEnum(prefs.getString(KEY_THEME, null), ThemeMode.entries.toList(), ThemeMode.SYSTEM),
        language = parseEnum(prefs.getString(KEY_LANGUAGE, null), AppLanguage.entries.toList(), AppLanguage.SYSTEM),
        autoRootOnBoot = prefs.getBoolean(KEY_AUTO_ROOT_ON_BOOT, false),
        softRebootAfterRoot = prefs.getBoolean(KEY_SOFT_REBOOT_AFTER_ROOT, false),
    )

    override fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.themeMode.name)
            .putString(KEY_LANGUAGE, settings.language.name)
            .putBoolean(KEY_AUTO_ROOT_ON_BOOT, settings.autoRootOnBoot)
            .putBoolean(KEY_SOFT_REBOOT_AFTER_ROOT, settings.softRebootAfterRoot)
            .apply()
    }

    private fun <T : Enum<T>> parseEnum(raw: String?, values: List<T>, fallback: T): T =
        values.firstOrNull { it.name == raw } ?: fallback

    companion object {
        const val PREFS_NAME = "onetap_settings"
        const val KEY_THEME = "theme_mode"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_AUTO_ROOT_ON_BOOT = "auto_root_on_boot"
        const val KEY_SOFT_REBOOT_AFTER_ROOT = "soft_reboot_after_root"
    }
}
