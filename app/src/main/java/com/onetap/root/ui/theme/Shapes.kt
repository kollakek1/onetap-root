package com.onetap.root.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * OneTap shape scale. A calm 8 → 12 → 18 → 26 → 32 ramp: routine controls stay modest,
 * while signature surfaces (hero button, cards, dialog) use the larger expressive steps.
 */
val OneTapShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Shape tokens that are not part of the Material 3 [Shapes] scale. */
object OneTapShapesTokens {
    /** Hero "One Tap Root" button — the single most expressive element of the app. */
    val heroButton = RoundedCornerShape(30.dp)

    /** Inner terminal / code inset inside the log card. */
    val terminal = RoundedCornerShape(16.dp)

    /** Fully rounded pill for status badges and small chips. */
    val pill = RoundedCornerShape(percent = 50)

    /** Squircle-ish icon container used in cards and the brand mark. */
    val iconBadge = RoundedCornerShape(14.dp)
}

/** 4dp-based spacing rhythm used across the UI (4 / 8 / 12 / 16 / 20 / 24 / 32). */
object OneTapSpacing {
    val micro = 4.dp
    val tiny = 8.dp
    val small = 12.dp
    val medium = 16.dp
    val large = 20.dp
    val xLarge = 24.dp
    val xxLarge = 32.dp

    /** Horizontal screen padding. */
    val screenHorizontal = 16.dp

    /** Max readable content width on tablets / landscape (centred). */
    val maxContentWidth = 720.dp

    /** Minimum touch target mandated by Material / accessibility guidelines. */
    val minTouchTarget = 48.dp
}
