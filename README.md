<p align="center">
  <img src="docs/screenshots/cover.png" alt="OneTap Root — временный root до перезагрузки в Material 3" width="100%">
</p>

<p align="center">
  <a href="https://github.com/kollakek1/onetap-root/releases/latest"><img src="https://img.shields.io/github/v/release/kollakek1/onetap-root?include_prereleases&style=for-the-badge&logo=github&label=release" alt="Release"></a>
  <img src="https://img.shields.io/badge/license-MIT-3ddc84?style=for-the-badge" alt="License MIT">
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.0.21">
  <img src="https://img.shields.io/badge/Compose-Material%203-006874?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3">
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/device-iQOO%20Neo10%20PD2425-1f6feb?style=for-the-badge" alt="iQOO Neo10 PD2425">
</p>

<h3 align="center">Временный root до перезагрузки — в одно касание</h3>
<p align="center">
  Material 3 / Material You приложение и нативный harness для CVE-2026-99491 (Wacom UAF) с загрузкой KernelSU LKM.<br>
  Без разблокировки bootloader · без прошивки · без изменения <code>/system</code> · без стирания данных.
</p>

<p align="center">
  <a href="https://github.com/kollakek1/onetap-root/releases/latest"><b>⬇️ Скачать APK</b></a>
  &nbsp;·&nbsp;
  <a href="#-ограничения-и-предупреждения-прочитать-обязательно"><b>⚠️ Ограничения</b></a>
  &nbsp;·&nbsp;
  <a href="docs/INTEGRATION.md"><b>📘 Интеграция</b></a>
  &nbsp;·&nbsp;
  <a href="docs/ROOT-PIPELINE.md"><b>🔧 Пайплайн</b></a>
  &nbsp;·&nbsp;
  <a href="docs/design-m3.md"><b>🎨 Дизайн</b></a>
</p>

---

