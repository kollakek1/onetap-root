# OneTap Root — план интеграции рабочего эксплойта в приложение

Документ описывает, как нативный рабочий пайплайн CVE-2026-99491 (Wacom UAF → cred patch →
vendor gate → KernelSU LKM → `su`) упакован в Kotlin-ядро `com.onetap.root.core` и как
соединить его с UI, payload-ассетами и Shizuku. Схема стадий и маркеров —
в [`ROOT-PIPELINE.md`](ROOT-PIPELINE.md).

Целевое устройство: **iQOO Neo10 (PD2425 / V2425A)**, OriginOS 7 / Android 17, build
`PD2425_A_17.2.15.3.W10`, kernel `6.1.172-android14-11-maybe-dirty`. Root временный — до
перезагрузки; bootloader не разблокируется, данные не стираются.

---

## 1. Что уже работает (эталонная цепочка)

Проверено на устройстве (см. `work/run_diag_local.log`, `work/stage_new.sh`,
`work/out_new/`, `work/iq15_work/`, `work/bind_cur/`):

1. `wacom99491 leak --profile target.conf` (uid 2000, read-only) отдаёт KASLR slide
   (`P99491_SLIDE=0x...`, выровнен на 2 МиБ).
2. На хосте (или теперь на устройстве, см. §5) `patch_ko.js` + `bind_helper.js` привязывают
   `ko_src.ko` → `ko_bound.ko` и `vrhd.ko` → `hd_bound.ko` под этот slide.
3. `wacom99491 run --profile target.conf --stage stage.sh --expect-slide <slide>`:
   parent (uid 2000) ловит slide, патчит creds дочернего процесса (uid 0, full caps),
   открывает SELinux permissive; child (uid 0) исполняет `stage.sh`.
4. `stage.sh` (рабочая версия — **`work/stage_new.sh`**, не старая `apk312/.../stage.sh` без
   вызова `gate`!): проверяет `CapBnd`, кладёт `ksud` в `/data/adb/ksud`, вызывает
   `wacom99491 gate` (обнуляет `module_notify_list`, снимает kprobe `pre_handler` у
   `hooks_defend`, проверяет `init_module`-probe, поднимает `vrhd` helper), затем
   `wacom99491 loadko ko_bound.ko allow_shell=1`, ждёт `^kernelsu ` Live в `/proc/modules`,
   нормализует `/data/adb/ksu/*`, возвращает `Enforcing` и печатает `STAGE_OK`.
5. parent печатает `P99491_RUN_OK` / `P99491_RUN_FAIL` / `P99491_RUN_PARKED` /
   `P99491_RUN_TIMEOUT`; `runner.sh` пишет код выхода в `chain.done`.
6. Приложение независимо проверяет: `kernelsu` Live в `/proc/modules`, `su -c id` →
   `uid=0(root)`, `getenforce` → `Enforcing`.

Всё это теперь воспроизводится ядром на устройстве: staging → probe → leak → привязка KO →
detached-запуск → разбор логов → проверка.

---

## 2. Состав ядра (`app/src/main/java/com/onetap/root/core/`)

| Файл | Назначение |
|---|---|
| `model/DeviceInfo.kt` | Снимок устройства: `manufacturer/model/device`, `androidRelease/sdk`, `kernelRelease`, `buildFingerprint`, `selinuxEnforcing`, `rootActive` (+ `marketName`, `buildDisplay`, `displayName`, `isLoaded`) |
| `model/TargetSpec.kt` | Целевой профиль: `TargetSpec.IQOO_NEO_10_PD2425` (kernel `6.1.172-android14-11-maybe-dirty`, алиасы `PD2425`, `V2425A`, `iQOO Neo10`) |
| `model/RootStage.kt` | `RootStage` (IDLE, DEVICE_CHECK, CALIBRATION, UAF_CHAIN, VENDOR_GATE, LOAD_KERNELSU, VERIFY, DONE, FAILED), `RootStepState` (PENDING/RUNNING/DONE/FAILED/SKIPPED), `RootStep`, `RootSteps` (чистая логика шагов и прогресса) |
| `model/RootUiState.kt` | `LogLevel`, `LogLine`, `RootStatus` (IDLE/RUNNING/SUCCESS/ERROR), `RootErrorCode`, `RootError`, `RootUiState` |
| `model/AppSettings.kt` | `ThemeMode`, `AppLanguage`, `AppSettings` |
| `shell/ShellExecutor.kt` | Интерфейс: `isAvailable/ensureAvailable`, `exec`, `readFile`, `writeFile`, `isRootActive`, `readDeviceProps`; `ShellResult` (exitCode, output) |
| `shell/ShizukuTransport.kt` | Тонкий шов над Shizuku SDK + `ReflectiveShizukuTransport` (reflection, без compile-time зависимости) |
| `shell/ShizukuShellExecutor.kt` | Продовый `ShellExecutor` (uid 2000 через Shizuku): `sh -c`, стриминговая запись файлов + base64-fallback, `tail -c`, `su -c id`, `getprop` |
| `shell/FakeShellExecutor.kt` | Детерминированный in-memory `ShellExecutor` для unit-тестов и превью (виртуальная ФС, правила команд, `sha256sum`) |
| `shell/RootIdentity.kt`, `shell/ShellQuote.kt` | Распознавание `uid=0(root)`; единственная точка shell-экранирования |
| `data/DeviceInfoProvider.kt` | `DeviceInfoProvider`, `ShellDeviceInfoProvider`, `FakeDeviceInfoProvider` |
| `data/PayloadSource.kt` | Источник payload: `AssetPayloadSource` (`assets/payload/`), `DirectoryPayloadSource`, `MapPayloadSource` |
| `data/SettingsStore.kt` | `SettingsStore`, `InMemorySettingsStore`, `SharedPreferencesSettingsStore` |
| `engine/PayloadContract.kt` | Контракт payload: файлы, пути, режимы, валидации, шаблоны команд (`prepareDirs`, `probe`, `leak`, `runnerScript`, `launchCommand`, `sha256Command`, `rootIdCommand`) |
| `engine/TargetProfile.kt` | Парсинг `target.conf` + `ko.properties`, `KoBindParams`, `deriveVermagic` |
| `engine/KoBinder.kt` | Kotlin-порт `patch_ko.js` + `bind_helper.js`: привязка LKM и `vrhd.ko` под slide (in-memory, ELF64 AArch64) |
| `engine/ExitCodes.kt` | Коды выхода `wacom99491` / `stage.sh` |
| `engine/RootResultParser.kt` | Парсеры: slide, verdict, probe kv, `uid=0(root)`, `/proc/modules`, `chain.done`, `sha256sum` |
| `engine/RootLogClassifier.kt` | Классификация уровня строк, стадий, исхода (`RootOutcome`) и диагноза (`RootError`) |
| `engine/RootEngine.kt` | `RootEngine` (fun interface), `RootEvent`, `RootRunResult`, `RootEngineConfig` |
| `engine/DefaultRootEngine.kt` | Реализация пайплайна (см. `ROOT-PIPELINE.md`) |
| `RootViewModel.kt` | `ViewModel` + `StateFlow<RootUiState>`: `refreshDevice()`, `startRoot()`, `cancel()`, `reset()`, `dismissResult()`, `clearLogs()`, `setThemeMode()`, `setLanguage()` |
| `RootCore.kt` | Фабрика `createViewModel(context)` и `requestShizukuPermission()` |
| `bridge/UiBridge.kt` | Адаптер core → UI-контракт: `toHomeUiState()`, `toAppPreferences()`, `actions(viewModel)` |

