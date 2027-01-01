package com.onetap.root.core.auto

import com.onetap.root.core.data.DeviceInfoProvider
import com.onetap.root.core.data.RootSessionStore
import com.onetap.root.core.data.ShizukuStatusProvider
import com.onetap.root.core.engine.RootEngine
import com.onetap.root.core.engine.RootEvent
import com.onetap.root.core.engine.RootRunResult
import com.onetap.root.core.model.AppSettings
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.RootSteps
import com.onetap.root.core.model.ShizukuStage
import com.onetap.root.core.model.ShizukuState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt

/** Terminal outcome of one [AutoRootCoordinator.run] invocation. */
sealed interface AutoRootOutcome {
    /** Auto root is disabled in settings (or was disabled while waiting): nothing to do. */
    data object Disabled : AutoRootOutcome

    /** Root is already active / marked for this boot (or the engine reported ALREADY_ROOTED). */
    data object AlreadyRooted : AutoRootOutcome

    /** Auto mode already consumed this boot_id: never run twice per boot. */
    data object AlreadyAttempted : AutoRootOutcome

    /** Shizuku did not become ready (timeout / missing permission / unsupported / disabled). */
    data object SkippedShizuku : AutoRootOutcome

    /** Root obtained. [softRebootRequested] is true when a clean userspace soft reboot was issued. */
    data class Success(val softRebootRequested: Boolean) : AutoRootOutcome

    /** Exploit pipeline failed; never auto-retried and never followed by a soft reboot. */
    data class Failure(val error: RootError, val bootConsumed: Boolean) : AutoRootOutcome
}

/**
 * Notification sink of the auto-root flow. Implemented by [AndroidAutoRootNotifier] on device
 * and by recording fakes in unit tests; the coordinator itself never touches Android APIs.
 */
interface AutoRootNotifier {
    /** Ongoing notification while polling Shizuku (`Ожидание Shizuku…`). */
    fun showWaitingForShizuku(strings: AutoRootStrings, message: String)

    /** Ongoing progress notification with title `Получение Root…`, stage label and percent. */
    fun showRunning(strings: AutoRootStrings, stage: RootStage, stageLabel: String, percent: Int)

    /** Ongoing notification while the clean soft reboot is being requested. */
    fun showSoftRebooting(strings: AutoRootStrings)

    /** Final (dismissible) success notification; [text] notes whether soft reboot failed. */
    fun showSuccess(strings: AutoRootStrings, text: String)

    /** Final failure notification. */
    fun showFailure(strings: AutoRootStrings, title: String, message: String)

    /** Final "skipped" notification (Shizuku timeout / no permission / unsupported). */
    fun showSkipped(strings: AutoRootStrings, title: String, message: String)

    /** Removes any notification posted by this flow. */
    fun cancel()
}

/**
 * Orchestrates the automatic root-after-boot flow. Pure Kotlin (no Android imports) so the whole
 * decision tree is unit-testable with fakes.
 *
 * Flow:
 * 1. Settings disabled → [AutoRootOutcome.Disabled] quietly.
 * 2. Root already marked for this boot_id / device already rooted → [AutoRootOutcome.AlreadyRooted].
 *    A soft reboot keeps boot_id, so a BOOT_COMPLETED delivered after it stops right here:
 *    no second exploit, no second soft reboot → no reboot loop.
 * 3. Once-per-boot marker: boot_id is recorded as consumed BEFORE any exploit work; duplicates
 *    return [AutoRootOutcome.AlreadyAttempted] quietly.
 * 4. Poll Shizuku until READY (bounded by [shizukuWaitMs]); NO_PERMISSION / UNSUPPORTED / timeout
 *    end in a "skipped" notification. Disabling the setting while waiting stops quietly.
 * 5. Run the real [RootEngine], mirroring stage/progress into throttled ongoing notifications and
 *    [AutoRootRuntime].
 * 6. Success: mark the boot root-active; optionally request one clean soft reboot.
 * 7. Failure: final failure notification; never retry, never soft reboot. ALREADY_ROOTED from the
 *    engine is treated as quiet success.
 */
