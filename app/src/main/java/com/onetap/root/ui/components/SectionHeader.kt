package com.onetap.root.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings

/**
 * Section header used on every screen: optional leading icon, title, optional supporting line
 * and an optional trailing slot (for example a "Clear" text button).
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    supportingText: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!supportingText.isNullOrEmpty()) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Preview(name = "SectionHeader · light", showBackground = true, widthDp = 360, locale = "ru")
@Composable
private fun SectionHeaderLightPreview() {
    OneTapPreview(darkTheme = false) {
        val strings = LocalStrings.current
        SectionHeader(
            title = strings.settingsAppearance,
            supportingText = strings.settingsLanguageDesc,
            icon = OneTapIcons.Palette,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Preview(name = "SectionHeader · dark", showBackground = true, widthDp = 360, locale = "ru")
@Composable
private fun SectionHeaderDarkPreview() {
    OneTapPreview(darkTheme = true) {
        val strings = LocalStrings.current
        SectionHeader(
            title = strings.settingsAppearance,
            supportingText = strings.settingsLanguageDesc,
            icon = OneTapIcons.Palette,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}
