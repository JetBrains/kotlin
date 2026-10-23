/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.daemon

import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.abi.AbiFilters
import org.jetbrains.kotlin.buildtools.api.abi.KlibTargetId
import org.jetbrains.kotlin.buildtools.api.js.JsIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshot
import org.jetbrains.kotlin.buildtools.api.jvm.ClasspathEntrySnapshot
import org.jetbrains.kotlin.buildtools.api.jvm.JvmIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.WasmIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.abi.AbiFiltersImpl
import org.jetbrains.kotlin.buildtools.internal.abi.operations.CompareAbiTextFilesOperationImpl
import org.jetbrains.kotlin.buildtools.internal.abi.operations.DumpJvmAbiToStringOperationImpl
import org.jetbrains.kotlin.buildtools.internal.abi.operations.DumpKlibAbiToStringOperationImpl
import org.jetbrains.kotlin.buildtools.internal.jps.JvmJpsManagedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.js.JsHistoryBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.api.trackers.IcEvent
import org.jetbrains.kotlin.buildtools.internal.AccessibleClassSnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.ClasspathEntrySnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.InaccessibleClassSnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.js.operations.JsKlibCompilationOperationImpl
import org.jetbrains.kotlin.buildtools.internal.js.operations.JsLinkingOperationImpl
import org.jetbrains.kotlin.buildtools.internal.js.JsSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.JvmSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.operations.DiscoverScriptExtensionsOperationImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.operations.JvmClasspathSnapshottingOperationImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.operations.JvmCompilationOperationImpl
import org.jetbrains.kotlin.buildtools.internal.metadata.operations.KotlinMetadataKlibCompilationOperationImpl
import org.jetbrains.kotlin.buildtools.internal.wasm.WasmHistoryBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.wasm.WasmSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.daemon.common.serialization.HasSerializationHooks
import org.jetbrains.kotlin.buildtools.internal.wasm.operations.WasmKlibCompilationOperationImpl
import org.jetbrains.kotlin.buildtools.internal.wasm.operations.WasmLinkingOperationImpl

internal val btaSerializersModule: SerializersModule = SerializersModule {
    polymorphic(HasSerializationHooks::class) {
        subclass(JvmCompilationOperationImpl::class)
        subclass(JsKlibCompilationOperationImpl::class)
        subclass(WasmKlibCompilationOperationImpl::class)
        subclass(KotlinMetadataKlibCompilationOperationImpl::class)
        subclass(JsLinkingOperationImpl::class)
        subclass(WasmLinkingOperationImpl::class)
        subclass(DiscoverScriptExtensionsOperationImpl::class)
        subclass(CompareAbiTextFilesOperationImpl::class)
        subclass(DumpKlibAbiToStringOperationImpl::class)
        subclass(DumpJvmAbiToStringOperationImpl::class)
        subclass(JvmClasspathSnapshottingOperationImpl::class)
    }
    polymorphic(JvmIncrementalCompilationConfiguration::class) {
        subclass(
            JvmSnapshotBasedIncrementalCompilationConfigurationImpl::class,
            JvmSnapshotBasedIncrementalCompilationConfigurationImplSerializer
        )
        try {
            Class.forName("org.jetbrains.kotlin.buildtools.api.jps.jvm.JvmJpsManagedIncrementalCompilationConfiguration").let {
                @OptIn(DelicateBuildToolsApi::class)
                subclass(JvmJpsManagedIncrementalCompilationConfigurationImpl::class)
            }
        } catch (_: ClassNotFoundException) {
            // ignore - optional JPS module was not loaded, JPS classes will not be used
        }
    }
    polymorphic(JsIncrementalCompilationConfiguration::class) {
        subclass(
            JsHistoryBasedIncrementalCompilationConfigurationImpl::class
        )
        subclass(
            JsSnapshotBasedIncrementalCompilationConfigurationImpl::class
        )
    }
    polymorphic(WasmIncrementalCompilationConfiguration::class) {
        subclass(
            WasmHistoryBasedIncrementalCompilationConfigurationImpl::class
        )
        subclass(
            WasmSnapshotBasedIncrementalCompilationConfigurationImpl::class
        )
    }
    polymorphic(AbiFilters::class) {
        subclass(AbiFiltersImpl::class)
    }
    contextual<CompilerMessageSourceLocation>(CompilerMessageSourceLocationSerializer)
    contextual<IcEvent>(IcEventSerializer)
    contextual<CompilationResult>(CompilationResultSerializer)
    contextual<KlibTargetId>(KlibTargetIdSerializer)
    polymorphic(ClasspathEntrySnapshot::class) {
        subclass(ClasspathEntrySnapshotImpl::class, ClasspathEntrySnapshotSerializer)
    }
    polymorphic(ClassSnapshot::class) {
        subclass(AccessibleClassSnapshotImpl::class)
        subclass(InaccessibleClassSnapshotImpl::class)
    }
}
