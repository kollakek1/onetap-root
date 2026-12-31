package com.onetap.root.core.engine

import com.onetap.root.core.data.DeviceInfoProvider
import com.onetap.root.core.data.PayloadSource
import com.onetap.root.core.data.ShellDeviceInfoProvider
import com.onetap.root.core.model.LogLevel
import com.onetap.root.core.model.RootError
import com.onetap.root.core.model.RootErrorCode
import com.onetap.root.core.model.RootStage
import com.onetap.root.core.model.RootSteps
import com.onetap.root.core.shell.ShellExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Realistic implementation of the OneTap Root pipeline for PD2425 (iQOO Neo10, OriginOS 7,
 * kernel 6.1.172-android14-11-maybe-dirty):
 *
 * 1. [RootStage.DEVICE_CHECK] — model/kernel/SELinux checks, already-rooted and
 *    already-attempted-this-boot guards (boot_id markers).
 * 2. [RootStage.CALIBRATION] — stage & validate the payload, read-only environment probe,
 *    read-only KASLR slide leak, on-device KO binding (`ko_bound.ko`, `hd_bound.ko`,
 *    `hd.cfg`, `ko.sha.bin`, `hd.sha.bin`), write `runner.sh`.
 * 3. [RootStage.UAF_CHAIN] — reserve the boot, launch the detached single-shot runner,
 *    poll `chain.log`/`chain.done`, map log lines to stages/progress.
 * 4. [RootStage.VENDOR_GATE] / [RootStage.LOAD_KERNELSU] — reflected from `[gate]`/`[load]`
 *    log markers while the chain runs.
 * 5. [RootStage.VERIFY] — `kernelsu` Live in `/proc/modules`, `su -c id` → `uid=0(root)`,
 *    `getenforce` == Enforcing; then success ([RootStage.DONE]) or a diagnosed failure.
 *
 * Safety rules encoded here:
 * - Nothing is written to the kernel before the boot reservation; read-only failures
 *   (probe, leak, binding, staging) are retryable in the same boot.
 * - Once the chain is launched the boot is consumed: failures after that point are never
 *   retryable in-boot, and the engine never kills a launched chain on cancellation/timeout.
 * - Cancellation kills only the engine's own read-only commands; the background chain is
 *   detached with `setsid`.
 */
