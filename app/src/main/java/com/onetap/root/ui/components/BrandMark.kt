package com.onetap.root.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.theme.OneTapShapesTokens

/**
 * Brand gradient: primary → tertiary. In the fallback palette that is deep teal → indigo;
 * with Material You dynamic color it blends the wallpaper's primary and tertiary tones.
 * Works in both light and dark schemes because the same `onPrimary` content colour keeps
 * contrast against tone-40 (light) and tone-80 (dark) containers.
 */
@Composable
fun brandBrush(): Brush {
    val scheme = MaterialTheme.colorScheme
    return Brush.linearGradient(
        colors = listOf(
            scheme.primary,
            lerp(scheme.primary, scheme.tertiary, 0.72f),
        )
    )
}

/** Returned colour for content drawn on top of [brandBrush] in the current theme. */
@Composable
fun brandContentColor(): Color = MaterialTheme.colorScheme.onPrimary

/** Compact squircle logo: a bolt on the brand gradient. Decorative — pass `null` description. */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(OneTapShapesTokens.iconBadge)
            .background(brandBrush()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = OneTapIcons.Bolt,
            contentDescription = contentDescription,
            tint = brandContentColor(),
            modifier = Modifier.size(size * 0.58f),
        )
    }
}
