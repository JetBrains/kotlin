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
import org.jetbrains.kotlin.buildtools.api.js.JsIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.JvmIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.WasmIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.js.JsHistoryBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.api.trackers.IcEvent
import org.jetbrains.kotlin.buildtools.internal.js.JsSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.JvmSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.operations.JvmCompilationOperationImpl
import org.jetbrains.kotlin.buildtools.internal.wasm.WasmHistoryBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.wasm.WasmSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.daemon.common.serialization.HasSerializationHooks

internal val btaSerializersModule: SerializersModule = SerializersModule {
    polymorphic(HasSerializationHooks::class) {
        subclass(JvmCompilationOperationImpl::class)
    }
    polymorphic(JvmIncrementalCompilationConfiguration::class) {
        subclass(
            JvmSnapshotBasedIncrementalCompilationConfigurationImpl::class,
            JvmSnapshotBasedIncrementalCompilationConfigurationImplSerializer
        )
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
    contextual<CompilerMessageSourceLocation>(CompilerMessageSourceLocationSerializer)
    contextual<IcEvent>(IcEventSerializer)
    contextual<CompilationResult>(CompilationResultSerializer)
}
