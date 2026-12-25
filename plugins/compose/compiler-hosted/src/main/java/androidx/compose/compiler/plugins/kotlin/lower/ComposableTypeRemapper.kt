/*
 * Copyright 2020 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(UnsafeDuringIrConstructionAPI::class)

package androidx.compose.compiler.plugins.kotlin.lower

import androidx.compose.compiler.plugins.kotlin.ComposeClassIds
import androidx.compose.compiler.plugins.kotlin.hasComposableAnnotation
import androidx.compose.compiler.plugins.kotlin.isComposableAnnotation
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrTypeTransformerVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.memoryOptimizedMap

internal fun IrFunction.needsComposableRemapping(): Boolean {
    if (returnType.containsComposableAnnotation()) {
        return true
    }

    for (param in parameters) {
        if (param.type.containsComposableAnnotation()) return true
    }
    return false
}

internal fun IrType?.containsComposableAnnotation(): Boolean {
    if (this == null) return false
    if (hasComposableAnnotation()) return true

    return when (this) {
        is IrSimpleType -> arguments.any { it.typeOrNull.containsComposableAnnotation() }
        else -> false
    }
}

internal class ComposableTypeTransformer(
    private val context: IrPluginContext,
    private val typeRemapper: ComposableTypeRemapper,
) : IrElementTransformerVoid() {
    private val externalTransformedDecls = mutableSetOf<IrDeclaration>()

    private fun visitFunctionIfExternal(function: IrFunction): IrFunction {
        if (function.isExternalFunction() && function.needsComposableRemapping()) {
            return function.transform(this, null) as IrFunction
        }
        return function
    }

    override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement {
        declaration.remapOverriddenFunctionTypes()
        return super.visitSimpleFunction(declaration)
    }

    private fun IrSimpleFunction.remapOverriddenFunctionTypes() {
        overriddenSymbols.forEach { symbol ->
            if (!symbol.isBound) {
                // symbol will be remapped by deep copy on later iteration
                return@forEach
            }
            val overriddenFn = symbol.owner
            visitFunctionIfExternal(overriddenFn)
            // traverse recursively to ensure that base function is transformed correctly
            overriddenFn.remapOverriddenFunctionTypes()
        }
    }

    override fun visitFile(declaration: IrFile): IrFile {
        includeFileNameInExceptionTrace(declaration) {
            return super.visitFile(declaration)
        }
    }

    override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
        val ownerFn = expression.symbol.owner
        // If we are calling an external constructor, we want to "remap" the types of its signature
        // as well, since if it they are @Composable it will have its unmodified signature. These
        // types won't be traversed by default by the DeepCopyIrTreeWithSymbols so we have to
        // do it ourself here.
        visitFunctionIfExternal(ownerFn)
        return super.visitConstructorCall(expression)
    }

    override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
        expression.typeOperand = typeRemapper.remapType(expression.typeOperand)

        if (expression.operator != IrTypeOperator.SAM_CONVERSION) {
            return super.visitTypeOperator(expression)
        }

        /*
         * SAM_CONVERSION types from IR stubs are not remapped normally, as the fun interface is
         * technically not a function type. This part goes over types involved in SAM_CONVERSION and
         * ensures that parameter/return types of IR stubs are remapped correctly.
         * Classes extending fun interfaces with composable types will be processed by visitFunction
         * above as normal.
         */
        val type = expression.typeOperand
        val clsSymbol = type.classOrNull ?: return super.visitTypeOperator(expression)

        // Unbound symbols indicate they are in the current module and have not been
        // processed by copier yet.
        if (
            clsSymbol.isBound &&
            clsSymbol.owner.origin == IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB &&
            // Only process fun interfaces with @Composable types
            clsSymbol.owner.isFun
        ) {
            clsSymbol.functions.forEach {
                visitFunctionIfExternal(it.owner)
            }
        }

        return super.visitTypeOperator(expression)
    }

    override fun visitDelegatingConstructorCall(
        expression: IrDelegatingConstructorCall,
    ): IrExpression {
        val owner = expression.symbol.owner
        // If we are calling an external constructor, we want to "remap" the types of its signature
        // as well, since if they are @Composable it will have its unmodified signature. These
        // types won't be traversed by default by the DeepCopyIrTreeWithSymbols so we have to
        // do it ourselves here.
        visitFunctionIfExternal(owner)
        return super.visitDelegatingConstructorCall(expression)
    }

    override fun visitCall(expression: IrCall): IrExpression {
        val ownerFn = expression.symbol.owner
        val containingClass = ownerFn.parentClassOrNull

        // Any virtual calls on composable functions we want to make sure we update the call to
        // the right function base class (of n+1 arity). The most often virtual call to make on
        // a function instance is `invoke`, which we *already* do in the ComposeParamTransformer.
        // There are others that can happen though as well, such as `equals` and `hashCode`. In this
        // case, we want to update those calls as well.
        if (
            containingClass != null &&
            containingClass.isComposableFunction()
        ) {
            val newFn = containingClass.matchingFunctionNForComposable(
                context,
                ownerFn,
                isKFunction = containingClass.defaultType.isKComposableFunction()
            )
            return super.visitCall(
                IrCallImpl(
                    startOffset = expression.startOffset,
                    endOffset = expression.endOffset,
                    type = expression.type,
                    symbol = newFn.symbol,
                    typeArgumentsCount = newFn.typeParameters.size,
                    origin = expression.origin,
                    superQualifierSymbol = expression.superQualifierSymbol,
                ).apply {
                    copyTypeAndValueArgumentsFrom(expression)
                    // pad new expression to ensure changed parameter slots are present
                    while (arguments.size < newFn.parameters.size) {
                        arguments.add(null)
                    }
                }
            )
        }

        // If we are calling an external function, we want to "remap" the types of its signature
        // as well, since if it is @Composable it will have its unmodified signature. These
        // functions won't be traversed by default by the DeepCopyIrTreeWithSymbols so we have to
        // do it ourself here.
        //
        // When an external declaration for a property getter/setter is transformed, we need to
        // also transform the corresponding property so that we maintain the relationship
        // `getterFun.correspondingPropertySymbol.owner.getter == getterFun`. If we do not
        // maintain this relationship inline class getters will be incorrectly compiled.
        if (
            ownerFn.isExternalFunction() &&
            ownerFn.correspondingPropertySymbol != null
        ) {
            val property = ownerFn.correspondingPropertySymbol!!.owner
            property.transform(this, null)
        }

        visitFunctionIfExternal(ownerFn)

        return super.visitCall(expression)
    }

    override fun visitClass(declaration: IrClass): IrStatement {
        declaration.superTypes = declaration.superTypes.memoryOptimizedMap { it.remapType() }
        if (declaration.valueClassKind != IrValueClassKind.NonValue) {
            declaration.valueClassKind = declaration.valueClassKind.mapUnderlyingType { it.remapType() as IrSimpleType }
        }
        return super.visitClass(declaration)
    }

    override fun visitValueParameter(declaration: IrValueParameter): IrStatement {
        declaration.type = declaration.type.remapType()
        declaration.varargElementType = declaration.varargElementType?.remapType()
        return super.visitValueParameter(declaration)
    }

    override fun visitTypeParameter(declaration: IrTypeParameter): IrStatement {
        declaration.superTypes = declaration.superTypes.memoryOptimizedMap { it.remapType() }
        return super.visitTypeParameter(declaration)
    }

    override fun visitVariable(declaration: IrVariable): IrStatement {
        declaration.type = declaration.type.remapType()
        return super.visitVariable(declaration)
    }

    override fun visitFunction(declaration: IrFunction): IrStatement {
        val isExternalFunctionThatNeedsRemapping = declaration.isExternalFunction() && declaration.needsComposableRemapping()
        if (!isExternalFunctionThatNeedsRemapping || externalTransformedDecls.add(declaration)) {
            declaration.returnType = declaration.returnType.remapType()
            return super.visitFunction(declaration)
        } else {
            return declaration
        }
    }

    override fun visitField(declaration: IrField): IrStatement {
        // with @JvmField the backend reads an external field directly instead of its getter, so
        // the field needs the same once-only guard as external functions (KT-91591)
        if (declaration.getPackageFragment() is IrExternalPackageFragment && !externalTransformedDecls.add(declaration)) {
            return declaration
        }
        declaration.type = declaration.type.remapType()
        return super.visitField(declaration)
    }

    override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty): IrStatement {
        declaration.type = declaration.type.remapType()
        return super.visitLocalDelegatedProperty(declaration)
    }

    override fun visitTypeAlias(declaration: IrTypeAlias): IrStatement {
        declaration.expandedType = declaration.expandedType.remapType()
        return super.visitTypeAlias(declaration)
    }

    override fun visitExpression(expression: IrExpression): IrExpression {
        expression.type = expression.type.remapType()
        return super.visitExpression(expression)
    }

    override fun visitMemberAccess(expression: IrMemberAccessExpression<*>): IrExpression {
        expression.typeArguments.replaceAll { it?.remapType() }

        val owner = expression.symbol.owner
        if (owner is IrFunction) {
            visitFunctionIfExternal(owner)
        }

        return super.visitMemberAccess(expression)
    }

    override fun visitVararg(expression: IrVararg): IrExpression {
        expression.varargElementType = expression.varargElementType.remapType()
        return super.visitVararg(expression)
    }

    override fun visitClassReference(expression: IrClassReference): IrExpression {
        expression.classType = expression.classType.remapType()
        return super.visitClassReference(expression)
    }

    override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
        expression.symbol = remapLambdaInvoke(expression.symbol)
        expression.reflectionTarget = expression.reflectionTarget?.let(::remapLambdaInvoke)
        return super.visitFunctionReference(expression)
    }

    override fun visitRichFunctionReference(expression: IrRichFunctionReference): IrExpression {
        expression.overriddenFunctionSymbol = remapLambdaInvoke(expression.overriddenFunctionSymbol) as IrSimpleFunctionSymbol
        expression.reflectionTargetSymbol = expression.reflectionTargetSymbol?.let(::remapLambdaInvoke)
        return super.visitRichFunctionReference(expression)
    }

    private fun remapLambdaInvoke(targetSymbol: IrFunctionSymbol): IrFunctionSymbol {
        val containingClass = targetSymbol.owner.parentClassOrNull
        val ownerFn = targetSymbol.owner
        return if (
            ownerFn is IrSimpleFunction && ownerFn.isComposableFunctionInvoke()
        ) {
            containingClass!!.matchingFunctionNForComposable(
                context,
                ownerFn,
                isKFunction = containingClass.defaultType.isKComposableFunction()
            ).symbol
        } else if (ownerFn.needsComposableRemapping()) {
            val newFn = visitFunctionIfExternal(ownerFn)
            newFn.symbol
        } else {
            targetSymbol
        }
    }

    private fun IrSimpleFunction.isComposableFunctionInvoke(containingClass: IrClass? = symbol.owner.parentClassOrNull) =
        containingClass != null &&
                containingClass.isComposableFunction() &&
                symbol.owner.isLambdaInvoke()

    private fun IrClass.isComposableFunction(): Boolean =
        defaultType.run { isSyntheticComposableFunction() || isKComposableFunction() }

    private fun IrType.remapType() = typeRemapper.remapType(this)
}

