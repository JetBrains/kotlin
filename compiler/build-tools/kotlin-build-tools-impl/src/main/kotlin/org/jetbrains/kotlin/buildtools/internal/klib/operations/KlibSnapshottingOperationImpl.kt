/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.klib.operations

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.ProjectId
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshot
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import org.jetbrains.kotlin.buildtools.internal.*
import org.jetbrains.kotlin.buildtools.internal.klib.KlibSnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.trackers.getMetricsReporter
import org.jetbrains.kotlin.incremental.classpathDiff.ClasspathEntrySnapshotter
import org.jetbrains.kotlin.incremental.libraryDiff.klib.KlibEntrySnapshotter
import java.nio.file.Path

internal class KlibSnapshottingOperationImpl : BuildOperationImpl<KlibSnapshot>, KlibSnapshottingOperation,
    KlibSnapshottingOperation.Builder, DeepCopyable<KlibSnapshottingOperation> {

    override val options: Options
    override val klib: Path

    private constructor(other: KlibSnapshottingOperationImpl) : super(other) {
        options = other.options.deepCopy()
        klib = other.klib
    }

    constructor(klib: Path) : super() {
        this.options = Options(KlibSnapshottingOperation::class)
        this.klib = klib
        initializeOptions(this::class, options)
    }

    override fun toBuilder(): KlibSnapshottingOperation.Builder = deepCopy()

    override fun build(): KlibSnapshottingOperation = deepCopy()

    override fun deepCopy(): KlibSnapshottingOperationImpl = KlibSnapshottingOperationImpl(this)

    @UseFromImplModuleRestricted
    override fun <V> get(key: KlibSnapshottingOperation.Option<V>): V = options[key]

    @UseFromImplModuleRestricted
    override fun <V> set(key: KlibSnapshottingOperation.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        options[key] = value
    }

    override val usesApplicationEnvironment: Boolean
        get() = false

    override fun executeImpl(
        projectId: ProjectId,
        executionPolicy: ExecutionPolicy,
        logger: KotlinLogger?,
        executionContext: ExecutionContext,
    ): KlibSnapshot {
        // TODO(KT-92164): use a general or klib-specific granularity instead of the JVM one
        val granularity = when (get(GRANULARITY)) {
            KlibSnapshotGranularity.FILE_LEVEL -> ClassSnapshotGranularity.CLASS_LEVEL
            KlibSnapshotGranularity.FILE_MEMBER_LEVEL -> ClassSnapshotGranularity.CLASS_MEMBER_LEVEL
        }
        val origin = KlibEntrySnapshotter.snapshot(
            klib.toFile(),
            // TODO(KT-92164): pass klib-specific settings; the JVM-only ones are ignored for klibs
            ClasspathEntrySnapshotter.Settings(granularity, parseInlinedLocalClasses = false, expandTypeAliases = false),
            getMetricsReporter(),
        )

        return KlibSnapshotImpl(origin)
    }

    operator fun <V> get(key: Option<V>): V = options[key]

    @OptIn(UseFromImplModuleRestricted::class)
    operator fun <V> set(key: Option<V>, value: V) {
        options[key] = value
    }

    class Option<V>(id: String, default: V) : BaseOptionWithDefault<V>(id, defaultValue = default)

    companion object {
        val GRANULARITY: Option<KlibSnapshotGranularity> = Option("GRANULARITY", KlibSnapshotGranularity.FILE_MEMBER_LEVEL)
    }
}
