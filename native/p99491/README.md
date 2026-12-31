# VivoRoot 99491 native payload (`wacom99491`)

Standalone aarch64 static executable for the **CVE-2026-99491** Wacom sibling
`touch_input` use-after-free chain, bundled at `assets/p99491/wacom99491`.
It is built entirely from source in this directory; no prebuilt third-party
exploit or gate-bypass binaries are required.

## License and provenance

MIT — see [LICENSE](LICENSE).

The Wacom UAF trigger, tracefs reclaim oracle, `input_dev` write primitive,
EV_PWR chain, credential discovery/patch, `vr.ko` bypass and SELinux window
(`main.c`, `uaf.c`, `trace.c`, `cred.c`, `vr.c`, `selinux.c`, `util.c`) are derived
from [YOUIMARK/cve-2026-99491-vivo-x100s-temproot](https://github.com/YOUIMARK/cve-2026-99491-vivo-x100s-temproot)
(`src/`, MIT, Copyright (c) 2026 vivo-x100s-temproot contributors).

VivoRoot modifications (also MIT):

- **Runtime profile (`wacom.h`, `prof.c`)**: all kernel addresses and struct
  offsets are loaded from a strict `key=value` profile generated on-device by
  `Calibrator99491` (from `boot.img` kallsyms + BTF + `BL` call sites), instead of
  compile-time `target.h` constants. Unknown or missing keys fail closed.
- **`run` entry orchestration (`main.c`)**: exact `uname -r` match, requires
  Enforcing at start, cross-checks KASLR slide against the earlier read-only
  `leak` pass before any UAF write, requires both `cred` and `task` to be found.
  `scan_cred` (`cred.c`) matches on `pid` and `cred_site_low21` of the
  `prepare_creds` allocation site rather than a hardcoded SLUB size pair.
  `patch_cred` propagates failed stores instead of ignoring them.
- **Vendor gate handling (`gate.c`, clean-room)**: after the permissive window
  opens (on 6.1 the `selinux_state - 7` zero store leaves `initialized = 1`
  intact), uses a dedicated tracefs `vr_rd` kprobe for read-back verification,
  clears `module_notify_list` head, disarms `load_module` kprobe `pre_handler`s
  and optionally opens `kh_in_ret`. Module-load gate openness is verified by a
  harmless 256-byte `init_module` probe (`errno != EPERM` means the LSM/vendor
  gate let the syscall reach the module loader). It also feeds the
  `bsp_security` SHA-256 whitelist (when present) and runs the optional `vrhd`
  helper to neutralise `kptr_restrict` restore stores from ring0. Only our own
  kprobe (`-:vr_rd`) is removed afterwards.
- **`vrhd` ring0 helper (`hd/`, GPL-2.0-only, separate kernel module)**: small
  original `.ko` built with NDK clang (`hd/build-hd.ps1`) without any kernel
  source tree. Userspace `KoPatch99491.bindHelper` binds its sole undefined
  symbol `aarch64_insn_patch_text` (`SHN_ABS`), writes exact target vermagic and
  sets `.gnu.linkonce.this_module` `sh_size` from target BTF `sizeof(struct module)`.
  At runtime native writes verified site addresses/fingerprints into `.data`
  `vrhd_cfg`; ring0 checks fingerprints before patching `STR W` -> `STR WZR`
  via `aarch64_insn_patch_text` and zeroes `kptr_restrict`. Source and `LICENSE`
  ship in `hd/` and `assets/p99491/vrhd.ko` is an independent GPL-2.0 module.
- **Slide calibration (`trace.c`)**: matches timer burst records by pid and
  `do_timer_create` call-site low21 plus 2 MiB-aligned slide validity (no longer
  hard-gates on `bytes_alloc == object_size`, which SLUB alignment can break),
  with unfiltered-low21 and text-trace fallbacks.
- **Process lifecycle (`main.c`, `stage.c`, `cred.c`)**: once `cred` patching
  has started, failure never sends SIGKILL or `waitpid`-reaps the child. The
  child attempts to restore `enforce=1` (`E` command) and parks in `pause()`
  until reboot, holding kernel references safely. Re-exec'd children use
  `argv[0] = "wacom99491"` so they cannot match 98260's `own127_v6` log-capture
  process cleanup filter.
- **Post-gate stage (`stage.c`, `assets/p99491/stage.sh`)**: runs a fixed staged
  script in the uid-0 child which sets `/data/adb` to `0711`, verifies `CapBnd`,
  installs the manager's `ksud`, and loads the pre-bound LKM via `loadko` mode:
  in-memory `SYS_init_module` first (bypasses `security_kernel_read_file` hooks
  on `finit_module`), falling back to `finit_module(flags=0)` with params
  `allow_shell=1`. No NoMount/SUSFS LKM and no external loader binary. SELinux
  is restored to Enforcing and verified by reading `/sys/fs/selinux/enforce`
  before exit 0. Child exit wait is capped at 90s without ever SIGKILLing a
  cred-patched child.
  `trace_disable_events()` disables only the kmem trace events/triggers the
  chain enabled.

## Modes

| Mode | Kernel write? | Purpose |
|---|---|---|
| `probe --profile <file>` | None (read-only) | Environment readiness report (`key=value` output) |
| `leak --profile <file>` | None (read-only) | KASLR slide from tracefs posix-timer `kmem` burst; safe to retry |
| `run --profile <file> --stage <sh> --expect-slide <hex>` | UAF, oracle-gated stores | Full single-attempt chain; one UAF flow per boot |
| `loadko <ko> [params]` | `init_module` then `finit_module` syscall | Called by `stage.sh` on an already patched, pre-bound LKM |

Mode may appear before or after `--profile` (mode is the first non-option argument);
callers pass `mode` first (`<binary> leak --profile <file>`).

## Build

Requires Android NDK (verified with r28c) and PowerShell (or run the equivalent
clang command on a Unix host):

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1 -Ndk <path-to-ndk> -Out <out-elf>
```

Equivalent command on Linux/macOS (from this directory):

```sh
<NDK>/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang \
  -O2 -std=gnu11 -static -fno-stack-protector -fno-pic -I. \
  -Wall -Wextra -Wno-unused-parameter \
  -ffile-prefix-map="$PWD"=. -fmacro-prefix-map="$PWD"=. \
  -Wl,--gc-sections -Wl,-s -Wl,--build-id=none -Wl,-z,norelro \
  main.c util.c uaf.c trace.c cred.c stage.c vr.c selinux.c gate.c prof.c \
  -o wacom99491
```

Copy the resulting static ELF to `src/app/src/main/assets/p99491/wacom99491` and
update its SHA-256 in `Profiles.kt` (`P99491_PAYLOAD`).

## Building `vrhd.ko` (GPL-2.0-only helper module)

`hd/vrhd.c` is licensed under GPL-2.0-only (full text in `hd/LICENSE`) and built
independently from the MIT userspace binary:

```powershell
powershell -ExecutionPolicy Bypass -File hd/build-hd.ps1 -NdkHome <path-to-ndk>
```

This produces `src/app/src/main/assets/p99491/vrhd.ko` (~6.6 KB). Kotlin's
`KoPatch99491.bindHelper` finalizes `struct module` size, vermagic and `SHN_ABS`
symbol binding for the exact target kernel at run time.
