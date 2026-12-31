package com.onetap.root.core.shell

import com.onetap.root.core.data.LocalDeviceSnapshot
import com.onetap.root.core.data.ShellDeviceInfoProvider
import com.onetap.root.core.engine.RootResultParser
import com.onetap.root.core.model.TargetSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellSupportTest {

    // ---------------------------------------------------------------- ShellQuote

    @Test
    fun `quote wraps in single quotes and escapes embedded quotes`() {
        assertEquals("'abc'", ShellQuote.quote("abc"))
        assertEquals("'a b'", ShellQuote.quote("a b"))
        assertEquals("'it'\\''s'", ShellQuote.quote("it's"))
        assertEquals("'a'\\''b'\\''c'", ShellQuote.quote("a'b'c"))
        assertEquals("''", ShellQuote.quote(""))
    }

    @Test
    fun `maybeQuote leaves safe tokens alone and quotes the rest`() {
        assertEquals("/data/local/tmp/onetap/work/runner.sh", ShellQuote.maybeQuote("/data/local/tmp/onetap/work/runner.sh"))
        assertEquals("key=value", ShellQuote.maybeQuote("key=value"))
        assertEquals("'a b'", ShellQuote.maybeQuote("a b"))
        assertEquals("'x;rm'", ShellQuote.maybeQuote("x;rm"))
        assertEquals("''", ShellQuote.maybeQuote(""))
        assertTrue(ShellQuote.isSafeToken("0x23bb000000"))
        assertFalse(ShellQuote.isSafeToken("a'b"))
        assertFalse(ShellQuote.isSafeToken("a\nb"))
    }

    // ---------------------------------------------------------------- RootIdentity

    @Test
    fun `RootIdentity parses uid and detects root`() {
        assertTrue(RootIdentity.isRootIdOutput("uid=0(root) gid=0(root) groups=0(root) context=u:r:su:s0"))
        assertFalse(RootIdentity.isRootIdOutput("uid=2000(shell) gid=2000(shell)"))
        assertFalse(RootIdentity.isRootIdOutput("euid=0(root) uid=2000(shell)"))
        assertEquals(0, RootIdentity.parseUid("uid=0(root) gid=0(root)"))
        assertEquals(2000, RootIdentity.parseUid("uid=2000(shell) gid=2000(shell)"))
        assertNull(RootIdentity.parseUid("no uid here"))
        assertNull(RootIdentity.parseUid(""))
    }

    // ---------------------------------------------------------------- FakeShellExecutor

    @Test
    fun `fake shell builtins answer device queries`() = runBlocking {
        val shell = FakeShellExecutor()
        assertEquals(TargetSpec.KERNEL_PD2425_17_2_15_3, shell.exec("uname -r").output.trim())
        assertEquals("Enforcing", shell.exec("getenforce").output.trim())
        assertEquals("", shell.exec("grep -E '^(kernelsu|vfcs_sec) ' /proc/modules 2>/dev/null").output)
        assertEquals(1, shell.exec("(su -c id) || true").exitCode)

        shell.modulesContent = "kernelsu 1 0 - Live 0x0 (O)\n"
        assertTrue(shell.exec("grep -E '^(kernelsu|vfcs_sec) ' /proc/modules 2>/dev/null").output.contains("kernelsu"))
        shell.rootActive = true
        assertEquals(0, shell.exec("su -c id").exitCode)
        assertTrue(shell.exec("su -c id").output.contains("uid=0(root)"))
        assertTrue(shell.exec("echo anything").isSuccess) // unknown command -> exit 0, no output
    }

    @Test
    fun `fake shell rules latest wins and unavailable fails exec`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onOutputContaining("probe", "first")
        shell.onOutputContaining("probe", "second")
        assertEquals("second", shell.exec("wacom99491 probe").output)
        assertEquals("second", shell.exec("wacom99491 probe").output)
        assertEquals(2, shell.commands.size)
        shell.available = false
        assertEquals(ShellResult.EXIT_UNAVAILABLE, shell.exec("anything").exitCode)
        assertEquals(3, shell.commands.size) // calls are recorded even when unavailable
        assertFalse(shell.isAvailable())
        assertTrue(shell.available.not())
    }

    @Test
    fun `fake shell file system stores bytes modes and emulates sha256sum`() = runBlocking {
        val shell = FakeShellExecutor()
        val bytes = byteArrayOf(1, 2, 3, 4)
        assertTrue(shell.writeFile("/data/local/tmp/x/file.bin", bytes, 0x1ED))
        assertEquals(0x1ED, shell.fileMode("/data/local/tmp/x/file.bin"))
        assertTrue(shell.fileBytes("/data/local/tmp/x/file.bin")!!.contentEquals(bytes))

        assertTrue(shell.writeFile("/data/local/tmp/x/text.txt", "abcdef".toByteArray(), 0x1A4))
        assertEquals("ef", shell.readFile("/data/local/tmp/x/text.txt", 2))
        val sha = shell.exec("sha256sum '/data/local/tmp/x/text.txt' 2>/dev/null")
        assertTrue(sha.isSuccess)
        val parsed = RootResultParser.parseSha256Sum(sha.output)
        assertEquals(FakeShellExecutor.sha256Hex("abcdef".toByteArray()), parsed["/data/local/tmp/x/text.txt"])
        assertEquals(1, shell.exec("sha256sum '/missing'").exitCode)

        assertEquals("fake-boot-id-0001", shell.readFile(FakeShellExecutor.BOOT_ID_PATH, 64).trim())
        shell.bootIdReadable = false
        assertEquals("", shell.readFile(FakeShellExecutor.BOOT_ID_PATH, 64))
        assertEquals("", shell.readFile("/missing/file", 10))
    }

    // ---------------------------------------------------------------- ShellDeviceInfoProvider

    @Test
    fun `device info provider composes props kernel selinux and root state`() = runBlocking {
        val shell = FakeShellExecutor()
        val provider = ShellDeviceInfoProvider(shell)
        val info = provider.load()
        assertEquals("vivo", info.manufacturer)
        assertEquals("V2425A", info.model)
        assertEquals("PD2425", info.device)
        assertEquals("iQOO Neo10", info.marketName)
        assertEquals("17", info.androidRelease)
        assertEquals(37, info.sdk)
        assertEquals("PD2425_A_17.2.15.3.W10", info.buildDisplay)
        assertEquals(TargetSpec.KERNEL_PD2425_17_2_15_3, info.kernelRelease)
        assertEquals("vivo/PD2425/PD2425:17/TP1A.261005.001/17.2.15.3:user/release-keys", info.buildFingerprint)
        assertTrue(info.selinuxEnforcing)
        assertFalse(info.rootActive)
        assertTrue(TargetSpec.IQOO_NEO_10_PD2425.matchesModel(info))
        assertTrue(TargetSpec.IQOO_NEO_10_PD2425.matchesKernel(info))

        shell.rootActive = true
        shell.selinuxMode = "Permissive"
        assertTrue(provider.load().rootActive)
        assertFalse(provider.load().selinuxEnforcing)
    }

    @Test
    fun `device info provider falls back to selinux enforce file when getenforce is empty`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommand({ it.trim() == "getenforce" }, { ShellResult(1, "") })
        shell.putFile("/sys/fs/selinux/enforce", "1\n")
        assertTrue(ShellDeviceInfoProvider(shell).load().selinuxEnforcing)

        shell.removeFile("/sys/fs/selinux/enforce")
        assertFalse(ShellDeviceInfoProvider(shell).load().selinuxEnforcing)
    }

    @Test
    fun `device info provider degrades gracefully when shell is unavailable`() = runBlocking {
        val shell = FakeShellExecutor(available = false)
        val info = ShellDeviceInfoProvider(shell).load()
        assertEquals("", info.kernelRelease)
        assertFalse(info.selinuxEnforcing)
        assertFalse(info.rootActive)
        assertFalse(info.isLoaded)
        assertEquals("", info.model) // no props are readable while the transport is down
        assertEquals("", info.buildFingerprint)
        assertFalse(info.selinuxKnown)
    }

    @Test
    fun `device info provider falls back to local snapshot when shell is unavailable`() = runBlocking {
        val shell = FakeShellExecutor(available = false)
        val local = LocalDeviceSnapshot(
            manufacturer = "vivo",
            model = "V2425A",
            device = "PD2425",
            androidRelease = "17",
            sdk = 37,
            kernelRelease = TargetSpec.KERNEL_PD2425_17_2_15_3,
            buildFingerprint = "vivo/PD2425/PD2425:17/TP1A.261005.001/17.2.15.3:user/release-keys",
            buildDisplay = "PD2425_A_17.2.15.3.W10",
            marketName = "iQOO Neo10",
            selinuxEnforcing = true,
        )
        val info = ShellDeviceInfoProvider(shell, local).load()
        assertEquals("vivo", info.manufacturer)
        assertEquals("V2425A", info.model)
        assertEquals("PD2425", info.device)
        assertEquals("iQOO Neo10", info.marketName)
        assertEquals("17", info.androidRelease)
        assertEquals(37, info.sdk)
        assertEquals("PD2425_A_17.2.15.3.W10", info.buildDisplay)
        assertEquals(TargetSpec.KERNEL_PD2425_17_2_15_3, info.kernelRelease)
        assertTrue(info.selinuxEnforcing)
        assertTrue(info.selinuxKnown)
        assertFalse(info.rootActive)
        assertTrue(info.isLoaded)
        assertTrue(TargetSpec.IQOO_NEO_10_PD2425.matchesModel(info))
        assertTrue(TargetSpec.IQOO_NEO_10_PD2425.matchesKernel(info))
    }

    @Test
    fun `device info provider overlays shell values on local snapshot and keeps local selinux if shell unknown`() = runBlocking {
        val shell = FakeShellExecutor()
        shell.onCommand({ it.trim() == "getenforce" }, { ShellResult(1, "") })
        shell.removeFile("/sys/fs/selinux/enforce")
        val local = LocalDeviceSnapshot(
            manufacturer = "local-mfg",
            model = "LOCAL-MODEL",
            device = "LOCAL",
            kernelRelease = "local-kernel",
            marketName = "Local Market",
            selinuxEnforcing = false,
        )
        val info = ShellDeviceInfoProvider(shell, local).load()
        // Shell values win where present.
        assertEquals("vivo", info.manufacturer)
        assertEquals("V2425A", info.model)
        assertEquals("PD2425", info.device)
        assertEquals("iQOO Neo10", info.marketName)
        assertEquals(TargetSpec.KERNEL_PD2425_17_2_15_3, info.kernelRelease)
        // SELinux shell probe returned nothing: local fallback (Permissive) is used instead of "unknown".
        assertFalse(info.selinuxEnforcing)
        assertTrue(info.selinuxKnown)
    }
}
