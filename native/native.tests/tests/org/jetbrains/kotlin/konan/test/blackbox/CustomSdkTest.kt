/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.jetbrains.kotlin.konan.target.NativeSdkExtension
import org.jetbrains.kotlin.konan.target.Platform
import org.jetbrains.kotlin.konan.target.TargetDescription
import org.jetbrains.kotlin.konan.test.blackbox.support.EnforcedHostTarget
import org.jetbrains.kotlin.konan.test.blackbox.support.LoggedData
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCase
import org.jetbrains.kotlin.konan.test.blackbox.support.TestKind
import org.jetbrains.kotlin.konan.test.blackbox.support.TestName
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.callCompiler
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.invokeCInterop
import org.jetbrains.kotlin.konan.test.blackbox.support.runner.TestExecutable
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeClassLoader
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeHome
import org.jetbrains.kotlin.library.KLIB_PROPERTY_NATIVE_TARGETS
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContains
import kotlin.test.assertEquals

class TestSdkExtension : NativeSdkExtension() {
    override fun createLinker(sdk: NativeCustomSdk, platform: Platform) = platform.linker
}

@Tag("standalone")
@EnforcedHostTarget
class CustomSdkTest : AbstractNativeSimpleTest() {
    private val sdk get() = buildDir.resolve("test SDK")
    private val library get() = buildDir.resolve("portable.klib")

    private fun compile(vararg args: String, expected: ExitCode = ExitCode.OK): String {
        val result = callCompiler(arrayOf(*args), testRunSettings.get<KotlinNativeClassLoader>().classLoader)
        assertEquals(expected, result.exitCode, result.toolOutput)
        return result.toolOutput
    }

    private fun source(name: String, text: String): File = buildDir.resolve("$name.kt").apply {
        writeText("@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)\n" + text.trimIndent())
    }

    private fun compileAndRun(main: File) {
        val executable = getExecutableArtifact()
        compile("-Xcustom-sdk=$sdk", "-l", library.path, main.path, "-o", executable.executableFile.path)
        runExecutableAndVerify(
            generateTestCaseWithSingleFile(
                main, testKind = TestKind.STANDALONE_NO_TR, extras = TestCase.NoTestRunnerExtras("main"),
            ),
            TestExecutable(executable, LoggedData.NoopCompilerCall(executable.executableFile), listOf(TestName("main"))),
        )
    }

    /** Let the compiler under test load [TestSdkExtension] from the SDK, like an extension built from sources. */
    private fun packExtension() {
        val extension = TestSdkExtension::class.java
        val directory = extension.`package`.name.replace('.', '/')
        val classes = File(extension.protectionDomain.codeSource.location.toURI()).resolve(directory)
            .listFiles { file -> file.name.startsWith(extension.simpleName) }.orEmpty()
        ZipOutputStream(sdk.resolve("compiler-extension.jar").outputStream()).use { zip ->
            for (file in classes) {
                zip.putNextEntry(ZipEntry("$directory/${file.name}"))
                file.inputStream().use { it.copyTo(zip) }
            }
        }
    }

    /** Use the stock runtime to test the compiler without invoking the SDK Gradle build. */
    private fun createSdk(id: String) {
        val target = HostManager.host
        val home = testRunSettings.get<KotlinNativeHome>()
        home.dir.resolve("konan/targets/$target/native").copyRecursively(sdk.resolve("runtime"), overwrite = true)
        val properties = (TargetDescription.targetProperties + TargetDescription.hostTargetProperties)
            .filter { home.properties.containsKey("$it.$target") }.associateWith { "\$$it.$target" }.toMutableMap()
        properties["targetTriple"] = home.properties.getProperty("targetTriple.$target")
        sdk.resolve("manifest.properties").writeText(
            """
                formatVersion=${NativeCustomSdk.FORMAT_VERSION}
                id=$id
                mode=local
                abiVersion=1
                compilerFingerprint=${home.dir.resolve("konan/compiler.fingerprint").readText().trim()}
                compilerExtension=${TestSdkExtension::class.java.name}
            """.trimIndent() + properties.map { (key, value) -> "\nkonan.$key=$value" }.joinToString("")
        )
        packExtension()
    }

    @BeforeEach
    fun createSdk() {
        assumeTrue(HostManager.hostIsLinux)
        createSdk("test")
        val portable = source("portable", """
            package sample

            fun report(): String = "value" + 42
        """)
        compile("-target", "custom_sdk", "-p", "library", portable.path, "-o", library.path)
    }

    @Test
    fun portableLibrary() {
        val main = source("main", """
            fun main() {
                check(sample.report() == "value42")
            }
        """)
        compileAndRun(main)
    }

    /** Shared source sets are compiled to metadata, which doesn't list targets. */
    @Test
    fun metadataOfSharedSourceSets() {
        fun compileMetadata(name: String, text: String, target: String, vararg args: String): String {
            val output = buildDir.resolve("$name.klib").path
            compile(target, "-Xmetadata-klib", "-p", "library", *args, source(name, text).path, "-o", output)
            return output
        }
        val common = compileMetadata("common", "class Common", "-target=${HostManager.hostName}")
        val shared = compileMetadata("shared", "fun shared() = Common()", "-target=custom_sdk", "-l", common)
        compileMetadata("specific", "fun specific() = shared()", "-Xcustom-sdk=$sdk", "-l", common, "-l", shared)

        val output = compile(
            "-Xcustom-sdk=$sdk", "-p", "library", "-l", common, source("binary", "fun binary() = Common()").path,
            "-o", buildDir.resolve("binary.klib").path, expected = ExitCode.COMPILATION_ERROR,
        )
        assertContains(output, "Library failed platform-specific check")
    }

    @Test
    fun portableLibrariesCannotImportSdkBindings() {
        val header = sdk.resolve("files/include/sdk_example.h").apply {
            parentFile.mkdirs()
            writeText("static inline int sdk_increment(int number) { return number + 1; }")
        }
        val def = buildDir.resolve("arithmetic.def").apply {
            writeText("package = platform.arithmetic\nheaders = ${header.name}\nheaderFilter = ${header.name}\n")
        }
        val output = buildDir.resolve("org.jetbrains.kotlin.native.platform.arithmetic")
        val interop = invokeCInterop(
            testRunSettings.get<KotlinNativeClassLoader>().classLoader,
            output.toPath(),
            arrayOf("-Xcustom-sdk", sdk.path, "-def", def.path, "-nopack", "-o", output.path),
        )
        assertEquals(ExitCode.OK, interop.exitCode, interop.toolOutput)
        val manifest = Properties().apply { output.resolve("default/manifest").inputStream().use(::load) }
        val target = NativeCustomSdk.read(sdk.path).target.klibTarget
        assertEquals(target, manifest.getProperty(KLIB_PROPERTY_NATIVE_TARGETS))

        val main = source("main", """
            @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
            fun main() {
                check(platform.arithmetic.sdk_increment(42) == 43)
            }
        """)
        val rejected = compile(
            "-target", "custom_sdk", "-p", "library", "-l", output.path, main.path,
            "-o", buildDir.resolve("invalid").path, expected = ExitCode.COMPILATION_ERROR,
        )
        assertContains(rejected, target)

        val platform = sdk.resolve("platformLibs")
        output.copyRecursively(platform.resolve(output.name))
        compileAndRun(main)
    }
}
