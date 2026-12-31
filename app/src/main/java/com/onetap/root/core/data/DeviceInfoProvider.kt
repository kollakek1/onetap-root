package com.onetap.root.core.data

import com.onetap.root.core.model.DeviceInfo
import com.onetap.root.core.shell.ShellExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Loads the device snapshot shown by the UI and used by the engine's device check. */
interface DeviceInfoProvider {
    suspend fun load(): DeviceInfo
}

/**
 * Production [DeviceInfoProvider]: reads properties, `uname -r`, `getenforce` and
 * `su -c id` through the [ShellExecutor] (uid 2000 via Shizuku).
 *
 * Never throws for transient shell failures: missing values degrade to empty strings /
 * false flags. Cancellation propagates.
 */
class ShellDeviceInfoProvider(
    private val shell: ShellExecutor,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DeviceInfoProvider {

    override suspend fun load(): DeviceInfo = withContext(ioDispatcher) {
        val props = safe(emptyMap()) { shell.readDeviceProps() }
        val kernel = safe("") {
            val r = shell.exec("uname -r", SHORT_TIMEOUT_MS)
            if (r.isSuccess) r.output else ""
        }.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val enforce = safe("") {
            val r = shell.exec("getenforce", SHORT_TIMEOUT_MS)
            if (r.isSuccess) r.output else ""
        }.trim()
        val selinux = when {
            enforce.equals("Enforcing", ignoreCase = true) -> true
            enforce.equals("Permissive", ignoreCase = true) || enforce.equals("Disabled", ignoreCase = true) -> false
            else -> safe("") { shell.readFile("/sys/fs/selinux/enforce", 8) }.trim() == "1"
        }
        val root = safe(false) { shell.isRootActive() }

        DeviceInfo(
            manufacturer = props["ro.product.manufacturer"].orEmpty(),
            model = props["ro.product.model"].orEmpty(),
            device = props["ro.product.device"].orEmpty(),
            androidRelease = props["ro.build.version.release"].orEmpty(),
            sdk = props["ro.build.version.sdk"]?.toIntOrNull() ?: 0,
            kernelRelease = kernel,
            buildFingerprint = props["ro.build.fingerprint"].orEmpty(),
            selinuxEnforcing = selinux,
            rootActive = root,
            marketName = props["ro.vivo.market.name"].orEmpty(),
            buildDisplay = props["ro.build.display.id"].orEmpty(),
        )
    }

    private suspend fun <T> safe(fallback: T, block: suspend () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            fallback
        }

    companion object {
        private const val SHORT_TIMEOUT_MS = 6_000L
    }
}

/** Test/preview [DeviceInfoProvider] returning a fixed snapshot. */
class FakeDeviceInfoProvider(
    var info: DeviceInfo = DeviceInfo(
        manufacturer = "vivo",
        model = "V2425A",
        device = "PD2425",
        androidRelease = "17",
        sdk = 37,
        kernelRelease = "6.1.172-android14-11-maybe-dirty",
        buildFingerprint = "vivo/PD2425/PD2425:17/TP1A.261005.001/17.2.15.3:user/release-keys",
        selinuxEnforcing = true,
        rootActive = false,
        marketName = "iQOO Neo10",
        buildDisplay = "PD2425_A_17.2.15.3.W10",
    ),
    var error: Throwable? = null,
) : DeviceInfoProvider {
    override suspend fun load(): DeviceInfo {
        error?.let { throw it }
        return info
    }
}
