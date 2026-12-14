/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.api.klib

import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.internal.BaseOption
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import java.nio.file.Path

/**
 * A configuration for incremental compilation of a klib based on snapshots of its dependencies.
 *
 * It holds what is common to all platforms that compile to a klib. To configure a compilation, use the configuration of
 * its platform, for example [org.jetbrains.kotlin.buildtools.api.js.JsSnapshotBasedIncrementalCompilationConfiguration].
 *
 * The snapshot-based incremental compilation of klibs is at an early stage of development.
 * Prefer the history-based incremental compilation for now.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * @property workingDirectory the working directory for the IC operation to store internal objects.
 * @property sourcesChanges changes in the source files, which can be unknown, to-be-calculated, or known.
 * @property dependenciesSnapshotFiles the snapshot files of the klibs this compilation depends on. Create a snapshot with
 *   [KlibSnapshottingOperation] and save it with [KlibSnapshot.saveSnapshot].
 *
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public interface KlibSnapshotBasedIncrementalCompilationConfiguration : BaseIncrementalCompilationConfiguration {

    public val workingDirectory: Path
    public val sourcesChanges: SourcesChanges
    public val dependenciesSnapshotFiles: List<Path>

    /**
     * A builder for [KlibSnapshotBasedIncrementalCompilationConfiguration].
     *
     * @since 2.5.20
     */
    public interface Builder : BaseIncrementalCompilationConfiguration.Builder {
        /**
         * The working directory for the IC operation to store internal objects.
         */
        public val workingDirectory: Path

        /**
         * Changes in the source files, which can be unknown, to-be-calculated, or known.
         */
        public val sourcesChanges: SourcesChanges

        /**
         * The snapshot files of the klibs this compilation depends on.
         */
        public val dependenciesSnapshotFiles: List<Path>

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
         * Creates an immutable instance of [KlibSnapshotBasedIncrementalCompilationConfiguration] based on the configuration of
         * this builder.
         */
        public fun build(): KlibSnapshotBasedIncrementalCompilationConfiguration
    }

    /**
     * Creates a builder for [KlibSnapshotBasedIncrementalCompilationConfiguration] that contains a copy of this configuration.
     */
    public fun toBuilder(): Builder

    /**
     * An option for configuring a [KlibSnapshotBasedIncrementalCompilationConfiguration].
     *
     * @see get
     * @see Builder.set
     */
    public class Option<V> internal constructor(id: String, public val availableSinceVersion: KotlinReleaseVersion) : BaseOption<V>(id)

    /**
     * Get the value for option specified by [key] if it was previously set or if it has a default value.
     *
     * @return the previously set value for an option
     * @throws IllegalStateException if the option was not set and has no default value
     */
    public operator fun <V> get(key: Option<V>): V

    public companion object {
        /**
         * Set this option to `true` if none of the [dependenciesSnapshotFiles] changed since the previous compilation.
         * The compilation then does not compare the snapshots.
         */
        @JvmField
        public val ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES: Option<Boolean> =
            Option("ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES", KotlinReleaseVersion(2, 5, 20))
    }
}
