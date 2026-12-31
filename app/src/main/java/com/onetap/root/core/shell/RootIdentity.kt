package com.onetap.root.core.shell

/**
 * Recognition of root identity output shared by [ShizukuShellExecutor.isRootActive]
 * and [com.onetap.root.core.engine.RootResultParser.isRootIdOutput].
 */
object RootIdentity {
    /** Matches `uid=0(root)` produced by toybox `id` when run as root. */
    private val ROOT_ID = Regex("""(?:^|\s)uid=0\(root\)""")

    /** Matches `uid=<n>(` to extract the numeric uid from `id` output. */
    private val UID = Regex("""(?:^|\s)uid=(\d+)\(""")

    fun isRootIdOutput(output: String): Boolean = ROOT_ID.containsMatchIn(output)

    fun parseUid(output: String): Int? = UID.find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()
}
