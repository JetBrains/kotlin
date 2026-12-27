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
import org.jetbrains.kotlin.konan.target.TargetAbi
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

    override fun createTargetAbi(sdk: NativeCustomSdk) = object : TargetAbi() {
        override fun integerExtension(type: IntegerType, default: Extension) = when (type) {
            IntegerType.Int -> Extension.SIGNEXT
            IntegerType.UInt -> Extension.ZEROEXT
            IntegerType.Byte -> Extension.NONE
            else -> default
        }
    }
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

    private fun installProvider(provider: File) {
        val module = sdk.resolve("platformLibs/org.jetbrains.kotlin.native.platform.example")
        compile("-Xcustom-sdk=$sdk", "-p", "library", "-nopack", provider.path, "-o", module.path)
    }

    private fun compileAndRun(main: File, vararg args: String) {
        val executable = getExecutableArtifact()
        compile("-Xcustom-sdk=$sdk", "-l", library.path, main.path, "-o", executable.executableFile.path, *args)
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
        val contract = source("contract", """
            package sample

            @kotlin.native.DefinedInSdk
            external fun describe(name: String?, number: Int): String

            fun report(): String = ::describe.invoke(null, 42)
        """)
        compile("-target", "custom_sdk", "-p", "library", contract.path, "-o", library.path)
    }

    @Test
    fun sdkProviderAndIntegerExtensions() {
        val provider = source("provider", """
            @kotlin.native.ProvidesSdkFunction("sample.describe")
            fun describeNumber(name: String?, number: Int): String = (name ?: "value") + number
        """)
        installProvider(provider)
        val main = source("main", """
            fun sdkInteger(i: Int, u: UInt, b: Byte): Int = i + u.toInt() + b
            fun main() {
                check(sample.report() == "value42")
                check(sdkInteger(-10, 4u, 3) == -3)
            }
        """)
        val ir = buildDir.resolve("ir").apply { mkdirs() }
        compileAndRun(main, "-Xsave-llvm-ir-after=Codegen", "-Xsave-llvm-ir-directory=$ir")
        val code = ir.resolve("out.Codegen.ll").useLines { lines -> lines.filter { "kfun:#sdkInteger(" in it }.toList() }
        val signature = """signext i32 @"kfun:#sdkInteger(kotlin.Int;kotlin.UInt;kotlin.Byte){}kotlin.Int""""
        assertContains(code.single { "define " in it }, "define $signature(i32 signext %0, i32 zeroext %1, i8 %2)")
        assertContains(code.single { "call " in it }, "call $signature(i32 signext -10, i32 zeroext 4, i8 3)")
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
    fun portableLibrariesCannotImportSdkBindingsButProvidersCan() {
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

        val provider = source("provider", """
            @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
            @kotlin.native.ProvidesSdkFunction("sample.describe")
            fun describeNumber(name: String?, number: Int): String =
                (name ?: "value") + platform.arithmetic.sdk_increment(number)
        """)
        val rejected = compile(
            "-target", "custom_sdk", "-p", "library", "-l", output.path, provider.path,
            "-o", buildDir.resolve("invalid").path, expected = ExitCode.COMPILATION_ERROR,
        )
        assertContains(rejected, target)

        val platform = sdk.resolve("platformLibs")
        output.copyRecursively(platform.resolve(output.name))
        installProvider(provider)
        val main = source("main", """
            fun main() {
                check(sample.report() == "value43")
            }
        """)
        compileAndRun(main)
    }

    @Test
    fun rejectIncorrectProviders() {
        fun link(implementations: String): String {
            val main = source("main", """
                fun main() = println(sample.report())
                $implementations
            """)
            return compile(
                "-Xcustom-sdk=$sdk", "-l", library.path, main.path, "-o", buildDir.resolve("app").path,
                expected = ExitCode.COMPILATION_ERROR,
            )
        }

        val annotation = """@kotlin.native.ProvidesSdkFunction("sample.describe")"""
        val signature = "sample.describe(kotlin.String?,kotlin.Int):kotlin.String"
        assertContains(link(""), "missing implementation of SDK function '$signature'")
        val wrong = "$annotation fun wrong(name: String?, number: Int): Int = number"
        assertContains(link(wrong), "sample.describe(kotlin.String?,kotlin.Int):kotlin.Int")
        val duplicate = listOf("first", "second").joinToString("\n") { name ->
            "$annotation fun $name(name: String?, number: Int): String = number.toString()"
        }
        assertContains(link(duplicate), "multiple implementations of SDK function '$signature'")
    }
}
