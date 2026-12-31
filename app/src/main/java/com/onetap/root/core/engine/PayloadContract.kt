package com.onetap.root.core.engine

import com.onetap.root.core.model.RootStage
import com.onetap.root.core.shell.ShizukuShellExecutor
import com.onetap.root.core.shell.ShellQuote

/** Whether a payload file is supplied by the packager or produced on device. */
enum class PayloadFileKind {
    /** Shipped in the payload (`assets/payload/...` or a staged directory). */
    INPUT,

    /** Produced on device (KO binding) or optionally supplied pre-bound for a known slide. */
    DERIVED,
}

/**
 * One payload file of the OneTap Root exploit.
 *
 * @property name logical name inside the payload source
 * @property destination path relative to the payload root (`/data/local/tmp/onetap`)
 * @property mode octal file mode to apply on device
 * @property kind input vs. device-derived
 * @property required true for unconditional inputs (see [PayloadContract.missingRequired])
 * @property description human-readable purpose
 */
data class PayloadFile(
    val name: String,
    val destination: String,
    val mode: Int,
    val kind: PayloadFileKind,
    val required: Boolean,
    val description: String,
) {
    fun absolutePath(root: String = PayloadContract.DEFAULT_ROOT): String = "$root/$destination"
}

/** How the bound KO images are obtained for the current boot. */
enum class BindingMode {
    /** Bind `ko_src.ko` / `hd_src.ko` on device against the leaked KASLR slide. */
    ON_DEVICE_BIND,

    /** Use `ko_bound.ko` / `hd_bound.ko` shipped in the payload (debug / replay only). */
    PREBOUND,
}

/**
 * Single source of truth for the payload layout, validation rules and command templates.
 *
 * ## Expected payload files
 *
 * | File | Destination (under root) | Mode | Kind | Notes |
 * |---|---|---|---|---|
 * | `wacom99491` | `tools/wacom99491` | 0755 | input, required | static AArch64 ELF, modes probe/leak/gate/run/loadko |
 * | `target.conf` | `work/target.conf` | 0644 | input, required | calibrated `key=value` profile, `release=` must equal `uname -r` |
 * | `ksyms.txt` | `work/ksyms.txt` | 0644 | input, required | `symbol=0xaddr` link-time VAs from boot.img kallsyms |
 * | `ksud` | `work/ksud` | 0755 | input, required | KernelSU manager `ksud`, copied to `/data/adb/ksud` by stage.sh |
 * | `stage.sh` | `work/stage.sh` | 0755 | input, required | uid-0 child script: cap check, `gate`, `loadko ko_bound.ko`, enforce restore, `STAGE_OK` |
 * | `ko_src.ko` | `work/ko_src.ko` | 0644 | input | unbound KernelSU LKM (from manager APK) for on-device binding |
 * | `hd_src.ko` | `work/hd_src.ko` | 0644 | input | unbound `vrhd.ko` GPL helper for on-device binding |
 * | `ko.properties` | `work/ko.properties` | 0644 | input | `module_size=`, `vermagic=`, `release=` for binding |
 * | `ko_bound.ko` | `work/ko_bound.ko` | 0644 | derived | bound KernelSU LKM for the current slide (payload fallback for debug) |
 * | `hd_bound.ko` | `work/hd_bound.ko` | 0644 | derived | bound `vrhd.ko` for the current slide |
 * | `hd.cfg` | `work/hd.cfg` | 0644 | input (optional) | `cfg_off=N`; required only for pre-bound payloads |
 *
 * Binding inputs: either (`ko_src.ko` + `hd_src.ko`, preferred — see [BindingMode.ON_DEVICE_BIND])
 * or (`ko_bound.ko` + `hd_bound.ko` + `hd.cfg`, [BindingMode.PREBOUND]).
 *
 * Runtime artifacts written by the engine (not payload): `work/runner.sh`, `work/slide.txt`,
 * `work/hd.cfg`, `work/ko.sha.bin`, `work/hd.sha.bin`, `work/chain.log`, `work/chain.done`,
 * `work/chain.status`, `state/boot.attempted`, `state/boot.loaded`.
 */
object PayloadContract {

    const val DEFAULT_ROOT = "/data/local/tmp/onetap"

