# NOTICE / Third-party components

OneTap Root is an independent MIT-licensed project. It builds on the following open-source work:

## Native exploit harness (`native/p99491/`, `assets/payload/wacom99491`)

- Derived from [YOUIMARK/cve-2026-99491-vivo-x100s-temproot](https://github.com/YOUIMARK/cve-2026-99491-vivo-x100s-temproot)
  (`src/`, MIT, Copyright (c) 2026 vivo-x100s-temproot contributors): Wacom sibling `touch_input`
  UAF trigger, tracefs reclaim oracle, `input_dev` write primitive, EV_PWR chain, credential
  discovery/patch, `vr.ko` bypass, SELinux window.
- Derived from [VivoRoot](https://github.com/aoxzh/VivoRoot) (`src/native/99491`, MIT,
  Copyright (c) 2026 VivoRoot contributors): runtime profile, `gate.c`, `stage.c`/`prof.c`,
  `hd/vrhd.c`, `KoPatch99491`/`KoBinder` logic.
- OneTap Root modifications (MIT): `sym_modules` profile key, direct kprobe-table bucket lookup
  with aggregated-kprobe traversal to neutralise `hooks_defend`'s `load_module` pre_handler,
  longer child wait, Material 3 app and pipeline integration.
- See `native/p99491/LICENSE`.

## `vrhd.ko` (`assets/payload/hd_src.ko`, `native/p99491/hd/`)

- GPL-2.0-only (`native/p99491/hd/LICENSE`), Copyright (c) 2026 VivoRoot contributors.
- Minimal ring0 helper that patches `hooks_defend`'s `kptr_restrict` restore stores via
  `aarch64_insn_patch_text` and resets `kptr_restrict`.

## KernelSU (`assets/payload/ksud`, `assets/payload/ko_src.ko`)

- [KernelSU](https://github.com/tiann/KernelSU) — GPL-2.0. `ksud` and the LKM `ko_src.ko` are
  redistributed unmodified from the KernelSU release referenced by VivoRoot v3.12.0.
- Linux kernel licence text: `LICENSES/GPL-2.0.txt`.

## Application dependencies

- [Shizuku API](https://github.com/RikkaApps/Shizuku-API) — Apache-2.0.
- AndroidX Core / Activity / Lifecycle / Jetpack Compose / Material 3 — Apache-2.0.
- Kotlin, kotlinx.coroutines — Apache-2.0.
- `LICENSES/Apache-2.0.txt`, `LICENSES/GPL-2.0.txt`.

## Agent Skills (development-time only, not part of the APK)

Installed under `.opencode/skills/` (local, ignored by git) from:
[android/skills](https://github.com/android/skills),
[chrisbanes/skills](https://github.com/chrisbanes/skills),
[new-silvermoon/awesome-android-agent-skills](https://github.com/new-silvermoon/awesome-android-agent-skills),
[haidrrrry/compose-kotlin-agent-skills](https://github.com/haidrrrry/compose-kotlin-agent-skills),
[GuillemRoca/agent-skills-android](https://github.com/GuillemRoca/agent-skills-android),
[github/awesome-copilot](https://github.com/github/awesome-copilot) — Apache-2.0 / MIT.
Full list with URLs and commits: `docs/skills-installed*.md`.
