/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common

import org.jetbrains.kotlin.backend.common.serialization.signature.PublicIdSignatureComputer
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.overrides.isEffectivelyPrivate
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.util.DumpIrTreeOptions.ReferenceRenderingStrategy
import org.jetbrains.kotlin.ir.util.KotlinMangler.IrMangler
import org.jetbrains.kotlin.ir.util.originalOfPreparedInlineFunctionCopy
import org.jetbrains.kotlin.ir.util.preparedInlineFunctionCopy
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.utils.addToStdlib.runIf

/**
 * This is a custom [ReferenceRenderingStrategy] that, for non-private and non-local declarations,
 * renders signatures instead of KT-like representation of the symbol owner. This way it allows
 * rendering meaningful information about the referenced declaration even if the symbol is unbound.
 * Which helps to make IR dumps more meaningful in certain situations (KLIB tool, some IR tests).
 */
class DumpIrReferenceRenderingAsSignatureStrategy(irMangler: IrMangler) : ReferenceRenderingStrategy.Custom {
    private val signatureComputer = PublicIdSignatureComputer(irMangler)

    override fun renderReference(symbol: IrSymbol): String? {
        val declaration = runIf(symbol.isBound) { symbol.owner as? IrDeclaration }

        if (declaration != null) {
            val isVisible = when (declaration) {
                is IrDeclarationWithVisibility -> !declaration.isEffectivelyPrivate()
                is IrEnumEntry -> !(declaration.parent as IrDeclarationWithVisibility).isEffectivelyPrivate()
                else -> false
            }
            if (!isVisible && !isPreprocessedCopyOfInlineFun(declaration)) {
                return null
            }
        }

        val signature = symbol.signature ?: declaration?.let(signatureComputer::computeSignature)
        if (signature == null || signature.isLocal)
            return null

        return signature.render()
    }

    /**
     * We preprocess inline functions into top-level private functions.
     * To keep the rendering before and after deserialization for inline functions the same, we render them always with signatures.
     */
    private fun isPreprocessedCopyOfInlineFun(declaration: IrDeclaration): Boolean {
        return declaration is IrSimpleFunction &&
                (declaration.preparedInlineFunctionCopy != null || declaration.originalOfPreparedInlineFunctionCopy != null)
    }
}
