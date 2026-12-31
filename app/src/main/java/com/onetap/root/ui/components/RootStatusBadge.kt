package com.onetap.root.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.extendedColors

/** Semantic colour families available to [StatusChip]. */
enum class StatusTone {
    NEUTRAL,
    PRIMARY,
    SUCCESS,
    WARNING,
    ERROR,
}

@Composable
private fun statusToneColors(tone: StatusTone): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    return when (tone) {
        StatusTone.NEUTRAL -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        StatusTone.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
        StatusTone.SUCCESS -> extended.successContainer to extended.onSuccessContainer
        StatusTone.WARNING -> extended.warningContainer to extended.onWarningContainer
        StatusTone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
    }
}

/**
 * Small pill with a semantic container colour. Always carries text (and usually an icon or dot),
 * so state is never communicated by colour alone. Not clickable — chips here are status labels.
 */
@Composable
fun StatusChip(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leadingDot: Boolean = false,
    pulsing: Boolean = false,
) {
    val (container, content) = statusToneColors(tone)
    Surface(
        modifier = modifier,
        shape = OneTapShapesTokens.pill,
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            } else if (leadingDot) {
                val dotModifier = if (pulsing) Modifier.pulsingAlpha() else Modifier
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .then(dotModifier)
                        .clip(CircleShape)
                        .background(content)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** Root pipeline status badge shown in the top app bar and reused across screens. */
@Composable
fun RootStatusBadge(
    status: RootRunStatus,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    when (status) {
        RootRunStatus.IDLE -> StatusChip(
            text = strings.statusIdle,
            tone = StatusTone.NEUTRAL,
            modifier = modifier,
            leadingDot = true,
        )
        RootRunStatus.RUNNING -> StatusChip(
            text = strings.statusRunning,
            tone = StatusTone.PRIMARY,
            modifier = modifier,
            leadingDot = true,
            pulsing = true,
        )
        RootRunStatus.SUCCESS -> StatusChip(
            text = strings.statusSuccess,
            tone = StatusTone.SUCCESS,
            modifier = modifier,
            icon = OneTapIcons.CheckCircle,
        )
        RootRunStatus.FAILURE -> StatusChip(
            text = strings.statusFailure,
            tone = StatusTone.ERROR,
            modifier = modifier,
            icon = OneTapIcons.Error,
        )
        RootRunStatus.CANCELLED -> StatusChip(
            text = strings.statusCancelled,
            tone = StatusTone.NEUTRAL,
            modifier = modifier,
            icon = OneTapIcons.Cancel,
        )
    }
}

@Composable
private fun Modifier.pulsingAlpha(): Modifier {
    val transition = rememberInfiniteTransition(label = "statusDotPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "statusDotAlpha",
    )
    return this.graphicsLayer { this.alpha = alpha }
}

@Preview(name = "Status badges · light", showBackground = true, widthDp = 400, locale = "ru")
@Composable
private fun StatusBadgesLightPreview() {
    OneTapPreview(darkTheme = false) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RootStatusBadge(RootRunStatus.IDLE)
            RootStatusBadge(RootRunStatus.RUNNING)
            RootStatusBadge(RootRunStatus.SUCCESS)
            RootStatusBadge(RootRunStatus.FAILURE)
            RootStatusBadge(RootRunStatus.CANCELLED)
        }
    }
}

@Preview(name = "Status badges · dark", showBackground = true, widthDp = 400, locale = "ru")
@Composable
private fun StatusBadgesDarkPreview() {
    OneTapPreview(darkTheme = true) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RootStatusBadge(RootRunStatus.IDLE)
            RootStatusBadge(RootRunStatus.RUNNING)
            RootStatusBadge(RootRunStatus.SUCCESS)
            RootStatusBadge(RootRunStatus.FAILURE)
            RootStatusBadge(RootRunStatus.CANCELLED)
        }
    }
}
