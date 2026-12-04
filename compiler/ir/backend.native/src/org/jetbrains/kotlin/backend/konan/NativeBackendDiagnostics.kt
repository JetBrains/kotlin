/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.diagnostics.*
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.BaseSourcelessDiagnosticRendererFactory

object NativeBackendDiagnostics : KtDiagnosticsContainer() {
    val NATIVE_BACKEND_ERROR by errorWithoutSource()
    val OBJC_EXPORT_WARNING by warningWithoutSource()
    val NATIVE_ESCAPE_ANALYSIS_WARNING by strongWarningWithoutSource()
    val NATIVE_TEST_PROCESSOR_WARNING: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by warning1<String>()
    val LLVM_WARNING by warningWithoutSource()

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = Messages

    object Messages : BaseSourcelessDiagnosticRendererFactory() {
        override val MAP: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap by KtDiagnosticFactoryToRendererMap("NativeBackendDiagnostics") { map ->
            map.put(NATIVE_BACKEND_ERROR, MESSAGE_PLACEHOLDER)
            map.put(OBJC_EXPORT_WARNING, MESSAGE_PLACEHOLDER)
            map.put(NATIVE_ESCAPE_ANALYSIS_WARNING, MESSAGE_PLACEHOLDER)
            map.put(NATIVE_TEST_PROCESSOR_WARNING, MESSAGE_PLACEHOLDER, KtDiagnosticRenderers.TO_STRING)
            map.put(LLVM_WARNING, MESSAGE_PLACEHOLDER)
        }
    }
}
