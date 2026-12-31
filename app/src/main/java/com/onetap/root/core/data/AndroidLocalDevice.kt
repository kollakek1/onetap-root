package com.onetap.root.core.data

import android.os.Build
import android.system.Os
import java.io.File

/**
 * Reads the device snapshot available to an ordinary sandboxed app (no Shizuku, no root).
 *
 * - Model/Android/build/fingerprint come from [Build].
 * - Kernel release comes from `Os.uname().release` (the same value as `uname -r`).
 * - Market name tries the vivo property `ro.vivo.market.name` via reflection and falls back to
 *   a small known-device table (the target iQOO Neo10 reports `PD2425` / `V2425A`).
 * - SELinux state is read from `/sys/fs/selinux/enforce` when the app is allowed to; otherwise
 *   it stays unknown (`null`) and is filled in later through Shizuku.
 *
 * Every step is best-effort and must never throw: a partially filled snapshot is still far
 * better than "device not detected".
 */
object AndroidLocalDevice {

    fun snapshot(): LocalDeviceSnapshot {
        val model = safeString { Build.MODEL }
        val device = safeString { Build.DEVICE }
        val market = marketName(model, device)
        return LocalDeviceSnapshot(
            manufacturer = safeString { Build.MANUFACTURER },
            model = model,
            device = device,
            androidRelease = safeString { Build.VERSION.RELEASE },
            sdk = runCatching { Build.VERSION.SDK_INT }.getOrDefault(0),
            kernelRelease = safeString { Os.uname().release },
            buildFingerprint = safeString { Build.FINGERPRINT },
            buildDisplay = safeString { Build.DISPLAY },
            marketName = market,
            selinuxEnforcing = readSelinuxEnforcing(),
        )
    }

    private fun marketName(model: String, device: String): String {
        val prop = runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            clazz.getMethod("get", String::class.java).invoke(null, "ro.vivo.market.name") as? String
        }.getOrNull().orEmpty().trim()
        if (prop.isNotEmpty()) return prop

        val key = "$model $device".uppercase()
        return when {
            key.contains("PD2425") || key.contains("V2425A") -> "iQOO Neo10"
            else -> ""
        }
    }

    private fun readSelinuxEnforcing(): Boolean? = runCatching {
        when (File("/sys/fs/selinux/enforce").readText().trim()) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }.getOrNull()

    private inline fun safeString(block: () -> String?): String =
        runCatching { block().orEmpty().trim() }.getOrDefault("")
}
