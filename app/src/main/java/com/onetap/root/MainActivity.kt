package com.onetap.root

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.onetap.root.core.RootCore
import com.onetap.root.core.RootViewModel
import com.onetap.root.core.bridge.UiBridge
import com.onetap.root.ui.OneTapRootApp

/**
 * Single launcher activity of OneTap Root.
 *
 * Hosts the core [RootViewModel] (payload staging, KASLR slide leak, on-device KO binding,
 * detached UAF chain, log parsing, verification) and renders the Material 3 app shell from
 * `com.onetap.root.ui`. The UI package never imports `core` directly; [UiBridge] maps state
 * and actions between the two.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Draw behind the system bars (required for targetSdk 35); insets are handled by the
        // app Scaffold and the components that need them.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val viewModel: RootViewModel = viewModel { RootCore.createViewModel(applicationContext) }
            val coreState by viewModel.state.collectAsStateWithLifecycle()

            // Dynamic color is a host preference for now; persists across configuration changes.
            var dynamicColor by rememberSaveable { mutableStateOf(true) }

            // POST_NOTIFICATIONS state on Android 13+ (always granted below 13). The auto-root
            // foreground service still runs without it; the permission only makes the progress
            // notification visible in the shade. Refreshed on resume (returning from Settings).
            var notificationPermissionGranted by remember {
                mutableStateOf(hasNotificationPermission(context))
            }
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {
                notificationPermissionGranted = hasNotificationPermission(context)
            }

            // Refresh on every resume: initial load, returning from the Shizuku permission
            // dialog / Shizuku app / wireless debugging settings, or coming back from managers.
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDevice()
                viewModel.refreshShizuku()
                notificationPermissionGranted = hasNotificationPermission(context)
            }

            OneTapRootApp(
                state = UiBridge.toHomeUiState(coreState),
                preferences = UiBridge.toAppPreferences(
                    settings = coreState.settings,
                    dynamicColor = dynamicColor,
                    notificationPermissionGranted = notificationPermissionGranted,
                ),
                actions = UiBridge.actions(
                    viewModel = viewModel,
                    onDynamicColorChange = { dynamicColor = it },
                    onRequestShizukuPermission = {
                        RootCore.requestShizukuPermission(
                            onGranted = {
                                viewModel.refreshShizuku()
                                viewModel.refreshDevice()
                            },
                        )
                    },
                    onAutoRootOnBootChange = { enabled ->
                        // Apply the setting regardless of the permission result; ask for
                        // POST_NOTIFICATIONS (Android 13+) only when turning auto root ON.
                        viewModel.setAutoRootOnBoot(enabled)
                        if (enabled &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !hasNotificationPermission(context)
                        ) {
                            runCatching {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                ),
            )
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
}