Unit-тесты: `app/src/test/java/com/onetap/root/core/**` — 142 тестов (JUnit 4), см. §12.

---

## 3. Зависимости: что уже есть и что нужно добавить

`app/build.gradle.kts` уже содержит `lifecycle-viewmodel-compose:2.8.7` (тянет
`lifecycle-viewmodel-ktx` → `viewModelScope`), `kotlinx-coroutines-android:1.9.0`,
`junit:junit:4.13.2` — **ядро и тесты компилируются и проходят без единой правки gradle**.
Compose-зависимостей в `core/` нет (кроме импорта `com.onetap.root.ui.model` в
`bridge/UiBridge.kt`, который компилируется в модуле приложения).

Для **реальной работы** на устройстве нужно добавить (сейчас отсутствует):

```kotlin
// app/build.gradle.kts → dependencies
implementation("dev.rikka.shizuku:api:13.1.5")
implementation("dev.rikka.shizuku:provider:13.1.5")
```

и в `AndroidManifest.xml` (внутри `<application>`):

```xml
<provider
    android:name="rikka.shizuku.ShizukuProvider"
    android:authorities="${applicationId}.shizuku"
    android:multiprocess="false"
    android:enabled="true"
    android:exported="true"
    android:permission="android.permission.INTERACT_ACROSS_USERS_FULL" />
```

Опционально (для тестов корутин, если понадобится `runTest`/`Dispatchers.setMain`):

```kotlin
testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
```

Опционально для упаковки payload (ускоряет `AssetManager.open` для крупных файлов,
не обязательно — `AssetPayloadSource` читает и сжатые ассеты):

```kotlin
androidResources {
    noCompress += listOf("wacom99491", "ksud", "ko_src.ko", "hd_src.ko")
}
```

> Без `dev.rikka.shizuku:api` код **компилируется** (Shizuku вызывается через reflection),
> но `ShizukuShellExecutor.isAvailable()` всегда `false`, и движок вернёт
> `SHIZUKU_UNAVAILABLE` (retryable). Это сделано намеренно: ядро не зависит от того, когда
> агент №1 добавит Shizuku-зависимости.

---

## 4. Payload: состав, источник, упаковка в `assets/payload/`

`AssetPayloadSource(assets, "payload")` читает плоские файлы из `app/src/main/assets/payload/`.
Логические имена = имена файлов. Контракт и проверки — `PayloadContract.files` /
`PayloadContract.validate(name, bytes)`.

### 4.1 Обязательные входные файлы

| Файл (asset) | Куда на устройстве | Режим | Источник в `work/` | Размер | SHA-256 |
|---|---|---|---|---|---|
| `wacom99491` | `tools/wacom99491` | 0755 | `native/p99491` (исправленный `wacom99491` с gate по bucket `kprobe_table`, 2026-12-31) | 343 304 | `411dd29945323ac9267a0179ecc34057800a3afac94f3c18cf3d0e58b565d222` |
| `target.conf` | `work/target.conf` | 0644 | `out_new/target.conf` (калибровка из boot.img) | 1 627 | `ca3d72e850f897e38cc841c347b12f54cd2ff9e380eb8eb6521aeac7881547ec` |
| `ksyms.txt` | `work/ksyms.txt` | 0644 | `out_new/ksyms.txt` | 4 870 476 | `92ff0b574eefecfa0f686cdbd63232a4fee93e0afaa03619fb9073546088af0e` |
| `ksud` | `work/ksud` | 0755 | `iq15_work/ksud` (из KernelSU-менеджера) | 5 427 408 | `08f891d2a58e530458d9ee0554734a351449a9b9b5929fe30287fc728b133bc4` |
| `stage.sh` | `work/stage.sh` | 0755 | **`stage_new.sh`** (с вызовом `wacom99491 gate`) | 3 421 | `6230aaaba494083b9123a2a893ea7d45e82778c799ad7e27f885f56041c37bbe` |

