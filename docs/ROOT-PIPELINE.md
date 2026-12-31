# OneTap Root — пайплайн выполнения (CVE-2026-99491 → KernelSU LKM)

Цель: одно нажатие → временный root (до перезагрузки) на **iQOO Neo10 (PD2425 / V2425A)**,
OriginOS 7 / Android 17, build `PD2425_A_17.2.15.3.W10`, kernel
`6.1.172-android14-11-maybe-dirty`, без разблокировки bootloader и без стирания данных.

Реализация: `com.onetap.root.core.engine.DefaultRootEngine` + `PayloadContract` +
`KoBinder` + `RootLogClassifier` / `RootResultParser`.

---

## 1. Диаграмма стадий

```mermaid
flowchart TD
    IDLE([IDLE]) -->|RootViewModel.startRoot| DC[DEVICE_CHECK<br/>модель, uname -r, SELinux,<br/>уже root?, boot_id, маркеры попытки]
    DC -->|fail: UNSUPPORTED_*, ALREADY_ROOTED,<br/>SELINUX_NOT_ENFORCING, ALREADY_ATTEMPTED| FAIL([FAILED])
    DC --> CAL[CALIBRATION<br/>staging payload + SHA-256,<br/>probe, leak slide, привязка KO]

    CAL --> STAGE[Staging: rm -rf tools work;<br/>запись wacom99491, target.conf, ksyms.txt,<br/>ksud, stage.sh, ko_src.ko, hd_src.ko, ko.properties]
    STAGE --> PROBE[probe: uid=2000, page=4096,<br/>uhid, tracefs, Enforcing, release,<br/>uptime ≥ 45 c, MemAvailable ≥ 1 GB]
    PROBE --> LEAK[leak: read-only KASLR slide,<br/>до 3 попыток, P99491_SLIDE=0x...]
    LEAK --> BIND[KoBinder: ko_bound.ko + hd_bound.ko<br/>+ hd.cfg + ko.sha.bin + hd.sha.bin,<br/>runner.sh]

    CAL -->|fail: PAYLOAD_*, STAGING_FAILED,<br/>CALIBRATION_MISMATCH, PROBE_FAILED,<br/>SLIDE_LEAK_FAILED, KO_BIND_FAILED<br/>boot НЕ расходуется, retryable| FAIL
    BIND --> UAF[UAF_CHAIN<br/>резерв boot: state/boot.attempted = boot_id<br/>→ BootConsumed]

    UAF --> LAUNCH[detached launch: setsid runner.sh → chain.log<br/>wacom99491 run --profile target.conf --stage stage.sh --expect-slide]
    LAUNCH --> POLL[опрос chain.log / chain.done<br/>классификация строк, stage/progress события]

    POLL --> GATE[VENDOR_GATE<br/>[stage] root-side vendor gate open →<br/>wacom99491 gate → [gate]/[hd] → gate rc=0]
    GATE --> LOAD[LOAD_KERNELSU<br/>[stage] calling finit_module via loadko →<br/>[load] init_module → loadko rc=0 →<br/>[stage] kernelsu module Live]
    LOAD --> VERIFY[VERIFY<br/>[stage] after enforce restore → STAGE_OK<br/>+ проверка: /proc/modules Live, su -c id = uid=0(root),<br/>getenforce = Enforcing]
    VERIFY --> DONE([DONE / SUCCESS])

    GATE -->|GATE_FAILED| FAIL
    LOAD -->|LOAD_KERNELSU_FAILED| FAIL
    VERIFY -->|VERIFY_FAILED /<br/>ENFORCE_RESTORE_FAILED| FAIL
    UAF -.->|EXPLOIT_FAILED /<br/>EXPLOIT_PARKED| FAIL
    POLL -.->|нет chain.done за 6 мин:<br/>TIMEOUT| FAIL

    FAIL -->|bootConsumed=false:<br/>можно повторить сразу| IDLE
    FAIL -->|bootConsumed=true:<br/>только перезагрузка| REBOOT([перезагрузка устройства])
```

Терминальные статусы: `DONE` (успех) и `FAILED` (ошибка). При ошибке ответственный шаг
хранится в `RootUiState.error.stage` (и подсвечивается в `RootUiState.steps`).

---

## 2. Последовательность (кто с кем говорит)

