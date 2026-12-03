/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.wasm.checkers.declaration

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirBasicDeclarationChecker
import org.jetbrains.kotlin.fir.analysis.diagnostics.wasm.FirWasmErrors
import org.jetbrains.kotlin.fir.analysis.wasm.checkers.isJsExportedDeclaration
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.isEffectivelyExternal
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.declarations.utils.isExtension
import org.jetbrains.kotlin.name.WebCommonStandardClassIds.Annotations.JsName

object FirWasmJsNameChecker : FirBasicDeclarationChecker(MppCheckerKind.Platform) {
    override val platformSpecificCheckerEnabledInMetadataCompilation: Boolean
        get() = true

    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirDeclaration) {
        // For expect / actual, annotations mismatch is already reported.
        // It's enough to report misuse on the actual declaration.
        if (declaration is FirMemberDeclaration && declaration.isExpect) return

        val session = context.session
        val jsName = declaration.symbol.resolvedAnnotationsWithClassIds.getAnnotationByClassId(JsName, session) ?: return
        val source = jsName.source ?: declaration.source

        if (!declaration.symbol.isEffectivelyExternal(session) && !isJsExportedDeclaration(declaration, session)) {
            reporter.reportOn(source, FirWasmErrors.JS_NAME_ON_NON_EXTERNAL_DECLARATION)
            return
        }
        // For extensions in K/Wasm, we either report that they're external / exported,
        // or they have @JsName without being external / exported.
        if (declaration is FirProperty && declaration.isExtension) return
        if (declaration is FirPropertyAccessor && declaration.propertySymbol.isExtension) return

        when (declaration) {
            is FirPropertyAccessor -> reporter.reportOn(source, FirWasmErrors.JS_NAME_ON_PROPERTY_ACCESSOR)
            is FirConstructor -> reporter.reportOn(source, FirWasmErrors.JS_NAME_ON_CONSTRUCTOR)
            else -> {}
        }
    }
}