class AutoRootCoordinator(
    private val settingsProvider: () -> AppSettings,
    private val rootSessionStore: RootSessionStore,
    private val shizukuStatusProvider: ShizukuStatusProvider,
    private val deviceInfoProvider: DeviceInfoProvider,
    private val rootEngine: RootEngine,
    private val notifier: AutoRootNotifier,
    private val softReboot: suspend () -> Boolean,
    private val markerStore: AutoRootMarkerStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val shizukuWaitMs: Long = DEFAULT_SHIZUKU_WAIT_MS,
    private val pollMs: Long = DEFAULT_POLL_MS,
    private val notificationThrottleMs: Long = DEFAULT_NOTIFICATION_THROTTLE_MS,
) {

    /** Runs the full auto-root flow. Never throws except for coroutine cancellation. */
    suspend fun run(): AutoRootOutcome {
        val strings = AutoRootText.forLanguage(safeLoadSettings().language)
        var bootId: String? = null
        try {
            val settings = safeLoadSettings()
            if (!settings.autoRootOnBoot) {
                publishIdle()
                return AutoRootOutcome.Disabled
            }

            // ---- already rooted in this boot? (soft reboot keeps boot_id → no loop)
            bootId = rootSessionStore.readBootId()
            if (rootSessionStore.isMarkedForBoot(bootId)) {
                publishFinal(AutoRootStatus.ALREADY_ROOTED)
                return AutoRootOutcome.AlreadyRooted
            }
            if (isRootActiveOnDevice()) {
                if (bootId != null) rootSessionStore.markRootActive(bootId)
                publishFinal(AutoRootStatus.ALREADY_ROOTED)
                return AutoRootOutcome.AlreadyRooted
            }

            // ---- once-per-boot guard, claimed before any exploit work
            if (bootId != null && markerStore.attemptedBootId() == bootId) {
                publishIdle()
                return AutoRootOutcome.AlreadyAttempted
            }
            if (bootId != null) markerStore.mark(bootId, AutoRootMarkerStatus.STARTED)

            // ---- wait for Shizuku
            val waitOutcome = waitForShizuku(bootId, strings)
            if (waitOutcome != null) return waitOutcome

            // ---- run the pipeline
            AutoRootRuntime.publish(
                AutoRootSnapshot(active = true, status = AutoRootStatus.RUNNING, stage = RootStage.IDLE, progress = 0f),
            )
            var stage = RootStage.IDLE
            var progress = 0f
            var lastNotifyAt = clock()
            var lastNotifiedStage = stage
            var lastNotifiedPercent = 0
            notifier.showRunning(strings, stage, strings.stageLabel(stage), 0)

            val result = try {
                rootEngine.run { event ->
                    when (event) {
                        is RootEvent.Stage -> {
                            if (event.stage.isPipelineStep || event.stage == RootStage.DONE) {
                                stage = event.stage
                                val base = RootSteps.progressFor(stage)
                                if (base != null && base > progress) progress = base
                            }
                        }
                        is RootEvent.Progress -> {
                            val fraction = event.fraction.coerceIn(0f, 1f)
                            if (fraction > progress) progress = fraction
                        }
                        is RootEvent.Log, is RootEvent.Slide, RootEvent.BootConsumed -> Unit
                    }
                    val percent = (progress.coerceIn(0f, 1f) * 100f).roundToInt()
                    val now = clock()
                    val stageChanged = stage != lastNotifiedStage
                    val percentChanged = percent != lastNotifiedPercent
                    // Stage changes always update the notification; progress-only changes are
                    // throttled to one update per notificationThrottleMs.
                    if (stageChanged || (percentChanged && now - lastNotifyAt >= notificationThrottleMs)) {
                        notifier.showRunning(strings, stage, strings.stageLabel(stage), percent)
                        lastNotifyAt = now
                        lastNotifiedStage = stage
                        lastNotifiedPercent = percent
                    }
                    AutoRootRuntime.publish(
                        AutoRootSnapshot(
                            active = true,
                            status = AutoRootStatus.RUNNING,
                            stage = stage,
                            progress = progress,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                RootRunResult.Failure(
                    error = RootError(
                        code = RootErrorCode.UNKNOWN,
                        message = "Unexpected auto-root failure: ${t.javaClass.simpleName}: ${t.message.orEmpty()}",
                        stage = RootStage.IDLE,
                        retryable = false,
                    ),
                    bootConsumed = false,
                )
            }

            return when (result) {
                is RootRunResult.Success -> handleSuccess(result, bootId, strings)
                is RootRunResult.Failure -> handleFailure(result, bootId, strings)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            val message = "Unexpected auto-root failure: ${t.javaClass.simpleName}: ${t.message.orEmpty()}".trim()
            if (bootId != null) runCatching { markerStore.mark(bootId, AutoRootMarkerStatus.FAILED) }
            runCatching { notifier.showFailure(strings, strings.failureTitle, strings.failureText(message)) }
            publishFinal(AutoRootStatus.FAILURE)
            return AutoRootOutcome.Failure(
                error = RootError(RootErrorCode.UNKNOWN, message, RootStage.IDLE, retryable = false),
                bootConsumed = false,
            )
        }
    }

    // ---------------------------------------------------------------- steps

    /** Polls Shizuku until READY. Returns null to continue, or the terminal outcome. */
    private suspend fun waitForShizuku(bootId: String?, strings: AutoRootStrings): AutoRootOutcome? {
        AutoRootRuntime.publish(
            AutoRootSnapshot(active = true, status = AutoRootStatus.WAITING_SHIZUKU, progress = 0f),
        )
        var waited = 0L
        var lastNotifyAt = Long.MIN_VALUE
        var notified = false
        while (true) {
            currentCoroutineContext().ensureActive()
            // Disabling auto root while the service is waiting stops quietly.
            if (!safeLoadSettings().autoRootOnBoot) {
                publishIdle()
                return AutoRootOutcome.Disabled
            }
            val status = try {
                shizukuStatusProvider.check()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                ShizukuState(stage = ShizukuStage.UNKNOWN)
            }
            when (status.stage) {
                ShizukuStage.READY -> return null
                ShizukuStage.NO_PERMISSION ->
                    return skipShizuku(bootId, strings, strings.skippedNoPermissionText)
                ShizukuStage.UNSUPPORTED ->
                    return skipShizuku(bootId, strings, strings.skippedUnsupportedText)
                ShizukuStage.UNKNOWN, ShizukuStage.CHECKING, ShizukuStage.NOT_INSTALLED,
                ShizukuStage.NOT_RUNNING,
                -> {
                    val now = clock()
                    if (!notified || now - lastNotifyAt >= notificationThrottleMs) {
                        notifier.showWaitingForShizuku(strings, strings.waitingShizukuText)
                        lastNotifyAt = now
                        notified = true
                    }
                }
            }
            if (waited >= shizukuWaitMs) {
                return skipShizuku(bootId, strings, strings.skippedTimeoutText)
            }
            val step = pollMs.coerceAtMost((shizukuWaitMs - waited).coerceAtLeast(1L))
            delay(step)
            waited += step
        }
    }

    private fun skipShizuku(bootId: String?, strings: AutoRootStrings, message: String): AutoRootOutcome {
        if (bootId != null) markerStore.mark(bootId, AutoRootMarkerStatus.SKIPPED_SHIZUKU)
        notifier.showSkipped(strings, strings.skippedTitle, message)
        publishFinal(AutoRootStatus.SKIPPED)
        return AutoRootOutcome.SkippedShizuku
    }

    private suspend fun handleSuccess(
        result: RootRunResult.Success,
        bootId: String?,
        strings: AutoRootStrings,
    ): AutoRootOutcome {
        if (bootId != null) {
            // Mark the session before any soft reboot: boot_id survives a userspace soft reboot,
            // so a BOOT_COMPLETED delivered afterwards exits quietly as AlreadyRooted.
            rootSessionStore.markRootActive(bootId)
            markerStore.mark(bootId, AutoRootMarkerStatus.SUCCESS)
        }
        val softRebootWanted = safeLoadSettings().softRebootAfterRoot
        if (!softRebootWanted) {
            notifier.showSuccess(strings, strings.successText)
            publishFinal(AutoRootStatus.SUCCESS, progress = 1f)
            return AutoRootOutcome.Success(softRebootRequested = false)
        }

        AutoRootRuntime.publish(
            AutoRootSnapshot(
                active = true,
                status = AutoRootStatus.SOFT_REBOOTING,
                stage = RootStage.DONE,
                progress = 1f,
            ),
        )
        notifier.showSoftRebooting(strings)
        val requested = try {
            softReboot()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
        if (bootId != null) {
            markerStore.mark(
                bootId,
                if (requested) AutoRootMarkerStatus.SOFT_REBOOT_REQUESTED else AutoRootMarkerStatus.SOFT_REBOOT_FAILED,
            )
        }
        notifier.showSuccess(
            strings,
            if (requested) strings.successText else strings.successSoftRebootFailedText,
        )
        publishFinal(AutoRootStatus.SUCCESS, progress = 1f)
        return AutoRootOutcome.Success(softRebootRequested = requested)
    }

    private fun handleFailure(
        result: RootRunResult.Failure,
        bootId: String?,
        strings: AutoRootStrings,
    ): AutoRootOutcome {
        val error = result.error
        if (error.code == RootErrorCode.ALREADY_ROOTED) {
            // Root appeared between our probe and the engine check: quiet success, no notification.
            if (bootId != null) {
                rootSessionStore.markRootActive(bootId)
                markerStore.mark(bootId, AutoRootMarkerStatus.ALREADY_ROOTED)
            }
            notifier.cancel()
            publishFinal(AutoRootStatus.ALREADY_ROOTED)
            return AutoRootOutcome.AlreadyRooted
        }
        if (bootId != null) markerStore.mark(bootId, AutoRootMarkerStatus.FAILED)
        val detail = error.message.ifBlank { error.code.name }
        notifier.showFailure(strings, strings.failureTitle, strings.failureText(detail))
        publishFinal(AutoRootStatus.FAILURE)
        return AutoRootOutcome.Failure(error, result.bootConsumed)
    }

    // ---------------------------------------------------------------- helpers

    private fun safeLoadSettings(): AppSettings = try {
        settingsProvider()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        AppSettings()
    }

    private suspend fun isRootActiveOnDevice(): Boolean = try {
        deviceInfoProvider.load().rootActive
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        false
    }

    private fun publishFinal(status: AutoRootStatus, progress: Float = 0f) {
        AutoRootRuntime.publish(AutoRootSnapshot(active = false, status = status, progress = progress))
    }

    private fun publishIdle() {
        AutoRootRuntime.publish(AutoRootSnapshot())
    }

    companion object {
        const val DEFAULT_SHIZUKU_WAIT_MS = 10 * 60_000L
        const val DEFAULT_POLL_MS = 3_000L
        const val DEFAULT_NOTIFICATION_THROTTLE_MS = 400L
    }
}
