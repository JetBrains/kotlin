/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.test.blackbox.support.EnforcedHostTarget
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.CompilationToolCallResult
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.callCompiler
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeClassLoader
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeHome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test

@EnforcedHostTarget
class LinuxStaticFrameworkTest : AbstractNativeSimpleTest() {
    private fun compileFramework(target: String, source: String): CompilationToolCallResult {
        assumeTrue(HostManager.hostIsLinux)
        val nativeHome = testRunSettings.get<KotlinNativeHome>()
        // A missing runtime in a full cross distribution must fail the test, not skip it.
        assumeTrue(
            java.lang.Boolean.getBoolean("kotlin.native.internal.fullCrossDistEnabled") ||
                    nativeHome.dir.resolve("konan/targets/$target").isDirectory
        )
        val input = buildDir.resolve("sample.kt").apply { writeText(source) }
        return callCompiler(
            compilerArgs = arrayOf(
                input.absolutePath, "-target", target, "-produce", "framework", "-Xstatic-framework",
                "-Xbinary=bundleId=org.example.Shared", "-Xbinary=useLlvmLibtoolDarwin=true", "-Xllvm-variant=dev",
                "-o", buildDir.resolve("Shared.framework").absolutePath,
            ),
            kotlinNativeClassLoader = testRunSettings.get<KotlinNativeClassLoader>().classLoader,
        )
    }

    @Test
    fun iosDeviceFramework() = checkFramework("ios_arm64")

    @Test
    fun iosSimulatorFramework() = checkFramework("ios_simulator_arm64")

    private fun checkFramework(target: String) {
        val result = compileFramework(target, "class Counter { fun increment() = 1 }")
        assertEquals(ExitCode.OK, result.exitCode) { result.toolOutput }

        val framework = buildDir.resolve("Shared.framework")
        val magic = framework.resolve("Shared").inputStream().use { it.readNBytes(8) }
        assertEquals("!<arch>\n", magic.decodeToString())
        assertTrue("SharedCounter" in framework.resolve("Headers/Shared.h").readText())
        assertTrue(framework.resolve("Modules/module.modulemap").isFile)
        assertTrue(framework.resolve("Info.plist").isFile)
    }

    @Test
    fun exportedProtocolsRequireAppleSdk() {
        val result = compileFramework("ios_arm64", "interface Listener { fun onChange(value: Int) }")
        assertEquals(ExitCode.COMPILATION_ERROR, result.exitCode) { result.toolOutput }
        assertTrue("Objective-C protocols" in result.toolOutput) { result.toolOutput }
        assertFalse(buildDir.resolve("Shared.framework").exists())
    }
}
