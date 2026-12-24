/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.builtins.PrimitiveType
import org.jetbrains.kotlin.descriptors.Modality.ABSTRACT
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.backend.js.JsIrBackendContext
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.utils.memoryOptimizedMap

/**
 * For primitive iterator classes (like [IntIterator], [BooleanIterator], etc.), merges their `next` and `nextInt`/`nextBoolean`/etc.
 * methods, making `next` abstract and removing the specialized versions of `next`.
 *
 * Fixes overrides of the specialized `next*` methods, so they override the generic `next` method from the [Iterator] class instead.
 * Also fixes all the call sites.
 *
 * We do this because the existence of the specialized `next*` methods is needed to avoid boxing, but boxing is a non-issue for primitive
 * types in JavaScript, and this allows us to generate a bit less code.
 *
 * This also allows us to use a single function for constructing iterators over _all_ primitive array types.
 */
internal class PrimitiveIteratorLowering(context: JsIrBackendContext) : FileLoweringPass {
    private val primitiveIterators = context.symbols.primitiveIteratorsByType

    override fun lower(irFile: IrFile) {
        irFile.acceptVoid(Visitor())
    }

    private inner class Visitor : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        private val IrClass.genericNext: IrSimpleFunctionSymbol
            get() = this.getSimpleFunction("next")!!

        private fun IrSimpleFunction.isSpecializedNext(primitiveType: PrimitiveType, orGenericNext: Boolean = false): Boolean =
            primitiveIterators[parentAsClass.symbol]?.let {
                it == primitiveType && (orGenericNext && name.asString() == "next" || name.asString() == "next${primitiveType.typeName}")
            } ?: false

        private fun fixStdlibIteratorClass(klass: IrClass, primitiveType: PrimitiveType) {
            val genericNext = klass.genericNext.owner
            genericNext.body = null
            genericNext.modality = ABSTRACT

            klass.declarations.removeIf { it is IrSimpleFunction && it.isSpecializedNext(primitiveType) }
        }

        private fun IrClass.primitiveIteratorType(): Pair<IrClass, PrimitiveType>? {
            for (superClass in getAllSuperclasses()) {
                primitiveIterators[superClass.symbol]?.let {
                    return superClass to it
                }
            }
            return null
        }

        override fun visitClass(declaration: IrClass) {
            primitiveIterators[declaration.symbol]?.let {
                fixStdlibIteratorClass(declaration, it)
                return
            }

            val [iteratorClass, primitiveType] = declaration.primitiveIteratorType() ?: return super.visitClass(declaration)

            val genericNext = iteratorClass.genericNext
            for (function in declaration.functions) {
                val overriddenSpecializedNext = function
                    .allOverridden()
                    .find { it.isSpecializedNext(primitiveType, orGenericNext = true) }
                    ?.symbol
                if (overriddenSpecializedNext != null) {
                    if (overriddenSpecializedNext in function.overriddenSymbols) {
                        // Direct override
                        function.overriddenSymbols = function.overriddenSymbols.memoryOptimizedMap {
                            if (it == overriddenSpecializedNext) genericNext else it
                        }
                    }
                    function.name = genericNext.owner.name
                    declaration.declarations.removeAll {
                        it is IrSimpleFunction && it.isFakeOverride && genericNext.owner in it.allOverridden()
                    }
                    break
                }
            }

            super.visitClass(declaration)
        }

        override fun visitCall(expression: IrCall) {
            expression.dispatchReceiver?.type?.classOrNull?.owner?.primitiveIteratorType()?.let { [iteratorClass, primitiveType] ->
                val overridesNext = expression.symbol.owner.allOverridden().any {
                    it.isSpecializedNext(primitiveType, orGenericNext = true)
                }
                if (overridesNext) {
                    expression.symbol = iteratorClass.genericNext
                }
            }
            super.visitCall(expression)
        }
    }
}
