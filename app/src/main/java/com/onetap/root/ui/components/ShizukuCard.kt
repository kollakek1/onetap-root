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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.onetap.root.ui.model.AppLanguage
import com.onetap.root.ui.model.ShizukuStatus
import com.onetap.root.ui.model.ShizukuUiState
import com.onetap.root.ui.previews.OneTapPreview
import com.onetap.root.ui.text.LocalStrings
import com.onetap.root.ui.theme.extendedColors

/**
 * Compact Shizuku status banner on the Home dashboard.
 *
 * - Ready: slim green card "Shizuku connected".
 * - Not ready: warning card explaining the current stage with a primary action
 *   (grant permission directly, or open the Setup wizard).
 */
@Composable
fun ShizukuCard(
    shizuku: ShizukuUiState,
    onOpenSetup: () -> Unit,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors

    val ready = shizuku.isReady
    val checking = shizuku.status == ShizukuStatus.CHECKING || shizuku.status == ShizukuStatus.UNKNOWN
    val container: Color
    val content: Color
    val icon: ImageVector
    when {
        ready -> {
            container = extended.successContainer
            content = extended.onSuccessContainer
            icon = OneTapIcons.VerifiedUser
        }
        checking -> {
            container = scheme.surfaceContainerHigh
            content = scheme.onSurfaceVariant
            icon = OneTapIcons.Refresh
        }
        else -> {
            container = extended.warningContainer
            content = extended.onWarningContainer
            icon = OneTapIcons.Key
        }
    }
    val title = when {
        ready -> strings.shizukuCardTitleReady
        checking -> strings.shizukuChecking
        else -> strings.shizukuCardTitleSetup
    }
    val description = when {
        ready -> listOfNotNull(
            strings.shizukuCardDescReady,
            shizuku.version?.let { strings.shizukuVersion(it) },
        ).joinToString(" · ")
        checking -> strings.shizukuCheckingDesc
        else -> strings.shizukuDescription(shizuku.status)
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
                .padding(horizontal = 18.dp, vertical = if (ready) 14.dp else 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(if (ready) 34.dp else 40.dp)
                        .clip(CircleShape)
                        .background(content.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(if (ready) 18.dp else 21.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = content,
                    )
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.86f),
                    )
                }
            }
            if (!ready && !checking) {
                Spacer(Modifier.size(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (shizuku.status == ShizukuStatus.NO_PERMISSION) {
                        Button(
                            onClick = onRequestPermission,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = OneTapIcons.Key,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.shizukuCardCtaGrant)
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onOpenSetup) {
                            Text(strings.shizukuCardCtaSetup)
                        }
                    } else {
                        Button(
                            onClick = onOpenSetup,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = OneTapIcons.DeveloperMode,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.shizukuCardCtaSetup)
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "ShizukuCard ready · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun ShizukuCardReadyPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        ShizukuCard(
            shizuku = ShizukuUiState(status = ShizukuStatus.READY, version = 13),
            onOpenSetup = {},
            onRequestPermission = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "ShizukuCard permission · light", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun ShizukuCardPermissionPreview() {
    OneTapPreview(darkTheme = false, language = AppLanguage.RU) {
        ShizukuCard(
            shizuku = ShizukuUiState(
                status = ShizukuStatus.NO_PERMISSION,
                installed = true,
                binderAlive = true,
                permissionGranted = false,
            ),
            onOpenSetup = {},
            onRequestPermission = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "ShizukuCard not running · dark", showBackground = true, widthDp = 380, locale = "ru")
@Composable
private fun ShizukuCardNotRunningPreview() {
    OneTapPreview(darkTheme = true, language = AppLanguage.RU) {
        ShizukuCard(
            shizuku = ShizukuUiState(
                status = ShizukuStatus.NOT_RUNNING,
                installed = true,
                binderAlive = false,
                permissionGranted = false,
            ),
            onOpenSetup = {},
            onRequestPermission = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