    /** Suggested APK assets folder: `assets/payload/`. */
    const val ASSET_DIR = "payload"

    const val DIR_TOOLS = "tools"
    const val DIR_WORK = "work"
    const val DIR_STATE = "state"

    const val NAME_WACOM = "wacom99491"
    const val NAME_TARGET_CONF = "target.conf"
    const val NAME_KSYMS = "ksyms.txt"
    const val NAME_KSUD = "ksud"
    const val NAME_STAGE_SH = "stage.sh"
    const val NAME_KO_SRC = "ko_src.ko"
    const val NAME_HD_SRC = "hd_src.ko"
    const val NAME_KO_PROPS = "ko.properties"
    const val NAME_KO_BOUND = "ko_bound.ko"
    const val NAME_HD_BOUND = "hd_bound.ko"
    const val NAME_HD_CFG = "hd.cfg"

    // Runtime artifacts (not payload inputs).
    const val NAME_RUNNER_SH = "runner.sh"
    const val NAME_SLIDE_TXT = "slide.txt"
    const val NAME_KO_SHA_BIN = "ko.sha.bin"
    const val NAME_HD_SHA_BIN = "hd.sha.bin"
    const val NAME_CHAIN_LOG = "chain.log"
    const val NAME_CHAIN_DONE = "chain.done"
    const val NAME_CHAIN_STATUS = "chain.status"
    const val NAME_BOOT_ATTEMPTED = "boot.attempted"
    const val NAME_BOOT_LOADED = "boot.loaded"

    /** Marker echoed by [launchCommand] when the detached runner was started. */
    const val LAUNCH_MARKER = "ONETAP_LAUNCHED"

    private const val MODE_0644 = 0x1A4
    private const val MODE_0755 = 0x1ED

    /** The payload file contract. Order matters for staging: tools first, then work files. */
    val files: List<PayloadFile> = listOf(
        PayloadFile(
            name = NAME_WACOM,
            destination = "$DIR_TOOLS/$NAME_WACOM",
            mode = MODE_0755,
            kind = PayloadFileKind.INPUT,
            required = true,
            description = "CVE-2026-99491 native harness (probe/leak/gate/run/loadko)",
        ),
        PayloadFile(
            name = NAME_TARGET_CONF,
            destination = "$DIR_WORK/$NAME_TARGET_CONF",
            mode = MODE_0644,
            kind = PayloadFileKind.INPUT,
            required = true,
            description = "calibrated target profile (key=value) for the exact kernel build",
        ),
        PayloadFile(
            name = NAME_KSYMS,
            destination = "$DIR_WORK/$NAME_KSYMS",
            mode = MODE_0644,
            kind = PayloadFileKind.INPUT,
            required = true,
            description = "kernel symbol table (name=0xaddr) exported from boot.img kallsyms",
        ),
        PayloadFile(
            name = NAME_KSUD,
            destination = "$DIR_WORK/$NAME_KSUD",
            mode = MODE_0755,
            kind = PayloadFileKind.INPUT,
            required = true,
            description = "KernelSU manager daemon (su/ksud), installed to /data/adb/ksud by stage.sh",
        ),
        PayloadFile(
            name = NAME_STAGE_SH,
            destination = "$DIR_WORK/$NAME_STAGE_SH",
            mode = MODE_0755,
            kind = PayloadFileKind.INPUT,
            required = true,
            description = "uid-0 child stage: caps check, vendor gate, loadko ko_bound.ko, Enforcing restore",
        ),
        PayloadFile(
            name = NAME_KO_SRC,
            destination = "$DIR_WORK/$NAME_KO_SRC",
            mode = MODE_0644,
            kind = PayloadFileKind.INPUT,
            required = false,
            description = "unbound KernelSU LKM for on-device binding against the leaked slide",
        ),
        PayloadFile(
            name = NAME_HD_SRC,
            destination = "$DIR_WORK/$NAME_HD_SRC",
            mode = MODE_0644,
            kind = PayloadFileKind.INPUT,
            required = false,
            description = "unbound vrhd.ko helper (kptr_restrict restore neutraliser) for on-device binding",
        ),
        PayloadFile(
            name = NAME_KO_PROPS,
            destination = "$DIR_WORK/$NAME_KO_PROPS",
            mode = MODE_0644,
            kind = PayloadFileKind.INPUT,
            required = false,
            description = "KO metadata: module_size, vermagic, release (needed for on-device binding)",
        ),
        PayloadFile(
            name = NAME_HD_CFG,
            destination = "$DIR_WORK/$NAME_HD_CFG",
            mode = MODE_0644,
            kind = PayloadFileKind.INPUT,
            required = false,
            description = "cfg_off=N for a pre-bound vrhd.ko (prebound payloads only)",
        ),
        PayloadFile(
            name = NAME_KO_BOUND,
            destination = "$DIR_WORK/$NAME_KO_BOUND",
            mode = MODE_0644,
            kind = PayloadFileKind.DERIVED,
            required = false,
            description = "bound KernelSU LKM for the current slide (produced by KoBinder or shipped pre-bound)",
        ),
        PayloadFile(
            name = NAME_HD_BOUND,
            destination = "$DIR_WORK/$NAME_HD_BOUND",
            mode = MODE_0644,
            kind = PayloadFileKind.DERIVED,
            required = false,
            description = "bound vrhd.ko helper for the current slide (produced by KoBinder or shipped pre-bound)",
        ),
    )

