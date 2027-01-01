package com.onetap.root.core

import com.onetap.root.core.auto.AutoRootRuntime
import com.onetap.root.core.data.DeviceInfoProvider
import com.onetap.root.core.data.FakeDeviceInfoProvider
import com.onetap.root.core.data.InMemorySettingsStore
import com.onetap.root.core.data.MapPayloadSource
import com.onetap.root.core.data.SettingsStore
import com.onetap.root.core.data.ShizukuStatusProvider
import com.onetap.root.core.engine.DefaultRootEngine
import com.onetap.root.core.engine.PayloadContract
import com.onetap.root.core.engine.RootEngine
import com.onetap.root.core.engine.RootEngineConfig
import com.onetap.root.core.engine.RootEvent
import com.onetap.root.core.engine.RootRunResult
import com.onetap.root.core.engine.TestExploit
import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.AppSettings
import com.onetap.root.core.model.DeviceInfo
import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.ModulesPhase
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.RootStatus
import com.onetap.root.core.model.RootStepState
import com.onetap.root.core.model.RootSteps
import com.onetap.root.core.model.ShizukuStage
import com.onetap.root.core.model.ShizukuState
import com.onetap.root.core.model.ThemeMode
import com.onetap.root.core.model.XposedModule
import com.onetap.root.core.model.RootAccessApp
import com.onetap.root.core.model.RootAccessPhase
import com.onetap.root.core.modules.ModuleActionResult
import com.onetap.root.core.modules.RootAccessScan
import com.onetap.root.core.modules.RootGrantController
import com.onetap.root.core.modules.XposedModuleConnectResult
import com.onetap.root.core.modules.XposedModuleController
import com.onetap.root.core.modules.XposedModuleScan
import com.onetap.root.core.shell.FakeShellExecutor
import com.onetap.root.core.shell.ShellResult
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RootViewModelTest {

    @After
    fun resetAutoRootRuntime() {
        AutoRootRuntime.reset()
    }

    // ---------------------------------------------------------------- fakes

    /** Engine whose run() suspends until the test emits events and finishes it. */
    private class ManualEngine : RootEngine {
        val runs = AtomicInteger(0)
        val cancels = AtomicInteger(0)
        val sinks = ArrayList<(RootEvent) -> Unit>()
        private var continuation: CancellableContinuation<RootRunResult>? = null

        override suspend fun run(onEvent: (RootEvent) -> Unit): RootRunResult {
            runs.incrementAndGet()
            sinks.add(onEvent)
            return suspendCancellableCoroutine { cont ->
                continuation = cont
                cont.invokeOnCancellation { cancels.incrementAndGet() }
            }
        }

        fun emit(event: RootEvent) {
            sinks.lastOrNull()?.invoke(event) ?: throw AssertionError("engine not started")
        }

        /** Emits through the sink of an earlier run (simulates a late event from a stale token). */
        fun emitOld(runIndex: Int, event: RootEvent) {
            sinks[runIndex](event)
        }

        fun finish(result: RootRunResult) {
            val cont = continuation ?: throw AssertionError("engine not started")
            continuation = null
            cont.resume(result)
        }

        fun fail(t: Throwable) {
            val cont = continuation ?: throw AssertionError("engine not started")
            continuation = null
            cont.resumeWithException(t)
        }
    }

    private class GatedProvider(var info: DeviceInfo = FakeDeviceInfoProvider().info) : DeviceInfoProvider {
        val gate = CompletableDeferred<Unit>()
        override suspend fun load(): DeviceInfo {
            gate.await()
            return info
        }
    }

    private fun viewModel(
        engine: RootEngine,
        provider: DeviceInfoProvider = FakeDeviceInfoProvider(),
        store: SettingsStore = InMemorySettingsStore(),
        clock: () -> Long = { 1_000L },
    ): RootViewModel = RootViewModel(
        engine = engine,
        deviceInfoProvider = provider,
        settingsStore = store,
        scopeOverride = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        clock = clock,
    )

    private fun awaitState(vm: RootViewModel, timeoutMs: Long = 5_000L, predicate: (com.onetap.root.core.model.RootUiState) -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (!predicate(vm.state.value)) {
            if (System.nanoTime() > deadline) throw AssertionError("timeout waiting for state, last=${vm.state.value}")
            Thread.sleep(5)
        }
    }

    // ---------------------------------------------------------------- initial / device

    @Test
    fun `initial state is idle with persisted settings and no device`() {
        val store = InMemorySettingsStore(AppSettings(themeMode = ThemeMode.DARK, language = AppLanguage.RU))
        val vm = viewModel(ManualEngine(), store = store)
        val s = vm.state.value
        assertEquals(RootStatus.IDLE, s.status)
        assertEquals(RootStage.IDLE, s.stage)
        assertEquals(6, s.steps.size)
        assertTrue(s.steps.all { it.state == RootStepState.PENDING })
        assertEquals(0f, s.progress)
        assertTrue(s.logs.isEmpty())
        assertNull(s.device)
        assertNull(s.error)
        assertFalse(s.bootConsumed)
        assertEquals(ThemeMode.DARK, s.settings.themeMode)
        assertEquals(AppLanguage.RU, s.settings.language)
        assertTrue(s.canStart)
    }

    @Test
    fun `refreshDevice toggles loading and publishes device info`() {
        val provider = GatedProvider(FakeDeviceInfoProvider().info.copy(model = "V2425A"))
        val vm = viewModel(ManualEngine(), provider = provider)

        vm.refreshDevice()
        assertTrue(vm.state.value.deviceLoading)
        assertNull(vm.state.value.device)

        provider.gate.complete(Unit)
        assertFalse(vm.state.value.deviceLoading)
        assertEquals("V2425A", vm.state.value.device?.model)
        assertEquals(TestExploit.RELEASE, vm.state.value.device?.kernelRelease)
    }

    // ---------------------------------------------------------------- run lifecycle

    @Test
    fun `startRoot folds stage progress log slide and bootConsumed events`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()

        var s = vm.state.value
        assertEquals(RootStatus.RUNNING, s.status)
        assertEquals(RootStage.IDLE, s.stage)
        assertFalse(s.canStart)
        assertTrue(s.logs.single().text.contains("Starting one-tap root"))
        assertEquals(1, engine.runs.get())

        engine.emit(RootEvent.Stage(RootStage.DEVICE_CHECK, "checking"))
        s = vm.state.value
        assertEquals(RootStage.DEVICE_CHECK, s.stage)
        assertEquals(RootStepState.RUNNING, s.steps[0].state)
        assertEquals("checking", s.steps[0].detail)
        assertEquals(0.04f, s.progress)

        engine.emit(RootEvent.Stage(RootStage.CALIBRATION))
        s = vm.state.value
        assertEquals(RootStepState.DONE, s.steps[0].state)
        assertEquals(RootStepState.RUNNING, s.steps[1].state)
        assertEquals(0.08f, s.progress)

        engine.emit(RootEvent.Log(LogLevel.INFO, "line one"))
        engine.emit(RootEvent.Log(LogLevel.ERROR, "line two\ncontinued"))
        s = vm.state.value
        assertEquals(listOf("line one", "line two", "continued"), s.logs.takeLast(3).map { it.text })
        assertEquals(LogLevel.ERROR, s.logs.last().level)

        engine.emit(RootEvent.Slide("0x23bb000000"))
        engine.emit(RootEvent.Progress(0.5f))
        engine.emit(RootEvent.Progress(0.3f)) // must not go backwards
        engine.emit(RootEvent.BootConsumed)
        engine.emit(RootEvent.Stage(RootStage.UAF_CHAIN))
        s = vm.state.value
        assertEquals("0x23bb000000", s.slide)
        assertEquals(0.5f, s.progress)
        assertTrue(s.bootConsumed)
        assertEquals(RootStepState.RUNNING, s.steps[2].state)
        assertEquals(RootStepState.DONE, s.steps[1].state)
    }

    @Test
    fun `success result finalizes state marks all steps done and refreshes device`() {
        val engine = ManualEngine()
        val provider = FakeDeviceInfoProvider()
        val vm = viewModel(engine, provider)
        vm.startRoot()
        engine.emit(RootEvent.Stage(RootStage.VERIFY, "verifying"))
        engine.emit(RootEvent.Log(LogLevel.SUCCESS, "STAGE_OK"))
        provider.info = provider.info.copy(rootActive = true)

        engine.finish(RootRunResult.Success("uid=0(root) gid=0(root) groups=0(root)", "0x23bb000000", true))

        val s = vm.state.value
        assertEquals(RootStatus.SUCCESS, s.status)
        assertEquals(RootStage.DONE, s.stage)
        assertEquals(1f, s.progress)
        assertTrue(s.steps.all { it.state == RootStepState.DONE })
        assertNull(s.error)
        assertTrue(s.bootConsumed)
        assertEquals("0x23bb000000", s.slide)
        assertTrue(s.isRootActive)
        assertFalse(s.canStart)
        assertTrue(s.logs.last().text.contains("Root active (temporary until reboot)"))
        assertTrue(s.logs.last().text.contains("uid=0(root)"))
    }

    @Test
    fun `failure result maps error to the failed pipeline step and keeps retry available`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        engine.emit(RootEvent.Stage(RootStage.CALIBRATION, "staging"))
        engine.emit(RootEvent.Progress(0.16f))
        engine.emit(RootEvent.Stage(RootStage.FAILED, "probe failed"))

        engine.finish(
            RootRunResult.Failure(
                RootError(RootErrorCode.PROBE_FAILED, "probe failed", RootStage.CALIBRATION, retryable = true),
                bootConsumed = false,
            ),
        )

        val s = vm.state.value
        assertEquals(RootStatus.ERROR, s.status)
        assertEquals(RootStage.FAILED, s.stage)
        assertEquals(RootErrorCode.PROBE_FAILED, s.error?.code)
        assertEquals(RootStage.CALIBRATION, s.failedStage)
        assertEquals(RootStepState.DONE, s.steps[0].state)
        assertEquals(RootStepState.FAILED, s.steps[1].state)
        assertEquals(RootStepState.PENDING, s.steps[2].state)
        assertEquals(0.16f, s.progress)
        assertFalse(s.bootConsumed)
        assertTrue(s.canStart) // retry in the same boot is allowed (kernel untouched)
    }

    @Test
    fun `failure after boot consumption disables retry and marks later steps pending`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        engine.emit(RootEvent.BootConsumed)
        engine.emit(RootEvent.Stage(RootStage.UAF_CHAIN))
        engine.emit(RootEvent.Progress(0.68f))
        engine.emit(RootEvent.Stage(RootStage.VENDOR_GATE))
        engine.emit(RootEvent.Stage(RootStage.FAILED, "gate closed"))
        engine.finish(
            RootRunResult.Failure(
                RootError(RootErrorCode.GATE_FAILED, "gate closed", RootStage.VENDOR_GATE, retryable = false),
                bootConsumed = true,
            ),
        )

        val s = vm.state.value
        assertEquals(RootStatus.ERROR, s.status)
        assertEquals(RootErrorCode.GATE_FAILED, s.error?.code)
        assertEquals(RootStage.VENDOR_GATE, s.failedStage)
        assertEquals(
            listOf(
                RootStepState.DONE, // DEVICE_CHECK
                RootStepState.DONE, // CALIBRATION
                RootStepState.DONE, // UAF_CHAIN
                RootStepState.FAILED, // VENDOR_GATE
                RootStepState.PENDING, // LOAD_KERNELSU
                RootStepState.PENDING, // VERIFY
            ),
            s.steps.map { it.state },
        )
        assertTrue(s.bootConsumed)
        assertFalse(s.canStart)
        assertTrue(s.progress >= 0.70f)
    }

    @Test
    fun `failure before any pipeline step keeps steps pending`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        engine.emit(RootEvent.Stage(RootStage.FAILED, "no shizuku"))
        engine.finish(
            RootRunResult.Failure(
                RootError(RootErrorCode.SHIZUKU_UNAVAILABLE, "no shizuku", RootStage.IDLE, retryable = true),
                bootConsumed = false,
            ),
        )
        val s = vm.state.value
        assertEquals(RootStatus.ERROR, s.status)
        assertEquals(RootStage.FAILED, s.stage)
        assertNull(s.failedStage)
        assertTrue(s.steps.all { it.state == RootStepState.PENDING })
        assertEquals(0f, s.progress)
        assertTrue(s.canStart)
    }

    @Test
    fun `unexpected engine exception becomes UNKNOWN error`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        engine.fail(RuntimeException("boom"))
        val s = vm.state.value
        assertEquals(RootStatus.ERROR, s.status)
        assertEquals(RootErrorCode.UNKNOWN, s.error?.code)
        assertTrue(s.error?.message.orEmpty().contains("boom"))
        assertTrue(s.canStart)
    }

    @Test
    fun `second startRoot while running is ignored`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        vm.startRoot()
        assertEquals(1, engine.runs.get())
    }

    @Test
    fun `startRoot is a no-op when root is already active`() {
        val engine = ManualEngine()
        val provider = FakeDeviceInfoProvider().apply { info = info.copy(rootActive = true) }
        val vm = viewModel(engine, provider)
        vm.refreshDevice()
        vm.startRoot()
        assertEquals(0, engine.runs.get())
        assertEquals(RootStatus.IDLE, vm.state.value.status)
        assertTrue(vm.state.value.logs.last().text.contains("already active"))
    }

    // ---------------------------------------------------------------- cancel / reset

    @Test
    fun `cancel before boot consumption returns to IDLE and allows a new run`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        engine.emit(RootEvent.Stage(RootStage.CALIBRATION))

        vm.cancel()

        var s = vm.state.value
        assertEquals(1, engine.cancels.get())
        assertEquals(RootStatus.IDLE, s.status)
        assertEquals(RootStage.IDLE, s.stage)
        assertTrue(s.steps.all { it.state == RootStepState.PENDING })
        assertEquals(0f, s.progress)
        assertNull(s.error)
        assertFalse(s.bootConsumed)
        assertTrue(s.canStart)
        assertTrue(s.logs.last().text.contains("safe to retry"))
        assertEquals(LogLevel.WARN, s.logs.last().level)

        // A new run is accepted and starts from a clean log.
        vm.startRoot()
        s = vm.state.value
        assertEquals(RootStatus.RUNNING, s.status)
        assertEquals(2, engine.runs.get())
        assertTrue(s.logs.single().text.contains("Starting one-tap root"))
    }

    @Test
    fun `cancel after boot consumption keeps bootConsumed and blocks restart`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        engine.emit(RootEvent.BootConsumed)
        engine.emit(RootEvent.Stage(RootStage.UAF_CHAIN))
        engine.emit(RootEvent.Progress(0.42f))

        vm.cancel()

        var s = vm.state.value
        assertEquals(RootStatus.IDLE, s.status)
        assertEquals(RootStage.IDLE, s.stage)
        assertTrue(s.bootConsumed)
        assertFalse(s.canStart)
        assertTrue(s.logs.last().text.contains("do NOT retry"))
        assertTrue(s.logs.last().text.contains("reboot"))

        vm.startRoot()
        s = vm.state.value
        assertEquals(1, engine.runs.get())
        assertEquals(RootStatus.IDLE, s.status)
        assertTrue(s.logs.last().text.contains("reboot before retrying"))

        // cancel() without a running job is a no-op.
        val logsBefore = vm.state.value.logs.size
        vm.cancel()
        assertEquals(logsBefore, vm.state.value.logs.size)
    }

    @Test
    fun `reset clears run state logs and bootConsumed but keeps device and settings`() {
        val engine = ManualEngine()
        val provider = FakeDeviceInfoProvider()
        val store = InMemorySettingsStore()
        val vm = viewModel(engine, provider, store)
        vm.refreshDevice()
        vm.setThemeMode(ThemeMode.LIGHT)
        vm.startRoot()
        engine.emit(RootEvent.Stage(RootStage.CALIBRATION))
        engine.emit(RootEvent.Slide("0x23bb000000"))
        engine.emit(RootEvent.BootConsumed)
        engine.emit(RootEvent.Log(LogLevel.INFO, "something"))

        vm.reset()

        val s = vm.state.value
        assertEquals(1, engine.cancels.get())
        assertEquals(RootStatus.IDLE, s.status)
        assertEquals(RootStage.IDLE, s.stage)
        assertTrue(s.steps.all { it.state == RootStepState.PENDING })
        assertEquals(0f, s.progress)
        assertTrue(s.logs.isEmpty())
        assertNull(s.slide)
        assertNull(s.error)
        assertFalse(s.bootConsumed)
        assertNotNull(s.device)
        assertEquals(ThemeMode.LIGHT, s.settings.themeMode)
        assertTrue(s.canStart)
    }

    @Test
    fun `late events from a cancelled run are ignored`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot() // run index 0
        vm.cancel()
        vm.startRoot() // run index 1
        engine.emitOld(0, RootEvent.Log(LogLevel.INFO, "stale event from cancelled run"))
        engine.emitOld(0, RootEvent.BootConsumed)
        engine.emitOld(0, RootEvent.Stage(RootStage.FAILED, "stale failure"))

        var s = vm.state.value
        assertEquals(RootStatus.RUNNING, s.status)
        assertEquals(RootStage.IDLE, s.stage)
        assertFalse(s.bootConsumed)
        assertEquals(listOf("Starting one-tap root…"), s.logs.map { it.text })

        engine.emit(RootEvent.Log(LogLevel.INFO, "fresh"))
        engine.emit(RootEvent.BootConsumed)
        s = vm.state.value
        assertEquals("fresh", s.logs.last().text)
        assertTrue(s.bootConsumed)
    }

    // ---------------------------------------------------------------- settings

    @Test
    fun `theme and language changes update state and persist`() {
        val store = InMemorySettingsStore()
        val vm = viewModel(ManualEngine(), store = store)
        vm.setThemeMode(ThemeMode.DARK)
        vm.setLanguage(AppLanguage.ZH)
        assertEquals(ThemeMode.DARK, vm.state.value.settings.themeMode)
        assertEquals(AppLanguage.ZH, vm.state.value.settings.language)
        assertEquals(AppSettings(ThemeMode.DARK, AppLanguage.ZH), store.load())

        vm.setThemeMode(ThemeMode.DARK) // idempotent
        assertEquals(ThemeMode.DARK, store.load().themeMode)
    }

    @Test
    fun `dismissResult and clearLogs are reset by a new run`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        vm.startRoot()
        engine.emit(RootEvent.Log(LogLevel.INFO, "line"))
        engine.finish(
            RootRunResult.Failure(
                RootError(RootErrorCode.SLIDE_LEAK_FAILED, "leak failed", RootStage.CALIBRATION, retryable = true),
                bootConsumed = false,
            ),
        )
        assertFalse(vm.state.value.resultDismissed)
        vm.dismissResult()
        assertTrue(vm.state.value.resultDismissed)
        vm.clearLogs()
        assertTrue(vm.state.value.logs.isEmpty())
        // Dismiss/clear do not change the run status itself.
        assertEquals(RootStatus.ERROR, vm.state.value.status)

        vm.startRoot()
        assertFalse(vm.state.value.resultDismissed)
        assertEquals(listOf("Starting one-tap root…"), vm.state.value.logs.map { it.text })
    }

    // ---------------------------------------------------------------- integration

    @Test
    fun `viewModel with DefaultRootEngine and FakeShellExecutor reaches SUCCESS`() {
        val shell = FakeShellExecutor()
        val provider = FakeDeviceInfoProvider()
        shell.onCommandContaining(" probe --profile") { ShellResult.ok(TestExploit.probeOk()) }
        shell.onCommandContaining(" leak --profile") { ShellResult.ok(TestExploit.LEAK_OK) }
        shell.onCommandContaining("setsid sh -c") {
            shell.putFile("${TestExploit.WORK_DIR}/chain.log", TestExploit.CHAIN_LOG_OK)
            shell.putFile("${TestExploit.WORK_DIR}/chain.done", "0\n")
            shell.modulesContent = TestExploit.MODULES_LIVE
            shell.rootActive = true
            provider.info = provider.info.copy(rootActive = true)
            ShellResult.ok("${PayloadContract.LAUNCH_MARKER}\n")
        }
        val engine = DefaultRootEngine(
            shell = shell,
            payload = MapPayloadSource(TestExploit.preboundPayload()),
            deviceInfoProvider = provider,
            config = RootEngineConfig(
                workRoot = TestExploit.ROOT_DIR,
                pollIntervalMs = 10L,
                verifyIntervalMs = 5L,
                verifyAttempts = 3,
                leakRetryDelayMs = 5L,
            ),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val vm = RootViewModel(engine, provider, InMemorySettingsStore(), scope) { System.currentTimeMillis() }

        vm.refreshDevice()
        awaitState(vm) { it.device != null && !it.deviceLoading }
        vm.startRoot()
        awaitState(vm) { it.status == RootStatus.SUCCESS && !it.deviceLoading && it.device?.rootActive == true }

        val s = vm.state.value
        assertEquals("logs: ${s.logs.map { it.text }}", RootStatus.SUCCESS, s.status)
        assertEquals(RootStage.DONE, s.stage)
        assertEquals(1f, s.progress)
        assertTrue(s.steps.all { it.state == RootStepState.DONE })
        assertEquals("0x23bb000000", s.slide)
        assertTrue(s.bootConsumed)
        assertTrue(s.isRootActive)
        assertTrue(s.logs.any { it.text == "STAGE_OK" })
        assertNull(s.error)
        scope.cancel()
    }

    @Test
    fun `refreshShizuku publishes state and blocks startRoot when Shizuku is not ready`() {
        val engine = ManualEngine()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val shizuku = ShizukuStatusProvider {
            ShizukuState(
                stage = ShizukuStage.NO_PERMISSION,
                installed = true,
                binderAlive = true,
                permissionGranted = false,
            )
        }
        val vm = RootViewModel(
            engine = engine,
            deviceInfoProvider = FakeDeviceInfoProvider(),
            settingsStore = InMemorySettingsStore(),
            scopeOverride = scope,
            shizukuStatusProvider = shizuku,
            clock = { 1_000L },
        )

        vm.refreshShizuku()
        awaitState(vm) { it.shizuku.stage == ShizukuStage.NO_PERMISSION && !it.shizukuLoading }
        assertEquals(ShizukuStage.NO_PERMISSION, vm.state.value.shizuku.stage)
        assertTrue(vm.state.value.shizuku.installed)
        assertTrue(vm.state.value.shizuku.binderAlive)

        vm.startRoot()
        assertEquals(0, engine.runs.get())
        assertTrue(vm.state.value.logs.any { it.level == LogLevel.WARN && it.text.contains("Shizuku") })
        scope.cancel()
    }

    @Test
    fun `refreshShizuku tolerates provider failure`() {
        val engine = ManualEngine()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val shizuku = ShizukuStatusProvider { throw IllegalStateException("binder died") }
        val vm = RootViewModel(
            engine = engine,
            deviceInfoProvider = FakeDeviceInfoProvider(),
            settingsStore = InMemorySettingsStore(),
            scopeOverride = scope,
            shizukuStatusProvider = shizuku,
            clock = { 1_000L },
        )

        vm.refreshShizuku()
        awaitState(vm) { it.shizuku.stage == ShizukuStage.UNKNOWN && !it.shizukuLoading }
        scope.cancel()
    }

    // ---------------------------------------------------------------- Xposed modules

    private class FakeModulesController(
        var scanResult: XposedModuleScan = XposedModuleScan(
            modules = listOf(
                XposedModule(
                    packageName = "io.github.doctor1911.originhooks",
                    displayName = "OriginHooks",
                    requestedScopes = listOf("android", "com.android.systemui"),
                ),
            ),
            vectorAvailable = null,
        ),
        var connectResult: XposedModuleConnectResult = XposedModuleConnectResult(
            appliedModules = 1,
            addedScopes = 2,
            rebootRequested = true,
        ),
    ) : XposedModuleController {
        val scanCalls = ArrayList<Boolean>()
        val connectCalls = AtomicInteger(0)
        var enableResult: ModuleActionResult = ModuleActionResult(true)
        var scopeResult: ModuleActionResult = ModuleActionResult(true)
        var rebootResult: Boolean = true
        val enableCalls = ArrayList<Pair<String, Boolean>>()
        val scopeCalls = ArrayList<Pair<String, List<String>>>()
        val rebootCalls = AtomicInteger(0)

        override suspend fun scan(rootActive: Boolean): XposedModuleScan {
            scanCalls.add(rootActive)
            return scanResult
        }

        override suspend fun connect(
            softReboot: Boolean,
            onLog: (LogLevel, String) -> Unit,
        ): XposedModuleConnectResult {
            connectCalls.incrementAndGet()
            onLog(LogLevel.INFO, "fake connect log")
            return connectResult
        }

        override suspend fun setModuleEnabled(packageName: String, enabled: Boolean): ModuleActionResult {
            enableCalls.add(packageName to enabled)
            return enableResult
        }

        override suspend fun setModuleScopes(packageName: String, scopes: List<String>): ModuleActionResult {
            scopeCalls.add(packageName to scopes)
            return scopeResult
        }

        override suspend fun softReboot(): Boolean {
            rebootCalls.incrementAndGet()
            return rebootResult
        }
    }

    private fun modulesViewModel(
        controller: FakeModulesController,
        provider: DeviceInfoProvider = FakeDeviceInfoProvider(),
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        rootGrant: RootGrantController? = null,
    ): RootViewModel = RootViewModel(
        engine = ManualEngine(),
        deviceInfoProvider = provider,
        settingsStore = InMemorySettingsStore(),
        scopeOverride = scope,
        moduleController = controller,
        rootGrantController = rootGrant,
        clock = { 1_000L },
    )

    @Test
    fun `refreshModules without root lists modules and leaves vector state unknown`() {
        val controller = FakeModulesController()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(controller, scope = scope)

        vm.refreshModules()
        awaitState(vm) { it.modules.phase == ModulesPhase.READY }
        assertEquals(listOf(false), controller.scanCalls)
        val modules = vm.state.value.modules
        assertEquals(1, modules.modules.size)
        assertEquals("OriginHooks", modules.modules.single().displayName)
        assertNull(modules.vectorAvailable)
        scope.cancel()
    }

    @Test
    fun `connectModules is rejected without active root`() {
        val controller = FakeModulesController()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(controller, scope = scope)

        vm.connectModules()
        assertEquals(0, controller.connectCalls.get())
        assertTrue(vm.state.value.logs.any { it.level == LogLevel.WARN && it.text.contains("Root is not active") })
        scope.cancel()
    }

    @Test
    fun `connectModules publishes done summary and log lines`() {
        val controller = FakeModulesController(
            scanResult = XposedModuleScan(
                modules = listOf(
                    XposedModule(
                        packageName = "io.github.doctor1911.originhooks",
                        displayName = "OriginHooks",
                        requestedScopes = listOf("android", "com.android.systemui"),
                        enabledInVector = false,
                        assignedScopes = emptyList(),
                    ),
                ),
                vectorAvailable = true,
            ),
        )
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(controller, provider, scope)

        vm.refreshDevice()
        awaitState(vm) { it.isRootActive }
        vm.refreshModules()
        awaitState(vm) { it.modules.phase == ModulesPhase.READY && it.modules.vectorAvailable == true }
        assertTrue(controller.scanCalls.isNotEmpty() && controller.scanCalls.all { it })

        vm.connectModules()
        awaitState(vm) { it.modules.phase == ModulesPhase.DONE }
        val modules = vm.state.value.modules
        assertEquals(1, modules.appliedModules)
        assertEquals(2, modules.addedScopes)
        assertTrue(modules.rebootRequested)
        assertNull(modules.error)
        assertEquals(1, controller.connectCalls.get())
        assertTrue(vm.state.value.logs.any { it.text.contains("fake connect log") })
        assertTrue(vm.state.value.logs.any { it.level == LogLevel.SUCCESS && it.text.contains("Modules connected") })
        scope.cancel()
    }

    private val activeScan = XposedModuleScan(
        modules = listOf(
            XposedModule(
                packageName = "io.github.doctor1911.originhooks",
                displayName = "OriginHooks",
                requestedScopes = listOf("android", "com.android.systemui", "com.vivo.aod"),
                enabledInVector = false,
                assignedScopes = listOf("android"),
            ),
        ),
        vectorAvailable = true,
        vectorVersion = "2.2 · API 102",
    )

    private fun rootActiveModulesVm(controller: FakeModulesController, scope: CoroutineScope): RootViewModel {
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val vm = modulesViewModel(controller, provider, scope)
        vm.refreshDevice()
        awaitState(vm) { it.isRootActive }
        vm.refreshModules()
        awaitState(vm) { it.modules.phase == ModulesPhase.READY && it.modules.vectorAvailable == true }
        return vm
    }

    @Test
    fun `setModuleEnabled updates module status and marks pending reboot`() {
        val controller = FakeModulesController(scanResult = activeScan)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = rootActiveModulesVm(controller, scope)

        vm.setModuleEnabled("io.github.doctor1911.originhooks", true)
        awaitState(vm) {
            it.modules.busyPackage == null && it.modules.modules.single().enabledInVector == true
        }
        assertTrue(vm.state.value.modules.pendingReboot)
        assertEquals(listOf("io.github.doctor1911.originhooks" to true), controller.enableCalls)
        assertTrue(vm.state.value.logs.any { it.text.contains("Enabled io.github.doctor1911.originhooks in Vector") })
        scope.cancel()
    }

    @Test
    fun `setModuleEnabled failure stores lastActionError and keeps state`() {
        val controller = FakeModulesController(scanResult = activeScan).apply {
            enableResult = ModuleActionResult(false, "module not found")
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = rootActiveModulesVm(controller, scope)

        vm.setModuleEnabled("io.github.doctor1911.originhooks", true)
        awaitState(vm) { it.modules.lastActionError == "module not found" }
        assertEquals(false, vm.state.value.modules.modules.single().enabledInVector)
        assertNull(vm.state.value.modules.busyPackage)
        assertFalse(vm.state.value.modules.pendingReboot)
        scope.cancel()
    }

    @Test
    fun `setModuleScopes overwrites assigned scopes and marks pending reboot`() {
        val controller = FakeModulesController(scanResult = activeScan)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = rootActiveModulesVm(controller, scope)

        val desired = listOf("android", "com.android.systemui", "com.android.settings")
        vm.setModuleScopes("io.github.doctor1911.originhooks", desired)
        awaitState(vm) {
            it.modules.busyPackage == null &&
                it.modules.modules.single().assignedScopes == desired
        }
        assertEquals(listOf("io.github.doctor1911.originhooks" to desired), controller.scopeCalls)
        assertTrue(vm.state.value.modules.pendingReboot)
        scope.cancel()
    }

    @Test
    fun `setModuleScopes failure stores lastActionError`() {
        val controller = FakeModulesController(scanResult = activeScan).apply {
            scopeResult = ModuleActionResult(false, "beyond static scope")
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = rootActiveModulesVm(controller, scope)

        vm.setModuleScopes("io.github.doctor1911.originhooks", listOf("com.extra"))
        awaitState(vm) { it.modules.lastActionError == "beyond static scope" }
        assertEquals(listOf("android"), vm.state.value.modules.modules.single().assignedScopes)
        assertFalse(vm.state.value.modules.pendingReboot)
        scope.cancel()
    }

    @Test
    fun `rebootAndroid calls controller and clears pending reboot`() {
        val controller = FakeModulesController(scanResult = activeScan)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = rootActiveModulesVm(controller, scope)
        vm.setModuleEnabled("io.github.doctor1911.originhooks", true)
        awaitState(vm) { it.modules.modules.single().enabledInVector == true && it.modules.busyPackage == null }
        assertTrue(vm.state.value.modules.pendingReboot)

        vm.rebootAndroid()
        awaitState(vm) { !it.modules.rebooting && it.modules.rebootRequested }
        assertEquals(1, controller.rebootCalls.get())
        assertFalse(vm.state.value.modules.pendingReboot)
        assertTrue(vm.state.value.logs.any { it.text.contains("Soft reboot requested") })
        scope.cancel()
    }

    @Test
    fun `rebootAndroid is rejected without root`() {
        val controller = FakeModulesController()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(controller, scope = scope)

        vm.rebootAndroid()
        assertEquals(0, controller.rebootCalls.get())
        assertTrue(vm.state.value.logs.any { it.level == LogLevel.WARN && it.text.contains("Root is not active") })
        scope.cancel()
    }

    @Test
    fun `connectModules stores failures as error state`() {
        val controller = FakeModulesController(
            scanResult = XposedModuleScan(
                modules = listOf(XposedModule("com.LiquidVivo", "LiquidVivo", listOf("android"))),
                vectorAvailable = true,
            ),
            connectResult = XposedModuleConnectResult(
                appliedModules = 0,
                addedScopes = 0,
                rebootRequested = false,
                failures = listOf("LiquidVivo: enable failed"),
            ),
        )
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(controller, provider, scope)

        vm.refreshDevice()
        awaitState(vm) { it.isRootActive }
        vm.refreshModules()
        awaitState(vm) { it.modules.phase == ModulesPhase.READY }
        vm.connectModules()
        awaitState(vm) { it.modules.phase == ModulesPhase.ERROR }
        assertEquals("LiquidVivo: enable failed", vm.state.value.modules.error)
        scope.cancel()
    }

    // ---------------------------------------------------------------- app root access

    private class FakeRootGrantController(
        var scanResult: RootAccessScan = RootAccessScan(
            apps = listOf(
                RootAccessApp("zrx.zeroxware.originRE", "ZeroXware", 10029, granted = false),
                RootAccessApp("com.LiquidVivo", "LiquidVivo", 10154, granted = true),
            ),
            managerInstalled = true,
            managerVersion = "v3.3.2",
            available = true,
        ),
    ) : RootGrantController {
        val scanRootArgs = ArrayList<Boolean>()
        val setCalls = ArrayList<Triple<String, Int, Boolean>>()
        val grantPackagesCalls = ArrayList<List<String>>()
        var installCalls = AtomicInteger(0)
        var setResult: ModuleActionResult = ModuleActionResult(true)
        var installResult: ModuleActionResult = ModuleActionResult(true)

        override suspend fun scan(rootActive: Boolean): RootAccessScan {
            scanRootArgs.add(rootActive)
            return scanResult
        }

        override suspend fun setGranted(packageName: String, uid: Int, granted: Boolean): ModuleActionResult {
            setCalls.add(Triple(packageName, uid, granted))
            return setResult
        }

        override suspend fun grantPackages(
            packages: List<String>,
            onLog: (LogLevel, String) -> Unit,
        ): List<String> {
            grantPackagesCalls.add(packages)
            onLog(LogLevel.SUCCESS, "Root granted: ${packages.joinToString()}")
            return packages
        }

        override suspend fun installManager(): ModuleActionResult {
            installCalls.incrementAndGet()
            return installResult
        }
    }

    @Test
    fun `refreshDevice loads root access apps and grants`() {
        val modules = FakeModulesController()
        val rootGrant = FakeRootGrantController()
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(modules, provider, scope, rootGrant)

        vm.refreshDevice()
        awaitState(vm) { it.rootAccess.phase == RootAccessPhase.READY && it.rootAccess.apps.isNotEmpty() }
        val access = vm.state.value.rootAccess
        assertEquals(listOf(true), rootGrant.scanRootArgs)
        assertTrue(access.available)
        assertTrue(access.managerInstalled)
        assertEquals("v3.3.2", access.managerVersion)
        assertEquals(1, access.grantedCount)
        scope.cancel()
    }

    @Test
    fun `setAppRootAccess updates granted flag and logs`() {
        val rootGrant = FakeRootGrantController()
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(FakeModulesController(), provider, scope, rootGrant)
        vm.refreshDevice()
        awaitState(vm) { it.rootAccess.phase == RootAccessPhase.READY }

        vm.setAppRootAccess("zrx.zeroxware.originRE", 10029, true)
        awaitState(vm) {
            it.rootAccess.busyPackage == null &&
                it.rootAccess.apps.first { app -> app.uid == 10029 }.granted
        }
        assertEquals(listOf(Triple("zrx.zeroxware.originRE", 10029, true)), rootGrant.setCalls)
        assertTrue(vm.state.value.logs.any { it.text.contains("Granted root to zrx.zeroxware.originRE") })
        scope.cancel()
    }

    @Test
    fun `setAppRootAccess failure stores error`() {
        val rootGrant = FakeRootGrantController().apply {
            setResult = ModuleActionResult(false, "manager is not crowned")
        }
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(FakeModulesController(), provider, scope, rootGrant)
        vm.refreshDevice()
        awaitState(vm) { it.rootAccess.phase == RootAccessPhase.READY }

        vm.setAppRootAccess("zrx.zeroxware.originRE", 10029, true)
        awaitState(vm) { it.rootAccess.error == "manager is not crowned" }
        assertFalse(vm.state.value.rootAccess.apps.first { it.uid == 10029 }.granted)
        scope.cancel()
    }

    @Test
    fun `installKernelSuManager calls controller and refreshes`() {
        val rootGrant = FakeRootGrantController()
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(FakeModulesController(), provider, scope, rootGrant)
        vm.refreshDevice()
        awaitState(vm) { it.rootAccess.phase == RootAccessPhase.READY }

        vm.installKernelSuManager()
        awaitState(vm) { rootGrant.installCalls.get() == 1 && !it.rootAccess.installingManager }
        assertTrue(vm.state.value.logs.any { it.text.contains("KernelSU Manager installed") })
        assertTrue(rootGrant.scanRootArgs.size >= 2)
        scope.cancel()
    }

    @Test
    fun `connectModules grants root to module apps and soft reboots`() {
        val modules = FakeModulesController(scanResult = activeScan)
        val rootGrant = FakeRootGrantController()
        val provider = FakeDeviceInfoProvider(FakeDeviceInfoProvider().info.copy(rootActive = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = modulesViewModel(modules, provider, scope, rootGrant)
        vm.refreshDevice()
        awaitState(vm) { it.isRootActive && it.modules.phase == ModulesPhase.READY && it.modules.vectorAvailable == true }

        vm.connectModules()
        awaitState(vm) { it.modules.phase == ModulesPhase.DONE }
        assertEquals(listOf(listOf("io.github.doctor1911.originhooks")), rootGrant.grantPackagesCalls)
        assertEquals(1, modules.rebootCalls.get())
        assertTrue(vm.state.value.modules.rebootRequested)
        assertTrue(vm.state.value.logs.any { it.text.contains("Root granted") })
        scope.cancel()
    }

    // ---------------------------------------------------------------- automation (soft reboot after root)

    private fun automationViewModel(
        engine: RootEngine,
        controller: XposedModuleController,
        settings: AppSettings,
        store: InMemorySettingsStore = InMemorySettingsStore(settings),
        provider: FakeDeviceInfoProvider = FakeDeviceInfoProvider(),
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    ): RootViewModel = RootViewModel(
        engine = engine,
        deviceInfoProvider = provider,
        settingsStore = store,
        scopeOverride = scope,
        moduleController = controller,
        clock = { 1_000L },
    )

    @Test
    fun `success triggers soft reboot exactly once when softRebootAfterRoot is enabled`() {
        val engine = ManualEngine()
        val controller = FakeModulesController()
        val provider = FakeDeviceInfoProvider()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = automationViewModel(engine, controller, AppSettings(softRebootAfterRoot = true), provider = provider, scope = scope)

        vm.startRoot()
        engine.emit(RootEvent.Stage(RootStage.VERIFY, "verifying"))
        provider.info = provider.info.copy(rootActive = true)
        engine.finish(RootRunResult.Success("uid=0(root)", "0x23bb000000", true))
        awaitState(vm) { it.modules.rebootRequested && !it.modules.rebooting }

        val s = vm.state.value
        assertEquals(RootStatus.SUCCESS, s.status)
        assertEquals(RootStage.DONE, s.stage)
        assertEquals(1, controller.rebootCalls.get())
        assertTrue(s.modules.rebootRequested)
        assertFalse(s.modules.rebooting)
        assertNull(s.modules.lastActionError)
        assertTrue(s.isRootActive)
        assertTrue(s.logs.any { it.text == "Root obtained. Soft-rebooting Android…" })
        assertTrue(s.logs.any { it.level == LogLevel.SUCCESS && it.text.contains("Soft reboot requested") })
        scope.cancel()
    }

    @Test
    fun `success does not trigger soft reboot when the setting is off`() {
        val engine = ManualEngine()
        val controller = FakeModulesController()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = automationViewModel(engine, controller, AppSettings(softRebootAfterRoot = false), scope = scope)

        vm.startRoot()
        engine.finish(RootRunResult.Success("uid=0(root)", "0x23bb000000", true))
        awaitState(vm) { it.status == RootStatus.SUCCESS }

        assertEquals(0, controller.rebootCalls.get())
        assertFalse(vm.state.value.modules.rebootRequested)
        assertFalse(vm.state.value.modules.rebooting)
        assertFalse(vm.state.value.logs.any { it.text.contains("Soft-rebooting Android") })
        scope.cancel()
    }

    @Test
    fun `failure does not trigger soft reboot even when the setting is on`() {
        val engine = ManualEngine()
        val controller = FakeModulesController()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = automationViewModel(engine, controller, AppSettings(softRebootAfterRoot = true), scope = scope)

        vm.startRoot()
        engine.finish(
            RootRunResult.Failure(
                RootError(RootErrorCode.PROBE_FAILED, "probe failed", RootStage.CALIBRATION, retryable = true),
                bootConsumed = false,
            ),
        )
        awaitState(vm) { it.status == RootStatus.ERROR }

        assertEquals(0, controller.rebootCalls.get())
        assertFalse(vm.state.value.modules.rebootRequested)
        assertFalse(vm.state.value.logs.any { it.text.contains("Soft-rebooting Android") })
        scope.cancel()
    }

    @Test
    fun `soft reboot failure after success keeps success state and logs a warning`() {
        val engine = ManualEngine()
        val controller = FakeModulesController().apply { rebootResult = false }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = automationViewModel(engine, controller, AppSettings(softRebootAfterRoot = true), scope = scope)

        vm.startRoot()
        engine.finish(RootRunResult.Success("uid=0(root)", "0x23bb000000", true))
        awaitState(vm) { it.status == RootStatus.SUCCESS && !it.modules.rebooting && it.modules.lastActionError != null }

        val s = vm.state.value
        assertEquals(RootStatus.SUCCESS, s.status)
        assertEquals(1, controller.rebootCalls.get())
        assertFalse(s.modules.rebootRequested)
        assertEquals("Soft reboot command failed", s.modules.lastActionError)
        assertTrue(s.logs.any { it.level == LogLevel.WARN && it.text.contains("Soft reboot failed") })
        scope.cancel()
    }

    @Test
    fun `automation toggles update state and persist through the settings store`() {
        val store = InMemorySettingsStore()
        val vm = viewModel(ManualEngine(), store = store)
        assertFalse(vm.state.value.settings.autoRootOnBoot)
        assertFalse(vm.state.value.settings.softRebootAfterRoot)

        vm.setAutoRootOnBoot(true)
        vm.setSoftRebootAfterRoot(true)
        assertTrue(vm.state.value.settings.autoRootOnBoot)
        assertTrue(vm.state.value.settings.softRebootAfterRoot)
        assertTrue(store.load().autoRootOnBoot)
        assertTrue(store.load().softRebootAfterRoot)

        vm.setAutoRootOnBoot(false)
        assertFalse(vm.state.value.settings.autoRootOnBoot)
        assertFalse(store.load().autoRootOnBoot)
        assertTrue(store.load().softRebootAfterRoot)
        assertEquals(AppLanguage.SYSTEM, store.load().language)
        assertEquals(ThemeMode.SYSTEM, store.load().themeMode)
    }

    @Test
    fun `startRoot is blocked with a warning while an auto root run is active`() {
        val engine = ManualEngine()
        val vm = viewModel(engine)
        assertTrue(AutoRootRuntime.tryBegin())
        try {
            vm.startRoot()
            assertEquals(0, engine.runs.get())
            assertEquals(RootStatus.IDLE, vm.state.value.status)
            assertTrue(
                vm.state.value.logs.any {
                    it.level == LogLevel.WARN && it.text.contains("Auto root is already running")
                },
            )
        } finally {
            AutoRootRuntime.end()
        }
        // Once the background auto run releases the gate, manual start works again.
        vm.startRoot()
        assertEquals(1, engine.runs.get())
        assertEquals(RootStatus.RUNNING, vm.state.value.status)
    }
}
