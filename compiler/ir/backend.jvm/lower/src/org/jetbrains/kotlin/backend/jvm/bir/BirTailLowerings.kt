/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.jvm.ir.isInlineFunctionCall
import org.jetbrains.kotlin.backend.jvm.ir.isInlineOnly
import org.jetbrains.kotlin.backend.jvm.ir.shouldContainSuspendMarkers
import org.jetbrains.kotlin.backend.jvm.localClassType
import org.jetbrains.kotlin.backend.jvm.enclosingMethodOverride
import org.jetbrains.kotlin.backend.jvm.functionByName
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.codegen.inline.coroutines.FOR_INLINE_SUFFIX
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.annotations.KotlinRetention
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrClassReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.util.isKFunction
import org.jetbrains.kotlin.ir.util.isKSuspendFunction
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNumber
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.expressions.OperatorConventions
import org.jetbrains.kotlin.util.OperatorNameConventions
import java.lang.annotation.ElementType
import java.util.IdentityHashMap

internal class BirAdditionalClassAnnotationLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "AdditionalClassAnnotationLowering"

    private val annotationClasses = key<BirClass> { it.kind == ClassKind.ANNOTATION_CLASS }

    private val irContext = context.irContext
    private val symbols = irContext.symbols.javaAnnotations
    private val noNewJavaAnnotationTargets =
        irContext.config.noNewJavaAnnotationTargets || !irContext.isCompilingAgainstJdk8OrLater

    override fun lower(file: BirFile) {
        session.forEach(annotationClasses) { irClass ->
            generateDocumentedAnnotation(irClass)
            generateRetentionAnnotation(irClass)
            generateTargetAnnotation(irClass)
            generateRepeatableAnnotation(irClass)
        }
    }

    private fun generateDocumentedAnnotation(irClass: BirClass) {
        if (!irClass.hasAnnotation(StandardNames.FqNames.mustBeDocumented) ||
            irClass.hasAnnotation(JvmAnnotationNames.DOCUMENTED_ANNOTATION)
        ) return

        irClass.annotations +=
            IrAnnotationImpl.fromSymbolOwner(
                UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbols.documentedConstructor.returnType, symbols.documentedConstructor.symbol, 0
            )
    }

    private fun generateRetentionAnnotation(irClass: BirClass) {
        if (irClass.hasAnnotation(JvmAnnotationNames.RETENTION_ANNOTATION)) return
        val kotlinRetentionPolicy = irClass.getAnnotationRetention()
        val javaRetentionPolicy = kotlinRetentionPolicy?.let { symbols.annotationRetentionMap[it] } ?: symbols.rpRuntime

        irClass.annotations +=
            IrAnnotationImpl.fromSymbolOwner(
                UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbols.retentionConstructor.returnType, symbols.retentionConstructor.symbol, 0
            ).apply {
                arguments[0] = IrGetEnumValueImpl(
                    UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbols.retentionPolicyEnum.defaultType, javaRetentionPolicy.symbol
                )
            }
    }

    private fun BirClass.getAnnotationRetention(): KotlinRetention? {
        val retentionArgument =
            getAnnotation(StandardNames.FqNames.retention)?.argumentMapping[StandardClassIds.Annotations.ParameterNames.retentionValue]
                    as? IrGetEnumValue ?: return null
        return KotlinRetention.valueOf(retentionArgument.symbol.owner.name.asString())
    }

    private fun generateTargetAnnotation(irClass: BirClass) {
        if (irClass.hasAnnotation(JvmAnnotationNames.TARGET_ANNOTATION)) return
        val targets = irClass.applicableTargetSet() ?: return
        val javaTargets = targets.mapNotNullTo(HashSet(), ::mapTarget).sortedBy {
            ElementType.valueOf(it.symbol.owner.name.asString())
        }

        val vararg = IrVarargImpl(
            UNDEFINED_OFFSET, UNDEFINED_OFFSET,
            type = irContext.irBuiltIns.arrayClass.typeWith(symbols.elementTypeEnum.defaultType),
            varargElementType = symbols.elementTypeEnum.defaultType
        )
        for (target in javaTargets) {
            vararg.elements.add(
                IrGetEnumValueImpl(
                    UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbols.elementTypeEnum.defaultType, target.symbol
                )
            )
        }

        irClass.annotations +=
            IrAnnotationImpl.fromSymbolOwner(
                UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbols.targetConstructor.returnType, symbols.targetConstructor.symbol, 0
            ).apply {
                arguments[0] = vararg
            }
    }

    private fun mapTarget(target: KotlinTarget): IrEnumEntry? =
        when (target) {
            KotlinTarget.TYPE_PARAMETER -> symbols.typeParameterTarget.takeUnless { noNewJavaAnnotationTargets }
            KotlinTarget.TYPE -> symbols.typeUseTarget.takeUnless { noNewJavaAnnotationTargets }
            else -> symbols.jvmTargetMap[target]
        }

    private fun generateRepeatableAnnotation(irClass: BirClass) {
        if (!irClass.hasAnnotation(StandardNames.FqNames.repeatable) ||
            irClass.hasAnnotation(JvmAnnotationNames.REPEATABLE_ANNOTATION)
        ) return

        val containerClass =
            irClass.declarations.singleOrNull {
                it is BirClass && it.name.asString() == JvmAbi.REPEATABLE_ANNOTATION_CONTAINER_NAME
            } as BirClass? ?: error("Repeatable annotation class should have a container generated: ${irClass.name}")
        val irContainerClass = context.ir(containerClass)
        val containerReference = IrClassReferenceImpl(
            UNDEFINED_OFFSET, UNDEFINED_OFFSET, irContext.irBuiltIns.kClassClass.typeWith(irContainerClass.defaultType),
            irContainerClass.symbol, irContainerClass.defaultType
        )
        irClass.annotations +=
            IrAnnotationImpl.fromSymbolOwner(
                UNDEFINED_OFFSET, UNDEFINED_OFFSET, symbols.repeatableConstructor.returnType, symbols.repeatableConstructor.symbol, 0
            ).apply {
                arguments[0] = containerReference
            }
    }

    private fun BirClass.applicableTargetSet(): Set<KotlinTarget>? {
        val targetEntry = getAnnotation(StandardNames.FqNames.target) ?: return null
        return loadAnnotationTargets(targetEntry)
    }

    private fun loadAnnotationTargets(targetEntry: IrAnnotation): Set<KotlinTarget>? {
        val valueArgument = targetEntry.argumentMapping[Name.identifier(Target::allowedTargets.name)]
                as? IrVararg ?: return null
        return valueArgument.elements.filterIsInstance<IrGetEnumValue>().mapNotNull {
            KotlinTarget.valueOrNull(it.symbol.owner.name.asString())
        }.toSet()
    }
}

internal class BirRecordEnclosingMethodsLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "RecordEnclosingMethodsLowering"

    private val jvmSymbols = context.irContext.symbols
    private val indyIntrinsic: IrElement = jvmSymbols.jvmIndyIntrinsic.owner
    private val methodHandleIntrinsic: IrElement = jvmSymbols.jvmMethodHandle.owner

    private val sites = BirIndexKey<BirExpression>(
        replaces, listOf(BirCall::class.java, BirRichFunctionReference::class.java)
    ) { it is BirRichFunctionReference || (it as BirCall).symbol.owner.sourceIr === indyIntrinsic }.also { context.keys += it }

    override fun lower(file: BirFile) {
        // The result depends on the order of the references to one function, so they are taken in the order of the tree.
        for (site in session.snapshotInTreeOrder(sites)) {
            when (site) {
                is BirCall -> {
                    val reference = lambdaMetafactoryIndyImplFunctionRefOrNull(site) ?: continue
                    val function = site.findAncestor<BirFunction>() ?: error("function call not in a method")
                    recordEnclosingMethodOverride(reference.symbol.owner, function, site)
                }
                is BirRichFunctionReference -> {
                    val function = site.findAncestor<BirFunction>() ?: error("inline lambda not in a method")
                    recordEnclosingMethodOverride(site.invokeFunction, function, site)
                }
                else -> {}
            }
        }
    }

    private fun lambdaMetafactoryIndyImplFunctionRefOrNull(call: BirCall): BirRawFunctionReference? {
        val bootstrapMethodHandle = call.arguments.getOrNull(1) as? BirCall ?: return null
        if (bootstrapMethodHandle.symbol.owner.sourceIr !== methodHandleIntrinsic) return null
        val owner = bootstrapMethodHandle.arguments.getOrNull(1) as? BirConst ?: return null
        if (owner.kind != IrConstKind.String) return null
        if (owner.value != "java/lang/invoke/LambdaMetafactory") return null
        return (call.arguments[2] as BirVararg).elements[1] as BirRawFunctionReference
    }

    private fun recordEnclosingMethodOverride(from: BirFunction, to: BirFunction, site: BirElement) {
        val irFrom = context.ir(from)
        val old = irFrom.enclosingMethodOverride
        if (old != null) {
            // A single lambda can be referenced multiple times if it is in a field initializer
            // or an anonymous initializer block and there are multiple non-delegating constructors.
            site.findAncestor<BirClass>()!!.primaryConstructor?.let {
                irFrom.enclosingMethodOverride = context.ir(it)
            }
        } else {
            irFrom.enclosingMethodOverride = context.ir(to)
        }
    }
}

