# OneTap Root — дизайн Material 3 UI

Документ агента №2 (Material 3 UI/UX). Описывает концепцию, токены, компоненты, состояния, тексты, схему экранов и интеграцию UI-слоя `com.onetap.root.ui` с остальным приложением.

- Пакет: `com.onetap.root.ui` (`app/src/main/java/com/onetap/root/ui/`).
- Стек: Kotlin 2.0.21, Compose BOM `2024.10.01` (Compose UI/Foundation 1.7.5, **Material3 1.3.1**), `material-icons-extended`, minSdk 26, compileSdk/targetSdk 35.
- UI **не импортирует** `com.onetap.root.core`: контракт — `HomeUiState`, `AppPreferences`, `OneTapRootActions` (пакет `ui.model`). Весь рендер — из состояния, все события — вверх через callbacks.
- Строки: `res/values/strings_onetap.xml` (EN, default) и `res/values-ru/strings_onetap.xml` (RU), 155 ключей с префиксом `ot_` (чужие ресурсы не изменялись).
- Установленные и использованные скилы: см. `docs/skills-installed-ui.md` (`material-3`, `material-design-3-ui` + уже имевшиеся `compose-*`, `edge-to-edge`, `adaptive`).

> Ограничение API: скил `material-3` описывает Material3 1.5.0 / M3 Expressive (BOM 2026.12.00). Проект зафиксирован на BOM 2024.10.01 (Material3 1.3.1), поэтому использованы только API, доступные в 1.3.1: `lightColorScheme`/`darkColorScheme`, `dynamicLightColorScheme`/`dynamicDarkColorScheme` (API 31+), `Scaffold`, `TopAppBar`, `NavigationBar`, `AlertDialog`, `Card`, `RadioButton`, `Switch`, `SnackbarHost`, `LinearProgressIndicator` и т.д. Expressive-компоненты 1.5.0 (`MaterialExpressiveTheme`, `ButtonGroup`, `LoadingIndicator`) не используются.

---

## 1. Концепция

**«Спокойная точность» (calm precision).** OneTap Root — инструмент с одной решающей кнопкой и технически подкованной аудиторией. Интерфейс одновременно:

1. **Понятный с первого взгляда.** На Home ровно один главный акцент — большая hero-кнопка «One Tap Root». Всё остальное — контекст (устройство), правила безопасности, прогресс и доказательства (журнал).
2. **Честный.** Пользователь до запуска видит три факта: root временный (до перезагрузки), загрузчик не разблокируется, данные не стираются. Во время работы — пошаговый прогресс и живой лог. После — явный результат и причина ошибки.
3. **Технологичный, но не «хакерский».** Глубокий teal `#006874` + индиго-акцент из той же палитры, тональные поверхности вместо теней, моноширинные технические значения и тёмный терминал журнала. Material You (dynamic color) на Android 12+ подстраивает палитру под обои, сохраняя семантические цвета (success/warning/error) и бренд-градиент.
4. **Material 3 по правилам, а не «на вид».** Семантические роли цвета (никаких «случайных» hex в экранах), одна главная filled-кнопка на экран, StatusChip только как статус (не кнопка), диалог только для реального подтверждения, состояние передаётся не только цветом (иконка/подпись/текст).

Выразительность (M3 Expressive-приёмы) точечная: hero-кнопка (крупная форма 30dp, градиент primary→tertiary, spring-анимация нажатия), крупные скругления карточек (26dp), статусный бейдж с пульсирующей точкой при выполнении. Настройки, история и текст — спокойные.

---

## 2. Цвет

### 2.1 Seed и генерация

- **Seed:** `SeedTeal = #006874` (deep teal). Fallback-схемы сгенерированы `@material/material-color-utilities` (алгоритм TonalSpot — вариант Material You по умолчанию): primary — teal, tertiary — индиго (`#535E7D` / `#BBC6EA`), нейтральные поверхности с лёгким teal-оттенком. `SeedIndigo = #535E7D` — акцентный конец бренд-градиента.
- **Dynamic color (API 31+):** `dynamicLightColorScheme(context)` / `dynamicDarkColorScheme(context)` при включённом `preferences.dynamicColor`. На API < 31 и при выключенном тумблере — fallback-схема.
- **Где задаётся:** `ui/theme/Color.kt` (`OneTapLightColorScheme`, `OneTapDarkColorScheme`, `ExtendedColors`), `ui/theme/Theme.kt` (`OneTapRootTheme`).
- Отключение динамических цветов в настройках даёт «фирменную» палитру; переключатель сопровождается живыми свотчами текущей палитры (видно, что именно меняется).

### 2.2 Fallback-палитра (TonalSpot, seed `#006874`)

