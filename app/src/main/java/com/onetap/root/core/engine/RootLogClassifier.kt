package com.onetap.root.core.engine

import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage

/** Coarse outcome of a chain log + final state checks. */
enum class RootOutcome {
    RUNNING,
    SUCCESS,
    GATE_FAILED,
    LOAD_FAILED,
    ENFORCE_FAILED,
    PARKED,
    FAILED,
    TIMEOUT,
    VERIFY_FAILED,
}

/**
 * Pure classification of exploit log lines: severity, pipeline stage transitions and the
 * final outcome/failure diagnosis. All functions are deterministic and side-effect free.
 */
object RootLogClassifier {

    // ---------------------------------------------------------------- severity

    private val SUCCESS_TOKENS = listOf(
        "STAGE_OK",
        "P99491_RUN_OK",
        "P99491_SLIDE=0x",
        "kernelsu module Live",
        "kernelsu_live=true",
        "kernelsu_live=1",
        "gate_open_all rc=0",
        "after enforce restore:",
        "uid=0(root)",
    )

    private val ERROR_TOKENS = listOf(
        "P99491_RUN_FAIL",
        "P99491_RUN_PARKED",
        "P99491_RUN_TIMEOUT",
        "P99491_LEAK_FAIL",
        "KSU_MISSING",
        "module-load gate still closed",
        "vendor gate open failed",
        "kernelsu module did not become live",
        "SELinux did not return to Enforcing",
        "refusing module load",
        "refusing blind gate writes",
        "cannot register vr_rd kprobe",
        "gate_open_all rc=-",
        "unresolved symbols",
        "cannot detect ko cred uid offset",
        "tracefs: cannot enable kmem events",
        "cred patch had failed stores",
        "selinux permissive window not confirmed",
        "discovery failed",
        "slide mismatch",
        "[!]",
        "error",
        "EPERM",
        "FAIL",
    )

    private val WARN_TOKENS = listOf(
        "WARN",
        "warn",
        "ignored",
        "skipping",
        "skip ",
        "not present",
        "denied",
    )

    private val NONZERO_RC_REGEX = Regex("""(?:rc|exit|code)=-?[1-9]\d*""")

    /** Classifies a single log line into a [LogLevel]. */
    fun levelOf(line: String): LogLevel {
        val text = line.trim()
        if (text.isEmpty()) return LogLevel.DEBUG
        // Explicit warnings ("[stage] WARN: ... failed") stay warnings even if they mention a failure.
        if (text.contains("WARN")) return LogLevel.WARN
        val upper = text.uppercase()
        if (ERROR_TOKENS.any { text.contains(it) } || upper.contains("FAILED") || upper.contains("FAILURE") ||
            upper.contains("ERROR") || NONZERO_RC_REGEX.containsMatchIn(text)
        ) {
            // "[+] ..." lines are native progress markers; none of them contain error tokens,
            // but guard anyway so a "[+] ... failed=0" style line is not mislabelled.
            if (text.startsWith("[+]") && !text.contains("[!]") && !upper.contains("FAILED")) {
                return LogLevel.SUCCESS
            }
            return LogLevel.ERROR
        }
        if (SUCCESS_TOKENS.any { text.contains(it) } || text.startsWith("[+]")) return LogLevel.SUCCESS
        if (WARN_TOKENS.any { text.contains(it) }) return LogLevel.WARN
        if (text.startsWith("[*]") || text.startsWith("[debug]", ignoreCase = true) || text.startsWith("[   ")) {
            return LogLevel.DEBUG
        }
        return LogLevel.INFO
    }

    // ---------------------------------------------------------------- stage detection

    private val GATE_STAGE_TOKENS = listOf(
        "[stage] root-side vendor gate open",
        "[gate-mode]",
        "[gate]",
        "[hd]",
        "vendor gate open failed",
        "gate rc=",
    )

    private val LOAD_STAGE_TOKENS = listOf(
        "[stage] calling finit_module via loadko",
        "[stage] loadko rc=",
        "[load] ",
        "[stage] kernelsu module Live",
        "kernelsu module did not become live",
        "kernelsu_live=",
    )

