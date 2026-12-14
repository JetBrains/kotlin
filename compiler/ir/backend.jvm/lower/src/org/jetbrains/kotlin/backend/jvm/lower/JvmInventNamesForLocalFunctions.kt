/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.lower.InventNamesForLocalFunctions
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.ir.hasChild
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities.LOCAL
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.name.NameUtils.sanitizeAsJavaIdentifier

@PhasePrerequisites(
    // The tailrec lowering copies the default arguments into the lowered function body.
    // If such an argument is a lambda, a new local function will appear in the lowered body, which needs a new name.
    JvmTailrecLowering::class,
)
internal class JvmInventNamesForLocalFunctions(
    val context: JvmBackendContext
) : InventNamesForLocalFunctions() {
    override val suggestUniqueNames get() = true
    override val compatibilityModeForInlinedLocalDelegatedPropertyAccessors get() = true

    private var needsLocalDeclarationsLowering = false

    override fun lower(irFile: IrFile) {
        // A code fragment may refer to local declarations transformed in another file.
        needsLocalDeclarationsLowering = context.evaluatorData != null
        super.lower(irFile)
        if (needsLocalDeclarationsLowering) {
            irFile.loweringTriggers?.add(LoweringTrigger.LOCAL_DECLARATIONS)
        }
    }

    override fun lower(irBody: IrBody, container: IrDeclaration) {
        needsLocalDeclarationsLowering = needsLocalDeclarationsLowering || irBody.hasChild {
            when (it) {
                is IrSimpleFunction -> it.visibility == LOCAL
                is IrClass -> it.visibility == LOCAL && !it.isInner
                else -> false
            }
        }
        if (needsLocalDeclarationsLowering) super.lower(irBody, container)
    }

    override fun sanitizeNameIfNeeded(name: String) = sanitizeAsJavaIdentifier(name)
}