```mermaid
sequenceDiagram
    participant App as Приложение (uid untrusted_app)
    participant Shiz as Shizuku (uid 2000, adb shell, u:r:shell:s0)
    participant N as wacom99491 (parent, uid 2000)
    participant C as wacom99491 child (uid 0, full caps)
    participant K as Ядро 6.1.172

    Note over App,Shiz: ShizukuShellExecutor (reflection: Shizuku.newProcess)<br/>shell = uid 2000
    App->>Shiz: probe / leak / writeFile / launch
    Shiz->>N: wacom99491 leak --profile target.conf (read-only)
    N->>K: tracefs kmem posix-timer burst → KASLR slide
    N-->>App: P99491_SLIDE=0x...

    Note over App: KoBinder (на устройстве): ksyms + slide → ko_bound.ko / hd_bound.ko / hd.cfg
    App->>Shiz: writeFile payload + KO артефакты (SHA-256 сверка)
    App->>Shiz: setsid runner.sh → chain.log (detached)
    Shiz->>N: wacom99491 run --profile ... --stage stage.sh --expect-slide ...
    N->>K: UAF (Wacom touch_input) → oracle-gated stores
    N->>N: fork child; patch_cred(child) → uid=0, full cap_bset, SELinux permissive window
    N->>C: wake (pipe) → execve /system/bin/sh stage.sh
    C->>C: CapBnd==000001ffffffffff; /data/adb 0711; cp ksud → /data/adb/ksud
    C->>K: wacom99491 gate: module_notify_list=0; pre_handler load_module=0; init_module probe
    C->>K: vrhd helper (hd_bound.ko + hd.cfg) → kptr_restrict=0 + bsp_security hashes
    C->>K: loadko ko_bound.ko allow_shell=1 (init_module / finit_module)
    K-->>C: kernelsu Live в /proc/modules
    C->>K: echo 1 > /sys/fs/selinux/enforce
    C-->>N: STAGE_OK, exit 0
    N-->>App: P99491_RUN_OK (chain.log, chain.done=0)
    App->>Shiz: grep /proc/modules; su -c id; getenforce
    Shiz-->>App: kernelsu Live; uid=0(root); Enforcing
```

---

## 3. Стадии подробно