| Роль | Light | Dark |
|---|---|---|
| primary | `#006874` | `#82D3E1` |
| onPrimary | `#FFFFFF` | `#00363D` |
| primaryContainer | `#9EEFFE` | `#004F58` |
| onPrimaryContainer | `#004F58` | `#9EEFFE` |
| inversePrimary | `#82D3E1` | `#006874` |
| secondary | `#4A6267` | `#B1CBD0` |
| onSecondary | `#FFFFFF` | `#1C3438` |
| secondaryContainer | `#CDE7EC` | `#334B4F` |
| onSecondaryContainer | `#334B4F` | `#CDE7EC` |
| tertiary | `#535E7D` | `#BBC6EA` |
| onTertiary | `#FFFFFF` | `#24304D` |
| tertiaryContainer | `#DAE2FF` | `#3B4665` |
| onTertiaryContainer | `#3B4665` | `#DAE2FF` |
| error | `#BA1A1A` | `#FFB4AB` |
| onError | `#FFFFFF` | `#690005` |
| errorContainer | `#FFDAD6` | `#93000A` |
| onErrorContainer | `#93000A` | `#FFDAD6` |
| background / surface | `#F5FAFB` | `#0E1415` |
| onBackground / onSurface | `#171D1E` | `#DEE3E5` |
| surfaceVariant | `#DBE4E6` | `#3F484A` |
| onSurfaceVariant | `#3F484A` | `#BFC8CA` |
| surfaceDim | `#D5DBDC` | `#0E1415` |
| surfaceBright | `#F5FAFB` | `#343A3B` |
| surfaceContainerLowest | `#FFFFFF` | `#090F10` |
| surfaceContainerLow | `#EFF5F6` | `#171D1E` |
| surfaceContainer | `#E9EFF0` | `#1B2122` |
| surfaceContainerHigh | `#E3E9EA` | `#252B2C` |
| surfaceContainerHighest | `#DEE3E5` | `#303637` |
| outline | `#6F797B` | `#899294` |
| outlineVariant | `#BFC8CA` | `#3F484A` |
| inverseSurface | `#2B3133` | `#DEE3E5` |
| inverseOnSurface | `#ECF2F3` | `#2B3133` |
| surfaceTint | `#006874` | `#82D3E1` |
| scrim | `#000000` | `#000000` |

Использование ролей:
- фон экрана — `background`; карточки — `surfaceContainerLow`; вложенные плашки (details в ResultCard, chip-подложки) — `surfaceContainerHigh/Highest` с alpha-слоем от `contentColor`;
- основной текст — `onSurface`/`onBackground`, вторичный — `onSurfaceVariant`, разделители — `outlineVariant`;
- primary — hero-кнопка, иконки SectionHeader, активный шаг таймлайна, выбранный radio, прогресс;
- error — только ошибки (шаг FAILED, ResultCard FAILURE); success/warning/info — из расширенной палитры.

### 2.3 Расширенные семантические цвета (`ExtendedColors`)

Не входят в `ColorScheme` и **не зависят от dynamic color**, чтобы «успех» оставался зелёным, «предупреждение» — янтарным при любых обоях. Доступ: `MaterialTheme.extendedColors` (CompositionLocal `LocalExtendedColors`).

| Роль | Light | Dark | Назначение |
|---|---|---|---|
| success | `#1E6B45` | `#8AD6AA` | DONE-шаги, «Supported», SELinux Enforcing, акценты успеха |
| onSuccess | `#FFFFFF` | `#00391F` | текст/иконка на success (в т.ч. на success-градиенте hero-кнопки) |
| successContainer | `#A6F2C6` | `#005231` | фон ResultCard SUCCESS, StatusChip SUCCESS |
| onSuccessContainer | `#002112` | `#A6F2C6` | текст на successContainer |
| warning | `#775700` | `#EFBE48` | SELinux Permissive, «Not supported», заметки |
| onWarning | `#FFFFFF` | `#3F2E00` | текст на warning |
| warningContainer | `#FFDEA6` | `#5B4300` | WarningCard (тон WARNING), StatusChip WARNING |
| onWarningContainer | `#261A00` | `#FFDEA6` | текст на warningContainer |
| info | `#3D5DA6` | `#B4C5FF` | информационные акценты |
| onInfo | `#FFFFFF` | `#08286B` | текст на info |
| infoContainer | `#DAE2FF` | `#27458C` | WarningCard (тон INFO), «Security notes» |
| onInfoContainer | `#001849` | `#DAE2FF` | текст на infoContainer |
| codeBackground | `#0C1618` | `#070F11` | фон терминала журнала (всегда тёмный) |
| codeForeground | `#D6E4E6` | `#D6E4E6` | INFO-строки |
| codeMuted | `#90A8AC` | `#90A8AC` | пустой журнал, подсказки |
| codeCommand | `#7FDCE8` | `#7FDCE8` | COMMAND (`$ …`) |
| codeSuccess | `#86E3A9` | `#86E3A9` | SUCCESS (`+ …`) |
| codeWarning | `#FFD27D` | `#FFD27D` | WARNING (`! …`) |
| codeError | `#FF9E97` | `#FF9E97` | ERROR (`× …`) |

Проверенный контраст (WCAG, расчёт по относительной яркости):
- light: success/warning/info на `surface` ≥ 6.0:1, на `surfaceContainerHighest` ≥ 4.89:1; `onSuccess`/`success` = 6.47:1, `onWarning`/`warning` = 6.67:1, `onInfo`/`info` = 6.34:1; пары `on*Container`/`*Container` ≥ 13.1:1;
- dark: семантические цвета на `surfaceContainerHighest` ≥ 7.1:1; пары `on*`/`*` ≥ 7.57:1, `on*Container`/`*Container` ≥ 7.04:1;
- терминал (на `#0C1618` / `#070F11`): текст 14.08:1, muted 7.33:1, command 11.63:1, success 11.87:1, warning 12.91:1, error 9.26:1.

### 2.4 Бренд-градиент hero-кнопки

`brandBrush()` = линейный градиент `primary → lerp(primary, tertiary, 0.72)`: в fallback это deep teal → индиго, с dynamic color — гармоничная пара primary/tertiary из обоев. Контент — `onPrimary`: в light primary/tertiary имеют тон 40 (тёмные) и белый текст, в dark — тон 80 (светлые) и тёмный `onPrimary` (тон 20), контраст сохраняется. Success-состояние hero: `success → lerp(success, primary, 0.45)` с контентом `onSuccess`.

