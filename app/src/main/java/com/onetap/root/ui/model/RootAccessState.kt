package com.onetap.root.ui.model

import androidx.compose.runtime.Immutable

/** Phase of the app root-access screen. */
enum class RootAccessUiPhase {
    IDLE,
    LOADING,
    READY,
    APPLYING,
    ERROR,
}

/** One installed app with its KernelSU root grant state. */
@Immutable
data class RootAccessAppUi(
    val packageName: String,
    val label: String,
    val uid: Int,
    val granted: Boolean = false,
)

/** UI state of the app root-access screen. */
@Immutable
data class RootAccessUiState(
    val phase: RootAccessUiPhase = RootAccessUiPhase.IDLE,
    val apps: List<RootAccessAppUi> = emptyList(),
    val managerInstalled: Boolean = false,
    val managerVersion: String? = null,
    val available: Boolean = false,
    val busyPackage: String? = null,
    val installingManager: Boolean = false,
    val error: String? = null,
    val rootActive: Boolean = false,
    val canManage: Boolean = false,
    val canInstallManager: Boolean = false,
) {
    val isLoading: Boolean get() = phase == RootAccessUiPhase.LOADING
    val isBusy: Boolean get() = busyPackage != null || installingManager || phase == RootAccessUiPhase.LOADING
    val grantedCount: Int get() = apps.count { it.granted }
}
