/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalBuildToolsApi::class)

package org.jetbrains.kotlin.buildtools.api.klib.operations

import org.jetbrains.kotlin.buildtools.api.BuildOperation
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.internal.BaseOption
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshot
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation.Companion.GRANULARITY
import java.nio.file.Path

/**
 * Calculates a snapshot of a klib used for detecting changes in incremental compilation with specified [GRANULARITY].
 *
 * The operation accepts a klib of any platform, regardless of the toolchain it was created from.
 *
 * The [KlibSnapshotGranularity.FILE_LEVEL] granularity should be preferred
 * for rarely changing dependencies as more lightweight in terms of the resulting snapshot size.
 *
 * This interface is not intended to be implemented by the API consumers.
 *
 * Obtain an instance of this interface from a platform toolchain, e.g. [JsPlatformToolchain.jsKlibSnapshottingOperationBuilder].
 *
 * An example of the basic usage is:
 *  ```
 *   val toolchain = KotlinToolchains.loadImplementation(ClassLoader.getSystemClassLoader())
 *   val operation = toolchain.js.jsKlibSnapshottingOperationBuilder(klib)
 *   operation[GRANULARITY] = KlibSnapshotGranularity.FILE_LEVEL
 *   toolchain.createBuildSession().use { it.executeOperation(operation.build()) }
 *  ```
 *
 * @since 2.5.20
 */
@ExperimentalBuildToolsApi
public interface KlibSnapshottingOperation : BuildOperation<KlibSnapshot> {

    /**
     * Path to an existing klib.
     */
    public val klib: Path

    /**
     * A builder for configuring and instantiating the [KlibSnapshottingOperation].
     */
    public interface Builder : BuildOperation.Builder {
        /**
         * Path to an existing klib.
         */
        public val klib: Path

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
         * Creates an immutable instance of [KlibSnapshottingOperation] based on the configuration of this builder.
         */
        public fun build(): KlibSnapshottingOperation
    }

    /**
     * Creates a builder for [KlibSnapshottingOperation] that contains a copy of this configuration.
     */
    public fun toBuilder(): Builder

    /**
     * An option for configuring a [KlibSnapshottingOperation].
     *
     * @see get
     * @see Builder.set
     */
    public class Option<V> internal constructor(
        id: String,
        public val availableSinceVersion: KotlinReleaseVersion,
    ) : BaseOption<V>(id)

    /**
     * Get the value for option specified by [key] if it was previously [Builder.set] or if it has a default value.
     *
     * @return the previously set value for an option
     * @throws IllegalStateException if the option was not set and has no default value
     */
    public operator fun <V> get(key: Option<V>): V

    public companion object {
        /**
         * Determines granularity of tracking.
         */
        @JvmField
        public val GRANULARITY: Option<KlibSnapshotGranularity> = Option("GRANULARITY", KotlinReleaseVersion(2, 5, 20))
    }
}
