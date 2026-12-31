package com.onetap.root.core.engine

/**
 * Exit codes produced by the native chain pieces. Kept in one place so logs and
 * classifiers agree with `native_mod/main.c` and `stage.sh`.
 */
object ExitCodes {
    const val OK = 0

    /** `wacom99491 run`: precondition failed (uid != 2000, kernel mismatch, not Enforcing...). */
    const val RUN_PRECONDITION = 2

    /** `wacom99491 run`: tracefs kmem events unavailable. */
    const val RUN_TRACEFS = 10

    /** `wacom99491 run`: calibration failed or slide mismatch with the pre-leak. */
    const val RUN_SLIDE = 11

    /** `wacom99491 run`: setup problem (missing --stage, OOM, cred/task discovery failed). */
    const val RUN_SETUP = 12

    /** `wacom99491 run`: chain finished without verified root (`P99491_RUN_FAIL`). */
    const val RUN_FAIL = 20

    /** `wacom99491 run`: parked after cred patch (`P99491_RUN_PARKED`); do NOT kill. */
    const val RUN_PARKED = 30

    /** `wacom99491 run`: child did not exit in 90 s (`P99491_RUN_TIMEOUT`). */
    const val RUN_TIMEOUT = 62

    /** `stage.sh`: full cap_bset missing in the cred-patched child. */
    const val STAGE_CAP_BSET = 21

    /** `stage.sh`: KernelSU module did not become live. */
    const val STAGE_MODULE_NOT_LIVE = 22

    /** `stage.sh`: SELinux did not return to Enforcing. */
    const val STAGE_ENFORCE_NOT_RESTORED = 23

    /** `stage.sh`: vendor gate open failed (`wacom99491 gate` returned non-zero). */
    const val STAGE_GATE_OPEN_FAILED = 24

    fun describe(code: Int): String = when (code) {
        OK -> "ok"
        RUN_PRECONDITION -> "run: precondition failed"
        RUN_TRACEFS -> "run: tracefs kmem events unavailable"
        RUN_SLIDE -> "run: calibration failed or slide mismatch"
        RUN_SETUP -> "run: setup failed (args or cred/task discovery)"
        RUN_FAIL -> "run: chain finished without verified root"
        RUN_PARKED -> "run: parked after cred patch (do not kill processes)"
        RUN_TIMEOUT -> "run: child did not exit in time"
        STAGE_CAP_BSET -> "stage: full cap_bset missing in child"
        STAGE_MODULE_NOT_LIVE -> "stage: kernelsu module did not become live"
        STAGE_ENFORCE_NOT_RESTORED -> "stage: SELinux did not return to Enforcing"
        STAGE_GATE_OPEN_FAILED -> "stage: vendor gate open failed"
        else -> "exit code $code"
    }
}
