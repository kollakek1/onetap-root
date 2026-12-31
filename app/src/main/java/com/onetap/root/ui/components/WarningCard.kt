package com.onetap.root.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.extendedColors

/** Tone of a [WarningCard]. */
enum class WarningTone {
    /** Safety / caution: amber container. */
    WARNING,

    /** Neutral explanation: indigo container. */
    INFO,
}

/**
 * Tonal card for safety rules and important notes. Never used for actual errors — errors use the
 * M3 `errorContainer` roles through [StatusChip] / [ResultCard].
 */
@Composable
fun WarningCard(
    title: String,
    messages: List<String>,
    modifier: Modifier = Modifier,
    tone: WarningTone = WarningTone.WARNING,
    icon: ImageVector? = null,
) {
    val extended = MaterialTheme.extendedColors
    val container = when (tone) {
        WarningTone.WARNING -> extended.warningContainer
        WarningTone.INFO -> extended.infoContainer
    }
    val content = when (tone) {
        WarningTone.WARNING -> extended.onWarningContainer
        WarningTone.INFO -> extended.onInfoContainer
    }
    val resolvedIcon = icon ?: when (tone) {
        WarningTone.WARNING -> OneTapIcons.Shield
        WarningTone.INFO -> OneTapIcons.Info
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
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(content.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = resolvedIcon,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = content,
                )
            }
            Spacer(Modifier.size(12.dp))
            messages.forEachIndexed { index, message ->
                if (index > 0) Spacer(Modifier.size(8.dp))
                BulletLine(text = message, content = content)
            }
        }
    }
}

@Composable
private fun BulletLine(text: String, content: Color) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(content.copy(alpha = 0.72f)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = content,
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(name = "WarningCard · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun WarningCardLightPreview() {
    OneTapPreview(darkTheme = false) {
        val strings = LocalStrings.current
        Column(modifier = Modifier.padding(16.dp)) {
            WarningCard(
                title = strings.warningTitle,
                messages = listOf(
                    strings.warningReboot,
                    strings.warningBootloader,
                    strings.warningData,
                ),
            )
            Spacer(Modifier.size(12.dp))
            WarningCard(
                title = strings.settingsSecurity,
                messages = listOf(strings.settingsSecReboot, strings.settingsSecBootloader),
                tone = WarningTone.INFO,
            )
        }
    }
}

@Preview(name = "WarningCard · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun WarningCardDarkPreview() {
    OneTapPreview(darkTheme = true) {
        val strings = LocalStrings.current
        Column(modifier = Modifier.padding(16.dp)) {
            WarningCard(
                title = strings.warningTitle,
                messages = listOf(
                    strings.warningReboot,
                    strings.warningBootloader,
                    strings.warningData,
                ),
            )
            Spacer(Modifier.size(12.dp))
            WarningCard(
                title = strings.settingsSecurity,
                messages = listOf(strings.settingsSecReboot, strings.settingsSecBootloader),
                tone = WarningTone.INFO,
            )
        }
    }
}
