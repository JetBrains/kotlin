/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.konan.target.BinaryFormat
import org.jetbrains.kotlin.konan.target.ClangArgs
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.binaryFormat
import org.jetbrains.kotlin.konan.target.id
import org.jetbrains.kotlin.konan.target.supportsLibraryCaches
import org.jetbrains.kotlin.konan.test.blackbox.support.ClassLevelProperty
import org.jetbrains.kotlin.konan.test.blackbox.support.EnforcedProperty
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCInteropArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCase
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCompilerArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.TestKind
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.BinaryLibraryCompilation
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationArtifact.BinaryLibrary
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationArtifact.KLIB
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult.Companion.assertSuccess
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.callCompiler
import org.jetbrains.kotlin.konan.test.blackbox.support.runner.TestExecutable
import org.jetbrains.kotlin.konan.test.blackbox.support.runner.TestRunCheck
import org.jetbrains.kotlin.konan.test.blackbox.support.runner.TestRunChecks
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.BinaryLibraryKind
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeClassLoader
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.Timeouts
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.configurables
import org.jetbrains.kotlin.konan.test.blackbox.support.util.compileWithClangToStaticLibrary
import org.jetbrains.kotlin.native.executors.runProcess
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@Tag("custom-sdk-smoke")
@EnabledIfSystemProperty(named = "kotlin.internal.native.test.customSdk", matches = ".+")
@EnforcedProperty(ClassLevelProperty.C_INTERFACE_MODE, "V1")
class CustomSdkSmokeTest : AbstractNativeSimpleTest() {
    private fun source(name: String, text: String): File = buildDir.resolve("$name.kt").apply { writeText(text.trimIndent()) }

    private fun compileAndRun(
        main: File,
        vararg libraries: KLIB,
        expectedStdout: String,
        expectedExitCode: Int = 0,
        expectedStderr: String? = null,
        freeCompilerArgs: TestCompilerArgs = TestCompilerArgs.EMPTY,
        extras: TestCase.NoTestRunnerExtras = TestCase.NoTestRunnerExtras("main"),
    ) {
        // An executor that just returns zero must not make an unexecuted program look successful.
        val stdout = buildDir.resolve("expected.out").apply { writeText("$expectedStdout\n") }
        val checks = TestRunChecks.Default(testRunSettings.get<Timeouts>().executionTimeout).copy(
            exitCodeCheck = TestRunCheck.ExitCode.Expected(expectedExitCode),
            outputDataFile = TestRunCheck.OutputDataFile(TestRunCheck.Output.STDOUT, stdout),
            outputMatcher = expectedStderr?.let { marker ->
                TestRunCheck.OutputMatcher(TestRunCheck.Output.STDERR) { marker in it }
            },
        )
        val testCase = generateTestCaseWithSingleFile(
            main, freeCompilerArgs = freeCompilerArgs, testKind = TestKind.STANDALONE_NO_TR, extras = extras, checks = checks,
        )
        val compilation = compileToExecutableInOneStage(
            testCase, tryPassSystemCacheDirectory = false, dependencies = libraries.map { it.asLibraryDependency() }
        ).assertSuccess()
        runExecutableAndVerify(testCase, TestExecutable.fromCompilationResult(testCase, compilation))
    }

    @Test
    fun executor() {
        val stdin = buildDir.resolve("input.txt").apply { writeText("executor input\n") }
        // printStackTrace writes to stderr without depending on platform.posix.
        val main = source("main", """
            fun main(args: Array<String>) {
                check(args.single() == "argument with spaces")
                check(readln() == "executor input")
                println("executor stdout")
                Throwable("executor stderr").printStackTrace()
                kotlin.system.exitProcess(42)
            }
        """)
        compileAndRun(
            main,
            expectedStdout = "executor stdout",
            expectedExitCode = 42,
            expectedStderr = "executor stderr",
            extras = TestCase.NoTestRunnerExtras("main", inputDataFile = stdin, arguments = listOf("argument with spaces")),
        )
    }