### 4.2 Входы для привязки KO на устройстве (рекомендуемый режим `ON_DEVICE_BIND`)

| Файл (asset) | Куда | Режим | Источник | Размер | SHA-256 |
|---|---|---|---|---|---|
| `ko_src.ko` | `work/ko_src.ko` | 0644 | `iq15_work/ko_src.ko` (непривязанный KernelSU LKM из менеджера) | 484 200 | `47bca54a1312e160545e526aad6a76fe0f8e6748cc155cbdcae0344a22d4c10d` |
| `hd_src.ko` | `work/hd_src.ko` | 0644 | `apk312/assets/p99491/vrhd.ko` (GPL-2.0 helper) | 6 584 | `490329232bbdd6dc263a4e15e4472940c4b5576764d7259658b9d97b8e359072` |
| `ko.properties` | `work/ko.properties` | 0644 | `out_new/ko.properties` (`module_size=1088`, `vermagic=... vivo `, `release=...`) | 224 | `7025a9f9588921de00965421f7808332b0edfb47e353a50d0653c75d5662d6e3` |

На устройстве из них получаются: `work/ko_bound.ko`, `work/hd_bound.ko`, `work/hd.cfg`,
`work/ko.sha.bin`, `work/hd.sha.bin` (сырые 32-байтовые SHA-256), а также `work/runner.sh` и
`work/slide.txt`.

### 4.3 Режим `PREBOUND` (только отладка/повтор фиксированного slide)

Если в payload нет `ko_src.ko`/`hd_src.ko`, но есть `ko_bound.ko`, `hd_bound.ko` и `hd.cfg`
(`cfg_off=<offset>`), движок запишет их как есть (с пересчётом `ko.sha.bin`/`hd.sha.bin`).
Помните: привязка зависит от KASLR slide, который меняется **каждый boot**, поэтому
pre-bound файлы валидны только для того slide, под который они собраны. Для реального
использования нужен `ON_DEVICE_BIND`.

### 4.4 Важно про `stage.sh`

В `apk312/assets/p99491/stage.sh` (3 099 байт) **нет** вызова `wacom99491 gate` — это старая
версия; с ней модуль не загрузится (`gate still closed`). Рабочая версия — `work/stage_new.sh`:
в неё добавлен блок между установкой `ksud` и `loadko`:

```sh
echo "[stage] root-side vendor gate open"
"$TOOLS/wacom99491" gate --profile "$WORK/target.conf" --work "$WORK"
gate_rc=$?
echo "[stage] gate rc=$gate_rc"
if [ "$gate_rc" -ne 0 ]; then
    echo "[stage] vendor gate open failed; restoring Enforcing"
    echo 1 > /sys/fs/selinux/enforce 2>/dev/null || true
    exit 24
fi
```

`PayloadContract.validateStageScript` требует маркеры `#!/system/bin/sh`, `loadko`,
`ko_bound.ko`, `STAGE_OK`, `gate`, `/sys/fs/selinux/enforce` — старая версия будет отклонена
с `PAYLOAD_INVALID` ещё до записи на устройство.

### 4.5 Проверки при staging (fail-closed)

* ELF-заголовки: `wacom99491`/`ksud` — ELF64 LE AArch64 `ET_EXEC/ET_DYN`; `ko_*.ko`,
  `hd_*.ko` — ELF64 LE AArch64 `ET_REL`; `wacom99491` ≥ 1 КиБ (реально 334 КиБ).
* `target.conf` — `key=value`, обязательные ключи (`release`, `sym_inject_event`,
  `sym_selinux_state`, `sym_module_notify_list`, `sym_load_module`, `sym_modules`,
  `sym_kprobe_table`, `sym_kptr_restrict`, `sym_sysctl_bootid`, `sym_tp_sys_exit`,
  `sym_aggr_pre_handler`, `sym_pre_handler_kretprobe`, `timer_site_low21`,
  `cred_site_low21`, `task_site_low21`, `cred_uid`, `cred_euid`, `ts_real_cred`, `ts_cred`,
  `target_bounds_lo`, `target_bounds_hi`).
* `ksyms.txt` — ≥ 100 корректных строк `symbol=0xhex` (1..16 hex-цифр), комментарии `#`.
* `ko.properties` — `key=value`; для привязки обязательны `module_size` (1088), `vermagic`
  (с завершающим пробелом `... aarch64 vivo `), `release`.
* После записи — `sha256sum` на устройстве сверяется с локальным SHA-256; несовпадение →
  `STAGING_FAILED`.
* `release` из `target.conf` (и `ko.properties`) должен совпадать с `uname -r` →
  иначе `CALIBRATION_MISMATCH` (read-only, retryable).

---

## 5. Привязка KO: `KoBinder` (на устройстве) вместо хостовых скриптов

KASLR slide меняется каждый boot, а каждый undefined-символ LKM обязан указывать на
`link_time_addr + slide`. Поэтому в приложении привязка выполняется **на устройстве** после
успешного `leak`, чистым Kotlin-кодом (`core/engine/KoBinder.kt`) — портом
`work/tools/patch_ko.js` и `work/tools/bind_helper.js` (которые, в свою очередь, повторяют
`KoPatch99491.patch()` / `bindHelper()` из VivoRoot).

### 5.1 `bindKernelSu(koSrc, syms, slide, params)`

1. Проверка ELF64 LE ET_REL AArch64; секции `.modinfo`, `.symtab`, `.text`; `__versions`
   должна быть пустой.
2. Все `SHN_UNDEF`-символы → `SHN_ABS (0xfff1)`, `st_value = ksym + slide`. Неизвестный
   символ → `KoBindException("unresolved symbols: ...")` (fail closed).
