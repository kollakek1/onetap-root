package com.onetap.root.ui.model

import androidx.compose.runtime.Immutable

/** Reachability of Vector in UI terms. */
enum class VectorUiState {
    UNKNOWN,
    READY,
    CLI_MISSING,
    DAEMON_NOT_RUNNING,
}

/** Phase of the Xposed module management flow. */
enum class ModulesUiPhase {
    IDLE,
    LOADING,
    READY,
    APPLYING,
    DONE,
    ERROR,
}

/** One installed Xposed module row rendered by the modules UI. */
@Immutable
data class XposedModuleUi(
    val packageName: String,
    val displayName: String,
    val requestedScopes: List<String> = emptyList(),
    val assignedScopes: List<String> = emptyList(),
    val enabledInVector: Boolean? = null,
    val staticScope: Boolean = false,
) {
    val scopeCount: Int get() = requestedScopes.size
    val assignedScopeCount: Int get() = assignedScopes.size
    /** Requested scopes that are not assigned in Vector yet (duplicates removed). */
    val missingRequestedScopes: List<String>
        get() = requestedScopes.filter { it !in assignedScopes }.distinct()
}

/** An app offered by the scope editor. */
@Immutable
data class ScopeAppUi(
    val packageName: String,
    val label: String,
    val installed: Boolean = true,
)

/** UI state of the Xposed module manager and the Home modules card. */
@Immutable
data class ModulesUiState(
    val phase: ModulesUiPhase = ModulesUiPhase.IDLE,
    val modules: List<XposedModuleUi> = emptyList(),
    val vectorAvailable: Boolean? = null,
    val vectorState: VectorUiState = VectorUiState.UNKNOWN,
    val vectorVersion: String? = null,
    val availableScopes: List<ScopeAppUi> = emptyList(),
    val rootActive: Boolean = false,
    val canConnect: Boolean = false,
    val canReboot: Boolean = false,
    val appliedModules: Int = 0,
    val addedScopes: Int = 0,
    val rebootRequested: Boolean = false,
    val pendingReboot: Boolean = false,
    val busyPackage: String? = null,
    val rebooting: Boolean = false,
    val error: String? = null,
    val lastActionError: String? = null,
) {
    val isLoading: Boolean get() = phase == ModulesUiPhase.LOADING
    val isApplying: Boolean get() = phase == ModulesUiPhase.APPLYING
    val isBusy: Boolean get() = busyPackage != null || phase == ModulesUiPhase.APPLYING || rebooting
    /** True when the manager can talk to Vector and edit modules/scopes. */
    val canManage: Boolean get() = rootActive && vectorAvailable == true && !isBusy
}