    /** Unconditional required inputs (binding group handled separately by [bindingMode]). */
    val requiredInputNames: List<String> = listOf(NAME_WACOM, NAME_TARGET_CONF, NAME_KSYMS, NAME_KSUD, NAME_STAGE_SH)

    /** Required keys in `target.conf` (superset of what the harness and gate need). */
    val REQUIRED_CONF_KEYS: Set<String> = setOf(
        "release",
        "sym_inject_event",
        "sym_selinux_state",
        "sym_module_notify_list",
        "sym_load_module",
        "sym_modules",
        "sym_kprobe_table",
        "sym_kptr_restrict",
        "sym_sysctl_bootid",
        "sym_tp_sys_exit",
        "sym_aggr_pre_handler",
        "sym_pre_handler_kretprobe",
        "timer_site_low21",
        "cred_site_low21",
        "task_site_low21",
        "cred_uid",
        "cred_euid",
        "ts_real_cred",
        "ts_cred",
        "target_bounds_lo",
        "target_bounds_hi",
    )

    /** Markers that must be present in `stage.sh` (gated stage, working chain). */
    val REQUIRED_STAGE_MARKERS: List<String> = listOf(
        "#!/system/bin/sh",
        "loadko",
        "ko_bound.ko",
        "STAGE_OK",
        "gate",
        "/sys/fs/selinux/enforce",
    )

    /** Minimum number of symbol entries accepted in `ksyms.txt`. */
    const val MIN_KSYMS_ENTRIES = 100

    private val KSYMS_LINE = Regex("""^[^\s=]+=0x[0-9a-fA-F]{1,16}$""")
    private val ROOT_PATH = Regex("""^/[A-Za-z0-9_./-]+$""")

    fun find(name: String): PayloadFile? = files.firstOrNull { it.name == name }

    fun destinationFor(name: String, root: String = DEFAULT_ROOT): String? {
        val file = find(name) ?: return null
        return file.absolutePath(validateRoot(root))
    }

    fun toolsDir(root: String = DEFAULT_ROOT): String = "${validateRoot(root)}/$DIR_TOOLS"

    fun workDir(root: String = DEFAULT_ROOT): String = "${validateRoot(root)}/$DIR_WORK"

    fun stateDir(root: String = DEFAULT_ROOT): String = "${validateRoot(root)}/$DIR_STATE"

    /** Rejects roots that could break out of the quoting context (no quotes/whitespace). */
    fun validateRoot(root: String): String {
        require(ROOT_PATH.matches(root) && !root.contains("..")) { "Invalid payload root: $root" }
        return root
    }

