package com.onetap.root.core.shell

/**
 * Single place that turns arbitrary strings into safe POSIX shell words.
 * Every command built by the core passes dynamic values through [quote].
 */
object ShellQuote {
    /** POSIX single-quote escaping: `'` becomes `'\''`. Always safe in `sh -c`. */
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /**
     * Quote only when [value] contains characters outside the conservative safe set
     * (`A-Za-z0-9_./:=@%+, -`). Useful for readable commands with known-safe tokens.
     */
    fun maybeQuote(value: String): String =
        if (value.isNotEmpty() && SAFE_TOKEN.matches(value)) value else quote(value)

    /** True for tokens that can be embedded into a shell command without quoting. */
    fun isSafeToken(value: String): Boolean = SAFE_TOKEN.matches(value)

    private val SAFE_TOKEN = Regex("[A-Za-z0-9_./:=@%+,-]+")
}
