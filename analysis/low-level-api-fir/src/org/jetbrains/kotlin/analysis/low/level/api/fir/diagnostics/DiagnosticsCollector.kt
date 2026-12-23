/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.diagnostics

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.DiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLDiagnostic
import org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.FileStructureCache
import org.jetbrains.kotlin.psi.KtFile

internal class DiagnosticsCollector(private val fileStructureCache: FileStructureCache) {
    /**
     * Returns the diagnostics of the [element] in the [file] which contains it.
     *
     * @see org.jetbrains.kotlin.analysis.low.level.api.fir.state.LLDiagnosticProvider.diagnostics
     */
    fun diagnostics(file: KtFile, element: PsiElement, filter: DiagnosticCheckerFilter, isRecursive: Boolean): Sequence<LLDiagnostic> {
        val fileStructure = fileStructureCache.getFileStructure(file)
        return if (isRecursive) {
            fileStructure.diagnostics(element, filter)
        } else {
            fileStructure.directDiagnostics(element, filter)
        }
    }
}
