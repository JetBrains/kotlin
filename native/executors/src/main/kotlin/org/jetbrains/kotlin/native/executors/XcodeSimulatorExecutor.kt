/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.native.executors

import org.jetbrains.kotlin.konan.target.*
import org.jetbrains.kotlin.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.logging.Logger
import kotlin.jvm.Volatile
import kotlin.jvm.Synchronized
import kotlin.time.Duration.Companion.seconds

private fun defaultDeviceId(target: KonanTarget) = when (target.family) {
    Family.TVOS -> "com.apple.CoreSimulator.SimDeviceType.Apple-TV-4K-3rd-generation-4K"
    Family.IOS -> "com.apple.CoreSimulator.SimDeviceType.iPhone-14"
    Family.WATCHOS -> "com.apple.CoreSimulator.SimDeviceType.Apple-Watch-Series-10-42mm"
    else -> error("Unexpected simulation target: $target")
}

/**
 * [Executor] that runs the process in an Xcode simulator.
 *
 * @param configurables [Configurables] for simulated target
 * @property deviceName which simulator to use (optional). When not provided the default simulator for [configurables.target] is used
 */
class XcodeSimulatorExecutor(
        private val configurables: AppleConfigurables,
        var deviceId: String = defaultDeviceId(configurables.target),
) : Executor {
    private val hostExecutor: Executor = HostExecutor()

    private val logger = Logger.getLogger(this::class.java.name)

    private val target by configurables::target

    init {
        require(configurables.targetTriple.isSimulator) {
            "$target is not a simulator."
        }
        val hostArch = HostManager.host.architecture
        val targetArch = target.architecture
        val compatibleArchs = when (hostArch) {
            Architecture.X64 -> listOf(Architecture.X64, Architecture.X86)
            Architecture.ARM64 -> listOf(Architecture.ARM64, Architecture.ARM32)
            else -> throw IllegalStateException("$hostArch is not a supported host architecture for the simulator")
        }
        require(targetArch in compatibleArchs) {
            "Can't run simulator for $targetArch architecture on $hostArch host architecture"
        }
    }

    private val archSpecification = when (target.architecture) {
        Architecture.X86 -> listOf("-a", "i386")
        Architecture.X64 -> listOf() // x86-64 is used by default on Intel Macs.
        Architecture.ARM64 -> listOf() // arm64 is used by default on Apple Silicon.
        else -> error("${target.architecture} can't be used in simulator.")
    }.toTypedArray()

    private fun simctl(vararg args: String): String {
        return hostExecutor.runProcess("/usr/bin/xcrun", "simctl", *args).stdout
    }

    @Volatile
    private var deviceChecked: SimulatorDeviceDescriptor? = null

    @Synchronized
    private fun ensureSimulatorExists() {
        // Already ensured that simulator for `deviceId` exists.
        if (deviceId == deviceChecked?.deviceTypeIdentifier) {
            logger.info("Device already exists: ${deviceChecked?.deviceTypeIdentifier} with name ${deviceChecked?.name}")
            return
        }
        logger.info("Device was not checked before. Find the device with id: $deviceId")
        val simulatorRuntime = getSimulatorRuntime()
        logger.info("Runtime used for the $deviceId is $simulatorRuntime")

        val device = getDeviceFor(simulatorRuntime)
        logger.info("Found device: $device")
        // If successfully found, remember that.
        deviceChecked = device
    }

    private fun getDeviceFor(simulatorRuntime: SimulatorRuntimeDescriptor): SimulatorDeviceDescriptor {
        val runtimeIdentifier = simulatorRuntime.identifier
        val deviceOrNull = {
            getSimulatorDevices(simctl("list", "devices", "--json"))[runtimeIdentifier]
                    ?.find { it.deviceTypeIdentifier == deviceId && it.isAvailable == true }
        }
        // If the device already exists, nothing to do.
        deviceOrNull()?.let { return it }

        // Create the device
        logger.info("Current runtime doesn't have $deviceId available")
        val deviceType = simulatorRuntime.supportedDeviceTypes.find { it.identifier == deviceId }
        checkNotNull(deviceType) {
            """
            Default device $deviceId is not available for the runtime ${simulatorRuntime.name}
            Supported devices: ${simulatorRuntime.supportedDeviceTypes.map { it.identifier }.joinToString(", ")}
            """.trimIndent()
        }
        val out = simctl("create", deviceType.name, deviceType.identifier, runtimeIdentifier)
        logger.info("Create device $deviceId: simctl output is: $out")

        // Return freshly created device if it fits
        deviceOrNull()?.let { return it }

        // Looks like device is unavailable. This may happen if
        // `~/Library/Developer/CoreSimulator/RuntimeMap.plist` has empty preferred runtimes
        logger.info("Runtimes are available but devices can't use it. Download runtimes again with Xcode")
        downloadRuntimeFor(simulatorOsName(target.family))

        return checkNotNull(deviceOrNull()) { "Unable to get or create simulator device $deviceId for $target with runtime ${simulatorRuntime.name}" }
    }

    private fun getSimulatorRuntime(): SimulatorRuntimeDescriptor {
        // If the simulator runtime already exists, nothing to do.
        selectSimulatorRuntimeOrNull()?.let { return it }

        // Download this platform if not available
        logger.info("Runtime for the $deviceId is not available. Downloading runtimes for $target with Xcode")
        downloadRuntimeFor(simulatorOsName(target.family))

        return checkNotNull(selectSimulatorRuntimeOrNull()) {
            """
            |Runtime is not available for the selected $deviceId. Check Xcode installation.
            |sdkVersion = ${configurables.sdkVersion}
            |$ xcrun simctl list runtimes --json
            |_____
            |${simctl("list", "runtimes", "--json")}
            |-----
            |$ xcrun simctl list devices --json
            |_____
            |${simctl("list", "devices", "--json")}
            |-----
            """.trimMargin()
        }
    }

    /**
     * Returns the available simulator runtime for [deviceId], or null if there is none.
     *
     * Prefers the runtime matching the SDK of the active Xcode (the one `xcrun` resolves through `xcode-select` / `DEVELOPER_DIR`).
     * Falls back to the newest runtime of at least [AppleConfigurables.sdkVersion] version.
     */
    private fun selectSimulatorRuntimeOrNull(): SimulatorRuntimeDescriptor? {
        val runtimes = getSimulatorRuntimesFor(
            json = simctl("list", "runtimes", "--json"),
            family = target.family,
            osMinVersion = configurables.sdkVersion
        ).filter { it.supportedDeviceTypes.any { deviceType -> deviceType.identifier == deviceId } }
        if (runtimes.isEmpty()) return null

        val activeSdkVersion = activeSimulatorSdkVersionOrNull()
        if (activeSdkVersion != null) {
            runtimes.firstOrNull { compareStringsAsVersions(it.version, activeSdkVersion) == 0 }
                ?.let { return it }
            logger.warning(
                "No available simulator runtime for $deviceId matches the $activeSdkVersion SDK " +
                        "of the active Xcode; falling back to the newest available runtime"
            )
        }

        // The newest of the remaining runtimes; `maxWithOrNull` keeps the first maximal element,
        // so the selection does not depend on the order of `simctl list`.
        return runtimes.maxWithOrNull { a, b -> compareStringsAsVersions(a.version, b.version) }
    }

    /** The version of the simulator SDK shipped with the active Xcode, or null if it cannot be determined. */
    private fun activeSimulatorSdkVersionOrNull(): String? {
        val simulatorSdkName = when (target.family) {
            Family.IOS -> "iphonesimulator"
            Family.TVOS -> "appletvsimulator"
            Family.WATCHOS -> "watchsimulator"
            else -> return null
        }
        val activeSdkVersion = runCatching {
            hostExecutor.runProcess("/usr/bin/xcrun", "--sdk", simulatorSdkName, "--show-sdk-version") {
                timeout = 30.seconds
            }.stdout.trim()
        }.onFailure {
            logger.warning("Failed to determine the $simulatorSdkName SDK version of the active Xcode: $it")
        }.getOrNull() ?: return null

        if (!Regex("""\d+(\.\d+)*""").matches(activeSdkVersion)) {
            logger.warning("Unexpected $simulatorSdkName SDK version of the active Xcode: '$activeSdkVersion'")
            return null
        }
        return activeSdkVersion
    }

    private val downloadRuntimeResultByOsName = mutableMapOf<String, Result<Unit>>()

    private fun downloadRuntimeFor(osName: String) = downloadRuntimeResultByOsName.getOrPut(osName) {
        runCatching { downloadRuntimeForImpl(osName) }
    }.getOrThrow()

    private fun downloadRuntimeForImpl(osName: String) {
        val version = Xcode.findCurrent().version
        check(version.major >= 14) {
            "Was unable to get the required runtimes running on Xcode $version. Check the Xcode installation"
        }
        val runProcessResult = if (version >= XcodeVersion(14, 1)) {
            // Option -downloadPlatform NAME available only since 14.1
            hostExecutor.runProcess("/usr/bin/xcrun", "xcodebuild", "-downloadPlatform", osName)
        } else {
            // Have to download all platforms :(
            hostExecutor.runProcess("/usr/bin/xcrun", "xcodebuild", "-downloadAllPlatforms")
        }
        logger.info("STDOUT:\n${runProcessResult.stdout}\n-----")
        logger.info("STDERR:\n${runProcessResult.stderr}\n-----")
    }

    override fun execute(request: ExecuteRequest): ExecuteResponse {
        ensureSimulatorExists()
        val executable = request.executableAbsolutePath
        val env = request.environment.mapKeys {
            "SIMCTL_CHILD_" + it.key
        }
        val workingDirectory = request.workingDirectory ?: File(request.executableAbsolutePath).parentFile
        val name = deviceChecked?.name ?: error("No device available for $deviceId")
        // Starting Xcode 11 `simctl spawn` requires explicit `--standalone` flag.
        return hostExecutor.execute(request.copying {
            this.executableAbsolutePath = "/usr/bin/xcrun"
            this.workingDirectory = workingDirectory
            this.args.addAll(0, listOf("simctl", "spawn", "--standalone", *archSpecification, name, executable))
            this.environment.clear()
            this.environment.putAll(env)
        })
    }
}