    private val VERIFY_STAGE_TOKENS = listOf(
        "[stage] after enforce restore",
        "STAGE_OK",
        "SELinux did not return to Enforcing",
        "[child] stage script exit",
        "P99491_RUN_OK",
        "P99491_RUN_FAIL",
        "P99491_RUN_PARKED",
        "P99491_RUN_TIMEOUT",
        "run summary:",
    )

    private val UAF_STAGE_TOKENS = listOf(
        "CHAIN_START",
        "[+] tracefs(raw)",
        "[+] slide=",
        "[cred]",
        "[+] cred:",
        "uaf:",
        "[+] vr:",
        "[+] chain:",
        "selinux permissive window",
        "[+] waking child",
        "[child] woke",
        "[stage] start ",
        "[stage] CapBnd",
        "[stage] full cap_bset",
    )

    /**
     * Maps a log line to the pipeline stage it belongs to, or null when the line does not
     * indicate a stage transition. Callers only move forward through [RootStage.PIPELINE].
     */
    fun detectStage(line: String): RootStage? {
        val text = line.trim()
        if (text.isEmpty()) return null
        return when {
            VERIFY_STAGE_TOKENS.any { text.contains(it) } -> RootStage.VERIFY
            GATE_STAGE_TOKENS.any { text.contains(it) } -> RootStage.VENDOR_GATE
            LOAD_STAGE_TOKENS.any { text.contains(it) } -> RootStage.LOAD_KERNELSU
            UAF_STAGE_TOKENS.any { text.contains(it) } -> RootStage.UAF_CHAIN
            else -> null
        }
    }

    // ---------------------------------------------------------------- outcome

    private val ENFORCE_FAIL_MARKERS = listOf("SELinux did not return to Enforcing")

    private val GATE_FAIL_MARKERS = listOf(
        "module-load gate still closed",
        "vendor gate open failed",
        "cannot register vr_rd kprobe",
        "refusing blind gate writes",
        "gate_open_all rc=-",
    )
    private val GATE_FAIL_RC_REGEX = Regex("""\[stage]\s+gate rc=[1-9]\d*""")

    private val LOAD_FAIL_MARKERS = listOf(
        "kernelsu module did not become live",
        "no module inserted",
        "unresolved symbols",
    )
    private val LOAD_FAIL_RC_REGEX = Regex("""\[stage]\s+loadko rc=[1-9]\d*""")

    private val PARKED_MARKERS = listOf(
        "P99491_RUN_PARKED",
        "-- parking",
        "burst miss -- parking",
        "plant1 burst missed",
        "parking without reap",
    )

    private val TIMEOUT_MARKERS = listOf("P99491_RUN_TIMEOUT")

    private val FAIL_MARKERS = listOf(
        "P99491_RUN_FAIL",
        "P99491_LEAK_FAIL",
        "KSU_MISSING",
        "discovery failed",
        "slide mismatch",
        "cred patch had failed stores",
        "full cap_bset missing",
        "full cap_bset failed",
        "selinux permissive window not confirmed",
        "tracefs: cannot enable kmem events",
        "[!] run failed after cred patch",
        "refusing module load",
        "cannot read boot_id",
    )

    /**
     * Classifies the final outcome of a chain run.
     *
     * Precedence: enforce-restore failure → gate failure → parked → load failure → timeout
     * → explicit exploit failure → verified success → state-based verification failure.
     * [exitCode] is the value from `chain.done` (null when the chain has not finished).
     * State arguments are optional; pass null to skip that check.
     */
    fun outcome(
        log: String,
        exitCode: Int? = null,
        moduleLive: Boolean? = null,
        rootActive: Boolean? = null,
        selinuxEnforcing: Boolean? = null,
    ): RootOutcome {
        if (ENFORCE_FAIL_MARKERS.any { log.contains(it) }) return RootOutcome.ENFORCE_FAILED
        if (GATE_FAIL_MARKERS.any { log.contains(it) } || GATE_FAIL_RC_REGEX.containsMatchIn(log)) {
            return RootOutcome.GATE_FAILED
        }
        if (PARKED_MARKERS.any { log.contains(it) }) return RootOutcome.PARKED
        if (LOAD_FAIL_MARKERS.any { log.contains(it) } || LOAD_FAIL_RC_REGEX.containsMatchIn(log)) {
            return RootOutcome.LOAD_FAILED
        }
        if (exitCode == ExitCodes.RUN_TIMEOUT || TIMEOUT_MARKERS.any { log.contains(it) }) {
            return RootOutcome.TIMEOUT
        }
        if (FAIL_MARKERS.any { log.contains(it) } || (exitCode != null && exitCode != ExitCodes.OK)) {
            return RootOutcome.FAILED
        }
        val stateKnown = moduleLive != null || rootActive != null || selinuxEnforcing != null
        if (stateKnown && moduleLive == true && rootActive == true && selinuxEnforcing == true) {
            return RootOutcome.SUCCESS
        }
        if (selinuxEnforcing == false) return RootOutcome.ENFORCE_FAILED
        if (stateKnown && (moduleLive == false || rootActive == false)) return RootOutcome.VERIFY_FAILED
        if (exitCode == null) return RootOutcome.RUNNING
        return RootOutcome.VERIFY_FAILED
    }

