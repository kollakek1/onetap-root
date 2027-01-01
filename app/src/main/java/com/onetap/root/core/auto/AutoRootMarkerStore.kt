package com.onetap.root.core.auto

import android.content.Context

/** Status values stored next to the boot_id marker (diagnostics + tests). */
object AutoRootMarkerStatus {
    const val STARTED = "started"
    const val SKIPPED_SHIZUKU = "skipped_shizuku"
    const val SUCCESS = "success"
    const val FAILED = "failed"
    const val ALREADY_ROOTED = "already_rooted"
    const val SOFT_REBOOT_REQUESTED = "soft_reboot_requested"
    const val SOFT_REBOOT_FAILED = "soft_reboot_failed"
}

/**
 * Once-per-boot marker for auto mode. The boot_id is written before the exploit starts so a
 * duplicate BOOT_COMPLETED / service restart cannot run the pipeline twice in one boot; a cold
 * reboot changes boot_id and automatically re-arms auto root.
 */
interface AutoRootMarkerStore {
    /** boot_id consumed by auto mode, or null when auto mode has not run in this prefs lifetime. */
    fun attemptedBootId(): String?

    /** Last recorded status for diagnostics. */
    fun lastStatus(): String?

    /** Records [bootId] as consumed with [status]. */
    fun mark(bootId: String, status: String)

    /** Clears the marker (tests / manual reset). */
    fun clear()
}

/** SharedPreferences-backed marker store: prefs file `onetap_auto_root` with boot_id + status. */
class SharedPreferencesAutoRootMarkerStore(context: Context) : AutoRootMarkerStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun attemptedBootId(): String? = prefs.getString(KEY_BOOT_ID, null)

    override fun lastStatus(): String? = prefs.getString(KEY_STATUS, null)

    override fun mark(bootId: String, status: String) {
        prefs.edit()
            .putString(KEY_BOOT_ID, bootId)
            .putString(KEY_STATUS, status)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS_NAME = "onetap_auto_root"
        const val KEY_BOOT_ID = "boot_id"
        const val KEY_STATUS = "status"
    }
}
