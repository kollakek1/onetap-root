# Skills installed by Agent #3 (core / engine / architecture)

Дата: 2026-12-31. Каталог установки: `OneTapRoot/.opencode/skills/<name>/SKILL.md`
(лицензии исходных репозиториев сохранены рядом: `.opencode/skills/LICENSE-*.txt`).

## Установленные скилы

| # | Имя (папка) | Источник (repo) | URL (SKILL.md) | Лицензия | Зачем используется |
|---|---|---|---|---|---|
| 1 | `android-architecture` | `new-silvermoon/awesome-android-agent-skills` | https://raw.githubusercontent.com/new-silvermoon/awesome-android-agent-skills/main/.github/skills/architecture/android-architecture/SKILL.md | Apache-2.0 | Слои core/model, core/engine, core/data, core/shell; границы зависимостей |
| 2 | `android-viewmodel` | `new-silvermoon/awesome-android-agent-skills` | https://raw.githubusercontent.com/new-silvermoon/awesome-android-agent-skills/main/.github/skills/architecture/android-viewmodel/SKILL.md | Apache-2.0 | `RootViewModel`: единый immutable `RootUiState`, `StateFlow`, `update {}`, одна точка правды |
| 3 | `android-coroutines` | `new-silvermoon/awesome-android-agent-skills` | https://raw.githubusercontent.com/new-silvermoon/awesome-android-agent-skills/main/.github/skills/concurrency_and_networking/android-coroutines/SKILL.md | Apache-2.0 | Структурная конкурентность, проброс `CancellationException`, инъекция диспетчеров, `withTimeoutOrNull` |
| 4 | `android-testing` | `new-silvermoon/awesome-android-agent-skills` | https://raw.githubusercontent.com/new-silvermoon/awesome-android-agent-skills/main/.github/skills/testing_and_automation/android-testing/SKILL.md | Apache-2.0 | Пирамида тестов: чистая логика (парсеры/классификатор/KO-биндер) — JUnit4 без Android |
| 5 | `android-kotlin-architecture` | `haidrrrry/compose-kotlin-agent-skills` | https://raw.githubusercontent.com/haidrrrry/compose-kotlin-agent-skills/main/skills/android-kotlin-architecture/SKILL.md | MIT | UDF/MVVM контракт: UiState/события, атомарный `_state.update`, запрет `GlobalScope` |
| 6 | `android-kotlin-testing` | `haidrrrry/compose-kotlin-agent-skills` | https://raw.githubusercontent.com/haidrrrry/compose-kotlin-agent-skills/main/skills/android-kotlin-testing/SKILL.md | MIT | Фейки вместо моков, детерминированные тесты ViewModel/движка |
| 7 | `test-driven-development` | `GuillemRoca/agent-skills-android` | https://raw.githubusercontent.com/GuillemRoca/agent-skills-android/main/skills/test-driven-development/SKILL.md | MIT | Red-Green-Refactor для парсеров и пайплайна; тесты как спецификация |
| 8 | `security-and-hardening` | `GuillemRoca/agent-skills-android` | https://raw.githubusercontent.com/GuillemRoca/agent-skills-android/main/skills/security-and-hardening/SKILL.md | MIT | Шелл-инъекции (единый `ShellQuote`), fail-closed валидация payload, минимизация секретов/логов |
| 9 | `java-junit` | `github/awesome-copilot` | https://raw.githubusercontent.com/github/awesome-copilot/main/skills/java-junit/SKILL.md | MIT | Дисциплина JUnit-тестов: детерминизм, без sleep/сети, понятные assert-сообщения (адаптировано под JUnit 4) |

Дополнительные файлы, загруженные вместе со скилом `android-kotlin-architecture`
(чтобы ссылки из SKILL.md не вели в пустоту):
`references/00-banned-antipatterns.md`, `references/01-architecture.md`,
`references/04-coroutines-flow.md`, `references/11-testing.md`,
`references/13-release-checklist.md` — из того же репозитория
`haidrrrry/compose-kotlin-agent-skills` (MIT).

## Проверка лицензий

Лицензии проверены через GitHub API (`/repos/{owner}/{repo}` → `license.spdx_id`) и
сохранены в `.opencode/skills/`:

- `LICENSE-awesome-android-agent-skills.txt` — Apache License 2.0 (new-silvermoon/awesome-android-agent-skills)
- `LICENSE-compose-kotlin-agent-skills.txt` — MIT (haidrrrry/compose-kotlin-agent-skills)
- `LICENSE-agent-skills-android.txt` — MIT (GuillemRoca/agent-skills-android)
- `LICENSE-awesome-copilot.txt` — MIT (github/awesome-copilot)

## Как применено в коде (кратко)

- **MVVM/UDF**: `RootUiState` — единственный immutable snapshot (статус, стадия, шаги,
  прогресс, логи, устройство, ошибка, настройки). UI только рендерит `state` и вызывает
  методы ViewModel; никакой логики пайплайна в UI.
- **ViewModel**: `_state` приватный `MutableStateFlow`, наружу `StateFlow`; все изменения
  через `_state.update { it.copy(...) }`; работа только в `viewModelScope` (в тестах —
  явно инжектируемый scope); никакого `GlobalScope`.
- **Coroutines**: `CancellationException` всегда пробрасывается; блокирующие ожидания
  процесса — `runInterruptible(ioDispatcher)`; таймауты — `withTimeoutOrNull` только на
  границе команды; диспетчеры инжектируются в конструкторы.
- **Тестируемость**: вся логика разбора/классификации/KO-биндинга — чистые функции и
  классы без Android API; `ShellExecutor` абстрагирует Shizuku; `FakeShellExecutor` и
  `MapPayloadSource` позволяют прогонять весь пайплайн в JVM unit-тестах.
- **Безопасность**: все пути и аргументы команд проходят через `ShellQuote.quote()`;
  payload валидируется fail-closed (ELF-заголовки, обязательные ключи профиля, маркеры
  `stage.sh`, SHA-256 после записи); «опасные» шаги (UAF) отделены от read-only и
  помечаются `bootConsumed`; отмена не убивает запущенную цепочку.

## Примечание

Скилы `adaptive`, `android-cli`, `android-gradle-logic`, `android-intent-security`,
`compose-*`, `edge-to-edge`, `gradle-*`, `jetpack-compose-performance`,
`kotlin-api-design`, `kotlin-concurrency-and-flow`, `testing-setup` появились в
`.opencode/skills/` не от агента №3 (установлены параллельно другим агентом/родителем);
из них при проектировании ядра использованы принципы `kotlin-concurrency-and-flow`
(владение scope, отмена, `StateFlow`) и `kotlin-api-design` (владелец функции,
маленькие типы, без лишних extension-функций).
