package com.onetap.root.core.modules

import com.onetap.root.core.shell.FakeShellExecutor
import com.onetap.root.core.shell.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorModuleCliTest {

    @Test
    fun `parseModulesList reads package status pairs`() {
        val output = """
            PACKAGE                           UID    STATUS
            -------------------------------------------------
            io.github.doctor1911.originhooks  10024  enabled
            com.LiquidVivo                    10025  disabled
        """.trimIndent()
        val parsed = VectorModuleCli.parseModulesList(output)
        assertEquals(
            mapOf(
                "io.github.doctor1911.originhooks" to true,
                "com.LiquidVivo" to false,
            ),
            parsed,
        )
    }

    @Test
    fun `parseScopeList reads package names and keeps android`() {
        val output = """
            APP_PACKAGE                              USER_ID
            -------------------------------------------------
            android                                  0
            com.android.systemui                     0
            com.vivo.aod                             0
        """.trimIndent()
        assertEquals(
            listOf("android", "com.android.systemui", "com.vivo.aod"),
            VectorModuleCli.parseScopeList(output),
        )
    }

    @Test
    fun `parses added count and failed entries`() {
        assertEquals(15, VectorModuleCli.parseAddedCount("Successfully appended 15 apps to pkg scope."))
        assertNull(VectorModuleCli.parseAddedCount("no numbers here"))
        assertFalse(VectorModuleCli.hasFailedEntries("Enabled: [pkg]\nFailed: []"))
        assertTrue(VectorModuleCli.hasFailedEntries("Enabled: []\nFailed: [pkg]"))
        assertFalse(VectorModuleCli.hasFailedEntries("Enabled: [pkg]"))
    }

    @Test
    fun `isBinaryPresent probes the cli path through root shell`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) {
            ShellResult.ok(VectorModuleCli.MARKER_AVAILABLE + "\n")
        }
        val cli = VectorModuleCli(shell)
        assertTrue(cli.isBinaryPresent())
        val command = shell.commands.last()
        assertTrue(command.startsWith("su -c "))
        assertTrue(command.contains("/data/adb/modules/zygisk_vector/cli"))

        val missing = FakeShellExecutor()
        missing.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) { ShellResult.ok("") }
        assertFalse(VectorModuleCli(missing).isBinaryPresent())
    }

    @Test
    fun `probe distinguishes cli missing daemon down and ready`() = runBlocking {
        val missing = FakeShellExecutor()
        missing.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) { ShellResult.ok("") }
        assertEquals(
            com.onetap.root.core.model.VectorState.CLI_MISSING,
            VectorModuleCli(missing, pollAttempts = 1, pollIntervalMs = 0).probe().state,
        )

        val down = FakeShellExecutor()
        down.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) {
            ShellResult.ok(VectorModuleCli.MARKER_AVAILABLE + "\n")
        }
        down.onCommandContaining(" status") { ShellResult.failed("Error: Connection refused", 1) }
        val cli = VectorModuleCli(down, pollAttempts = 1, pollIntervalMs = 0)
        assertEquals(com.onetap.root.core.model.VectorState.DAEMON_NOT_RUNNING, cli.probe().state)
        assertFalse(cli.isAvailable())

        down.onCommandContaining(" status") {
            ShellResult.ok("Framework Version: 2.2\nAPI Version: 102\nEnabled Modules: 0\n")
        }
        assertEquals(com.onetap.root.core.model.VectorState.READY, cli.probe().state)
        assertTrue(cli.isAvailable())
    }

    @Test
    fun `ensureReady starts service script and waits for daemon status`() = runBlocking {
        val shell = FakeShellExecutor()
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
        val cli = VectorModuleCli(shell, pollAttempts = 1, pollIntervalMs = 0)
        val probe = cli.ensureReady()
        assertEquals(com.onetap.root.core.model.VectorState.READY, probe.state)
        assertTrue(probe.status?.frameworkVersion == "2.2")
        val serviceCommand = shell.commands.first { it.contains("service.sh") }
        assertTrue(serviceCommand.contains("setsid sh"))
        assertTrue(serviceCommand.contains("/data/adb/modules/zygisk_vector/service.sh"))
    }

    @Test
    fun `ensureReady does not start daemon when cli is missing or already ready`() = runBlocking {
        val missing = FakeShellExecutor()
        missing.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) { ShellResult.ok("") }
        val missingProbe = VectorModuleCli(missing, pollAttempts = 1, pollIntervalMs = 0).ensureReady()
        assertEquals(com.onetap.root.core.model.VectorState.CLI_MISSING, missingProbe.state)
        assertTrue(missing.commands.none { it.contains("service.sh") })

        val ready = FakeShellExecutor()
        ready.onCommand({ it.contains("-x ") && it.contains("zygisk_vector/cli") }) {
            ShellResult.ok(VectorModuleCli.MARKER_AVAILABLE + "\n")
        }
        ready.onCommandContaining(" status") {
            ShellResult.ok("Framework Version: 2.2\nAPI Version: 102\nEnabled Modules: 0\n")
        }
        val readyProbe = VectorModuleCli(ready, pollAttempts = 1, pollIntervalMs = 0).ensureReady()
        assertEquals(com.onetap.root.core.model.VectorState.READY, readyProbe.state)
        assertTrue(ready.commands.none { it.contains("service.sh") })
    }

    @Test
    fun `enable and list commands are quoted and parsed`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("modules enable") {
            ShellResult.ok("Enabled: [com.LiquidVivo]\nFailed: []\n")
        }
        shell.onCommandContaining("scope ls") {
            ShellResult.ok("APP_PACKAGE USER_ID\n----\nandroid 0\ncom.android.systemui 0\n")
        }
        val cli = VectorModuleCli(shell)
        val enable = cli.enable("com.LiquidVivo")
        assertTrue(enable.isSuccess)
        assertFalse(VectorModuleCli.hasFailedEntries(enable.output))
        assertEquals(listOf("android", "com.android.systemui"), cli.listScopes("com.LiquidVivo"))
        val scopeCommand = shell.commands.last()
        assertTrue(scopeCommand.contains("scope ls"))
        assertTrue(scopeCommand.contains("com.LiquidVivo"))
    }

    @Test
    fun `addScopes batches long scope lists and sums appended counts`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("scope add") {
            ShellResult.ok("Successfully appended 2 apps to pkg scope.\n")
        }
        val cli = VectorModuleCli(shell)
        val scopes = (1..50).map { "com.example.app$it" }
        val result = cli.addScopes("com.LiquidVivo", scopes)
        assertNull(result.failure)
        val addCommands = shell.commands.filter { it.contains("scope add") }
        assertEquals(3, addCommands.size) // 24 + 24 + 2
        assertEquals(6, result.added) // 3 calls * 2 parsed from each output
        assertTrue(addCommands.all { it.contains("scope add") && it.contains("com.LiquidVivo") })
    }

    @Test
    fun `addScopes reports failure output`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("scope add") { ShellResult.failed("boom", 1) }
        val result = VectorModuleCli(shell).addScopes("com.LiquidVivo", listOf("android"))
        assertEquals(0, result.added)
        assertNotNull(result.failure)
        assertTrue(result.failure!!.contains("boom"))
    }

    @Test
    fun `cleanSoftReboot kills stale daemons and marks request on marker`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("soft-reboot") {
            ShellResult.failed(VectorModuleCli.MARKER_SOFT_REBOOT + "\n", 1)
        }
        val cli = VectorModuleCli(shell)
        val reboot = cli.cleanSoftReboot()
        assertTrue(reboot.requested)
        val command = shell.commands.last()
        assertTrue(command.contains("vectord"))
        assertTrue(command.contains("zygisk-ptrace64"))
        assertTrue(command.contains("zygiskd64"))
        assertTrue(command.contains("/data/adb/ksud soft-reboot"))
    }

    @Test
    fun `cleanSoftReboot without marker and failure is not treated as requested`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("soft-reboot") { ShellResult.failed("nope", 1) }
        assertFalse(VectorModuleCli(shell).cleanSoftReboot().requested)
    }

    @Test
    fun `status parses framework version api and enabled count`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("status") {
            ShellResult.ok("Framework Version: 2.2\nVersion Code: 3080\nAPI Version: 102\nEnabled Modules: 2\n")
        }
        val status = VectorModuleCli(shell).status()
        assertEquals("2.2", status?.frameworkVersion)
        assertEquals("102", status?.apiVersion)
        assertEquals(2, status?.enabledModules)
        assertTrue(shell.commands.last().contains("status"))
    }

    @Test
    fun `setEnabled maps success and failed entries`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("modules enable") { ShellResult.ok("Enabled: [com.LiquidVivo]\nFailed: []\n") }
        shell.onCommandContaining("modules disable") { ShellResult.ok("Disabled: []\nFailed: [com.LiquidVivo]\n") }
        val cli = VectorModuleCli(shell)
        assertTrue(cli.setEnabled("com.LiquidVivo", true).success)
        assertTrue(shell.commands.last().contains("modules enable"))
        val failed = cli.setEnabled("com.LiquidVivo", false)
        assertFalse(failed.success)
        assertNotNull(failed.message)
        assertTrue(shell.commands.last().contains("modules disable"))
    }

    @Test
    fun `setScopes overwrites the exact scope list with one scope set call`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("scope set") {
            ShellResult.ok("Successfully overwrote scope for com.LiquidVivo (2 apps).\n")
        }
        val cli = VectorModuleCli(shell)
        val result = cli.setScopes("com.LiquidVivo", listOf("android", "com.android.systemui", "android"))
        assertTrue(result.success)
        val commands = shell.commands.filter { it.contains("scope set") }
        assertEquals(1, commands.size)
        val command = commands.single()
        assertTrue(command.contains("scope set"))
        assertTrue(command.contains("'com.LiquidVivo'"))
        assertTrue(command.contains("android"))
        assertTrue(command.contains("com.android.systemui"))
    }

    @Test
    fun `setScopes empty list removes current scopes via scope rm`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("scope ls") {
            ShellResult.ok("APP_PACKAGE USER_ID\n----\nandroid 0\ncom.android.systemui 0\n")
        }
        shell.onCommandContaining("scope rm") {
            ShellResult.ok("Successfully removed 2 apps from com.LiquidVivo scope.\n")
        }
        val cli = VectorModuleCli(shell)
        val result = cli.setScopes("com.LiquidVivo", emptyList())
        assertTrue(result.success)
        val command = shell.commands.last { it.contains("scope rm") }
        assertTrue(command.contains("android"))
        assertTrue(command.contains("com.android.systemui"))
        assertTrue(shell.commands.none { it.contains("scope set") })
    }

    @Test
    fun `setScopes reports cli error message`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommandContaining("scope set") {
            ShellResult.failed("com.LiquidVivo fixes its scope in module.prop, so com.extra cannot be added.", 1)
        }
        val result = VectorModuleCli(shell).setScopes("com.LiquidVivo", listOf("com.extra"))
        assertFalse(result.success)
        assertTrue(result.message.orEmpty().contains("fixes its scope"))
    }
}
