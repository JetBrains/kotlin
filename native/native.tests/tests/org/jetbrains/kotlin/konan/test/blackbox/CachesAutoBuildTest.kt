/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import com.intellij.testFramework.TestDataPath
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.SanitizerKind
import org.jetbrains.kotlin.konan.target.supportedSanitizers
import org.jetbrains.kotlin.konan.test.blackbox.CachesAutoBuildTest.Companion.TEST_SUITE_PATH
import org.jetbrains.kotlin.konan.test.blackbox.support.EnforcedHostTarget
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCompilerArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationArtifact.KLIB
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.CacheMode
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeTargets
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.OptimizationMode
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.ThreadStateChecker
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertFalse
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.io.File

@Tag("caches")
@EnforcedHostTarget
@TestMetadata(TEST_SUITE_PATH)
@TestDataPath("\$PROJECT_ROOT")
class CachesAutoBuildTest : AbstractNativeSimpleTest() {

    @BeforeEach
    fun assumeCachesAreEnabled() {
        Assumptions.assumeFalse(testRunSettings.get<CacheMode>() == CacheMode.WithoutCache)
        // MinGW support for caches is limited to stdlib, so these tests won't work as expected.
        Assumptions.assumeFalse(targets.testTarget == KonanTarget.MINGW_X64)
    }

    @Test
    @TestMetadata("simple")
    fun testSimple() {
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/simple")
        val lib = compileToLibrary(rootDir.resolve("lib"), buildDir)
        val main = compileToExecutable(rootDir.resolve("main"), autoCacheFrom = buildDir, emptyList(), emptyList(), lib).executableFile

        assertTrue(main.exists())
        assertTrue(autoCacheDir.resolve(cacheFlavor).resolve("lib").exists())
    }

    @Test
    @TestMetadata("dontCacheUserLib")
    fun testDontCacheUserLib() {
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/dontCacheUserLib")
        val externalLib = compileToLibrary(rootDir.resolve("externalLib"), buildDir.resolve("external"))
        val userLib = compileToLibrary(rootDir.resolve("userLib"), buildDir.resolve("user"), externalLib)
        val main = compileToExecutable(
            rootDir.resolve("main"),
            autoCacheFrom = buildDir.resolve("external"), emptyList(), emptyList(),
            externalLib, userLib
        ).executableFile

        assertTrue(main.exists())
        assertTrue(autoCacheDir.resolve(cacheFlavor).resolve("externalLib").exists())
        assertFalse(autoCacheDir.resolve(cacheFlavor).resolve("userLib").exists())
    }

    // KT-92850: an external library might reside outside of the auto-cacheable directories.
    @Test
    @TestMetadata("dontCacheUserLib")
    fun testExternalDependenciesFile() {
        Assumptions.assumeFalse(testRunSettings.get<ThreadStateChecker>() == ThreadStateChecker.ENABLED)
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/dontCacheUserLib")
        val externalLib = compileToLibrary(rootDir.resolve("externalLib"), buildDir.resolve("readOnlyDependencies"))
        val userLib = compileToLibrary(rootDir.resolve("userLib"), buildDir.resolve("user"), externalLib)
        val autoCacheFrom = buildDir.resolve("external").apply { mkdirs() }
        val icCacheDir = buildDir.resolve("__ic_cache__").apply { mkdirs() }
        val icArgs = listOf("-Xenable-incremental-compilation", "-Xic-cache-dir=${icCacheDir.absolutePath}")

        fun autoCache(libraryName: String) = autoCacheDir.resolve(cacheFlavor).resolve(libraryName)
        fun incrementalCache(libraryName: String) = icCacheDir.resolve(cacheFlavor).resolve("$libraryName-per-file-cache")

        // Nothing tells the compiler that the library is external, so it is compiled incrementally.
        compileToExecutable(rootDir.resolve("main"), autoCacheFrom, emptyList(), icArgs, externalLib, userLib)
        assertFalse(autoCache("externalLib").exists())
        assertTrue(incrementalCache("externalLib").exists())
        assertTrue(incrementalCache("userLib").exists())

        val externalDependenciesFile = buildDir.resolve("external.deps")
        externalDependenciesFile.writeText(
            "0 main\n1 org.example:externalLib[1.0] #0[1.0]\n\t${externalLib.klibFile.absolutePath}\n"
        )
        val main = compileToExecutable(
            rootDir.resolve("main"), autoCacheFrom, emptyList(),
            icArgs + "-Xexternal-dependencies=${externalDependenciesFile.absolutePath}",
            externalLib, userLib
        )
        assertTrue(autoCache("externalLib").exists())
        assertFalse(autoCache("userLib").exists())
        // The cache left from the previous compilation must be neither used nor kept.
        assertFalse(incrementalCache("externalLib").exists())
        assertTrue(incrementalCache("userLib").exists())
        runExecutableAndVerify(main.testCase, main.testExecutable)
    }

