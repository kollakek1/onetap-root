package com.onetap.root.core.shell

/**
 * Thin seam over the Shizuku SDK.
 *
 * Production uses [ReflectiveShizukuTransport], which talks to `rikka.shizuku.Shizuku`
 * through reflection so the core compiles and runs even when `dev.rikka.shizuku:api` is not
 * (yet) on the classpath — in that case every call fails closed ([isBinderAlive] == false,
 * [startProcess] == null) and the engine reports `SHIZUKU_UNAVAILABLE`.
 *
 * Tests supply a fake transport (a real `java.lang.Process` substitute), and a future
 * UserService-based transport (AIDL `IShellService`, see `docs/INTEGRATION.md`) can be
 * plugged in without touching [ShizukuShellExecutor].
 */
interface ShizukuTransport {
    /** `Shizuku.pingBinder()`. Must never throw. */
    val isBinderAlive: Boolean

    /** Binder alive, Shizuku >= v11 and `checkSelfPermission() == PERMISSION_GRANTED`. */
    val hasPermission: Boolean

    /** Ask Shizuku for the runtime permission (shows the system dialog). */
    fun requestPermission(requestCode: Int)

    /**
     * Start a process as the Shizuku shell user (uid 2000, `adb shell` context).
     * Returns null when Shizuku is unavailable, permission is missing or the API is absent.
     */
    fun startProcess(command: Array<String>, env: Array<String>?, dir: String?): Process?
}

/**
 * Reflection-only Shizuku transport. Mirrors what VivoRoot's `Shell` fallback does:
 * `Shizuku.newProcess(cmd, env, dir)` — a `@RestrictedApi` static method that returns a
 * [Process] proxied to the Shizuku server.
 */
class ReflectiveShizukuTransport(
    private val classLoader: ClassLoader? = ReflectiveShizukuTransport::class.java.classLoader,
) : ShizukuTransport {

    private val shizukuClass: Class<*>? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        runCatching { Class.forName(SHIZUKU_CLASS, true, classLoader) }.getOrNull()
    }

    override val isBinderAlive: Boolean
        get() = runCatching {
            val clazz = shizukuClass ?: return false
            clazz.getMethod("pingBinder").invoke(null) as? Boolean ?: false
        }.getOrDefault(false)

    override val hasPermission: Boolean
        get() = runCatching {
            val clazz = shizukuClass ?: return false
            if (!isBinderAlive) return false
            val preV11 = runCatching { clazz.getMethod("isPreV11").invoke(null) as? Boolean ?: false }
                .getOrDefault(false)
            if (preV11) return false
            val granted = clazz.getMethod("checkSelfPermission").invoke(null) as? Int ?: return false
            granted == PERMISSION_GRANTED
        }.getOrDefault(false)

    override fun requestPermission(requestCode: Int) {
        runCatching {
            val clazz = shizukuClass ?: return
            clazz.getMethod("requestPermission", Int::class.javaPrimitiveType).invoke(null, requestCode)
        }
    }

    override fun startProcess(command: Array<String>, env: Array<String>?, dir: String?): Process? =
        runCatching {
            val clazz = shizukuClass ?: return null
            val method = clazz.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            method.isAccessible = true
            method.invoke(null, command, env, dir) as? Process
        }.getOrNull()

    companion object {
        const val SHIZUKU_CLASS = "rikka.shizuku.Shizuku"
        /** `PackageManager.PERMISSION_GRANTED` (inlined so this file has no Android imports). */
        private const val PERMISSION_GRANTED = 0
    }
}