> [!CAUTION]
> **Проект экспериментальный и временный.** Root действует только до перезагрузки и только на
> iQOO Neo10 (PD2425) со сборкой `PD2425_A_17.2.15.3.W10` / ядром
> `6.1.172-android14-11-maybe-dirty`. Используется kernel UAF и обход вендорской защиты
> `hooks_defend` — возможны panic/перезагрузка. Полный список ограничений —
> [ниже](#-ограничения-и-предупреждения-прочитать-обязательно).

## ✨ Возможности

- **Мастер подключения Shizuku** — приложение сразу при старте проверяет Shizuku (установлен /
  запущен / есть разрешение) и само открывает пошаговый онбординг: объясняет, зачем нужен
  Shizuku, показывает живой статус, кнопки «Установить Shizuku», «Открыть Shizuku»,
  «Беспроводная отладка», «Разрешить доступ», копирование ADB-команды и автообновление статуса
  (опрос + `ON_RESUME`). На главной — компактная карточка статуса Shizuku.
- **One Tap Root** — большая hero-кнопка с подтверждением, понятным таймлайном из 6 шагов и
  живой лог-консолью.
- **Управление Xposed-модулями (Vector) с root** — вкладка «Модули»: динамическое обнаружение
  **любых** установленных LSPosed/Vector-модулей (по `META-INF/xposed/module.prop`,
  `java_init.list`, `scope.list` и legacy `assets/xposed_*`), включение/выключение в Vector,
  полноценный редактор scope (запрошенные модулем приложения + все установленные приложения с
  поиском, `system` для system_server и поддержка `staticScope`), «Выдать запрошенные»,
  «Подружить все модули с системой» (enable + scopes + выдача root модулям + чистая мягкая
  перезагрузка) и отдельная мягкая перезагрузка. Настройки твиков внутри модулей не изменяются.
- **Root-доступ приложений (KernelSU)** — экран выдачи/отзыва KernelSU-root (`allow_su`) для
  установленных приложений (ZeroXware/OriginRE, LiquidVivo и др.), встроенный официальный
  KernelSU Manager и нативный helper для профилей приложений; root сохраняется по `boot_id`,
  Vector-демон поднимается автоматически, если после временного рута он ещё не запущен.
- **Мягкая перезагрузка после получения Root** — опциональный тумблер в «Настройках →
  Автоматизация» (по умолчанию выключен). Сразу после успешного получения root приложение
  запрашивает чистую мягкую перезагрузку Android userspace: останавливает устаревшие
  Vector/Zygisk-демоны и вызывает `ksud soft-reboot` через root-shell Shizuku. Система заново
  поднимает userspace и подхватывает всё сразу — скрипты KernelSU-модулей (например, Kolla
  Fullscreen AOD), Vector, Xposed-модули и выданные root-доступы; временный root сохраняется.
- **Автозапуск после перезагрузки** — опциональный тумблер «Автозапуск после перезагрузки»
  (EN: «Auto root after reboot», по умолчанию выключен). После холодной загрузки
  `BOOT_COMPLETED` поднимает foreground-сервис
  (`foregroundServiceType="specialUse"`, обязателен для Android 15 / targetSdk 35), который ждёт
  готовности Shizuku, сам запускает пайплайн получения root и показывает ход выполнения (стадия
  + процент) в ongoing-уведомлении, а по завершении — итог в уведомлении (успех / ошибка /
  пропуск). Нужен запущенный Shizuku с выданным OneTap Root разрешением; на Android 13+ для
  видимости уведомления нужно разрешение `POST_NOTIFICATIONS` (запрашивается при включении
  тумблера; сам сервис работает и без него). На OriginOS разрешите автозапуск OneTap Root
  (iManager → Автозапуск), иначе система может заблокировать boot-сервис. Автозапуск дружит с
  мягкой перезагрузкой после root: после успеха выполняется ровно один чистый soft reboot, а
  `boot_id` при soft reboot не меняется, поэтому повторного эксплойта и петли перезагрузок нет.
  После холодной перезагрузки `boot_id` новый — автозапуск срабатывает снова. Одна попытка на
  загрузку, без автоматических повторов; при неудаче soft reboot не выполняется.
- **Material 3 / Material You** — dynamic color на Android 12+, фирменная fallback-палитра
  (deep teal), светлая/тёмная/системная тема, edge-to-edge, RU/EN локализация.
- **Карточка устройства** — модель, Android, build, ядро, SELinux и статус поддержки. Базовые данные читаются локально (Build + Os.uname()), поэтому карточка заполнена даже до выдачи разрешения Shizuku.
- **Пайплайн под капотом** — проверка устройства → KASLR slide → привязка `ko_bound.ko` /
  `hd_bound.ko` под текущий slide → UAF-цепочка → SELinux permissive window → снятие
  `hooks_defend` gate → загрузка KernelSU LKM → `su -c id` → возврат `Enforcing`.
- **Безопасные дефолты** — `allowBackup=false`, один exported launcher-компонент, Shizuku
  запрашивается только при наличии, payload валидируется по контракту (ELF, ключи
  `target.conf`, маркеры `stage.sh`).
- **Документация** — пайплайн, контракт payload, дизайн-система и отчёт о проверке.

## 📸 Скриншоты

> Рендеры `@Preview` реальных Compose-экранов (RU, light/dark). На устройстве UI ещё не
> снимался — телефон был отключён от ADB сразу после подтверждения рута.

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/home-idle-light.png" width="260" alt="Главная — ожидание"><br><sub><b>Главная</b> · ожидание</sub></td>
    <td align="center"><img src="docs/screenshots/home-running-light.png" width="260" alt="Выполнение"><br><sub><b>Выполнение</b> · UAF-цепочка</sub></td>
    <td align="center"><img src="docs/screenshots/home-success-dark.png" width="260" alt="Успех"><br><sub><b>Успех</b> · Root активен</sub></td>
    <td align="center"><img src="docs/screenshots/home-failure-dark.png" width="260" alt="Ошибка"><br><sub><b>Ошибка</b> · диагностика</sub></td>
  </tr>
</table>

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/settings-light.png" width="240" alt="Настройки — светлая тема"><br><sub><b>Настройки</b> · Material You</sub></td>
    <td align="center"><img src="docs/screenshots/settings-dark.png" width="240" alt="Настройки — тёмная тема"><br><sub><b>Настройки</b> · тёмная тема</sub></td>
    <td align="center"><img src="docs/screenshots/about-light.png" width="240" alt="О приложении"><br><sub><b>О приложении</b> · кредиты</sub></td>
    <td align="center"><img src="docs/screenshots/app-running-english-dark.png" width="240" alt="English, выполнение"><br><sub><b>English</b> · выполнение</sub></td>
  </tr>
</table>

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/setup-permission-light.png" width="240" alt="Мастер Shizuku — нужно разрешение"><br><sub><b>Мастер Shizuku</b> · нужно разрешение</sub></td>
    <td align="center"><img src="docs/screenshots/setup-not-running-english.png" width="240" alt="Shizuku setup — not running (EN)"><br><sub><b>Shizuku setup</b> · not running (EN)</sub></td>
    <td align="center"><img src="docs/screenshots/setup-not-installed-dark.png" width="240" alt="Мастер Shizuku — не установлен"><br><sub><b>Мастер Shizuku</b> · не установлен</sub></td>
    <td align="center"><img src="docs/screenshots/setup-ready-dark.png" width="240" alt="Мастер Shizuku — готово"><br><sub><b>Мастер Shizuku</b> · готово</sub></td>
  </tr>
</table>

<details>
<summary><b>Ещё скриншоты</b> (диалог подтверждения, история, главная целиком)</summary>
<br>
<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/confirm-root-dialog.png" width="230" alt="Диалог подтверждения"><br><sub>Подтверждение запуска</sub></td>
    <td align="center"><img src="docs/screenshots/history-light.png" width="230" alt="История"><br><sub>История запусков</sub></td>
    <td align="center"><img src="docs/screenshots/app-idle-light.png" width="230" alt="Главная целиком"><br><sub>App shell · Главная</sub></td>
  </tr>
</table>
</details>

## ⚙️ Как это работает

```mermaid
flowchart LR
    A["Shizuku / ADB shell<br/>uid 2000"] --> B["Проверка устройства<br/>PD2425 · 6.1.172 · 17.2.15.3.W10"]
    B --> C["Калибровка<br/>KASLR slide + привязка KO"]
    C --> D["UAF Wacom<br/>cred → uid 0 · full caps"]
    D --> E["SELinux Permissive<br/>окно selinux_state − 7"]
    E --> F["gate: hooks_defend<br/>module_notify_list + kprobe load_module"]
    F --> G["KernelSU LKM<br/>loadko ko_bound.ko"]
    G --> H["Enforcing restored<br/>su -c id → u:r:ksu:s0"]
```

1. **Калибровка.** `wacom99491 leak --profile target.conf` (read-only) получает KASLR slide.
   `KoBinder` (порт `patch_ko.js` + `bind_helper.js` на Kotlin) привязывает `ko_src.ko` и
   `hd_src.ko` к текущему slide.
2. **UAF-цепочка.** `wacom99491 run` находит `cred` дочернего процесса и патчит его на
   `uid=0` + `cap_bset=0x1ffffffffff`, открывает SELinux permissive window и будит child.
3. **Vendor gate.** `stage.sh` (uid 0) копирует `ksud` в `/data/adb/ksud`, вызывает
   `wacom99491 gate`: очищает `module_notify_list`, находит в `kprobe_table` агрегированный
   kprobe на `load_module` и обнуляет `pre_handler` у `hooks_defend`. `init_module`-проба
   перестаёт возвращать `EPERM` (`ENOEXEC` на мусоре = gate открыт).
4. **KernelSU.** `loadko ko_bound.ko allow_shell=1` → `kernelsu` Live в `/proc/modules`.
5. **Финал.** `Enforcing` возвращается, `su -c id` даёт `uid=0(root) context=u:r:ksu:s0`.

Подробные диаграммы и коды ошибок — в [docs/ROOT-PIPELINE.md](docs/ROOT-PIPELINE.md).

## ⚠️ Ограничения и предупреждения (прочитать обязательно)

1. **Root только временный, до перезагрузки (per-boot).** После ребута KernelSU и `su`
   исчезают; цепочку нужно запускать заново. Постоянного root, установки в `/system` или
   сохранения между загрузками нет.
2. **Только одна конкретная модель и сборка:**
   - iQOO Neo10: `PD2425` / `V2425A`;
   - OriginOS 7 / Android 17;
   - build `PD2425_A_17.2.15.3.W10`;
   - kernel `6.1.172-android14-11-maybe-dirty` (SPL 2026-12-01).
   Профиль `target.conf`, `ksyms.txt`, vermagic и смещения KO привязаны к этому ядру.
   На других устройствах, сборках или после OTA/обновления безопасности **ничего не
   гарантируется**: нужна новая калибровка из `boot.img`, а исправленная уязвимость или
   изменённый `hooks_defend` могут полностью сломать цепочку.
3. **Нужен shell uid 2000 через Shizuku или ADB.** Само приложение — обычный sandbox-процесс и
   не имеет доступа к `/dev/uhid` и tracefs. Без Shizuku движок вернёт `SHIZUKU_UNAVAILABLE`.
4. **Kernel UAF + обход вендорской защиты.** Возможны panic, перезагрузка, нестабильность
   USB/ввода или зависание процесса. Использовать только на своём устройстве и на свой риск;
   перед запуском сделайте бэкап. Дисциплина: одна попытка на загрузку; после неудачного
   post-UAF прогона — перезагрузка; «припаркованные» процессы с пропатченными creds не убивать.
5. **KernelSU LKM загружается вручную.** APK менеджера KernelSU (`me.weishu.kernelsu`) в
   комплект не входит; часть функций/модулей/overlayfs может быть недоступна. Проверено:
   `kernelsu` Live и `su -c id` из shell/ADB (`u:r:ksu:s0`, capabilities `0xffffffff`).
6. **SELinux на время прогона переводится в Permissive** и в конце возвращается в `Enforcing`.
   При аварийном завершении/зависании устройство может остаться в Permissive до перезагрузки.
7. **Приложение не проверено end-to-end на устройстве.** Нативный payload проверен вручную из
   `adb shell`; APK собран и покрыт unit-тестами, но реальный запуск из UI через Shizuku
   (включая on-device привязку KO и staged-копирование) нужно проверить на телефоне.
   Debug/release сборка подписана debug-keystore — это не production-подпись.
8. **Никакой разблокировки bootloader, прошивки, записи в `/system` или стирания данных.**
   Всё обратимо перезагрузкой; однако гарантий сохранности данных при kernel-эксплойте нет.
9. **Исследовательское/образовательное использование.** Не запускать на чужих устройствах, не
   распространять для атак. Уязвимость может быть закрыта обновлением; проект не несёт
   ответственности за «кирпич», потерю данных, отказ гарантии или нарушение законодательства.
10. **Ограничения калибровки:** встроен только профиль под `17.2.15.3.W10`. Загрузка
    произвольного `boot.img`/OTA и автоматическая калибровка в UI пока не реализованы
    (см. [docs/INTEGRATION.md](docs/INTEGRATION.md)).
11. **Автозапуск после перезагрузки — только на поддерживаемой сборке и при готовом Shizuku.**
    Штатный `BOOT_COMPLETED` приходит только после холодной загрузки; после мягкой перезагрузки
    автозапуск не нужен (root уже активен). Если Shizuku не запущен за 10 минут или не выдано
    разрешение, автозапуск пропускается с уведомлением, повторного запуска в этой загрузке нет.
    На Android 13+ без разрешения на уведомления прогресс не отображается в шторке, но
    foreground-сервис и пайплайн продолжают работать.

## 🚀 Установка и сборка

**Готовый APK:** [Releases → `v0.1.0-alpha`](https://github.com/kollakek1/onetap-root/releases/tag/v0.1.0-alpha)
(`app-release.apk`, подписан debug-keystore).

**Из исходников** (нужны JDK 17 и Android SDK: `platforms;android-35`, `build-tools;35.0.0`):

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
.\gradlew.bat --console=plain --no-daemon assembleDebug
.\gradlew.bat --console=plain --no-daemon testDebugUnitTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Путь к SDK — в `local.properties`
(`sdk.dir=...`).

**Использование:**
1. Открыть OneTap Root — приложение сразу проверит Shizuku и, если он не готов, откроет
   **мастер подключения Shizuku** с пошаговой инструкцией (установка → запуск через Wireless
   debugging или ADB → выдача разрешения).
2. Нажать «Разрешить доступ к Shizuku» и подтвердить системный диалог; статус обновится сам.
3. Когда Shizuku готов — «Продолжить к One Tap Root» → «One Tap Root» → подтвердить.
4. После успеха: `su -c id` из ADB/терминала → `uid=0(root) context=u:r:ksu:s0`.
5. По желанию — «Настройки → Автоматизация»: «Мягкая перезагрузка после получения Root»
   (сразу применить root: AOD, модули, Vector, Xposed) и «Автозапуск после перезагрузки»
   (получать временный root автоматически после каждого холодного старта). Оба тумблера по
   умолчанию выключены.

Без Shizuku приложение всё равно показывает карточку устройства, но кнопка запуска root
заблокирована с подсказкой «Сначала подключите Shizuku».

## 🧱 Структура репозитория

```
OneTapRoot/
├─ app/src/main/java/com/onetap/root/
│  ├─ MainActivity.kt           # host: ViewModel + UiBridge + OneTapRootApp
│  ├─ core/                     # модели, engine, shell (Shizuku), KoBinder, ViewModel
│  └─ ui/                       # Material 3 тема, компоненты, экраны, строки RU/EN
├─ app/src/main/assets/payload/ # wacom99491, target.conf, ksyms.txt, ksud, stage.sh,
│                               # ko_src.ko, hd_src.ko, ko.properties
├─ app/src/test/                # 221 JVM unit-тест (ядро, ViewModel, auto-root, UiBridge)
├─ native/p99491/               # исходники нативного harness (C, hd/vrhd.c)
├─ docs/                        # ROOT-PIPELINE.md, INTEGRATION.md, design-m3.md,
│                               # screenshots/, skills-*.md
└─ gradlew.bat                  # Gradle wrapper 8.9 (AGP 8.7.3, Kotlin 2.0.21, JDK 17)
```

## 📦 Payload (`assets/payload`)

| Файл | Назначение | SHA-256 |
|---|---|---|
| `wacom99491` | нативный harness (исправленный `build_profile_check`, gate по bucket `kprobe_table`) | `411dd299…65d222` |
| `target.conf` | профиль под 17.2.15.3.W10 (+ `sym_modules`) | `ca3d72e8…1547ec` |
| `ksyms.txt` | kallsyms из boot.img | `92ff0b57…088af0e` |
| `ksud` | KernelSU daemon (`su`/`ksud`) | `08f891d2…33bc4` |
| `stage.sh` | uid-0 stage: cap check, `gate`, `loadko ko_bound.ko`, Enforcing | `6230aaab…c37bbe` |
| `ko_src.ko` | несвязанный KernelSU LKM | `47bca54a…d4c10d` |
| `hd_src.ko` | `vrhd.ko` helper (GPL-2.0-only) | `49032923…59072` |
| `ko.properties` | `module_size=1088`, vermagic, release | `7025a9f9…62d6e3` |

## 🧪 Проверки

| Проверка | Статус |
|---|---|
| Нативный рут на iQOO Neo10 `PD2425_A_17.2.15.3.W10` (через ADB shell) | ✅ `kernelsu` Live, `su -c id` → `uid=0(root) u:r:ksu:s0`, `Enforcing` |
| `assembleDebug` / `assembleRelease` | ✅ `BUILD SUCCESSFUL` |
| JVM unit-тесты (JUnit 4; ядро, ViewModel, auto-root, UiBridge) | ✅ 221 / 221 |
| Compose `@Preview` рендеры | ✅ 41 preview (light/dark, RU/EN) |
| E2E из APK через Shizuku | ⏳ не проверено на устройстве |

## 🗺️ Roadmap

- [ ] E2E-прогон APK на устройстве через Shizuku.
- [ ] Персистентная история запусков и `dynamicColor` в `AppSettings`.
- [ ] Калибровка профиля из локального `boot.img` / OTA (порт `calib/*` из VivoRoot).
- [ ] Установка/обнаружение менеджера KernelSU, отображение версии и модулей.
- [ ] Release-подпись своим keystore, CI (сборка + тесты + lint).

## 🙏 Благодарности и лицензии

- **Код приложения и модификации harness** — **MIT** ([LICENSE](LICENSE)).
- **Нативный harness** `native/p99491/` — MIT, производная от
  [YOUIMARK/cve-2026-99491-vivo-x100s-temproot](https://github.com/YOUIMARK/cve-2026-99491-vivo-x100s-temproot)
  и [VivoRoot](https://github.com/aoxzh/VivoRoot) ([native/p99491/LICENSE](native/p99491/LICENSE)).
- **`vrhd.ko`** (`hd_src.ko`, `native/p99491/hd/`) — **GPL-2.0-only**.
- **KernelSU** (`ksud`, `ko_src.ko`) — **GPL-2.0**.
- **Shizuku API, AndroidX, Jetpack Compose, Material 3** — Apache-2.0.
- **Agent Skills** (только для разработки) — списки и лицензии в
  [docs/skills-installed.md](docs/skills-installed.md),
  [docs/skills-installed-ui.md](docs/skills-installed-ui.md),
  [docs/skills-installed-core.md](docs/skills-installed-core.md).

Подробности — в [NOTICE.md](NOTICE.md) и [docs/INTEGRATION.md](docs/INTEGRATION.md).
