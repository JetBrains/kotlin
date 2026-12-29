/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.lower

import org.jetbrains.kotlin.backend.common.lower.LocalDeclarationsLowering
import org.jetbrains.kotlin.backend.common.lower.LocalDelegatedPropertiesLowering
import org.jetbrains.kotlin.backend.common.lower.SharedVariablesLowering
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.ir.backend.js.JsIrBackendContext
import org.jetbrains.kotlin.ir.backend.js.utils.hasDynamicSuperclass
import org.jetbrains.kotlin.ir.declarations.IrClass

@PhasePrerequisites(SharedVariablesLowering::class, LocalDelegatedPropertiesLowering::class)
internal class JsLocalDeclarationsLowering(override val context: JsIrBackendContext) : LocalDeclarationsLowering(context) {
    override fun shouldProcessLocalClass(declaration: IrClass): Boolean {
        if (declaration.hasDynamicSuperclass(context)) return false
        return super.shouldProcessLocalClass(declaration)
    }
}
