/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.common.lower.SpecialBridgeMethods
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.JvmLoweredStatementOrigin
import org.jetbrains.kotlin.backend.jvm.ir.hasPlatformDependent
import org.jetbrains.kotlin.backend.jvm.ir.isJvmInterface
import org.jetbrains.kotlin.backend.jvm.lower.isCollectionSubClass
import org.jetbrains.kotlin.backend.jvm.lower.isGenericToArray
import org.jetbrains.kotlin.backend.jvm.lower.isNonGenericToArray
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isClass
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.types.Variance
import java.util.IdentityHashMap

/**
 * The IR lowering passes an assertion scope down the tree to every expression. Here only the `IMPLICIT_NOTNULL` operators
 * are taken from the index, and the scope of each one is found by going up to the element that sets it.
 */
internal class BirArgumentNullabilityAssertionsLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "JvmArgumentNullabilityAssertionsLowering"

    private val implicitNotNulls = key<BirTypeOperatorCall> { it.operator == IrTypeOperator.IMPLICIT_NOTNULL }

    private val config = context.irContext.config
    private val isWithUnifiedNullChecks = config.unifiedNullChecks
    private val isCallAssertionsDisabled = config.isCallAssertionsDisabled
    private val isReceiverAssertionsDisabled = config.isReceiverAssertionsDisabled
    private val specialBridgeMethods = SpecialBridgeMethods(context.irContext)

    override fun lower(file: BirFile) {
        val candidates = session.toList(implicitNotNulls)
        if (candidates.isEmpty()) return
        // The scopes are those of the tree before any assertion is dropped.
        val dropped = candidates.filter { isCallAssertionsDisabled || isAssertionScopeDisabled(it) }
        for (expression in dropped) {
            expression.replaceWith(expression.argument)
        }
    }

    /**
     * The scope the IR lowering passes to [element]. A declaration resets it to enabled, a member access and a field access
     * set it for their arguments, and every other element, including a type operator, passes its own scope to its children.
     */
    private fun isAssertionScopeDisabled(element: BirElement): Boolean {
        var current = element
        while (true) {
            when (val parent = current.treeParent) {
                null -> return false
                is BirDeclaration -> return false
                is BirMemberAccessExpression<*> -> {
                    val child = current
                    val index = parent.arguments.indexOfFirst { it === child }
                    if (index < 0) return false
                    val kind = parameterKind(parent, index) ?: return false
                    return when (kind) {
                        // Always drop nullability assertions on dispatch receivers, assuming that it will throw NPE.
                        //
                        // NB there are some members in Kotlin built-in classes which are NOT implemented as platform method calls,
                        // and thus break this assertion - e.g., 'Array<T>.iterator()' and similar functions.
                        // See KT-30908 for more details.
                        IrParameterKind.DispatchReceiver -> true
                        IrParameterKind.ExtensionReceiver -> isReceiverAssertionsDisabled ||
                                !isWithUnifiedNullChecks && parent.origin.isOperatorWithNoNullabilityAssertionsOnExtensionReceiver
                        IrParameterKind.Regular -> isCallToMethodWithTypeCheckBarrier(parent)
                        IrParameterKind.Context -> false
                    }
                }
                is BirGetField -> return true
                is BirSetField -> if (parent.receiver === current) return true else current = parent
                else -> current = parent
            }
        }
    }

    private fun parameterKind(expression: BirMemberAccessExpression<*>, index: Int): IrParameterKind? {
        val function = when (expression) {
            is BirFunctionAccessExpression -> expression.symbol.owner
            is BirFunctionReference -> expression.symbol.owner
            is BirPropertyReference -> expression.getter?.owner
                ?: return IrParameterKind.DispatchReceiver.takeIf { expression.field?.owner?.isStatic == false }
            else -> return null
        }
        return function.parameters.getOrNull(index)?.kind
    }

    private fun isCallToMethodWithTypeCheckBarrier(expression: BirMemberAccessExpression<*>): Boolean =
        (expression.symbol.owner as? BirSimpleFunction)
            ?.let {
                val bridgeInfo = specialBridgeMethods.findSpecialWithOverride(context.ir(it), includeSelf = true)
                // The JVM BE adds null checks around platform dependent special bridge methods (Map.getOrDefault and the version of
                // MutableMap.remove with two arguments).
                bridgeInfo != null && !bridgeInfo.first.hasPlatformDependent()
            } == true

    private val IrStatementOrigin?.isOperatorWithNoNullabilityAssertionsOnExtensionReceiver
        get() = this is IrStatementOrigin.COMPONENT_N || this in operatorsWithNoNullabilityAssertionsOnExtensionReceiver

    companion object {
        private val operatorsWithNoNullabilityAssertionsOnExtensionReceiver = hashSetOf(
            IrStatementOrigin.PREFIX_INCR, IrStatementOrigin.POSTFIX_INCR,
            IrStatementOrigin.PREFIX_DECR, IrStatementOrigin.POSTFIX_DECR
        )
    }
}

