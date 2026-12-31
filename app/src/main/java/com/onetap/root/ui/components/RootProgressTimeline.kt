package com.onetap.root.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.model.HomeUiState
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.model.RootStepState
import com.onetap.root.ui.model.StepStatus
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.previews.PreviewData
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.MonoMetaStyle
import com.onetap.root.ui.theme.MonoValueStyle
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.extendedColors

/**
 * Progress card for the six-stage root pipeline:
 * device check → kernel calibration → UAF chain → vendor gate → KernelSU load → root check.
 *
 * The header shows the overall progress (determinate bar + percentage); each row communicates its
 * status by shape/icon **and** a text label, never by colour alone.
 */
@Composable
fun RootProgressTimeline(
    state: HomeUiState,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors

    val progress by animateFloatAsState(
        targetValue = state.effectiveProgress,
        animationSpec = tween(durationMillis = 450),
        label = "timelineProgress",
    )
    val progressColor = when (state.runStatus) {
        RootRunStatus.SUCCESS -> extended.success
        RootRunStatus.FAILURE -> scheme.error
        else -> scheme.primary
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.timelineTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = strings.timelineSummary(state),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.timelinePercent(progress),
                    style = MonoValueStyle,
                    color = progressColor,
                )
            }

            Spacer(Modifier.height(14.dp))

            // Determinate progress bar (custom track: no stop-indicator dot in idle state).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(OneTapShapesTokens.pill)
                    .background(scheme.surfaceContainerHighest)
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = progress.coerceIn(0f, 1f),
                            range = 0f..1f,
                        )
                    },
            ) {
                if (progress > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(OneTapShapesTokens.pill)
                            .background(progressColor),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                state.steps.forEachIndexed { index, step ->
                    TimelineStepRow(
                        step = step,
                        number = index + 1,
                        isLast = index == state.steps.lastIndex,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineStepRow(
    step: RootStepState,
    number: Int,
    isLast: Boolean,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors

    val title = strings.stageTitle(step.stage)
    val description = step.detail?.takeIf { it.isNotBlank() } ?: strings.stageDescription(step.stage)

    val titleColor = when (step.status) {
        StepStatus.PENDING -> scheme.onSurfaceVariant
        StepStatus.ACTIVE -> scheme.onSurface
        StepStatus.DONE -> scheme.onSurface
        StepStatus.FAILED -> scheme.error
        StepStatus.SKIPPED -> scheme.onSurfaceVariant
    }
    val descriptionColor = when (step.status) {
        StepStatus.ACTIVE -> scheme.onSurface
        StepStatus.FAILED -> scheme.error
        else -> scheme.onSurfaceVariant
    }
    val connectorColor = when (step.status) {
        StepStatus.DONE -> extended.success
        StepStatus.FAILED -> scheme.error
        else -> scheme.outlineVariant
    }
    val trailingText = when {
        step.status == StepStatus.ACTIVE -> strings.stepActive
        step.status == StepStatus.FAILED -> strings.stepFailed
        step.status == StepStatus.SKIPPED -> strings.stepSkipped
        step.status == StepStatus.DONE && step.durationMillis != null ->
            strings.formatDuration(step.durationMillis)
        else -> null
    }
    val trailingColor = when (step.status) {
        StepStatus.ACTIVE -> scheme.primary
        StepStatus.FAILED -> scheme.error
        else -> scheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Column(
            modifier = Modifier.width(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StepIndicator(status = step.status, number = number)
            if (!isLast) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .clip(RoundedCornerShape(1.dp))
                        .background(connectorColor),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 0.dp else 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor,
                    modifier = Modifier.weight(1f),
                )
                if (trailingText != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = trailingText,
                        style = if (step.status == StepStatus.DONE) {
                            MonoMetaStyle
                        } else {
                            MaterialTheme.typography.labelMedium
                        },
                        color = trailingColor,
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = descriptionColor,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun StepIndicator(status: StepStatus, number: Int) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val stateDescription = strings.stepStatusLabel(status)

    when (status) {
        StepStatus.DONE -> CircleIndicator(color = extended.success, stateDescription = stateDescription) {
            Icon(
                imageVector = OneTapIcons.Check,
                contentDescription = null,
                tint = extended.onSuccess,
                modifier = Modifier.size(18.dp),
            )
        }
        StepStatus.ACTIVE -> CircleIndicator(color = scheme.primary, stateDescription = stateDescription) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onPrimary,
            )
        }
        StepStatus.FAILED -> CircleIndicator(color = scheme.error, stateDescription = stateDescription) {
            Icon(
                imageVector = OneTapIcons.Close,
                contentDescription = null,
                tint = scheme.onError,
                modifier = Modifier.size(18.dp),
            )
        }
        StepStatus.SKIPPED -> CircleIndicator(
            color = scheme.surfaceContainerHighest,
            stateDescription = stateDescription,
        ) {
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(scheme.onSurfaceVariant),
            )
        }
        StepStatus.PENDING -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .border(width = 1.5.dp, color = scheme.outline, shape = CircleShape)
                .semantics { contentDescription = stateDescription },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CircleIndicator(
    color: Color,
    stateDescription: String,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(color)
            .semantics { contentDescription = stateDescription },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Preview(name = "Timeline · running · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun TimelineRunningLightPreview() {
    OneTapPreview(darkTheme = false) {
        RootProgressTimeline(
            state = PreviewData.runningState,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "Timeline · failure · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun TimelineFailureDarkPreview() {
    OneTapPreview(darkTheme = true) {
        RootProgressTimeline(
            state = PreviewData.failureState,
            modifier = Modifier.padding(16.dp),
        )
    }
}
