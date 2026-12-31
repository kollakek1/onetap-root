# UI / Material 3 skills — установленные агентом №2

Дата установки: 2026-12-31. Все скилы установлены в `OneTapRoot/.opencode/skills/<name>/` в формате Agent Skills (`SKILL.md` + `references/`, `LICENSE`, `SOURCE.md`). Содержимое upstream скопировано без изменений; `LICENSE` и `SOURCE.md` добавлены для атрибуции.

## Установлены агентом №2 (Material 3 / Material You / Compose UI)

| Имя (папка) | URL | Upstream path | Commit | Лицензия | Зачем |
|---|---|---|---|---|---|
| `material-3` | https://github.com/hamen/material-3-skill | `skills/material-3/` | `2c26c7f3c896af9d2ead8c79e1b76317ce0e0c7f` | MIT (© 2026 CWTI Ltd) | Токены, 30+ компонентов, теминг и dynamic color, типографика/формы, адаптивные раскладки, M3 Expressive, аудит |
| `material-design-3-ui` | https://github.com/skydashnet/material-design-3-ui-skill | `/` (корень репозитория) | `82783f76de4a5b08a60421cae935cf8de7ca1ee8` | MIT (© 2026 Material Design 3 UI Skill contributors) | Компактный «decision engine» по M3: цветовые роли, типографика, формы, компоненты, навигация, feedback/overlays, доступность, анти-паттерны |

Обе лицензии проверены по файлам `LICENSE` в upstream-репозиториях (текст MIT, разрешает использование, копирование, изменение и распространение при сохранении копирайта и лицензии; файлы `LICENSE` сохранены рядом со скилами).

## Рассмотрены, но НЕ установлены

| Кандидат | URL | Причина |
|---|---|---|
| `material-skill` (gdlbo) | https://github.com/gdlbo/material-skill | В репозитории и README отсутствует файл/указание лицензии — лицензия не подтверждена, поэтому не копировался. |
| `material-3-skill` (podo/design-agent-skills) | https://github.com/podo/design-agent-skills (`skills/material-3-skill/SKILL.md`) | Это stub-указатель на `hamen/material-3-skill` (MIT); установлен первоисточник `material-3`. |

## Уже присутствовали в `.opencode/skills` (установлены ранее, использованы)

Эти скилы не дублировались; они относятся к Compose/Android UI и применялись при проектировании UI:

| Имя | Источник | Лицензия |
|---|---|---|
| `compose-ui` | https://github.com/new-silvermoon/awesome-android-agent-skills (`.github/skills/ui/compose-ui/SKILL.md`) | Apache-2.0 |
| `compose-component-design` | https://github.com/chrisbanes/skills (`skills/compose-component-design/SKILL.md`) | Apache-2.0 |
| `compose-state-and-effects` | https://github.com/chrisbanes/skills (`skills/compose-state-and-effects/SKILL.md`) | Apache-2.0 |
| `compose-animations` | https://github.com/chrisbanes/skills (`skills/compose-animations/SKILL.md`) | Apache-2.0 |
| `edge-to-edge` | https://github.com/new-silvermoon/awesome-android-agent-skills (`.github/skills/ui/edge-to-edge/SKILL.md`) | Apache-2.0 |
| `adaptive` | https://github.com/android/skills (`jetpack-compose/adaptive/SKILL.md`) | Apache-2.0 |
| `jetpack-compose-performance` | https://github.com/android/skills (`jetpack-compose/jetpack-compose-performance/SKILL.md`) | Apache-2.0 |

## Как применялись

- **`material-3`**: роли `ColorScheme` (light/dark, полный набор surface-ролей, `inverse*`, `surfaceContainer*`, `surfaceBright/Dim`), `dynamicLightColorScheme`/`dynamicDarkColorScheme` на API 31+, tonal-поверхности вместо теней, семантические цвета (success/warning/info) отдельно от dynamic color, типографическая шкала M3, `Shapes` 8/12/18/26/32, гайд по размеру тач-целей 48dp, контрасту и состояниям компонентов.
- **`material-design-3-ui`**: иерархия «статус → устройство → предупреждение → главное действие → результат → прогресс → журнал», одна главная hero-кнопка на экране, отказ от «карточки в карточке» и от «радуги» акцентов, обязательные состояния Idle/Running/Success/Failure(+Cancelled), edge-to-edge через `Scaffold` + `WindowInsets`, тексты ошибок без обвинения пользователя, проверка анти-паттернов и доступности.
- **`compose-ui` / `compose-component-design` / `compose-state-and-effects`**: state hoisting (экраны получают `HomeUiState` + `OneTapRootActions`, own-состояние только UI-навигация/диалог/раскрытие журнала), `modifier: Modifier = Modifier` первым опциональным параметром, слотами — `trailing`/`leading` контент, `remember`/`derivedStateOf` для производных значений, без побочных эффектов в композиции.
- **`compose-animations`**: только `animate*AsState`/`rememberInfiniteTransition` из `animation-core` (анимация нажатия hero-кнопки, пульсация активного шага, поворот шеврона, плавное появление результата), без тяжёлых бесконечных анимаций.
- **`edge-to-edge` / `adaptive`**: `enableEdgeToEdge()` в `MainActivity` (уже есть в scaffold), `Scaffold` + `TopAppBar`/`NavigationBar` сами обрабатывают insets; контент центрируется с `widthIn(max = 720.dp)`, hero-кнопка и карточки тянутся на всю доступную ширину до 720dp.