/**
 * Adds `toArray` methods to the classes that implement `Collection`. Whether a class is such a class is asked of its IR class,
 * because the supertypes are IR types.
 */
internal class BirToArrayLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "ToArrayLowering"

    private val irContext = context.irContext
    private val irBuiltIns = context.irBuiltIns
    private val symbols = irContext.symbols

    private val collectionClasses = key<BirClass> { irClass ->
        val ir = irClass.sourceIr as? IrClass
        ir != null && !ir.isJvmInterface && ir.isCollectionSubClass
    }

    private val IrClass.superClass: IrClass?
        get() = superTypes.mapNotNull { it.getClass()?.takeIf { superClass -> superClass.isClass } }.singleOrNull()

    override fun lower(file: BirFile) {
        session.forEach(collectionClasses) { irClass ->
            val ir = context.ir(irClass)
            val indirectCollectionSubClass = generateSequence(ir.superClass) { it.superClass }.firstOrNull {
                it.origin != IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB
            }?.isCollectionSubClass == true

            irClass.findOrCreate(indirectCollectionSubClass, { context.ir(it).isGenericToArray(irContext) }) { bridge ->
                val function = irClass.addToArrayFunction(if (bridge != null) Modality.FINAL else Modality.OPEN)
                val elementType = BirTypeParameterImpl().apply {
                    initOffsets(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
                    markFilled()
                    origin = JvmLoweredDeclarationOrigin.TO_ARRAY
                    name = Name.identifier("T")
                    variance = Variance.INVARIANT
                    index = 0
                    superTypes = listOf(irBuiltIns.anyNType)
                }
                function.typeParameters = function.typeParameters + elementType
                function.returnType = irBuiltIns.arrayClass.typeWith((session.irOf(elementType) as IrTypeParameter).defaultType)
                val receiver = function.newParameter(SpecialNames.THIS, irClass.defaultType, IrParameterKind.DispatchReceiver)
                val prototype = function.newParameter(Name.identifier("array"), function.returnType, IrParameterKind.Regular)
                val builder = context.builder(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
                val call = if (bridge == null) {
                    builder.irCall(symbols.genericToArray, symbols.genericToArray.owner.returnType)
                } else {
                    builder.irCall(bridge.symbol, bridge.returnType)
                }
                call.arguments[0] = builder.irGet(receiver)
                call.arguments[1] = builder.irGet(prototype)
                function.setBodyReturning(call)
            }

            irClass.findOrCreate(indirectCollectionSubClass, { context.ir(it).isNonGenericToArray() }) { bridge ->
                val function = irClass.addToArrayFunction(if (bridge != null) Modality.FINAL else Modality.OPEN)
                function.returnType = irBuiltIns.arrayClass.typeWith(irBuiltIns.anyNType)
                val receiver = function.newParameter(SpecialNames.THIS, irClass.defaultType, IrParameterKind.DispatchReceiver)
                val builder = context.builder(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
                val call = if (bridge == null) {
                    builder.irCall(symbols.nonGenericToArray, symbols.nonGenericToArray.owner.returnType)
                } else {
                    builder.irCall(bridge.symbol, bridge.returnType)
                }
                call.arguments[0] = builder.irGet(receiver)
                function.setBodyReturning(call)
            }
        }
    }

    private fun BirClass.addToArrayFunction(modality: Modality): BirFunctionImpl {
        val function = BirFunctionImpl().apply {
            initOffsets(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
            markFilled()
            origin = JvmLoweredDeclarationOrigin.TO_ARRAY
            name = Name.identifier("toArray")
            visibility = DescriptorVisibilities.PUBLIC
            this.modality = modality
            // Replaced by the caller; the type has to be set before the IR function is created for the type parameter.
            returnType = irBuiltIns.anyNType
        }
        declarations.add(function)
        return function
    }

    private fun BirFunction.newParameter(name: Name, type: IrType, kind: IrParameterKind): BirValueParameter {
        val parameter = BirValueParameterImpl().apply {
            initOffsets(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
            markFilled()
            origin = JvmLoweredDeclarationOrigin.TO_ARRAY
            this.name = name
            this.type = type
            this.kind = kind
        }
        parameters = parameters + parameter
        return parameter
    }

    private fun BirFunction.setBodyReturning(value: BirExpression) {
        val newBody = BirBlockBodyImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET)
        newBody.statements.add(BirReturnImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, irBuiltIns.nothingType, symbol, value))
        body = newBody
    }

    private fun BirClass.findOrCreate(
        indirectSubclass: Boolean,
        matcher: (BirSimpleFunction) -> Boolean,
        fallback: (BirSimpleFunction?) -> Unit
    ) {
        val existing = declarations.firstOrNull { it is BirSimpleFunction && it.name.asString() == "toArray" && matcher(it) } as BirSimpleFunction?
        if (existing != null) {
            // This is an explicit override of a method defined in `kotlin.collections.AbstractCollection`
            // or `java.util.Collection`. From here on, the frontend will check the existence of implementations;
            // we just need to match visibility in the former case to the latter.
            if (existing.visibility == DescriptorVisibilities.INTERNAL) {
                // If existing `toArray` is internal, create a public bridge method
                // to preserve binary compatibility with code generated by the old back-end.
                // NB This will preserve existing custom `toArray` signature.
                fallback(existing)
            } else {
                existing.visibility = DescriptorVisibilities.PUBLIC
            }
            return
        }
        if (indirectSubclass) {
            // There's a Kotlin class up the hierarchy that should already have `toArray`.
            return
        }
        fallback(null)
    }
}

internal class BirSafeCallChainFoldingLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "JvmSafeCallChainFoldingLowering"

    private val irBuiltIns = context.irBuiltIns
    private val eqeq: IrElement = irBuiltIns.eqeqSymbol.owner

    private val sites = BirIndexKey<BirExpression>(replaces, listOf(BirBlock::class.java, BirCall::class.java)) { element ->
        when (element) {
            is BirBlock -> element.statements.size == 2 && element.statements[0] is BirVariable && element.statements[1] is BirWhen
            else -> (element as BirCall).symbol.owner.sourceIr === eqeq
        }
    }.also { context.keys += it }

    override fun lower(file: BirFile) {
        session.traverseInTreeOrder(sites, { true }) { element ->
            when (element) {
                is BirBlock -> element.replaceBy(::foldBlock)
                is BirCall -> element.replaceBy(::foldEquals)
                else -> {}
            }
        }
    }

    private fun BirExpression.irNot(): BirExpression {
        val booleanNot = context.bir(irBuiltIns.booleanNotSymbol)
        return BirCallImpl(startOffset, endOffset, booleanNot.returnType, booleanNot).also { it.arguments[0] = this }
    }

    private fun irAndAnd(left: BirExpression, right: BirExpression): BirExpression {
        val andand = context.bir(irBuiltIns.andandSymbol)
        return BirCallImpl(right.startOffset, right.endOffset, andand.returnType, andand).apply {
            arguments[0] = left
            arguments[1] = right
        }
    }

    private fun BirExpression.irEqEqNull(): BirExpression {
        val function = context.bir(irBuiltIns.eqeqSymbol)
        val argument = this
        return BirCallImpl(startOffset, endOffset, function.returnType, function).apply {
            arguments[0] = argument
            arguments[1] = BirConstImpl(argument.startOffset, argument.endOffset, irBuiltIns.nothingNType, IrConstKind.Null, null)
        }
    }

    private fun BirExpression.wrapWithBlock(origin: IrStatementOrigin?): BirBlock =
        BirBlockImpl(this.startOffset, this.endOffset, this.type, origin).also { it.statements.add(this) }

    private fun irTrue(startOffset: Int, endOffset: Int) =
        BirConstImpl(startOffset, endOffset, irBuiltIns.booleanType, IrConstKind.Boolean, true)

    private fun irFalse(startOffset: Int, endOffset: Int) =
        BirConstImpl(startOffset, endOffset, irBuiltIns.booleanType, IrConstKind.Boolean, false)

    private fun irGet(startOffset: Int, endOffset: Int, variable: BirVariable): BirGetValue =
        BirGetValueImpl(startOffset, endOffset, variable.type, variable.symbol)

    private val BirExpression.isConstantLike: Boolean
        get() = this is BirConst || this is BirGetSingletonValue
                || this is BirGetValue && this.symbol.owner.origin == IrDeclarationOrigin.INSTANCE_RECEIVER

    private fun irValNotNull(startOffset: Int, endOffset: Int, irVariable: BirVariable): BirExpression =
        if (irVariable.type.isJvmNullable() || irVariable.initializer?.isConstantLike != true)
            irGet(startOffset, endOffset, irVariable).irEqEqNull().irNot()
        else
            irTrue(startOffset, endOffset)

    private fun IrType.isJvmNullable(): Boolean =
        isNullable() || hasAnnotation(JvmAnnotationNames.ENHANCED_NULLABILITY_ANNOTATION)

    private fun IrType.isJvmPrimitive(): Boolean =
        (isBoolean() || isByte() || isShort() || isInt() || isLong() || isChar() || isFloat() || isDouble()) &&
                !hasAnnotation(JvmAnnotationNames.ENHANCED_NULLABILITY_ANNOTATION)

    private fun composite(startOffset: Int, endOffset: Int, vararg statements: BirStatement): BirComposite =
        BirCompositeImpl(startOffset, endOffset, irBuiltIns.booleanType, null).also { it.statements.addAll(statements) }

    private fun newWhen(startOffset: Int, endOffset: Int, type: IrType, origin: IrStatementOrigin, branches: List<BirBranch>): BirWhen =
        BirWhenImpl(startOffset, endOffset, type, origin).also { it.branches.addAll(branches) }

    private class NullCheck(val tmpVal: BirVariable, val whenExpr: BirWhen)

    /** The part common to a safe call and an elvis: `{ val tmp = ...; when { tmp == null -> ...; else -> ... } }`. */
    private fun BirBlock.parseNullCheck(): NullCheck? {
        if (this.statements.size != 2) return null
        val tmpVal = this.statements[0] as? BirVariable ?: return null
        val whenExpr = this.statements[1] as? BirWhen ?: return null
        if (whenExpr.branches.size != 2) return null
        val ifNullBranchCondition = whenExpr.branches[0].condition
        if (ifNullBranchCondition !is BirCall) return null
        if (ifNullBranchCondition.symbol.owner.sourceIr !== eqeq) return null
        val arg0 = ifNullBranchCondition.arguments[0]
        if (arg0 !is BirGetValue || arg0.symbol != tmpVal.symbol) return null
        val arg1 = ifNullBranchCondition.arguments[1]
        if (arg1 !is BirConst || arg1.value != null) return null
        return NullCheck(tmpVal, whenExpr)
    }

    private fun foldBlock(block: BirBlock): BirExpression {
        val nullCheck = block.parseNullCheck() ?: return block
        val ifNullBranch = nullCheck.whenExpr.branches[0]
        val ifNotNullBranch = nullCheck.whenExpr.branches[1]
        val ifNullBranchResult = ifNullBranch.result
        if (ifNullBranchResult is BirConst && ifNullBranchResult.value == null) {
            return foldSafeCall(block, nullCheck.tmpVal, ifNullBranch, ifNotNullBranch)
        }
        val elvisLhs = nullCheck.tmpVal.initializer ?: return block
        val ifNonNullBranchResult = ifNotNullBranch.result
        if (ifNonNullBranchResult !is BirGetValue || ifNonNullBranchResult.symbol != nullCheck.tmpVal.symbol) return block
        return foldElvis(block, nullCheck.tmpVal, elvisLhs, ifNullBranchResult)
    }

    private fun foldSafeCall(safeCallBlock: BirBlock, safeCallTmpVal: BirVariable, ifNullBranch: BirBranch, ifNotNullBranch: BirBranch): BirExpression {
        val startOffset = safeCallBlock.startOffset
        val endOffset = safeCallBlock.endOffset
        val safeCallType = safeCallBlock.type

        val tmpValInitializer = safeCallTmpVal.initializer
        if (tmpValInitializer is BirBlock && tmpValInitializer.origin == JvmLoweredStatementOrigin.FOLDED_SAFE_CALL) {
            val foldedBlock: BirBlock = tmpValInitializer
            val foldedWhen = foldedBlock.statements[0] as BirWhen
            val safeReceiverCondition = foldedWhen.branches[0].condition
            val safeReceiverResult = foldedWhen.branches[0].result
            safeCallTmpVal.initializer = safeReceiverResult
            safeCallTmpVal.type = safeReceiverResult.type
            val foldedConditionPart = composite(startOffset, endOffset, safeCallTmpVal, irValNotNull(startOffset, endOffset, safeCallTmpVal))
            foldedBlock.type = safeCallType
            foldedWhen.type = safeCallType
            foldedWhen.branches[0].condition = irAndAnd(safeReceiverCondition, foldedConditionPart)
            foldedWhen.branches[0].result = ifNotNullBranch.result
            return foldedBlock
        } else {
            val foldedCondition = composite(startOffset, endOffset, safeCallTmpVal, irValNotNull(startOffset, endOffset, safeCallTmpVal))
            val safeCallResult = ifNotNullBranch.result
            val nullResult = ifNullBranch.result
            val foldedWhen = newWhen(
                startOffset, endOffset, safeCallType, JvmLoweredStatementOrigin.FOLDED_SAFE_CALL,
                listOf(
                    BirBranchImpl(startOffset, endOffset, foldedCondition, safeCallResult),
                    BirBranchImpl(startOffset, endOffset, irTrue(startOffset, endOffset), nullResult)
                )
            )
            return foldedWhen.wrapWithBlock(JvmLoweredStatementOrigin.FOLDED_SAFE_CALL)
        }
    }

    private fun foldElvis(elvisBlock: BirBlock, elvisTmpVal: BirVariable, elvisLhs: BirExpression, elvisRhs: BirExpression): BirExpression {
        val startOffset = elvisBlock.startOffset
        val endOffset = elvisBlock.endOffset
        val elvisType = elvisBlock.type

        when {
            elvisLhs is BirBlock && elvisLhs.origin == JvmLoweredStatementOrigin.FOLDED_SAFE_CALL -> {
                val safeCallWhen = elvisLhs.statements[0] as BirWhen
                val safeCallCondition = safeCallWhen.branches[0].condition
                val safeCallResult = safeCallWhen.branches[0].result
                elvisTmpVal.initializer = safeCallResult
                elvisTmpVal.type = safeCallResult.type
                val foldedConditionPart = composite(startOffset, endOffset, elvisTmpVal, irValNotNull(startOffset, endOffset, elvisTmpVal))
                val branches = ArrayList<BirBranch>()
                branches.add(
                    BirBranchImpl(
                        startOffset, endOffset,
                        irAndAnd(safeCallCondition, foldedConditionPart),
                        irGet(startOffset, endOffset, elvisTmpVal)
                    )
                )
                if (elvisRhs.isFoldedSafeCallWithNonNullResult()) {
                    val rhsInnerWhen = (elvisRhs as BirBlock).statements[0] as BirWhen
                    branches.addAll(rhsInnerWhen.branches.toList())
                } else {
                    branches.add(BirBranchImpl(startOffset, endOffset, irTrue(startOffset, endOffset), elvisRhs))
                }
                return newWhen(startOffset, endOffset, elvisType, JvmLoweredStatementOrigin.FOLDED_ELVIS, branches)
                    .wrapWithBlock(JvmLoweredStatementOrigin.FOLDED_ELVIS)
            }
            elvisLhs is BirBlock && elvisLhs.origin == JvmLoweredStatementOrigin.FOLDED_ELVIS -> {
                val innerElvisWhen = elvisLhs.statements[0] as BirWhen
                val innerElvisLastBranch = innerElvisWhen.branches.last()
                val innerElvisRhs = innerElvisLastBranch.result
                elvisTmpVal.initializer = innerElvisRhs
                elvisTmpVal.type = innerElvisRhs.type
                val newCondition = composite(startOffset, endOffset, elvisTmpVal, irValNotNull(startOffset, endOffset, elvisTmpVal))
                innerElvisLastBranch.condition = newCondition
                innerElvisLastBranch.result = irGet(startOffset, endOffset, elvisTmpVal)
                innerElvisWhen.branches.add(
                    BirBranchImpl(
                        startOffset, endOffset,
                        irTrue(startOffset, endOffset),
                        elvisRhs
                    )
                )
                innerElvisWhen.type = elvisType
                return innerElvisWhen.wrapWithBlock(JvmLoweredStatementOrigin.FOLDED_ELVIS)
            }
            else -> {
                val newCondition = composite(startOffset, endOffset, elvisTmpVal, irValNotNull(startOffset, endOffset, elvisTmpVal))
                val foldedWhen = newWhen(
                    startOffset, endOffset, elvisType, JvmLoweredStatementOrigin.FOLDED_ELVIS,
                    listOf(
                        BirBranchImpl(startOffset, endOffset, newCondition, irGet(startOffset, endOffset, elvisTmpVal)),
                        BirBranchImpl(startOffset, endOffset, irTrue(startOffset, endOffset), elvisRhs)
                    )
                )
                return foldedWhen.wrapWithBlock(JvmLoweredStatementOrigin.FOLDED_ELVIS)
            }
        }
    }

    private fun BirExpression.isFoldedSafeCallWithNonNullResult(): Boolean {
        if (this !is BirBlock) return false
        if (this.origin != JvmLoweredStatementOrigin.FOLDED_SAFE_CALL) return false
        val innerWhen = this.statements[0] as? BirWhen ?: return false
        val safeCallResult = innerWhen.branches[0].result
        return !safeCallResult.type.isJvmNullable()
    }

    private fun foldEquals(expression: BirCall): BirExpression {
        if (expression.symbol.owner.sourceIr !== eqeq) return expression
        val startOffset = expression.startOffset
        val endOffset = expression.endOffset
        val left = expression.arguments[0] ?: throw AssertionError("No value argument #0")
        val right = expression.arguments[1] ?: throw AssertionError("No value argument #1")
        if (left is BirBlock && left.origin == JvmLoweredStatementOrigin.FOLDED_SAFE_CALL && right.type.isJvmPrimitive()) {
            val safeCallWhen = left.statements[0] as BirWhen
            val safeCallResult = safeCallWhen.branches[0].result
            expression.arguments[0] = safeCallResult
            safeCallWhen.branches[0].result = expression
            safeCallWhen.branches[1].result = irFalse(startOffset, endOffset)
            safeCallWhen.type = expression.type
            return safeCallWhen.wrapWithBlock(origin = null)
        }
        if (right is BirBlock && right.origin == JvmLoweredStatementOrigin.FOLDED_SAFE_CALL && left.type.isJvmPrimitive()) {
            val safeCallWhen = right.statements[0] as BirWhen
            val safeCallResult = safeCallWhen.branches[0].result
            expression.arguments[1] = safeCallResult
            safeCallWhen.branches[0].result = expression
            safeCallWhen.branches[1].result = irFalse(startOffset, endOffset)
            safeCallWhen.type = expression.type
            return safeCallWhen.wrapWithBlock(origin = null)
        }
        return expression
    }
}