internal class BirReplaceKFunctionInvokeWithFunctionInvoke(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "ReplaceKFunctionInvokeWithFunctionInvoke"

    private val invokeCalls = key<BirCall> { it.symbol.owner.name == OperatorNameConventions.INVOKE }

    override fun lower(file: BirFile) {
        session.forEach(invokeCalls) { expression ->
            val callee = expression.symbol.owner
            val parentClass = callee.parent as? BirClass ?: return@forEach
            if (!parentClass.defaultType.isKFunction() && !parentClass.defaultType.isKSuspendFunction()) {
                implicitCastKFunctionReceiverIntoFunctionIfNeeded(expression, parentClass)
                return@forEach
            }

            // The single overridden function of KFunction{n}.invoke must be Function{n}.invoke.
            expression.symbol = callee.overriddenSymbols.single()
            expression.dispatchReceiver?.let {
                val newType = expression.symbol.owner.parentAsClass.defaultType
                expression.dispatchReceiver =
                    BirTypeOperatorCallImpl(expression.startOffset, expression.endOffset, newType, IrTypeOperator.IMPLICIT_CAST, newType, it)
            }
        }
    }

    // This method suppose to cover case when we have `Function{n}.invoke` but receiver has type of `KFunction`
    private fun implicitCastKFunctionReceiverIntoFunctionIfNeeded(expression: BirCall, parentClass: BirClass) {
        val receiver = expression.dispatchReceiver
        if (receiver != null && (receiver.type.isKFunction() || receiver.type.isKSuspendFunction())) {
            val newType = parentClass.defaultType
            expression.dispatchReceiver = BirTypeOperatorCallImpl(
                expression.startOffset, expression.endOffset, newType, IrTypeOperator.IMPLICIT_CAST, newType, receiver
            )
        }
    }
}

internal class BirKotlinNothingValueExceptionLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "JvmKotlinNothingValueExceptionLowering"

    private val nothingCalls = key<BirCall> { it.type.isNothing() }

    override fun lower(file: BirFile) {
        val skipped = IdentityHashMap<BirFunction, Boolean>()
        for (call in session.toList(nothingCalls)) {
            val body = call.findAncestor<BirBody>() ?: continue
            val container = body.treeParent
            if (container is BirFunction && skipped.getOrPut(container) { !context.ir(container).shouldContainSuspendMarkers() }) continue
            // Replace call 'foo' of type 'kotlin.Nothing' with a block:
            //
            //  {
            //      [ call 'foo' with type: 'kotlin.Nothing' ]
            //      call ThrowKotlinNothingValueException(): Nothing
            //  }: Nothing
            //
            call.replaceBy {
                val builder = context.builder(call)
                builder.irBlock(resultType = context.irBuiltIns.nothingType) {
                    +call
                    +builder.irCall(context.irContext.symbols.throwKotlinNothingValueException)
                }
            }
        }
    }
}

internal class BirMakePropertyDelegateMethodsStaticLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "MakePropertyDelegateMethodsStaticLowering"

    private val delegateMethods = key<BirSimpleFunction> { it.isSyntheticDelegateMethod() }
    private val delegateMethodCalls = key<BirCall> { it.symbol.owner.isSyntheticDelegateMethod() }

    override fun lower(file: BirFile) {
        session.forEach(delegateMethods) { declaration ->
            declaration.dispatchReceiverParameter?.kind = IrParameterKind.Regular
        }
        // There should be no calls to synthetic `$delegate` methods because they aren't accessible in the source code, and we don't
        // generate any calls in the IR. Otherwise we would need to remap arguments in those calls.
        session.forEach(delegateMethodCalls) { expression ->
            error(
                "`\$delegate` method should not be called. Please either remove the call, or support remapping of dispatch receiver " +
                        "in MakePropertyDelegateMethodsStaticLowering: ${expression.symbol.owner.name}"
            )
        }
    }

    private fun BirSimpleFunction.isSyntheticDelegateMethod(): Boolean =
        origin == IrDeclarationOrigin.PROPERTY_DELEGATE && name.asString().endsWith(JvmAbi.DELEGATED_PROPERTY_NAME_SUFFIX)
}

internal class BirReplaceNumberToCharCallSitesLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "ReplaceNumberToCharCallSitesLowering"

    private val toCharCalls = key<BirCall> { it.symbol.owner.name == OperatorConventions.CHAR }

    override fun lower(file: BirFile) {
        val irBuiltIns = context.irBuiltIns
        session.forEach(toCharCalls) { expression ->
            val callee = context.ir(expression.symbol.owner)
            val declaration = callee.resolveFakeOverride() ?: callee
            val declaringClassType = declaration.dispatchReceiverParameter?.type ?: return@forEach
            if (!declaringClassType.isNumber()) return@forEach

            val dispatchReceiver = expression.dispatchReceiver ?: return@forEach
            val toInt = BirCallImpl(
                dispatchReceiver.startOffset, dispatchReceiver.endOffset,
                irBuiltIns.intType, context.bir(irBuiltIns.numberClass.functionByName(OperatorNameConventions.TO_INT.asString())),
                typeArgumentsCount = 0,
            )
            toInt.dispatchReceiver = dispatchReceiver
            expression.dispatchReceiver = toInt
            expression.symbol = context.bir(irBuiltIns.intClass.functionByName(OperatorNameConventions.TO_CHAR.asString()))
        }
    }
}

internal class BirRenameFieldsLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "RenameFieldsLowering"

    private val classes = key<BirClass>()

    override fun lower(file: BirFile) {
        session.forEach(classes) { irClass ->
            val fields = irClass.fields.toMutableList()
            if (fields.size < 2) return@forEach
            fields.sortBy {
                when {
                    // We never rename public ABI fields (public and protected visibility) since they are accessible from Java
                    // even in cases when Kotlin code would prefer an accessor. (And in some cases, such as enum entries and const
                    // fields, Kotlin references the fields directly too.) Therefore we consider such fields first, in order to make
                    // sure it'll claim its original name. There can be multiple such fields, in which case they will cause a platform
                    // declaration clash if they map to the same JVM type - nothing we can do about that.
                    it.visibility.isPublicAPI -> 0
                    // If there are non-public non-static and static (moved from companion) fields with the same name, we try to make
                    // static properties retain their original names first, since this is what the old JVM backend did. However this
                    // can easily be changed without any major binary compatibility consequences (ignoring Java reflection).
                    it.isStatic -> 1
                    else -> 2
                }
            }

            val count = hashMapOf<Name, Int>()
            for (field in fields) {
                val oldName = field.name
                val index = count[oldName] ?: 0
                if (index != 0 && !field.visibility.isPublicAPI) {
                    field.name = Name.identifier("$oldName$$index")
                }
                count[oldName] = index + 1
            }
        }
    }
}

