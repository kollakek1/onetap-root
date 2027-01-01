package com.onetap.root.core.auto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.onetap.root.MainActivity
import com.onetap.root.R
import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.RootStage

/**
 * Android implementation of [AutoRootNotifier] for the auto-root foreground service.
 *
 * - One low-importance channel (`onetap_auto_root`: no sound, no vibration, no badge).
 * - Ongoing progress notifications use [NOTIFICATION_ID] — the same id passed to
 *   `startForeground()` in [AutoRootService] — so `notify()` updates the foreground notification
 *   in place.
 * - Final results (success / failure / skipped) use a separate [RESULT_NOTIFICATION_ID]:
 *   stopping the foreground service removes its own notification, and a separate id keeps the
 *   final result visible in the shade until the user taps or dismisses it.
 * - Tapping any notification opens [MainActivity].
 * - `notify()` failures (e.g. POST_NOTIFICATIONS not granted on Android 13+) are swallowed: the
 *   foreground service still runs and progresses, only the shade notification is hidden.
 */
class AndroidAutoRootNotifier(context: Context) : AutoRootNotifier {

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureChannel()
    }

    private fun ensureChannel() {
        val texts = AutoRootText.forLanguage(AppLanguage.SYSTEM)
        val channel = NotificationChannel(
            CHANNEL_ID,
            texts.channelName,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = texts.channelDescription
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        runCatching { manager.createNotificationChannel(channel) }
    }

    /** "Подготовка…" notification handed to `startForeground()` within the 5 s contract. */
    fun buildPreparingNotification(texts: AutoRootStrings): Notification =
        baseBuilder(texts.appName, texts.preparing)
            .setOngoing(true)
            .setAutoCancel(false)
            .build()

    override fun showWaitingForShizuku(strings: AutoRootStrings, message: String) {
        post(
            NOTIFICATION_ID,
            baseBuilder(strings.waitingShizukuTitle, message)
                .setOngoing(true)
                .setAutoCancel(false)
                .build(),
        )
    }

    override fun showRunning(strings: AutoRootStrings, stage: RootStage, stageLabel: String, percent: Int) {
        val pct = percent.coerceIn(0, 100)
        val label = stageLabel.ifBlank { strings.stageLabel(stage) }
        post(
            NOTIFICATION_ID,
            // Plain (non-BigText) layout so the progress bar stays visible in the shade.
            baseBuilder(strings.runningTitle, "$label · $pct%", bigText = false)
                .setOngoing(true)
                .setAutoCancel(false)
                .setProgress(100, pct, false)
                .build(),
        )
    }

    override fun showSoftRebooting(strings: AutoRootStrings) {
        post(
            NOTIFICATION_ID,
            baseBuilder(strings.softRebootingTitle, strings.softRebootingText)
                .setOngoing(true)
                .setAutoCancel(false)
                .build(),
        )
    }

    override fun showSuccess(strings: AutoRootStrings, text: String) {
        postResult(baseBuilder(strings.successTitle, text))
    }

    override fun showFailure(strings: AutoRootStrings, title: String, message: String) {
        postResult(baseBuilder(title, message))
    }

    override fun showSkipped(strings: AutoRootStrings, title: String, message: String) {
        postResult(baseBuilder(title, message))
    }

    override fun cancel() {
        runCatching { manager.cancel(NOTIFICATION_ID) }
        runCatching { manager.cancel(RESULT_NOTIFICATION_ID) }
    }

    // ---------------------------------------------------------------- internals

    private fun baseBuilder(
        title: String,
        text: String,
        bigText: Boolean = true,
    ): Notification.Builder {
        val builder = Notification.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_root)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent())
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (bigText) {
            builder.setStyle(Notification.BigTextStyle().bigText(text))
        }
        return builder
    }

    private fun postResult(builder: Notification.Builder) {
        val notification = builder
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
        // The progress notification lives under NOTIFICATION_ID (owned by the FGS); drop it as
        // soon as the final result is shown. The service stop right after removes it anyway.
        runCatching { manager.cancel(NOTIFICATION_ID) }
        post(RESULT_NOTIFICATION_ID, notification)
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun post(id: Int, notification: Notification) {
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS missing on Android 13+: the FGS still runs, the shade stays empty.
        } catch (_: RuntimeException) {
            // Never let notification plumbing break the auto-root pipeline.
        }
    }

    companion object {
        const val CHANNEL_ID = "onetap_auto_root"

        /** Ongoing progress notification (also the foreground-service notification id). */
        const val NOTIFICATION_ID = 1001

        /** Final dismissible result notification, kept after the service stops. */
        const val RESULT_NOTIFICATION_ID = 1002
    }
}
