/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.compiler.plugin.impl

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import java.util.ServiceLoader
import kotlin.script.experimental.api.SourceCode

/**
 * The PSI support of the scripting compiler plugin, loaded with [ServiceLoader].
 */
interface ScriptPsiSupport {
    fun isPsiBacked(script: SourceCode): Boolean

    /** Returns null if the [sourceFile] is not PSI-backed. */
    fun sourceFileToScriptSource(sourceFile: KtSourceFile): SourceCode?

    /** Returns null if the [session] is not PSI-based. */
    fun convertScriptToFir(script: SourceCode, session: FirSession, diagnosticsReporter: BaseDiagnosticsCollector): FirFile?

    companion object {
        /** Null when `kotlin-scripting-compiler-psi` is not on the classpath. */
        val instance: ScriptPsiSupport? by lazy(LazyThreadSafetyMode.PUBLICATION) {
            ServiceLoader.load(ScriptPsiSupport::class.java, ScriptPsiSupport::class.java.classLoader).firstOrNull()
        }
    }
}
