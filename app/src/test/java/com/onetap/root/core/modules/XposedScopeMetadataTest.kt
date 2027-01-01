package com.onetap.root.core.modules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XposedScopeMetadataTest {

    @Test
    fun `parse keeps system literal and removes duplicates and junk`() {
        val parsed = XposedScopeMetadata.parse(
            sequenceOf(
                "system",
                "android",
                "  com.android.systemui  ",
                "com.android.systemui",
                "# comment",
                "",
                "com.vivo.aod",
                "not a package!",
            ),
        )
        assertEquals(listOf("system", "android", "com.android.systemui", "com.vivo.aod"), parsed)
    }

    @Test
    fun `readFromApk reads scope list and legacy scope asset`() {
        val apk = File.createTempFile("onetap-module", ".apk")
        try {
            ZipOutputStream(apk.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry(XposedScopeMetadata.ENTRY_SCOPE_LIST))
                zip.write("system\ncom.android.systemui\n".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(XposedScopeMetadata.ENTRY_LEGACY_SCOPE))
                zip.write("com.bbk.launcher2\ncom.android.systemui\n".toByteArray())
                zip.closeEntry()
            }
            val scopes = XposedScopeMetadata.readFromApk(apk)
            assertEquals(listOf("system", "com.android.systemui", "com.bbk.launcher2"), scopes)
            assertTrue(XposedScopeMetadata.readMetadata(apk).isXposedModule)
        } finally {
            apk.delete()
        }
    }

    @Test
    fun `readFromApk returns empty list for missing or broken files`() {
        assertTrue(XposedScopeMetadata.readFromApk(File("does-not-exist-onetap")).isEmpty())
        val junk = File.createTempFile("onetap-junk", ".apk")
        try {
            junk.writeText("not a zip")
            assertTrue(XposedScopeMetadata.readFromApk(junk).isEmpty())
            assertTrue(!XposedScopeMetadata.readMetadata(junk).staticScope)
        } finally {
            junk.delete()
        }
    }

    @Test
    fun `readMetadata reads staticScope flag from module prop`() {
        val apk = File.createTempFile("onetap-static", ".apk")
        try {
            ZipOutputStream(apk.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry(XposedScopeMetadata.ENTRY_MODULE_PROP))
                zip.write("minApiVersion=102\ntargetApiVersion=102\nstaticScope=true\nautoHotReload=true\n".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(XposedScopeMetadata.ENTRY_SCOPE_LIST))
                zip.write("system\ncom.android.systemui\n".toByteArray())
                zip.closeEntry()
            }
            val meta = XposedScopeMetadata.readMetadata(apk)
            assertTrue(meta.staticScope)
            assertTrue(meta.isXposedModule)
            assertEquals(listOf("system", "com.android.systemui"), meta.scopes)
        } finally {
            apk.delete()
        }
    }

    @Test
    fun `parseProperties parses key value lines and ignores comments`() {
        val props = XposedScopeMetadata.parseProperties(
            sequenceOf("# comment", "staticScope=false", "minApiVersion = 101", "junk"),
        )
        assertEquals("false", props["staticScope"])
        assertEquals("101", props["minApiVersion"])
        assertEquals(2, props.size)
    }
}
