package com.onetap.root.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.model.LogEntry
import com.onetap.root.ui.model.LogLevel
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.previews.PreviewData
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.MonoCodeStyle
import com.onetap.root.ui.theme.OneTapShapesTokens
import com.onetap.root.ui.theme.extendedColors

/**
 * Collapsible terminal-style log console.
 *
 * - Renders lines in monospace on an always-dark terminal inset (consistent in light and dark).
 * - Auto-scrolls to the newest entry while expanded; lines are coloured by [LogLevel] and carry
 *   an ASCII prefix (`$`, `+`, `!`, `×`) so level is not conveyed by colour alone.
 * - Collapsed state shows a one-line preview with a level dot.
 *
 * @param entries log lines in chronological order.
 * @param expanded whether the terminal body is visible (state is hoisted by the caller so it
 *   survives tab switches).
 * @param onExpandedChange toggles the expanded state.
 * @param onCopy copies the log; the copy button is hidden when `null` or the log is empty.
 * @param onClear clears the log; the clear button is hidden when `null` or the log is empty.
 */
@Composable
fun LogConsole(
    entries: List<LogEntry>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onCopy: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val listState = rememberLazyListState()

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "logChevronRotation",
    )

    LaunchedEffect(entries.size, expanded) {
        if (expanded && entries.isNotEmpty()) {
            listState.animateScrollToItem(entries.lastIndex)
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // ---- Header ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = OneTapIcons.Terminal,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.logTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = strings.logLinesCount(entries.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (expanded && entries.isNotEmpty()) {
                    if (onCopy != null) {
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = OneTapIcons.ContentCopy,
                                contentDescription = strings.cdCopyLog,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (onClear != null) {
                        IconButton(onClick = onClear) {
                            Icon(
                                imageVector = OneTapIcons.Delete,
                                contentDescription = strings.cdClearLog,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = { onExpandedChange(!expanded) }) {
                    Icon(
                        imageVector = OneTapIcons.ExpandMore,
                        contentDescription = if (expanded) strings.cdCollapseLog else strings.cdExpandLog,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }

            if (expanded) {
                // ---- Expanded terminal ----
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(OneTapShapesTokens.terminal)
                            .background(extended.codeBackground),
                    ) {
                        if (entries.isEmpty()) {
                            Text(
                                text = strings.logEmpty,
                                style = MonoCodeStyle,
                                color = extended.codeMuted,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 96.dp, max = 208.dp)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                itemsIndexed(entries) { _, entry ->
                                    LogLine(entry = entry)
                                }
                            }
                        }
                    }
                }
            } else {
                // ---- Collapsed: one-line preview ----
                if (entries.isEmpty()) {
                    Text(
                        text = strings.logEmptyShort,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    )
                } else {
                    val last = entries.last()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onExpandedChange(true) }
                            .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(scheme.onSurfaceVariant),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = last.text,
                            style = MonoCodeStyle,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogLine(entry: LogEntry) {
    val extended = MaterialTheme.extendedColors
    val prefix: String
    val color = when (entry.level) {
        LogLevel.COMMAND -> {
            prefix = "$ "
            extended.codeCommand
        }
        LogLevel.INFO -> {
            prefix = ""
            extended.codeForeground
        }
        LogLevel.SUCCESS -> {
            prefix = "+ "
            extended.codeSuccess
        }
        LogLevel.WARNING -> {
            prefix = "! "
            extended.codeWarning
        }
        LogLevel.ERROR -> {
            prefix = "× "
            extended.codeError
        }
    }
    val line = buildAnnotatedString {
        if (prefix.isNotEmpty()) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(prefix) }
        }
        append(entry.text)
    }
    Text(
        text = line,
        style = MonoCodeStyle,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
    )
}

@Preview(name = "LogConsole · expanded · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun LogConsoleExpandedLightPreview() {
    OneTapPreview(darkTheme = false) {
        LogConsole(
            entries = PreviewData.failureLogs,
            expanded = true,
            onExpandedChange = {},
            onCopy = {},
            onClear = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "LogConsole · collapsed · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun LogConsoleCollapsedDarkPreview() {
    OneTapPreview(darkTheme = true) {
        LogConsole(
            entries = PreviewData.fullLogs,
            expanded = false,
            onExpandedChange = {},
            onCopy = {},
            onClear = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "LogConsole · empty · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun LogConsoleEmptyLightPreview() {
    OneTapPreview(darkTheme = false) {
        LogConsole(
            entries = emptyList(),
            expanded = true,
            onExpandedChange = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
