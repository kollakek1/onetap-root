package com.onetap.root

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
            val viewModel: RootViewModel = viewModel { RootCore.createViewModel(applicationContext) }
            val coreState by viewModel.state.collectAsStateWithLifecycle()

            // Dynamic color is a host preference for now; persists across configuration changes.
            var dynamicColor by rememberSaveable { mutableStateOf(true) }

            // Refresh on every resume: initial load, returning from the Shizuku permission
            // dialog / Shizuku app / wireless debugging settings, or coming back from managers.
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDevice()
                viewModel.refreshShizuku()
                viewModel.refreshModules()
            }

            OneTapRootApp(
                state = UiBridge.toHomeUiState(coreState),
                preferences = UiBridge.toAppPreferences(coreState.settings, dynamicColor),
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
                ),
            )
        }
    }
}