    @Test
    @TestMetadata("cacheDirPrioritizesOverAutoCacheDir")
    fun testCacheDirPrioritizesOverAutoCacheDir() {
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/simple")
        val lib = compileToLibrary(rootDir.resolve("lib"), buildDir)
        val cacheDir = buildDir.resolve("lib_cache")
        cacheDir.mkdirs()
        compileToStaticCache(lib, cacheDir)
        assertTrue(cacheDir.resolve("lib-cache").exists())
        val main = compileToExecutable(rootDir.resolve("main"), autoCacheFrom = buildDir, listOf(cacheDir), emptyList(), lib)
            .executableFile

        assertTrue(main.exists())
        assertFalse(autoCacheDir.resolve(cacheFlavor).resolve("lib").exists())
    }

    @Test
    @TestMetadata("testCustomBinaryOptions")
    fun testCustomBinaryOptions() {
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/simple")
        val lib = compileToLibrary(rootDir.resolve("lib"), buildDir)
        val main = compileToExecutable(rootDir.resolve("main"), autoCacheFrom = buildDir, emptyList(), emptyList(), lib).executableFile

        assertTrue(main.exists())
        assertTrue(autoCacheDir.resolve(cacheFlavor).resolve("lib").exists())

        val customRuntimeAsserts = "-Xbinary=runtimeAssertionsMode=log"
        val main2 = compileToExecutable(rootDir.resolve("main"), autoCacheFrom = buildDir, emptyList(), listOf(customRuntimeAsserts), lib)
            .executableFile

        assertTrue(main2.exists())
    }

    // KT-89892: binary options affecting the generated code must be propagated to the cache builds.
    @Test
    @TestMetadata("latin1Strings")
    fun testLatin1Strings() {
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/latin1Strings")
        val lib = compileToLibrary(rootDir.resolve("lib"), buildDir)
        val main = compileToExecutable(
            rootDir.resolve("main"), autoCacheFrom = buildDir, emptyList(), listOf("-Xbinary=latin1Strings=true"), lib
        ).executableFile

        assertTrue(main.exists())

        // The literal from the cached `lib` must be encoded as Latin-1 (one byte per char), not as UTF-16.
        val marker = "KT89892Latin1StringsMarker"
        val binary = main.readBytes()
        assertTrue(binary.contains(marker.toByteArray(Charsets.ISO_8859_1))) { "Latin-1 encoded string not found in $main" }
        assertFalse(binary.contains(marker.toByteArray(Charsets.UTF_16LE))) { "UTF-16 encoded string found in $main" }
    }

    // KT-89892: `-enable-assertions` must be propagated to the cache builds.
    @Test
    @TestMetadata("assertions")
    fun testAssertions() {
        // With `-opt`, `-enable-assertions` is not the default, and the cache flavor gets an extra `-assertsENABLE` part.
        Assumptions.assumeTrue(testRunSettings.get<OptimizationMode>() == OptimizationMode.DEBUG)
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/assertions")
        val lib = compileToLibrary(rootDir.resolve("lib"), buildDir)
        val main = compileToExecutable(rootDir.resolve("main"), autoCacheFrom = buildDir, emptyList(), listOf("-enable-assertions"), lib)

        assertTrue(autoCacheDir.resolve(cacheFlavor).resolve("lib").exists())
        // The `assert` call from the cached `lib` must not be removed.
        runExecutableAndVerify(main.testCase, main.testExecutable)
    }