class ComposableTypeRemapper(
    private val context: IrPluginContext,
    private val composerType: IrType,
) : TypeRemapper {
    private val composableAnnotationSymbol = context.finderForBuiltins().findClass(ComposeClassIds.Composable)!!

    override fun enterScope(irTypeParametersContainer: IrTypeParametersContainer) {}

    override fun leaveScope() {}

    private fun IrType.isFunction(): Boolean {
        val cls = classOrNull ?: return false
        val name = cls.owner.name.asString()
        if (!name.startsWith("Function")) return false
        val packageFqName = cls.owner.packageFqName
        return packageFqName == StandardNames.BUILT_INS_PACKAGE_FQ_NAME ||
                packageFqName == KotlinFunctionsBuiltInsPackageFqName
    }

    private fun IrType.isComposableFunction(): Boolean =
        isSyntheticComposableFunction() ||
                isKComposableFunction() ||
                (isFunction() && hasComposableAnnotation())

    override fun remapType(type: IrType): IrType {
        if (type !is IrSimpleType) return type
        if (!type.isComposableFunction()) {
            if (type.hasComposableTypeArgument()) {
                return underlyingRemapType(type)
            }
            return type
        }

        val oldIrArguments = type.arguments
        val realParams = oldIrArguments.size - 1
        var extraArgs = listOf(
            // composer param
            makeTypeProjection(
                composerType,
                Variance.INVARIANT
            )
        )
        val changedParams = changedParamCount(realParams, 1)
        extraArgs = extraArgs + (0 until changedParams).map {
            makeTypeProjection(context.irBuiltIns.intType, Variance.INVARIANT)
        }
        val newIrArguments =
            oldIrArguments.subList(0, oldIrArguments.size - 1) +
                    extraArgs +
                    oldIrArguments.last()

        val newArgSize = oldIrArguments.size - 1 + extraArgs.size
        val functionCls = if (!type.isKComposableFunction()) {
            context.irBuiltIns.functionN(newArgSize)
        } else {
            context.irBuiltIns.kFunctionN(newArgSize)
        }

        val annotations: List<IrAnnotation> =
            // add @Composable annotation for ComposableFunction instances (like lambdas) without annotation
            if (type.isComposableFunction() && !type.annotations.any { it.isComposableAnnotation() }) {
                val annot: IrAnnotation = IrAnnotationImpl.fromSymbolOwner(
                    composableAnnotationSymbol.owner.defaultType,
                    composableAnnotationSymbol.constructors.single(),
                )
                type.annotations + annot
            } else {
                type.annotations
            }

        return IrSimpleTypeImpl(
            functionCls.symbol,
            type.nullability,
            newIrArguments.map { remapTypeArgument(it) },
            annotations
        )
    }

    private fun underlyingRemapType(type: IrSimpleType): IrType {
        return IrSimpleTypeImpl(
            type.classifier,
            type.nullability,
            type.arguments.map { remapTypeArgument(it) },
            type.annotations
        )
    }

    private fun remapTypeArgument(typeArgument: IrTypeArgument): IrTypeArgument =
        if (typeArgument is IrTypeProjection)
            makeTypeProjection(this.remapType(typeArgument.type), typeArgument.variance)
        else
            typeArgument

    private fun IrType.hasComposableType(): Boolean {
        return isComposableFunction() || hasComposableTypeArgument()
    }

    private fun IrType.hasComposableTypeArgument(): Boolean {
        when {
            this is IrSimpleType -> {
                return arguments.any {
                    it.typeOrNull?.hasComposableType() == true
                }
            }
        }
        return false
    }
}

