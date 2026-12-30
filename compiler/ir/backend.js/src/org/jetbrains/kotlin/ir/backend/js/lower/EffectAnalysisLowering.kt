/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.lower

import org.jetbrains.kotlin.backend.common.BodyLoweringPass
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.backend.js.*
import org.jetbrains.kotlin.ir.backend.js.JsLoweredDeclarationOrigin.OBJECT_GET_INSTANCE_FUNCTION
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin.Companion.PROPERTY_BACKING_FIELD
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrVisitor
import java.util.ArrayList

class EffectAnalysisLowering(val context: JsCommonBackendContext) : BodyLoweringPass {
    override fun lower(irBody: IrBody, container: IrDeclaration) {
        if (container !is IrFunction) return
        val visitQueue = ArrayList<IrFunction>(256)
        val visitor = BodyVisitor(visitQueue)
        visitor.maybeVisit(container)
        var i = 0
        while (i < visitQueue.size) {
            val function = visitQueue[i++]
            val effects = function.effects as Effects.Lazy
            if (effects.frozen) continue
            function.accept(visitor, Visit(effects))
            effects.freeze()
        }
    }

    override fun lower(irFile: IrFile) {
        if (!context.configuration.enableEffectAnalysis) return
        if (context is JsIrBackendContext && context.incrementalCacheEnabled) return
        context.effectAnalysisFinished = false
        super.lower(irFile)
        context.effectAnalysisFinished = true
    }

    private class Visit(val effects: Effects.Lazy) {
        val function: IrFunction get() = effects.function
        fun dependOn(cell: Effects) = effects.dependOn(cell)
        fun setAtLeast(kind: EffectsKind) = effects.setAtLeast(kind)
    }

