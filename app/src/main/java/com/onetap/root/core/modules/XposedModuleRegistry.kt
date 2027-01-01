package com.onetap.root.core.modules

/** A known Xposed module package with fallback scopes used when APK metadata is unreadable. */
data class KnownXposedModule(
    val packageName: String,
    val displayName: String,
    val fallbackScopes: List<String>,
)

/**
 * Modules OneTap Root knows how to connect to the system.
 *
 * Scope lists are read from each installed APK at runtime
 * (`META-INF/xposed/scope.list` / `assets/xposed_scope`); [KnownXposedModule.fallbackScopes] is
 * only a fallback for the versions that shipped when this list was written.
 */
object XposedModuleRegistry {
    val known: List<KnownXposedModule> = listOf(
        KnownXposedModule(
            packageName = "io.github.doctor1911.originhooks",
            displayName = "OriginHooks",
            fallbackScopes = listOf(
                "android",
                "com.android.systemui",
                "com.vivo.systemuiplugin",
                "com.bbk.launcher2",
                "com.android.settings",
                "com.vivo.upslide",
                "com.vivo.recents",
                "com.vivo.musicwidgetmix",
                "com.vivo.sps",
                "com.vivo.gamecube",
                "com.vivo.smartshot",
                "com.bbk.updater",
                "com.vivo.daemonService",
                "com.google.android.googlequicksearchbox",
                "com.android.packageinstaller",
                "com.vivo.aod",
            ),
        ),
        KnownXposedModule(
            packageName = "com.LiquidVivo",
            displayName = "LiquidVivo",
            fallbackScopes = listOf(
                "android",
                "com.android.systemui",
                "com.android.settings",
                "com.bbk.launcher2",
                "com.vivo.recents",
                "com.vivo.hiboard",
                "com.vivo.globalsearch",
                "com.vivo.systemuiplugin",
                "com.iqoo.powersaving",
                "com.vivo.upslide",
                "com.vivo.card",
                "com.vivo.musicwidgetmix",
                "com.vivo.connbase.connectcenter",
                "com.vivo.globaldragdrop",
                "com.vivo.gallery",
                "com.android.BBKClock",
                "com.android.filemanager",
                "com.android.contacts",
                "com.bbk.appstore",
                "com.android.bbkmusic",
                "com.android.notes",
            ),
        ),
        KnownXposedModule(
            packageName = "zrx.zeroxware.originRE",
            displayName = "OriginRE",
            fallbackScopes = listOf(
                "android",
                "com.android.systemui",
                "com.bbk.launcher2",
                "com.vivo.globalsearch",
                "com.vivo.systemuiplugin",
                "com.vivo.musicwidgetmix",
                "com.android.settings",
                "com.vivo.smartshot",
                "com.android.packageinstaller",
                "com.google.android.googlequicksearchbox",
                "com.vivo.ai.ime.nex",
                "com.google.android.inputmethod.latin",
                "dev.jason.com.google.android.inputmethod.latin",
                "com.touchtype.swiftkey",
                "com.touchtype.swiftkey.beta",
                "ru.yandex.androidkeyboard",
                "com.sohu.inputmethod.sogou",
                "com.baidu.input",
                "com.iflytek.inputmethod",
                "helium314.keyboard",
                "dev.patrickgold.florisboard",
                "org.futo.inputmethod.latin",
            ),
        ),
        KnownXposedModule(
            packageName = "io.fyndae.originglass",
            displayName = "OriginGlass",
            fallbackScopes = emptyList(),
        ),
        KnownXposedModule(
            packageName = "io.github.kailashrs.oritweaks",
            displayName = "OriTweaks",
            fallbackScopes = emptyList(),
        ),
    )
}
