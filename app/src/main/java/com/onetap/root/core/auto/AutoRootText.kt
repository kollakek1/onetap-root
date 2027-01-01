package com.onetap.root.core.auto

import com.onetap.root.core.model.AppLanguage
import com.onetap.root.core.model.RootStage
import java.util.Locale

/**
 * Every user-visible string of the background auto-root flow (notification channel, ongoing
 * progress, final success/failure/skipped results).
 *
 * Lives in `core` (no Android `Context`/`Resources`) so the foreground service can localize
 * notifications from [AppLanguage] directly and unit tests can assert the exact copy.
 */
data class AutoRootStrings(
    val appName: String,
    val channelName: String,
    val channelDescription: String,
    val preparing: String,
    val waitingShizukuTitle: String,
    val waitingShizukuText: String,
    val runningTitle: String,
    val skippedTitle: String,
    val skippedTimeoutText: String,
    val skippedNoPermissionText: String,
    val skippedUnsupportedText: String,
    val softRebootingTitle: String,
    val softRebootingText: String,
    val successTitle: String,
    val successText: String,
    val successSoftRebootFailedText: String,
    val failureTitle: String,
    val failurePrefix: String,
    private val stageLabels: Map<RootStage, String>,
) {
    /** Human stage label shown in the ongoing progress notification. */
    fun stageLabel(stage: RootStage): String = stageLabels[stage] ?: preparing

    /** Final failure body: `"Error: <detail>"` / `"Ошибка: <detail>"`. */
    fun failureText(detail: String): String = failurePrefix + detail
}

/** RU/EN copy for the auto-root notification flow. */
object AutoRootText {

    /** Resolves strings for the app language; SYSTEM follows the locale, ZH falls back to EN. */
    fun forLanguage(language: AppLanguage, locale: Locale = Locale.getDefault()): AutoRootStrings =
        when (language) {
            AppLanguage.RU -> RU
            AppLanguage.EN, AppLanguage.ZH -> EN
            AppLanguage.SYSTEM ->
                if (locale.language.equals("ru", ignoreCase = true)) RU else EN
        }

    val RU: AutoRootStrings = AutoRootStrings(
        appName = "OneTap Root",
        channelName = "Автополучение Root",
        channelDescription = "Ход автоматического получения Root после перезагрузки",
        preparing = "Подготовка…",
        waitingShizukuTitle = "Ожидание Shizuku…",
        waitingShizukuText = "Запустите Shizuku и разрешите доступ OneTap Root",
        runningTitle = "Получение Root…",
        skippedTitle = "Автополучение Root пропущено",
        skippedTimeoutText = "Shizuku не запущен за отведённое время",
        skippedNoPermissionText = "Shizuku запущен, но нет разрешения",
        skippedUnsupportedText = "Установленная версия Shizuku не поддерживается",
        softRebootingTitle = "Мягкая перезагрузка Android…",
        softRebootingText = "Root получен. Перезапускаем Android userspace, чтобы система подхватила AOD, модули и Vector.",
        successTitle = "Root получен",
        successText = "Временный Root активен до перезагрузки.",
        successSoftRebootFailedText = "Root активен, но мягкая перезагрузка не запрошена — перезагрузите Android вручную при необходимости.",
        failureTitle = "Не удалось получить Root",
        failurePrefix = "Ошибка: ",
        stageLabels = mapOf(
            RootStage.IDLE to "Подготовка…",
            RootStage.DEVICE_CHECK to "Проверка устройства",
            RootStage.CALIBRATION to "Калибровка ядра",
            RootStage.UAF_CHAIN to "UAF-цепочка",
            RootStage.VENDOR_GATE to "Открытие vendor gate",
            RootStage.LOAD_KERNELSU to "Загрузка KernelSU",
            RootStage.VERIFY to "Проверка root",
            RootStage.DONE to "Готово",
            RootStage.FAILED to "Ошибка",
        ),
    )

    val EN: AutoRootStrings = AutoRootStrings(
        appName = "OneTap Root",
        channelName = "Auto root",
        channelDescription = "Automatic root progress after reboot",
        preparing = "Preparing…",
        waitingShizukuTitle = "Waiting for Shizuku…",
        waitingShizukuText = "Start Shizuku and allow access for OneTap Root",
        runningTitle = "Obtaining root…",
        skippedTitle = "Auto root skipped",
        skippedTimeoutText = "Shizuku did not start in time",
        skippedNoPermissionText = "Shizuku is running, but permission is not granted",
        skippedUnsupportedText = "The installed Shizuku version is not supported",
        softRebootingTitle = "Soft-rebooting Android…",
        softRebootingText = "Root obtained. Restarting Android userspace so AOD, modules and Vector are picked up.",
        successTitle = "Root obtained",
        successText = "Temporary root is active until reboot.",
        successSoftRebootFailedText = "Root is active, but the soft reboot was not requested — reboot Android manually if needed.",
        failureTitle = "Could not obtain root",
        failurePrefix = "Error: ",
        stageLabels = mapOf(
            RootStage.IDLE to "Preparing…",
            RootStage.DEVICE_CHECK to "Device check",
            RootStage.CALIBRATION to "Kernel calibration",
            RootStage.UAF_CHAIN to "UAF chain",
            RootStage.VENDOR_GATE to "Opening vendor gate",
            RootStage.LOAD_KERNELSU to "Loading KernelSU",
            RootStage.VERIFY to "Root check",
            RootStage.DONE to "Done",
            RootStage.FAILED to "Failed",
        ),
    )
}
