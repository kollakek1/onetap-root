package com.onetap.root.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Single source of truth for every icon used in OneTap Root.
 *
 * Uses Material Icons Rounded (from material-icons-core / material-icons-extended) which match the
 * rounded, friendly shape language of Material 3. Keeping the mapping here means a future icon
 * swap (for example to Material Symbols) touches only this file.
 */
object OneTapIcons {
    // Brand & root
    val Bolt: ImageVector get() = Icons.Rounded.Bolt
    val Shield: ImageVector get() = Icons.Rounded.Shield
    val VerifiedUser: ImageVector get() = Icons.Rounded.VerifiedUser
    val Key: ImageVector get() = Icons.Rounded.Key
    val Lock: ImageVector get() = Icons.Rounded.Lock
    val Power: ImageVector get() = Icons.Rounded.PowerSettingsNew
    val Restart: ImageVector get() = Icons.Rounded.RestartAlt
    val Refresh: ImageVector get() = Icons.Rounded.Refresh
    val Timer: ImageVector get() = Icons.Rounded.Timer
    val Speed: ImageVector get() = Icons.Rounded.Speed
    val Science: ImageVector get() = Icons.Rounded.Science
    val Memory: ImageVector get() = Icons.Rounded.Memory
    val Terminal: ImageVector get() = Icons.Rounded.Terminal
    val Bug: ImageVector get() = Icons.Rounded.BugReport
    val Code: ImageVector get() = Icons.Rounded.Code
    val TaskAlt: ImageVector get() = Icons.Rounded.TaskAlt
    val Download: ImageVector get() = Icons.Rounded.Download
    val DeveloperMode: ImageVector get() = Icons.Rounded.DeveloperMode
    val Wifi: ImageVector get() = Icons.Rounded.Wifi

    // Device & status
    val Smartphone: ImageVector get() = Icons.Rounded.Smartphone
    val Android: ImageVector get() = Icons.Rounded.Android
    val CheckCircle: ImageVector get() = Icons.Rounded.CheckCircle
    val Error: ImageVector get() = Icons.Rounded.Error
    val Warning: ImageVector get() = Icons.Rounded.Warning
    val Info: ImageVector get() = Icons.Rounded.Info
    val Cancel: ImageVector get() = Icons.Rounded.Cancel
    val Check: ImageVector get() = Icons.Rounded.Check
    val Close: ImageVector get() = Icons.Rounded.Close
    val AutoAwesome: ImageVector get() = Icons.Rounded.AutoAwesome

    // Navigation & actions
    val Home: ImageVector get() = Icons.Rounded.Home
    val History: ImageVector get() = Icons.Rounded.History
    val Settings: ImageVector get() = Icons.Rounded.Settings
    val Article: ImageVector get() = Icons.AutoMirrored.Rounded.Article
    val ExpandMore: ImageVector get() = Icons.Rounded.ExpandMore
    val ExpandLess: ImageVector get() = Icons.Rounded.ExpandLess
    val ArrowBack: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowBack
    val ChevronRight: ImageVector get() = Icons.Rounded.ChevronRight
    val ContentCopy: ImageVector get() = Icons.Rounded.ContentCopy
    val Delete: ImageVector get() = Icons.Rounded.DeleteOutline
    val OpenInNew: ImageVector get() = Icons.AutoMirrored.Rounded.OpenInNew

    // Settings
    val BrightnessAuto: ImageVector get() = Icons.Rounded.BrightnessAuto
    val LightMode: ImageVector get() = Icons.Rounded.LightMode
    val DarkMode: ImageVector get() = Icons.Rounded.DarkMode
    val Palette: ImageVector get() = Icons.Rounded.Palette
    val Translate: ImageVector get() = Icons.Rounded.Translate
}
