/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.konan.operations

import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation
import org.jetbrains.kotlin.buildtools.api.CancellableBuildOperation
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.NativeCompilerKlibArguments
import org.jetbrains.kotlin.buildtools.api.internal.BaseOption
import org.jetbrains.kotlin.buildtools.api.konan.IncrementalModule
import org.jetbrains.kotlin.buildtools.api.konan.NativeHistoryBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.konan.NativeIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.konan.NativePlatformToolchain
import java.nio.file.Path
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

/**
 * Compiles Kotlin code targeting the Kotlin/Native platform and using specified options into a klib.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * Obtain an instance of this interface from [NativePlatformToolchain.nativeKlibCompilationOperationBuilder].
 *
 * Only the [in-process][org.jetbrains.kotlin.buildtools.api.ExecutionPolicy.InProcess] execution policy is supported yet.
 * With the [daemon][org.jetbrains.kotlin.buildtools.api.ExecutionPolicy.WithDaemon] policy, the operation reports an error
 * and returns [CompilationResult.COMPILATION_ERROR].
 *
 * [CommonCompilerArguments.KOTLIN_HOME] must point to the Kotlin/Native distribution. It is currently required even when the standard
 * library and the platform libraries are not taken from the distribution (`-nostdlib`, `-no-default-libs`).
 *
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public interface NativeKlibCompilationOperation : BaseCompilationOperation, CancellableBuildOperation<CompilationResult> {

    /**
     * All sources of the compilation unit.
     */
    public val sources: List<Path>

    /**
     * The klib file or directory where the compilation result will be placed.
     */
    public val destination: Path

    /**
     * Kotlin compiler configurable options.
     */
    @ExperimentalCompilerArgument
    public val compilerArguments: NativeCompilerKlibArguments

    /**
     * A builder for configuring and instantiating the [NativeKlibCompilationOperation].
     */
    public interface Builder : BaseCompilationOperation.Builder {
        /**
         * All sources of the compilation unit.
         */
        public val sources: List<Path>

        /**
         * Output klib file or directory.
         */
        public val destination: Path

        /**
         * Kotlin compiler configurable options.
         */
        @ExperimentalCompilerArgument
        public override val compilerArguments: NativeCompilerKlibArguments.Builder

        /**
         * Creates the configuration object for history-based incremental compilation (IC) in Native projects.
         *
         * @param rootProjectDir the root directory of the project
         * @param workingDirectory the directory where the compiler will store the incremental compilation caches
         * @param sourcesChanges the changes in the source files, which can be unknown, to-be-calculated, or known
         * @param modulesInformation the information about modules layout in the project
         */
        public fun historyBasedIcConfigurationBuilder(
            rootProjectDir: Path,
            workingDirectory: Path,
            sourcesChanges: SourcesChanges,
            modulesInformation: List<IncrementalModule>,
        ): NativeHistoryBasedIncrementalCompilationConfiguration.Builder

        /**
         * Get the value for option specified by [key] if it was previously [set] or if it has a default value.
         *
         * @return the previously set value for an option
         * @throws IllegalStateException if the option was not set and has no default value
         */
        public operator fun <V> get(key: Option<V>): V

        /**
         * Set the [value] for option specified by [key], overriding any previous value for that option.
         */
        public operator fun <V> set(key: Option<V>, value: V)

        /**
         * Creates an immutable instance of [NativeKlibCompilationOperation] based on the configuration of this builder.
         */
        public override fun build(): NativeKlibCompilationOperation
    }

    /**
     * Returns a [Builder] initialized with the values of this [NativeKlibCompilationOperation].
     */
    public fun toBuilder(): Builder

    /**
     * An option for configuring a [NativeKlibCompilationOperation].
     */
    public class Option<V> internal constructor(id: String, public val availableSinceVersion: KotlinReleaseVersion) : BaseOption<V>(id)

    /**
     * Get the value for option specified by [key] if it was previously [set] or if it has a default value.
     *
     * @return the previously set value for an option
     * @throws IllegalStateException if the option was not set and has no default value
     */
    public operator fun <V> get(key: Option<V>): V

    public companion object {
        @JvmField
        public val INCREMENTAL_COMPILATION: Option<NativeIncrementalCompilationConfiguration?> =
            Option("INCREMENTAL_COMPILATION", KotlinReleaseVersion(2, 5, 20))
    }
}

/**
 * Convenience function for creating a [NativeKlibCompilationOperation] with options configured by [builderAction].
 *
 * @return an immutable `NativeKlibCompilationOperation`.
 * @see NativePlatformToolchain.nativeKlibCompilationOperationBuilder
 */
@OptIn(ExperimentalContracts::class)
@ExperimentalBuildToolsApi
public inline fun NativeKlibCompilationOperation.Builder.historyBasedIcConfiguration(
    rootProjectDir: Path,
    workingDirectory: Path,
    sourcesChanges: SourcesChanges,
    modulesInformation: List<IncrementalModule>,
    builderAction: NativeHistoryBasedIncrementalCompilationConfiguration.Builder.() -> Unit = {},
): NativeHistoryBasedIncrementalCompilationConfiguration {
    contract {
        callsInPlace(builderAction, InvocationKind.EXACTLY_ONCE)
    }
    return historyBasedIcConfigurationBuilder(rootProjectDir, workingDirectory, sourcesChanges, modulesInformation).apply(builderAction)
        .build()
}

