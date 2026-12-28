/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.compiler.plugin.impl

import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.syntax.parseTreeKind
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.scripting.resolve.KtFileScriptSource
import org.jetbrains.kotlin.scripting.resolve.VirtualFileScriptSource
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import kotlin.script.experimental.api.SourceCode

class ScriptPsiSupportImpl : ScriptPsiSupport {
    override fun isPsiBacked(script: SourceCode): Boolean = script is KtFileScriptSource

    override fun sourceFileToScriptSource(sourceFile: KtSourceFile): SourceCode? {
        if (sourceFile !is KtPsiSourceFile) return null
        val originalFile = sourceFile.psiFile.originalFile
        return (originalFile as? KtFile)?.let(::KtFileScriptSource) ?: VirtualFileScriptSource(originalFile.virtualFile)
    }

    override fun convertScriptToFir(script: SourceCode, session: FirSession, diagnosticsReporter: BaseDiagnosticsCollector): FirFile? =
        if (session.parseTreeKind is PsiParseTreeKind) script.convertToFirViaPsi(session, diagnosticsReporter) else null
}
