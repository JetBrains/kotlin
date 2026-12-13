/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.js

import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.getToolchain
import org.jetbrains.kotlin.buildtools.api.js.operations.JsDtsGenerationOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsLinkingOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import java.nio.file.Path
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

/**
 * Allows creating operations that can be used for performing Kotlin/JS compilations.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * Obtain an instance of this interface from [org.jetbrains.kotlin.buildtools.api.KotlinToolchains.js].
 *
 * @since 2.4.20
 */
@ExperimentalBuildToolsApi
public interface JsPlatformToolchain : KotlinToolchains.Toolchain {
    /**
     * Creates a builder for an operation for producing the final output from a klib file
     *
     * @param klib the input klib file or directory that will be used for linking
     * @param destination where to put the output of the compilation
     */
    public fun jsLinkingOperationBuilder(klib: Path, destination: Path): JsLinkingOperation.Builder

    /**
     * Creates a builder for an operation for compiling Kotlin sources into a klib.
     *
     * @param sources all sources of the compilation unit
     * @param destination output klib file or directory
     *
     */
    public fun jsKlibCompilationOperationBuilder(sources: List<Path>, destination: Path): JsKlibCompilationOperation.Builder

    /**
     * Creates a builder for an operation that generates TypeScript
     * declarations (`.d.ts`) from compiled klibs.
     *
     * @param klibs the main klib and all of its dependencies
     * @param outputDirectory the directory to write the generated `.d.ts` files into; it is created if it does not exist
     * @since 2.5.0
     */
    public fun jsDtsGenerationOperationBuilder(klibs: List<Path>, outputDirectory: Path): JsDtsGenerationOperation.Builder

    /**
     * Creates a build operation for calculating klib snapshots used for detecting changes in incremental compilation.
     *
     * Creating klib snapshots is only required in multi-module projects.
     * Using klib snapshots allows skipping unnecessary recompilation when ABI
     * changes in dependent modules have no effect on the current module.
     *
     * @param klib path to an existing klib
     * @see org.jetbrains.kotlin.buildtools.api.KotlinToolchains.BuildSession.executeOperation
     * @since 2.5.20
     */
    public fun jsKlibSnapshottingOperationBuilder(klib: Path): KlibSnapshottingOperation.Builder

    public companion object {
        /**
         * Gets a [JsPlatformToolchain] instance from [KotlinToolchains].
         *
         * Equivalent to `kotlinToolchains.getToolchain<JsPlatformToolchain>()`
         */
        @JvmStatic
        @get:JvmName("from")
        public inline val KotlinToolchains.js: JsPlatformToolchain get() = getToolchain<JsPlatformToolchain>()
    }
}

/**
 * Convenience function for creating a [JsLinkingOperation] with options configured by [builderAction].
 *
 * @return an immutable `JsCompilationOperation`.
 * @see JsPlatformToolchain.jsLinkingOperationBuilder
 */
@OptIn(ExperimentalContracts::class)
@ExperimentalBuildToolsApi
public inline fun JsPlatformToolchain.jsLinkingOperation(
    sources: Path,
    destinationDirectory: Path,
    builderAction: JsLinkingOperation.Builder.() -> Unit = {},
): JsLinkingOperation {
    contract {
        callsInPlace(builderAction, InvocationKind.EXACTLY_ONCE)
    }
    return jsLinkingOperationBuilder(sources, destinationDirectory).apply(builderAction).build()
}

/**
 * Convenience function for creating a [JsKlibCompilationOperation] with options configured by [builderAction].
 *
 * @return an immutable `JsKlibCompilationOperation`.
 * @see JsPlatformToolchain.jsKlibCompilationOperationBuilder
 */
@OptIn(ExperimentalContracts::class)
@ExperimentalBuildToolsApi
public inline fun JsPlatformToolchain.jsKlibCompilationOperation(
    sources: List<Path>,
    destinationKlib: Path,
    builderAction: JsKlibCompilationOperation.Builder.() -> Unit = {},
): JsKlibCompilationOperation {
    contract {
        callsInPlace(builderAction, InvocationKind.EXACTLY_ONCE)
    }
    return jsKlibCompilationOperationBuilder(sources, destinationKlib).apply(builderAction).build()
}

/**
 * Convenience function for creating a [JsDtsGenerationOperation] with options configured by [builderAction].
 *
 * @return an immutable `JsDtsGenerationOperation`.
 * @see JsPlatformToolchain.jsDtsGenerationOperationBuilder
 * @since 2.5.0
 */
@OptIn(ExperimentalContracts::class)
@ExperimentalBuildToolsApi
public inline fun JsPlatformToolchain.jsDtsGenerationOperation(
    klibs: List<Path>,
    outputDirectory: Path,
    builderAction: JsDtsGenerationOperation.Builder.() -> Unit = {},
): JsDtsGenerationOperation {
    contract {
        callsInPlace(builderAction, InvocationKind.EXACTLY_ONCE)
    }
    return jsDtsGenerationOperationBuilder(klibs, outputDirectory).apply(builderAction).build()
}

/**
 * Convenience function for creating a [KlibSnapshottingOperation] with options configured by [builderAction].
 *
 * @return an immutable `KlibSnapshottingOperation`.
 * @see JsPlatformToolchain.jsKlibSnapshottingOperationBuilder
 * @since 2.5.20
 */
@OptIn(ExperimentalContracts::class)
@ExperimentalBuildToolsApi
public inline fun JsPlatformToolchain.jsKlibSnapshottingOperation(
    klib: Path,
    builderAction: KlibSnapshottingOperation.Builder.() -> Unit = {},
): KlibSnapshottingOperation {
    contract {
        callsInPlace(builderAction, InvocationKind.EXACTLY_ONCE)
    }
    return jsKlibSnapshottingOperationBuilder(klib).apply(builderAction).build()
}