    // KT-89892: binary options affecting the generated code must be propagated to the cache builds.
    @Test
    @TestMetadata("codeInstrumentation")
    fun testStackProtector() {
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/codeInstrumentation")
        val lib = compileToLibrary(rootDir.resolve("lib"), buildDir)
        val main = compileToExecutable(
            rootDir.resolve("main"), autoCacheFrom = buildDir, emptyList(), listOf("-Xbinary=stackProtector=all"), lib
        )

        assertTrue(main.executableFile.exists())
        val libCacheDir = autoCacheDir.resolve(cacheFlavor(stackProtector = "ALL")).resolve("lib")
        assertTrue(libCacheDir.exists())
        assertTrue(libCacheDir.walk().any { it.isFile && it.readBytes().contains("__stack_chk_fail".toByteArray()) }) {
            "No stack protector in $libCacheDir"
        }
    }

    // KT-89892: binary options affecting the generated code must be propagated to the cache builds.
    @Test
    @Disabled("KT-90124: the cache build fails with 'Sanitizers are unsupported'")
    @TestMetadata("codeInstrumentation")
    fun testThreadSanitizer() {
        Assumptions.assumeTrue(SanitizerKind.THREAD in targets.testTarget.supportedSanitizers())
        val rootDir = ForTestCompileRuntime.transformTestDataPath("$TEST_SUITE_PATH/codeInstrumentation")
        val lib = compileToLibrary(rootDir.resolve("lib"), buildDir)
        val main = compileToExecutable(
            rootDir.resolve("main"), autoCacheFrom = buildDir, emptyList(), listOf("-Xbinary=sanitizer=thread"), lib
        )

        assertTrue(main.executableFile.exists())
        val libCacheDir = autoCacheDir.resolve(cacheFlavor(sanitizer = "THREAD")).resolve("lib")
        assertTrue(libCacheDir.exists())
        assertTrue(libCacheDir.walk().any { it.isFile && it.readBytes().contains("__tsan_".toByteArray()) }) {
            "Not instrumented with TSan: $libCacheDir"
        }
    }

    private fun ByteArray.contains(pattern: ByteArray): Boolean =
        (0..size - pattern.size).any { start -> pattern.indices.all { this[start + it] == pattern[it] } }

    private fun compileToExecutable(
        sourcesDir: File,
        autoCacheFrom: File,
        cacheDirectories: List<File>,
        additionalArgs: List<String>,
        vararg dependencies: KLIB
    ): CompiledExecutable {
        autoCacheDir.mkdirs()
        return compileToExecutableInOneStage(
            sourcesDir,
            tryPassSystemCacheDirectory = false, // With auto-cache mode, the compiler chooses the system cache directory itself.
            freeCompilerArgs = TestCompilerArgs(
                listOf(
                    "-Xauto-cache-from=${autoCacheFrom.absolutePath}",
                    "-Xauto-cache-dir=${autoCacheDir.absolutePath}",
                    "-Xbinary=enableReleaseBinaryCache=true"
                ) + cacheDirectories.map { "-Xcache-directory=${it.absolutePath}" } + additionalArgs
            ),
            *dependencies
        )
    }

    private val autoCacheDir: File get() = buildDir.resolve("__auto_cache__")
    private val cacheFlavor: String get() = cacheFlavor()
    private fun cacheFlavor(sanitizer: String? = null, stackProtector: String? = null): String =
        CacheMode.computeCacheDirName(
            testRunSettings.get<KotlinNativeTargets>().testTarget,
            "STATIC",
            testRunSettings.get<OptimizationMode>() == OptimizationMode.DEBUG,
            testRunSettings.get<OptimizationMode>() == OptimizationMode.OPT,
            checkStateAtExternalCalls = testRunSettings.get<ThreadStateChecker>() == ThreadStateChecker.ENABLED,
            sanitizer = sanitizer,
            stackProtector = stackProtector,
        )

    companion object {
        const val TEST_SUITE_PATH = "native/native.tests/testData/caches/testAutoBuild"
    }
}
