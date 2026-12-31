package com.onetap.root.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.extendedColors

/** Visual tone of the hero button. */
enum class OneTapRootButtonTone {
    /** Default brand gradient (primary → tertiary). */
    PRIMARY,

    /** Success gradient (green). Used for the non-clickable "Root is active" state. */
    SUCCESS,
}

/**
 * Large expressive hero button — the single dominant action of the Home dashboard.
 *
 * States:
 * - **enabled**: brand gradient, press-scale feedback (spring), ripple, bolt icon;
 * - **loading** (`isLoading = true`): gradient kept, spinner replaces the icon, clicks ignored;
 * - **success tone**: green gradient with a check icon (host passes `enabled = false`);
 * - **disabled** (`enabled = false`): tonal muted container, still readable (not a 38% ghost).
 *
 * @param text main label.
 * @param onClick invoked on tap when enabled and not loading.
 * @param supportingText optional secondary line under the label.
 * @param icon leading icon in the idle/retry state.
 * @param isLoading shows an indeterminate spinner and the loading labels.
 * @param loadingText label shown while loading (falls back to [text]).
 * @param loadingSupportingText supporting line while loading (falls back to [supportingText]).
 */
@Composable
fun OneTapRootButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    icon: ImageVector = OneTapIcons.Bolt,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    loadingText: String? = null,
    loadingSupportingText: String? = null,
    tone: OneTapRootButtonTone = OneTapRootButtonTone.PRIMARY,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val clickEnabled = enabled && !isLoading

    // A disabled button is only "muted" when it is not a loading run and not the success state.
    val isMuted = !enabled && !isLoading && tone != OneTapRootButtonTone.SUCCESS

    val scale by animateFloatAsState(
        targetValue = if (pressed && clickEnabled) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "heroButtonScale",
    )

    val backgroundBrush: Brush = when {
        isMuted -> SolidColor(scheme.surfaceContainerHigh)
        tone == OneTapRootButtonTone.SUCCESS -> Brush.linearGradient(
            colors = listOf(
                extended.success,
                lerp(extended.success, scheme.primary, 0.45f),
            )
        )
        else -> Brush.linearGradient(
            colors = listOf(
                scheme.primary,
                lerp(scheme.primary, scheme.tertiary, 0.72f),
            )
        )
    }
    val contentColor: Color = when {
        isMuted -> scheme.onSurfaceVariant
        tone == OneTapRootButtonTone.SUCCESS -> extended.onSuccess
        else -> scheme.onPrimary
    }
    val supportingColor: Color = if (isMuted) contentColor else contentColor.copy(alpha = 0.86f)

    val titleText = if (isLoading) loadingText ?: text else text
    val supportingLine = if (isLoading) loadingSupportingText ?: supportingText else supportingText

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(OneTapShapesTokens.heroButton)
            .background(backgroundBrush)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = clickEnabled,
                role = Role.Button,
                onClick = onClick,
            )
            .defaultMinSize(minHeight = 84.dp)
            .padding(horizontal = 22.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(30.dp),
                    color = contentColor,
                    trackColor = contentColor.copy(alpha = 0.25f),
                    strokeWidth = 3.dp,
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!supportingLine.isNullOrEmpty()) {
                    Text(
                        text = supportingLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = supportingColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Preview(name = "Hero button · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun HeroButtonLightPreview() {
    OneTapPreview(darkTheme = false) {
        val strings = LocalStrings.current
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OneTapRootButton(
                text = strings.heroStart,
                supportingText = strings.heroStartSupport,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroStart,
                loadingText = strings.heroRunning,
                loadingSupportingText = strings.heroStepOf(3, 6, strings.stageTitle(com.onetap.root.ui.model.RootStage.UAF_CHAIN)),
                isLoading = true,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroRetry,
                supportingText = strings.heroRetrySupport,
                icon = OneTapIcons.Restart,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroStart,
                supportingText = strings.heroStartSupport,
                enabled = false,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroSuccess,
                supportingText = strings.heroSuccessSupport,
                icon = OneTapIcons.CheckCircle,
                enabled = false,
                tone = OneTapRootButtonTone.SUCCESS,
                onClick = {},
            )
        }
    }
}

@Preview(name = "Hero button · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun HeroButtonDarkPreview() {
    OneTapPreview(darkTheme = true) {
        val strings = LocalStrings.current
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OneTapRootButton(
                text = strings.heroStart,
                supportingText = strings.heroStartSupport,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroStart,
                loadingText = strings.heroRunning,
                loadingSupportingText = strings.heroStepOf(3, 6, strings.stageTitle(com.onetap.root.ui.model.RootStage.UAF_CHAIN)),
                isLoading = true,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroRetry,
                supportingText = strings.heroRetrySupport,
                icon = OneTapIcons.Restart,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroStart,
                supportingText = strings.heroStartSupport,
                enabled = false,
                onClick = {},
            )
            OneTapRootButton(
                text = strings.heroSuccess,
                supportingText = strings.heroSuccessSupport,
                icon = OneTapIcons.CheckCircle,
                enabled = false,
                tone = OneTapRootButtonTone.SUCCESS,
                onClick = {},
            )
        }
    }
}