---

## 3. Типографика (`ui/theme/Type.kt`)

Системный `FontFamily.SansSerif` (Roboto на Android) + `FontFamily.Monospace` для технических значений и журнала. Шкала задана полностью и явно (15 ролей), без «случайных» размеров.

| Роль | Размер / интерлиньяж | Вес | Трекинг | Где используется |
|---|---|---|---|---|
| displayLarge | 57 / 64 | Black | −1.25 | зарезервировано (крупные числа/промо) |
| displayMedium | 45 / 52 | Black | −0.75 | зарезервировано |
| displaySmall | 36 / 44 | Bold | −0.5 | зарезервировано |
| headlineLarge | 32 / 40 | Bold | −0.4 | зарезервировано |
| headlineMedium | 28 / 36 | Bold | −0.3 | имя приложения на About |
| headlineSmall | 24 / 32 | SemiBold | −0.2 | заголовок ConfirmRootDialog, empty state History |
| titleLarge | 22 / 28 | Bold | −0.1 | модель устройства, заголовок ResultCard, hero-кнопка (ExtraBold), TopAppBar |
| titleMedium | 16 / 24 | SemiBold | +0.1 | SectionHeader, заголовки карточек, SettingRow |
| titleSmall | 14 / 20 | SemiBold | +0.1 | названия шагов таймлайна, пункты цепочки в About |
| bodyLarge | 16 / 24 | Normal | +0.3 | зарезервировано |
| bodyMedium | 14 / 20 | Normal | +0.2 | основной текст, описания, диалог, WarningCard |
| bodySmall | 12 / 16 | Normal | +0.3 | подписи, вторичные описания, ошибки |
| labelLarge | 14 / 20 | SemiBold | +0.1 | значения в ResultCard, номер активного шага, кнопки (Button по умолчанию) |
| labelMedium | 12 / 16 | Medium | +0.4 | StatusChip (SemiBold), подписи полей, supporting-текст hero, метаданные |
| labelSmall | 11 / 16 | Medium | +0.5 | теглайн в TopAppBar, счётчик строк журнала, метаданные истории |

Моноширинные стили (`Type.kt`):
- `MonoCodeStyle` — 12sp/18, Monospace Normal: строки журнала;
- `MonoValueStyle` — 13sp/19, Monospace Medium: build, kernel, API, проценты, длительности;
- `MonoMetaStyle` — 11sp/16, Monospace Medium: длительности шагов, коллапс-превью журнала.

Правила: не уменьшать важный текст ради вёрстки; допускать перенос (maxLines 2 + ellipsis только у заголовков/подписей, длинные технические значения переносятся); не фиксировать высоту текстовых контейнеров (кроме скролл-области журнала); использовать `strings.locale` для чисел (`1,2 с` в RU / `1.2 s` в EN).

---

## 4. Формы и отступы (`ui/theme/Shapes.kt`)

| Токен | Значение | Где |
|---|---|---|
| shapes.extraSmall | 8dp | мелкие элементы |
| shapes.small | 12dp | плашка устройства в диалоге, чипы |
| shapes.medium | 18dp | блок деталей в ResultCard |
| shapes.large | 26dp | все карточки (DeviceCard, WarningCard, ResultCard, Timeline, LogConsole, SettingsGroupCard) |
| shapes.extraLarge | 32dp | AlertDialog |
| OneTapShapesTokens.heroButton | 30dp | hero-кнопка |
| OneTapShapesTokens.terminal | 16dp | тёмная вставка журнала |
| OneTapShapesTokens.pill | 50% | StatusChip, прогресс-бар |
| OneTapShapesTokens.iconBadge | 14dp | иконочные бейджи 36–46dp, BrandMark |

Отступы (`OneTapSpacing`, ритм 4dp): 4 / 8 / 12 / 16 / 20 / 24 / 32; горизонтальный отступ экранов 16dp; между блоками 16dp; внутри карточек 20dp; `maxContentWidth = 720dp` (контент центрируется на планшетах/в ландшафте); минимальная тач-цель 48dp (`IconButton`, `NavigationBarItem`, `SettingRow` ≥ 56dp, hero ≥ 84dp).

Иерархия глубины — тональные поверхности (`background` → `surfaceContainerLow` → `surfaceContainerHighest`), без теней. Вложенные контейнеры только по смыслу (детали в ResultCard, терминал в LogConsole, плашка устройства в диалоге).

---

## 5. Компоненты (`ui/components/`)