internal class BirFakeLocalVariablesForBytecodeInlinerLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "FakeLocalVariablesForBytecodeInlinerLowering"

    private val irContext = context.irContext

    private val inlineFunctions = key<BirFunction> { it.isInline }

    private val inlineCalls = BirIndexKey<BirFunctionAccessExpression>(
        replaces,
        listOf(
            BirCall::class.java, BirConstructorCall::class.java,
            BirDelegatingConstructorCall::class.java, BirEnumConstructorCall::class.java,
        ),
    ) { it.symbol.owner.isInlineFunctionCall() }.also { context.keys += it }

    private fun BirFunction.isInlineFunctionCall(): Boolean =
        (!irContext.config.isInlineDisabled || typeParameters.any { it.isReified }) && (isInline || this is BirConstructor)

    override fun lower(file: BirFile) {
        session.forEach(inlineCalls) { expression ->
            val function = expression.symbol.owner
            if (!context.ir(function).isInlineFunctionCall(irContext)) return@forEach
            for (index in function.parameters.indices) {
                val lambda = expression.arguments[index]?.unwrapRichInlineLambda() ?: continue
                lambda.invokeFunction.addFakeLocalVariableForLambda(lambda, function)
            }
        }
        session.forEach(inlineFunctions) { declaration ->
            // A callable reference to an inline function passed as an inline lambda is inline itself, but it only gets a lambda marker.
            if (!declaration.origin.isSynthetic && declaration.origin != IrDeclarationOrigin.INLINE_LAMBDA &&
                declaration.body != null && !context.ir(declaration).isInlineOnly()
            ) {
                val currentFunctionName = irContext.defaultMethodSignatureMapper.mapFunctionName(context.ir(declaration))
                declaration.addFakeLocalVariable("${JvmAbi.LOCAL_VARIABLE_NAME_PREFIX_INLINE_FUNCTION}$currentFunctionName")
            }
        }
    }

    private fun BirStatement.unwrapRichInlineLambda(): BirRichFunctionReference? = when (this) {
        is BirBlock -> statements.lastOrNull()?.unwrapRichInlineLambda()
        is BirRichFunctionReference -> takeIf { it.origin == IrStatementOrigin.INLINE_LAMBDA }
        else -> null
    }

    private fun BirFunction.addFakeLocalVariableForLambda(argument: BirRichFunctionReference, callee: BirFunction) {
        val argumentToFunctionName = irContext.defaultMethodSignatureMapper.mapFunctionName(context.ir(callee))
        val lambdaReferenceName = argument.sourceIr!!.localClassType!!.internalName.substringAfterLast("/")
        addFakeLocalVariable("${JvmAbi.LOCAL_VARIABLE_NAME_PREFIX_INLINE_ARGUMENT}-$argumentToFunctionName-$lambdaReferenceName")
    }

    private fun BirFunction.addFakeLocalVariable(name: String) {
        val function = this
        val builder = context.builder(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
        val newBody = BirBlockBodyImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
        // Create temporary variable, but make sure it's origin is `DEFINED` so that
        // it will materialize in the code.
        // Also, do not forget to remove $$forInline suffix, otherwise, IDE will not be able to navigate to inline function.
        newBody.statements.add(
            builder.createTemporaryVariable(
                builder.irInt(0), name.removeSuffix(FOR_INLINE_SUFFIX), origin = IrDeclarationOrigin.DEFINED, inventUniqueName = false
            )
        )
        when (val oldBody = body) {
            is BirExpressionBody ->
                newBody.statements.add(
                    BirReturnImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.irBuiltIns.nothingType, function.symbol, oldBody.expression)
                )
            is BirBlockBody -> newBody.statements.addAll(oldBody.statements.toList())
            else -> error("Unexpected body of ${function.name}")
        }
        body = newBody
    }
}
