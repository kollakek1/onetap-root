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
    )

    override fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.themeMode.name)
            .putString(KEY_LANGUAGE, settings.language.name)
            .apply()
    }

    private fun <T : Enum<T>> parseEnum(raw: String?, values: List<T>, fallback: T): T =
        values.firstOrNull { it.name == raw } ?: fallback

    companion object {
        const val PREFS_NAME = "onetap_settings"
        const val KEY_THEME = "theme_mode"
        const val KEY_LANGUAGE = "app_language"
    }
}
