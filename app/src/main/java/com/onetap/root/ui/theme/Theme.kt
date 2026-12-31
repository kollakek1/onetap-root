package com.onetap.root.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.ThemeMode
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.text.OneTapStrings
import java.util.Locale

/** True when Material You dynamic color is supported by the platform (Android 12 / API 31+). */
val isDynamicColorAvailable: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Builds [OneTapStrings] for [language] without changing the system locale.
 *
 * A configuration-adjusted [Context] is used only to read string resources, so the in-app
 * language switch never leaks into other composables or into `LocalContext.current`.
 */
@Composable
fun rememberOneTapStrings(language: AppLanguage): OneTapStrings {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(language, configuration) {
        val locale = Locale.forLanguageTag(language.tag)
        val baseLocales = configuration.locales
        val alreadyLocalized = !baseLocales.isEmpty &&
            baseLocales[0].language.equals(locale.language, ignoreCase = true)
        val resources = if (alreadyLocalized) {
            // The current configuration already uses this language (normal system match, or a
            // @Preview(locale = "ru") override): reuse it directly.
            context.resources
        } else {
            val localizedConfiguration = Configuration(configuration).apply {
                setLocale(locale)
                setLayoutDirection(locale)
            }
            context.createConfigurationContext(localizedConfiguration).resources
        }
        OneTapStrings(resources = resources, locale = locale)
    }
}

/**
 * Material 3 theme of OneTap Root.
 *
 * - Light / dark / system mode via [themeMode].
 * - Material You dynamic color on Android 12+ when [dynamicColor] is enabled (the host is
 *   expected to pass `preferences.dynamicColor`); otherwise the brand deep-teal TonalSpot scheme.
 * - Status/navigation bar icon contrast follows the resolved dark theme. The window itself is
 *   drawn edge-to-edge by `MainActivity.enableEdgeToEdge()`; content insets are handled by the
 *   app `Scaffold`.
 * - Provides [LocalExtendedColors] (success/warning/info + terminal palette) and [LocalStrings]
 *   for the selected [language].
 */
@Composable
fun OneTapRootTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    language: AppLanguage = AppLanguage.RU,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current

    val colorScheme: ColorScheme = when {
        // Inline SDK check (instead of isDynamicColorAvailable) so lint sees the API 31 guard.
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> OneTapDarkColorScheme
        else -> OneTapLightColorScheme
    }
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    val strings = rememberOneTapStrings(language)

    // Keep system bar icons readable on top of the edge-to-edge Compose content.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalExtendedColors provides extendedColors,
        LocalStrings provides strings,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OneTapTypography,
            shapes = OneTapShapes,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