3. Литерал `/data/system/packages.list\0` заменяется на `pklShort`
   (`/data/local/tmp/p99491`, `KoBindParams.DEFAULT_PKL_SHORT`).
4. Автоопределение смещения `cred->uid` в LKM (по парам `LDR Xt,[Xn,#task cred]` +
   `LDR Wt,[Xt,#4|#8]`); при отличии от целевого (`cred_uid=0x8`, `cred_euid=0x18`)
   патчатся read-side (`LDR/STR W`) и write-side (`escape_with_root_profile`, `X21`)
   сайты; если дельта ≠ 0, но ни один сайт не пропатчен — ошибка.
5. `.modinfo` пересобирается с точным `vermagic` (остальные записи сохраняются, старые
   `vermagic=`/`scmversion=` выбрасываются), новый blob дописывается по 8-байтовой границе,
   таблица секций переносится в конец файла, `e_shoff` и `sh_offset/sh_size` секции
   `.modinfo` обновляются (так же, как в JS-эталоне).

### 5.2 `bindHelper(hdSrc, syms, slide, vermagic, moduleSize, koBound)`

1. Секции `.symtab`, `.modinfo`, `.gnu.linkonce.this_module`; `__versions` допускается.
2. Undefined-символы (`aarch64_insn_patch_text`) → `SHN_ABS`, `ksym + slide`; если
   undefined-символов нет или остались неразрешённые — ошибка.
3. Находится символ `vrhd_cfg` размером ровно 64 байта → `cfgOffset = sec.off + st_value`
   (для `vrhd.ko` это `0x200 = 512`); файл `hd.cfg` получает `cfg_off=512`.
4. Проверяется наличие `license=GPL\0` или `license=Dual` в modinfo.
5. Новый `.modinfo` с точным `vermagic`; `.gnu.linkonce.this_module.sh_size = moduleSize`
   (1088 = `sizeof(struct module)` из BTF), `sh_addralign = 64`; `__versions` обнуляется
   (`sh_size = 0`, `SHF_ALLOC`).

### 5.3 Выходные файлы (их ждёт `gate.c` и `stage.sh`)

| Файл | Содержимое | Кто использует |
|---|---|---|
| `work/ko_bound.ko` | привязанный KernelSU LKM | `stage.sh` → `wacom99491 loadko` |
| `work/hd_bound.ko` | привязанный `vrhd.ko` | `gate.c` (`run_vrhd_helper`) |
| `work/hd.cfg` | `cfg_off=512\n` | `gate.c` (pwrite 64-байтового `vrhd_cfg` в `hd_bound.ko` по этому смещению) |
| `work/ko.sha.bin` | SHA-256(`ko_bound.ko`) | `gate.c` → `bsp_security write_hash` |
| `work/hd.sha.bin` | SHA-256(`hd_bound.ko` **до** pwrite cfg) | `gate.c` → `bsp_security write_hash` |
| `work/slide.txt` | `0x...` (slide из `leak`) | `runner.sh` → `--expect-slide` |
| `work/runner.sh` | одноразовый запуск `wacom99491 run` + запись `chain.done/chain.status` | `launchCommand` |

### 5.4 Верификация порта (выполнена)

Временным JVM-тестом (не входит в поставку, лежит в scratch-каталоге) `KoBinder` прогнан на
реальных файлах из `work/` (только чтение):

* `iq15_work/ko_src.ko` + `iq15_work/ksyms.txt` + `target.conf` + slide `0x239f600000`
  (из `iq15_work/slide.txt`) → выход **байт-в-байт** совпал с `iq15_work/ko_bound.ko`
  (`sha256 3415b8f1…b0aad0e33`, 487 920 байт);
* `apk312/assets/p99491/vrhd.ko` + тот же `ksyms.txt` → **байт-в-байт** совпал с
  `bind_cur/hd_bound.ko` (`sha256 f4ab9560…8c2ff24`, 7 408 байт), `cfg_off=512` совпал с
  `bind_cur/hd.cfg`;
* `out_new/target.conf` + `out_new/ksyms.txt` + `out_new/ko.properties` +
  `iq15_work/ko_src.ko` + `vrhd.ko` → привязка проходит без неразрешённых символов,
  `vermagic` = `6.1.172-android14-11-maybe-dirty SMP preempt mod_unload modversions aarch64 vivo `,
  `cfg_off=512`.

Хостовые `tools/patch_ko.js` + `tools/bind_helper.js` остаются для офлайн-отладки и сверки.

---

## 6. Калибровка из `boot.img` (план порта VivoRoot `calib/`)

Сейчас ядро потребляет **готовую** калибровку для `PD2425_A_17.2.15.3.W10` из payload
(`target.conf`, `ksyms.txt`, `ko.properties`), сверяя `release` с `uname -r`. Для поддержки
новых OTA/сборок нужно портировать `calib/` из
`work/VivoRoot/src/app/src/main/java/com/aoxzh/vivoroot/calib/` (MIT):

| Файл VivoRoot | Что делает | Куда в нашем ядре |
|---|---|---|
| `BootImage.kt` | разбор Android boot image (mAGIC, kernel, ramdisk, vendor_boot) | `core/calib/BootImage.kt` |
| `OtaBoot.kt` | скачивание OTA payload по URL / локальному файлу, извлечение boot-раздела (zstd/xz — `io.airlift:aircompressor`, `org.tukaani:xz`) | `core/calib/OtaBoot.kt` + `PayloadSource`-независимый `CalibrationProvider` |
| `Kallsyms.kt` | восстановление таблицы kallsyms из сжатого ядра (link-time VAs) → `ksyms.txt` | `core/calib/Kallsyms.kt` |
| `Btf.kt` | разбор BTF: смещения `cred`, `task_struct`, `selinux_state`, `struct module` и т.п. | `core/calib/Btf.kt` |
| `Calibrator99491.kt` | сборка `target.conf` (symbols, low21 call-sites, cred/task offsets, bounds) + `ko.properties` (`module_size`, `vermagic`, `release`) | `core/calib/Calibrator.kt` → `TargetProfile`-совместимый текст |
| `KoPatch99491.kt` | `patch()`/`bindHelper()` | уже портирован как `core/engine/KoBinder.kt` (проверен byte-in-byte) |
| `CustomProfile99491Store.kt` | хранение калибровки с SHA-256-верификацией | `core/data/CalibrationStore.kt` (app-private `filesDir/calibration/…`) |