    @Test
    fun runtime() {
        val sdk = requireNotNull(targets.customSdk)
        compileAndRun(source("main", """
            @file:OptIn(
                kotlinx.cinterop.ExperimentalForeignApi::class,
                kotlin.experimental.ExperimentalNativeApi::class,
                kotlin.native.concurrent.ObsoleteWorkersApi::class,
                kotlin.native.runtime.NativeRuntimeApi::class,
            )

            import kotlin.native.concurrent.ThreadLocal
            import kotlin.native.concurrent.TransferMode
            import kotlin.native.concurrent.Worker
            import kotlin.native.runtime.GC
            import kotlinx.cinterop.vectorOf

            @ThreadLocal private var counter = 0

            fun main() {
                check(Platform.familyId == "${sdk.target.family.id}")
                check(Platform.architectureId == "${sdk.targetTriple.architecture}")
                check(++counter == 1)
                val vector = vectorOf(0x10203040, -1, 0x5060707f, Int.MIN_VALUE)
                check(vector.getIntAt(0) == 0x10203040 && vector.getIntAt(3) == Int.MIN_VALUE)
                check(vectorOf(1.5f, -2f, 4f, -0.5f).getFloatAt(3) == -0.5f)
                val worker = Worker.start()
                try {
                    val result = worker.execute(TransferMode.SAFE, { 41 }) { value ->
                        check(++counter == 1)
                        val failure = runCatching { error("worker") }.exceptionOrNull()
                        check(failure is IllegalStateException && failure.message == "worker")
                        GC.collect()
                        value + counter
                    }
                    check(result.result == 42 && counter == 1)
                } finally {
                    worker.requestTermination().result
                }
                println("runtime OK")
            }
        """), expectedStdout = "runtime OK")
    }

    @Test
    fun cInterop() {
        // The helper compiled by the test runner must use the same TLS model as the SDK.
        val counter = buildDir.resolve("counter.c").apply {
            writeText("""
                int nextCounter(void) {
                    static _Thread_local int counter;
                    return ++counter;
                }
            """.trimIndent())
        }
        compileWithClangToStaticLibrary(sourceFiles = listOf(counter), outputFile = buildDir.resolve("counter.a")).assertSuccess()
        val def = buildDir.resolve("arithmetic.def").apply {
            writeText("""
                package = smoke.arithmetic
                staticLibraries = counter.a
                ---
                int nextCounter(void);
                static inline unsigned int increment(unsigned int value) { return value + 1; }
                static inline int callBinary(int (*callback)(int, int), int a, int b) { return callback(a, b); }
                typedef float floats4 __attribute__((__vector_size__(16)));
                static inline floats4 rotate(floats4 a) { return (floats4){a[1], a[2], a[3], a[0]}; }
            """.trimIndent())
        }
        val args = TestCInteropArgs("-Xmodule-name", "arithmetic", "-libraryPath", buildDir.absolutePath)
        val library = cinteropToLibrary(def, buildDir, args).assertSuccess()
        compileAndRun(source("main", """
            @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
            fun main() {
                check(smoke.arithmetic.nextCounter() == 1)
                check(smoke.arithmetic.nextCounter() == 2)
                check(smoke.arithmetic.increment(0x80000000u) == 0x80000001u)
                check(smoke.arithmetic.increment(UInt.MAX_VALUE) == 0u)
                val subtract = kotlinx.cinterop.staticCFunction { a: Int, b: Int -> a - b }
                check(smoke.arithmetic.callBinary(subtract, 50, 8) == 42)
                val rotated = smoke.arithmetic.rotate(kotlinx.cinterop.vectorOf(2f, -4f, 16f, 128f))
                check(rotated.getFloatAt(0) == -4f && rotated.getFloatAt(3) == 2f)
                println("interop OK")
            }
        """), library.resultingArtifact, expectedStdout = "interop OK")
    }

    @Test
    fun compilerCaches() {
        assumeTrue(targets.testTarget.supportsLibraryCaches())
        val library = compileLibrary(testRunSettings, source("cached", "fun answer() = 42")).assertSuccess().resultingArtifact
        val main = source("main", "fun main() = println(answer())")
        val cache = buildDir.resolve("cache").apply { mkdirs() }

        fun build(name: String): List<File> {
            val report = buildDir.resolve("$name.txt")
            val args = TestCompilerArgs(listOf(
                "-Xauto-cache-from=$buildDir",
                "-Xauto-cache-dir=$cache",
                "-Xdump-built-caches-to=$report",
                "-Xbinary=enableReleaseBinaryCache=true",
            ))
            compileAndRun(main, library, expectedStdout = "42", freeCompilerArgs = args)
            return report.readLines().map(::File)
        }

        val built = build("cold")
        assertTrue(built.any { it.startsWith(cache) && it.isFile }, "Expected a library cache in $cache, got $built")
        assertEquals(emptyList(), build("warm"))
    }

