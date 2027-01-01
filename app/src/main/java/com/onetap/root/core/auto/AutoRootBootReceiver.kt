package com.onetap.root.core.auto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.onetap.root.core.data.SharedPreferencesSettingsStore
import com.onetap.root.core.model.AppSettings

/**
 * Starts [AutoRootService] after a cold boot when "Auto root after reboot" is enabled.
 *
 * `android:exported="false"` in the manifest is intentional: the protected system broadcast
 * `BOOT_COMPLETED` is still delivered to non-exported manifest receivers by the system, while
 * other apps cannot spoof it. If a userspace soft reboot (`ksud soft-reboot`) delivers
 * BOOT_COMPLETED again, the root session marker for the unchanged boot_id makes the service
 * exit quietly as AlreadyRooted — no second exploit and no reboot loop.
 */
class AutoRootBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val appContext = context.applicationContext
        val settings = runCatching {
            SharedPreferencesSettingsStore(appContext).load()
        }.getOrDefault(AppSettings())
        if (!settings.autoRootOnBoot) return
        runCatching {
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, AutoRootService::class.java),
            )
        }
    }
}
