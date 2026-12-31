package com.onetap.root.core.data

import android.content.Context
import android.content.pm.PackageManager
import com.onetap.root.core.model.ShizukuStage
import com.onetap.root.core.model.ShizukuState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/** Produces the current Shizuku readiness snapshot. */
fun interface ShizukuStatusProvider {
    suspend fun check(): ShizukuState
}

/** Test/preview provider that reports Shizuku as fully ready. */
object ReadyShizukuStatusProvider : ShizukuStatusProvider {
    override suspend fun check(): ShizukuState = ShizukuState(
        stage = ShizukuStage.READY,
        installed = true,
        binderAlive = true,
        permissionGranted = true,
        version = 13,
        checkedAtMillis = System.currentTimeMillis(),
    )
}

/**
 * Production [ShizukuStatusProvider]: checks the installed Shizuku package, binder liveness,
 * API version and this app's runtime permission. Never throws.
 */
class AndroidShizukuStatusProvider(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ShizukuStatusProvider {

    override suspend fun check(): ShizukuState = withContext(ioDispatcher) {
        val appContext = context.applicationContext
        val installed = runCatching {
            appContext.packageManager.getApplicationInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)

        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val preV11 = runCatching { binderAlive && Shizuku.isPreV11() }.getOrDefault(false)
        val granted = runCatching {
            binderAlive && !preV11 && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val version = if (binderAlive) runCatching { Shizuku.getVersion() }.getOrNull() else null

        val stage = when {
            preV11 -> ShizukuStage.UNSUPPORTED
            binderAlive && granted -> ShizukuStage.READY
            binderAlive -> ShizukuStage.NO_PERMISSION
            !installed -> ShizukuStage.NOT_INSTALLED
            else -> ShizukuStage.NOT_RUNNING
        }
        ShizukuState(
            stage = stage,
            installed = installed || binderAlive,
            binderAlive = binderAlive,
            permissionGranted = granted,
            version = version,
            checkedAtMillis = System.currentTimeMillis(),
        )
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    }
}
