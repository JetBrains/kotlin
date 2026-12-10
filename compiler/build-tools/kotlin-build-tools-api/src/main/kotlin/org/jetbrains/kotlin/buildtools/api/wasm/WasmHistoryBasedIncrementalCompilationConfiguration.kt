/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.wasm

import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.internal.BaseOption
import java.nio.file.Path

/**
 * Represents a configuration that enables incremental compilation.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * Currently, the only supported implementation of this interface is [WasmHistoryBasedIncrementalCompilationConfiguration],
 * but more may be added in the future.
 *
 * @see WasmHistoryBasedIncrementalCompilationConfiguration
 * @since 2.4.20
 */
@ExperimentalBuildToolsApi
public interface WasmIncrementalCompilationConfiguration

/**
 * A configuration for incremental compilation based on history files.
 *
 * @property workingDirectory the working directory for the IC operation to store internal objects.
 * @property sourcesChanges changes in the source files, which can be unknown, to-be-calculated, or known.
 * @property modulesInformation information about the modules involved in the incremental compilation.
 *
 * @see org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation.Builder.historyBasedIcConfigurationBuilder
 * @since 2.4.20
 */
@ExperimentalBuildToolsApi
public interface WasmHistoryBasedIncrementalCompilationConfiguration : WasmIncrementalCompilationConfiguration,
    BaseIncrementalCompilationConfiguration {

    public val workingDirectory: Path
    public val sourcesChanges: SourcesChanges
    public val modulesInformation: List<IncrementalModule>

    /**
     * A builder for [WasmHistoryBasedIncrementalCompilationConfiguration].
     *
     * @since 2.4.20
     */
    public interface Builder : BaseIncrementalCompilationConfiguration.Builder {
        /**
         * The working directory for the IC operation to store internal objects
         *
         * @since 2.4.20
         */
        public val workingDirectory: Path

        /**
         * Changes in the source files, which can be unknown, to-be-calculated, or known
         *
         * @since 2.4.20
         */
        public val sourcesChanges: SourcesChanges

        /**
         * Information about the modules involved in the incremental compilation
         */
        public val modulesInformation: List<IncrementalModule>

        /**
         * Get the value for option specified by [key] if it was previously [set] or if it has a default value.
         *
         * @return the previously set value for an option
         * @throws IllegalStateException if the option was not set and has no default value
         * @since 2.4.20
         */
        public operator fun <V> get(key: Option<V>): V

        /**
         * Set the [value] for option specified by [key], overriding any previous value for that option.
         *
         * @since 2.4.20
         */
        public operator fun <V> set(key: Option<V>, value: V)

        /**
         * Creates an immutable instance of [WasmHistoryBasedIncrementalCompilationConfiguration] based on the configuration of this builder.
         *
         * @since 2.4.20
         */
        public fun build(): WasmHistoryBasedIncrementalCompilationConfiguration
    }

    /**
     * Creates a builder for [WasmHistoryBasedIncrementalCompilationConfiguration] that contains a copy of this configuration.
     *
     * @since 2.4.20
     */
    public fun toBuilder(): Builder

    /**
     * An option for configuring a [WasmHistoryBasedIncrementalCompilationConfiguration].
     *
     * @see get
     * @see set
     */
    public class Option<V> internal constructor(
        id: String,
        public val availableSinceVersion: KotlinReleaseVersion,
    ) : BaseOption<V>(id)

    /**
     * Get the value for option specified by [key] if it was previously [set] or if it has a default value.
     *
     * @return the previously set value for an option
     * @throws IllegalStateException if the option was not set and has no default value
     */
    public operator fun <V> get(key: Option<V>): V

    public companion object {
        /**
         * The root project build directory. Only required if it's placed outside of the root project directory.
         *
         * @see BaseIncrementalCompilationConfiguration.ROOT_PROJECT_DIR
         */
        @JvmField
        public val ROOT_PROJECT_BUILD_DIR: Option<Path?> =
            Option("ROOT_PROJECT_BUILD_DIR", availableSinceVersion = KotlinReleaseVersion(2, 4, 20))

        /**
         * The directory where the build history files will be stored.
         *
         * The default value is to use [WasmHistoryBasedIncrementalCompilationConfiguration.workingDirectory] if not specified.
         *
         * The contents of this directory should not be cached, as they are only valid for subsequent local executions.
         */
        @JvmField
        public val HISTORY_FILE_DIR: Option<Path?> = Option("HISTORY_FILE_DIR", availableSinceVersion = KotlinReleaseVersion(2, 4, 20))

        /**
         * When this option is enabled and a round of incremental compilation fails with compilation errors, the round is repeated once
         * with a widened set of dirty source files before the errors are reported.
         * This recovers from errors caused by unchanged sources that were not recompiled although they depend on the changes,
         * for example, see KT-89857. At most one such round is performed per build.
         *
         * @since 2.5.20
         */
        @JvmField
        @ExperimentalCompilerArgument
        public val ENABLE_ERROR_RECOVERY_ROUND: Option<Boolean> = Option("ENABLE_ERROR_RECOVERY_ROUND", KotlinReleaseVersion(2, 5, 20))
    }
}