class DefaultRootEngine(
    private val shell: ShellExecutor,
    private val payload: PayloadSource,
    private val deviceInfoProvider: DeviceInfoProvider = ShellDeviceInfoProvider(shell),
    private val config: RootEngineConfig = RootEngineConfig(),
    private val binder: KoBinder = KoBinder(),
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : RootEngine {

    override suspend fun run(onEvent: (RootEvent) -> Unit): RootRunResult {
        val run = Run(onEvent)
        return try {
            run.execute()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            run.unexpected(t)
        }
    }

    private inner class Run(private val onEvent: (RootEvent) -> Unit) {

        private val root: String = config.workRoot
        private val toolsDir: String = PayloadContract.toolsDir(root)
        private val workDir: String = PayloadContract.workDir(root)
        private val stateDir: String = PayloadContract.stateDir(root)

        private var stage: RootStage = RootStage.IDLE
        private var progress: Float = 0f
        private var slide: String? = null
        private var bootConsumed: Boolean = false
        private var bootId: String = ""
        private var kernelRelease: String = ""
        private var tailSeen: String = ""
        private val lineBuffer = StringBuilder()
        /** Last stage observed while reading `chain.log` (used to attribute failures). */
        private var chainStage: RootStage = RootStage.UAF_CHAIN

        suspend fun execute(): RootRunResult {
            if (!shell.isAvailable()) {
                return fail(
                    RootErrorCode.SHIZUKU_UNAVAILABLE,
                    "Shizuku shell is unavailable. Start Shizuku, grant permission to OneTap Root and retry.",
                    RootStage.IDLE,
                    retryable = true,
                )
            }

            // ------------------------------------------------------------ DEVICE_CHECK
            enterStage(RootStage.DEVICE_CHECK, "Checking device, kernel and boot state")
            val device = deviceInfoProvider.load()
            if (!config.target.matchesManufacturer(device) || !config.target.matchesModel(device)) {
                return fail(
                    RootErrorCode.UNSUPPORTED_DEVICE,
                    "Unsupported device: ${device.displayName.ifBlank { "unknown" }}. Expected ${config.target.displayName}.",
                    RootStage.DEVICE_CHECK,
                    retryable = false,
                )
            }
            if (!config.target.matchesKernel(device)) {
                return fail(
                    RootErrorCode.UNSUPPORTED_KERNEL,
                    "Kernel '${device.kernelRelease.ifBlank { "unknown" }}' does not match the calibrated '${config.target.kernelRelease}'.",
                    RootStage.DEVICE_CHECK,
                    retryable = false,
                )
            }
            kernelRelease = device.kernelRelease.trim()
            if (device.rootActive) {
                return fail(
                    RootErrorCode.ALREADY_ROOTED,
                    "Root is already active (su -c id returns uid=0). Nothing to do.",
                    RootStage.DEVICE_CHECK,
                    retryable = false,
                )
            }
            if (!device.selinuxEnforcing) {
                return fail(
                    RootErrorCode.SELINUX_NOT_ENFORCING,
                    "SELinux is not Enforcing at the start of the run. Reboot and retry.",
                    RootStage.DEVICE_CHECK,
                    retryable = false,
                )
            }
            val modulesNow = shell.exec(MODULES_COMMAND, config.shortTimeoutMs).output
            if (RootResultParser.isModulePresent(modulesNow)) {
                return fail(
                    RootErrorCode.ALREADY_ROOTED,
                    "KernelSU module is already loaded in this boot.",
                    RootStage.DEVICE_CHECK,
                    retryable = false,
                )
            }
            bootId = shell.readFile(BOOT_ID_PATH, 128).trim()
            if (bootId.isEmpty()) {
                return fail(
                    RootErrorCode.BOOT_ID_UNREADABLE,
                    "Cannot read $BOOT_ID_PATH.",
                    RootStage.DEVICE_CHECK,
                    retryable = true,
                )
            }
            val attemptedMarkers = listOf(
                "$stateDir/${PayloadContract.NAME_BOOT_ATTEMPTED}",
                LEGACY_BOOT_MARKER,
                LEGACY_POISON_MARKER,
            )
            if (attemptedMarkers.any { shell.readFile(it, 128).trim() == bootId }) {
                return fail(
                    RootErrorCode.ALREADY_ATTEMPTED,
                    "This boot was already used for a root attempt. Reboot the device before retrying.",
                    RootStage.DEVICE_CHECK,
                    retryable = false,
                    consumed = true,
                )
            }
            log(LogLevel.INFO, "device ${device.displayName}, kernel $kernelRelease, SELinux Enforcing, boot $bootId")
            emitProgress(0.06f)

            // ------------------------------------------------------------ CALIBRATION
            enterStage(RootStage.CALIBRATION, "Staging payload and validating calibration")
            val prep = shell.exec(PayloadContract.prepareDirsCommand(root), config.shortTimeoutMs)
            if (!prep.isSuccess) {
                return fail(
                    RootErrorCode.STAGING_FAILED,
                    "Cannot prepare $root (exit=${prep.exitCode}): ${prep.output.trim().take(200)}",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }

            val available = payload.names()
            val bindingMode = PayloadContract.bindingMode(available)
            val missing = PayloadContract.missingRequired(available, bindingMode)
            if (missing.isNotEmpty() || bindingMode == null) {
                return fail(
                    RootErrorCode.PAYLOAD_MISSING,
                    "Payload is incomplete: missing ${missing.joinToString(", ").ifEmpty { "binding inputs" }}.",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }

            val namesToStage = ArrayList<String>(PayloadContract.requiredInputNames)
            when (bindingMode) {
                BindingMode.ON_DEVICE_BIND -> {
                    namesToStage.add(PayloadContract.NAME_KO_SRC)
                    namesToStage.add(PayloadContract.NAME_HD_SRC)
                    namesToStage.add(PayloadContract.NAME_KO_PROPS)
                }
                BindingMode.PREBOUND -> {
                    namesToStage.add(PayloadContract.NAME_KO_BOUND)
                    namesToStage.add(PayloadContract.NAME_HD_BOUND)
                    namesToStage.add(PayloadContract.NAME_HD_CFG)
                }
            }

            val contents = LinkedHashMap<String, ByteArray>()
            val problems = ArrayList<String>()
            namesToStage.forEach { name ->
                val bytes = payload.read(name)
                if (bytes == null) {
                    problems.add("$name: unreadable")
                } else {
                    val fileProblems = PayloadContract.validate(name, bytes)
                    if (fileProblems.isEmpty()) contents[name] = bytes else problems.addAll(fileProblems)
                }
            }
            if (problems.isNotEmpty()) {
                return fail(
                    RootErrorCode.PAYLOAD_INVALID,
                    "Payload validation failed: ${problems.take(4).joinToString("; ")}",
                    RootStage.CALIBRATION,
                    retryable = true,
                    detail = problems.joinToString("\n"),
                )
            }

            for (name in namesToStage) {
                val bytes = contents.getValue(name)
                val file = PayloadContract.find(name)!!
                val dest = file.absolutePath(root)
                if (!shell.writeFile(dest, bytes, file.mode)) {
                    return fail(
                        RootErrorCode.STAGING_FAILED,
                        "Failed to write $name to $dest.",
                        RootStage.CALIBRATION,
                        retryable = true,
                    )
                }
                log(LogLevel.INFO, "staged $name -> $dest (${bytes.size} bytes, ${file.mode.toString(8)})")
            }
            val stagedPaths = namesToStage.associateWith { PayloadContract.find(it)!!.absolutePath(root) }
            val stagingProblems = verifyOnDevice(stagedPaths, contents)
            if (stagingProblems.isNotEmpty()) {
                return fail(
                    RootErrorCode.STAGING_FAILED,
                    "On-device checksum verification failed: ${stagingProblems.first()}",
                    RootStage.CALIBRATION,
                    retryable = true,
                    detail = stagingProblems.joinToString("\n"),
                )
            }
            emitProgress(0.13f)

            val profile = TargetProfile.parse(
                contents.getValue(PayloadContract.NAME_TARGET_CONF).toString(Charsets.UTF_8),
                contents[PayloadContract.NAME_KO_PROPS]?.toString(Charsets.UTF_8),
            ) ?: return fail(
                RootErrorCode.PAYLOAD_INVALID,
                "Cannot parse target.conf (release missing).",
                RootStage.CALIBRATION,
                retryable = true,
            )
            if (profile.release != kernelRelease) {
                return fail(
                    RootErrorCode.CALIBRATION_MISMATCH,
                    "target.conf release '${profile.release}' does not match device kernel '$kernelRelease'. " +
                        "Calibrate from this build's boot.img.",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }
            if (profile.koRelease != null && profile.koRelease != kernelRelease) {
                return fail(
                    RootErrorCode.CALIBRATION_MISMATCH,
                    "ko.properties release '${profile.koRelease}' does not match device kernel '$kernelRelease'.",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }
            if (bindingMode == BindingMode.ON_DEVICE_BIND && profile.bindParams() == null) {
                return fail(
                    RootErrorCode.PAYLOAD_INVALID,
                    "ko.properties / target.conf lack binding parameters " +
                        "(module_size, vermagic, cred_uid, cred_euid, ts_cred, ts_real_cred).",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }

            // Read-only environment probe (uid 2000 / uhid / tracefs / SELinux / release).
            val probe = shell.exec(PayloadContract.probeCommand(root), config.probeTimeoutMs)
            emitOutputLines(probe.output)
            val kv = RootResultParser.parseProbeKv(probe.output)
            if (!probe.isSuccess || !RootResultParser.probeEligible(kv, kernelRelease)) {
                return fail(
                    RootErrorCode.PROBE_FAILED,
                    "Read-only environment probe failed (uid=2000, uhid, tracefs, SELinux Enforcing, kernel release).",
                    RootStage.CALIBRATION,
                    retryable = true,
                    detail = probe.output.trim().takeLast(400),
                )
            }
            val uptime = kv["uptime_sec"]?.toLongOrNull() ?: 0L
            if (config.minUptimeSec > 0 && uptime in 1 until config.minUptimeSec) {
                return fail(
                    RootErrorCode.PROBE_FAILED,
                    "System uptime is ${uptime}s (< ${config.minUptimeSec}s). Wait a little and retry; nothing was written.",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }
            val memKb = kv["mem_available_kb_exact"]?.toLongOrNull() ?: 0L
            if (config.minMemAvailableKb > 0 && memKb in 1 until config.minMemAvailableKb) {
                return fail(
                    RootErrorCode.PROBE_FAILED,
                    "Available memory is $memKb KB (< ${config.minMemAvailableKb} KB). Free memory and retry; nothing was written.",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }
            log(LogLevel.INFO, "probe ready: uid=${kv["uid"]}, context=${kv["context"]}, page_size=${kv["page_size"]}")
            emitProgress(0.16f)

            // Read-only KASLR slide leak (safe to retry, nothing is written).
            var leaked: String? = null
            var attempt = 0
            while (attempt < config.leakAttempts && leaked == null) {
                currentCoroutineContext().ensureActive()
                attempt++
                val leak = shell.exec(PayloadContract.leakCommand(root), config.leakTimeoutMs)
                emitOutputLines(leak.output)
                val parsed = RootResultParser.parseSlide(leak.output)
                if (leak.isSuccess && parsed != null) {
                    leaked = parsed
                } else if (attempt < config.leakAttempts) {
                    log(LogLevel.WARN, "slide leak attempt $attempt/${config.leakAttempts} failed; retrying (read-only)")
                    delay(config.leakRetryDelayMs)
                }
            }
            val slideValue = leaked ?: return fail(
                RootErrorCode.SLIDE_LEAK_FAILED,
                "Read-only KASLR slide leak failed after $attempt attempt(s). Nothing was written to the kernel; " +
                    "retrying in this boot is safe.",
                RootStage.CALIBRATION,
                retryable = true,
            )
            slide = slideValue
            onEvent(RootEvent.Slide(slideValue))
            log(LogLevel.SUCCESS, "KASLR slide: $slideValue")
            if (!shell.writeFile(
                    "$workDir/${PayloadContract.NAME_SLIDE_TXT}",
                    "$slideValue\n".toByteArray(Charsets.US_ASCII),
                    PayloadContract.Modes.PRIVATE_FILE,
                )
            ) {
                return fail(
                    RootErrorCode.STAGING_FAILED,
                    "Failed to write slide.txt.",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }
            emitProgress(0.19f)

            // KO binding for the leaked slide.
            val koBound: ByteArray
            val hdBound: ByteArray
            val hdCfgText: String
            if (bindingMode == BindingMode.ON_DEVICE_BIND) {
                try {
                    val params = profile.bindParams()!!
                    val slideLong = RootResultParser.parseSlideLong(slideValue)!!
                    val ksymsText = contents.getValue(PayloadContract.NAME_KSYMS).toString(Charsets.UTF_8)
                    val bound = withContext(computeDispatcher) {
                        val syms = binder.parseKsyms(ksymsText)
                        val koResult = binder.bindKernelSu(
                            koSrc = contents.getValue(PayloadContract.NAME_KO_SRC),
                            syms = syms,
                            slide = slideLong,
                            params = params.copy(pklShort = config.pklShort),
                        )
                        val helperResult = binder.bindHelper(
                            hdSrc = contents.getValue(PayloadContract.NAME_HD_SRC),
                            syms = syms,
                            slide = slideLong,
                            vermagic = params.vermagic,
                            moduleSize = params.moduleSize,
                            koBound = koResult.output,
                        )
                        Triple(koResult, helperResult, syms.size)
                    }
                    val koResult = bound.first
                    val helperResult = bound.second
                    koBound = koResult.output
                    hdBound = helperResult.output
                    hdCfgText = PayloadContract.hdCfgContent(helperResult.cfgOffset)
                    log(
                        LogLevel.INFO,
                        "ko_bound.ko bound: ksyms=${bound.third} symbols=${koResult.patchedSymbols} " +
                            "read=${koResult.readSidePatched} write=${koResult.writeSidePatched} cred_delta=${koResult.credDelta}",
                    )
                    log(
                        LogLevel.INFO,
                        "hd_bound.ko bound: symbols=${helperResult.patchedSymbols} cfg_off=${helperResult.cfgOffset}",
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    return fail(
                        RootErrorCode.KO_BIND_FAILED,
                        "On-device KO binding failed: ${t.message ?: t.javaClass.simpleName}",
                        RootStage.CALIBRATION,
                        retryable = true,
                    )
                }
            } else {
                koBound = contents.getValue(PayloadContract.NAME_KO_BOUND)
                hdBound = contents.getValue(PayloadContract.NAME_HD_BOUND)
                hdCfgText = contents.getValue(PayloadContract.NAME_HD_CFG).toString(Charsets.UTF_8)
                log(LogLevel.WARN, "using pre-bound KO images from payload; they are only valid for the slide they were bound to")
            }

            val koDigest = sha256(koBound)
            val hdDigest = sha256(hdBound)
            val derived = linkedMapOf(
                PayloadContract.NAME_KO_BOUND to koBound,
                PayloadContract.NAME_HD_BOUND to hdBound,
                PayloadContract.NAME_HD_CFG to hdCfgText.toByteArray(Charsets.US_ASCII),
                PayloadContract.NAME_KO_SHA_BIN to koDigest,
                PayloadContract.NAME_HD_SHA_BIN to hdDigest,
            )
            for ((name, bytes) in derived) {
                // Pre-bound KOs were already staged and verified as payload inputs.
                if (bindingMode == BindingMode.PREBOUND && name in contents) continue
                if (!shell.writeFile("$workDir/$name", bytes, PayloadContract.Modes.PRIVATE_FILE)) {
                    return fail(
                        RootErrorCode.STAGING_FAILED,
                        "Failed to write $name.",
                        RootStage.CALIBRATION,
                        retryable = true,
                    )
                }
            }
            log(
                LogLevel.INFO,
                "ko_bound.ko ${koBound.size} bytes sha256=${koDigest.toHex().take(16)}…, " +
                    "hd_bound.ko ${hdBound.size} bytes sha256=${hdDigest.toHex().take(16)}…",
            )
            val derivedProblems = verifyOnDevice(
                linkedMapOf(
                    PayloadContract.NAME_KO_BOUND to "$workDir/${PayloadContract.NAME_KO_BOUND}",
                    PayloadContract.NAME_HD_BOUND to "$workDir/${PayloadContract.NAME_HD_BOUND}",
                ),
                mapOf(
                    PayloadContract.NAME_KO_BOUND to koBound,
                    PayloadContract.NAME_HD_BOUND to hdBound,
                ),
            )
            if (derivedProblems.isNotEmpty()) {
                return fail(
                    RootErrorCode.STAGING_FAILED,
                    "On-device checksum verification of bound KOs failed: ${derivedProblems.first()}",
                    RootStage.CALIBRATION,
                    retryable = true,
                    detail = derivedProblems.joinToString("\n"),
                )
            }
            if (!shell.writeFile(
                    "$workDir/${PayloadContract.NAME_RUNNER_SH}",
                    PayloadContract.runnerScript(root).toByteArray(Charsets.UTF_8),
                    PayloadContract.Modes.EXECUTABLE,
                )
            ) {
                return fail(
                    RootErrorCode.STAGING_FAILED,
                    "Failed to write runner.sh.",
                    RootStage.CALIBRATION,
                    retryable = true,
                )
            }
            log(LogLevel.INFO, "payload staged in $root; kernel untouched so far")
            emitProgress(0.24f)

            // ------------------------------------------------------------ UAF_CHAIN
            enterStage(RootStage.UAF_CHAIN, "Launching single-shot exploit chain")
            if (!shell.writeFile(
                    "$stateDir/${PayloadContract.NAME_BOOT_ATTEMPTED}",
                    "$bootId\n".toByteArray(Charsets.UTF_8),
                    PayloadContract.Modes.PRIVATE_FILE,
                )
            ) {
                return fail(
                    RootErrorCode.STAGING_FAILED,
                    "Cannot write boot attempt marker; kernel untouched, retry is safe.",
                    RootStage.UAF_CHAIN,
                    retryable = true,
                )
            }
            bootConsumed = true
            onEvent(RootEvent.BootConsumed)
            log(LogLevel.WARN, "boot reserved for this attempt ($bootId); a retry requires a reboot")

            val launch = shell.exec(PayloadContract.launchCommand(root), config.launchTimeoutMs)
            emitOutputLines(launch.output)
            if (!launch.isSuccess || !launch.output.contains(PayloadContract.LAUNCH_MARKER)) {
                return fail(
                    RootErrorCode.CHAIN_LAUNCH_FAILED,
                    "Failed to launch exploit runner (exit=${launch.exitCode}). Boot marker is set; reboot before retrying.",
                    RootStage.UAF_CHAIN,
                    retryable = false,
                    consumed = true,
                )
            }
            emitProgress(0.27f)

            val chainLogPath = "$workDir/${PayloadContract.NAME_CHAIN_LOG}"
            val chainDonePath = "$workDir/${PayloadContract.NAME_CHAIN_DONE}"
            val deadline = System.currentTimeMillis() + config.chainTimeoutMs
            var chainExit: Int? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                consumeTail(shell.readFile(chainLogPath, config.logTailBytes))
                val code = RootResultParser.parseIntMarker(shell.readFile(chainDonePath, 64))
                if (code != null) {
                    chainExit = code
                    break
                }
                if (System.currentTimeMillis() >= deadline) break
                delay(config.pollIntervalMs)
            }
            // Drain the tail that the chain wrote between our last poll and `chain.done`.
            consumeTail(shell.readFile(chainLogPath, config.logTailBytes))
            flushLog()
            if (chainExit == null) {
                chainExit = RootResultParser.parseIntMarker(shell.readFile(chainDonePath, 64))
            }
            val finalLog = shell.readFile(chainLogPath, config.logTailBytes)
            if (chainExit == null) {
                log(
                    LogLevel.WARN,
                    "chain.done not found within ${config.chainTimeoutMs} ms; the chain may still be running — do not kill it",
                )
            }

            // ------------------------------------------------------------ VERIFY
            enterStage(RootStage.VERIFY, "Verifying KernelSU module, su and SELinux")
            var moduleLive = false
            var rootActive = false
            var enforcing = false
            var rootOutput = ""
            val attempts = config.verifyAttempts.coerceAtLeast(1)
            for (i in 0 until attempts) {
                currentCoroutineContext().ensureActive()
                moduleLive = checkModuleLive()
                val id = shell.exec(PayloadContract.rootIdCommand(), config.suTimeoutMs)
                rootActive = id.isSuccess && RootResultParser.isRootIdOutput(id.output)
                if (rootActive) rootOutput = id.output.trim()
                enforcing = checkEnforcing()
                if (moduleLive && rootActive && enforcing) break
                if (chainExit != null && chainExit != ExitCodes.OK && i >= 2) break
                if (i < attempts - 1) delay(config.verifyIntervalMs)
            }
            log(
                LogLevel.INFO,
                "verify: kernelsu_live=$moduleLive su_root=$rootActive enforcing=$enforcing chain_exit=${chainExit ?: "none"}",
            )

            val verified = moduleLive && rootActive && enforcing
            val outcome = when {
                chainExit == null && !verified -> RootOutcome.TIMEOUT
                else -> RootLogClassifier.outcome(finalLog, chainExit, moduleLive, rootActive, enforcing)
            }
            if (outcome == RootOutcome.SUCCESS) {
                shell.writeFile(
                    "$stateDir/${PayloadContract.NAME_BOOT_LOADED}",
                    "$bootId\n".toByteArray(Charsets.UTF_8),
                    PayloadContract.Modes.PRIVATE_FILE,
                )
                log(LogLevel.SUCCESS, "root verified: $rootOutput")
                enterStage(RootStage.DONE, "Root active until reboot")
                emitProgress(1f, force = true)
                return RootRunResult.Success(
                    rootIdOutput = rootOutput,
                    slide = slide,
                    selinuxEnforcing = true,
                )
            }

            if (chainExit == null) log(LogLevel.ERROR, "chain timeout: no chain.done marker")
            val error = RootLogClassifier.diagnose(outcome, chainStage, chainExit)
            return fail(error, consumed = bootConsumed, extraDetail = finalLog.takeLast(1200))
        }

        /** Handles unexpected non-cancellation exceptions escaping the pipeline. */
        fun unexpected(t: Throwable): RootRunResult {
            val error = RootError(
                code = RootErrorCode.UNKNOWN,
                message = "Unexpected engine error: ${t.javaClass.simpleName}: ${t.message.orEmpty()}",
                stage = stage.takeIf { it.isPipelineStep && it != RootStage.VERIFY } ?: RootStage.IDLE,
                retryable = !bootConsumed,
            )
            return fail(error, consumed = bootConsumed)
        }

        // ------------------------------------------------------------ events

        private fun log(level: LogLevel, text: String) {
            onEvent(RootEvent.Log(level, text))
        }

        private fun enterStage(newStage: RootStage, detail: String?) {
            if (newStage == RootStage.FAILED) {
                if (stage != RootStage.FAILED) {
                    stage = RootStage.FAILED
                    onEvent(RootEvent.Stage(RootStage.FAILED, detail))
                }
                return
            }
            stage = newStage
            onEvent(RootEvent.Stage(newStage, detail))
            RootSteps.progressFor(newStage)?.let { emitProgress(it) }
        }

        private fun emitProgress(fraction: Float, force: Boolean = false) {
            val clamped = fraction.coerceIn(0f, 1f)
            if (clamped > progress || (force && clamped != progress)) {
                progress = clamped
                onEvent(RootEvent.Progress(clamped))
            }
        }

        private fun fail(
            code: RootErrorCode,
            message: String,
            failStage: RootStage,
            retryable: Boolean,
            detail: String? = null,
            consumed: Boolean = false,
        ): RootRunResult = fail(
            RootError(code = code, message = message, stage = failStage, retryable = retryable, detail = detail),
            consumed = consumed,
        )

        private fun fail(error: RootError, consumed: Boolean, extraDetail: String? = null): RootRunResult {
            val finalError = if (error.detail == null && !extraDetail.isNullOrBlank()) {
                error.copy(detail = extraDetail)
            } else {
                error
            }
            log(LogLevel.ERROR, finalError.message)
            enterStage(RootStage.FAILED, finalError.message)
            return RootRunResult.Failure(finalError, consumed || bootConsumed)
        }

        // ------------------------------------------------------------ log streaming

        /** Emits complete lines of a one-shot command output without stage detection. */
        private fun emitOutputLines(text: String) {
            if (text.isBlank()) return
            text.lineSequence().forEach { raw ->
                val line = raw.trimEnd('\r')
                if (line.isNotBlank()) log(RootLogClassifier.levelOf(line), line)
            }
        }

        /** Feeds a fresh tail of `chain.log` into the incremental line processor. */
        private fun consumeTail(tail: String) {
            if (tail == tailSeen) return
            val delta = extractDelta(tailSeen, tail)
            tailSeen = tail
            if (delta.isEmpty()) return
            lineBuffer.append(delta)
            drainLines()
        }

        private fun drainLines() {
            while (true) {
                val idx = lineBuffer.indexOf("\n")
                if (idx < 0) break
                val line = lineBuffer.substring(0, idx).trimEnd('\r')
                lineBuffer.delete(0, idx + 1)
                if (line.isNotBlank()) handleChainLine(line)
            }
        }

        private fun flushLog() {
            if (lineBuffer.isEmpty()) return
            val rest = lineBuffer.toString().trimEnd('\r')
            lineBuffer.setLength(0)
            if (rest.isNotBlank()) handleChainLine(rest)
        }

        private fun handleChainLine(line: String) {
            log(RootLogClassifier.levelOf(line), line)
            if (stage == RootStage.FAILED || stage == RootStage.DONE || stage == RootStage.IDLE) return
            if (stage == RootStage.CALIBRATION) return // chain lines only start after UAF_CHAIN
            val detected = RootLogClassifier.detectStage(line)
            if (detected != null && detected.stepIndex > stage.stepIndex) {
                chainStage = detected
                enterStage(detected, null)
            }
            milestoneProgress(line)?.let { emitProgress(it) }
        }

        private fun milestoneProgress(line: String): Float? = when {
            line.contains("selinux permissive window confirmed") -> 0.66f
            line.contains("[+] waking child") -> 0.68f
            line.contains("[child] woke") -> 0.69f
            line.contains("[cred]") && line.contains("cred=") -> 0.42f
            line.contains("[+] chain: full cap_bset staged") -> 0.55f
            line.contains("[gate-mode] gate_open_all rc=0") -> 0.80f
            line.contains("[stage] gate rc=0") -> 0.805f
            line.contains("kernelsu module Live") -> 0.90f
            line.contains("STAGE_OK") -> 0.97f
            else -> null
        }

        // ------------------------------------------------------------ helpers

        private suspend fun verifyOnDevice(pathsByName: Map<String, String>, contents: Map<String, ByteArray>): List<String> {
            if (pathsByName.isEmpty()) return emptyList()
            val result = shell.exec(PayloadContract.sha256Command(pathsByName.values.toList()), config.shortTimeoutMs)
            if (!result.isSuccess || result.output.isBlank()) {
                log(LogLevel.WARN, "sha256sum unavailable on device; skipping on-device checksum verification")
                return emptyList()
            }
            val remote = RootResultParser.parseSha256Sum(result.output)
            val problems = ArrayList<String>()
            pathsByName.forEach { (name, path) ->
                val bytes = contents.getValue(name)
                val expected = sha256(bytes).toHex()
                val got = remote[path]
                when {
                    got == null -> problems.add("$name: missing from sha256sum output ($path)")
                    !got.equals(expected, ignoreCase = true) ->
                        problems.add("$name: sha256 mismatch (expected ${expected.take(16)}…, got ${got.take(16)}…)")
                }
            }
            return problems
        }

        private suspend fun checkModuleLive(): Boolean {
            val output = shell.exec(MODULES_COMMAND, config.shortTimeoutMs).output
            return RootResultParser.isModuleLive(output)
        }

        private suspend fun checkEnforcing(): Boolean =
            shell.exec("getenforce", config.shortTimeoutMs).output.trim().equals("Enforcing", ignoreCase = true)

        private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

        /** Returns the part of [next] that was not present in [previous] (tail window aware). */
        private fun extractDelta(previous: String, next: String): String {
            if (next.isEmpty()) return ""
            if (previous.isEmpty()) return next
            if (next.startsWith(previous)) return next.substring(previous.length)
            // The tail window slid: anchor on the last complete line of the previous window.
            val trimmed = previous.trimEnd('\n')
            val anchor = trimmed.substringAfterLast('\n')
            if (anchor.isNotEmpty()) {
                val idx = next.indexOf(anchor)
                if (idx >= 0) {
                    val after = idx + anchor.length
                    return when {
                        after >= next.length -> ""
                        next[after] == '\n' -> next.substring(after + 1)
                        else -> next.substring(after)
                    }
                }
            }
            return next
        }
    }

    companion object {
        const val BOOT_ID_PATH = "/proc/sys/kernel/random/boot_id"
        const val MODULES_COMMAND = "grep -E '^(kernelsu|vfcs_sec) ' /proc/modules 2>/dev/null"
        const val LEGACY_BOOT_MARKER = "/data/local/tmp/p99491.boot"
        const val LEGACY_POISON_MARKER = "/data/local/tmp/p99491.poison"
    }
}
