/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox.support.util

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.konan.target.ClangArgs
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.MsvcConfigurables
import org.jetbrains.kotlin.konan.test.blackbox.AbstractNativeSimpleTest
import org.jetbrains.kotlin.konan.test.blackbox.support.LoggedData
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.CompilationToolCallResult
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationArtifact
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeTargets
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.Settings
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.configurables
import org.jetbrains.kotlin.native.executors.RunProcessException
import org.jetbrains.kotlin.native.executors.runProcess
import java.io.File
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTimedValue

/**
 * Specifies which Clang should be used for compilation.
 */
enum class ClangDistribution {
    /**
     * Use Clang from target's toolchain.
     * Note that not all targets do have a toolchain with Clang.
     * For example, Apple targets do (from Xcode), and GCC-based Linux targets do not.
     */
    Toolchain,

    /**
     * Use Clang from Kotlin/Native LLVM distribution.
     */
    Llvm
}

enum class ClangMode {
    C, CXX
}

private fun Settings.defaultClangDistribution(): ClangDistribution =
    if (configurables.target.family.isAppleFamily) {
        ClangDistribution.Toolchain
    } else {
        ClangDistribution.Llvm
    }

// FIXME: absoluteTargetToolchain might not work correctly with KONAN_USE_INTERNAL_SERVER because
// :kotlin-native:dependencies:update is not a dependency of :native:native.tests:test where this test runs
fun AbstractNativeSimpleTest.compileWithClang(
    clangDistribution: ClangDistribution = testRunSettings.defaultClangDistribution(),
    clangMode: ClangMode = ClangMode.C,
    sourceFiles: List<File>,
    outputFile: File,
    includeDirectories: List<File> = emptyList(),
    frameworkDirectories: List<File> = emptyList(),
    libraryDirectories: List<File> = emptyList(),
    libraries: List<String> = emptyList(),
    additionalClangFlags: List<String> = emptyList(),
    fmodules: Boolean = true
): TestCompilationResult<out TestCompilationArtifact.Executable> = compileWithClang(
    testRunSettings = testRunSettings,
    clangDistribution = clangDistribution,
    clangMode = clangMode,
    sourceFiles = sourceFiles,
    outputFile = outputFile,
    includeDirectories = includeDirectories,
    frameworkDirectories = frameworkDirectories,
    libraryDirectories = libraryDirectories,
    libraries = libraries,
    additionalClangFlags = additionalClangFlags,
    fmodules = fmodules,
)

fun compileWithClang(
    testRunSettings: Settings,
    clangDistribution: ClangDistribution = testRunSettings.defaultClangDistribution(),
    clangMode: ClangMode = ClangMode.C,
    sourceFiles: List<File>,
    outputFile: File,
    includeDirectories: List<File> = emptyList(),
    frameworkDirectories: List<File> = emptyList(),
    libraryDirectories: List<File> = emptyList(),
    libraries: List<String> = emptyList(),
    additionalClangFlags: List<String> = emptyList(),
    fmodules: Boolean = true,
    debug: Boolean = true,
): TestCompilationResult<out TestCompilationArtifact.Executable> {
    val configurables = testRunSettings.configurables
    val host = testRunSettings.get<KotlinNativeTargets>().hostTarget
    val clangExecutableName = when (clangMode) {
        ClangMode.C -> "clang"
        ClangMode.CXX -> "clang++"
    }.let { if (host.family.isWindowsFamily) "$it.exe" else it }
    val clangPath = when (clangDistribution) {
        ClangDistribution.Toolchain -> "${configurables.absoluteTargetToolchain}/bin/$clangExecutableName"
        ClangDistribution.Llvm -> "${configurables.absoluteLlvmHome}/bin/$clangExecutableName"
    }
    val clangArguments = buildList<String> {
        val clangArgsProvider = ClangArgs.Native(configurables)
        addAll(
            when (clangMode) {
                ClangMode.C -> clangArgsProvider.clangArgs
                ClangMode.CXX -> clangArgsProvider.clangXXArgs + "-std=c++17"
            }
        )
        addAll(sourceFiles.map { it.absolutePath })
        addAll(includeDirectories.flatMap { listOf("-I", it.absolutePath) })
        if (debug) add("-g")
        if (fmodules) add("-fmodules")
        addAll(frameworkDirectories.flatMap { listOf("-F", it.absolutePath) })
        addAll(libraryDirectories.flatMap { listOf("-L", it.absolutePath) }.toTypedArray())
        addAll(libraries.map { "-l$it" })
        if (configurables.target.family == Family.LINUX)
            add("-lpthread") // libpthread.so.0: error adding symbols: DSO missing from command line. Maybe because of old llvm.
        when (configurables.target.family) {
            Family.MINGW -> {
                add("-femulated-tls") // https://youtrack.jetbrains.com/issue/KT-46612
                // error: argument unused during compilation: '-static-libstdc++'
                add("-Wno-unused-command-line-argument")
                addAll(configurables.linkerKonanFlags)
            }
            Family.MSVC -> {
                require(configurables is MsvcConfigurables)
                add("-Wno-unused-command-line-argument")
                add("-fuse-ld=lld")
                addAll(configurables.msvc.compilerFlags())
                addAll(configurables.windowsKit.compilerFlags())
                addAll(configurables.linkerKonanFlags.map { "-Wl,$it" })
            }
            else -> Unit
        }
        if (configurables.target.family.isAppleFamily && clangDistribution == ClangDistribution.Llvm && clangMode == ClangMode.CXX) {
            // Prevent KT-70603 by removing llvm-dev C++ stdlib from the search path
            addAll(listOf("-stdlib++-isystem", "${configurables.absoluteTargetSysRoot}/usr/include/c++/v1"))
        }
        addAll(additionalClangFlags)
        add("-o")
        add(outputFile.absolutePath)
    }
    val compilationToolCallResult = try {
        val result = runProcess(clangPath, *clangArguments.toTypedArray()) {
            timeout = 5.minutes
        }
        CompilationToolCallResult(
            exitCode = ExitCode.OK,
            toolOutput = result.output,
            toolOutputHasErrors = result.stderr.isNotEmpty(),
            duration = result.executionTime,
        )
    } catch (rpe: RunProcessException) {
        if (rpe.exitCode == null)
            throw rpe // Treat compiler timeouts as fatal errors
        CompilationToolCallResult(
            exitCode = ExitCode.COMPILATION_ERROR,
            toolOutput = rpe.output,
            toolOutputHasErrors = rpe.stderr.isNotEmpty(),
            duration = rpe.executionTime,
        )
    }

    val loggedData = LoggedData.CompilationToolCall(
        toolName = "CLANG",
        parameters = CommandParameters(
            commandName = "CLANG",
            command = listOf(clangPath) + clangArguments
        ),
        exitCode = compilationToolCallResult.exitCode,
        toolOutput = compilationToolCallResult.toolOutput,
        toolOutputHasErrors = compilationToolCallResult.toolOutputHasErrors,
        duration = compilationToolCallResult.duration,
        input = null,
    )
    return if (loggedData.exitCode != ExitCode.OK) {
        TestCompilationResult.CompilationToolFailure(loggedData)
    } else {
        val executable = TestCompilationArtifact.Executable(outputFile)
        TestCompilationResult.Success(executable, loggedData)
    }
}