    /**
     * Required-file check. Returns human-readable missing items; empty list means complete.
     * Binding inputs are satisfied by either on-device binding inputs or pre-bound files.
     */
    fun missingRequired(available: Set<String>, bindingMode: BindingMode? = bindingMode(available)): List<String> {
        val missing = ArrayList<String>()
        requiredInputNames.filter { it !in available }.forEach { missing.add(it) }
        if (bindingMode == null) {
            missing.add("$NAME_KO_SRC + $NAME_HD_SRC (or $NAME_KO_BOUND + $NAME_HD_BOUND)")
        }
        if (bindingMode == BindingMode.ON_DEVICE_BIND) {
            if (NAME_KO_PROPS !in available) missing.add("$NAME_KO_PROPS (module_size/vermagic for on-device binding)")
        }
        if (bindingMode == BindingMode.PREBOUND && NAME_HD_CFG !in available) {
            missing.add("$NAME_HD_CFG (cfg_off for pre-bound vrhd.ko)")
        }
        return missing
    }

    /** Selects how bound KO images are obtained, or null when the binding group is incomplete. */
    fun bindingMode(available: Set<String>): BindingMode? = when {
        NAME_KO_SRC in available && NAME_HD_SRC in available -> BindingMode.ON_DEVICE_BIND
        NAME_KO_BOUND in available && NAME_HD_BOUND in available -> BindingMode.PREBOUND
        else -> null
    }

    // ---------------------------------------------------------------- validation

    /**
     * Validates the content of a payload file. Returns a list of problems; empty means valid.
     * Unknown names return a single "unknown payload file" problem.
     */
    fun validate(name: String, bytes: ByteArray): List<String> = when (name) {
        NAME_WACOM -> validateElf(name, bytes, relocatable = false, minSize = 1024)
        NAME_KSUD -> validateElf(name, bytes, relocatable = false, minSize = 64)
        NAME_KO_SRC, NAME_HD_SRC, NAME_KO_BOUND, NAME_HD_BOUND -> validateElf(name, bytes, relocatable = true, minSize = 64)
        NAME_TARGET_CONF -> validateTargetConf(bytes.toString(Charsets.UTF_8))
        NAME_KSYMS -> validateKsyms(bytes.toString(Charsets.UTF_8))
        NAME_STAGE_SH -> validateStageScript(bytes.toString(Charsets.UTF_8))
        NAME_KO_PROPS -> validateKeyValueText(name, bytes.toString(Charsets.UTF_8))
        NAME_HD_CFG -> validateHdCfg(bytes.toString(Charsets.UTF_8))
        else -> listOf("$name: unknown payload file")
    }

    /** ELF64 little-endian AArch64 header check (`ET_REL` for `.ko`, `ET_EXEC/ET_DYN` for binaries). */
    fun validateElf(name: String, bytes: ByteArray, relocatable: Boolean, minSize: Int = 64): List<String> {
        val problems = ArrayList<String>()
        if (bytes.size < 64) {
            problems.add("$name: too small for an ELF file (${bytes.size} bytes)")
            return problems
        }
        if (bytes.size < minSize) problems.add("$name: suspiciously small (${bytes.size} < $minSize bytes)")
        if (bytes[0] != 0x7f.toByte() || bytes[1] != 'E'.code.toByte() ||
            bytes[2] != 'L'.code.toByte() || bytes[3] != 'F'.code.toByte()
        ) {
            problems.add("$name: not an ELF file (bad magic)")
            return problems
        }
        if ((bytes[4].toInt() and 0xFF) != 2) problems.add("$name: not ELF64 (EI_CLASS=${bytes[4].toInt() and 0xFF})")
        if ((bytes[5].toInt() and 0xFF) != 1) problems.add("$name: not little-endian (EI_DATA=${bytes[5].toInt() and 0xFF})")
        val type = u16(bytes, 16)
        val machine = u16(bytes, 18)
        if (relocatable && type != 1) problems.add("$name: expected relocatable ET_REL (1), got e_type=$type")
        if (!relocatable && type != 2 && type != 3) {
            problems.add("$name: expected executable ELF (ET_EXEC=2 / ET_DYN=3), got e_type=$type")
        }
        if (machine != 183) problems.add("$name: expected AArch64 (e_machine=183), got $machine")
        return problems
    }