| Компонент | Файл | Назначение и состояния |
|---|---|---|
| **BrandMark** + `brandBrush()` | `BrandMark.kt` | Скруглённый квадрат 14dp с молнией на бренд-градиенте; в TopAppBar (36dp) и About (64dp). Декоративный (`contentDescription = null`). |
| **SectionHeader** | `SectionHeader.kt` | Заголовок секции: иконка (primary), titleMedium, supporting-строка, слот `trailing`. Используется в Settings и About (Credits, Links). |
| **StatusChip / RootStatusBadge** | `RootStatusBadge.kt` | Pill-чип с тоном `NEUTRAL/PRIMARY/SUCCESS/WARNING/ERROR`; ведущая иконка или точка (пульсирует при `pulsing`). `RootStatusBadge` маппит `RootRunStatus`: IDLE — серая точка «Ожидание», RUNNING — пульсирующая точка «Выполняется» (primaryContainer), SUCCESS — CheckCircle «Root активен», FAILURE — Error «Ошибка», CANCELLED — Cancel «Отменено». Не кликабелен, текст всегда присутствует. |
| **DeviceCard** | `DeviceCard.kt` | Карточка устройства: иконочный бейдж, модель (titleLarge), `производитель · код`, кнопка обновления (48dp; при загрузке — спиннер), StatusChip поддержки (Supported / Not supported / Not checked), разделитель, строки Android / Build / Kernel / SELinux моноширинным шрифтом (label 66dp + значение; `SelectionContainer` для копирования long-press). SELinux цветом: Enforcing — success, Permissive — warning, Unknown — onSurfaceVariant. Для неподдерживаемого устройства — предупреждающая строка. Состояния: данные / загрузка (спиннер + прогресс-бар) / нет данных. |
| **WarningCard** | `WarningCard.kt` | Тональная карточка правил безопасности: тон `WARNING` (янтарный, иконка Shield) или `INFO` (индиго, иконка Info), заголовок + маркированный список. Никогда не используется для ошибок. |
| **OneTapRootButton** | `OneTapRootButton.kt` | Hero-кнопка 84dp+: градиент, иконка/спиннер 30–32dp, заголовок titleLarge ExtraBold + supporting labelMedium, ripple, spring-scale 0.975 при нажатии. Состояния: `enabled` (primary-градиент), `isLoading` (градиент + CircularProgressIndicator + loading-тексты, клики игнорируются), `enabled=false` (тональный `surfaceContainerHigh` + `onSurfaceVariant`, читаемый), `tone = SUCCESS` (зелёный градиент + галочка, некликабелен). |
| **RootProgressTimeline** | `RootProgressTimeline.kt` | Карточка прогресса: заголовок «Ход выполнения», summary (шаг N из 6 / все шаги / остановлено на шаге N / не запускалось / отменено), процент (моно), детерминированный ProgressBar (8dp, анимируется 450ms; `progressBarRangeInfo` для TalkBack), 6 шагов. Индикатор шага 32dp: PENDING — контурный круг с номером, ACTIVE — primary с номером, DONE — success с галочкой, FAILED — error с крестиком, SKIPPED — приглушённый с прочерком; у индикатора `contentDescription` = статус шага. Соединитель 2dp: success после DONE, error после FAILED, outlineVariant иначе. Справа: длительность (моно) или текст «Выполняется»/«Ошибка»/«Пропущено». Описание шага: `detail` от core (если задан) иначе локализованное описание. |
| **LogConsole** | `LogConsole.kt` | Сворачиваемая карточка журнала: заголовок Terminal + «Журнал» + «Строк: N», кнопки Copy/Clear (48dp, только в развёрнутом состоянии и при непустом журнале), шеврон с анимацией поворота 180°. Развёрнуто: тёмная терминальная вставка (всегда тёмная в обеих темах), LazyColumn `heightIn(96..208dp)`, автоскролл к последней строке (`LaunchedEffect(entries.size, expanded)`), моноширинный 12sp, префиксы `$ ` (COMMAND), `+ ` (SUCCESS), `! ` (WARNING), `× ` (ERROR), цвет по уровню; пустое состояние — поясняющий текст. Свёрнуто: «Записей пока нет» или одна последняя строка (ellipsis), тап по ней разворачивает. |
| **ConfirmRootDialog** | `ConfirmRootDialog.kt` | AlertDialog (extraLarge, surfaceContainerHigh): иконка Bolt в primaryContainer-круге, заголовок, пояснение, 4 пункта с иконками (временный root; загрузчик остаётся заблокированным; данные не стираются; не выключать экран/приложение), плашка «Устройство: …», кнопки `Start` (filled, Bolt) и `Cancel` (text). Закрывается по outside tap / back (onDismissRequest). |
| **ResultCard** | `ResultCard.kt` | Карточка результата: SUCCESS — successContainer + CheckCircle, FAILURE — errorContainer + Error (+ строка «Этап ошибки: …»), CANCELLED — surfaceContainerHigh + Cancel. Заголовок (core `title` или локализованный), сообщение (core `message` или локализованное), блок деталей (Режим «Временный, до перезагрузки» для успеха; KernelSU — если `ksuVersion`; Длительность — если задана), кнопка «Скрыть» (TextButton, цвет контента). |
| **SettingRow + SettingsGroupCard + SettingDivider** | `SettingRow.kt` | Строка настроек: иконочный бейдж 40dp (primaryContainer при `selected`, surfaceContainerHighest иначе), заголовок titleMedium, подпись bodySmall, слот `trailing`. Семантика: `selected != null` → `selectable(role = RadioButton)`; `onClick` → clickable; для тумблера хост передаёт `Modifier.toggleable(...)` и `Switch(onCheckedChange = null)` — вся строка одна доступная цель. `SettingsGroupCard` — тональная карточка-группа, `SettingDivider` — вложенный разделитель. |
| **OneTapIcons** | `OneTapIcons.kt` | Единый реестр иконок (Material Icons Rounded; `AutoMirrored` для `OpenInNew`, `Article`). Замена на Material Symbols — в одном файле. |

---

## 6. Экраны и навигация

