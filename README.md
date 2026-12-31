# OneTap Root

OneTap Root — Android-приложение (Kotlin, Jetpack Compose, Material 3 / Material You) и нативный
harness для **временного root до перезагрузки** на iQOO Neo10 через CVE-2026-99491 (Wacom
sibling `touch_input` UAF) с загрузкой KernelSU LKM. Bootloader не разблокируется, разделы не
прошиваются, `/system` не изменяется, данные не стираются.

> **Статус:** нативный harness и цепочка `leak → UAF → cred uid 0 → SELinux permissive →
> hooks_defend gate → KernelSU LKM → su` проверены на реальном устройстве (iQOO Neo10 PD2425,
> build `PD2425_A_17.2.15.3.W10`): `kernelsu` Live в `/proc/modules`,
> `su -c id` → `uid=0(root) context=u:r:ksu:s0`, SELinux возвращён в `Enforcing`.
> Android-приложение собирается (`assembleDebug`), 137 JVM unit-тестов проходят.
> **Полный E2E-прогон из самого APK через Shizuku на устройстве ещё не выполнялся** (телефон был
> отключён от ADB сразу после подтверждения рута) — это первый шаг проверки на железе.

---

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
   На других устройствах, других сборках или после OTA/обновления безопасности **ничего не
   гарантируется**: потребуется новая калибровка из `boot.img` (код калибратора в планах), а
   исправленная уязвимость или изменённый `hooks_defend` могут полностью сломать цепочку.
3. **Нужен shell uid 2000 через Shizuku или ADB.** Само приложение — обычный sandbox-процесс и
   не имеет доступа к `/dev/uhid` и tracefs. Запуск идёт через Shizuku (приложение Shizuku
   должно быть установлено, запущено и ему выдано разрешение) либо вручную из `adb shell`.
   Без Shizuku движок вернёт `SHIZUKU_UNAVAILABLE`.
4. **Эксплойт использует kernel UAF и обход вендорской защиты `hooks_defend`.** Возможны
   падение ядра (panic), перезагрузка, нестабильность USB/ввода или зависание процесса.
   Использовать только на своём устройстве и на свой риск; перед запуском сделайте бэкап.
   Дисциплина: одна попытка на загрузку; после неудачного post-UAF прогона — перезагрузка, а не
   повтор в той же загрузке; «припаркованные» процессы с пропатченными creds не убивать.
5. **KernelSU LKM загружается вручную.** APK менеджера KernelSU (`me.weishu.kernelsu`) в
   комплект не входит; часть функций/модулей/overlayfs может быть недоступна в такой
   временной LKM-конфигурации. Проверено: `kernelsu` Live и `su -c id` из shell/ADB
   (домен `u:r:ksu:s0`, capabilities `0xffffffff`).
6. **SELinux на время прогона переводится в Permissive** (окно через `selinux_state - 7`) и в
   конце возвращается в `Enforcing`. Если прогон аварийно завершится/зависнет, устройство может
   остаться в Permissive до перезагрузки.
7. **Приложение не проверено end-to-end на устройстве.** Нативный payload проверен вручную из
   `adb shell`; APK собран и покрыт unit-тестами, но реальный запуск из UI через Shizuku
   (включая on-device привязку KO и staged-копирование) нужно проверить на телефоне.
   Debug/release сборка подписана debug-keystore — это не production-подпись.
8. **Никакой разблокировки bootloader, прошивки, записи в `/system` или стирания данных.**
   Всё обратимо перезагрузкой; однако гарантий сохранности данных при kernel-эксплойте нет.
9. **Исследовательское/образовательное использование.** Не запускать на чужих устройствах, не
   распространять для атак. Уязвимость может быть закрыта обновлением; проект не несёт
   ответственности за «кирпич», потерю данных, банковские приложения, отказ гарантии или
   нарушение законодательства.
10. **Ограничения калибровки:** встроен только профиль под `17.2.15.3.W10`. Загрузка
    произвольного `boot.img`/OTA и автоматическая калибровка в UI пока не реализованы
    (см. `docs/INTEGRATION.md`).

---

## Что умеет приложение

- **Dashboard (Material 3):** карточка устройства (модель, Android, ядро, build, SELinux),
  статус root, большая кнопка «One Tap Root» с диалогом подтверждения, таймлайн шагов
  (`Проверка устройства → Калибровка ядра → UAF-цепочка → Открытие vendor gate → Загрузка
  KernelSU → Проверка root`), лог-консоль, результат, предупреждение «root только до перезагрузки».
- **Settings:** тема (системная/светлая/тёмная), Material You dynamic color, язык RU/EN.
- **About / History / Help:** версия, кредиты, история запусков (в памяти), ограничения.
- **Core:** модели состояния, `RootEngine`/`DefaultRootEngine`, `ShellExecutor` (Shizuku через
  reflection + fallback), `RootViewModel` (StateFlow), парсинг логов `P99491_*` / `[stage]` /
  `STAGE_OK`, on-device привязка KO (`KoBinder` — порт `patch_ko.js` + `bind_helper.js`).
- **Payload** лежит в `app/src/main/assets/payload/` и валидируется `PayloadContract`.

## Структура репозитория

