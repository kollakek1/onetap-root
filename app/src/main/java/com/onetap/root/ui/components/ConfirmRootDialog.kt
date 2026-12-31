package com.onetap.root.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings

/**
 * Blocking confirmation before the root chain starts. Explains consequences in plain words
 * (temporary root, locked bootloader, no data wipe) and reminds the user to keep the app open.
 *
 * @param deviceName model name shown as a reminder of the target device, or `null` to hide it.
 */
@Composable
fun ConfirmRootDialog(
    deviceName: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme

    val points: List<Pair<ImageVector, String>> = listOf(
        OneTapIcons.Restart to strings.confirmPointReboot,
        OneTapIcons.Lock to strings.confirmPointBootloader,
        OneTapIcons.Shield to strings.confirmPointData,
        OneTapIcons.LightMode to strings.confirmPointKeep,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = scheme.surfaceContainerHigh,
        iconContentColor = scheme.onPrimaryContainer,
        titleContentColor = scheme.onSurface,
        textContentColor = scheme.onSurfaceVariant,
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OneTapIcons.Bolt,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
        },
        title = {
            Text(
                text = strings.confirmTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = strings.confirmBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                points.forEach { (icon, text) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!deviceName.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = scheme.surfaceContainerHighest,
                        contentColor = scheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = OneTapIcons.Smartphone,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = strings.confirmDevice(deviceName),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Icon(
                    imageVector = OneTapIcons.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(strings.actionStart)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.actionCancel)
            }
        },
    )
}

@Preview(name = "ConfirmRootDialog · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun ConfirmRootDialogLightPreview() {
    OneTapPreview(darkTheme = false) {
        ConfirmRootDialog(
            deviceName = "iQOO Neo10",
            onConfirm = {},
            onDismiss = {},
        )
    }
}

@Preview(name = "ConfirmRootDialog · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun ConfirmRootDialogDarkPreview() {
    OneTapPreview(darkTheme = true) {
        ConfirmRootDialog(
            deviceName = "iQOO Neo10",
            onConfirm = {},
            onDismiss = {},
        )
    }
}
