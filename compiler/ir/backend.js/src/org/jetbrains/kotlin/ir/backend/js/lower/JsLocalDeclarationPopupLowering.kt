/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.lower

import org.jetbrains.kotlin.backend.common.ScopeWithIr
import org.jetbrains.kotlin.backend.common.lower.LocalDeclarationPopupLowering
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.ir.backend.js.JsIrBackendContext
import org.jetbrains.kotlin.ir.backend.js.utils.hasDynamicSuperclass
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration

@PhasePrerequisites(JsLocalDeclarationsLowering::class)
internal class JsLocalDeclarationPopupLowering(context: JsIrBackendContext) : LocalDeclarationPopupLowering<JsIrBackendContext>(context) {
    override fun shouldPopUp(declaration: IrDeclaration, currentScope: ScopeWithIr?): Boolean {
        if (declaration is IrClass && declaration.hasDynamicSuperclass(context)) return false
        return super.shouldPopUp(declaration, currentScope)
    }
}
