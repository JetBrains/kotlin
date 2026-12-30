/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.konan

import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.konan.NativePlatformToolchain.Companion.native
import org.jetbrains.kotlin.buildtools.api.konan.operations.NativeKlibCompilationOperation
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.compilerRunner.btapi.BuildOperationFactory
import org.jetbrains.kotlin.compilerRunner.btapi.extractSourceFiles
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import java.nio.file.Path
import kotlin.io.path.Path

internal class NativeKlibBuildOperationFactory(private val compilerArgs: List<String>) :
    BuildOperationFactory<NativeKlibCompilationOperation.Builder> {
    override fun createOperation(kotlinToolchains: KotlinToolchains): NativeKlibCompilationOperation.Builder {
        val inputs = extractNativeKlibOperationInputs(compilerArgs)
        val compilationOperationBuilder = kotlinToolchains.native.nativeKlibCompilationOperationBuilder(inputs.sources, inputs.destination)
        @OptIn(DelicateBuildToolsApi::class, ExperimentalCompilerArgument::class)
        compilationOperationBuilder.compilerArguments.applyCommandLineArguments(inputs.arguments)
        return compilationOperationBuilder
    }
}

internal class NativeKlibOperationInputs(
    val sources: List<Path>,
    val destination: Path,
    val arguments: List<String>,
)

internal fun extractNativeKlibOperationInputs(compilerArgs: List<String>): NativeKlibOperationInputs {
    /*
     * GradleCompilerRunner.runCompilerAsync transforms arguments adding the freeArgs separator (`--`)
     * This way, even incorrect arguments are surviving the `parseCommandLineArguments` call (by staying in `args.freeArgs`)
     * and can be passed to BTA.
     * If you rework this, please make sure that the freeArgs separator is not reaching BTA.
     */
    val args: K2NativeCompilerArguments = parseCommandLineArguments(compilerArgs)
    val destination = Path(requireNotNull(args.outputName))
    // TODO: KT-85394 refactor setting up arguments to avoid this hack
    args.outputName = null
    args.produce = null
    val arguments = args.toArgumentStrings(allowArgFileInValues = false)
    /*
     * `args.freeArgs` contains both the sources and `freeCompilerArgs`. The latter may have options with absolute paths as separate values
     * (e.g. `-include-binary /path/to/lib.a`), so they have to be parsed once again to not treat such values as sources.
     */
    val sources = extractSourceFiles(parseCommandLineArguments<K2NativeCompilerArguments>(arguments).freeArgs)
    return NativeKlibOperationInputs(sources, destination, arguments)
}
