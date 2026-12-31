package com.onetap.root.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.model.RootOutcome
import com.onetap.root.ui.model.RootResult
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.previews.PreviewData
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.extendedColors

/**
 * Outcome card shown on Home after a run finished (or was cancelled) and reused in History.
 * Colours follow the semantic outcome (success container / error container / neutral) and the
 * headline always states the outcome in words.
 */
@Composable
fun ResultCard(
    result: RootResult,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors

    val container: Color
    val content: Color
    val icon: ImageVector
    when (result.outcome) {
        RootOutcome.SUCCESS -> {
            container = extended.successContainer
            content = extended.onSuccessContainer
            icon = OneTapIcons.CheckCircle
        }
        RootOutcome.FAILURE -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
            icon = OneTapIcons.Error
        }
        RootOutcome.CANCELLED -> {
            container = scheme.surfaceContainerHigh
            content = scheme.onSurface
            icon = OneTapIcons.Cancel
        }
    }

    val details = buildList {
        if (result.outcome == RootOutcome.SUCCESS) {
            add(strings.resultMode to strings.resultModeValue)
        }
        result.ksuVersion?.takeIf { it.isNotBlank() }?.let { add(strings.resultKsu to it) }
        result.durationMillis?.takeIf { it >= 0L }?.let { add(strings.resultDuration to strings.formatDuration(it)) }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(content.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.resultTitle(result),
                        style = MaterialTheme.typography.titleLarge,
                        color = content,
                    )
                    val failedStage = result.failedStage
                    if (result.outcome != RootOutcome.SUCCESS && failedStage != null) {
                        Text(
                            text = strings.failedAt(strings.stageTitle(failedStage)),
                            style = MaterialTheme.typography.bodySmall,
                            color = content.copy(alpha = 0.85f),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.size(12.dp))

            Text(
                text = strings.resultMessage(result),
                style = MaterialTheme.typography.bodyMedium,
                color = content.copy(alpha = 0.92f),
                modifier = Modifier.padding(horizontal = 2.dp),
            )

            if (details.isNotEmpty()) {
                Spacer(Modifier.size(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(content.copy(alpha = 0.09f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    details.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = content.copy(alpha = 0.8f),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = value,
                                style = MaterialTheme.typography.labelLarge,
                                color = content,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = content),
                ) {
                    Text(strings.actionHide)
                }
            }
        }
    }
}

@Preview(name = "ResultCard · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun ResultCardLightPreview() {
    OneTapPreview(darkTheme = false) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ResultCard(
                result = PreviewData.successState.result!!,
                onDismiss = {},
            )
            ResultCard(
                result = PreviewData.history[2],
                onDismiss = {},
            )
        }
    }
}

@Preview(name = "ResultCard · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun ResultCardDarkPreview() {
    OneTapPreview(darkTheme = true) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ResultCard(
                result = PreviewData.failureState.result!!,
                onDismiss = {},
            )
            ResultCard(
                result = PreviewData.successState.result!!,
                onDismiss = {},
            )
        }
    }
}