    private inner class BodyVisitor(val visitQueue: MutableList<IrFunction>) : IrVisitor<Unit, Visit>() {
        fun IrFunction.getConstructedClass(): IrClass? = when {
            this is IrConstructor -> this.constructedClass
            isEs6ConstructorReplacement -> parent as IrClass
            else -> null
        }

        inline fun Visit.dependOnNew(other: IrElement, with: (Visit) -> Unit) =
            Effects.Lazy(context, function, other).also {
                with(Visit(it))
                // this can happen if the lowering is ran multiple times over the same code.
                if (other.effects != null) throw IllegalStateException("element already has effects")
                other.effects = it
                it.freeze()
                dependOn(it)
            }

        fun maybeVisit(ownerOrFakeOverride: IrFunction): Effects {
            val owner = ownerOrFakeOverride.resolveFakeOverrideOrSelf()
            owner.effects?.let { return it }
            val effectsAnnotation = owner.getAnnotation(EffectAnalysisClassIds.annotation.asSingleFqName())
            if (effectsAnnotation != null) {
                val arg = effectsAnnotation.argumentMapping[EffectAnalysisClassIds.kindParameter]
                if (arg is IrGetEnumValue) {
                    return Effects.Exact(EffectsKind.valueOf(arg.symbol.owner.name.asString())).also { owner.effects = it }
                }
            }
            if (owner.isExternal) {
                return Effects.Exact(EffectsKind.WRITE)
            }

            // Special handling for static_init functions of objects: they do some writing to the global state, but semantically their
            // effects are the same as those of the corresponding object constructors.
            if (owner.origin == WebStaticInitializersDeclarationLowering.STATIC_CLASS_INITIALIZER) {
                val klass = owner.parentAsClass
                if (klass.isObject) {
                    return Effects.Lazy(context, owner, owner).also {
                        owner.effects = it
                        it.dependOn(maybeVisit(klass.primaryConstructor!!))
                        it.freeze()
                    }
                }
            }

            return Effects.Lazy(context, owner, owner).also {
                owner.effects = it
                visitQueue.add(owner)
            }
        }

        override fun visitElement(element: IrElement, data: Visit) {
            element.acceptChildren(this, data)
        }

        override fun visitGetValue(expression: IrGetValue, data: Visit) {
            if (expression.symbol.owner.parent != data.function) {
                // reading a non-local variable.
                data.dependOnNew(expression) { effects ->
                    effects.setAtLeast(EffectsKind.READ)
                }
            }
        }

        override fun visitGetField(expression: IrGetField, data: Visit) {
            if (expression.symbol.owner.origin == PROPERTY_BACKING_FIELD) {
                // we can ignore reads from global constants here.
                if (expression.symbol.owner.isFinal && expression.symbol.owner.parent is IrFile) {
                    return
                }
            }
            // we can ignore reads from the instance field since there is only one write (and it doesn't have any reads before it).
            if (data.function.origin == OBJECT_GET_INSTANCE_FUNCTION) {
                if (expression.symbol.owner.origin == FIELD_FOR_OBJECT_INSTANCE) {
                    return
                }
            }
            data.dependOnNew(expression) { effects ->
                effects.setAtLeast(EffectsKind.READ)
                expression.acceptChildren(this, effects)
            }
        }

        override fun visitSetField(expression: IrSetField, data: Visit) {
            // we ignore writes to the object instance field because there are never any reads before them.
            if (expression.symbol.owner.origin == FIELD_FOR_OBJECT_INSTANCE) {
                return
            }
            data.dependOnNew(expression) { effects ->
                val constructedClass = effects.function.getConstructedClass()
                if (constructedClass != null) {
                    // we ignore writes to "this" in constructors because there are never any reads before them.
                    val receiver = expression.receiver
                    if (receiver is IrGetValue) {
                        if (receiver.symbol == constructedClass.thisReceiver!!.symbol) {
                            expression.value.accept(this, effects)
                            return@dependOnNew
                        }
                        if (receiver.symbol.owner.origin == ES6_DELEGATING_CONSTRUCTOR_CALL_REPLACEMENT) {
                            expression.value.accept(this, effects)
                            return@dependOnNew
                        }
                    }
                }
                effects.setAtLeast(EffectsKind.WRITE)
                expression.acceptChildren(this, effects)
            }
        }

        override fun visitSetValue(expression: IrSetValue, data: Visit) {
            data.dependOnNew(expression) { effects ->
                if (expression.symbol.owner.parent != effects.function) {
                    // writing to non-local variable.
                    effects.setAtLeast(EffectsKind.WRITE)
                }
                expression.acceptChildren(this, effects)
            }
        }

        override fun visitThrow(expression: IrThrow, data: Visit) {
            data.dependOnNew(expression) {
                it.setAtLeast(EffectsKind.WRITE)
                expression.acceptChildren(this, it)
            }
        }

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression, data: Visit) {
            val callee = expression.symbol.owner
            // exception for Unit$getInstance, although it might not be needed.
            if (callee.origin == OBJECT_GET_INSTANCE_FUNCTION && callee.returnType.isUnit()) {
                return
            }
            data.dependOnNew(expression) { effects ->
                if (callee.isFinal) {
                    effects.dependOn(maybeVisit(callee))
                } else {
                    effects.setAtLeast(EffectsKind.WRITE)
                }
                expression.acceptChildren(this, effects)
            }
        }

        override fun visitDynamicOperatorExpression(
            expression: IrDynamicOperatorExpression,
            data: Visit,
        ) {
            if (
                expression.operator.isAssignmentOperator
                || expression.operator == IrDynamicOperator.INVOKE
                || expression.operator == IrDynamicOperator.ARRAY_ACCESS
            ) {
                data.dependOnNew(expression) {
                    if (expression.operator == IrDynamicOperator.ARRAY_ACCESS && expression.arguments.size == 1) {
                        it.setAtLeast(EffectsKind.READ)
                    } else {
                        it.setAtLeast(EffectsKind.WRITE)
                    }
                    expression.acceptChildren(this, it)
                }
            } else {
                expression.acceptChildren(this, data)
            }
        }

        val IrFunction.isFinal: Boolean
            get() {
                if (this.isStatic) return true
                if (this !is IrSimpleFunction) return true
                this.parentClassOrNull?.let {
                    if (it.modality == Modality.FINAL) return true
                }
                return this.modality == Modality.FINAL
            }
    }
}