private val KotlinFunctionsBuiltInsPackageFqName = StandardNames.BUILT_INS_PACKAGE_FQ_NAME
    .child(Name.identifier("jvm"))
    .child(Name.identifier("functions"))

class ComposableAnnotationRemover : ModuleLoweringPass {
    override fun lower(irModule: IrModuleFragment) {
        irModule.acceptVoid(object : IrTypeTransformerVoid() {
            override fun <Type : IrType?> transformTypeRecursively(container: IrElement, type: Type): Type {
                @Suppress("UNCHECKED_CAST")
                return type?.let { Remapper.remapType(it) } as Type
            }

            private fun stripSignature(fn: IrFunction) {
                fn.returnType = Remapper.remapType(fn.returnType)
                fn.parameters.forEach { p ->
                    p.type = Remapper.remapType(p.type)
                    p.varargElementType = p.varargElementType?.let { Remapper.remapType(it) }
                }
                fn.typeParameters.forEach { tp ->
                    tp.superTypes = tp.superTypes.memoryOptimizedMap { Remapper.remapType(it) }
                }
            }

            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                (expression.symbol.takeIf { it.isBound }?.owner as? IrFunction)?.let(::stripSignature)
                super.visitMemberAccess(expression)
            }

            override fun visitFunctionReference(expression: IrFunctionReference) {
                expression.reflectionTarget?.takeIf { it.isBound }?.owner?.let(::stripSignature)
                super.visitFunctionReference(expression)
            }

            override fun visitRichFunctionReference(expression: IrRichFunctionReference) {
                expression.overriddenFunctionSymbol.takeIf { it.isBound }?.owner?.let(::stripSignature)
                super.visitRichFunctionReference(expression)
            }

            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                declaration.overriddenSymbols.forEach { sym ->
                    if (sym.isBound) stripSignature(sym.owner)
                }
                super.visitSimpleFunction(declaration)
            }

            override fun visitPropertyReference(expression: IrPropertyReference) {
                expression.getter?.takeIf { it.isBound }?.owner?.let(::stripSignature)
                expression.setter?.takeIf { it.isBound }?.owner?.let(::stripSignature)
                super.visitPropertyReference(expression)
            }

            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                if (expression.operator == IrTypeOperator.SAM_CONVERSION) {
                    val clsSymbol = expression.typeOperand.classOrNull
                    if (clsSymbol != null && clsSymbol.isBound && clsSymbol.owner.isFun) {
                        clsSymbol.functions.forEach { stripSignature(it.owner) }
                    }
                }
                super.visitTypeOperator(expression)
            }
        })
    }


    private object Remapper : TypeRemapper {
        override fun enterScope(irTypeParametersContainer: IrTypeParametersContainer) {}
        override fun leaveScope() {}

        override fun remapType(type: IrType): IrType {
            if (type !is IrSimpleType) return type
            if (!type.containsComposableAnnotation()) return type
            return IrSimpleTypeImpl(
                type.classifier,
                type.nullability,
                type.arguments.memoryOptimizedMap { arg ->
                    if (arg is IrTypeProjection)
                        makeTypeProjection(remapType(arg.type), arg.variance)
                    else arg
                },
                type.annotations.filterNot { it.isComposableAnnotation() },
            )
        }
    }
}
