package com.onetap.root.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------------------------
// Brand seed & fallback palette
//
// Seed: deep teal #006874. Both schemes below are generated with the Material Color Utilities
// "TonalSpot" scheme (the default Material You variant): primary = deep teal, tertiary = indigo,
// neutrals tinted with the seed hue. On Android 12+ the theme swaps these for wallpaper-based
// dynamic colors; this fallback keeps the brand identity on older releases and when the user
// turns dynamic color off.
// ---------------------------------------------------------------------------------------------

/** Brand seed colour for the fallback Material 3 scheme. */
val SeedTeal = Color(0xFF006874)

/** Indigo accent derived from the seed (tertiary family); used for the hero gradient. */
val SeedIndigo = Color(0xFF535E7D)

/** Fallback light scheme — TonalSpot(seed = #006874), all Material 3 roles. */
internal val OneTapLightColorScheme = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9EEFFE),
    onPrimaryContainer = Color(0xFF004F58),
    inversePrimary = Color(0xFF82D3E1),
    secondary = Color(0xFF4A6267),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE7EC),
    onSecondaryContainer = Color(0xFF334B4F),
    tertiary = Color(0xFF535E7D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDAE2FF),
    onTertiaryContainer = Color(0xFF3B4665),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFF5FAFB),
    onBackground = Color(0xFF171D1E),
    surface = Color(0xFFF5FAFB),
    onSurface = Color(0xFF171D1E),
    surfaceVariant = Color(0xFFDBE4E6),
    onSurfaceVariant = Color(0xFF3F484A),
    surfaceTint = Color(0xFF006874),
    inverseSurface = Color(0xFF2B3133),
    inverseOnSurface = Color(0xFFECF2F3),
    outline = Color(0xFF6F797B),
    outlineVariant = Color(0xFFBFC8CA),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF5FAFB),
    surfaceDim = Color(0xFFD5DBDC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF5F6),
    surfaceContainer = Color(0xFFE9EFF0),
    surfaceContainerHigh = Color(0xFFE3E9EA),
    surfaceContainerHighest = Color(0xFFDEE3E5),
)

/** Fallback dark scheme — TonalSpot(seed = #006874), all Material 3 roles. */
internal val OneTapDarkColorScheme = darkColorScheme(
    primary = Color(0xFF82D3E1),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFF9EEFFE),
    inversePrimary = Color(0xFF006874),
    secondary = Color(0xFFB1CBD0),
    onSecondary = Color(0xFF1C3438),
    secondaryContainer = Color(0xFF334B4F),
    onSecondaryContainer = Color(0xFFCDE7EC),
    tertiary = Color(0xFFBBC6EA),
    onTertiary = Color(0xFF24304D),
    tertiaryContainer = Color(0xFF3B4665),
    onTertiaryContainer = Color(0xFFDAE2FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1415),
    onBackground = Color(0xFFDEE3E5),
    surface = Color(0xFF0E1415),
    onSurface = Color(0xFFDEE3E5),
    surfaceVariant = Color(0xFF3F484A),
    onSurfaceVariant = Color(0xFFBFC8CA),
    surfaceTint = Color(0xFF82D3E1),
    inverseSurface = Color(0xFFDEE3E5),
    inverseOnSurface = Color(0xFF2B3133),
    outline = Color(0xFF899294),
    outlineVariant = Color(0xFF3F484A),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF343A3B),
    surfaceDim = Color(0xFF0E1415),
    surfaceContainerLowest = Color(0xFF090F10),
    surfaceContainerLow = Color(0xFF171D1E),
    surfaceContainer = Color(0xFF1B2122),
    surfaceContainerHigh = Color(0xFF252B2C),
    surfaceContainerHighest = Color(0xFF303637),
)

/**
 * Semantic colours that are not part of the Material 3 [androidx.compose.material3.ColorScheme]:
 * success / warning / info families and the always-dark terminal palette of the log console.
 *
 * They are intentionally independent from dynamic color so that "success" stays green and
 * "warning" stays amber regardless of the wallpaper. All pairs were checked for WCAG contrast
 * (≥ 4.5:1 for text) against the surfaces they are used on in both themes.
 */
@Immutable
data class ExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val codeBackground: Color,
    val codeForeground: Color,
    val codeMuted: Color,
    val codeCommand: Color,
    val codeSuccess: Color,
    val codeWarning: Color,
    val codeError: Color,
)

internal val LightExtendedColors = ExtendedColors(
    success = Color(0xFF1E6B45),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFA6F2C6),
    onSuccessContainer = Color(0xFF002112),
    warning = Color(0xFF775700),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFDEA6),
    onWarningContainer = Color(0xFF261A00),
    info = Color(0xFF3D5DA6),
    onInfo = Color(0xFFFFFFFF),
    infoContainer = Color(0xFFDAE2FF),
    onInfoContainer = Color(0xFF001849),
    codeBackground = Color(0xFF0C1618),
    codeForeground = Color(0xFFD6E4E6),
    codeMuted = Color(0xFF90A8AC),
    codeCommand = Color(0xFF7FDCE8),
    codeSuccess = Color(0xFF86E3A9),
    codeWarning = Color(0xFFFFD27D),
    codeError = Color(0xFFFF9E97),
)

internal val DarkExtendedColors = ExtendedColors(
    success = Color(0xFF8AD6AA),
    onSuccess = Color(0xFF00391F),
    successContainer = Color(0xFF005231),
    onSuccessContainer = Color(0xFFA6F2C6),
    warning = Color(0xFFEFBE48),
    onWarning = Color(0xFF3F2E00),
    warningContainer = Color(0xFF5B4300),
    onWarningContainer = Color(0xFFFFDEA6),
    info = Color(0xFFB4C5FF),
    onInfo = Color(0xFF08286B),
    infoContainer = Color(0xFF27458C),
    onInfoContainer = Color(0xFFDAE2FF),
    codeBackground = Color(0xFF070F11),
    codeForeground = Color(0xFFD6E4E6),
    codeMuted = Color(0xFF90A8AC),
    codeCommand = Color(0xFF7FDCE8),
    codeSuccess = Color(0xFF86E3A9),
    codeWarning = Color(0xFFFFD27D),
    codeError = Color(0xFFFF9E97),
)

/** Provides the semantic palette that matches the active light/dark theme. */
val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

/** Access to the OneTap semantic palette: `MaterialTheme.extendedColors.success`, etc. */
val MaterialTheme.extendedColors: ExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendedColors.current