Точки расширения в текущем коде уже есть:

* `PayloadSource` — можно подставить источник, который перед запуском собирает
  `target.conf`/`ksyms.txt`/`ko.properties` из свежей калибровки (или `CompositePayloadSource`:
  `wacom99491/ksud/stage.sh/ko_*.ko` из assets + калибровка из `filesDir`);
* `RootEngineConfig.target` — новый `TargetSpec` под другую сборку;
* `DefaultRootEngine` сам проверит `release == uname -r` и параметры привязки.

Рекомендуемый порядок: `BootImage`+`Kallsyms`+`Btf` → `Calibrator` → сохранить в
`filesDir/calibration/` с SHA-256 → на старте `RootCore`/хоста выбрать калибровку под
`uname -r` → передать `PayloadSource`. До этого используется встроенная калибровка
17.2.15.3.

---

## 7. Shizuku: транспорт и путь к UserService

### 7.1 Как сейчас (`ShizukuShellExecutor` + `ReflectiveShizukuTransport`)

Проверено по артефакту `dev.rikka.shizuku:api:13.1.5`
(`rikka.shizuku.Shizuku`):

* `public static boolean pingBinder()`
* `public static boolean isPreV11()`
* `public static int checkSelfPermission()`
* `public static void requestPermission(int)`
* `private static ShizukuRemoteProcess newProcess(String[] cmd, String[] env, String dir)`
  — вызывается через `getDeclaredMethod(...).apply { isAccessible = true }`, возвращает
  `java.lang.Process` (stdin/stdout/stderr проксируются к Shizuku-серверу).

Поток: `ShizukuProvider` (манифест) инициализирует binder → `isBinderAlive` →
`hasPermission` → `newProcess("sh", "-c", cmd)` работает от uid 2000 / `u:r:shell:s0`.
Отсутствие SDK/разрешения/запущенного Shizuku → `isAvailable() == false` →
`SHIZUKU_UNAVAILABLE` (ничего не запускается от имени приложения).

Что нужно от пользователя/хоста: установленный и запущенный Shizuku (adb/беспроводная
отладка), выданное OneTap Root разрешение (`RootCore.requestShizukuPermission()` или
`Shizuku.requestPermission`).

Особенности реализации:

* `exec(command, timeoutMs)` — `sh -c`, объединённый stdout+stderr, ожидание через
  `runInterruptible`; по таймауту/отмене — `process.destroy()`, таймаут → `EXIT_TIMEOUT (-2)`,
  отмена → `CancellationException`.
* `writeFile(path, bytes, mode)` — основной путь: `sh -c 'cat > tmp && chmod <mode> tmp &&
  mv -f tmp path'` со стримингом байт в stdin (эффективно для 5.4 МБ `ksud`); fallback —
  чанки base64 (48 КиБ сырых → 64 КиБ base64) + `base64 -d`.
* `readFile(path, maxBytes)` — `tail -c N '<path>' 2>/dev/null` (работает для procfs и
  растущего `chain.log`).
* `isRootActive()` — `(su -c id || /system/bin/su -c id || /data/adb/ksu/bin/su -c id)`,
  строго `uid=0(root)`.
* `readDeviceProps()` — `for k in …; do printf '%s=' "$k"; getprop "$k"; done`.
* `FakeShellExecutor` для тестов и превью не запускает процессов.

### 7.2 Апгрейд: Shizuku UserService (как в VivoRoot)

Когда понадобится снизить число `sh`-процессов на опрос `chain.log` (каждый тик сейчас —
`tail -c`) и/или быстрее писать крупные файлы, можно добавить путь UserService по образцу
`work/VivoRoot/.../shell/`:

* AIDL `IShellService` (`exec(String): ExecResult`, `readFile(path, maxBytes)`,
  `writeStream(ParcelFileDescriptor, dir, name, mode)`, `writeFile(...)`, `readFile`,
  `pathExists`, `mkdirs`, `processAlive`, `destroy`) + `ExecResult : Parcelable`;
* `ShellService : IShellService.Stub` (uid 2000) — `ProcessBuilder("sh","-c",cmd)`,
  запись через pipe, `Os.chmod`;
* `ShizukuGate`-подобный синглтон: `bindUserService(UserServiceArgs(...).daemon(false)
  .processNameSuffix("engine").version(N), connection)`, `awaitService(timeoutMs)`.

Требования: `buildFeatures { aidl = true }` в `app/build.gradle.kts`, класс сервиса в APK
(в манифест его добавлять не нужно — Shizuku поднимает его сам), разрешение уже выданное.
Интеграция: реализовать `ShizukuTransport`/собственный `ShellExecutor` с приоритетом
UserService и fallback на reflection `newProcess` (как `Shell.kt` в VivoRoot) и передать его
в `DefaultRootEngine`/`ShellDeviceInfoProvider`. Контракт ядра (`ShellExecutor`) при этом не
меняется.

---

## 8. Порядок `gate` → `loadko` (критичная последовательность)

Внутри `stage.sh` (uid 0, full caps, SELinux Permissive) порядок обязателен:

1. Убрать свой read-probe kprobe (`echo 0 > .../kprobes/vr_rd/enable; echo '-:vr_rd' >> kprobe_events`).
2. Проверить `CapBnd == 000001ffffffffff` (иначе exit 21 — модуль не грузить).
3. `mkdir -p /data/adb; chmod 0711 /data/adb` — чтобы `su`-проверки работали из shell
   после возврата Enforcing.
4. `cp "$WORK/ksud" /data/adb/ksud; chmod 755; chcon u:object_r:ksu_file:s0` — `ksud` должен
   лежать на месте до `finit_module`, иначе init модуля / `sucompat` его не найдёт.
5. `wacom99491 gate --profile "$WORK/target.conf" --work "$WORK"` — в одном процессе:
   * `module_notify_list` head = 0 (обход vendor-списка уведомлений о загрузке модулей);
   * поиск `hooks_defend` в списке модулей (через `sym_modules`) и обнуление `pre_handler`
     kprobe `load_module` (через `sect_attrs` `.bss+0x108`, с проверкой read-back);
   * `init_module` probe (256 байт): `errno != EPERM` ⇒ гейт открыт; иначе — отказ
     (`module-load gate still closed`);
   * `vrhd` helper: `hd.cfg` → pwrite 64-байтового `vrhd_cfg` в `hd_bound.ko` по `cfg_off`,
     `hd.sha.bin` → `bsp_security`, `loadko` helper'а, проверка 3 сайтов и `kptr_restrict=0`;
   * `ko.sha.bin` → `bsp_security write_hash`;
   * `gate_open_all rc=0` (иначе `stage.sh` выходит с 24 и возвращает Enforcing).
6. `wacom99491 loadko "$WORK/ko_bound.ko" "allow_shell=1"` — `init_module` (in-memory
   `SYS_init_module`, обходит `security_kernel_read_file` на `finit_module`), fallback
   `finit_module(flags=0)`.
7. Ожидание до 12 с: `grep -q '^kernelsu ' /proc/modules` (иначе exit 22).
8. Нормализация userspace: `/data/adb/ksu/{bin,lib,log}`, симлинки
   `/data/adb/ksu/bin/{ksud,su} → /data/adb/ksud`, `ksud feature set shell_su_adb_only 0`
   (чтобы `su` работал из shell uid 2000, а не только из adb).
9. `echo 1 > /sys/fs/selinux/enforce`; пауза 0.3 с; проверка `cat /sys/fs/selinux/enforce`
   == `1`; иначе exit 23. Только после этого — `STAGE_OK`.

`DefaultRootEngine` не дублирует эту логику: он запускает `stage.sh` через `runner.sh` и
лишь отражает стадии/прогресс по маркерам `[stage]`, `[gate]`, `[load]`, `STAGE_OK` и
независимо проверяет результат.

---

## 9. Ограничения temporary-per-boot и правила безопасности

**Ограничения:**

* Root живёт только до перезагрузки: LKM в памяти, `su`/KernelSU-модули/`/data/adb/ksud`
  исчезают как активная функциональность после reboot (файл `/data/adb/ksud` может
  остаться на диске — это след, а не активный root).
* **Одна попытка на boot.** После запуска цепочки (`BootConsumed`) повтор в том же boot
  запрещён: ядро уже изменено (kprobe/vendor-гейт/возможные припаркованные процессы).
  Маркер `state/boot.attempted` (и legacy `/data/local/tmp/p99491.{boot,poison}`) сверяется
  с `boot_id`; при совпадении — `ALREADY_ATTEMPTED`, показание «перезагрузите устройство».
* Ошибки до запуска цепочки (staging, probe, leak, привязка KO) безопасны для повтора:
  `bootConsumed=false`, `retryable=true`.
* `P99491_RUN_PARKED` / `P99491_RUN_TIMEOUT`: дочерний процесс может удерживать
  патченные creds; **не убивать** процессы и не перезапускать — только перезагрузка.
* Цепочка не запускает мягкий рестарт zygote; для активации модулей KernelSU может
  понадобиться перезагрузка (тогда root пропадает — это природа temporary root).
* Для OTA/нового ядра нужна новая калибровка (`target.conf`, `ksyms.txt`, `ko.properties`).
* Нужен установленный KernelSU-менеджер (источник `ksud`/LKM); офлайн-цепочка работает без
  интернета.

**Безопасность (что заложено в код):**

* fail-closed: любая неопределённость (модель, ядро, SELinux, ELF, ключи профиля,
  неразрешённый символ, несовпадение SHA-256, `gate rc≠0`, `su` не root) → ошибка, а не
  продолжение;