    /** `target.conf`: `key=value` lines, required keys present, `release` non-empty. */
    fun validateTargetConf(text: String): List<String> {
        val problems = ArrayList<String>()
        val values = HashMap<String, String>()
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val eq = line.indexOf('=')
            if (eq <= 0) {
                problems.add("target.conf:${index + 1}: expected key=value, got '${line.take(40)}'")
                return@forEachIndexed
            }
            values[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
        }
        val missing = REQUIRED_CONF_KEYS.filter { values[it].isNullOrBlank() }
        if (missing.isNotEmpty()) problems.add("target.conf: missing required keys: ${missing.joinToString(", ")}")
        if (values["release"].isNullOrBlank()) problems.add("target.conf: release must not be empty")
        return problems
    }

    /** `ksyms.txt`: comment header + `name=0xhex` lines; at least [MIN_KSYMS_ENTRIES] entries. */
    fun validateKsyms(text: String): List<String> {
        val problems = ArrayList<String>()
        var valid = 0
        var invalid = 0
        var firstInvalid = ""
        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            if (KSYMS_LINE.matches(line)) {
                valid++
            } else {
                invalid++
                if (firstInvalid.isEmpty()) firstInvalid = line.take(60)
            }
        }
        if (valid < MIN_KSYMS_ENTRIES) problems.add("ksyms.txt: too few symbols ($valid < $MIN_KSYMS_ENTRIES)")
        if (invalid > 0) problems.add("ksyms.txt: $invalid malformed line(s), first: '$firstInvalid'")
        return problems
    }

    /** `stage.sh`: must be the gated working script, not the legacy gate-less one. */
    fun validateStageScript(text: String): List<String> {
        val problems = ArrayList<String>()
        if (text.isBlank()) return listOf("stage.sh: empty file")
        REQUIRED_STAGE_MARKERS.forEach { marker ->
            if (!text.contains(marker)) problems.add("stage.sh: missing required marker '$marker'")
        }
        return problems
    }

    /** Generic `key=value` text validation (comments and blank lines allowed). */
    fun validateKeyValueText(name: String, text: String): List<String> {
        val problems = ArrayList<String>()
        var entries = 0
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val eq = line.indexOf('=')
            if (eq <= 0) {
                problems.add("$name:${index + 1}: expected key=value")
            } else {
                entries++
            }
        }
        if (entries == 0) problems.add("$name: no key=value entries")
        return problems
    }

    /** `hd.cfg` must contain `cfg_off=<non-negative decimal>`. */
    fun validateHdCfg(text: String): List<String> = parseCfgOffset(text)?.let { emptyList() }
        ?: listOf("hd.cfg: expected 'cfg_off=<offset>', got '${text.trim().take(40)}'")

    fun parseCfgOffset(text: String): Int? {
        val match = Regex("""cfg_off=(\d+)""").find(text) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it >= 0 }
    }

    // ---------------------------------------------------------------- command templates

    /** Clean staging dirs (keeps `state/`) and create the layout with 0700 permissions. */
    fun prepareDirsCommand(root: String = DEFAULT_ROOT): String {
        val r = validateRoot(root)
        val tools = ShellQuote.quote("$r/$DIR_TOOLS")
        val work = ShellQuote.quote("$r/$DIR_WORK")
        val state = ShellQuote.quote("$r/$DIR_STATE")
        val rootQ = ShellQuote.quote(r)
        return "rm -rf $tools $work && mkdir -p $tools $work $state && chmod 700 $rootQ $tools $work $state"
    }

    /** Read-only environment probe: reports uid/context/page size/uhid/tracefs/release. */
    fun probeCommand(root: String = DEFAULT_ROOT): String {
        val r = validateRoot(root)
        val wacom = ShellQuote.quote("$r/$DIR_TOOLS/$NAME_WACOM")
        val conf = ShellQuote.quote("$r/$DIR_WORK/$NAME_TARGET_CONF")
        return "$wacom probe --profile $conf 2>&1"
    }

    /** Read-only KASLR slide leak (mode must come before `--profile`). */
    fun leakCommand(root: String = DEFAULT_ROOT): String {
        val r = validateRoot(root)
        val wacom = ShellQuote.quote("$r/$DIR_TOOLS/$NAME_WACOM")
        val conf = ShellQuote.quote("$r/$DIR_WORK/$NAME_TARGET_CONF")
        return "$wacom leak --profile $conf 2>&1"
    }

    /** `sha256sum` invocation for on-device staging verification. */
    fun sha256Command(paths: List<String>): String =
        "sha256sum " + paths.joinToString(" ") { ShellQuote.quote(it) } + " 2>/dev/null"

    /**
     * Content of `work/runner.sh`: runs the single-shot native chain with the pre-leaked
     * slide and records its exit code in `chain.done` / `chain.status`.
     */
    fun runnerScript(root: String = DEFAULT_ROOT): String {
        val r = validateRoot(root)
        return buildString {
            appendLine("#!/system/bin/sh")
            appendLine("# Generated by OneTap Root. Single-shot CVE-2026-99491 chain runner.")
            appendLine("W=$r/$DIR_WORK")
            appendLine("TOOLS=$r/$DIR_TOOLS")
            appendLine("SLIDE=\$(cat \"\$W/$NAME_SLIDE_TXT\" 2>/dev/null | tr -d '\\r\\n ')")
            appendLine("echo \"CHAIN_START uid=\$(id -u 2>/dev/null) slide=\$SLIDE\"")
            appendLine("\"\$TOOLS/$NAME_WACOM\" run --profile \"\$W/$NAME_TARGET_CONF\" --stage \"\$W/$NAME_STAGE_SH\" --expect-slide \"\$SLIDE\"")
            appendLine("rc=\$?")
            appendLine("echo \"CHAIN_EXIT code=\$rc\"")
            appendLine("printf '%s\\n' \"\$rc\" > \"\$W/$NAME_CHAIN_DONE.tmp\" 2>/dev/null && mv -f \"\$W/$NAME_CHAIN_DONE.tmp\" \"\$W/$NAME_CHAIN_DONE\" 2>/dev/null")
            appendLine("echo \"CHAIN_RESULT code=\$rc\" > \"\$W/$NAME_CHAIN_STATUS\" 2>/dev/null")
            appendLine("exit \"\$rc\"")
        }
    }

    /**
     * Launches `runner.sh` detached from the Shizuku shell session (`setsid`, stdout/stderr
     * to `chain.log`), so cancelling the engine wait never kills a cred-patched chain.
     * Echoes [LAUNCH_MARKER] on success.
     */
    fun launchCommand(root: String = DEFAULT_ROOT): String {
        val r = validateRoot(root)
        val work = "$r/$DIR_WORK"
        // root is validated to [A-Za-z0-9_./-], so double quotes inside `sh -c '...'` are safe.
        val runner = "$work/$NAME_RUNNER_SH"
        val log = "$work/$NAME_CHAIN_LOG"
        val q = ShellQuote::quote
        val inner = "sh \"$runner\" >\"$log\" 2>&1 </dev/null &"
        return "cd ${q(work)} && rm -f ${q(log)} ${q("$work/$NAME_CHAIN_DONE")} ${q("$work/$NAME_CHAIN_STATUS")} " +
            "${q("$work/$NAME_CHAIN_DONE.tmp")} && setsid sh -c ${q(inner)} && echo $LAUNCH_MARKER"
    }

    /** Content of `hd.cfg` written next to `hd_bound.ko`. */
    fun hdCfgContent(cfgOffset: Int): String = "cfg_off=$cfgOffset\n"

    /** Stage label for a given pipeline stage (used in engine log messages). */
    fun stageLabel(stage: RootStage): String = when (stage) {
        RootStage.IDLE -> "idle"
        RootStage.DEVICE_CHECK -> "device check"
        RootStage.CALIBRATION -> "payload staging, slide leak, KO binding"
        RootStage.UAF_CHAIN -> "UAF chain"
        RootStage.VENDOR_GATE -> "vendor gate"
        RootStage.LOAD_KERNELSU -> "KernelSU load"
        RootStage.VERIFY -> "verification"
        RootStage.DONE -> "done"
        RootStage.FAILED -> "failed"
    }

    /** Command that verifies `su -c id` from the shell (same as `ShizukuShellExecutor.isRootActive`). */
    fun rootIdCommand(): String = ShizukuShellExecutor.ROOT_CHECK_COMMAND

    /** File mode constants exposed for tests / callers. */
    object Modes {
        const val PRIVATE_FILE = MODE_0644
        const val EXECUTABLE = MODE_0755
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
}