    /**
     * Converts a non-success [RootOutcome] into a user-facing [RootError] with a stable
     * code, the responsible pipeline stage and whether a same-boot retry is safe.
     *
     * @param lastStage last stage reached before the chain finished (used for timeout /
     *   generic failure attribution)
     */
    fun diagnose(outcome: RootOutcome, lastStage: RootStage, exitCode: Int? = null): RootError = when (outcome) {
        RootOutcome.GATE_FAILED -> RootError(
            code = RootErrorCode.GATE_FAILED,
            message = "Vendor module-load gate (hooks_defend / module_notify_list) could not be opened. " +
                "Kernel state is spent: reboot the device before retrying.",
            stage = RootStage.VENDOR_GATE,
            retryable = false,
        )
        RootOutcome.LOAD_FAILED -> RootError(
            code = RootErrorCode.LOAD_KERNELSU_FAILED,
            message = "KernelSU LKM did not load or did not become live. Reboot before retrying.",
            stage = RootStage.LOAD_KERNELSU,
            retryable = false,
        )
        RootOutcome.ENFORCE_FAILED -> RootError(
            code = RootErrorCode.ENFORCE_RESTORE_FAILED,
            message = "SELinux did not return to Enforcing after the chain. Reboot immediately and check getenforce.",
            stage = RootStage.VERIFY,
            retryable = false,
        )
        RootOutcome.PARKED -> RootError(
            code = RootErrorCode.EXPLOIT_PARKED,
            message = "Exploit chain parked after cred patch. Do NOT kill residual processes; reboot the device.",
            stage = RootStage.UAF_CHAIN,
            retryable = false,
        )
        RootOutcome.TIMEOUT -> RootError(
            code = RootErrorCode.TIMEOUT,
            message = "Exploit chain did not finish in time (it may still be running). " +
                "Do not retry in this boot — reboot the device.",
            stage = lastStage.takeIf { it.isPipelineStep }
                ?.takeIf { it != RootStage.VERIFY } ?: RootStage.UAF_CHAIN,
            retryable = false,
        )
        RootOutcome.FAILED -> RootError(
            code = RootErrorCode.EXPLOIT_FAILED,
            message = "Exploit chain failed (${exitCode?.let { ExitCodes.describe(it) } ?: "no exit code"}). " +
                "Kernel state may be spent: reboot before retrying.",
            stage = lastStage.takeIf { it == RootStage.VENDOR_GATE || it == RootStage.LOAD_KERNELSU }
                ?: RootStage.UAF_CHAIN,
            retryable = false,
        )
        RootOutcome.VERIFY_FAILED -> RootError(
            code = RootErrorCode.VERIFY_FAILED,
            message = "Chain finished but root was not verified (module live / su uid=0 / Enforcing). " +
                "Reboot before retrying.",
            stage = RootStage.VERIFY,
            retryable = false,
        )
        RootOutcome.RUNNING -> RootError(
            code = RootErrorCode.UNKNOWN,
            message = "Exploit chain outcome is unknown.",
            stage = lastStage.takeIf { it.isPipelineStep } ?: RootStage.UAF_CHAIN,
            retryable = false,
        )
        RootOutcome.SUCCESS -> RootError(
            code = RootErrorCode.UNKNOWN,
            message = "Unexpected diagnose() call for SUCCESS.",
            stage = RootStage.VERIFY,
            retryable = false,
        )
    }
}
