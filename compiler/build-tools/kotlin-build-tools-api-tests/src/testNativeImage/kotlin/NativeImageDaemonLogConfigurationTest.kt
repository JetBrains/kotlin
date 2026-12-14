/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jvmProject
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.daemon.common.COMPILE_DAEMON_CMDLINE_OPTIONS_PREFIX
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.useDirectoryEntries

@DisplayName("Log configuration in the native image daemon execution policy")
class NativeImageDaemonLogConfigurationTest : BaseCompilationTest() {
    val nativeImageDistPath: Path = ForTestCompileRuntime.kotlinNativeImageDistForTests().toPath()

    @Test
    @DisplayName("Daemon removes the log lock file after shutdown")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testLogLockFileIsRemovedAfterShutdown() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        val logsPath = workingDirectory.resolve("daemon-logs")
        runSingleShotNativeImageDaemonTest(
            kotlinToolchains,
            nativeImageDistPath,
            additionalDaemonConfiguration = {
                this[ExecutionPolicy.NativeImageDaemon.LOGS_PATH] = logsPath
            },
        ) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("basic-multimodule-project/module-1")
                module.compile {}
            }
        }

        fun daemonLogFiles() = logsPath.useDirectoryEntries { entries ->
            entries.filter { it.name.startsWith("kotlin-daemon") }.toList()
        }

        val deadline = System.currentTimeMillis() + 30_000
        while (true) {
            val files = daemonLogFiles()
            val isShutDown = files.any { it.name.endsWith(".log") && it.readText().contains("Shutdown complete") }
            val hasLockFile = files.any { it.name.endsWith(".log.lck") }
            if (isShutDown && !hasLockFile) break
            assert(System.currentTimeMillis() < deadline) {
                "Expected the daemon to shut down and remove its log lock file, but $logsPath contains: ${files.map { it.name }}"
            }
            Thread.sleep(100)
        }
    }

    @Test
    @DisplayName("Daemon writes log files to the default logs path")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testDefaultLogsPath() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("basic-multimodule-project/module-1")
                val logsPath = daemonPolicy[ExecutionPolicy.NativeImageDaemon.LOGS_PATH]
                module.compile {
                    val hasDaemonLogFile = logsPath.useDirectoryEntries {
                        it.any { entry -> entry.name.startsWith("kotlin-daemon") && entry.name.endsWith(".log") }
                    }
                    assert(hasDaemonLogFile) { "Expected a kotlin-daemon log file in $logsPath" }
                }
            }
        }
    }

    @Test
    @DisplayName("Daemon writes log files to the configured logs path")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testLogsPathConfiguration() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        runSingleShotNativeImageDaemonTest(
            kotlinToolchains,
            nativeImageDistPath,
            additionalDaemonConfiguration = {
                this[ExecutionPolicy.NativeImageDaemon.LOGS_PATH] = workingDirectory.resolve("daemon-logs")
            },
        ) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("basic-multimodule-project/module-1")
                val logsPath = daemonPolicy[ExecutionPolicy.NativeImageDaemon.LOGS_PATH]
                module.compile {
                    val hasDaemonLogFile = logsPath.useDirectoryEntries {
                        it.any { entry -> entry.name.startsWith("kotlin-daemon") && entry.name.endsWith(".log") }
                    }
                    assert(hasDaemonLogFile) { "Expected a kotlin-daemon log file in $logsPath" }
                }
            }
        }
    }

    @Test
    @DisplayName("Log file count and size limits are passed to the daemon")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testLogsFilesConfiguration() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        val expectedLogFileCount = 15
        val expectedLogFileSize = 1L shl 30
        val logsPath = workingDirectory.resolve("daemon-logs")
        runSingleShotNativeImageDaemonTest(
            kotlinToolchains,
            nativeImageDistPath,
            additionalDaemonConfiguration = {
                this[ExecutionPolicy.NativeImageDaemon.LOGS_PATH] = logsPath
                this[ExecutionPolicy.NativeImageDaemon.LOGS_FILE_COUNT_LIMIT] = expectedLogFileCount
                this[ExecutionPolicy.NativeImageDaemon.LOGS_FILE_SIZE_LIMIT] = expectedLogFileSize
            },
        ) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("basic-multimodule-project/module-1")
                module.compile {
                    val logFile = logsPath.useDirectoryEntries {
                        it.single { entry -> entry.name.startsWith("kotlin-daemon") && entry.name.endsWith(".log") }
                    }
                    val logLines = logFile.readLines()
                    // we are not checking the behaviour of java.util.Logger, but instead that the value was passed to the daemon
                    assert(logLines.any { it.contains("${COMPILE_DAEMON_CMDLINE_OPTIONS_PREFIX}logsFileSizeLimit=$expectedLogFileSize") }) {
                        "Expected log file size limit option to be configured to $expectedLogFileSize not found in daemon logs: ${logLines.joinToString("\n")}"
                    }
                    assert(logLines.any { it.contains("${COMPILE_DAEMON_CMDLINE_OPTIONS_PREFIX}logsFileCountLimit=$expectedLogFileCount") }) {
                        "Expected log file count limit option to be configured to $expectedLogFileCount not found in daemon logs: ${logLines.joinToString("\n")}"
                    }
                }
            }
        }
    }
}
