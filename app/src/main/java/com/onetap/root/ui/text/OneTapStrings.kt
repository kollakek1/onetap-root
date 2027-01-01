package com.onetap.root.ui.text

import android.content.res.Resources
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.onetap.root.R
import com.onetap.root.ui.model.HomeUiState
import com.onetap.root.ui.model.RootOutcome
import com.onetap.root.ui.model.RootResult
import com.onetap.root.ui.model.RootRunStatus
import com.onetap.root.ui.model.RootStage
import com.onetap.root.ui.model.StartBlockedReason
import com.onetap.root.ui.model.StepStatus
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Typed access to every UI string of OneTap Root.
 *
 * Strings live in `res/values/strings_onetap.xml` (English) and
 * `res/values-ru/strings_onetap.xml` (Russian). Because the app ships an in-app language switch,
 * the theme creates a locale-adjusted [Resources] instance and provides a [OneTapStrings] through
 * [LocalStrings]; composables never call `stringResource()` with the system locale directly.
 */
@Immutable
class OneTapStrings(
    private val resources: Resources,
    val locale: Locale,
) {
    // ---- App & navigation ----
    val appName: String get() = resources.getString(R.string.ot_app_name)
    val tagline: String get() = resources.getString(R.string.ot_tagline)
    val navHome: String get() = resources.getString(R.string.ot_nav_home)
    val navModules: String get() = resources.getString(R.string.ot_nav_modules)
    val navHistory: String get() = resources.getString(R.string.ot_nav_history)
    val navSettings: String get() = resources.getString(R.string.ot_nav_settings)
    val navAbout: String get() = resources.getString(R.string.ot_nav_about)

    // ---- Common actions & accessibility ----
    val actionCancel: String get() = resources.getString(R.string.ot_action_cancel)
    val actionStart: String get() = resources.getString(R.string.ot_action_start)
    val actionHide: String get() = resources.getString(R.string.ot_action_hide)
    val actionStop: String get() = resources.getString(R.string.ot_action_stop)
    val refreshDevice: String get() = resources.getString(R.string.ot_action_refresh_device)
    val logCopied: String get() = resources.getString(R.string.ot_log_copied)
    val cdClearHistory: String get() = resources.getString(R.string.ot_cd_clear_history)
    val cdClearLog: String get() = resources.getString(R.string.ot_cd_clear_log)
    val cdCopyLog: String get() = resources.getString(R.string.ot_cd_copy_log)
    val cdExpandLog: String get() = resources.getString(R.string.ot_cd_expand_log)
    val cdCollapseLog: String get() = resources.getString(R.string.ot_cd_collapse_log)
    val cdOpenLink: String get() = resources.getString(R.string.ot_cd_open_link)

    // ---- Status badges ----
    val statusIdle: String get() = resources.getString(R.string.ot_status_idle)
    val statusRunning: String get() = resources.getString(R.string.ot_status_running)
    val statusSuccess: String get() = resources.getString(R.string.ot_status_success)
    val statusFailure: String get() = resources.getString(R.string.ot_status_failure)
    val statusCancelled: String get() = resources.getString(R.string.ot_status_cancelled)

    // ---- Device card ----
    val deviceTitle: String get() = resources.getString(R.string.ot_device_title)
    val deviceLoading: String get() = resources.getString(R.string.ot_device_loading)
    val deviceNone: String get() = resources.getString(R.string.ot_device_none)
    val deviceSupported: String get() = resources.getString(R.string.ot_device_supported)
    val deviceUnsupported: String get() = resources.getString(R.string.ot_device_unsupported)
    val deviceUnknownState: String get() = resources.getString(R.string.ot_device_unknown_state)
    val deviceAndroid: String get() = resources.getString(R.string.ot_device_android)
    val deviceBuild: String get() = resources.getString(R.string.ot_device_build)
    val deviceKernel: String get() = resources.getString(R.string.ot_device_kernel)
    val deviceSelinux: String get() = resources.getString(R.string.ot_device_selinux)
    val selinuxEnforcing: String get() = resources.getString(R.string.ot_device_selinux_enforcing)
    val selinuxPermissive: String get() = resources.getString(R.string.ot_device_selinux_permissive)
    val selinuxUnknown: String get() = resources.getString(R.string.ot_device_selinux_unknown)
    val deviceNotSupportedNote: String get() = resources.getString(R.string.ot_device_not_supported_note)
    val valueMissing: String get() = resources.getString(R.string.ot_device_value_missing)

    // ---- Safety warning ----
    val warningTitle: String get() = resources.getString(R.string.ot_warning_title)
    val warningReboot: String get() = resources.getString(R.string.ot_warning_reboot)
    val warningBootloader: String get() = resources.getString(R.string.ot_warning_bootloader)
    val warningData: String get() = resources.getString(R.string.ot_warning_data)

    // ---- Hero button ----
    val heroStart: String get() = resources.getString(R.string.ot_hero_start)
    val heroStartSupport: String get() = resources.getString(R.string.ot_hero_start_support)
    val heroRunning: String get() = resources.getString(R.string.ot_hero_running)
    val heroRunningSupport: String get() = resources.getString(R.string.ot_hero_running_support)
    val heroSuccess: String get() = resources.getString(R.string.ot_hero_success)
    val heroSuccessSupport: String get() = resources.getString(R.string.ot_hero_success_support)
    val heroRetry: String get() = resources.getString(R.string.ot_hero_retry)
    val heroRetrySupport: String get() = resources.getString(R.string.ot_hero_retry_support)
    val heroCancelledSupport: String get() = resources.getString(R.string.ot_hero_cancelled_support)
    val heroUnavailableSupport: String get() = resources.getString(R.string.ot_hero_unavailable_support)

    // ---- Confirmation dialog ----
    val confirmTitle: String get() = resources.getString(R.string.ot_confirm_title)
    val confirmBody: String get() = resources.getString(R.string.ot_confirm_body)
    val confirmPointReboot: String get() = resources.getString(R.string.ot_confirm_point_reboot)
    val confirmPointBootloader: String get() = resources.getString(R.string.ot_confirm_point_bootloader)
    val confirmPointData: String get() = resources.getString(R.string.ot_confirm_point_data)
    val confirmPointKeep: String get() = resources.getString(R.string.ot_confirm_point_keep)

    // ---- Timeline ----
    val timelineTitle: String get() = resources.getString(R.string.ot_timeline_title)
    val timelineDoneSummary: String get() = resources.getString(R.string.ot_timeline_done_summary)
    val timelineIdleSummary: String get() = resources.getString(R.string.ot_timeline_idle_summary)
    val timelineCancelledSummary: String get() = resources.getString(R.string.ot_timeline_cancelled_summary)
    val stepPending: String get() = resources.getString(R.string.ot_step_pending)
    val stepActive: String get() = resources.getString(R.string.ot_step_active)
    val stepDone: String get() = resources.getString(R.string.ot_step_done)
    val stepFailed: String get() = resources.getString(R.string.ot_step_failed)
    val stepSkipped: String get() = resources.getString(R.string.ot_step_skipped)

    // ---- Log ----
    val logTitle: String get() = resources.getString(R.string.ot_log_title)
    val logEmpty: String get() = resources.getString(R.string.ot_log_empty)
    val logEmptyShort: String get() = resources.getString(R.string.ot_log_empty_short)

    // ---- Result ----
    val resultSuccessTitle: String get() = resources.getString(R.string.ot_result_success_title)
    val resultSuccessMessage: String get() = resources.getString(R.string.ot_result_success_message)
    val resultFailureTitle: String get() = resources.getString(R.string.ot_result_failure_title)
    val resultFailureMessage: String get() = resources.getString(R.string.ot_result_failure_message)
    val resultCancelledTitle: String get() = resources.getString(R.string.ot_result_cancelled_title)
    val resultCancelledMessage: String get() = resources.getString(R.string.ot_result_cancelled_message)
    val resultDuration: String get() = resources.getString(R.string.ot_result_duration)
    val resultKsu: String get() = resources.getString(R.string.ot_result_ksu)
    val resultMode: String get() = resources.getString(R.string.ot_result_mode)
    val resultModeValue: String get() = resources.getString(R.string.ot_result_mode_value)
    val resultStep: String get() = resources.getString(R.string.ot_result_step)

    // ---- Shizuku setup ----
    val shizukuSetupTitle: String get() = resources.getString(R.string.ot_shizuku_setup_title)
    val shizukuSetupSubtitle: String get() = resources.getString(R.string.ot_shizuku_setup_subtitle)
    val shizukuStatusTitle: String get() = resources.getString(R.string.ot_shizuku_status_title)
    val shizukuChecking: String get() = resources.getString(R.string.ot_shizuku_checking)
    val shizukuCheckingDesc: String get() = resources.getString(R.string.ot_shizuku_checking_desc)
    val shizukuNotInstalled: String get() = resources.getString(R.string.ot_shizuku_not_installed)
    val shizukuNotInstalledDesc: String get() = resources.getString(R.string.ot_shizuku_not_installed_desc)
    val shizukuNotRunning: String get() = resources.getString(R.string.ot_shizuku_not_running)
    val shizukuNotRunningDesc: String get() = resources.getString(R.string.ot_shizuku_not_running_desc)
    val shizukuNoPermission: String get() = resources.getString(R.string.ot_shizuku_no_permission)
    val shizukuNoPermissionDesc: String get() = resources.getString(R.string.ot_shizuku_no_permission_desc)
    val shizukuReady: String get() = resources.getString(R.string.ot_shizuku_ready)
    val shizukuReadyDesc: String get() = resources.getString(R.string.ot_shizuku_ready_desc)
    val shizukuUnsupported: String get() = resources.getString(R.string.ot_shizuku_unsupported)
    val shizukuUnsupportedDesc: String get() = resources.getString(R.string.ot_shizuku_unsupported_desc)
    val shizukuActionInstall: String get() = resources.getString(R.string.ot_shizuku_action_install)
    val shizukuActionOpen: String get() = resources.getString(R.string.ot_shizuku_action_open)
    val shizukuActionGrant: String get() = resources.getString(R.string.ot_shizuku_action_grant)
    val shizukuActionGrantAgain: String get() = resources.getString(R.string.ot_shizuku_action_grant_again)
    val shizukuActionRefresh: String get() = resources.getString(R.string.ot_shizuku_action_refresh)
    val shizukuActionWireless: String get() = resources.getString(R.string.ot_shizuku_action_wireless)
    val shizukuActionContinue: String get() = resources.getString(R.string.ot_shizuku_action_continue)
    val shizukuActionLater: String get() = resources.getString(R.string.ot_shizuku_action_later)
    val shizukuWhyTitle: String get() = resources.getString(R.string.ot_shizuku_why_title)
    val shizukuWhyBody: String get() = resources.getString(R.string.ot_shizuku_why_body)
    val shizukuStep1Title: String get() = resources.getString(R.string.ot_shizuku_step1_title)
    val shizukuStep1Desc: String get() = resources.getString(R.string.ot_shizuku_step1_desc)
    val shizukuStep2Title: String get() = resources.getString(R.string.ot_shizuku_step2_title)
    val shizukuStep2Desc: String get() = resources.getString(R.string.ot_shizuku_step2_desc)
    val shizukuStep3Title: String get() = resources.getString(R.string.ot_shizuku_step3_title)
    val shizukuStep3Desc: String get() = resources.getString(R.string.ot_shizuku_step3_desc)
    val shizukuAdbCopied: String get() = resources.getString(R.string.ot_shizuku_adb_copied)
    val shizukuCopyAdb: String get() = resources.getString(R.string.ot_shizuku_copy_adb)
    val shizukuStepsTitle: String get() = resources.getString(R.string.ot_shizuku_steps_title)
    val shizukuNote: String get() = resources.getString(R.string.ot_shizuku_note)
    val shizukuCardTitleReady: String get() = resources.getString(R.string.ot_shizuku_card_title_ready)
    val shizukuCardTitleSetup: String get() = resources.getString(R.string.ot_shizuku_card_title_setup)
    val shizukuCardDescReady: String get() = resources.getString(R.string.ot_shizuku_card_desc_ready)
    val shizukuCardCtaSetup: String get() = resources.getString(R.string.ot_shizuku_card_cta_setup)
    val shizukuCardCtaGrant: String get() = resources.getString(R.string.ot_shizuku_card_cta_grant)
    val shizukuAdbCommand: String get() = resources.getString(R.string.ot_shizuku_adb_command)

    // ---- Settings ----
    val settingsAppearance: String get() = resources.getString(R.string.ot_settings_appearance)
    val settingsTheme: String get() = resources.getString(R.string.ot_settings_theme)
    val settingsThemeSystem: String get() = resources.getString(R.string.ot_settings_theme_system)
    val settingsThemeSystemDesc: String get() = resources.getString(R.string.ot_settings_theme_system_desc)
    val settingsThemeLight: String get() = resources.getString(R.string.ot_settings_theme_light)
    val settingsThemeLightDesc: String get() = resources.getString(R.string.ot_settings_theme_light_desc)
    val settingsThemeDark: String get() = resources.getString(R.string.ot_settings_theme_dark)
    val settingsThemeDarkDesc: String get() = resources.getString(R.string.ot_settings_theme_dark_desc)
    val settingsDynamicColor: String get() = resources.getString(R.string.ot_settings_dynamic_color)
    val settingsDynamicOnDesc: String get() = resources.getString(R.string.ot_settings_dynamic_on_desc)
    val settingsDynamicOffDesc: String get() = resources.getString(R.string.ot_settings_dynamic_off_desc)
    val settingsDynamicUnavailableDesc: String get() = resources.getString(R.string.ot_settings_dynamic_unavailable_desc)
    val settingsPalette: String get() = resources.getString(R.string.ot_settings_palette)
    val settingsLanguage: String get() = resources.getString(R.string.ot_settings_language)
    val settingsLanguageDesc: String get() = resources.getString(R.string.ot_settings_language_desc)
    val settingsAutomation: String get() = resources.getString(R.string.ot_settings_automation)
    val settingsAutoRoot: String get() = resources.getString(R.string.ot_settings_auto_root)
    val settingsAutoRootDesc: String get() = resources.getString(R.string.ot_settings_auto_root_desc)
    val settingsAutoRootNotificationsOff: String get() = resources.getString(R.string.ot_settings_auto_root_notifications_off)
    val settingsAutoRootHintTitle: String get() = resources.getString(R.string.ot_settings_auto_root_hint_title)
    val settingsAutoRootHintShizuku: String get() = resources.getString(R.string.ot_settings_auto_root_hint_shizuku)
    val settingsAutoRootHintAutostart: String get() = resources.getString(R.string.ot_settings_auto_root_hint_autostart)
    val settingsSoftReboot: String get() = resources.getString(R.string.ot_settings_soft_reboot)
    val settingsSoftRebootDesc: String get() = resources.getString(R.string.ot_settings_soft_reboot_desc)
    val settingsSecurity: String get() = resources.getString(R.string.ot_settings_security)
    val settingsSecReboot: String get() = resources.getString(R.string.ot_settings_sec_reboot)
    val settingsSecBootloader: String get() = resources.getString(R.string.ot_settings_sec_bootloader)
    val settingsSecTrust: String get() = resources.getString(R.string.ot_settings_sec_trust)

    // ---- About ----
    val aboutVersionUnknown: String get() = resources.getString(R.string.ot_about_version_unknown)
    val aboutTagline: String get() = resources.getString(R.string.ot_about_tagline)
    val aboutWhatTitle: String get() = resources.getString(R.string.ot_about_what_title)
    val aboutWhatBody: String get() = resources.getString(R.string.ot_about_what_body)
    val chainUafTitle: String get() = resources.getString(R.string.ot_chain_uaf_title)
    val chainUafDesc: String get() = resources.getString(R.string.ot_chain_uaf_desc)
    val chainSelinuxTitle: String get() = resources.getString(R.string.ot_chain_selinux_title)
    val chainSelinuxDesc: String get() = resources.getString(R.string.ot_chain_selinux_desc)
    val chainKsuTitle: String get() = resources.getString(R.string.ot_chain_ksu_title)
    val chainKsuDesc: String get() = resources.getString(R.string.ot_chain_ksu_desc)
    val aboutTargetTitle: String get() = resources.getString(R.string.ot_about_target_title)
    val aboutTargetDevice: String get() = resources.getString(R.string.ot_about_target_device)
    val aboutTargetOs: String get() = resources.getString(R.string.ot_about_target_os)
    val aboutTargetBuild: String get() = resources.getString(R.string.ot_about_target_build)
    val aboutTargetKernel: String get() = resources.getString(R.string.ot_about_target_kernel)
    val aboutCreditsTitle: String get() = resources.getString(R.string.ot_about_credits_title)
    val creditVivorootDesc: String get() = resources.getString(R.string.ot_about_credit_vivoroot_desc)
    val creditYouimarkDesc: String get() = resources.getString(R.string.ot_about_credit_youimark_desc)
    val creditKernelsuDesc: String get() = resources.getString(R.string.ot_about_credit_kernelsu_desc)
    val aboutLinksTitle: String get() = resources.getString(R.string.ot_about_links_title)
    val linkKernelsuGithub: String get() = resources.getString(R.string.ot_about_link_kernelsu_github)
    val linkKernelsuSite: String get() = resources.getString(R.string.ot_about_link_kernelsu_site)
    val aboutDisclaimerTitle: String get() = resources.getString(R.string.ot_about_disclaimer_title)
    val aboutDisclaimerBody: String get() = resources.getString(R.string.ot_about_disclaimer_body)

    // ---- Xposed modules ----
    val modulesTitle: String get() = resources.getString(R.string.ot_modules_title)
    val modulesDesc: String get() = resources.getString(R.string.ot_modules_desc)
    val modulesEmpty: String get() = resources.getString(R.string.ot_modules_empty)
    val modulesLoading: String get() = resources.getString(R.string.ot_modules_loading)
    val modulesRefresh: String get() = resources.getString(R.string.ot_modules_refresh)
    val modulesRootRequired: String get() = resources.getString(R.string.ot_modules_root_required)
    val modulesVectorMissing: String get() = resources.getString(R.string.ot_modules_vector_missing)
    val modulesActionConnect: String get() = resources.getString(R.string.ot_modules_action_connect)
    val modulesActionConnecting: String get() = resources.getString(R.string.ot_modules_action_connecting)
    val modulesEnabledStatusTemplate: String get() = resources.getString(R.string.ot_modules_enabled_status)
    val modulesDisabledStatus: String get() = resources.getString(R.string.ot_modules_disabled_status)
    val modulesUnknownStatus: String get() = resources.getString(R.string.ot_modules_unknown_status)
    val modulesScopesRequestedTemplate: String get() = resources.getString(R.string.ot_modules_scopes_requested)
    val modulesDoneTemplate: String get() = resources.getString(R.string.ot_modules_done)
    val modulesRebooting: String get() = resources.getString(R.string.ot_modules_rebooting)
    val modulesDoneNoReboot: String get() = resources.getString(R.string.ot_modules_done_no_reboot)
    val modulesFailedTemplate: String get() = resources.getString(R.string.ot_modules_failed)

    // ---- Xposed module manager ----
    val modulesManageSubtitle: String get() = resources.getString(R.string.ot_modules_manage_subtitle)
    val modulesOpenManage: String get() = resources.getString(R.string.ot_modules_open_manage)
    val modulesVectorTitle: String get() = resources.getString(R.string.ot_modules_vector_title)
    val modulesRootActive: String get() = resources.getString(R.string.ot_modules_root_active)
    val modulesRootInactive: String get() = resources.getString(R.string.ot_modules_root_inactive)
    val modulesRootInactiveDesc: String get() = resources.getString(R.string.ot_modules_root_inactive_desc)
    val modulesVectorMissingDesc: String get() = resources.getString(R.string.ot_modules_vector_missing_desc)
    val modulesVectorDaemonMissingDesc: String get() = resources.getString(R.string.ot_modules_vector_daemon_missing_desc)
    val modulesEnabledInVector: String get() = resources.getString(R.string.ot_modules_enabled_in_vector)
    val modulesDisabledInVector: String get() = resources.getString(R.string.ot_modules_disabled_in_vector)
    val modulesScopesSummaryTemplate: String get() = resources.getString(R.string.ot_modules_scopes_summary)
    val modulesStaticScopeNote: String get() = resources.getString(R.string.ot_modules_static_scope_note)
    val modulesActionEditScopes: String get() = resources.getString(R.string.ot_modules_action_edit_scopes)
    val modulesActionGrantRequestedTemplate: String get() = resources.getString(R.string.ot_modules_action_grant_requested)
    val modulesSoftReboot: String get() = resources.getString(R.string.ot_modules_soft_reboot)
    val modulesSoftRebooting: String get() = resources.getString(R.string.ot_modules_soft_rebooting)
    val modulesPendingReboot: String get() = resources.getString(R.string.ot_modules_pending_reboot)
    val modulesConnectAll: String get() = resources.getString(R.string.ot_modules_connect_all)
    val modulesScopeDialogTitleTemplate: String get() = resources.getString(R.string.ot_modules_scope_dialog_title)
    val modulesScopeDescDynamic: String get() = resources.getString(R.string.ot_modules_scope_desc_dynamic)
    val modulesScopeDescStatic: String get() = resources.getString(R.string.ot_modules_scope_desc_static)
    val modulesScopeSearch: String get() = resources.getString(R.string.ot_modules_scope_search)
    val modulesScopeSelectedTemplate: String get() = resources.getString(R.string.ot_modules_scope_selected)
    val modulesScopeResetRequested: String get() = resources.getString(R.string.ot_modules_scope_reset_requested)
    val modulesScopeClear: String get() = resources.getString(R.string.ot_modules_scope_clear)
    val modulesScopeSectionRequestedTemplate: String get() = resources.getString(R.string.ot_modules_scope_section_requested)
    val modulesScopeSectionAll: String get() = resources.getString(R.string.ot_modules_scope_section_all)
    val modulesScopeNotInstalled: String get() = resources.getString(R.string.ot_modules_scope_not_installed)
    val modulesScopeSystemFramework: String get() = resources.getString(R.string.ot_modules_scope_system_framework)
    val modulesScopeCancel: String get() = resources.getString(R.string.ot_modules_scope_cancel)
    val modulesScopeSaveTemplate: String get() = resources.getString(R.string.ot_modules_scope_save)
    val modulesScopeNoResults: String get() = resources.getString(R.string.ot_modules_scope_no_results)
    val modulesActionFailedTemplate: String get() = resources.getString(R.string.ot_modules_action_failed)
    val modulesRootNeededAction: String get() = resources.getString(R.string.ot_modules_root_needed_action)

    // ---- App root access ----
    val rootAccessTitle: String get() = resources.getString(R.string.ot_root_access_title)
    val rootAccessDesc: String get() = resources.getString(R.string.ot_root_access_desc)
    val rootAccessManagerTitle: String get() = resources.getString(R.string.ot_root_access_manager_title)
    val rootAccessManagerMissing: String get() = resources.getString(R.string.ot_root_access_manager_missing)
    val rootAccessManagerInstall: String get() = resources.getString(R.string.ot_root_access_manager_install)
    val rootAccessManagerInstalling: String get() = resources.getString(R.string.ot_root_access_manager_installing)
    val rootAccessManagerNeeded: String get() = resources.getString(R.string.ot_root_access_manager_needed)
    val rootAccessRootRequired: String get() = resources.getString(R.string.ot_root_access_root_required)
    val rootAccessUnavailable: String get() = resources.getString(R.string.ot_root_access_unavailable)
    val rootAccessSearch: String get() = resources.getString(R.string.ot_root_access_search)
    val rootAccessBadgeXposed: String get() = resources.getString(R.string.ot_root_access_badge_xposed)
    val rootAccessGrantedBadge: String get() = resources.getString(R.string.ot_root_access_granted_badge)
    val rootAccessEmpty: String get() = resources.getString(R.string.ot_root_access_empty)

    // ---- History ----
    val historyEmptyTitle: String get() = resources.getString(R.string.ot_history_empty_title)
    val historyEmptyText: String get() = resources.getString(R.string.ot_history_empty_text)
    val historyClear: String get() = resources.getString(R.string.ot_history_clear)

    // ---- Formatters & lookups ----

    val languageRussian: String get() = resources.getString(R.string.ot_lang_russian)
    val languageEnglish: String get() = resources.getString(R.string.ot_lang_english)

    fun version(versionName: String): String =
        resources.getString(R.string.ot_about_version, versionName)

    fun androidValue(release: String, sdk: Int): String =
        resources.getString(R.string.ot_device_android_value, release, sdk)

    fun heroStepOf(step: Int, total: Int, stageTitle: String): String =
        resources.getString(R.string.ot_hero_step_of, step, total, stageTitle)

    fun timelinePercent(fraction: Float): String =
        resources.getString(R.string.ot_timeline_percent, (fraction.coerceIn(0f, 1f) * 100f).roundToInt())

    fun timelineStepOf(step: Int, total: Int): String =
        resources.getString(R.string.ot_timeline_summary, step, total)

    fun timelineFailedAt(step: Int, total: Int): String =
        resources.getString(R.string.ot_timeline_failed_summary, step, total)

    fun failedAt(stageTitle: String): String =
        resources.getString(R.string.ot_result_failed_at, stageTitle)

    fun historyFailedStage(stageTitle: String): String =
        resources.getString(R.string.ot_history_item_failed_stage, stageTitle)

    fun confirmDevice(deviceName: String): String =
        resources.getString(R.string.ot_confirm_device, deviceName)

    fun shizukuVersion(version: Int): String =
        resources.getString(R.string.ot_shizuku_version, version)

    fun logLinesCount(count: Int): String =
        resources.getString(R.string.ot_log_lines_count, count)

    fun modulesScopeStatus(assigned: Int, total: Int): String =
        String.format(locale, modulesEnabledStatusTemplate, assigned, total)

    fun modulesScopesRequested(count: Int): String =
        String.format(locale, modulesScopesRequestedTemplate, count)

    fun modulesVectorVersion(version: String): String =
        String.format(locale, resources.getString(R.string.ot_modules_vector_version), version)

    fun modulesScopesSummary(assigned: Int, requested: Int): String =
        String.format(locale, modulesScopesSummaryTemplate, assigned, requested)

    fun modulesGrantRequested(count: Int): String =
        String.format(locale, modulesActionGrantRequestedTemplate, count)

    fun modulesScopeDialogTitle(moduleName: String): String =
        String.format(locale, modulesScopeDialogTitleTemplate, moduleName)

    fun modulesScopeSelected(count: Int): String =
        String.format(locale, modulesScopeSelectedTemplate, count)

    fun modulesScopeSectionRequested(count: Int): String =
        String.format(locale, modulesScopeSectionRequestedTemplate, count)

    fun modulesScopeSave(count: Int): String =
        String.format(locale, modulesScopeSaveTemplate, count)

    fun modulesActionFailed(error: String): String =
        String.format(locale, modulesActionFailedTemplate, error)

    fun rootAccessManagerInstalled(version: String): String =
        String.format(locale, resources.getString(R.string.ot_root_access_manager_installed), version)

    fun rootAccessGrantedCount(count: Int): String =
        String.format(locale, resources.getString(R.string.ot_root_access_granted_count), count)

    fun rootAccessError(error: String): String =
        String.format(locale, resources.getString(R.string.ot_root_access_error), error)

    fun modulesDone(applied: Int, added: Int): String =
        String.format(locale, modulesDoneTemplate, applied, added)

    fun modulesFailed(error: String): String =
        String.format(locale, modulesFailedTemplate, error)

    /** Formats a duration as "850 ms" or "1.4 s" using the app language's decimal separator. */
    fun formatDuration(millis: Long): String {
        val safe = millis.coerceAtLeast(0L)
        return if (safe < 1000L) {
            resources.getString(R.string.ot_duration_ms, safe)
        } else {
            resources.getString(R.string.ot_duration_s, String.format(locale, "%.1f", safe / 1000.0))
        }
    }

    fun stageTitle(stage: RootStage): String = resources.getString(
        when (stage) {
            RootStage.DEVICE_CHECK -> R.string.ot_stage_device_title
            RootStage.KERNEL_CALIBRATION -> R.string.ot_stage_calib_title
            RootStage.UAF_CHAIN -> R.string.ot_stage_uaf_title
            RootStage.VENDOR_GATE -> R.string.ot_stage_gate_title
            RootStage.KERNELSU_LOAD -> R.string.ot_stage_ksu_title
            RootStage.ROOT_VERIFY -> R.string.ot_stage_verify_title
        }
    )

    fun stageDescription(stage: RootStage): String = resources.getString(
        when (stage) {
            RootStage.DEVICE_CHECK -> R.string.ot_stage_device_desc
            RootStage.KERNEL_CALIBRATION -> R.string.ot_stage_calib_desc
            RootStage.UAF_CHAIN -> R.string.ot_stage_uaf_desc
            RootStage.VENDOR_GATE -> R.string.ot_stage_gate_desc
            RootStage.KERNELSU_LOAD -> R.string.ot_stage_ksu_desc
            RootStage.ROOT_VERIFY -> R.string.ot_stage_verify_desc
        }
    )

    /** Supporting line of the disabled hero button, explaining why launching is blocked. */
    fun heroBlockedSupport(reason: StartBlockedReason): String = when (reason) {
        StartBlockedReason.REBOOT_REQUIRED ->
            resources.getString(R.string.ot_hero_reboot_required_support)
        StartBlockedReason.DEVICE_UNSUPPORTED ->
            resources.getString(R.string.ot_hero_device_unsupported_support)
        StartBlockedReason.SHIZUKU_REQUIRED -> resources.getString(R.string.ot_hero_shizuku_required_support)
        StartBlockedReason.ROOT_ACTIVE, StartBlockedReason.NONE -> heroUnavailableSupport
    }

    /** Title, description and action hint for a Shizuku setup state. */
    fun shizukuTitle(status: com.onetap.root.ui.model.ShizukuStatus): String = when (status) {
        com.onetap.root.ui.model.ShizukuStatus.CHECKING,
        com.onetap.root.ui.model.ShizukuStatus.UNKNOWN -> shizukuChecking
        com.onetap.root.ui.model.ShizukuStatus.NOT_INSTALLED -> shizukuNotInstalled
        com.onetap.root.ui.model.ShizukuStatus.NOT_RUNNING -> shizukuNotRunning
        com.onetap.root.ui.model.ShizukuStatus.NO_PERMISSION -> shizukuNoPermission
        com.onetap.root.ui.model.ShizukuStatus.READY -> shizukuReady
        com.onetap.root.ui.model.ShizukuStatus.UNSUPPORTED -> shizukuUnsupported
    }

    fun shizukuDescription(status: com.onetap.root.ui.model.ShizukuStatus): String = when (status) {
        com.onetap.root.ui.model.ShizukuStatus.CHECKING,
        com.onetap.root.ui.model.ShizukuStatus.UNKNOWN -> shizukuCheckingDesc
        com.onetap.root.ui.model.ShizukuStatus.NOT_INSTALLED -> shizukuNotInstalledDesc
        com.onetap.root.ui.model.ShizukuStatus.NOT_RUNNING -> shizukuNotRunningDesc
        com.onetap.root.ui.model.ShizukuStatus.NO_PERMISSION -> shizukuNoPermissionDesc
        com.onetap.root.ui.model.ShizukuStatus.READY -> shizukuReadyDesc
        com.onetap.root.ui.model.ShizukuStatus.UNSUPPORTED -> shizukuUnsupportedDesc
    }

    fun stepStatusLabel(status: StepStatus): String = when (status) {
        StepStatus.PENDING -> stepPending
        StepStatus.ACTIVE -> stepActive
        StepStatus.DONE -> stepDone
        StepStatus.FAILED -> stepFailed
        StepStatus.SKIPPED -> stepSkipped
    }

    fun statusLabel(status: RootRunStatus): String = when (status) {
        RootRunStatus.IDLE -> statusIdle
        RootRunStatus.RUNNING -> statusRunning
        RootRunStatus.SUCCESS -> statusSuccess
        RootRunStatus.FAILURE -> statusFailure
        RootRunStatus.CANCELLED -> statusCancelled
    }

    /** Short line under the "Progress" header describing where the run stands. */
    fun timelineSummary(state: HomeUiState): String = when (state.runStatus) {
        RootRunStatus.IDLE -> timelineIdleSummary
        RootRunStatus.SUCCESS -> timelineDoneSummary
        RootRunStatus.CANCELLED -> timelineCancelledSummary
        RootRunStatus.FAILURE -> {
            val step = (state.failedStepIndex.takeIf { it >= 0 } ?: state.completedSteps)
                .coerceIn(0, RootStage.COUNT - 1) + 1
            timelineFailedAt(step, RootStage.COUNT)
        }
        RootRunStatus.RUNNING -> {
            val stage = state.currentStage
            if (stage != null) {
                timelineStepOf(stage.stepNumber, RootStage.COUNT)
            } else {
                timelineStepOf(
                    (state.completedSteps + 1).coerceIn(1, RootStage.COUNT),
                    RootStage.COUNT,
                )
            }
        }
    }

    /** Localized result title: a core-provided [RootResult.title] wins over the default. */
    fun resultTitle(result: RootResult): String = result.title?.takeIf { it.isNotBlank() } ?: when (result.outcome) {
        RootOutcome.SUCCESS -> resultSuccessTitle
        RootOutcome.FAILURE -> resultFailureTitle
        RootOutcome.CANCELLED -> resultCancelledTitle
    }

    /** Localized result message: a core-provided [RootResult.message] wins over the default. */
    fun resultMessage(result: RootResult): String = result.message?.takeIf { it.isNotBlank() } ?: when (result.outcome) {
        RootOutcome.SUCCESS -> resultSuccessMessage
        RootOutcome.FAILURE -> resultFailureMessage
        RootOutcome.CANCELLED -> resultCancelledMessage
    }
}

/** Provides the strings for the currently selected app language. */
val LocalStrings = staticCompositionLocalOf<OneTapStrings> {
    error("LocalStrings is not provided: wrap the UI in OneTapRootTheme(language = ...)")
}
