/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.IrElementTransformerVoidWithContext
import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.common.lower.irBlockBody
import org.jetbrains.kotlin.backend.common.lower.loops.ForLoopsLowering
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.common.pop
import org.jetbrains.kotlin.backend.common.push
import org.jetbrains.kotlin.backend.jvm.*
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin.INLINE_CLASS_CONSTRUCTOR_SYNTHETIC_PARAMETER
import org.jetbrains.kotlin.backend.jvm.ir.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.codegen.state.unboxInlineClass
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.builders.declarations.addConstructor
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildConstructor
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.transformStatement
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.resolve.JVM_INLINE_ANNOTATION_FQ_NAME
import org.jetbrains.kotlin.resolve.JVM_NAME_ANNOTATION_FQ_NAME
import org.jetbrains.kotlin.utils.addToStdlib.assignFrom

/**
 * Adds new constructors, box, and unbox functions to inline classes as well as replacement
 * functions and bridges to avoid clashes between overloaded function. Changes call with
 * known types to call the replacement functions.
 *
 * We do not unfold inline class types here. Instead, the type mapper will lower inline class
 * types to the types of their underlying field.
 */
@PhasePrerequisites(
    // ForLoopsLowering may produce UInt and ULong which are inline classes.
    ForLoopsLowering::class,
    // Standard library replacements are done on the non-mangled names for UInt and ULong classes.
    JvmBuiltInsLowering::class,
    // Collection stubs may require mangling by value class rules.
    CollectionStubMethodLowering::class,
    // SAM wrappers may require mangling for fun interfaces with value class parameters
    JvmSingleAbstractMethodLowering::class,
    // When we check whether to expose a function, we expect already lowered suspend lambdas
    SuspendLambdaLowering::class,
    // Exposed no-arg generation interferes with version overloading
    JvmVersionOverloadsLowering::class,
)
internal class JvmInlineClassLowering(private val context: JvmBackendContext) : FileLoweringPass, IrElementTransformerVoidWithContext() {
    private val replacements: MemoizedInlineClassReplacements
        get() = context.inlineClassReplacements

    private val valueMap = mutableMapOf<IrValueSymbol, IrValueDeclaration>()

    private fun addBindingsFor(original: IrFunction, replacement: IrFunction) {
        for ([param, newParam] in original.parameters.zip(replacement.parameters)) {
            valueMap[param.symbol] = newParam
        }
    }

    // We may need to add a bridge method for inline class methods with static replacements. Ideally, we'd do this in BridgeLowering,
    // but unfortunately this is a special case in the old backend. The bridge method is not marked as such and does not follow the normal
    // visibility rules for bridge methods.
    private fun createBridgeDeclaration(source: IrSimpleFunction, mangledName: Name, boxedVararg: Boolean): IrSimpleFunction =
        context.irFactory.buildFun {
            updateFrom(source)
            name = mangledName
        }.apply {
            copyFunctionSignatureFrom(source)
            // Exposed functions should have no @JvmName annotation, since it does not affect them,
            // but always @JvmExposeBoxed, so users can use reflection to get all exposed functions, if they so desire.
            if (source.shouldBeExposedByAnnotationOrFlag(context) &&
                source.origin != IrDeclarationOrigin.GENERATED_INLINE_CLASS_MEMBER
            ) {
                annotations = source.annotations.withJvmExposeBoxedAnnotation(source, context).withoutJvmNameAnnotation() +
                        source.copyPropagatedJvmStaticAnnotation()
                adjustUnsignedVarargParameter(boxedVararg)
            } else {
                annotations = source.annotations
            }

            parent = source.parent
            // We need to ensure that this bridge has the same attribute owner as its static inline class replacement, since this
            // is used in [CoroutineCodegen.isStaticInlineClassReplacementDelegatingCall] to identify the bridge and avoid generating
            // a continuation class.
            copyAttributes(source)
        }