* один `ShellQuote.quote()` для всех путей/аргументов; `PayloadContract.validateRoot()`
  допускает только `[A-Za-z0-9_./-]` (без кавычек/пробелов/`..`); `AssetPayloadSource`
  отвергает имена с `/`, `\`, `..`;
* staging-каталог `0700`, `tools/work/state` — `0700`; состояние (`state/`) не стирается
  при переподготовке;
* никаких команд из UI: ViewModel дергает только `RootEngine`/`ShellExecutor`, команды
  строятся константными шаблонами `PayloadContract`;
* `probe` (read-only) и `leak` (read-only) отделены от записи в ядро; `probe` требует
  uptime ≥ 45 с и MemAvailable ≥ 1 ГБ (порог настраивается; 0 — выключить);
* отмена до `BootConsumed` убивает только локальный read-only процесс; после — никогда не
  убивает цепочку;
* SELinux возвращается в `Enforcing` как в `stage.sh`, так и проверкой движка; при
  неудаче — `ENFORCE_RESTORE_FAILED` с требованием перезагрузки;
* никаких секретов/токенов в логах; в `core/` нет сетевых вызовов;
* приложение должно оставаться не-экспортированным по компонентам (манифест — зона
  агента №1; не добавлять exported Activity/Service/Receiver для запуска цепочки).

---

## 10. Интеграция с UI (готовый контракт)

UI-слой (`com.onetap.root.ui`, `OneTapRootApp(state, preferences, actions)`) уже написан и
использует собственную модель `com.onetap.root.ui.model.*`. Мост — `core/bridge/UiBridge.kt`
(единственное место, знающее оба пакета):

```kotlin
// MainActivity.kt (хост; заменяет PlaceholderScreen)
setContent {
    val vm: RootViewModel = viewModel { RootCore.createViewModel(applicationContext) }
    val coreState by vm.state.collectAsStateWithLifecycle()
    var dynamicColor by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { vm.refreshDevice() }

    OneTapRootApp(
        state = UiBridge.toHomeUiState(coreState),
        preferences = UiBridge.toAppPreferences(coreState.settings, dynamicColor),
        actions = UiBridge.actions(
            viewModel = vm,
            onDynamicColorChange = { dynamicColor = it },
            // onClearHistory = { historyStore.clear() }, // когда появится история
        ),
    )
}
```

Что делает `UiBridge.toHomeUiState(state)`:

| `RootUiState` (core) | `HomeUiState` (ui) |
|---|---|
| `status`: IDLE/RUNNING/SUCCESS/ERROR | `runStatus`: IDLE/RUNNING/SUCCESS/FAILURE (отмена → IDLE + `bootConsumed`, UI покажет блокировку «reboot required») |
| `steps`: 6 шагов `RootStep(stage, state, detail)` | `steps`: 6 `RootStepState(stage, status, detail)`; `RUNNING → ACTIVE`; стадии `CALIBRATION → KERNEL_CALIBRATION`, `LOAD_KERNELSU → KERNELSU_LOAD`, `VERIFY → ROOT_VERIFY` |
| `progress` (0..1, монотонный) | `progress`: `null` в IDLE, `1f` в SUCCESS, иначе значение core |
| `logs: List<LogLine(time, level, text)>` | `logs: List<LogEntry(text, level)>`; `WARN→WARNING`, `DEBUG→INFO`, остальные 1:1 |
| `device: DeviceInfo?` (если `isLoaded`) | `DeviceInfo(model, manufacturer, deviceCode, androidRelease, sdkInt, buildDisplay, kernelVersion, selinux, supported)`; `supported = matchesManufacturer && matchesModel && matchesKernel` |
| `deviceLoading` | `isDeviceLoading` |
| `status==SUCCESS` / `ERROR` (+ `resultDismissed`) | `result: RootResult?` (`outcome=SUCCESS/FAILURE`, `failedStage` — маппинг `error.stage`, `timestampMillis` = время последнего лога; `title/message = null`, чтобы UI показал свою локализацию) |
| `canStart` + device.supported | `canStartRoot`; `startBlockedReason`: `ROOT_ACTIVE` (root уже активен), `REBOOT_REQUIRED` (`bootConsumed`), `DEVICE_UNSUPPORTED` (устройство не загружено/не поддерживается), иначе `NONE` |
| `status == RUNNING` | `canCancel = true` |
| `settings: AppSettings(themeMode, language)` | `UiBridge.toAppPreferences(...)`: `ThemeMode` 1:1; `AppLanguage`: RU→RU, EN→EN, ZH→EN (в UI нет ZH), SYSTEM→`fromLocale()` |

`UiBridge.actions(vm)` привязывает: `onStartRoot → vm.startRoot()`, `onCancelRoot →
vm.cancel()`, `onDismissResult → vm.dismissResult()`, `onRefreshDevice →
vm.refreshDevice()`, `onClearLog → vm.clearLogs()`, `onThemeModeChange → vm.setThemeMode`,
`onLanguageChange → vm.setLanguage`; `onClearHistory` и `onDynamicColorChange` —
host-callback'и (ядро историю и dynamic color не хранит).

### 10.1 Контракт `RootViewModel` (напрямую, без моста)

* `val state: StateFlow<RootUiState>` — единственный источник состояния.
* `refreshDevice()` — загрузить снимок устройства (вызывать на первом кадре и при возврате
  из фона). `deviceLoading` выставляется на время загрузки.
* `startRoot()` — игнорируется, если `status == RUNNING`, `isRootActive` или
  `bootConsumed` (в лог пишется INFO/WARN).
* `cancel()` — остановить выполнение (см. §9/`ROOT-PIPELINE.md` §6).
* `reset()` — сбросить состояние, логи, `slide`, `error`, `bootConsumed` (устройство и
  настройки сохраняются); активный запуск отменяется.
* `dismissResult()` / `clearLogs()` — скрыть карточку результата / очистить консоль.
* `setThemeMode(ThemeMode)`, `setLanguage(AppLanguage)` — сохраняются в `SettingsStore`.
* Одноразовых `SharedFlow`-событий нет: всё состояние (включая ошибки) — в `RootUiState`.

### 10.2 `RootUiState` поля

`status`, `stage` (при ошибке `FAILED`), `steps`, `progress`, `logs`, `device`,
`deviceLoading`, `slide`, `error: RootError(code, message, stage, retryable, detail)`,
`bootConsumed`, `resultDismissed`, `settings`. Производные: `isRunning`, `isRootActive`,
`canStart`, `failedStage`, `lastLog`.

`RootErrorCode`: `SHIZUKU_UNAVAILABLE`, `UNSUPPORTED_DEVICE`, `UNSUPPORTED_KERNEL`,
`SELINUX_NOT_ENFORCING`, `ALREADY_ROOTED`, `ALREADY_ATTEMPTED`, `BOOT_ID_UNREADABLE`,
`PAYLOAD_MISSING`, `PAYLOAD_INVALID`, `STAGING_FAILED`, `CALIBRATION_MISMATCH`,
`PROBE_FAILED`, `SLIDE_LEAK_FAILED`, `KO_BIND_FAILED`, `CHAIN_LAUNCH_FAILED`,
`EXPLOIT_FAILED`, `EXPLOIT_PARKED`, `GATE_FAILED`, `LOAD_KERNELSU_FAILED`,
`ENFORCE_RESTORE_FAILED`, `VERIFY_FAILED`, `TIMEOUT`, `CANCELLED`, `UNKNOWN`.

---

## 11. Что осталось сделать (roadmap)

1. **Payload в assets**: перенести 8 файлов из §4 в `app/src/main/assets/payload/`
   (зона агента №1/хоста; ядро только читает). После переноса — прогнать на устройстве
   `probe`/`leak` через Shizuku.
2. **Shizuku-зависимости и `ShizukuProvider`** (§3) + запрос разрешения из UI
   (`RootCore.requestShizukuPermission()`).
3. **MainActivity**: заменить `PlaceholderScreen` на связку из §10 (файл агента №1 —
   не редактировался мной).
4. **Калибровка из boot.img** (§6): портировать `calib/*` и подключить через
   `PayloadSource`/`CalibrationStore`; до этого — встроенная калибровка 17.2.15.3.
5. **История запусков**: `RootResult` + хранилище (сейчас `UiBridge.toHomeUiState(history)`
   принимает список от хоста).
6. **UserService-транспорт** (§7.2) для снижения накладных расходов опроса `chain.log`.
7. **Инструментальный тест на реальном устройстве** (сначала `probe`+`leak`, затем полный
   прогон с перезагрузкой перед каждой попыткой); unit-тесты реальных команд не запускают.

---

## 12. Проверка (как прогнать и что получено)

```powershell
$env:JAVA_HOME = 'C:\Users\kolla\.jdks\temurin-17'   # JDK 17 для AGP 8.7.3 / Gradle 8.9
cd 'D:\projects\project root\OneTapRoot'
.\gradlew.bat testDebugUnitTest --console=plain
```

Свежий прогон ядра через изолированный Gradle-стенд (AGP 8.7.3, Kotlin 2.0.21,
compileSdk 35, lifecycle-viewmodel-ktx 2.8.7, coroutines-android 1.9.0, JUnit 4.13.2,
плюс `compose-runtime` только ради `@Immutable` из `ui.model`):

| Тест-класс | Тестов | Покрытие |
|---|---|---|
| `engine.RootResultParserTest` | 11 | slide (валидный/невалидный/выравнивание), verdict, `chain.done`, probe kv/eligible, `uid=0(root)`, `/proc/modules` Live/Loading, `sha256sum` |
| `engine.RootLogClassifierTest` | 10 | уровни строк, определение стадий, приоритеты исхода (success/gate/load/parked/enforce/timeout/failed/verify/running), `diagnose` |
| `engine.RootStepsTest*` / `model.RootStepsAndModelsTest` | 11 | шаги, прогресс, `TargetSpec`, `DeviceInfo`, `RootUiState.canStart` |
| `engine.PayloadContractTest` | 15 | список файлов/пути/режимы, `missingRequired`, `bindingMode`, валидации ELF/`target.conf`/`ksyms`/`stage.sh`/`ko.properties`/`hd.cfg`, команды |
| `engine.TargetProfileTest` | 6 | парсинг `target.conf`/`ko.properties` (vermagic с хвостовым пробелом), `bindParams`, fallback vermagic |
| `engine.KoBinderTest` | 8 | привязка символов, замена `packages.list`, фикс cred-offset (read/write side), modinfo+shdr, `vrhd_cfg`, `this_module`, `__versions`, ошибки |
| `engine.DefaultRootEngineTest` | 28 | happy path (on-device bind + prebound), все guard'ы, ошибки payload/calibration/leak/bind, gate/load/parked/timeout/launch/verify/unknown, отмена до и после `BootConsumed` |
| `RootViewModelTest` | 17 | StateFlow-переходы, события, success/failure/cancel/reset, `bootConsumed`, токены поздних событий, настройки, e2e с `DefaultRootEngine`+`FakeShellExecutor` |
| `shell.ShellSupportTest` | 9 | `ShellQuote`, `RootIdentity`, `FakeShellExecutor`, `ShellDeviceInfoProvider` |
| `shell.ShizukuShellExecutorTest` | 15 | `exec`/таймаут/отмена, `readFile`/`writeFile` (стриминг + base64-fallback), `su -c id`, `getprop`, reflection fail-closed |
| `bridge.UiBridgeTest` | 7 | маппинг core → `HomeUiState`/`AppPreferences`/`OneTapRootActions` |
| **Итого** | **142** | все зелёные |

\* имя класса — `model.RootStepsAndModelsTest`.

Дополнительно (scratch, вне репозитория): сверка `KoBinder` с реальными `work/*` файлами —
байт-в-байт для `ko_bound.ko` и `hd_bound.ko` (см. §5.4).

> На момент написания отчёта полный `gradlew testDebugUnitTest` в `OneTapRoot` падает на
> компиляции `ui/theme/Theme.kt:44` (`LocaleList.count()` → должно быть `size()`) — это
> файл агента №2, находящийся в работе; к `core/` отношения не имеет. Проверено на копии
> проекта во временном каталоге: с заменой только этой одной строки на `size()` весь проект
> (весь `ui/` + `core/` + `bridge/`) компилируется, и все **142** тестов проходят. Ядро и
> мост также независимо проверены в изолированном Gradle-стенде с тем же набором
> зависимостей.
