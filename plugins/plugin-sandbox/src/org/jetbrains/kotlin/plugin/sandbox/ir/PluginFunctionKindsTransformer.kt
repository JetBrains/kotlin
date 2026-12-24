/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.plugin.sandbox.ir

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.plugin.sandbox.fir.types.PluginFunctionalNames.FULL_INLINEABLE_NAME_PREFIX
import org.jetbrains.kotlin.plugin.sandbox.fir.types.PluginFunctionalNames.FULL_NOT_INLINEABLE_NAME_PREFIX
import org.jetbrains.kotlin.plugin.sandbox.fir.types.PluginFunctionalNames.INLINEABLE_NAME_PREFIX
import org.jetbrains.kotlin.plugin.sandbox.fir.types.PluginFunctionalNames.NOT_INLINEABLE_NAME_PREFIX

class PluginFunctionKindsTransformer(val pluginContext: IrPluginContext) : IrVisitorVoid() {
    companion object {
        private val INVOKE = Name.identifier("invoke")
    }

    override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
    }

    override fun visitValueParameter(declaration: IrValueParameter) {
        declaration.apply {
            type = type.update()
        }
        visitElement(declaration)
    }

    override fun visitFunction(declaration: IrFunction) {
        declaration.apply {
            returnType = returnType.update()
        }
        visitElement(declaration)
    }

    override fun visitCall(expression: IrCall) {
        updateCalleeSignature(expression.symbol.owner)
        updateReferenceInCallIfNeeded(expression)
        super.visitCall(expression)
    }

    override fun visitConstructorCall(expression: IrConstructorCall) {
        updateCalleeSignature(expression.symbol.owner)
        super.visitConstructorCall(expression)
    }

    override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
        for (index in expression.typeArguments.indices) {
            expression.typeArguments[index] = expression.typeArguments[index]?.update()
        }
        super.visitMemberAccess(expression)
    }

    override fun visitVariable(declaration: IrVariable) {
        declaration.apply {
            type = type.update()
        }
        visitElement(declaration)
    }

    override fun visitExpression(expression: IrExpression) {
        expression.apply {
            type = type.update()
        }
        visitElement(expression)
    }

    override fun visitVararg(expression: IrVararg) {
        expression.varargElementType = expression.varargElementType.update()
        super.visitVararg(expression)
    }

    /**
     * This function propagates the special function type kind for composable to function expressions like lambda expression.
     */
    override fun visitFunctionExpression(expression: IrFunctionExpression) {
        when {
            expression.type.isInlineableFunction() -> expression.function.mark(inlineable = true)
            expression.type.isNotInlineableFunction() -> expression.function.mark(inlineable = false)
        }
        super.visitFunctionExpression(expression)
    }

    /**
     * This function propagates the special function type kind for composable to function references.
     */
    override fun visitFunctionReference(expression: IrFunctionReference) {
        when {
            expression.type.isInlineableFunction() -> expression.symbol.owner.mark(inlineable = true)
            expression.type.isNotInlineableFunction() -> expression.symbol.owner.mark(inlineable = false)
        }
        super.visitFunctionReference(expression)
    }

    private fun IrType.isInlineableFunction(): Boolean = isSyntheticSandboxFunction(INLINEABLE_NAME_PREFIX)
    private fun IrType.isNotInlineableFunction(): Boolean = isSyntheticSandboxFunction(NOT_INLINEABLE_NAME_PREFIX)

    private fun IrType.isSyntheticSandboxFunction(name: String): Boolean {
        return classOrNull?.owner?.let {
            it.name.asString().startsWith(name) && it.packageFqName?.asString() == "some"
        } ?: false
    }

    private val inlineableClassId = ClassId(FqName("org.jetbrains.kotlin.plugin.sandbox"), FqName("MyInlineable"), false)
    private val notInlineableClassId = ClassId(FqName("org.jetbrains.kotlin.plugin.sandbox"), FqName("MyNotInlineable"), false)

    private val finder = pluginContext.finderForBuiltins()

    private val inlineableSymbol: IrClassSymbol
        get() = finder.findClass(inlineableClassId)!!

    private val notInlineableSymbol: IrClassSymbol
        get() = finder.findClass(notInlineableClassId)!!

    private fun IrFunction.mark(inlineable: Boolean) {
        if (!hasAnnotation(inlineableClassId)) {
            val symbol = when {
                inlineable -> inlineableSymbol
                else -> notInlineableSymbol
            }
            annotations = annotations + IrAnnotationImpl.fromSymbolOwner(
                symbol.owner.defaultType,
                symbol.constructors.single(),
            )
        }
    }

    /**
     * Updates the signature of [callee].
     *
     * A callee from another module is not a part of the visited module fragment, so its signature is left with the synthetic
     * `some.MyInlineableFunctionN` classes. The JVM descriptor of the call is computed from that signature, so without the update the
     * call refers to a method which does not exist in the dependency, while the dependency itself was compiled with the
     * `kotlin.FunctionN` signature.
     */
    private fun updateCalleeSignature(callee: IrFunction) {
        callee.returnType = callee.returnType.update()
        for (parameter in callee.parameters) {
            parameter.type = parameter.type.update()
        }
    }

    private fun updateReferenceInCallIfNeeded(call: IrCall) {
        val function = call.symbol.owner
        if (function.name != INVOKE) return
        val functionClass = function.parent as? IrClass ?: return
        val updatedClass = calculateUpdatedClass(functionClass) ?: return
        val newFunction = updatedClass.functions.firstOrNull { it.name == INVOKE } ?: return
        call.symbol = newFunction.symbol
    }

    private fun IrType.update(): IrType {
        return substitutor.remapType(this)
    }

    private val substitutor = TypeSubstitutor()

    private inner class TypeSubstitutor : BaseIrTypeRemapper() {
        override fun remapClassifier(classifier: IrClassifierSymbol): IrClassifierSymbol? {
            return calculateUpdatedClassifier(classifier)
        }

        override fun remapAnnotations(annotations: List<IrAnnotation>): List<IrAnnotation>? = null
    }

    private fun calculateUpdatedClass(irClass: IrClass): IrClass? {
        return calculateUpdatedClassifier(irClass.symbol)?.owner as? IrClass
    }

    private fun calculateUpdatedClassifier(classifier: IrClassifierSymbol): IrClassifierSymbol? {
        val irClass = classifier.owner as? IrClass ?: return null
        val fqName = irClass.fqNameWhenAvailable ?: return null
        val fqNameString = fqName.asString()
        val prefixes = listOf(FULL_INLINEABLE_NAME_PREFIX, FULL_NOT_INLINEABLE_NAME_PREFIX)

        for (prefix in prefixes) {
            if (!fqNameString.startsWith(prefix)) continue
            val number = fqNameString.removePrefix(prefix).toIntOrNull() ?: continue
            val builtinClassId = FunctionTypeKind.Function.run {
                ClassId(packageFqName, Name.identifier("$classNamePrefix$number"))
            }
            return finder.findClass(builtinClassId)
        }
        return null
    }
}
