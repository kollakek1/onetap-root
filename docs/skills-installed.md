# Установленные Agent Skills (Android / Kotlin / Jetpack Compose / Gradle)

Дата установки: 2026-12-31. Установку выполнял агент №1 (scaffold/build).

## Куда установлено

- **Проект:** `D:\projects\project root\OneTapRoot\.opencode\skills\<name>\SKILL.md`
- **Глобально (OpenCode):** `C:\Users\kolla\.config\opencode\skills\<name>\SKILL.md`

В каждом каталоге скила лежит `SKILL.md` (плюс `references/`, `scripts/` из апстрима, если они есть),
`LICENSE` (полный текст лицензии апстрима) и `SOURCE.md` (URL, коммит, путь, лицензия).
Содержимое скилов скопировано из апстрима без изменений (verbatim).

## Установлено агентом №1 (16 скилов из 3 репозиториев)

### 1. `android/skills` — Google LLC, 11k★, лицензия **Apache-2.0**

- URL: https://github.com/android/skills
- Коммит: `c3391a1fd07434c7d4e4b34838cbca26e5f569d0` (main, 2026-12-24, «Bump plugin version to v1.0.29»)
- Лицензия: Apache-2.0 (`LICENSE.txt` репозитория; в frontmatter скилов — `license: Complete terms in LICENSE.txt`)

| Скил (каталог) | Путь в апстриме | Назначение / зачем |
|---|---|---|
| `edge-to-edge` | `system/edge-to-edge` | edge-to-edge для Compose, инсеты, IME, системные бары; применён в `MainActivity` |
| `jetpack-compose-performance` | `jetpack-compose/jetpack-compose-performance` | диагностика и оптимизация Compose UI (рекомпозиции, стабильность, lazy-списки) |
| `adaptive` | `jetpack-compose/adaptive` | адаптивные раскладки, складные/планшеты, Navigation3 Scenes, Grid/FlexBox |
| `testing-setup` | `testing/testing-setup` | стратегия тестирования Android-приложения (unit/UI/screenshot/e2e) |
| `android-cli` | `devtools/android-cli` | работа с `android` CLI: сборка/установка APK, SDK, AVD, инспекция артефактов |
| `android-intent-security` | `security/android-intent-security` | аудит exported-компонентов и Intent redirection в манифесте/коде |

### 2. `chrisbanes/skills` — Chris Banes, 1.2k★, лицензия **Apache-2.0**

