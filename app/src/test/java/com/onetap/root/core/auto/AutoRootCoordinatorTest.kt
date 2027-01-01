package com.onetap.root.core.auto

import com.onetap.root.core.data.DeviceInfoProvider
import com.onetap.root.core.data.FakeDeviceInfoProvider
import com.onetap.root.core.data.InMemoryRootSessionStore
import com.onetap.root.core.data.ShizukuStatusProvider
import com.onetap.root.core.engine.RootEngine
import com.onetap.root.core.engine.RootEvent
import com.onetap.root.core.engine.RootRunResult
import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.AppSettings
import com.onetap.root.core.model.DeviceInfo
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.ShizukuStage
import com.onetap.root.core.model.ShizukuState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AutoRootCoordinatorTest {

    // ---------------------------------------------------------------- fakes

    private class FakeMarkerStore(
        var bootId: String? = null,
        var status: String? = null,
    ) : AutoRootMarkerStore {
        val marks = ArrayList<Pair<String, String>>()

        override fun attemptedBootId(): String? = bootId

        override fun lastStatus(): String? = status

        override fun mark(bootId: String, status: String) {
            this.bootId = bootId
            this.status = status
            marks.add(bootId to status)
        }

        override fun clear() {
            bootId = null
            status = null
            marks.clear()
        }
    }

    private class RecordingNotifier : AutoRootNotifier {
        val events = ArrayList<String>()
        val runningStages = ArrayList<RootStage>()
        val runningPercents = ArrayList<Int>()
        var waitingCount = 0
        var waitingMessage: String? = null
        var softRebootingCount = 0
        var successCount = 0
        var successText: String? = null
        var failureCount = 0
        var failureTitle: String? = null
        var failureMessage: String? = null
        var skippedCount = 0
        var skippedTitle: String? = null
        var skippedMessage: String? = null
        var cancelCount = 0

        override fun showWaitingForShizuku(strings: AutoRootStrings, message: String) {
            waitingCount++
            waitingMessage = message
            events.add("waiting")
        }

        override fun showRunning(strings: AutoRootStrings, stage: RootStage, stageLabel: String, percent: Int) {
            runningStages.add(stage)
            runningPercents.add(percent)
            events.add("running:${stage.name}:$percent")
        }

        override fun showSoftRebooting(strings: AutoRootStrings) {
            softRebootingCount++
            events.add("soft_rebooting")
        }

        override fun showSuccess(strings: AutoRootStrings, text: String) {
            successCount++
            successText = text
            events.add("success")
        }

        override fun showFailure(strings: AutoRootStrings, title: String, message: String) {
            failureCount++
            failureTitle = title
            failureMessage = message
            events.add("failure")
        }

        override fun showSkipped(strings: AutoRootStrings, title: String, message: String) {
            skippedCount++
            skippedTitle = title
            skippedMessage = message
            events.add("skipped")
        }

        override fun cancel() {
            cancelCount++
            events.add("cancel")
        }
    }

    private class Fixture {
        var settings: AppSettings = AppSettings(
            language = AppLanguage.RU,
            autoRootOnBoot = true,
            softRebootAfterRoot = false,
        )
        var shizukuStages: List<ShizukuStage> = listOf(ShizukuStage.READY)
        var deviceRootActive: Boolean = false
        var now: Long = 0L

        val session = InMemoryRootSessionStore(bootId = "boot-1")
        val marker = FakeMarkerStore()
        val notifier = RecordingNotifier()
        val engineCalls = AtomicInteger(0)
        val shizukuChecks = AtomicInteger(0)
        val softRebootCalls = AtomicInteger(0)
        private var shizukuIndex = 0

        var engineBehavior: suspend ((RootEvent) -> Unit) -> RootRunResult = { onEvent ->
            onEvent(RootEvent.Stage(RootStage.DEVICE_CHECK))
            onEvent(RootEvent.Stage(RootStage.CALIBRATION))
            onEvent(RootEvent.Progress(0.2f))
            onEvent(RootEvent.Stage(RootStage.UAF_CHAIN))
            onEvent(RootEvent.Progress(0.5f))
            onEvent(RootEvent.Stage(RootStage.DONE))
            RootRunResult.Success("uid=0(root)", "0x23bb000000", true)
        }
        var softRebootBehavior: () -> Boolean = { true }

        val engine = RootEngine { onEvent ->
            engineCalls.incrementAndGet()
            engineBehavior(onEvent)
        }

        val shizuku = ShizukuStatusProvider {
            shizukuChecks.incrementAndGet()
            val stage = shizukuStages[minOf(shizukuIndex, shizukuStages.lastIndex)]
            shizukuIndex++
            ShizukuState(
                stage = stage,
                installed = stage != ShizukuStage.NOT_INSTALLED,
                binderAlive = stage == ShizukuStage.READY || stage == ShizukuStage.NO_PERMISSION,
                permissionGranted = stage == ShizukuStage.READY,
            )
        }

        val device = object : DeviceInfoProvider {
            override suspend fun load(): DeviceInfo =
                FakeDeviceInfoProvider().info.copy(rootActive = deviceRootActive)
        }

        fun coordinator(
            shizukuWaitMs: Long = 1_000L,
            pollMs: Long = 50L,
            throttleMs: Long = 0L,
        ): AutoRootCoordinator = AutoRootCoordinator(
            settingsProvider = { settings },
            rootSessionStore = session,
            shizukuStatusProvider = shizuku,
            deviceInfoProvider = device,
            rootEngine = engine,
            notifier = notifier,
            softReboot = {
                softRebootCalls.incrementAndGet()
                softRebootBehavior()
            },
            markerStore = marker,
            clock = { now },
            shizukuWaitMs = shizukuWaitMs,
            pollMs = pollMs,
            notificationThrottleMs = throttleMs,
        )
    }

    @After
    fun tearDown() {
        AutoRootRuntime.reset()
    }

    // ---------------------------------------------------------------- disabled / already done

    @Test
    fun `disabled setting does nothing quietly`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(autoRootOnBoot = false)
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.Disabled, outcome)
        assertEquals(0, f.engineCalls.get())
        assertTrue(f.notifier.events.isEmpty())
        assertEquals(0, f.softRebootCalls.get())
        assertNull(f.marker.attemptedBootId())
        assertNull(f.session.markedBootId)
    }

    @Test
    fun `boot already marked as rooted returns AlreadyRooted quietly`() = runTest {
        val f = Fixture()
        f.session.markedBootId = "boot-1"
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.AlreadyRooted, outcome)
        assertEquals(0, f.engineCalls.get())
        assertEquals(0, f.softRebootCalls.get())
        assertTrue(f.notifier.events.isEmpty())
        assertNull(f.marker.attemptedBootId())
    }

    @Test
    fun `device already rooted marks the session and skips the engine`() = runTest {
        val f = Fixture()
        f.deviceRootActive = true
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.AlreadyRooted, outcome)
        assertEquals("boot-1", f.session.markedBootId)
        assertEquals(0, f.engineCalls.get())
        assertEquals(0, f.softRebootCalls.get())
        assertTrue(f.notifier.events.isEmpty())
        assertNull(f.marker.attemptedBootId())
    }

    // ---------------------------------------------------------------- waiting for Shizuku

    @Test
    fun `waits for Shizuku then runs the engine with waiting and running notifications`() = runTest {
        val f = Fixture()
        f.shizukuStages = listOf(
            ShizukuStage.NOT_RUNNING,
            ShizukuStage.NOT_RUNNING,
            ShizukuStage.NOT_RUNNING,
            ShizukuStage.READY,
        )
        val outcome = f.coordinator(shizukuWaitMs = 1_000L, pollMs = 100L).run()
        assertEquals(AutoRootOutcome.Success(softRebootRequested = false), outcome)
        assertEquals(1, f.engineCalls.get())
        assertEquals(4, f.shizukuChecks.get())
        assertTrue(f.notifier.waitingCount >= 1)
        assertEquals(AutoRootText.RU.waitingShizukuText, f.notifier.waitingMessage)
        assertTrue(f.notifier.runningStages.contains(RootStage.IDLE))
        assertTrue(f.notifier.runningStages.contains(RootStage.DEVICE_CHECK))
        assertTrue(f.notifier.runningStages.contains(RootStage.UAF_CHAIN))
        assertTrue(f.notifier.runningStages.contains(RootStage.DONE))
        assertEquals("waiting", f.notifier.events.first())
        val waitingIndex = f.notifier.events.indexOf("waiting")
        val runningIndex = f.notifier.events.indexOfFirst { it.startsWith("running:") }
        val successIndex = f.notifier.events.indexOf("success")
        assertTrue(waitingIndex >= 0 && runningIndex > waitingIndex && successIndex > runningIndex)
    }

    @Test
    fun `Shizuku timeout skips with a notification and records the marker`() = runTest {
        val f = Fixture()
        f.shizukuStages = listOf(ShizukuStage.NOT_RUNNING)
        val outcome = f.coordinator(shizukuWaitMs = 500L, pollMs = 100L).run()
        assertEquals(AutoRootOutcome.SkippedShizuku, outcome)
        assertEquals(0, f.engineCalls.get())
        assertEquals(0, f.softRebootCalls.get())
        assertEquals(1, f.notifier.skippedCount)
        assertEquals(AutoRootText.RU.skippedTitle, f.notifier.skippedTitle)
        assertEquals(AutoRootText.RU.skippedTimeoutText, f.notifier.skippedMessage)
        assertEquals(0, f.notifier.successCount)
        assertEquals(0, f.notifier.failureCount)
        assertEquals("boot-1", f.marker.attemptedBootId())
        assertEquals(AutoRootMarkerStatus.SKIPPED_SHIZUKU, f.marker.lastStatus())
        assertNull(f.session.markedBootId)
    }

    @Test
    fun `Shizuku without permission stops immediately with a clear skipped notification`() = runTest {
        val f = Fixture()
        f.shizukuStages = listOf(ShizukuStage.NO_PERMISSION)
        val outcome = f.coordinator(shizukuWaitMs = 60_000L, pollMs = 100L).run()
        assertEquals(AutoRootOutcome.SkippedShizuku, outcome)
        assertEquals(0, f.engineCalls.get())
        assertEquals(1, f.shizukuChecks.get())
        assertEquals(1, f.notifier.skippedCount)
        assertEquals(AutoRootText.RU.skippedNoPermissionText, f.notifier.skippedMessage)
        assertEquals(AutoRootMarkerStatus.SKIPPED_SHIZUKU, f.marker.lastStatus())
    }

    @Test
    fun `settings disabled while waiting stops quietly without skipped notification`() = runTest {
        val f = Fixture()
        f.shizukuStages = listOf(ShizukuStage.NOT_RUNNING)
        val provider = ShizukuStatusProvider {
            // Flip the toggle off after the first poll.
            f.settings = f.settings.copy(autoRootOnBoot = false)
            f.shizuku.check()
        }
        val coordinator = AutoRootCoordinator(
            settingsProvider = { f.settings },
            rootSessionStore = f.session,
            shizukuStatusProvider = provider,
            deviceInfoProvider = f.device,
            rootEngine = f.engine,
            notifier = f.notifier,
            softReboot = { f.softRebootCalls.incrementAndGet(); true },
            markerStore = f.marker,
            clock = { f.now },
            shizukuWaitMs = 10_000L,
            pollMs = 100L,
            notificationThrottleMs = 0L,
        )
        val outcome = coordinator.run()
        assertEquals(AutoRootOutcome.Disabled, outcome)
        assertEquals(0, f.engineCalls.get())
        assertEquals(0, f.notifier.skippedCount)
        assertEquals(0, f.notifier.successCount)
        assertEquals(0, f.notifier.failureCount)
        assertEquals(1, f.notifier.waitingCount)
        assertEquals(AutoRootMarkerStatus.STARTED, f.marker.lastStatus())
        assertEquals(0, f.softRebootCalls.get())
    }

    // ---------------------------------------------------------------- success / soft reboot

    @Test
    fun `success without softRebootAfterRoot posts success notification and never reboots`() = runTest {
        val f = Fixture()
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.Success(softRebootRequested = false), outcome)
        assertEquals(1, f.engineCalls.get())
        assertEquals("boot-1", f.session.markedBootId)
        assertEquals(1, f.notifier.successCount)
        assertEquals(AutoRootText.RU.successText, f.notifier.successText)
        assertEquals(0, f.softRebootCalls.get())
        assertEquals(0, f.notifier.softRebootingCount)
        assertEquals(AutoRootMarkerStatus.SUCCESS, f.marker.lastStatus())
        assertEquals("boot-1", f.marker.attemptedBootId())
        val snapshot = AutoRootRuntime.snapshot.value
        assertFalse(snapshot.active)
        assertEquals(AutoRootStatus.SUCCESS, snapshot.status)
    }

    @Test
    fun `success with softRebootAfterRoot calls softReboot exactly once and updates notification`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.Success(softRebootRequested = true), outcome)
        assertEquals(1, f.softRebootCalls.get())
        assertEquals(1, f.notifier.softRebootingCount)
        assertEquals(1, f.notifier.successCount)
        assertEquals(AutoRootText.RU.successText, f.notifier.successText)
        assertEquals("boot-1", f.session.markedBootId)
        assertEquals(AutoRootMarkerStatus.SOFT_REBOOT_REQUESTED, f.marker.lastStatus())
        val softIndex = f.notifier.events.indexOf("soft_rebooting")
        val successIndex = f.notifier.events.indexOf("success")
        assertTrue(softIndex >= 0 && successIndex > softIndex)
    }

    @Test
    fun `softReboot returning false still succeeds with a warning text in the final notification`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        f.softRebootBehavior = { false }
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.Success(softRebootRequested = false), outcome)
        assertEquals(1, f.softRebootCalls.get())
        assertEquals(1, f.notifier.softRebootingCount)
        assertEquals(1, f.notifier.successCount)
        assertEquals(AutoRootText.RU.successSoftRebootFailedText, f.notifier.successText)
        assertEquals(0, f.notifier.failureCount)
        assertEquals("boot-1", f.session.markedBootId)
        assertEquals(AutoRootMarkerStatus.SOFT_REBOOT_FAILED, f.marker.lastStatus())
    }

    @Test
    fun `softReboot throwing still succeeds without crashing`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        f.softRebootBehavior = { throw IllegalStateException("su denied") }
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.Success(softRebootRequested = false), outcome)
        assertEquals(1, f.softRebootCalls.get())
        assertEquals(AutoRootText.RU.successSoftRebootFailedText, f.notifier.successText)
        assertEquals(AutoRootMarkerStatus.SOFT_REBOOT_FAILED, f.marker.lastStatus())
    }

    // ---------------------------------------------------------------- failure

    @Test
    fun `failure posts a failure notification records failed marker and never reboots`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        f.engineBehavior = { onEvent ->
            onEvent(RootEvent.Stage(RootStage.DEVICE_CHECK))
            onEvent(RootEvent.Stage(RootStage.UAF_CHAIN))
            onEvent(RootEvent.Stage(RootStage.FAILED, "probe failed"))
            RootRunResult.Failure(
                RootError(RootErrorCode.PROBE_FAILED, "probe failed", RootStage.CALIBRATION, retryable = true),
                bootConsumed = false,
            )
        }
        val outcome = f.coordinator().run()
        assertTrue(outcome is AutoRootOutcome.Failure)
        outcome as AutoRootOutcome.Failure
        assertEquals(RootErrorCode.PROBE_FAILED, outcome.error.code)
        assertFalse(outcome.bootConsumed)
        assertEquals(1, f.notifier.failureCount)
        assertEquals(AutoRootText.RU.failureTitle, f.notifier.failureTitle)
        assertEquals("Ошибка: probe failed", f.notifier.failureMessage)
        assertEquals(0, f.notifier.successCount)
        assertEquals(0, f.softRebootCalls.get())
        assertEquals(0, f.notifier.softRebootingCount)
        assertEquals(AutoRootMarkerStatus.FAILED, f.marker.lastStatus())
        assertNull(f.session.markedBootId)
    }

    @Test
    fun `ALREADY_ROOTED failure from the engine is quiet and marks the session`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        f.engineBehavior = { onEvent ->
            onEvent(RootEvent.Stage(RootStage.DEVICE_CHECK))
            RootRunResult.Failure(
                RootError(RootErrorCode.ALREADY_ROOTED, "Root is already active", RootStage.DEVICE_CHECK),
                bootConsumed = false,
            )
        }
        val outcome = f.coordinator().run()
        assertEquals(AutoRootOutcome.AlreadyRooted, outcome)
        assertEquals("boot-1", f.session.markedBootId)
        assertEquals(0, f.notifier.successCount)
        assertEquals(0, f.notifier.failureCount)
        assertEquals(0, f.notifier.skippedCount)
        assertTrue(f.notifier.cancelCount >= 1)
        assertEquals(0, f.softRebootCalls.get())
        assertEquals(AutoRootMarkerStatus.ALREADY_ROOTED, f.marker.lastStatus())
    }

    @Test
    fun `engine exception becomes UNKNOWN failure with a notification`() = runTest {
        val f = Fixture()
        f.engineBehavior = { throw IllegalStateException("boom") }
        val outcome = f.coordinator().run()
        assertTrue(outcome is AutoRootOutcome.Failure)
        outcome as AutoRootOutcome.Failure
        assertEquals(RootErrorCode.UNKNOWN, outcome.error.code)
        assertTrue(outcome.error.message.contains("boom"))
        assertEquals(1, f.notifier.failureCount)
        assertTrue(f.notifier.failureMessage.orEmpty().contains("boom"))
        assertEquals(0, f.softRebootCalls.get())
        assertEquals(AutoRootMarkerStatus.FAILED, f.marker.lastStatus())
    }

    // ---------------------------------------------------------------- once-per-boot marker

    @Test
    fun `once-per-boot marker prevents a second auto run after a skipped attempt`() = runTest {
        val f = Fixture()
        f.shizukuStages = listOf(ShizukuStage.NO_PERMISSION)
        val first = f.coordinator().run()
        assertEquals(AutoRootOutcome.SkippedShizuku, first)
        val eventsAfterFirst = f.notifier.events.size

        // Even if Shizuku would be ready now, the same boot is already consumed by auto mode.
        f.shizukuStages = listOf(ShizukuStage.READY)
        val second = f.coordinator().run()
        assertEquals(AutoRootOutcome.AlreadyAttempted, second)
        assertEquals(0, f.engineCalls.get())
        assertEquals(eventsAfterFirst, f.notifier.events.size)
        assertEquals(AutoRootMarkerStatus.SKIPPED_SHIZUKU, f.marker.lastStatus())
        assertEquals(0, f.softRebootCalls.get())
    }

    @Test
    fun `second run after auto success is AlreadyRooted because the boot session is marked`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        assertEquals(AutoRootOutcome.Success(softRebootRequested = true), f.coordinator().run())
        val eventsAfterFirst = f.notifier.events.size

        val second = f.coordinator().run()
        assertEquals(AutoRootOutcome.AlreadyRooted, second)
        assertEquals(1, f.engineCalls.get())
        assertEquals(1, f.softRebootCalls.get())
        assertEquals(eventsAfterFirst, f.notifier.events.size)
    }

    @Test
    fun `new boot_id re-arms auto root after a failed attempt`() = runTest {
        val f = Fixture()
        f.shizukuStages = listOf(ShizukuStage.NO_PERMISSION)
        assertEquals(AutoRootOutcome.SkippedShizuku, f.coordinator().run())

        // Cold reboot: new boot_id, marker from the previous boot no longer applies.
        f.session.bootId = "boot-2"
        val coordinator = AutoRootCoordinator(
            settingsProvider = { f.settings },
            rootSessionStore = f.session,
            shizukuStatusProvider = ShizukuStatusProvider { ShizukuState(stage = ShizukuStage.READY) },
            deviceInfoProvider = f.device,
            rootEngine = f.engine,
            notifier = f.notifier,
            softReboot = { f.softRebootCalls.incrementAndGet(); true },
            markerStore = f.marker,
            clock = { f.now },
            shizukuWaitMs = 1_000L,
            pollMs = 50L,
            notificationThrottleMs = 0L,
        )
        val outcome = coordinator.run()
        assertEquals(AutoRootOutcome.Success(softRebootRequested = false), outcome)
        assertEquals(1, f.engineCalls.get())
        assertEquals("boot-2", f.session.markedBootId)
        assertEquals("boot-2", f.marker.attemptedBootId())
        assertEquals(AutoRootMarkerStatus.SUCCESS, f.marker.lastStatus())
    }

    // ---------------------------------------------------------------- cancellation / throttling / text

    @Test
    fun `cancellation while waiting for Shizuku propagates and never runs the engine`() = runTest {
        val f = Fixture()
        f.shizukuStages = listOf(ShizukuStage.NOT_RUNNING)
        val deferred = async { f.coordinator(shizukuWaitMs = 60_000L, pollMs = 100L).run() }
        runCurrent()
        assertTrue(f.notifier.waitingCount >= 1)
        deferred.cancelAndJoin()
        assertTrue(deferred.isCancelled)
        assertEquals(0, f.engineCalls.get())
        assertEquals(0, f.notifier.skippedCount)
        assertEquals(0, f.notifier.successCount)
        assertEquals(0, f.notifier.failureCount)
        assertEquals(0, f.softRebootCalls.get())
        assertEquals(AutoRootMarkerStatus.STARTED, f.marker.lastStatus())
    }

    @Test
    fun `cancellation while the engine runs propagates without result or soft reboot`() = runTest {
        val f = Fixture()
        f.settings = f.settings.copy(softRebootAfterRoot = true)
        f.engineBehavior = { awaitCancellation() }
        val deferred = async { f.coordinator().run() }
        runCurrent()
        assertEquals(1, f.engineCalls.get())
        deferred.cancelAndJoin()
        assertTrue(deferred.isCancelled)
        assertEquals(0, f.notifier.successCount)
        assertEquals(0, f.notifier.failureCount)
        assertEquals(0, f.softRebootCalls.get())
        assertNull(f.session.markedBootId)
        assertEquals(AutoRootMarkerStatus.STARTED, f.marker.lastStatus())
    }

    @Test
    fun `progress-only updates are throttled while stage changes always notify`() = runTest {
        val f = Fixture()
        f.now = 0L
        f.engineBehavior = { onEvent ->
            onEvent(RootEvent.Stage(RootStage.DEVICE_CHECK)) // stage change -> notify (4%)
            onEvent(RootEvent.Progress(0.1f)) // throttled: same stage, 0 ms elapsed
            f.now = 500L
            onEvent(RootEvent.Progress(0.2f)) // 500 ms elapsed -> notify (20%)
            onEvent(RootEvent.Stage(RootStage.CALIBRATION)) // stage change -> notify even at same clock
            onEvent(RootEvent.Stage(RootStage.DONE))
            RootRunResult.Success("uid=0(root)", "0x23bb000000", true)
        }
        val outcome = f.coordinator(throttleMs = 400L).run()
        assertEquals(AutoRootOutcome.Success(softRebootRequested = false), outcome)
        // 10% was dropped by the throttle; stage changes (CALIBRATION, DONE) bypass it.
        assertEquals(
            listOf(RootStage.IDLE, RootStage.DEVICE_CHECK, RootStage.DEVICE_CHECK, RootStage.CALIBRATION, RootStage.DONE),
            f.notifier.runningStages,
        )
        assertEquals(listOf(0, 4, 20, 20, 100), f.notifier.runningPercents)
        assertFalse(f.notifier.runningPercents.contains(10))
    }

    @Test
    fun `text selection follows the app language with zh falling back to English`() {
        assertEquals(AutoRootText.RU, AutoRootText.forLanguage(AppLanguage.RU, Locale.US))
        assertEquals(AutoRootText.EN, AutoRootText.forLanguage(AppLanguage.EN, Locale("ru", "RU")))
        assertEquals(AutoRootText.EN, AutoRootText.forLanguage(AppLanguage.ZH, Locale("ru", "RU")))
        assertEquals(AutoRootText.RU, AutoRootText.forLanguage(AppLanguage.SYSTEM, Locale("ru", "RU")))
        assertEquals(AutoRootText.EN, AutoRootText.forLanguage(AppLanguage.SYSTEM, Locale.US))
        assertEquals("Подготовка…", AutoRootText.RU.stageLabel(RootStage.IDLE))
        assertEquals("UAF chain", AutoRootText.EN.stageLabel(RootStage.UAF_CHAIN))
        assertEquals("Ошибка: x", AutoRootText.RU.failureText("x"))
        assertEquals("Error: x", AutoRootText.EN.failureText("x"))
    }
}
