package com.onetap.root.core

import android.content.Context
import com.onetap.root.core.auto.AutoRootMarkerStore
import com.onetap.root.core.auto.SharedPreferencesAutoRootMarkerStore
import com.onetap.root.core.data.AndroidLocalDevice
import com.onetap.root.core.data.AndroidShizukuStatusProvider
import com.onetap.root.core.data.AssetPayloadSource
import com.onetap.root.core.data.DeviceInfoProvider
import com.onetap.root.core.data.RootSessionStore
import com.onetap.root.core.data.SettingsStore
import com.onetap.root.core.data.SharedPreferencesRootSessionStore
import com.onetap.root.core.data.SharedPreferencesSettingsStore
import com.onetap.root.core.data.ShellDeviceInfoProvider
import com.onetap.root.core.data.ShizukuStatusProvider
import com.onetap.root.core.engine.DefaultRootEngine
import com.onetap.root.core.engine.RootEngine
import com.onetap.root.core.engine.PayloadContract
import com.onetap.root.core.engine.RootEngineConfig
import com.onetap.root.core.modules.AndroidRootGrantController
import com.onetap.root.core.modules.AndroidXposedModuleCatalog
import com.onetap.root.core.modules.AndroidXposedModuleController
import com.onetap.root.core.modules.VectorModuleCli
import com.onetap.root.core.shell.ShizukuPermission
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
     * [ShizukuShellExecutor.REQUEST_CODE]). Call from the main thread. If Shizuku's binder has
     * not arrived yet (startup race), waits for the sticky binder-received callback and asks
     * then. [onGranted] fires once permission is available.
     */
    fun requestShizukuPermission(
        requestCode: Int = ShizukuShellExecutor.REQUEST_CODE,
        onGranted: () -> Unit = {},
    ) {
        ShizukuPermission.request(requestCode, onGranted)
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
        val moduleController = AndroidXposedModuleController(
            catalog = AndroidXposedModuleCatalog(appContext),
            cli = VectorModuleCli(shell),
        )
        val rootGrantController = AndroidRootGrantController(appContext, shell)
        return RootViewModel(
            engine = engine,
            // Local Build/Os snapshot keeps the device card populated before Shizuku is granted.
            deviceInfoProvider = ShellDeviceInfoProvider(shell, AndroidLocalDevice.snapshot()),
            settingsStore = settingsStore,
            scopeOverride = null,
            shizukuStatusProvider = AndroidShizukuStatusProvider(appContext),
            moduleController = moduleController,
            rootSessionStore = SharedPreferencesRootSessionStore(appContext),
            rootGrantController = rootGrantController,
            clock = System::currentTimeMillis,
        )
    }

    /**
     * Production dependencies of the auto-root foreground service ([com.onetap.root.core.auto.AutoRootService]).
     * The engine is built exactly like [createViewModel] (same asset payload dir and work root);
     * the soft-reboot lambda runs the same clean userspace soft reboot as the manual Modules action.
     */
    fun createAutoRootDependencies(context: Context): AutoRootDependencies {
        val appContext = context.applicationContext
        val shell = ShizukuShellExecutor()
        val payload = AssetPayloadSource(appContext.assets, PayloadContract.ASSET_DIR)
        val engine = DefaultRootEngine(
            shell = shell,
            payload = payload,
            config = RootEngineConfig(workRoot = PayloadContract.DEFAULT_ROOT),
        )
        val vectorCli = VectorModuleCli(shell)
        return AutoRootDependencies(
            settingsStore = SharedPreferencesSettingsStore(appContext),
            rootSessionStore = SharedPreferencesRootSessionStore(appContext),
            shizukuStatusProvider = AndroidShizukuStatusProvider(appContext),
            deviceInfoProvider = ShellDeviceInfoProvider(shell, AndroidLocalDevice.snapshot()),
            rootEngine = engine,
            softReboot = { vectorCli.cleanSoftReboot().requested },
            markerStore = SharedPreferencesAutoRootMarkerStore(appContext),
            clock = System::currentTimeMillis,
        )
    }
}

/** Production wiring consumed by [com.onetap.root.core.auto.AutoRootService]. */
class AutoRootDependencies(
    val settingsStore: SettingsStore,
    val rootSessionStore: RootSessionStore,
    val shizukuStatusProvider: ShizukuStatusProvider,
    val deviceInfoProvider: DeviceInfoProvider,
    val rootEngine: RootEngine,
    /** Clean userspace soft reboot through Shizuku root shell; true when it was requested. */
    val softReboot: suspend () -> Boolean,
    val markerStore: AutoRootMarkerStore,
    val clock: () -> Long,
)