```
OneTapRootApp (Scaffold, edge-to-edge)
├── TopAppBar: [BrandMark + OneTap Root + теглайн]  … [RootStatusBadge]   (Home)
│              [Заголовок экрана]                                          (History / Settings / About)
├── Bottom NavigationBar: Главная · История · Настройки · О проекте
└── content (innerPadding из Scaffold, ширина ≤ 720dp, по центру)
    ├── HomeScreen
    │   ├── DeviceCard
    │   ├── WarningCard (3 факта безопасности)
    │   ├── HeroSection → OneTapRootButton (+ TextButton «Остановить» при canCancel)
    │   ├── ResultCard (если result != null && runStatus != RUNNING)
    │   ├── RootProgressTimeline
    │   └── LogConsole
    ├── HistoryScreen  (список RootResult или empty state + «Очистить историю»)
    ├── SettingsScreen (Оформление: тема 3 radio + Dynamic color switch + свотчи | Язык: RU/EN | Безопасность: WarningCard INFO)
    └── AboutScreen    (шапка с версией, «Как это работает» + 3 шага цепочки, Целевое устройство, Благодарности, Ссылки, Дисклеймер)
```

- Навигация — `NavigationBar` (4 top-level направления) + `TopAppBar`; порядок вкладок стабилен. Состояние вкладки и раскрытие журнала — `rememberSaveable` в `OneTapRootApp`.
- `enableEdgeToEdge()` вызывается в `MainActivity` (уже в scaffold). `Scaffold` + `TopAppBar` + `NavigationBar` сами обрабатывают `WindowInsets` (статус-бар, навигационная панель, горизонтальные вырезы). `OneTapRootTheme` в `SideEffect` выставляет `isAppearanceLightStatusBars/isAppearanceLightNavigationBars = !darkTheme`.
- Переключение вкладки не сбрасывает состояние запуска (оно живёт в core/ViewModel), лог и диалог подтверждения — локальны для Home.

### 6.1 Home / Dashboard

Порядок блоков сверху вниз: **устройство → предупреждение → главное действие → результат → прогресс → журнал**. Всё — элементы одного вертикального скролла (`verticalScroll`), чтобы лог не «уезжал» и работал с фиксированной высотой.

- **TopAppBar (Home):** BrandMark 36dp + «OneTap Root» (titleLarge) + теглайн (labelSmall) + `RootStatusBadge` справа.
- **DeviceCard:** см. §5.
- **WarningCard:** заголовок «Перед запуском» / «Before you start», три пункта: временный root до перезагрузки; загрузчик не разблокируется; данные не стираются.
- **Hero:** единственная filled-кнопка на экране; под ней (только при `canCancel`) текстовая кнопка «Остановить» с иконкой Close.
- **ResultCard:** появляется после завершения; «Скрыть» вызывает `onDismissResult`.
- **RootProgressTimeline:** всегда виден (в IDLE — 0%, шаги PENDING).
- **LogConsole:** по умолчанию развёрнут; Copy → буфер обмена + snackbar «Журнал скопирован в буфер обмена» (SnackbarHost в Scaffold); Clear → `onClearLog`.

### 6.2 Settings

- **Оформление:** три radio-строки темы (Системная / Светлая / Тёмная) с иконками BrightnessAuto / LightMode / DarkMode; строка «Динамические цвета» с Switch (на API < 31 — disabled, подпись «Доступно на Android 12 и новее»; при включении — «Цвета берутся из обоев (Material You)», при выключении — «Резервная палитра deep teal»); ниже — «Текущая палитра»: 6 свотчей (primary, secondary, tertiary, primaryContainer, secondaryContainer, tertiaryContainer), мгновенно реагирующих на смену темы/динамических цветов.
- **Язык:** радио-строки «Русский» / «English»; применяется сразу (подпись «Применяется сразу»).
- **Примечания по безопасности:** `WarningCard(INFO)`: root и SELinux permissive только до перезагрузки; загрузчик заблокирован, данные не затрагиваются; su-доступ — только доверенным приложениям.

### 6.3 About

- Шапка: BrandMark 64dp, «OneTap Root» (headlineMedium), «Версия 0.1.0» (версия читается из PackageManager; fallback `0.1.0` для preview), теглайн.
- «Как это работает»: абзац + 3 шага: 1) Wacom UAF (CVE-2026-99491 — порча памяти в драйвере Wacom), 2) SELinux permissive (политика ядра переключается в permissive), 3) KernelSU LKM (временный модуль ядра).
- «Целевое устройство»: iQOO Neo10 (PD2425 · V2425A); OriginOS 7 · Android 17; сборка `PD2425_A_17.2.15.3.W10`; ядро `6.1.172-android14-11-maybe-dirty` (моно, значения на всю ширину карточки).
- «Благодарности»: VivoRoot — референсная реализация цепочки CVE-2026-99491; YOUIMARK — исследования и оригинальные наработки; KernelSU — менеджер root и модуль ядра.
- «Ссылки»: KernelSU on GitHub (`https://github.com/tiann/KernelSU`), KernelSU website (`https://kernelsu.org`) — открываются через `LocalUriHandler` (ошибка открытия игнорируется, приложение не падает).
- «Дисклеймер»: WarningCard (WARNING) — только своё устройство, на свой риск, авторы не отвечают за ущерб/потерю данных.

### 6.4 History

- Пусто: иконка History в круге 88dp, «Запусков пока нет», «Здесь появятся завершённые запуски One Tap Root».
- Непусто: LazyColumn карточек (иконка исхода в цветном круге, заголовок, этап ошибки, метаданные: дата/время в локали приложения · длительность · KernelSU, опциональное сообщение core, до 3 строк), в конце — OutlinedButton «Очистить историю» (Delete).

