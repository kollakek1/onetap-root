package com.onetap.root.core.model

/**
 * Stages of the one-tap root pipeline.
 *
 * [IDLE], [DONE] and [FAILED] are terminal/status markers; the six stages between them
 * are the pipeline steps shown to the user (see [PIPELINE]). The UI localises titles
 * itself, so the enum carries no user-facing strings.
 */
enum class RootStage {
    IDLE,
    DEVICE_CHECK,
    CALIBRATION,
    UAF_CHAIN,
    VENDOR_GATE,
    LOAD_KERNELSU,
    VERIFY,
    DONE,
    FAILED;

    /** True for [DONE] and [FAILED]. */
    val isTerminal: Boolean
        get() = this == DONE || this == FAILED

    /** True for the six visible pipeline steps. */
    val isPipelineStep: Boolean
        get() = this != IDLE && !isTerminal

    /** 0-based position among [PIPELINE], or -1 for non-step stages. */
    val stepIndex: Int
        get() = PIPELINE.indexOf(this)

    companion object {
        /** Ordered visible steps of the pipeline. */
        val PIPELINE: List<RootStage> = listOf(
            DEVICE_CHECK,
            CALIBRATION,
            UAF_CHAIN,
            VENDOR_GATE,
            LOAD_KERNELSU,
            VERIFY,
        )
    }
}

/** Rendering state of a single pipeline step. */
enum class RootStepState {
    PENDING,
    RUNNING,
    DONE,
    FAILED,
    SKIPPED,
}

/** A pipeline step as rendered by the UI. */
data class RootStep(
    val stage: RootStage,
    val state: RootStepState = RootStepState.PENDING,
    val detail: String? = null,
) {
    init {
        require(stage.isPipelineStep) { "RootStep requires a pipeline stage, got $stage" }
    }
}

/**
 * Pure step/progress derivation shared by the engine and the ViewModel.
 * Kept free of Android and coroutine dependencies so it is trivially unit-testable.
 */
object RootSteps {
    /** Progress (0..1) attached to entering a stage; null for [RootStage.FAILED] (keep last). */
    fun progressFor(stage: RootStage): Float? = when (stage) {
        RootStage.IDLE -> 0f
        RootStage.DEVICE_CHECK -> 0.04f
        RootStage.CALIBRATION -> 0.08f
        RootStage.UAF_CHAIN -> 0.25f
        RootStage.VENDOR_GATE -> 0.70f
        RootStage.LOAD_KERNELSU -> 0.82f
        RootStage.VERIFY -> 0.92f
        RootStage.DONE -> 1f
        RootStage.FAILED -> null
    }

    /** Fresh list with every step PENDING. */
    fun initial(): List<RootStep> = RootStage.PIPELINE.map { RootStep(it, RootStepState.PENDING) }

    /**
     * Derive steps for a newly entered stage: earlier steps become DONE, [stage] becomes
     * RUNNING (or everything DONE for [RootStage.DONE]). Details of finished steps are kept.
     */
    fun forStage(
        stage: RootStage,
        detail: String? = null,
        previous: List<RootStep> = initial(),
    ): List<RootStep> {
        val currentIndex = RootStage.PIPELINE.indexOf(stage)
        return RootStage.PIPELINE.mapIndexed { index, stepStage ->
            val prev = previous.firstOrNull { it.stage == stepStage }
            when {
                stage == RootStage.DONE -> RootStep(stepStage, RootStepState.DONE, prev?.detail)
                currentIndex < 0 -> prev ?: RootStep(stepStage)
                index < currentIndex -> RootStep(stepStage, RootStepState.DONE, prev?.detail)
                index == currentIndex -> RootStep(stepStage, RootStepState.RUNNING, detail ?: prev?.detail)
                else -> RootStep(stepStage, RootStepState.PENDING)
            }
        }
    }

    /**
     * Derive steps for a failed run: steps before [failedStage] are DONE, [failedStage] is
     * FAILED, the rest PENDING. If [failedStage] is not a pipeline step (e.g. failure before
     * device check) the previous steps are returned unchanged.
     */
    fun forFailure(
        failedStage: RootStage,
        detail: String? = null,
        previous: List<RootStep> = initial(),
    ): List<RootStep> {
        val failedIndex = RootStage.PIPELINE.indexOf(failedStage)
        if (failedIndex < 0) return previous
        return RootStage.PIPELINE.mapIndexed { index, stepStage ->
            val prev = previous.firstOrNull { it.stage == stepStage }
            when {
                index < failedIndex -> RootStep(stepStage, RootStepState.DONE, prev?.detail)
                index == failedIndex -> RootStep(stepStage, RootStepState.FAILED, detail ?: prev?.detail)
                else -> RootStep(stepStage, RootStepState.PENDING)
            }
        }
    }
}