    @Test
    fun portableLibrary() {
        val contract = source("contract", """
            @file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)
            package smoke.contract

            @kotlin.native.DefinedInSdk
            external fun increment(value: Int): Int

            fun answer() = increment(41)
        """)
        val library = buildDir.resolve("portable.klib")
        val result = callCompiler(
            arrayOf("-target", "custom_sdk", "-produce", "library", contract.path, "-o", library.path),
            testRunSettings.get<KotlinNativeClassLoader>().classLoader,
        )
        assertEquals(ExitCode.OK, result.exitCode, result.toolOutput)
        compileAndRun(source("main", """
            @file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)

            @kotlin.native.ProvidesSdkFunction("smoke.contract.increment")
            fun addOne(n: Int): Int = n + 1

            fun main() {
                check(smoke.contract.answer() == 42)
                println("portable library OK")
            }
        """), KLIB(library), expectedStdout = "portable library OK",
            // The provider is only visible at the final link, even when the contract is in an auto-cacheable directory.
            freeCompilerArgs = TestCompilerArgs(listOf("-Xauto-cache-from=$buildDir", "-Xbinary=enableReleaseBinaryCache=true")),
        )
    }

    private fun compileLibrary(kind: BinaryLibraryKind): File {
        val testCase = generateTestCaseWithSingleFile(source("api", "fun answer(): Int = 42"), moduleName = "api")
        val outputKind = when (kind) {
            BinaryLibraryKind.STATIC -> CompilerOutputKind.STATIC
            BinaryLibraryKind.DYNAMIC -> CompilerOutputKind.DYNAMIC
        }
        val target = targets.testTarget
        val output = buildDir.resolve("${outputKind.prefix(target)}smoke${outputKind.suffix(target)}")
        val library = BinaryLibraryCompilation(
            settings = testRunSettings,
            freeCompilerArgs = testCase.freeCompilerArgs,
            sourceModules = testCase.modules,
            dependencies = emptyList(),
            expectedArtifact = BinaryLibrary(output),
            kind = kind,
        ).result.assertSuccess().resultingArtifact
        assertTrue(library.headerFile?.readText()?.contains("answer") == true, "Missing C API for ${library.libraryFile}")
        return library.libraryFile
    }

    @Test
    fun staticLibrary() {
        val library = compileLibrary(BinaryLibraryKind.STATIC)
        val ar = ClangArgs.Native(testRunSettings.configurables).llvmAr().first()
        val contents = runProcess(ar, "t", library.absolutePath) { timeout = 1.minutes }
        assertTrue(contents.stdout.isNotBlank(), "Empty archive $library")
    }

    @Test
    fun dynamicLibrary() {
        val library = compileLibrary(BinaryLibraryKind.DYNAMIC)
        if (targets.testTarget.binaryFormat() == BinaryFormat.PE_COFF) {
            // The DOS header points to the PE signature and the COFF header.
            RandomAccessFile(library, "r").use { input ->
                val header = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
                input.readFully(header.array())
                assertEquals(0x5a4d, header.getShort(0).toInt(), "Expected an MZ header at $library")
                input.seek(header.getInt(0x3c).toLong())
                input.readFully(header.array(), 0, 24)
                assertEquals(0x4550, header.getInt(0), "Expected a PE signature at $library")
                assertTrue(header.getShort(22).toInt() and 0x2000 != 0, "Expected IMAGE_FILE_DLL at $library")
            }
            return
        }
        // The remaining SDK profiles produce little-endian ELF. Check ET_DYN as well as the file name.
        library.inputStream().buffered().use { input ->
            assertEquals(listOf(0x7f, 'E'.code, 'L'.code, 'F'.code), List(4) { input.read() })
            repeat(12) { input.read() }
            assertEquals(3, input.read(), "Expected an ELF shared object at $library")
            assertEquals(0, input.read())
        }
    }
}