internal fun AbstractNativeSimpleTest.compileWithClangToStaticLibrary(
    clangDistribution: ClangDistribution = testRunSettings.defaultClangDistribution(),
    clangMode: ClangMode = ClangMode.C,
    sourceFiles: List<File>,
    outputFile: File,
    includeDirectories: List<File> = emptyList(),
    frameworkDirectories: List<File> = emptyList(),
    libraryDirectories: List<File> = emptyList(),
    libraries: List<String> = emptyList(),
    additionalClangFlags: List<String> = emptyList(),
): TestCompilationResult<out TestCompilationArtifact.BinaryLibrary> = compileWithClangToStaticLibrary(
    testRunSettings = testRunSettings,
    clangDistribution = clangDistribution,
    clangMode = clangMode,
    sourceFiles = sourceFiles,
    outputFile = outputFile,
    includeDirectories = includeDirectories,
    frameworkDirectories = frameworkDirectories,
    libraryDirectories = libraryDirectories,
    libraries = libraries,
    additionalClangFlags = additionalClangFlags
)

fun compileWithClangToStaticLibrary(
    testRunSettings: Settings,
    clangDistribution: ClangDistribution = testRunSettings.defaultClangDistribution(),
    clangMode: ClangMode = ClangMode.C,
    sourceFiles: List<File>,
    outputFile: File,
    includeDirectories: List<File> = emptyList(),
    frameworkDirectories: List<File> = emptyList(),
    libraryDirectories: List<File> = emptyList(),
    libraries: List<String> = emptyList(),
    additionalClangFlags: List<String> = emptyList(),
): TestCompilationResult<out TestCompilationArtifact.BinaryLibrary> {
    val llvmAr = ClangArgs.Native(testRunSettings.configurables).llvmAr().first()
    val objFile = File("${outputFile.absolutePath}.o")
    val compilationResult = compileWithClang(
        testRunSettings,
        clangDistribution,
        clangMode,
        sourceFiles,
        outputFile = objFile,
        includeDirectories,
        frameworkDirectories,
        libraryDirectories,
        libraries,
        additionalClangFlags = additionalClangFlags + listOf("-c"),
        fmodules = false, // with `-fmodules`, ld cannot find symbol `_assert`
    )
    val loggedData = when (compilationResult) {
        is TestCompilationResult.Success -> compilationResult.loggedData
        is TestCompilationResult.DependencyFailures -> return compilationResult
        is TestCompilationResult.CompilationToolFailure -> return compilationResult
        is TestCompilationResult.UnexpectedFailure -> return compilationResult
    }
    // Assuming that if the compiler succeeded, llvm-ar cannot fail.
    runProcess(llvmAr, "-rc", outputFile.absolutePath, objFile.absolutePath) {
        timeout = Duration.parse("1m")
    }
    assertTrue(outputFile.exists())
    return TestCompilationResult.Success(TestCompilationArtifact.BinaryLibrary(outputFile), loggedData)
}