    // If a property is annotated with @JvmStatic, we generate static accessors.
    // Thus, we should expose the accessors. The easiest way to do so is to copy @JvmStatic annotation.
    private fun IrSimpleFunction.copyPropagatedJvmStaticAnnotation(): List<IrAnnotation> {
        if (!isPropertyAccessor) return emptyList()
        if (hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic)) return emptyList()
        if (!propertyIfAccessor.hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic)) return emptyList()
        return propertyIfAccessor.annotations
            .filter { it.isAnnotation(JvmStandardClassIds.Annotations.JvmStatic) }
            .map { it.deepCopyWithSymbols() }
    }

    override fun visitClassNew(declaration: IrClass): IrClass {
        // The arguments to the primary constructor are in scope in the initializers of IrFields.

        declaration.primaryConstructor?.let {
            replacements.getReplacementFunction(it)?.let { replacement -> addBindingsFor(it, replacement) }
        }

        declaration.transformDeclarationsFlat { memberDeclaration ->
            if (memberDeclaration is IrFunction) {
                withinScope(memberDeclaration) {
                    transformFunctionFlat(memberDeclaration)
                }
            } else {
                memberDeclaration.accept(this, null)
                null
            }
        }

        if (declaration.valueClassKind is IrValueClassKind.Inline) {
            handleSpecificNewClass(declaration)
        }

        // Per KEEP, @JvmExposeBoxed annotation is generated only on callables.
        //   As a result, both annotation processors and runtime reflection do not see @JvmExposeBoxed on the containers (file, class)
        //   but rather on each individual operation.
        // So, drop the annotation from classes and files.
        declaration.annotations = declaration.annotations.withoutJvmExposeBoxedAnnotation()

        return declaration
    }

    private fun handleSpecificNewClass(declaration: IrClass) {
        val irConstructor = declaration.primaryConstructor!!
        // The field getter is used by reflection and cannot be removed here unless it is internal.
        declaration.declarations.removeAll {
            it == irConstructor || (it is IrFunction && it.isInlineClassFieldGetter && !it.visibility.isPublicAPI)
        }
        buildPrimaryInlineClassConstructor(declaration, irConstructor)
        declaration.addExposedForJavaSecondaryConstructors()
        buildBoxFunction(declaration)
        buildUnboxFunction(declaration)
        buildSpecializedEqualsMethodIfNeeded(declaration)
        addJvmInlineAnnotation(declaration)
    }

    private fun addJvmInlineAnnotation(valueClass: IrClass) {
        if (valueClass.hasAnnotation(JVM_INLINE_ANNOTATION_FQ_NAME)) return
        val constructor = context.symbols.jvmInlineAnnotation.constructors.first()
        valueClass.annotations += IrAnnotationImpl.fromSymbolOwner(constructor.owner.returnType, constructor)
    }

    private fun createBridgeBody(source: IrSimpleFunction, target: IrSimpleFunction, original: IrFunction, inverted: Boolean) {
        source.body = context.createIrBuilder(source.symbol, source.startOffset, source.endOffset).run {
            irExprBody(irCall(target).apply {
                passTypeArgumentsFrom(source)
                passExposedArguments(this, source.parameters)
            })
        }
    }

    // Secondary constructors for boxed types get translated to static functions returning
    // unboxed arguments. We remove the original constructor.
    // Primary constructors' case is handled at the start of transformFunctionFlat
    private fun transformSecondaryConstructorFlat(constructor: IrConstructor, replacement: IrSimpleFunction): List<IrDeclaration> {
        replacement.parameters.forEach { it.transformChildrenVoid() }
        replacement.body = context.createIrBuilder(replacement.symbol, replacement.startOffset, replacement.endOffset).irBlockBody(
            replacement
        ) {
            val thisVar = irTemporary(irType = replacement.returnType, nameHint = "\$this")
            valueMap[constructor.constructedClass.thisReceiver!!.symbol] = thisVar

            constructor.body?.statements?.forEach { statement ->
                +statement
                    .transformStatement(object : IrElementTransformerVoid() {
                        // Don't recurse under nested class declarations
                        override fun visitClass(declaration: IrClass): IrStatement {
                            return declaration
                        }

                        // Capture the result of a delegating constructor call in a temporary variable "thisVar".
                        //
                        // Within the constructor we replace references to "this" with references to "thisVar".
                        // This is safe, since the delegating constructor call precedes all references to "this".
                        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall): IrExpression {
                            expression.transformChildrenVoid()
                            return irSet(thisVar.symbol, expression)
                        }

                        // A constructor body has type unit and may contain explicit return statements.
                        // These early returns may have side-effects however, so we still have to evaluate
                        // the return expression. Afterwards we return "thisVar".
                        // For example, the following is a valid inline class declaration.
                        //
                        //     inline class Foo(val x: String) {
                        //       constructor(y: Int) : this(y.toString()) {
                        //         if (y == 0) return throw java.lang.IllegalArgumentException()
                        //         if (y == 1) return
                        //         return Unit
                        //       }
                        //     }
                        override fun visitReturn(expression: IrReturn): IrExpression {
                            expression.transformChildrenVoid()
                            if (expression.returnTargetSymbol != constructor.symbol)
                                return expression

                            return irReturn(irBlock(expression.startOffset, expression.endOffset) {
                                +expression.value
                                +irGet(thisVar)
                            })
                        }
                    })
                    .transformStatement(this@JvmInlineClassLowering)
                    .patchDeclarationParents(replacement)
            }

            +irReturn(irGet(thisVar))
        }

        return listOf(replacement)
    }

    private fun IrMemberAccessExpression<*>.buildReplacement(original: IrMemberAccessExpression<*>) {
        copyTypeArgumentsFrom(original)
        arguments.assignFrom(original.arguments) { it?.transform(this@JvmInlineClassLowering, null) }
    }

    override fun visitFunctionAccess(expression: IrFunctionAccessExpression): IrExpression {
        val function = expression.symbol.owner
        val replacement = context.inlineClassReplacements.getReplacementFunction(function) ?: return super.visitFunctionAccess(expression)
        return when (replacement) {
            is IrConstructor -> {
                when (expression) {
                    is IrDelegatingConstructorCall ->
                        IrDelegatingConstructorCallImpl.fromSymbolOwner(
                            expression.startOffset, expression.endOffset, expression.type, replacement.symbol, expression.typeArguments.size
                        ).apply {
                            buildReplacement(expression)
                            arguments.add(IrConstImpl.constNull(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.irBuiltIns.nothingNType))
                        }
                    is IrEnumConstructorCall ->
                        IrEnumConstructorCallImpl(
                            expression.startOffset, expression.endOffset, expression.type, replacement.symbol, expression.typeArguments.size
                        ).apply {
                            buildReplacement(expression)
                            arguments.add(IrConstImpl.constNull(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.irBuiltIns.nothingNType))
                        }
                    else ->
                        IrConstructorCallImpl.fromSymbolOwner(
                            expression.startOffset, expression.endOffset, expression.type, replacement.symbol, expression.origin
                        ).apply {
                            buildReplacement(expression)
                            arguments.add(IrConstImpl.constNull(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.irBuiltIns.nothingNType))
                        }
                }
            }
            is IrSimpleFunction -> {
                IrCallImpl(
                    startOffset = expression.startOffset,
                    endOffset = expression.endOffset,
                    type = function.returnType.substitute(expression.typeSubstitutionMap),
                    symbol = replacement.symbol,
                    typeArgumentsCount = replacement.typeParameters.size,
                    origin = expression.origin,
                    superQualifierSymbol = (expression as? IrCall)?.superQualifierSymbol
                ).apply {
                    buildReplacement(expression)
                }
            }
        }
    }

    private fun unsafeCoerceFromUnboxed(argument: IrExpression, from: IrType, to: IrType): IrExpression =
        IrCallImpl.fromSymbolOwner(UNDEFINED_OFFSET, UNDEFINED_OFFSET, to, context.symbols.unsafeCoerceFromUnboxedIntrinsic).apply {
            typeArguments[0] = from
            typeArguments[1] = to
            arguments[0] = argument
        }

    private fun unsafeCoerceToUnboxed(argument: IrExpression, from: IrType, to: IrType): IrExpression {
        return IrCallImpl.fromSymbolOwner(UNDEFINED_OFFSET, UNDEFINED_OFFSET, to, context.symbols.unsafeCoerceToUnboxedIntrinsic).apply {
            val underlyingType = from.erasedUpperBound.inlineClassRepresentation?.underlyingType
            if (underlyingType?.isTypeParameter() == true) {
                typeArguments[0] = from
                typeArguments[1] = underlyingType
                arguments[0] = IrTypeOperatorCallImpl(
                    UNDEFINED_OFFSET, UNDEFINED_OFFSET, to, IrTypeOperator.IMPLICIT_CAST, underlyingType, argument
                )
            } else {
                typeArguments[0] = from
                typeArguments[1] = to
                arguments[0] = argument
            }
        }
    }

    // An unsigned vararg is itself an inline class: `vararg xs: UInt` has type `UIntArray`, which is exposed as boxed
    // `kotlin/UIntArray` and not as a JVM array, so it cannot be a Java vararg. Thus, exposed declarations with such a parameter
    // come in pairs (KT-89847): one accepts the unsigned array and is not a vararg, the other accepts `Array<UInt>` as a vararg.
    private val IrValueParameter.isUnsignedVararg: Boolean
        get() = varargElementType != null && type.isUnsignedArray()

    private val IrFunction.hasUnsignedVararg: Boolean
        get() = parameters.any { it.isUnsignedVararg }

    // Should be called right after the exposed declaration copied its signature from the original one.
    private fun IrFunction.adjustUnsignedVarargParameter(boxedVararg: Boolean) {
        for (parameter in parameters) {
            if (!parameter.isUnsignedVararg) continue
            if (boxedVararg) {
                parameter.type = context.irBuiltIns.arrayClass.typeWith(parameter.varargElementType!!)
            } else {
                parameter.varargElementType = null
            }
        }
    }

    // Passes the parameters of an exposed declaration to its target call.
    private fun IrBuilderWithScope.passExposedArguments(call: IrFunctionAccessExpression, parameters: List<IrValueParameter>) {
        val targetParameters = call.symbol.owner.parameters
        for ([index, parameter] in parameters.withIndex()) {
            call.arguments[index] = irConvertExposedArgument(parameter, targetParameters[index])
        }
    }

    // Passes the parameter of an exposed declaration to the parameter of its target, converting `Array<UInt>` to `UIntArray`.
    private fun IrBuilderWithScope.irConvertExposedArgument(parameter: IrValueParameter, targetParameter: IrValueParameter): IrExpression =
        if (parameter.type.isArray() && targetParameter.type.isUnsignedArray())
            irUnsignedArrayFromBoxedArray(irGet(parameter), targetParameter.type)
        else
            irGet(parameter)

    private fun IrBuilderWithScope.irUnsignedArrayFromBoxedArray(boxedArray: IrExpression, unsignedArrayType: IrType): IrExpression {
        val unsignedArrayClass = unsignedArrayType.classOrFail
        val conversion = this@JvmInlineClassLowering.context.symbols.unsignedArrayFromBoxedArray(unsignedArrayClass)
        val toUnsignedArray = irCall(conversion).apply { arguments[0] = boxedArray }
        return unsafeCoerceFromUnboxed(toUnsignedArray, getInlineClassUnderlyingType(unsignedArrayClass.owner), unsignedArrayType)
    }

    // There are two kinds of exposed constructors - one is for inline classes
    private fun createExposedConstructor(
        constructor: IrConstructor,
        original: IrConstructor,
        boxedVararg: Boolean,
    ): IrConstructor =
        constructor.parentAsClass.factory.buildConstructor {
            updateFrom(constructor)
            isPrimary = false
        }.apply {
            parent = constructor.parent
            copyFunctionSignatureFrom(original)
            adjustUnsignedVarargParameter(boxedVararg)
            parameters.forEach { it.defaultValue = null }
            // Only exposed declarations should be annotated with @JvmExposeBoxed in bytecode
            annotations = original.annotations.withJvmExposeBoxedAnnotation(original, context)
            body = context.createIrBuilder(this.symbol).irBlockBody(this) {
                +irDelegatingConstructorCall(constructor).apply {
                    passExposedArguments(this, parameters)
                    arguments[constructor.parameters.size - 1] = irNull()
                }
            }
        }

    // The other - of ordinary classes
    private fun createOrdinaryClassExposedConstructor(constructor: IrConstructor, boxedVararg: Boolean): IrConstructor =
        constructor.parentAsClass.factory.buildConstructor {
            updateFrom(constructor)
            isPrimary = false
        }.apply {
            parent = constructor.parent
            copyFunctionSignatureFrom(constructor)
            adjustUnsignedVarargParameter(boxedVararg)
            parameters.forEach { it.defaultValue = null }
            // Only exposed declarations should be annotated with @JvmExposeBoxed in bytecode
            annotations = constructor.annotations.withJvmExposeBoxedAnnotation(constructor, context)
            body = context.createIrBuilder(this.symbol).irBlockBody(this) {
                +irDelegatingConstructorCall(constructor).apply {
                    passExposedArguments(this, parameters)
                }
            }
        }

    private fun createExposedNoArgConstructor(constructor: IrConstructor, original: IrConstructor): IrConstructor? {
        // No-arg constructor is already generated by version overloading
        if (original.origin == IrDeclarationOrigin.VERSION_OVERLOAD_WRAPPER) return null

        // No inline class - nothing to expose
        if (original.parameters.none { it.type.isInlineClassType() }) return null

        // We generate no-arg constructor if all parameters have default value
        // Unless one of the parameters is an inline class
        // @JvmExposeBoxed bridges the gap, so, we need to generate no-arg constuctor of all parameter have default value.
        if (original.parameters.any { it.defaultValue == null }) return null

        // If there is @JvmOverloads, it covers no-arg constructor for us.
        if (original.hasAnnotation(JvmStandardClassIds.JVM_OVERLOADS_FQ_NAME)) return null

        // As well as @IntroducedAt
        if (original.parameters.all { it.annotations.hasAnnotation(StandardNames.FqNames.introducedAt) })
            return null

        return constructor.parentAsClass.factory.buildConstructor {
            updateFrom(constructor)
            isPrimary = false
        }.apply noArg@{
            parent = constructor.parent
            copyFunctionSignatureFrom(original)
            parameters = emptyList()
            // Only exposed declarations should be annotated with @JvmExposeBoxed in bytecode
            annotations = original.annotations.withoutJvmExposeBoxedAnnotation()
            body = context.createIrBuilder(this.symbol).irBlockBody(this) {
                +irDelegatingConstructorCall(constructor).apply {
                    arguments[constructor.parameters.size - 1] = irNull()
                }
            }
        }
    }

    private fun IrExpression.coerceToUnboxed() =
        unsafeCoerceToUnboxed(this, this.type, this.type.unboxInlineClass())

    // Precondition: left has an inline class type, but may not be unboxed
    private fun IrBuilderWithScope.specializeEqualsCall(left: IrExpression, right: IrExpression): IrExpression? {
        // There's already special handling for null-comparisons in the Equals intrinsic.
        if (left.isNullConst() || right.isNullConst())
            return null

        // We don't specialize calls when both arguments are boxed.
        val leftIsUnboxed = left.type.unboxInlineClass() != left.type
        val rightIsUnboxed = right.type.unboxInlineClass() != right.type
        if (!leftIsUnboxed && !rightIsUnboxed)
            return null

        // After transformation, a generic inline class field getter may produce a type parameter type
        // (e.g., Wrapper<T>.value has type T). We can't specialize equals for type parameters.
        if (left.type.classOrNull == null)
            return null

        // Precondition: left is an unboxed inline class type
        fun equals(left: IrExpression, right: IrExpression): IrExpression {
            // Unsigned types use primitive comparisons
            if (left.type.isUnsigned() && right.type.isUnsigned() && rightIsUnboxed)
                return irEquals(left.coerceToUnboxed(), right.coerceToUnboxed())

            val leftOperandClass = left.type.classOrNull!!.owner
            val equalsMethod = if (rightIsUnboxed && leftOperandClass == right.type.classOrNull!!.owner) {
                this@JvmInlineClassLowering.context.inlineClassReplacements.getSpecializedEqualsMethod(leftOperandClass, context.irBuiltIns)
            } else {
                val equals = leftOperandClass.functions.single { it.name.asString() == "equals" && it.overriddenSymbols.isNotEmpty() }
                this@JvmInlineClassLowering.context.inlineClassReplacements.getReplacementFunction(equals)!!
            }

            return irCall(equalsMethod).apply {
                arguments.assignFrom(listOf(left, right))
            }
        }

        val leftNullCheck = left.type.isNullable()
        val rightNullCheck = rightIsUnboxed && right.type.isNullable() // equals-impl has a nullable second argument
        return if (leftNullCheck || rightNullCheck) {
            irBlock {
                val leftVal = if (left is IrGetValue) left.symbol.owner else irTemporary(left)
                val rightVal = if (right is IrGetValue) right.symbol.owner else irTemporary(right)

                val equalsCall = equals(
                    if (leftNullCheck) irImplicitCast(irGet(leftVal), left.type.makeNotNull()) else irGet(leftVal),
                    if (rightNullCheck) irImplicitCast(irGet(rightVal), right.type.makeNotNull()) else irGet(rightVal)
                )

                val equalsRight = if (rightNullCheck) {
                    irIfNull(context.irBuiltIns.booleanType, irGet(rightVal), irFalse(), equalsCall)
                } else {
                    equalsCall
                }

                if (leftNullCheck) {
                    +irIfNull(context.irBuiltIns.booleanType, irGet(leftVal), irEqualsNull(irGet(rightVal)), equalsRight)
                } else {
                    +equalsRight
                }
            }
        } else {
            equals(left, right)
        }
    }

    override fun visitCall(expression: IrCall): IrExpression =
        when {
            // Getting the underlying field of an inline class merely changes the IR type,
            // since the underlying representations are the same.
            expression.symbol.owner.isInlineClassFieldGetter -> {
                val arg = expression.dispatchReceiver!!.transform(this, null)
                val from = expression.symbol.owner.dispatchReceiverParameter!!.type
                val to = context.inlineClassReplacements.getUnboxFunction(from.erasedUpperBound).returnType
                // We need direct unboxed parameter type here
                unsafeCoerceToUnboxed(arg, from, to)
            }
            // Specialize calls to equals when the left argument is a value of inline class type.
            expression.isEqEqCallOnInlineClass || expression.isEqualsMethodCallOnInlineClass -> {
                expression.transformChildrenVoid()
                context.createIrBuilder(currentScope!!.scope.scopeOwnerSymbol, expression.startOffset, expression.endOffset)
                    .specializeEqualsCall(left = expression.arguments[0]!!, right = expression.arguments[1]!!)
                    ?: expression
            }
            else ->
                super.visitCall(expression)
        }

    private val IrCall.isEqualsMethodCallOnInlineClass: Boolean
        get() {
            if (!symbol.owner.isEquals()) return false
            val receiverClass = dispatchReceiver?.type?.classOrNull?.owner
            return receiverClass?.canUseSpecializedEqMethod == true
        }

    private val IrCall.isEqEqCallOnInlineClass: Boolean
        get() {
            // Note that reference equality (x === y) is not allowed on values of inline class type,
            // so it is enough to check for eqeq.
            if (symbol != context.irBuiltIns.eqeqSymbol) return false
            val leftOperandClass = arguments[0]?.type?.classOrNull?.owner ?: return false
            return leftOperandClass.canUseSpecializedEqMethod
        }

    private val IrClass.canUseSpecializedEqMethod: Boolean
        get() {
            if (valueClassKind !is IrValueClassKind.Inline) return false
            // Before version 1.4, we cannot rely on the Result.equals-impl0 method
            return !isClassWithFqName(StandardNames.RESULT_FQ_NAME) ||
                    context.config.languageVersionSettings.apiVersion >= ApiVersion.KOTLIN_1_4
        }

    override fun visitGetField(expression: IrGetField): IrExpression {
        val field = expression.symbol.owner
        if (field.isInlineClassField) {
            val receiver = expression.receiver!!.transform(this, null)
            // If we get the field of nullable variable, we can be sure, that type is not null,
            // since we first generate null check.
            return unsafeCoerceToUnboxed(receiver, receiver.type.makeNotNull(), field.type)
        }
        return super.visitGetField(expression)
    }

    override fun visitGetValue(expression: IrGetValue): IrExpression {
        valueMap[expression.symbol]?.let {
            return IrGetValueImpl(
                expression.startOffset, expression.endOffset,
                it.type, it.symbol, expression.origin
            )
        }
        return super.visitGetValue(expression)
    }

    override fun visitSetValue(expression: IrSetValue): IrExpression {
        valueMap[expression.symbol]?.let {
            return IrSetValueImpl(
                expression.startOffset, expression.endOffset,
                it.type, it.symbol,
                expression.value.transform(this@JvmInlineClassLowering, null),
                expression.origin
            )
        }
        return super.visitSetValue(expression)
    }

    // An inline lambda has no replacement, but its slots hold the underlying values. Its bound values are captured, so they keep their names.
    override fun visitRichFunctionReference(expression: IrRichFunctionReference): IrExpression {
        replacements.encodeInlineClassIntoNames(expression.invokeFunction.parameters.drop(expression.boundValues.size))
        return super.visitRichFunctionReference(expression)
    }

    override fun visitVariable(declaration: IrVariable): IrStatement {
        // Temporaries do not go in the local variable table, so their names are left as they are.
        if (declaration.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && declaration.origin != IrDeclarationOrigin.FOR_LOOP_ITERATOR) {
            replacements.encodeInlineClassIntoName(declaration)
        }
        return super.visitVariable(declaration)
    }

    private fun buildPrimaryInlineClassConstructor(valueClass: IrClass, irConstructor: IrConstructor) {
        // Add the default primary constructor
        val primaryConstructor = valueClass.addConstructor {
            updateFrom(irConstructor)
            visibility = DescriptorVisibilities.PRIVATE
            origin = JvmLoweredDeclarationOrigin.SYNTHETIC_INLINE_CLASS_MEMBER
        }.apply {
            copyFunctionSignatureFrom(irConstructor)
            // Don't create a default argument stub for the primary constructor
            parameters.forEach { it.defaultValue = null }
            if (irConstructor.shouldBeExposedByAnnotationOrFlag(context)) {
                addValueParameter {
                    origin = INLINE_CLASS_CONSTRUCTOR_SYNTHETIC_PARAMETER
                    name = Name.identifier($$"$nonExposedMarker")
                    type = context.symbols.boxingConstructorMarkerClass.defaultType
                }
            }
            // Only exposed declarations should be annotated with @JvmExposeBoxed in bytecode
            annotations = irConstructor.annotations.withoutJvmExposeBoxedAnnotation()
            // A Valhalla value class has a strict backing field (JEP 401), which must be assigned before super().
            val fieldInitBeforeSuper = valueClass.isKotlinValhallaValueClass(context.config.languageVersionSettings)
            body = context.createIrBuilder(this.symbol).irBlockBody(this) {
                val superCall = irDelegatingConstructorCall(context.irBuiltIns.anyClass.owner.constructors.single())
                val fieldInit = irSetField(
                    irGet(valueClass.thisReceiver!!),
                    getInlineClassBackingField(valueClass),
                    irGet(this@apply.parameters[0])
                )
                if (fieldInitBeforeSuper) {
                    +fieldInit
                    +superCall
                } else {
                    +superCall
                    +fieldInit
                }
            }
        }

        // Add a static bridge method to the primary constructor. This contains
        // null-checks, default arguments, and anonymous initializers.
        val function = context.inlineClassReplacements.getReplacementFunction(irConstructor)

        require(function is IrSimpleFunction) {
            "Expected ${irConstructor.render()} to be replaced by simple function, but got ${function?.render()}"
        }

        val initBlocks = valueClass.declarations.filterIsInstance<IrAnonymousInitializer>()
            .filterNot { it.isStatic }

        function.parameters.forEach { it.transformChildrenVoid() }
        function.body = context.createIrBuilder(function.symbol).irBlockBody {
            val argument = function.parameters[0]
            val thisValue = irTemporary(unsafeCoerceFromUnboxed(irGet(argument), argument.type, function.returnType))
            valueMap[valueClass.thisReceiver!!.symbol] = thisValue
            for (initBlock in initBlocks) {
                for (stmt in initBlock.body.statements) {
                    +stmt.transformStatement(this@JvmInlineClassLowering).patchDeclarationParents(function)
                }
            }
            +irReturn(irGet(thisValue))
        }

        valueClass.declarations.removeAll(initBlocks)
        valueClass.declarations += function

        if (irConstructor.shouldBeExposedByAnnotationOrFlag(context)) {
            valueClass.addExposedForJavaConstructor(irConstructor, primaryConstructor, function)
        }
    }

    private fun IrClass.addExposedForJavaConstructor(
        irConstructor: IrConstructor,
        primaryConstructor: IrConstructor,
        function: IrSimpleFunction,
    ) {
        addConstructor {
            updateFrom(irConstructor)
            isPrimary = false
            origin = JvmLoweredDeclarationOrigin.EXPOSED_INLINE_CLASS_CONSTRUCTOR
        }.apply {
            // Don't create a default argument stub for the exposed constructor
            copyFunctionSignatureFrom(irConstructor)
            parameters.forEach { it.defaultValue = null }
            annotations = irConstructor.annotations.withJvmExposeBoxedAnnotation(irConstructor, this@JvmInlineClassLowering.context)
            body = this@JvmInlineClassLowering.context.createIrBuilder(symbol).irBlockBody(this) {
                // Call private constructor
                +irDelegatingConstructorCall(primaryConstructor).apply {
                    passTypeArgumentsFrom(primaryConstructor)
                    arguments[0] = irGet(parameters[0])
                    arguments[1] = irNull()
                }
                // Call constructor-impl to run init blocks
                +irCall(function).apply {
                    arguments[0] = irGet(parameters[0])
                    passTypeArgumentsFrom(primaryConstructor)
                }
            }
        }

        // Add no-arg constructor for usage by something like Hibernate
        val defaultValue = irConstructor.parameters.singleOrNull()?.defaultValue
        if (defaultValue != null) {
            addConstructor {
                updateFrom(irConstructor)
                isPrimary = false
                origin = JvmLoweredDeclarationOrigin.EXPOSED_INLINE_CLASS_CONSTRUCTOR
                returnType = irConstructor.returnType
            }.apply {
                copyTypeParametersFrom(irConstructor)
                annotations = irConstructor.annotations.withJvmExposeBoxedAnnotation(irConstructor, this@JvmInlineClassLowering.context)
                body = this@JvmInlineClassLowering.context.createIrBuilder(symbol).irBlockBody(this) {
                    // Delegate to exposed constructor-impl$default
                    val tmp = irUnderlyingValueFromConstructorImpl(function, primaryConstructor) {
                        arguments[0] = null
                        passTypeArgumentsFrom(primaryConstructor)
                    }
                    +irDelegatingConstructorCall(primaryConstructor).apply {
                        passTypeArgumentsFrom(primaryConstructor)
                        arguments[0] = irGet(tmp)
                        arguments[1] = irNull()
                    }
                }
            }
        }
    }

    private fun IrStatementsBuilder<*>.irUnderlyingValueFromConstructorImpl(
        constructorImpl: IrSimpleFunction,
        primaryConstructor: IrConstructor,
        configureCall: IrFunctionAccessExpression.() -> Unit,
    ): IrVariable {
        val underlyingType = primaryConstructor.parameters[0].type
        return irTemporary(
            unsafeCoerceToUnboxed(
                irCall(constructorImpl).apply(configureCall),
                constructorImpl.returnType,
                underlyingType,
            ),
            irType = underlyingType,
        )
    }

    private fun IrClass.addExposedForJavaSecondaryConstructors() {
        val primaryConstructor = primaryConstructor!!

        val exposedSecondaryConstructors = declarations.filterIsInstance<IrSimpleFunction>()
            .filter { it.origin == JvmLoweredDeclarationOrigin.STATIC_INLINE_CLASS_CONSTRUCTOR }
            .mapNotNull { ctor ->
                val constructor = ctor.originalFunctionOfStaticInlineClassReplacement as? IrConstructor ?: return@mapNotNull null
                if (constructor.isPrimary || !constructor.shouldBeExposedByAnnotationOrFlag(context)) return@mapNotNull null
                constructor to ctor
            }

        for ([constructor, replacement] in exposedSecondaryConstructors) {
            addExposedForJavaSecondaryConstructor(constructor, primaryConstructor, replacement)
            if (constructor.hasUnsignedVararg) {
                addExposedForJavaSecondaryConstructor(constructor, primaryConstructor, replacement, boxedVararg = true)
            }
        }
    }

    private fun IrClass.addExposedForJavaSecondaryConstructor(
        constructor: IrConstructor,
        primaryConstructor: IrConstructor,
        constructorImpl: IrSimpleFunction,
        boxedVararg: Boolean = false,
    ) {
        addConstructor {
            updateFrom(constructor)
            isPrimary = false
            origin = JvmLoweredDeclarationOrigin.EXPOSED_INLINE_CLASS_CONSTRUCTOR
        }.apply {
            copyFunctionSignatureFrom(constructor)
            adjustUnsignedVarargParameter(boxedVararg)
            // Don't create a default argument stub for the exposed constructor
            parameters.forEach { it.defaultValue = null }
            annotations = constructor.annotations.withJvmExposeBoxedAnnotation(constructor, this@JvmInlineClassLowering.context)
            val exposedParameters = parameters
            body = this@JvmInlineClassLowering.context.createIrBuilder(symbol).irBlockBody(this) {
                val underlying = irUnderlyingValueFromConstructorImpl(constructorImpl, primaryConstructor) {
                    passTypeArgumentsFrom(primaryConstructor)
                    passExposedArguments(this, exposedParameters)
                }
                +irDelegatingConstructorCall(primaryConstructor).apply {
                    passTypeArgumentsFrom(primaryConstructor)
                    arguments[0] = irGet(underlying)
                    if (hasNonExposedPrimaryConstructorWithMarker) {
                        arguments[1] = irNull()
                    }
                }
            }
        }
    }

    private fun List<IrAnnotation>.withoutJvmNameAnnotation(): List<IrAnnotation> =
        this.toMutableList().apply {
            removeAll {
                it.isAnnotationWithEqualFqName(JVM_NAME_ANNOTATION_FQ_NAME)
            }
        }

    private val IrClass.hasNonExposedPrimaryConstructorWithMarker: Boolean
        get() = primaryConstructor?.parameters?.lastOrNull()?.origin == INLINE_CLASS_CONSTRUCTOR_SYNTHETIC_PARAMETER

    private fun buildBoxFunction(valueClass: IrClass) {
        val function = context.inlineClassReplacements.getBoxFunction(valueClass)
        with(context.createIrBuilder(function.symbol)) {
            function.body = irExprBody(
                irCall(valueClass.primaryConstructor!!.symbol).apply {
                    passTypeArgumentsFrom(function)
                    arguments[0] = irGet(function.parameters[0])
                    if (valueClass.hasNonExposedPrimaryConstructorWithMarker) {
                        arguments[1] = irNull()
                    }
                }
            )
        }
        valueClass.declarations += function
    }

    private fun buildUnboxFunction(irClass: IrClass) {
        val function = context.inlineClassReplacements.getUnboxFunction(irClass)
        val field = getInlineClassBackingField(irClass)

        function.body = context.createIrBuilder(function.symbol).irBlockBody {
            val thisVal = irGet(function.dispatchReceiverParameter!!)
            +irReturn(irGetField(thisVal, field))
        }

        irClass.declarations += function
    }

    private fun buildSpecializedEqualsMethodIfNeeded(valueClass: IrClass) {
        val function = context.inlineClassReplacements.getSpecializedEqualsMethod(valueClass, context.irBuiltIns)
        // Return if we have already built specialized equals as static replacement of typed equals
        if (function.body != null) return
        val [left, right] = function.parameters
        val type = left.type.unboxInlineClass()

        val untypedEquals = valueClass.functions.single { it.isEquals() }

        function.body = context.createIrBuilder(valueClass.symbol).run {
            val context = this@JvmInlineClassLowering.context
            val underlyingType = getInlineClassUnderlyingType(valueClass)
            irExprBody(
                if (untypedEquals.origin == IrDeclarationOrigin.DEFINED) {
                    val boxFunction = context.inlineClassReplacements.getBoxFunction(valueClass)

                    fun irBox(expr: IrExpression) = irCall(boxFunction).apply { arguments[0] = expr }

                    irCall(untypedEquals).apply {
                        arguments[0] = irBox(unsafeCoerceToUnboxed(irGet(left), left.type, underlyingType))
                        arguments[1] = irBox(unsafeCoerceToUnboxed(irGet(right), right.type, underlyingType))
                    }
                } else {
                    val underlyingClass = underlyingType.getClass()
                    // We can't directly compare unboxed values of underlying inline class as this class can have custom equals
                    if (underlyingClass?.valueClassKind is IrValueClassKind.Inline && !underlyingType.isNullable()) {
                        val underlyingClassEq =
                            context.inlineClassReplacements.getSpecializedEqualsMethod(underlyingClass, context.irBuiltIns)
                        irCall(underlyingClassEq).apply {
                            arguments[0] = unsafeCoerceToUnboxed(irGet(left), left.type, underlyingType)
                            arguments[1] = unsafeCoerceToUnboxed(irGet(right), right.type, underlyingType)
                        }
                    } else {
                        irEquals(unsafeCoerceToUnboxed(irGet(left), left.type, type), unsafeCoerceToUnboxed(irGet(right), right.type, type))
                    }
                }
            )
        }

        valueClass.declarations += function
    }

    // The strict fields of a Valhalla value class are assigned before super(), where no branch may follow an assignment, since ASM doesn't
    // track unset strict fields in stack map frames. Unboxing a boxed inline class value checks it for null, so the field values and the
    // super constructor arguments are unboxed beforehand. An explicit cast keeps the unboxing in the temporary, which would otherwise be
    // inlined back into its use.
    private fun IrConstructor.unboxFieldValuesBeforeAssignments() {
        val statements = (body as? IrBlockBody)?.statements ?: return
        val superCallIndex = statements.indexOfFirst { it is IrDelegatingConstructorCall }
        if (superCallIndex < 0) return
        val superCall = statements[superCallIndex] as IrDelegatingConstructorCall
        val scope = Scope(symbol)
        fun IrExpression.unboxedInto(type: IrType, nameHint: String): IrVariable =
            scope.createTemporaryVariable(
                IrTypeOperatorCallImpl(startOffset, endOffset, type, IrTypeOperator.IMPLICIT_CAST, type, this), nameHint = nameHint,
            )

        val temporaries = mutableListOf<IrVariable>()
        val fieldAssignments = statements.subList(0, superCallIndex).filterIsInstance<IrSetField>()
        for (setField in fieldAssignments) {
            val value = setField.value.takeIf { it.type.isInlineClassType() } ?: continue
            val temporary = value.unboxedInto(setField.symbol.owner.type, "fieldValue")
            temporaries += temporary
            setField.value = IrGetValueImpl(value.startOffset, value.endOffset, temporary.symbol)
        }
        val parameters = superCall.symbol.owner.parameters
        for (index in superCall.arguments.indices) {
            val argument = superCall.arguments[index]?.takeIf { it.type.isInlineClassType() } ?: continue
            val temporary = argument.unboxedInto(parameters[index].type.eraseTypeParameters(), "superArgument")
            temporaries += temporary
            superCall.arguments[index] = IrGetValueImpl(argument.startOffset, argument.endOffset, temporary.symbol)
        }
        val firstAssignmentIndex = fieldAssignments.firstOrNull()?.let(statements::indexOf) ?: superCallIndex
        statements.addAll(firstAssignmentIndex, temporaries)
    }

    override fun lower(irFile: IrFile) = withinScope(irFile) {
        irFile.transformChildrenVoid()
    }

    private fun transformFunctionFlat(function: IrFunction): List<IrDeclaration>? {
        if (function is IrConstructor && function.isPrimary && function.constructedClass.valueClassKind is IrValueClassKind.Inline) {
            return null
        }

        return when (val replacement = replacements.getReplacementFunction(function)) {
            null -> {
                function.transformChildrenVoid()

                if (function is IrConstructor && function.constructedClass.modality == Modality.SEALED) {
                    // A sealed class constructor is never exposed - sealed class cannot be instantiated by itself.
                    function.annotations = function.annotations.withoutJvmExposeBoxedAnnotation()
                }

                if (function is IrConstructor && function.shouldBeExposed()) {
                    if (function.parameters.filter { it.type.isInlineClassType() }.all { it.type.isBoxedInlineClassType() }) {
                        // If all inline class types of exposed ordinary class constructor are boxed,
                        // the constructor is already exposed - no need to duplicate it.
                        // However, since it is exposed constructor, propagate @JvmExposeBoxed to it
                        function.annotations = function.annotations.withJvmExposeBoxedAnnotation(function, context)
                        if (function.constructedClass.isKotlinValhallaValueClass(context.config.languageVersionSettings)) {
                            function.unboxFieldValuesBeforeAssignments()
                        }
                        return null
                    }

                    val declarations = listOfNotNull(
                        function,
                        createOrdinaryClassExposedConstructor(function, false),
                        if (function.hasUnsignedVararg) createOrdinaryClassExposedConstructor(function, true) else null,
                    )
                    function.annotations = function.annotations.withoutJvmExposeBoxedAnnotation()
                    // The exposed constructors take boxed values, so they keep the source names
                    replacements.encodeInlineClassIntoParameterNames(function)
                    return declarations
                }

                // Non-mangled functions can override mangled functions under some conditions, e.g., a function
                // `fun f(): Nothing` can override a function `fun f(): UInt`. The former is not mangled, while
                // the latter is.
                //
                // This is a potential problem for bridge generation, where we have to ensure that the overridden
                // symbols are always up to date. Right now they might not be since we lower each file independently
                // and since deserialized declarations are not mangled at all.
                if (function is IrSimpleFunction) {
                    function.overriddenSymbols = replacements.replaceOverriddenSymbols(function)
                }
                replacements.encodeInlineClassIntoParameterNames(function)
                null
            }
            is IrConstructor -> {
                require(function is IrConstructor) {
                    "Expected ${replacement.render()} to be a replacement of constructor, but got ${function.render()}"
                }
                addBindingsFor(function, replacement)
                val declarations = transformFlattenedConstructor(function, replacement)
                declarations + if (function.shouldBeExposed()) {
                    listOfNotNull(
                        createExposedConstructor(replacement, function, false),
                        createExposedNoArgConstructor(replacement, function),
                        if (function.hasUnsignedVararg) createExposedConstructor(replacement, function, true) else null,
                    )
                } else {
                    emptyList()
                }
            }
            is IrSimpleFunction -> {
                if (function is IrSimpleFunction && function.overriddenSymbols.any { it.owner.parentAsClass.isFun }) {
                    // If fun interface methods are already mangled, do not mangle them twice.
                    val suffix = function.hashSuffix()
                    if (suffix != null && function.name.asString().endsWith(suffix)) {
                        function.transformChildrenVoid()
                        return null
                    }
                }

                addBindingsFor(function, replacement)
                when (function) {
                    is IrSimpleFunction -> transformSimpleFunctionFlat(function, replacement)
                    is IrConstructor -> transformSecondaryConstructorFlat(function, replacement)
                }
            }
        }
    }

    // Returns true if not just an annotation exists, but if it is also applicable to the constructor
    private fun IrConstructor.shouldBeExposed(): Boolean =
        shouldBeExposedByAnnotationOrFlag(context) &&
                parameters.any { it.type.isInlineClassType() } &&
                constructedClass.valueClassKind !is IrValueClassKind.Inline

    private fun transformFlattenedConstructor(function: IrConstructor, replacement: IrConstructor): List<IrDeclaration> {
        replacement.parameters.forEach {
            it.defaultValue?.patchDeclarationParents(replacement)
            it.transformChildrenVoid()
        }
        allScopes.push(createScope(replacement))
        replacement.body = function.body?.transform(this, null)?.patchDeclarationParents(replacement)
        allScopes.pop()
        return listOf(replacement)
    }

    private fun IrFunction.hashSuffix(): String? = InlineClassAbi.hashSuffix(
        this,
        context.defaultTypeMapper,
        mangleReturnTypes = true,
        useOldInlineClassMangleRules = context.config.useOldManglingSchemeForFunctionsWithInlineClassesInSignatures
    )

    private fun transformSimpleFunctionFlat(function: IrSimpleFunction, replacement: IrSimpleFunction): List<IrDeclaration> {
        replacement.parameters.forEach {
            it.defaultValue?.patchDeclarationParents(replacement)
            it.transformChildrenVoid()
        }
        allScopes.push(createScope(replacement))
        replacement.body = function.body?.transform(this, null)?.patchDeclarationParents(replacement)
        allScopes.pop()
        replacement.copyAttributes(function)

        // Don't create a wrapper for functions which are only used in an unboxed context
        if (!(function.shouldBeExposedByAnnotationOrFlag(context) && !function.isFakeOverride) &&
            (function.overriddenSymbols.isEmpty() || replacement.dispatchReceiverParameter != null || function.isStatic)
        ) {
            return listOf(replacement)
        } else if (function.shouldBeExposedByAnnotationOrFlag(context) &&
            function.acceptsNullableResultWithoutRenaming()
        ) {
            // Propagate @JvmExposeBoxed annotation
            replacement.annotations = replacement.annotations.withJvmExposeBoxedAnnotation(replacement, context)
            return listOf(replacement)
        }

        val bridgeFunction = createBridgeFunction(function, replacement, false)
        val boxedVarargBridgeFunction = if (
            function.hasUnsignedVararg && bridgeFunction.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME) &&
            !(bridgeFunction.isFakeOverride && bridgeFunction.parentAsClass.valueClassKind is IrValueClassKind.Inline)
        ) {
            createBridgeFunction(function, replacement, true).apply {
                // A new overload, which overrides nothing
                overriddenSymbols = emptyList()
            }
        } else null
        // Non-exposed counterparts should lack @JvmExposeBoxed.
        function.annotations = function.annotations.withoutJvmExposeBoxedAnnotation()

        return listOfNotNull(replacement, bridgeFunction, boxedVarargBridgeFunction)
    }

    // There is only one special case with `kotlin.Result` class - when the type is nullable.
    // If it is not nullable, there is no clash between non-exposed and exposed methods.
    // One accepts `java/lang/Object`, while the other - `kotlin/Result`.
    //
    // However, when Result is nullable, they both accept `kotlin/Result`, leading to a clash.
    private fun IrSimpleFunction.acceptsNullableResultWithoutRenaming(): Boolean {
        if (parameters.none { it.type.isKotlinResult(nullable = true) }) return false
        // Not-null `Result` does not lead to clash - see comment above.
        if (hasMangledParameters() || parameters.any { it.type.isKotlinResult(nullable = false) }) return false
        // Renaming fixes clashing issue
        return getJvmNameFromJvmExposeBoxedAnnotation() == null
    }

    private fun IrType.isKotlinResult(nullable: Boolean): Boolean {
        if (!nullable && isNullable() || nullable && !isNullable()) return false
        return upperBound.isKotlinResult()
    }

    override fun visitReturn(expression: IrReturn): IrExpression {
        val target = expression.returnTargetSymbol.owner
        if (target is IrFunction) {
            val suffix = target.hashSuffix()
            if (suffix == null || !target.name.asString().endsWith(suffix)) {
                replacements.getReplacementFunction(target)?.let { expression.returnTargetSymbol = it.symbol }
            }
        }
        return super.visitReturn(expression)
    }

    private fun visitStatementContainer(container: IrStatementContainer) {
        container.statements.transformFlat { statement ->
            if (statement is IrFunction) withinScope(statement) { transformFunctionFlat(statement) }
            else listOf(statement.transformStatement(this))
        }
    }

    override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
        visitStatementContainer(expression)
        return expression
    }

    override fun visitBlockBody(body: IrBlockBody): IrBody {
        visitStatementContainer(body)
        return body
    }

    // Anonymous initializers in inline classes are processed when building the primary constructor.
    override fun visitAnonymousInitializerNew(declaration: IrAnonymousInitializer): IrStatement =
        if ((declaration.parent as? IrClass)?.valueClassKind is IrValueClassKind.Inline && !declaration.isStatic)
            declaration
        else
            super.visitAnonymousInitializerNew(declaration)

    private fun createBridgeFunction(function: IrSimpleFunction, replacement: IrSimpleFunction, boxedVararg: Boolean): IrSimpleFunction {
        val mangledName = when {
            function.isValueClassTypedEquals -> InlineClassAbi.mangledNameFor(
                function,
                context.defaultTypeMapper,
                mangleReturnTypes = false,
                useOldInlineClassMangleRules = false
            )
            // If the original function has signature which need mangling we still need to replace it with a mangled version.
            (!function.isFakeOverride ||
                    context.cachedDeclarations.getClassFakeOverrideReplacement(function) != ClassFakeOverrideReplacement.None) &&
                    function.signatureRequiresMangling()
                -> replacement.name
            // Since we remove the corresponding property symbol from the bridge we need to resolve getter/setter
            // names at this point.
            replacement.isGetter ->
                Name.identifier(JvmAbi.getterName(replacement.correspondingPropertySymbol!!.owner.name.asString()))

            replacement.isSetter ->
                Name.identifier(JvmAbi.setterName(replacement.correspondingPropertySymbol!!.owner.name.asString()))

            else ->
                function.name
        }
        val bridgeFunction = createBridgeDeclaration(function, mangledName, boxedVararg)

        // Update the overridden symbols to point to their value class replacements
        bridgeFunction.overriddenSymbols = replacement.overriddenSymbols

        // Replace the function body with a wrapper
        if (bridgeFunction.isFakeOverride && bridgeFunction.parentAsClass.valueClassKind is IrValueClassKind.Inline) {
            // Fake overrides redirect from the replacement to the original function, which is in turn replaced during interfacePhase.
            createBridgeBody(replacement, bridgeFunction, function, true)
        } else {
            createBridgeBody(bridgeFunction, replacement, function, false)
        }
        return bridgeFunction
    }

    private fun IrSimpleFunction.signatureRequiresMangling(): Boolean {
        if (shouldBeExposedByAnnotationOrFlag(context)) return false
        return nonDispatchParameters.any { it.type.getRequiresMangling() } ||
                returnType.getRequiresMangling() ||
                suspendFunctionOriginal().returnType.isUnion
    }

    // forbid other overrides without modifying dispatcher file JvmValueClassLoweringDispatcher.kt

    override fun visitRawFunctionReference(expression: IrRawFunctionReference): IrExpression {
        if (expression.needsDummySignature) return super.visitRawFunctionReference(expression)
        val function = expression.symbol.owner

        val replacement = replacements.getReplacementFunction(function) ?: return super.visitRawFunctionReference(expression)
        expression.symbol = replacement.symbol
        return super.visitRawFunctionReference(expression)
    }
}
