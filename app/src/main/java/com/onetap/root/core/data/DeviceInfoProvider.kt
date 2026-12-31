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
    /** Facts readable in the app sandbox without Shizuku; overlaid by shell values when present. */
    private val local: LocalDeviceSnapshot? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DeviceInfoProvider {

    override suspend fun load(): DeviceInfo = withContext(ioDispatcher) {
        val base = local
        val props = safe(emptyMap()) { shell.readDeviceProps() }
        val kernelShell = safe("") {
            val r = shell.exec("uname -r", SHORT_TIMEOUT_MS)
            if (r.isSuccess) r.output else ""
        }.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val kernel = pick(kernelShell, base?.kernelRelease.orEmpty())
        val enforce = safe("") {
            val r = shell.exec("getenforce", SHORT_TIMEOUT_MS)
            if (r.isSuccess) r.output else ""
        }.trim()
        val selinuxShell: Boolean? = when {
            enforce.equals("Enforcing", ignoreCase = true) -> true
            enforce.equals("Permissive", ignoreCase = true) || enforce.equals("Disabled", ignoreCase = true) -> false
            else -> when (safe("") { shell.readFile("/sys/fs/selinux/enforce", 8) }.trim()) {
                "1" -> true
                "0" -> false
                else -> null
            }
        }
        val selinux = selinuxShell ?: base?.selinuxEnforcing
        val root = safe(false) { shell.isRootActive() }

        DeviceInfo(
            manufacturer = pick(props["ro.product.manufacturer"].orEmpty(), base?.manufacturer.orEmpty()),
            model = pick(props["ro.product.model"].orEmpty(), base?.model.orEmpty()),
            device = pick(props["ro.product.device"].orEmpty(), base?.device.orEmpty()),
            androidRelease = pick(props["ro.build.version.release"].orEmpty(), base?.androidRelease.orEmpty()),
            sdk = props["ro.build.version.sdk"]?.toIntOrNull() ?: base?.sdk ?: 0,
            kernelRelease = kernel,
            buildFingerprint = pick(props["ro.build.fingerprint"].orEmpty(), base?.buildFingerprint.orEmpty()),
            selinuxEnforcing = selinux ?: false,
            rootActive = root,
            marketName = pick(props["ro.vivo.market.name"].orEmpty(), base?.marketName.orEmpty()),
            buildDisplay = pick(props["ro.build.display.id"].orEmpty(), base?.buildDisplay.orEmpty()),
            selinuxKnown = selinux != null,
        )
    }

    private fun pick(primary: String, fallback: String): String =
        primary.trim().ifEmpty { fallback.trim() }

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
