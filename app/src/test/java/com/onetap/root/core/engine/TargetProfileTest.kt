package com.onetap.root.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetProfileTest {

    @Test
    fun `parse reads release offsets vermagic and module size`() {
        val profile = TargetProfile.parse(TestExploit.targetConf(), TestExploit.koProps())!!
        assertEquals(TestExploit.RELEASE, profile.release)
        assertEquals(TestExploit.RELEASE, profile.koRelease)
        // Trailing space of vermagic is preserved.
        assertEquals(TestExploit.VERMAGIC, profile.vermagic)
        assertTrue(profile.vermagic!!.endsWith("vivo "))
        assertEquals(TestExploit.MODULE_SIZE, profile.moduleSize)
        assertEquals(8, profile.credUidOff)
        assertEquals(24, profile.credEuidOff)
        assertEquals(0x838, profile.taskCredOff)
        assertEquals(0x830, profile.taskRealCredOff)
        assertEquals(0x7, profile.intValue("selinux_window_back"))
        assertEquals("0xffffffc00a000000", profile.value("sym_module_notify_list"))
        assertNull(profile.value("does_not_exist"))
    }

    @Test
    fun `bindParams combines target conf offsets with ko properties`() {
        val profile = TargetProfile.parse(TestExploit.targetConf(), TestExploit.koProps())!!
        val params = profile.bindParams()!!
        assertEquals(
            KoBindParams(
                vermagic = TestExploit.VERMAGIC,
                moduleSize = TestExploit.MODULE_SIZE,
                credUidOff = 8,
                credEuidOff = 24,
                taskCredOff = 0x838,
                taskRealCredOff = 0x830,
                pklShort = "/data/local/tmp/p99491",
            ),
            params,
        )
    }

    @Test
    fun `bindParams falls back to derived vermagic but requires module size`() {
        val withoutProps = TargetProfile.parse(TestExploit.targetConf(), null)!!
        assertNull(withoutProps.vermagic)
        assertNull(withoutProps.bindParams())

        val withSizeOnly = TargetProfile.parse(TestExploit.targetConf(), "module_size=1088\n")!!
        val params = withSizeOnly.bindParams()!!
        assertEquals(TargetProfile.deriveVermagic(TestExploit.RELEASE), params.vermagic)
        assertEquals(TestExploit.VERMAGIC, params.vermagic)
    }

    @Test
    fun `bindParams returns null when offsets are missing`() {
        val noCredUid = TestExploit.targetConf().lineSequence().filterNot { it.startsWith("cred_uid=") }.joinToString("\n")
        val profile = TargetProfile.parse(noCredUid, TestExploit.koProps())!!
        assertNull(profile.credUidOff)
        assertNull(profile.bindParams())

        val noTaskCred = TestExploit.targetConf().lineSequence().filterNot { it.startsWith("ts_cred=") }.joinToString("\n")
        assertNull(TargetProfile.parse(noTaskCred, TestExploit.koProps())!!.bindParams())
    }

    @Test
    fun `parse returns null without a release line`() {
        assertNull(TargetProfile.parse("# only comments\nkey=value\n", null))
        assertNull(TargetProfile.parse("release=\n", null))
        assertNull(TargetProfile.parse("", null))
    }

    @Test
    fun `parseProperties tolerates CRLF comments malformed lines and keeps trailing spaces`() {
        val text = "# comment\r\n\r\nmodule_size=1088\r\nrelease=6.1.172-test\r\nvermagic=abc vivo \r\nbroken line\r\n"
        val props = TargetProfile.parseProperties(text)
        assertEquals("1088", props["module_size"])
        assertEquals("6.1.172-test", props["release"])
        assertEquals("abc vivo ", props["vermagic"])
        assertEquals(3, props.size)
    }
}