---

## 7. Состояния Home (Idle / Running / Success / Failure / Cancelled / Blocked)

`runStatus: RootRunStatus` + производные `canStart`, `currentStage`, `effectiveProgress`.

| Состояние | Hero-кнопка | Badge | ResultCard | Timeline | Лог |
|---|---|---|---|---|---|
| **IDLE** (`canStart=true`) | «One Tap Root» / «Временный root до перезагрузки», Bolt, primary-градиент, enabled | «Ожидание», серая точка | нет | 0%, «Не запускалось», все PENDING | пусто / «Журнал пуст…» |
| **IDLE blocked** (`canStart=false`, reason `DEVICE_UNSUPPORTED`/`REBOOT_REQUIRED`/`ROOT_ACTIVE`/`NONE`) | «One Tap Root» / причина («Это устройство не поддерживается» / «Для повтора перезагрузите устройство» / «Запуск сейчас недоступен»), muted-контейнер, disabled | «Ожидание» | нет | 0% | как есть |
| **RUNNING** | «Получаем root…» / «Шаг 3 из 6 · UAF-цепочка» (или «Подготовка…»), спиннер, градиент, клики игнорируются; ниже — «Остановить», если `canCancel` | «Выполняется», пульсирующая точка | скрыт (`!isRunning`) | процент из `progress` (или производный), активный шаг — primary-круг с номером, «Выполняется» | живой, автоскролл |
| **SUCCESS** | «Root активен» / «Действует до перезагрузки», CheckCircle, зелёный градиент, disabled | «Root активен», success | successContainer: «Root получен», «KernelSU загружен, доступ su работает…», Режим = «Временный, до перезагрузки», [KernelSU], [Длительность], «Скрыть» | 100%, «Все шаги выполнены», все DONE с галочками и длительностями | полный лог |
| **FAILURE** | «Повторить запуск» / «Прошлый запуск завершился ошибкой — смотрите журнал» (или причина блокировки), Restart, primary-градиент; enabled = `canStart` | «Ошибка», error | errorContainer: «Не удалось получить root», «Этап ошибки: <шаг>», «Запуск остановился с ошибкой. Подробности — в журнале.», [Длительность], «Скрыть» | процент на месте остановки, «Остановлено на шаге N из 6», шаги до FAILED — DONE, FAILED — error-круг с крестиком, остальные PENDING | лог с ERROR-строками |
| **CANCELLED** | «One Tap Root» / «Прошлый запуск был отменён» (или причина блокировки), Bolt, enabled = `canStart` | «Отменено», Cancel | surfaceContainerHigh: «Запуск отменён», «Запуск был прерван. Можно начать снова в любой момент.» | прогресс сохраняется, summary «Запуск отменён» | как есть |
| **Загрузка устройства** | — | — | — | — | DeviceCard: спиннер в шапке + прогресс-бар, заголовок «Определяем устройство…»; при `supported=false` — StatusChip «Не поддерживается» + предупреждающая строка |

Поток запуска: нажатие hero (только если `state.canStart`) → `ConfirmRootDialog` → «Запустить» → `actions.onStartRoot()`. Core переводит состояние в RUNNING, очищает `result`, наполняет `steps`/`logs`/`progress`. Повторный запуск после FAILURE/CANCELLED снова проходит подтверждение.

---

## 8. UX-тексты и локализация

- Тон: коротко, нейтрально, без обвинений и без жаргона там, где он не нужен; технические термины (SELinux, Permissive/Enforcing, KernelSU, vendor gate, UAF, LKM, build, kernel) не переводятся. Ошибка = что случилось + что делать («Запуск остановился с ошибкой. Подробности — в журнале.»).
- Все строки — в `res/values/strings_onetap.xml` (EN) и `res/values-ru/strings_onetap.xml` (RU), ключи `ot_*`; проверка скриптом: 155 ключей в обоих файлах, плейсхолдеры совпадают, все ключи используются в Kotlin, отсутствующих/дублирующихся нет.
- Доступ к строкам — типизированный `OneTapStrings` (`ui/text/OneTapStrings.kt`) через `LocalStrings`; `OneTapRootTheme(language = ...)` создаёт `Resources` для выбранного языка (`createConfigurationContext` с `setLocale`), не меняя системную локаль и `LocalContext`. Для `@Preview` с русским текстом используется `@Preview(locale = "ru")` — тогда `configuration.locales[0]` уже `ru` и ресурсы берутся напрямую.
- Числа: проценты `%1$d%%`, длительности `850 мс` / `1,4 с` (RU) и `850 ms` / `1.4 s` (EN, десятичный разделитель локали приложения), даты в History — `DateFormat.getDateTimeInstance(MEDIUM, SHORT, locale)`.

Ключевые тексты (сокращённо):