- URL: https://github.com/chrisbanes/skills
- Коммит: `ea33b5445622cd2b47474ac54d565f221951838b` (main, 2026-12-30, «Prune skill prose for frontier models and add deterministic helpers (#564)»)
- Лицензия: Apache-2.0 (`LICENSE` репозитория)

| Скил (каталог) | Путь в апстриме | Назначение / зачем |
|---|---|---|
| `compose-state-and-effects` | `skills/compose-state-and-effects` | владение состоянием в Compose, `remember`, hoisting, `LaunchedEffect`/`DisposableEffect`, сбор Flow |
| `compose-component-design` | `skills/compose-component-design` | проектирование переиспользуемых composable-API (`modifier`, слоты, content-параметры) |
| `compose-animations` | `skills/compose-animations` | выбор и паттерны анимаций Compose (`AnimatedVisibility`, `animate*AsState`, `AnimatedContent`…) |
| `kotlin-concurrency-and-flow` | `skills/kotlin-concurrency-and-flow` | корутины, области, отмена, `StateFlow`/`SharedFlow`/`Channel`, `stateIn` |
| `kotlin-api-design` | `skills/kotlin-api-design` | дизайн Kotlin API: функции-члены/расширения, фабрики, value/data-классы |
| `gradle-run` | `skills/gradle-run` | запуск и диагностика Gradle-сборок (в комплекте `scripts/gradle_run.py` + фикстуры) |

### 3. `new-silvermoon/awesome-android-agent-skills`, 1k★, лицензия **Apache-2.0**

- URL: https://github.com/new-silvermoon/awesome-android-agent-skills
- Коммит: `82900eacc8dbe13de93c6310af27b9df4b2bd2f6` (main, 2026-07-27)
- Лицензия: Apache-2.0 (`LICENSE` репозитория)

| Скил (каталог) | Путь в апстриме | Назначение / зачем |
|---|---|---|
| `android-gradle-logic` | `.github/skills/build_and_tooling/android-gradle-logic` | Gradle build logic: convention plugins, version catalogs, масштабируемая сборка |
| `gradle-build-performance` | `.github/skills/performance/gradle-build-performance` | ускорение и диагностика Gradle-сборок (build scans, кэш, конфигурация) |
| `android-viewmodel` | `.github/skills/architecture/android-viewmodel` | ViewModel + `StateFlow`/`SharedFlow`, UI state, one-off события |
| `compose-ui` | `.github/skills/ui/compose-ui` | практики Compose UI: state hoisting, performance, темизация |

## Уже присутствовали в проекте (установлены параллельно агентами №2/№3, не агентом №1)

На момент установки (17:18, до копирования скилов агентом №1 в 17:19) в
`OneTapRoot\.opencode\skills\` уже находились 8 скилов и 4 файла лицензий; они сохранены без удаления.
Источник определён по файлам лицензий, лежащим рядом (`LICENSE-*.txt`):

| Скил | Предполагаемый источник / лицензия |
|---|---|
| `android-architecture`, `android-coroutines`, `android-testing` | `new-silvermoon/awesome-android-agent-skills` (Apache-2.0; `LICENSE-awesome-android-agent-skills.txt`) |
| `android-kotlin-architecture` (+ `00-banned-antipatterns.md`, `01-architecture.md`, `04-coroutines-flow.md`, `11-testing.md`, `13-release-checklist.md`), `android-kotlin-testing` | `haidrrrry/compose-kotlin-agent-skills` (MIT, © 2026 haidrrrry; `LICENSE-compose-kotlin-agent-skills.txt`) |
| `java-junit`, `security-and-hardening`, `test-driven-development` | `github/awesome-copilot` (MIT, © GitHub, Inc.; `LICENSE-awesome-copilot.txt`) |
| (лицензия без скила в этой папке) `LICENSE-agent-skills-android.txt` | `GuillemRoca/agent-skills-android` (MIT, © 2026 Guillem Roca) |

Примечание: `android-viewmodel` и `compose-ui` переустановлены агентом №1 из
`new-silvermoon/awesome-android-agent-skills` на закреплённом коммите `82900eac…` (с `LICENSE` и
`SOURCE.md`); их содержимое соответствует тому же апстриму.

## Рассмотрено, но не установлено

| Репозиторий | Причина |
|---|---|
| `anthropics/skills` (https://github.com/anthropics/skills) | Нет скилов по Android / Kotlin / Compose / Gradle (только документы/офис/веб-артефакты); в метаданных GitHub лицензия не указана (`license: null`) — не подходит под задачу |
| `Drjacky/claude-android-ninja` (Apache-2.0, 154★) | Единственный крупный скил (96 файлов) заточен под более новый стек (Kotlin 2.3+, Room 3, Navigation3, API 37), что конфликтует с закреплёнными версиями проекта (Kotlin 2.0.21, AGP 8.7.3, compileSdk 35) |
| `almasumdev/awesome-kotlin-android-agent-skills` | GitHub определяет лицензию как `NOASSERTION` — не взяли |
| `GuillemRoca/agent-skills-android` (MIT), `haidrrrry/compose-kotlin-agent-skills` (MIT) | Уже представлены скилами/лицензиями, установленными параллельными агентами; дублировать не стали |

## Как скилы использованы в работе агента №1

- `edge-to-edge` — `MainActivity`: `enableEdgeToEdge()` перед `setContent`; `android:windowSoftInputMode="adjustResize"`
  в манифесте; инсеты применены один раз на контент-контейнере (`Modifier.safeDrawingPadding()` для
  заглушки вне `Scaffold`), не на корневом `Surface`.
- `gradle-run` — сборка запускалась с `--console=plain` и ограниченным выводом (последние строки,
  без стриминга полного лога); вывод Gradle не логировался в репозиторий.
- `android-gradle-logic`, `gradle-build-performance` — структура `settings.gradle.kts` (repositories
  в `pluginManagement`/`dependencyResolutionManagement`, `FAIL_ON_PROJECT_REPOS`), `org.gradle.caching/parallel`,
  `local.properties` вне git, `buildConfig = true` только там, где нужно.
- `jetpack-compose-performance`, `compose-ui`, `compose-state-and-effects`, `adaptive` — на будущее для
  агента №2 (UI) и интеграции; scaffold намеренно минимален (private `PlaceholderScreen`, без состояния).
- `android-intent-security` — манифест: один exported-компонент (`MainActivity` с launcher-фильтром),
  без `intent-filter` на неэкспортированных компонентах и без приёма внешних Intent'ов.
- `android-cli` — для проверки APK использован `aapt2 dump badging` из `build-tools/35.0.0`.

## Проверка установки

- Каждый из 16 каталогов агента №1 содержит `SKILL.md` с валидным YAML-frontmatter (`name` совпадает
  с именем каталога), `LICENSE`, `SOURCE.md`.
- Дубликатов имён между проектными и глобальными скилами нет; существующие глобальные скилы
  (`agent-desktop`, `idroid`, `forma`, `experiment-ops` … — см. `C:\Users\kolla\.config\opencode\skills`)
  не перезаписывались.
