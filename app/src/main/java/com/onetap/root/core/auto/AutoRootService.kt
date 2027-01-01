package com.onetap.root.core.auto

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.onetap.root.core.RootCore
import com.onetap.root.core.data.SharedPreferencesSettingsStore
import com.onetap.root.core.model.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground service (`specialUse`) that runs the auto-root flow after boot.
 *
 * Lifecycle:
 * - `onStartCommand` calls `startForeground()` immediately with the "Подготовка…" notification,
 *   then runs [AutoRootCoordinator] on a `SupervisorJob + Dispatchers.IO` scope.
 * - Duplicate starts while the job is active are ignored.
 * - Disabled setting, already-rooted / already-attempted boots finish quietly: the short-lived
 *   foreground notification is removed and the service stops without any final notification.
 * - `START_NOT_STICKY`: the system never restarts the service on its own; the boot marker and
 *   root session store make repeated starts harmless.
 * - [AutoRootRuntime] holds the process-wide gate while the job runs, so `RootViewModel.startRoot`
 *   cannot launch a second engine concurrently.
 */
class AutoRootService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var notifier: AndroidAutoRootNotifier? = null
    private val gateHeld = AtomicBoolean(false)

    @Volatile
    private var latestStartId: Int = 0

    override fun onCreate() {
        super.onCreate()
        notifier = AndroidAutoRootNotifier(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val notifier = notifier ?: AndroidAutoRootNotifier(this).also { notifier = it }
        val settings = runCatching {
            SharedPreferencesSettingsStore(applicationContext).load()
        }.getOrDefault(AppSettings())
        val texts = AutoRootText.forLanguage(settings.language)

        // Always satisfy the startForeground() 5-second contract first.
        runCatching {
            startAsForeground(notifier.buildPreparingNotification(texts))
        }

        if (job?.isActive == true) {
            // A run is already in progress: ignore duplicate starts (repeated broadcasts etc.).
            return START_NOT_STICKY
        }
        if (!settings.autoRootOnBoot) {
            finishQuietly(notifier)
            return START_NOT_STICKY
        }
        if (!AutoRootRuntime.tryBegin()) {
            // Another auto-root run is already active in this process.
            finishQuietly(notifier)
            return START_NOT_STICKY
        }
        gateHeld.set(true)

        job = scope.launch {
            var cancelled = false
            try {
                val deps = RootCore.createAutoRootDependencies(applicationContext)
                val coordinator = AutoRootCoordinator(
                    settingsProvider = { deps.settingsStore.load() },
                    rootSessionStore = deps.rootSessionStore,
                    shizukuStatusProvider = deps.shizukuStatusProvider,
                    deviceInfoProvider = deps.deviceInfoProvider,
                    rootEngine = deps.rootEngine,
                    notifier = notifier,
                    softReboot = deps.softReboot,
                    markerStore = deps.markerStore,
                    clock = deps.clock,
                )
                val outcome = coordinator.run()
                // Final notifications for success/failure/skipped are posted by the coordinator
                // under RESULT_NOTIFICATION_ID; quiet outcomes leave no notification behind.
                if (outcome is AutoRootOutcome.Disabled ||
                    outcome is AutoRootOutcome.AlreadyRooted ||
                    outcome is AutoRootOutcome.AlreadyAttempted
                ) {
                    notifier.cancel()
                }
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } catch (t: Throwable) {
                val errorSettings = runCatching {
                    SharedPreferencesSettingsStore(applicationContext).load()
                }.getOrDefault(AppSettings())
                val errorTexts = AutoRootText.forLanguage(errorSettings.language)
                runCatching {
                    notifier.showFailure(
                        errorTexts,
                        errorTexts.failureTitle,
                        errorTexts.failureText(t.message ?: t.javaClass.simpleName),
                    )
                }
            } finally {
                releaseGate()
                if (cancelled) runCatching { notifier.cancel() }
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf(latestStartId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseGate()
        scope.cancel()
        job = null
        super.onDestroy()
    }

    /**
     * Android 14+ requires an explicit foreground service type for the running service; on
     * Android 15 (targetSdk 35) the manifest type can no longer be assumed for two-arg calls.
     * `specialUse` is allowed from a BOOT_COMPLETED receiver (unlike dataSync/camera/etc.).
     */
    private fun startAsForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                AndroidAutoRootNotifier.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(AndroidAutoRootNotifier.NOTIFICATION_ID, notification)
        }
    }

    /** Removes the short-lived foreground notification and stops without a result notification. */
    private fun finishQuietly(notifier: AndroidAutoRootNotifier) {
        runCatching { notifier.cancel() }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(latestStartId)
    }

    private fun releaseGate() {
        if (gateHeld.compareAndSet(true, false)) {
            AutoRootRuntime.end()
        }
    }
}