| Стадия | Прогресс (старт) | Что делает движок | Артефакты / команды | Ошибки (код, retryable, bootConsumed) |
|---|---|---|---|---|
| `DEVICE_CHECK` | 0.04 | `isAvailable()`; `DeviceInfoProvider.load()`; проверка модели (PD2425/V2425A/iQOO Neo10) и `uname -r == 6.1.172-android14-11-maybe-dirty`; `su -c id` не root; `getenforce == Enforcing`; `/proc/modules` без `kernelsu`/`vfcs_sec`; чтение `boot_id`; маркеры `state/boot.attempted`, legacy `/data/local/tmp/p99491.{boot,poison}` | `uname -r`, `getenforce`, `grep -E '^(kernelsu\|vfcs_sec) ' /proc/modules`, чтение `boot_id` | `SHIZUKU_UNAVAILABLE` (да, нет, stage=IDLE); `UNSUPPORTED_DEVICE`/`UNSUPPORTED_KERNEL`/`SELINUX_NOT_ENFORCING`/`ALREADY_ROOTED` (нет, нет); `BOOT_ID_UNREADABLE` (да, нет); `ALREADY_ATTEMPTED` (нет, **да** — boot уже израсходован прошлой попыткой) |
| `CALIBRATION` — staging | 0.08 → 0.13 | `rm -rf tools work`, `mkdir -p tools work state`, `chmod 700`; выбор режима привязки (`ON_DEVICE_BIND` или `PREBOUND`); валидация каждого файла (`PayloadContract.validate`); запись на устройство; сверка SHA-256 через `sha256sum` | `wacom99491`, `target.conf`, `ksyms.txt`, `ksud`, `stage.sh`, `ko_src.ko`, `hd_src.ko`, `ko.properties` | `PAYLOAD_MISSING`, `PAYLOAD_INVALID`, `STAGING_FAILED`, `CALIBRATION_MISMATCH` (да, нет) |
| `CALIBRATION` — probe | 0.16 | `wacom99491 probe`: `uid==2000`, `context^=u:r:shell:s0`, `page_size==4096`, `uhid_rw==1`, `tracefs_rw==1`, `selinux_enforce_file==1`, `release==expected_release==uname -r`; ресурсные ворота: `uptime_sec ≥ 45` (если >0), `mem_available_kb_exact ≥ 1 000 000` KB (если >0) | `'.../wacom99491' probe --profile '.../target.conf'` | `PROBE_FAILED` (да, нет) |
| `CALIBRATION` — leak | 0.19 | до 3 попыток `leak`, парсинг `P99491_SLIDE=0x...` (ненулевой, выровнен на 2 МиБ), запись `work/slide.txt`, событие `Slide` | `'.../wacom99491' leak --profile '.../target.conf'` (режим всегда перед `--profile`) | `SLIDE_LEAK_FAILED` (да, нет) |
| `CALIBRATION` — bind | 0.24 | `KoBinder.bindKernelSu` + `bindHelper` под текущий slide; запись `ko_bound.ko`, `hd_bound.ko`, `hd.cfg`, `ko.sha.bin`, `hd.sha.bin`; сверка SHA-256; запись `work/runner.sh` (0755) | см. `PayloadContract` | `KO_BIND_FAILED`, `STAGING_FAILED` (да, нет) |
| `UAF_CHAIN` | 0.25 → 0.69 | Запись `state/boot.attempted` = `boot_id`; событие `BootConsumed`; `setsid`-запуск `runner.sh` (stdout/stderr → `chain.log`); опрос `chain.log` (tail 128 КиБ) и `chain.done` каждые 900 мс; классификация строк, milestone-прогресс | `rm -f chain.log chain.done chain.status`; `launchCommand`; `tail -c`; `cat chain.done` | `STAGING_FAILED` (маркер не записан — да, нет); `CHAIN_LAUNCH_FAILED` (нет, **да**); `EXPLOIT_FAILED`/`EXPLOIT_PARKED`/`TIMEOUT` (нет, **да**) |
| `VENDOR_GATE` | 0.70 | Определяется по строкам `[stage] root-side vendor gate open`, `[gate-mode]`, `[gate]`, `[hd]` | `wacom99491 gate --profile ... --work ...` (внутри `stage.sh`, uid 0) | `GATE_FAILED` (нет, **да**) |
| `LOAD_KERNELSU` | 0.82 | Строки `[stage] calling finit_module via loadko`, `[load] `, `loadko rc=0`, `[stage] kernelsu module Live` | `wacom99491 loadko ko_bound.ko allow_shell=1` (внутри `stage.sh`) | `LOAD_KERNELSU_FAILED` (нет, **да**) |
| `VERIFY` | 0.92 → 0.97 → 1.0 | До 18 попыток (1 с): `grep -E '^(kernelsu\|vfcs_sec) ' /proc/modules` → `Live`; `su -c id` → `uid=0(root)`; `getenforce == Enforcing`. При `chain_exit != 0` цикл прерывается после 3 попыток. Успех: `state/boot.loaded = boot_id`, `Stage(DONE)`, `Progress(1f)` | `su -c id \|\| /system/bin/su -c id \|\| /data/adb/ksu/bin/su -c id`, `getenforce`, `grep /proc/modules` | `VERIFY_FAILED`, `ENFORCE_RESTORE_FAILED`, `TIMEOUT` (нет, **да**) |

> `bootConsumed = true` означает: эксплойт уже запущен, ядро «израсходовано» на эту
> загрузку. Повторный запуск в том же boot запрещён (кнопка Start блокируется, движок
> вернёт `ALREADY_ATTEMPTED`). Исключение — успешный `SUCCESS`: root уже активен.

---

## 4. Маркеры логов и их классификация

Парсеры: `RootResultParser` (значения), `RootLogClassifier` (уровень, стадия, исход).