| Ключ | RU | EN |
|---|---|---|
| `ot_tagline` | Временный root в одно касание | Temporary root in one tap |
| `ot_hero_start` / `_support` | One Tap Root / Временный root до перезагрузки | One Tap Root / Temporary root until reboot |
| `ot_hero_running` / `ot_hero_step_of` | Получаем root… / Шаг %1$d из %2$d · %3$s | Obtaining root… / Step %1$d of %2$d · %3$s |
| `ot_hero_success` / `_support` | Root активен / Действует до перезагрузки | Root is active / Valid until reboot |
| `ot_hero_retry` / `_support` | Повторить запуск / Прошлый запуск завершился ошибкой — смотрите журнал | Try again / The last run failed — check the log |
| `ot_hero_reboot_required_support` | Для повтора перезагрузите устройство | Reboot required to try again |
| `ot_hero_device_unsupported_support` | Это устройство не поддерживается | This device is not supported |
| `ot_warning_reboot` | Root временный и работает только до перезагрузки. | Root is temporary and works only until the next reboot. |
| `ot_warning_bootloader` | Загрузчик не разблокируется. | The bootloader is not unlocked. |
| `ot_warning_data` | Данные не стираются. | Your data is not wiped. |
| `ot_confirm_title` | Запустить One Tap Root? | Start One Tap Root? |
| `ot_confirm_point_keep` | Не выключайте экран и не закрывайте приложение | Keep the screen on and the app in the foreground |
| Этапы 1–6 | Проверка устройства · Калибровка ядра · UAF-цепочка · Открытие vendor gate · Загрузка KernelSU · Проверка root | Device check · Kernel calibration · UAF chain · Opening vendor gate · Loading KernelSU · Root check |
| `ot_result_success_title` / `_message` | Root получен / KernelSU загружен, доступ su работает. Root действует до следующей перезагрузки. | Root obtained / KernelSU is loaded and su is available. Root works until the next reboot. |
| `ot_result_failure_title` / `_message` | Не удалось получить root / Запуск остановился с ошибкой. Подробности — в журнале. | Could not obtain root / The run stopped with an error. Check the log for details. |
| `ot_settings_dynamic_color` | Динамические цвета | Dynamic color |
| `ot_about_disclaimer_body` | Используйте OneTap Root только на своём устройстве и на свой риск. Авторы не несут ответственности за возможный ущерб или потерю данных. | Use OneTap Root only on your own device and at your own risk. The authors are not liable for any damage or data loss. |
| `ot_history_empty_title` / `_text` | Запусков пока нет / Здесь появятся завершённые запуски One Tap Root. | No runs yet / Completed One Tap Root runs will appear here. |

---

## 9. Доступность

- **Контраст:** все текстовые пары — по ролям M3 (on\* к \*); расширенные цвета проверены расчётом (≥ 4.5:1, см. §2.3); disabled-состояния не сводятся к 38% прозрачности у hero-кнопки (используется `onSurfaceVariant` на `surfaceContainerHigh`).
- **Тач-цели:** `IconButton` 48dp, `NavigationBarItem`, `SettingRow` (≥ 64dp по высоте), hero ≥ 84dp, кнопки диалога ≥ 48dp. Свотчи палитры — декоративные (не интерактивные).
- **Семантика:** icon-only кнопки имеют `contentDescription` (обновить устройство, копировать/очистить/развернуть журнал, ссылка); у hero-кнопки `Role.Button` и текстовое состояние; Radio-строки — `selectable(role = RadioButton)`; тумблер — `toggleable(role = Switch)`; индикаторы шагов таймлайна озвучивают статус («Готово», «Выполняется», «Ошибка», «Ожидает», «Пропущено»); прогресс-бар — `progressBarRangeInfo`.
- **Не только цвет:** статусы дублируются иконкой/точкой, подписью и текстом (DONE — галочка + длительность, FAILED — крестик + «Ошибка», активный шаг — номер + «Выполняется»); логи — ASCII-префиксы (`$`, `+`, `!`, `×`).
- **Текст:** без фиксированных высот текстовых блоков; заголовки допускают 2 строки; технические значения переносятся; на About длинные build/kernel вынесены на отдельную строку.
- **Motion:** короткие анимации (spring нажатия hero, 220–450ms прогресс/шеврон, пульсация точки 650ms); состояние читается и без анимации. `Settings.Global.ANIMATOR_DURATION_SCALE = 0` не проверялся на устройстве (см. §12).
- **RTL:** контент RU/EN (LTR); для `OpenInNew`/`Article` используются AutoMirrored-иконки.

---

## 10. Preview и проверка

- 41 `@Preview`-функция (light/dark, RU/EN) в `ui`: 23 у компонентов, 15 у экранов (Home — 6, Settings — 3, About — 3, History — 3) и 3 preview приложения в `OneTapRootApp.kt`; общие данные — `ui/previews/PreviewSupport.kt` (`OneTapPreview(darkTheme, language)`, `PreviewData`).
- Preview-обёртка принудительно включает `ThemeMode.LIGHT/DARK`, `dynamicColor = false` (детерминированная fallback-палитра), нужный язык; для RU-превью добавлен `locale = "ru"`.
- Рендер без устройства: `android preview list --format json ":app"` (42 preview, включая placeholder MainActivity) и `android preview render ":app" --fqn <FQN> -o <dir>` (Android CLI 1.1.17205650). Отрендеренные и просмотренные вручную превью: `AppIdleLightPreview`, `AppSuccessDarkPreview`, `HomeRunningLightPreview`, `HomeFailureEnglishPreview`, `SettingsLightPreview`, `AboutLightPreview` и др. — см. отчёт агента №2.
- Сборка: `./gradlew :app:compileDebugKotlin` и `./gradlew :app:assembleDebug` — успешно (см. отчёт).

---

## 11. Интеграция

### 11.1 Контракт UI

```kotlin
@Composable
fun OneTapRootApp(
    state: HomeUiState,          // ui.model — всё, что рисует UI
    preferences: AppPreferences, // ui.model — тема/динамические цвета/язык
    actions: OneTapRootActions,  // ui.model — все события вверх
    modifier: Modifier = Modifier,
)
```

