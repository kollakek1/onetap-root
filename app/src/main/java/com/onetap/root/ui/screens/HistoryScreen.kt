package com.onetap.root.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.components.OneTapIcons
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.RootOutcome
import com.onetap.root.ui.model.RootResult
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.previews.PreviewData
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.OneTapSpacing
import com.onetap.root.ui.theme.extendedColors
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * History of finished runs (newest first, as provided by the core layer). Each entry is a compact
 * card with the outcome icon, localized headline, optional failure stage, optional core message,
 * timestamp, duration and KernelSU version. Shows an empty state with a clear explanation.
 */
@Composable
fun HistoryScreen(
    history: List<RootResult>,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (history.isEmpty()) {
            EmptyHistory(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = OneTapSpacing.maxContentWidth),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = OneTapSpacing.maxContentWidth),
                contentPadding = PaddingValues(
                    start = OneTapSpacing.screenHorizontal,
                    end = OneTapSpacing.screenHorizontal,
                    top = OneTapSpacing.tiny,
                    bottom = OneTapSpacing.xxLarge,
                ),
                verticalArrangement = Arrangement.spacedBy(OneTapSpacing.small),
            ) {
                items(items = history) { result ->
                    HistoryItem(result = result)
                }
                item(key = "clear-history") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = OneTapSpacing.micro),
                        contentAlignment = Alignment.Center,
                    ) {
                        OutlinedButton(onClick = onClearHistory) {
                            Icon(
                                imageVector = OneTapIcons.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.historyClear)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHistory(modifier: Modifier = Modifier) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = OneTapIcons.History,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.size(20.dp))
        Text(
            text = strings.historyEmptyTitle,
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = strings.historyEmptyText,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HistoryItem(result: RootResult) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors

    val iconBackground: Color
    val iconTint: Color
    val icon: ImageVector
    when (result.outcome) {
        RootOutcome.SUCCESS -> {
            iconBackground = extended.successContainer
            iconTint = extended.onSuccessContainer
            icon = OneTapIcons.CheckCircle
        }
        RootOutcome.FAILURE -> {
            iconBackground = scheme.errorContainer
            iconTint = scheme.onErrorContainer
            icon = OneTapIcons.Error
        }
        RootOutcome.CANCELLED -> {
            iconBackground = scheme.surfaceContainerHighest
            iconTint = scheme.onSurfaceVariant
            icon = OneTapIcons.Cancel
        }
    }

    val meta = buildList {
        formatTimestamp(result.timestampMillis, strings.locale)?.let { add(it) }
        result.durationMillis?.takeIf { it >= 0L }?.let { add(strings.formatDuration(it)) }
        result.ksuVersion?.takeIf { it.isNotBlank() }?.let { add("KernelSU $it") }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.resultTitle(result),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                )
                val failedStage = result.failedStage
                if (result.outcome != RootOutcome.SUCCESS && failedStage != null) {
                    Text(
                        text = strings.historyFailedStage(strings.stageTitle(failedStage)),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (result.outcome == RootOutcome.FAILURE) scheme.error else scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (!result.message.isNullOrBlank()) {
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

private fun formatTimestamp(timestampMillis: Long, locale: Locale): String? {
    if (timestampMillis <= 0L) return null
    return runCatching {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(timestampMillis))
    }.getOrNull()
}

@Preview(name = "History · RU · light", showBackground = true, widthDp = 400, heightDp = 760, locale = "ru")
@Composable
private fun HistoryLightPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        HistoryScreen(history = PreviewData.history, onClearHistory = {})
    }
}

@Preview(name = "History · RU · dark", showBackground = true, widthDp = 400, heightDp = 760, locale = "ru")
@Composable
private fun HistoryDarkPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        HistoryScreen(history = PreviewData.history, onClearHistory = {})
    }
}

@Preview(name = "History · empty · dark", showBackground = true, widthDp = 400, heightDp = 700, locale = "ru")
@Composable
private fun HistoryEmptyPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        HistoryScreen(history = emptyList(), onClearHistory = {})
    }
}
