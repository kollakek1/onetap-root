package com.onetap.root.core.shell

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/**
 * Shizuku runtime-permission flow that also handles the "binder not received yet" startup race.
 *
 * Shizuku's binder is delivered asynchronously via its provider. Calling
 * `Shizuku.requestPermission()` immediately after launch can silently do nothing when the
 * binder has not arrived yet, leaving the app stuck with "Shizuku unavailable" forever. This
 * helper waits for the sticky binder-received callback, requests the permission once, and
 * calls [onGranted] when the user accepts (or when permission was already granted).
 */
object ShizukuPermission {

    /**
     * Requests Shizuku permission if needed. Must be called on the main thread.
     * [onGranted] is invoked on the main thread once permission is available.
     */
    fun request(
        requestCode: Int = ShizukuShellExecutor.REQUEST_CODE,
        onGranted: () -> Unit = {},
    ) {
        runCatching {
            if (Shizuku.isPreV11()) return
            val granted = runCatching {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
            if (granted) {
                onGranted()
                return
            }

            val resultListener = Shizuku.OnRequestPermissionResultListener { req, result ->
                if (req == requestCode && result == PackageManager.PERMISSION_GRANTED) {
                    onGranted()
                }
            }
            Shizuku.addRequestPermissionResultListener(resultListener)

            if (Shizuku.pingBinder()) {
                Shizuku.requestPermission(requestCode)
            } else {
                val binderListener = object : Shizuku.OnBinderReceivedListener {
                    override fun onBinderReceived() {
                        runCatching {
                            Shizuku.removeBinderReceivedListener(this)
                            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                                onGranted()
                            } else {
                                Shizuku.requestPermission(requestCode)
                            }
                        }
                    }
                }
                Shizuku.addBinderReceivedListenerSticky(binderListener)
            }
        }
    }
}
