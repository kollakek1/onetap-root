package com.onetap.root.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootStepsAndModelsTest {

    // ---------------------------------------------------------------- RootStage / RootSteps

    @Test
    fun `pipeline order is device check calibration uaf gate load verify`() {
        assertEquals(
            listOf(
                RootStage.DEVICE_CHECK,
                RootStage.CALIBRATION,
                RootStage.UAF_CHAIN,
                RootStage.VENDOR_GATE,
                RootStage.LOAD_KERNELSU,
                RootStage.VERIFY,
            ),
            RootStage.PIPELINE,
        )
        assertTrue(RootStage.DONE.isTerminal)
        assertTrue(RootStage.FAILED.isTerminal)
        assertFalse(RootStage.VERIFY.isTerminal)
        assertFalse(RootStage.IDLE.isPipelineStep)
        assertTrue(RootStage.UAF_CHAIN.isPipelineStep)
        assertEquals(3, RootStage.VENDOR_GATE.stepIndex)
    }

    @Test
    fun `initial steps are all pending`() {
        val steps = RootSteps.initial()
        assertEquals(6, steps.size)
        assertTrue(steps.all { it.state == RootStepState.PENDING && it.detail == null })
    }

    @Test
    fun `forStage marks earlier steps done and current running`() {
        val steps = RootSteps.forStage(RootStage.UAF_CHAIN, "Running chain")
        assertEquals(RootStepState.DONE, steps[0].state) // DEVICE_CHECK
        assertEquals(RootStepState.DONE, steps[1].state) // CALIBRATION
        assertEquals(RootStepState.RUNNING, steps[2].state) // UAF_CHAIN
        assertEquals("Running chain", steps[2].detail)
        assertEquals(RootStepState.PENDING, steps[3].state)
        assertEquals(RootStepState.PENDING, steps[5].state)

        val later = RootSteps.forStage(RootStage.VENDOR_GATE, "gate", steps)
        assertEquals(RootStepState.DONE, later[2].state)
        assertEquals("Running chain", later[2].detail) // finished step keeps its detail
        assertEquals(RootStepState.RUNNING, later[3].state)
        assertEquals("gate", later[3].detail)
        assertEquals(RootStepState.PENDING, later[4].state)
    }

    @Test
    fun `forStage DONE marks everything done and IDLE keeps previous steps`() {
        val done = RootSteps.forStage(RootStage.DONE, previous = RootSteps.forStage(RootStage.VERIFY, "v"))
        assertTrue(done.all { it.state == RootStepState.DONE })

        val previous = RootSteps.forStage(RootStage.CALIBRATION, "c")
        assertEquals(previous, RootSteps.forStage(RootStage.IDLE, previous = previous))
    }

    @Test
    fun `forFailure marks failed step and keeps later steps pending`() {
        val running = RootSteps.forStage(RootStage.VENDOR_GATE, "opening gate")
        val failed = RootSteps.forFailure(RootStage.VENDOR_GATE, "gate closed", running)
        assertEquals(RootStepState.DONE, failed[0].state)
        assertEquals(RootStepState.DONE, failed[1].state)
        assertEquals(RootStepState.DONE, failed[2].state)
        assertEquals(RootStepState.FAILED, failed[3].state)
        assertEquals("gate closed", failed[3].detail)
        assertEquals(RootStepState.PENDING, failed[4].state)
        assertEquals(RootStepState.PENDING, failed[5].state)

        // Failure before any pipeline step leaves steps untouched.
        assertEquals(failed, RootSteps.forFailure(RootStage.IDLE, "shizuku", failed))
        assertEquals(failed, RootSteps.forFailure(RootStage.FAILED, "x", failed))
    }

    @Test
    fun `progressFor is monotonic along the pipeline and null for FAILED`() {
        var last = -1f
        RootStage.PIPELINE.forEach { stage ->
            val p = RootSteps.progressFor(stage)!!
            assertTrue("progress must increase at $stage", p > last)
            last = p
        }
        assertEquals(1f, RootSteps.progressFor(RootStage.DONE))
        assertEquals(0f, RootSteps.progressFor(RootStage.IDLE))
        assertNull(RootSteps.progressFor(RootStage.FAILED))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `RootStep rejects non pipeline stages`() {
        RootStep(RootStage.DONE)
    }

    // ---------------------------------------------------------------- DeviceInfo / TargetSpec

    private fun device(
        model: String = "V2425A",
        device: String = "PD2425",
        market: String = "iQOO Neo10",
        kernel: String = TargetSpec.KERNEL_PD2425_17_2_15_3,
        manufacturer: String = "vivo",
    ) = DeviceInfo(
        manufacturer = manufacturer,
        model = model,
        device = device,
        marketName = market,
        kernelRelease = kernel,
    )

    @Test
    fun `TargetSpec matches iQOO Neo10 by model device or market name and exact kernel`() {
        val spec = TargetSpec.IQOO_NEO_10_PD2425
        assertTrue(spec.matchesModel(device()))
        assertTrue(spec.matchesModel(device(model = "PD2425", device = "PD2425", market = "")))
        assertTrue(spec.matchesModel(device(model = "unknown", device = "unknown", market = "iQOO Neo10")))
        assertFalse(spec.matchesModel(device(model = "V2500A", device = "PD2500", market = "iQOO Neo11")))
        assertFalse(spec.matchesModel(DeviceInfo()))

        assertTrue(spec.matchesManufacturer(device()))
        assertTrue(spec.matchesManufacturer(device(manufacturer = ""))) // unknown is not a hard fail
        assertFalse(spec.matchesManufacturer(device(manufacturer = "samsung")))

        assertTrue(spec.matchesKernel(device()))
        assertFalse(spec.matchesKernel(device(kernel = "6.1.172-android14-11-maybe-dirty-extra")))
        assertFalse(spec.matchesKernel(device(kernel = "")))
    }

    @Test
    fun `DeviceInfo displayName and isLoaded`() {
        val d = device().copy(buildDisplay = "PD2425_A_17.2.15.3.W10")
        assertEquals("iQOO Neo10 (V2425A / PD2425)", d.displayName)
        assertTrue(d.isLoaded)
        assertEquals("iQOO Neo10 (V2425A)", d.copy(device = "").displayName)
        assertEquals("V2425A", d.copy(marketName = "", device = "").displayName)
        assertEquals("V2425A", DeviceInfo(model = "V2425A").displayName)
        assertEquals("Unknown device", DeviceInfo().displayName)
        assertFalse(DeviceInfo().isLoaded)
        assertTrue(DeviceInfo(kernelRelease = "x").isLoaded)
    }

    // ---------------------------------------------------------------- RootUiState

    @Test
    fun `RootUiState derived flags drive the start button`() {
        val idle = RootUiState()
        assertTrue(idle.canStart)
        assertFalse(idle.isRunning)
        assertFalse(idle.isRootActive)
        assertEquals(RootStatus.IDLE, idle.status)
        assertNull(idle.failedStage)

        assertFalse(idle.copy(status = RootStatus.RUNNING).canStart)
        assertTrue(idle.copy(status = RootStatus.RUNNING).isRunning)
        assertFalse(idle.copy(bootConsumed = true).canStart)
        assertFalse(idle.copy(device = device().copy(rootActive = true)).canStart)
        assertTrue(idle.copy(device = device().copy(rootActive = true)).isRootActive)
        // After a successful run both bootConsumed and rootActive are true -> cannot start again.
        val success = idle.copy(status = RootStatus.SUCCESS, bootConsumed = true, device = device().copy(rootActive = true))
        assertFalse(success.canStart)
        // Retry after a read-only failure (boot not consumed) is allowed.
        val retryable = idle.copy(status = RootStatus.ERROR, error = RootError(RootErrorCode.PROBE_FAILED, "probe", RootStage.CALIBRATION, retryable = true))
        assertTrue(retryable.canStart)
        assertEquals(RootStage.CALIBRATION, retryable.failedStage)
        // Failure before any step has no failedStage.
        assertNull(idle.copy(error = RootError(RootErrorCode.SHIZUKU_UNAVAILABLE, "no shizuku")).failedStage)
    }

    @Test
    fun `AppSettings defaults to system theme and language`() {
        val s = AppSettings()
        assertEquals(ThemeMode.SYSTEM, s.themeMode)
        assertEquals(AppLanguage.SYSTEM, s.language)
        assertEquals("ru", AppLanguage.RU.tag)
    }
}
