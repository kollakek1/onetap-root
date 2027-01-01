package com.onetap.root.core.modules

import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.ScopeAppOption
import com.onetap.root.core.model.XposedModule
import com.onetap.root.core.shell.FakeShellExecutor
import com.onetap.root.core.shell.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidXposedModuleControllerTest {

    private class FakeCatalog(
        private val modules: List<XposedModule>,
        private val apps: List<ScopeAppOption> = listOf(
            ScopeAppOption("com.android.systemui", "System UI"),
            ScopeAppOption("com.android.settings", "Settings"),
        ),
    ) : XposedModuleCatalog {
        override suspend fun installedModules(): List<XposedModule> = modules
        override suspend fun availableScopeApps(): List<ScopeAppOption> = apps
    }

    private val originHooks = XposedModule(
        packageName = "io.github.doctor1911.originhooks",
        displayName = "OriginHooks",
        requestedScopes = listOf("android", "com.android.systemui", "com.vivo.aod"),
    )
    private val liquidVivo = XposedModule(
        packageName = "com.LiquidVivo",
        displayName = "LiquidVivo",
        requestedScopes = listOf("android", "com.android.systemui", "com.bbk.launcher2"),
    )

    private fun cli(shell: FakeShellExecutor): VectorModuleCli =
        VectorModuleCli(shell, pollAttempts = 1, pollIntervalMs = 0)

    private fun FakeShellExecutor.vectorAvailableRule() {
        onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) {
            ShellResult.ok(VectorModuleCli.MARKER_AVAILABLE + "\n")
        }
        onCommandContaining(" status") {
            ShellResult.ok("Framework Version: 2.2\nAPI Version: 102\nEnabled Modules: 1\n")
        }
    }

    private fun availableShell(): FakeShellExecutor = FakeShellExecutor().apply {
        rootActive = true
        vectorAvailableRule()
    }

    @Test
    fun `scan without root lists modules and leaves vector state unknown`() = runBlocking {
        val shell = FakeShellExecutor()
        val controller = AndroidXposedModuleController(
            catalog = FakeCatalog(listOf(originHooks, liquidVivo)),
            cli = cli(shell),
        )
        val scan = controller.scan(rootActive = false)
        assertEquals(2, scan.modules.size)
        assertNull(scan.vectorAvailable)
        assertTrue(scan.modules.all { it.enabledInVector == null })
        assertTrue(shell.commands.isEmpty())
    }

    @Test
    fun `scan reports vector missing when cli is unavailable`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) { ShellResult.ok("") }
        val controller = AndroidXposedModuleController(FakeCatalog(listOf(originHooks)), cli(shell))
        val scan = controller.scan(rootActive = true)
        assertEquals(false, scan.vectorAvailable)
        assertEquals(com.onetap.root.core.model.VectorState.CLI_MISSING, scan.vectorState)
        assertNull(scan.modules.single().enabledInVector)
    }

    @Test
    fun `scan starts Vector daemon through service script when connection refused`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.rootActive = true
        shell.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) {
            ShellResult.ok(VectorModuleCli.MARKER_AVAILABLE + "\n")
        }
        var started = false
        shell.onCommandContaining("service.sh") {
            started = true
            ShellResult.ok("")
        }
        shell.onCommandContaining(" status") {
            if (started) ShellResult.ok("Framework Version: 2.2\nAPI Version: 102\nEnabled Modules: 0\n")
            else ShellResult.failed("Error: Connection refused", 1)
        }
        shell.onCommandContaining("modules ls") { ShellResult.ok("PACKAGE UID STATUS\n----\n") }
        shell.onCommandContaining("scope ls") { ShellResult.ok("APP_PACKAGE USER_ID\n----\n") }
        val controller = AndroidXposedModuleController(FakeCatalog(listOf(originHooks)), cli(shell))
        val scan = controller.scan(rootActive = true)
        assertTrue(started)
        assertTrue(scan.vectorAvailable == true)
        assertEquals(com.onetap.root.core.model.VectorState.READY, scan.vectorState)
        assertEquals("2.2 · API 102", scan.vectorVersion)
        assertTrue(shell.commands.any { it.contains("setsid sh") && it.contains("service.sh") })
    }

    @Test
    fun `scan reports daemon not running when service script cannot start it`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.rootActive = true
        shell.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) {
            ShellResult.ok(VectorModuleCli.MARKER_AVAILABLE + "\n")
        }
        shell.onCommandContaining(" status") { ShellResult.failed("Error: Connection refused", 1) }
        val controller = AndroidXposedModuleController(FakeCatalog(listOf(originHooks)), cli(shell))
        val scan = controller.scan(rootActive = true)
        assertEquals(false, scan.vectorAvailable)
        assertEquals(com.onetap.root.core.model.VectorState.DAEMON_NOT_RUNNING, scan.vectorState)
    }

    @Test
    fun `scan reads vector enable flags and assigned scopes`() = runBlocking {
        val shell = availableShell()
        shell.onCommandContaining("modules ls") {
            ShellResult.ok(
                "PACKAGE UID STATUS\n----\n" +
                    "io.github.doctor1911.originhooks 10024 enabled\n" +
                    "com.LiquidVivo 10025 disabled\n",
            )
        }
        shell.onCommand({ it.contains("scope ls") && it.contains("io.github.doctor1911.originhooks") }) {
            ShellResult.ok("APP_PACKAGE USER_ID\n----\nandroid 0\ncom.android.systemui 0\n")
        }
        shell.onCommand({ it.contains("scope ls") && it.contains("com.LiquidVivo") }) {
            ShellResult.ok("APP_PACKAGE USER_ID\n----\n")
        }
        val controller = AndroidXposedModuleController(
            FakeCatalog(listOf(originHooks, liquidVivo)),
            cli(shell),
        )
        val scan = controller.scan(rootActive = true)
        assertEquals(true, scan.vectorAvailable)
        val hooks = scan.modules.first { it.packageName == originHooks.packageName }
        val lv = scan.modules.first { it.packageName == liquidVivo.packageName }
        assertEquals(true, hooks.enabledInVector)
        assertEquals(listOf("android", "com.android.systemui"), hooks.assignedScopes)
        assertEquals(false, lv.enabledInVector)
        assertEquals(emptyList<String>(), lv.assignedScopes)
    }

    @Test
    fun `connect enables modules adds only missing scopes and soft reboots`() = runBlocking {
        val shell = availableShell()
        shell.onCommandContaining("modules enable") { cmd ->
            val pkg = listOf("io.github.doctor1911.originhooks", "com.LiquidVivo").firstOrNull { cmd.contains(it) }.orEmpty()
            ShellResult.ok("Enabled: [$pkg]\nFailed: []\n")
        }
        shell.onCommandContaining("scope ls") {
            ShellResult.ok("APP_PACKAGE USER_ID\n----\n")
        }
        shell.onCommand({ it.contains("scope ls") && it.contains("com.LiquidVivo") }) {
            ShellResult.ok("APP_PACKAGE USER_ID\n----\nandroid 0\n")
        }
        shell.onCommandContaining("scope add") { cmd ->
            val count = if (cmd.contains("com.vivo.aod")) 3 else 2
            ShellResult.ok("Successfully appended $count apps to pkg scope.\n")
        }
        shell.onCommandContaining("soft-reboot") {
            ShellResult.failed(VectorModuleCli.MARKER_SOFT_REBOOT + "\n", 1)
        }
        val logs = ArrayList<Pair<LogLevel, String>>()
        val controller = AndroidXposedModuleController(
            FakeCatalog(listOf(originHooks, liquidVivo)),
            cli(shell),
        )
        val result = controller.connect(softReboot = true) { level, text -> logs.add(level to text) }

        assertEquals(2, result.appliedModules)
        // OriginHooks: 3 missing; LiquidVivo: android already assigned -> 2 missing.
        assertEquals(5, result.addedScopes)
        assertTrue(result.rebootRequested)
        assertTrue(result.failures.isEmpty())
        assertTrue(logs.any { it.second.contains("OriginHooks") })
        assertTrue(logs.any { it.second.contains("LiquidVivo") })
        // LiquidVivo already had android: the scope add command must not include it.
        val lvAdd = shell.commands.last { it.contains("scope add") && it.contains("com.LiquidVivo") }
        assertFalse(Regex("(?<![\\w.])android(?![\\w.])").containsMatchIn(lvAdd))
        assertTrue(lvAdd.contains("com.android.systemui"))
        assertTrue(lvAdd.contains("com.bbk.launcher2"))
    }

    @Test
    fun `connect reports enable failure and skips that module`() = runBlocking {
        val shell = availableShell()
        shell.onCommandContaining("modules enable") { cmd ->
            if (cmd.contains("io.github.doctor1911.originhooks")) {
                ShellResult.ok("Enabled: []\nFailed: [io.github.doctor1911.originhooks]\n")
            } else {
                ShellResult.ok("Enabled: [com.LiquidVivo]\nFailed: []\n")
            }
        }
        shell.onCommandContaining("scope ls") { ShellResult.ok("APP_PACKAGE USER_ID\n----\n") }
        shell.onCommandContaining("scope add") { ShellResult.ok("Successfully appended 3 apps to pkg scope.\n") }
        shell.onCommandContaining("soft-reboot") { ShellResult.failed("no", 1) }
        val controller = AndroidXposedModuleController(
            FakeCatalog(listOf(originHooks, liquidVivo)),
            cli(shell),
        )
        val result = controller.connect(softReboot = false)
        assertEquals(1, result.appliedModules)
        assertEquals(3, result.addedScopes)
        assertEquals(1, result.failures.size)
        assertTrue(result.failures.single().contains("OriginHooks"))
    }

    @Test
    fun `scan includes available scope apps and vector version`() = runBlocking {
        val shell = availableShell()
        shell.onCommandContaining("status") {
            ShellResult.ok("Framework Version: 2.2\nAPI Version: 102\nEnabled Modules: 1\n")
        }
        shell.onCommandContaining("modules ls") { ShellResult.ok("PACKAGE UID STATUS\n----\n") }
        shell.onCommandContaining("scope ls") { ShellResult.ok("APP_PACKAGE USER_ID\n----\n") }
        val apps = listOf(ScopeAppOption("com.android.systemui", "System UI"))
        val controller = AndroidXposedModuleController(FakeCatalog(listOf(originHooks), apps), cli(shell))
        val scan = controller.scan(rootActive = true)
        assertEquals("2.2 · API 102", scan.vectorVersion)
        assertEquals(apps, scan.availableScopes)
    }

    @Test
    fun `setModuleEnabled calls Vector enable or disable and reports failures`() = runBlocking {
        val shell = availableShell()
        shell.onCommandContaining("modules disable") { ShellResult.ok("Disabled: [com.LiquidVivo]\nFailed: []\n") }
        shell.onCommandContaining("modules enable") { ShellResult.ok("Enabled: []\nFailed: [com.LiquidVivo]\n") }
        val controller = AndroidXposedModuleController(FakeCatalog(emptyList()), cli(shell))

        val disable = controller.setModuleEnabled("com.LiquidVivo", false)
        assertTrue(disable.success)
        assertTrue(shell.commands.last().contains("modules disable"))

        val enable = controller.setModuleEnabled("com.LiquidVivo", true)
        assertFalse(enable.success)
        assertNotNull(enable.message)
        assertTrue(shell.commands.last().contains("modules enable"))
    }

    @Test
    fun `setModuleScopes overwrites scope and reports cli error`() = runBlocking {
        val shell = availableShell()
        shell.onCommandContaining("scope set") { ShellResult.ok("Successfully overwrote scope for com.LiquidVivo (2 apps).\n") }
        val controller = AndroidXposedModuleController(FakeCatalog(emptyList()), cli(shell))

        val ok = controller.setModuleScopes("com.LiquidVivo", listOf("android", "com.android.systemui"))
        assertTrue(ok.success)
        val command = shell.commands.last()
        assertTrue(command.contains("scope set"))
        assertTrue(command.contains("com.LiquidVivo"))
        assertTrue(command.contains("com.android.systemui"))

        shell.onCommandContaining("scope set") {
            ShellResult.failed("com.LiquidVivo fixes its scope in module.prop, so com.extra cannot be added.", 1)
        }
        val failed = controller.setModuleScopes("com.LiquidVivo", listOf("com.extra"))
        assertFalse(failed.success)
        assertTrue(failed.message.orEmpty().contains("fixes its scope"))
    }

    @Test
    fun `softReboot returns controller reboot flag`() = runBlocking {
        val shell = availableShell()
        shell.onCommandContaining("soft-reboot") { ShellResult.failed(VectorModuleCli.MARKER_SOFT_REBOOT + "\n", 1) }
        val controller = AndroidXposedModuleController(FakeCatalog(emptyList()), cli(shell))
        assertTrue(controller.softReboot())
    }

    @Test
    fun `connect without modules or vector fails cleanly`() = runBlocking {
        val noModules = AndroidXposedModuleController(FakeCatalog(emptyList()), cli(FakeShellExecutor()))
        val r1 = noModules.connect()
        assertEquals(0, r1.appliedModules)
        assertTrue(r1.failures.single().contains("No supported Xposed modules"))

        val shell = FakeShellExecutor()
        shell.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) { ShellResult.ok("") }
        val noVector = AndroidXposedModuleController(FakeCatalog(listOf(originHooks)), cli(shell))
        val r2 = noVector.connect()
        assertTrue(r2.failures.single().contains("Vector CLI not found"))
        assertFalse(r2.rebootRequested)
    }
}