```
OneTapRoot/
├─ app/src/main/java/com/onetap/root/
│  ├─ MainActivity.kt          # host: ViewModel + UiBridge + OneTapRootApp
│  ├─ core/                    # модели, engine, shell (Shizuku), KoBinder, ViewModel
│  └─ ui/                      # Material 3 тема, компоненты, экраны, строки RU/EN
├─ app/src/main/assets/payload/ # wacom99491, target.conf, ksyms.txt, ksud, stage.sh,
│                               # ko_src.ko, hd_src.ko, ko.properties
├─ app/src/test/               # 137 JVM unit-тестов ядра
├─ native/p99491/              # исходники нативного harness (C, hd/vrhd.c)
├─ docs/                       # ROOT-PIPELINE.md, INTEGRATION.md, design-m3.md, skills-*.md
└─ gradlew.bat                 # Gradle wrapper 8.9 (AGP 8.7.3, Kotlin 2.0.21, JDK 17)
```

## Сборка

Требования: JDK 17, Android SDK (`platforms;android-35`, `build-tools;35.0.0`), путь к SDK в
`local.properties` (`sdk.dir=...`).

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
.\gradlew.bat --console=plain --no-daemon assembleDebug
.\gradlew.bat --console=plain --no-daemon testDebugUnitTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

> Если `java` в PATH — JDK 25 (как на машине разработки), задайте `JAVA_HOME` на JDK 17 или
> раскомментируйте `org.gradle.java.home` в `gradle.properties`. Release сейчас подписан
> debug-keystore (см. `app/build.gradle.kts`) — для публикации нужен свой keystore.

## Использование

1. Установить и запустить Shizuku (через ADB/беспроводную отладку), выдать приложению
   разрешение Shizuku.
2. Установить APK, открыть OneTap Root, нажать «One Tap Root» и подтвердить.
3. Приложение:
   - проверит устройство и ядро (`uname -r`, build, SELinux);
   - зальёт payload в `/data/local/tmp/onetap/` через shell;
   - получит KASLR slide (`wacom99491 leak`), привяжет `ko_src.ko`/`hd_src.ko` под slide;
   - запустит `wacom99491 run --stage stage.sh --expect-slide <slide>`;
   - stage (uid 0) обнулит `module_notify_list`, найдёт kprobe `load_module` в
     `kprobe_table` (включая агрегированный kprobe) и обнулит `pre_handler` у
     `hooks_defend`, загрузит `ko_bound.ko` (KernelSU), вернёт `Enforcing`, напишет `STAGE_OK`;
   - проверит `kernelsu` в `/proc/modules` и `su -c id`.
4. После успеха: `su -c id` из ADB/терминала → `uid=0(root) context=u:r:ksu:s0`.

Ручной запуск из ADB (как проверялось на устройстве):

```sh
adb shell
cd /data/local/tmp/iq15/99491c/work
../tools/wacom99491 leak --profile target.conf
# (привязать KO под полученный slide)
../tools/wacom99491 run --profile target.conf --stage stage.sh --expect-slide 0x...
```

## Payload (assets/payload)

| Файл | Назначение | SHA-256 |
|---|---|---|
| `wacom99491` | нативный harness (исправленный `build_profile_check`, режимы `gate`/`kprobe` bucket) | `411dd29945323ac9267a0179ecc34057800a3afac94f3c18cf3d0e58b565d222` |
| `target.conf` | профиль под 17.2.15.3.W10 (+ `sym_modules`) | `ca3d72e850f897e38cc841c347b12f54cd2ff9e380eb8eb6521aeac7881547ec` |
| `ksyms.txt` | kallsyms из boot.img | `92ff0b574eefecfa0f686cdbd63232a4fee93e0afaa03619fb9073546088af0e` |
| `ksud` | KernelSU daemon (`su`/`ksud`) | `08f891d2a58e530458d9ee0554734a351449a9b9b5929fe30287fc728b133bc4` |
| `stage.sh` | uid-0 stage: cap check, `gate`, `loadko ko_bound.ko`, Enforcing | `6230aaaba494083b9123a2a893ea7d45e82778c799ad7e27f885f56041c37bbe` |
| `ko_src.ko` | несвязанный KernelSU LKM | `47bca54a1312e160545e526aad6a76fe0f8e6748cc155cbdcae0344a22d4c10d` |
| `hd_src.ko` | `vrhd.ko` helper (GPL-2.0-only) | `490329232bbdd6dc263a4e15e4472940c4b5576764d7259658b9d97b8e359072` |
| `ko.properties` | `module_size=1088`, vermagic, release | `7025a9f9588921de00965421f7808332b0edfb47e353a50d0653c75d5662d6e3` |

## Лицензии и кредиты

- Код приложения и модификации harness — **MIT** (`LICENSE`).
- Нативный harness `native/p99491/` — MIT; производная от
  [YOUIMARK/cve-2026-99491-vivo-x100s-temproot](https://github.com/YOUIMARK/cve-2026-99491-vivo-x100s-temproot)
  и [VivoRoot](https://github.com/aoxzh/VivoRoot) (см. `native/p99491/LICENSE` и `NOTICE.md`).
- `vrhd.ko` (`hd_src.ko`, `native/p99491/hd/`) — **GPL-2.0-only** (`native/p99491/hd/LICENSE`).
- `ksud` и `ko_src.ko` — **KernelSU**, GPL-2.0; бинарники включены в payload как есть.
- Shizuku API, AndroidX, Jetpack Compose, Material 3 — Apache-2.0.
- Установленные Agent Skills перечислены в `docs/skills-installed*.md`; их лицензии (Apache-2.0 /
  MIT) сохранены в `.opencode/skills/` (локально, не в git).

Подробности — в [NOTICE.md](NOTICE.md) и [docs/INTEGRATION.md](docs/INTEGRATION.md).
