package com.onetap.root.core.data

import android.content.Context
import java.io.File

/**
 * Remembers in which boot a temporary root session was obtained.
 *
 * Temporary KernelSU root survives Android userspace restart only as long as the kernel does,
 * so `boot_id` is the exact lifetime key: while the same boot is running, an app restart must
 * not "forget" that root was already acquired even if a transient shell probe fails or Shizuku
 * is momentarily unavailable. A cold reboot changes `boot_id` and invalidates the mark.
 */
interface RootSessionStore {
    /** Current kernel boot_id, or null when it cannot be read. */
    fun readBootId(): String?

    /** Records that temporary root is active for [bootId]. */
    fun markRootActive(bootId: String)

    /** Clears the recorded root session. */
    fun clear()

    /** True when root was marked active for this exact [bootId]. */
    fun isMarkedForBoot(bootId: String?): Boolean
}

/** Production store backed by a private SharedPreferences file + procfs boot_id. */
class SharedPreferencesRootSessionStore(context: Context) : RootSessionStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readBootId(): String? = runCatching {
        File(BOOT_ID_PATH).readText().trim().ifEmpty { null }
    }.getOrNull()

    override fun markRootActive(bootId: String) {
        prefs.edit().putString(KEY_ROOT_BOOT_ID, bootId).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY_ROOT_BOOT_ID).apply()
    }

    override fun isMarkedForBoot(bootId: String?): Boolean =
        bootId != null && prefs.getString(KEY_ROOT_BOOT_ID, null) == bootId

    companion object {
        const val PREFS_NAME = "onetap_root_session"
        private const val KEY_ROOT_BOOT_ID = "root_boot_id"
        private const val BOOT_ID_PATH = "/proc/sys/kernel/random/boot_id"
    }
}

/** Test/preview store with explicit boot_id and marked boot_id. */
class InMemoryRootSessionStore(
    var bootId: String? = "boot-0001",
    var markedBootId: String? = null,
) : RootSessionStore {
    override fun readBootId(): String? = bootId

    override fun markRootActive(bootId: String) {
        markedBootId = bootId
    }

    override fun clear() {
        markedBootId = null
    }

    override fun isMarkedForBoot(bootId: String?): Boolean =
        bootId != null && markedBootId == bootId
}
