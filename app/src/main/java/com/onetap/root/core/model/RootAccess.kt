package com.onetap.root.core.model

/** Phase of the app root-access screen. */
enum class RootAccessPhase {
    IDLE,
    LOADING,
    READY,
    APPLYING,
    ERROR,
}

/** One installed app and its KernelSU root grant state. */
data class RootAccessApp(
    val packageName: String,
    val label: String,
    val uid: Int,
    val granted: Boolean = false,
)

/** State of the KernelSU app-root grants managed by OneTap. */
data class RootAccessState(
    val phase: RootAccessPhase = RootAccessPhase.IDLE,
    val apps: List<RootAccessApp> = emptyList(),
    val managerInstalled: Boolean = false,
    val managerVersion: String? = null,
    /** True when KernelSU Manager is crowned and the helper can edit app profiles. */
    val available: Boolean = false,
    val busyPackage: String? = null,
    val installingManager: Boolean = false,
    val error: String? = null,
) {
    val isLoading: Boolean get() = phase == RootAccessPhase.LOADING
    val isBusy: Boolean get() = busyPackage != null || installingManager || phase == RootAccessPhase.LOADING
    val grantedCount: Int get() = apps.count { it.granted }
}