| Маркер / строка | Значение | Стадия / исход |
|---|---|---|
| `P99491_SLIDE=0x...` | KASLR slide из `leak` (2 МиБ-aligned, ≠ 0) | `CALIBRATION` (leak) |
| `[+] slide=0x...` | тот же slide в логе `run`/`gate` | `UAF_CHAIN` |
| `[cred] attempt=... cred=0x...` / `[+] cred: ...` | найден cred дочернего процесса | `UAF_CHAIN`, прогресс 0.42 |
| `[+] chain: full cap_bset staged` | дочернему выставлен полный `cap_bset` | `UAF_CHAIN`, 0.55 |
| `[+] selinux permissive window confirmed` | окно Permissive открыто (`selinux_state - 7`) | `UAF_CHAIN`, 0.66 |
| `[+] waking child` / `[child] woke` | родитель будит child (uid 0) | `UAF_CHAIN`, 0.68 / 0.69 |
| `[stage] start ... getenforce=Permissive` | child запустил `stage.sh` | `UAF_CHAIN` |
| `[stage] root-side vendor gate open` | child вызывает `gate` | `VENDOR_GATE` |
| `[gate-mode] ...`, `[gate] ...`, `[hd] ...` | работа gate / vrhd helper | `VENDOR_GATE` |
| `[gate-mode] gate_open_all rc=0` / `[stage] gate rc=0` | гейт открыт | `VENDOR_GATE` (0.80/0.805) |
| `[stage] calling finit_module via loadko` | child вызывает `loadko ko_bound.ko` | `LOAD_KERNELSU` |
| `[load] init_module(...) r=0 errno=0` | модуль передан ядру | `LOAD_KERNELSU` |
| `[stage] loadko rc=0` | `loadko` завершился успешно | `LOAD_KERNELSU` |
| `[stage] kernelsu module Live:` / `kernelsu ... - Live` | модуль в `/proc/modules` | `LOAD_KERNELSU` (0.90) |
| `[stage] after enforce restore: file=1 getenforce=Enforcing` | SELinux снова Enforcing | `VERIFY` (0.92) |
| `STAGE_OK` | `stage.sh` завершился с exit 0 | `VERIFY` (0.97) |
| `P99491_RUN_OK` | `run`: child_exit==0 && kernelsu_live && enforce==1 | `VERIFY` → `SUCCESS` |
| `P99491_RUN_FAIL` | `run` завершился без root | `FAILED` (или конкретная причина ниже) |
| `P99491_RUN_PARKED` | ошибка после патча cred; child припаркован, **не убивать** | `PARKED` → `EXPLOIT_PARKED` |
| `P99491_RUN_TIMEOUT` / exit 62 | child не вышел за 90 с | `TIMEOUT` |
| `P99491_LEAK_FAIL` | `leak` не смог (tracefs) | `SLIDE_LEAK_FAILED` |
| `[gate] module-load gate still closed ... refusing module load` | `init_module` probe вернул EPERM | `GATE_FAILED` |
| `[stage] vendor gate open failed; restoring Enforcing` / `[stage] gate rc=N` (N≠0) | `gate` вернул ошибку | `GATE_FAILED` (стадия `VENDOR_GATE`) |
| `[stage] loadko rc=N` (N≠0) / `[stage] kernelsu module did not become live` | LKM не загрузился/не стал Live | `LOAD_KERNELSU_FAILED` |
| `[stage] SELinux did not return to Enforcing` | `enforce` не восстановился | `ENFORCE_RESTORE_FAILED` (стадия `VERIFY`) |
| `[stage] full cap_bset missing; refusing module load` | у child неполный `cap_bset` | `EXPLOIT_FAILED` (стадия `UAF_CHAIN`) |
| `CHAIN_START ... slide=...` / `CHAIN_EXIT code=N` / `CHAIN_RESULT code=N` | служебные строки `runner.sh` | — |
| `[!] ...` | диагностика нативной части | уровень `ERROR` |

### Приоритет определения исхода (`RootLogClassifier.outcome`)

1. `SELinux did not return to Enforcing` → `ENFORCE_FAILED`
2. маркеры/rc отказа гейта → `GATE_FAILED`
3. маркеры парковки (`P99491_RUN_PARKED`, `-- parking`, ...) → `PARKED`
4. маркеры/rc отказа загрузки LKM → `LOAD_FAILED`
5. `P99491_RUN_TIMEOUT` / exit 62 → `TIMEOUT`
6. `P99491_RUN_FAIL`, прочие fail-маркеры или exit ≠ 0 → `FAILED`
7. `moduleLive && rootActive && selinuxEnforcing` → `SUCCESS`
8. `selinuxEnforcing == false` → `ENFORCE_FAILED`; `moduleLive == false || rootActive == false` → `VERIFY_FAILED`
9. `exitCode == null` → `RUNNING`; иначе → `VERIFY_FAILED`

Диагностика (`RootLogClassifier.diagnose`) переводит исход в `RootError(code, stage, retryable=false)`.

---

## 5. Коды выхода (`ExitCodes`)

