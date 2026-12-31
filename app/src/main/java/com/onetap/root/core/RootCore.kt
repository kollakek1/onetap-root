package com.onetap.root.core

import android.content.Context
import com.onetap.root.core.data.AssetPayloadSource
import com.onetap.root.core.data.SettingsStore
import com.onetap.root.core.data.SharedPreferencesSettingsStore
import com.onetap.root.core.data.ShellDeviceInfoProvider
import com.onetap.root.core.engine.DefaultRootEngine
import com.onetap.root.core.engine.PayloadContract
import com.onetap.root.core.engine.RootEngineConfig
import com.onetap.root.core.shell.ShizukuShellExecutor

/**
 * Convenience wiring for the UI layer: builds the production [RootViewModel] from a
 * [Context]. Keeps the UI free of engine/shell construction details.
 *
 * Shizuku access is reflection-based ([ShizukuShellExecutor] → `rikka.shizuku.Shizuku`), so
 * this compiles even if `dev.rikka.shizuku:api` is not in Gradle yet; at runtime the engine
 * reports `SHIZUKU_UNAVAILABLE` until the Shizuku SDK + provider are present and permitted.
 *
 * Usage (Compose):
 * ```
 * val vm: RootViewModel = viewModel { RootCore.createViewModel(context.applicationContext) }
 * val state by vm.state.collectAsStateWithLifecycle()
 * LaunchedEffect(Unit) { vm.refreshDevice() }
 * ```
 */
object RootCore {
    /**
     * Shows the Shizuku runtime-permission dialog (request code
     * [ShizukuShellExecutor.REQUEST_CODE]). Call from the Activity/UI when the user enables
     * the feature; [ShizukuShellExecutor.isAvailable] stays false until permission is granted.
     */
    fun requestShizukuPermission(requestCode: Int = ShizukuShellExecutor.REQUEST_CODE) {
        ShizukuShellExecutor().requestPermission(requestCode)
    }

    fun createViewModel(
        context: Context,
        assetDir: String = PayloadContract.ASSET_DIR,
        workRoot: String = PayloadContract.DEFAULT_ROOT,
        settingsStore: SettingsStore = SharedPreferencesSettingsStore(context.applicationContext),
    ): RootViewModel {
        val appContext = context.applicationContext
        val shell = ShizukuShellExecutor()
        val payload = AssetPayloadSource(appContext.assets, assetDir)
        val engine = DefaultRootEngine(
            shell = shell,
            payload = payload,
            config = RootEngineConfig(workRoot = workRoot),
        )
        return RootViewModel(
            engine = engine,
            deviceInfoProvider = ShellDeviceInfoProvider(shell),
            settingsStore = settingsStore,
        )
    }
}