- `OneTapRootTheme(themeMode, dynamicColor, language) { ... }` можно использовать отдельно (например, для собственных экранов); она предоставляет `LocalExtendedColors`, `LocalStrings`, `MaterialTheme` и настраивает иконки системных баров.
- `OneTapRootActions`: `onStartRoot`, `onCancelRoot`, `onDismissResult`, `onRefreshDevice`, `onClearLog`, `onClearHistory`, `onThemeModeChange`, `onDynamicColorChange`, `onLanguageChange` — все с no-op значениями по умолчанию.
- `HomeUiState`: `device`, `isDeviceLoading`, `runStatus`, `steps` (`RootStepState`), `progress: Float?` (null → вычисляется из шагов), `logs` (`LogEntry`), `result: RootResult?`, `canStartRoot`, `startBlockedReason`, `canCancel`, `history`.
- `MainActivity` должен продолжать вызывать `enableEdgeToEdge()` до `setContent`; `Scaffold` внутри `OneTapRootApp` применяет `innerPadding`.

### 11.2 Что уже есть на стороне core (на 2026-12-31)

Агент №3 добавил `com.onetap.root.core.bridge.UiBridge` — маппинг core → UI-модели и `UiBridge.actions(viewModel, ...)`:

```kotlin
val vm: RootViewModel = viewModel { RootCore.createViewModel(applicationContext) }
val coreState by vm.state.collectAsStateWithLifecycle()
var dynamicColor by rememberSaveable { mutableStateOf(true) } // хост-состояние (в AppSettings core его пока нет)

LaunchedEffect(Unit) { vm.refreshDevice() }

OneTapRootApp(
    state = UiBridge.toHomeUiState(coreState),
    preferences = UiBridge.toAppPreferences(coreState.settings, dynamicColor),
    actions = UiBridge.actions(
        viewModel = vm,
        onDynamicColorChange = { dynamicColor = it /* + persist */ },
    ),
)
```

`UiBridge` уже маппит: `RootStatus` → `RootRunStatus` (ERROR → FAILURE), `RootStage`/`RootStepState` → `RootStage`/`StepStatus` (RUNNING → ACTIVE), `LogLevel` → `LogLevel` (DEBUG/INFO → INFO, WARN → WARNING), `RootUiState.error` → `RootResult(FAILURE, failedStage)`, `device.canStart/bootConsumed/isRootActive` → `canStartRoot`/`startBlockedReason`, `dismissResult`/`resultDismissed`, `clearLogs`, `setThemeMode`, `setLanguage`.

### 11.3 Что нужно от core-агента / хоста

1. **History:** core пока не хранит историю; `UiBridge.toHomeUiState(coreState, history = ...)` принимает готовый список. Нужен накопитель `RootResult` (по завершении SUCCESS/FAILURE, опционально отмены) в ViewModel/хосте, иначе вкладка «История» всегда пуста (empty state).
2. **`ksuVersion` и `durationMillis`:** UI умеет показывать версию KernelSU в ResultCard/History и длительность шагов/запуска; core пока их не заполняет (поля необязательные — можно добавить позже).
3. **`dynamicColor`:** в `AppSettings` core нет поля — хост хранит флаг сам (SharedPreferences рядом с `SettingsStore`) и передаёт в `UiBridge.toAppPreferences(settings, dynamicColor)` + `onDynamicColorChange`.
4. **Локализация ошибок:** UI показывает `result.message` / `detail` как есть; `UiBridge` намеренно оставляет `title/message = null` для FAILURE, поэтому UI показывает локализованный текст «Не удалось получить root» + «Этап ошибки: …». Если нужен локализованный текст конкретной ошибки (Shizuku недоступен, нужна перезагрузка и т.п.) — adapter может заполнять `RootResult.message` (или `RootStepState.detail`) уже локализованной строкой; либо core отдаёт `RootErrorCode`, а маппинг код→строка живёт в adapter (в `ui`, без импорта core, коды недоступны).
5. **Shizuku permission:** `RootCore.requestShizukuPermission()` не вызывается из UI; хост может вызвать его перед `startRoot()` (или по первому запуску), иначе движок вернёт `SHIZUKU_UNAVAILABLE`.
6. **Отмена после `bootConsumed`:** `vm.cancel()` не убивает отделённую цепочку; UI показывает «Остановить» при `canCancel = isRunning`, а после отмены `bootConsumed=true` hero-кнопка блокируется с подписью «Для повтора перезагрузите устройство» (`StartBlockedReason.REBOOT_REQUIRED`).
7. **Версия приложения:** About читает `versionName` из PackageManager (сейчас `0.1.0`); отдельная передача не нужна.

---

## 12. Что не проверено на устройстве

- Реальный рендер dynamic color на Android 12+ (в preview — только fallback-палитра; логика — стандартные `dynamicLightColorScheme`/`dynamicDarkColorScheme`).
- Переключение языка RU↔EN через `createConfigurationContext` на реальном устройстве (в preview проверено через `@Preview(locale = "ru")` + shortcut; на устройстве используется тот же `OneTapStrings`, но сам `createConfigurationContext` в Layoutlib не применял локаль).
- TalkBack-озвучка, масштабирование шрифта 200%, reduced motion, ландшафт/планшет (адаптив: ширина контента ограничена 720dp, нижняя навигация остаётся).
- Snackbar «Журнал скопирован…» и открытие ссылок `LocalUriHandler` (требуют устройства/эмулятора).
- Интеграция в `MainActivity` (файл принадлежит scaffold и не редактировался агентом №2).