| Код | Кто | Значение |
|---|---|---|
| 0 | все | успех |
| 2 | `wacom99491 run` | нарушены предусловия (uid ≠ 2000, ядро ≠ профилю, SELinux ≠ Enforcing) |
| 10 | `wacom99491 run` | tracefs kmem events недоступны |
| 11 | `wacom99491 run` | калибровка не удалась / slide не совпал с pre-leak |
| 12 | `wacom99491 run` | ошибка setup (нет `--stage`, OOM, cred/task discovery failed) |
| 20 | `wacom99491 run` | цепочка завершилась без подтверждённого root (`P99491_RUN_FAIL`) |
| 30 | `wacom99491 run` | parked после cred patch (`P99491_RUN_PARKED`) — **не убивать процессы** |
| 62 | `wacom99491 run` | child не завершился за 90 с (`P99491_RUN_TIMEOUT`) |
| 21 | `stage.sh` | у child неполный `cap_bset` |
| 22 | `stage.sh` | модуль `kernelsu` не стал Live |
| 23 | `stage.sh` | SELinux не вернулся в Enforcing |
| 24 | `stage.sh` | `gate` завершился ошибкой (`vendor gate open failed`) |

`chain.done` содержит код выхода `runner.sh` (= код `wacom99491 run`).

---

## 6. Таймауты и лимиты (`RootEngineConfig`)

| Параметр | По умолчанию | Назначение |
|---|---|---|
| `leakAttempts` / `leakRetryDelayMs` | 3 / 1000 мс | read-only повтор leak |
| `leakTimeoutMs` | 35 000 мс | одна попытка `leak` |
| `probeTimeoutMs` | 20 000 мс | `probe` |
| `shortTimeoutMs` | 10 000 мс | служебные команды (uname/getenforce/grep/sha256sum/rm/mkdir) |
| `launchTimeoutMs` | 8 000 мс | запуск detached `runner.sh` |
| `chainTimeoutMs` | 360 000 мс (6 мин) | ожидание `chain.done` |
| `pollIntervalMs` | 900 мс | период опроса `chain.log` / `chain.done` |
| `verifyAttempts` / `verifyIntervalMs` | 18 / 1000 мс | проверка `kernelsu Live` + `su` + `getenforce` |
| `suTimeoutMs` | 8 000 мс | `su -c id` |
| `logTailBytes` | 131 072 | окно tail для `chain.log` |
| `minUptimeSec` / `minMemAvailableKb` | 45 / 1 000 000 | ресурсные ворота probe (0 = выключить) |
| `pklShort` | `/data/local/tmp/p99491` | короткий путь вместо `/data/system/packages.list` в LKM |

Поведение при отмене (`RootViewModel.cancel()`):

* **до** `BootConsumed` — отменяется текущая read-only команда (процесс `leak`/`probe`
  уничтожается через `Process.destroy()`), состояние возвращается в `IDLE`, повтор
  разрешён, ядро не тронуто;
* **после** `BootConsumed` — движок перестаёт опрашивать `chain.log`, но **не убивает**
  запущенную цепочку (она detached через `setsid`); `bootConsumed` остаётся `true`,
  Start заблокирован до перезагрузки, в лог пишется предупреждение «do NOT retry; reboot».

Таймаут ожидания цепочки (`TIMEOUT`) также **не убивает** процессы: они могут быть
припаркованы с патченными cred; показание — перезагрузка.

---

## 7. Состояние UI во время выполнения

* `state.status`: `IDLE → RUNNING → SUCCESS | ERROR` (отмена возвращает `IDLE`).
* `state.stage`: текущая стадия; при ошибке `FAILED` (ответственный шаг — `error.stage`).
* `state.steps`: 6 шагов (`DEVICE_CHECK`, `CALIBRATION`, `UAF_CHAIN`, `VENDOR_GATE`,
  `LOAD_KERNELSU`, `VERIFY`) со статусами `PENDING/RUNNING/DONE/FAILED`; при ошибке шаг
  `error.stage` помечается `FAILED`, предыдущие — `DONE`, последующие — `PENDING`.
* `state.progress`: 0..1, монотонно растёт; `FAILED` не меняет прогресс; `SUCCESS` = 1.
* `state.logs`: классифицированные строки (до 600).
* `state.bootConsumed`: true после запуска цепочки (и после успеха).
* `state.canStart`: `status != RUNNING && !bootConsumed && !isRootActive`.
