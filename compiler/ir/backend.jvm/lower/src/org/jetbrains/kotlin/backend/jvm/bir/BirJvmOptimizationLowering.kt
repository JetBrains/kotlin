/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.jvm.JvmLoweredStatementOrigin
import org.jetbrains.kotlin.backend.jvm.ir.IrInlineScopeResolver
import org.jetbrains.kotlin.backend.jvm.ir.findInlineCallSites
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isBoolean
import org.jetbrains.kotlin.ir.types.isInt
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableAny
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.util.OperatorNameConventions

/**
 * Almost every block, `when` and read of a temporary variable matters to this lowering, and the result depends on the order
 * in which they are processed. So the lowering takes them from the index in the order of the tree, which costs about as much
 * as walking the tree.
 */
internal class BirJvmOptimizationLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "JvmOptimizationLowering"

    private val irContext = context.irContext
    private val irBuiltIns = context.irBuiltIns
    private val eqeq: IrElement = irBuiltIns.eqeqSymbol.owner

    private val sites = BirIndexKey<BirElement>(
        replaces,
        listOf(
            BirCall::class.java, BirWhen::class.java, BirBlockBody::class.java, BirContainerExpression::class.java,
            BirGetValue::class.java, BirSetValue::class.java,
        ),
    ) { element ->
        when (element) {
            is BirCall -> {
                val callee = element.symbol.owner
                callee.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || callee.isNegationFunction() ||
                        callee.sourceIr === eqeq || callee.isObjectEquals
            }
            is BirGetValue -> {
                val variable = element.symbol.owner
                variable is BirVariable && variable.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && !variable.isVar
            }
            else -> true
        }
    }.also { context.keys += it }

    private fun BirFunction.hasOnlyDispatchReceiver(): Boolean =
        parameters.size == 1 && parameters[0].kind == IrParameterKind.DispatchReceiver

    private fun BirFunction.isNegationFunction(): Boolean =
        name == OperatorNameConventions.NOT && hasOnlyDispatchReceiver() && parameters[0].type.isBoolean()

    private fun isNegation(expression: BirExpression): Boolean =
        expression is BirCall && expression.symbol.owner.isNegationFunction()

    private val BirFunction.isObjectEquals: Boolean
        get() = name.asString() == "equals" && parameters.size == 2 && parameters[0].kind == IrParameterKind.DispatchReceiver &&
                parameters[1].kind == IrParameterKind.Regular && parameters[1].type.isNullableAny()

    private fun getOperandsIfCallToEQEQOrEquals(call: BirCall): Pair<BirExpression, BirExpression>? =
        if (call.symbol.owner.sourceIr === eqeq || call.symbol.owner.isObjectEquals) {
            val left = call.arguments[0]!!
            val right = call.arguments[1]!!
            left to right
        } else {
            null
        }

    private lateinit var file: BirFile
    private var inlineScopeResolver: IrInlineScopeResolver? = null
    private val dontTouchTemporaryVals = HashSet<BirVariable>()
    private val isEliminationForbidden: (BirVariable) -> Boolean = { it in dontTouchTemporaryVals }

    override fun lower(file: BirFile) {
        this.file = file
        inlineScopeResolver = null
        dontTouchTemporaryVals.clear()
        session.traverseInTreeOrder(sites, ::enter, ::exit)
    }

    private fun enter(element: BirElement): Boolean {
        when (element) {
            is BirContainerExpression -> {
                if (element.origin == IrStatementOrigin.WHEN) {
                    // Don't optimize out 'when' subject initialized with a variable,
                    // otherwise we might get somewhat weird debugging behavior.
                    val subject = element.statements.firstOrNull()
                    if (subject is BirVariable && subject.initializer is BirGetValue) {
                        dontTouchTemporaryVals.add(subject)
                    }
                }
                if (element.origin == IrStatementOrigin.POSTFIX_DECR || element.origin == IrStatementOrigin.POSTFIX_INCR) {
                    element.rewritePostfixIncrDecr()?.let {
                        element.replaceWith(it)
                        return false
                    }
                }
                if (element.origin == IrStatementOrigin.FOR_LOOP) {
                    reuseLoopVariableAsInductionVariableIfPossible(element)
                }
            }
            is BirGetValue -> {
                val replacement = optimizeGetValue(element)
                if (replacement !== element) element.replaceWith(replacement)
                return false
            }
            else -> {}
        }
        return true
    }

    private fun exit(element: BirElement) {
        when (element) {
            is BirCall -> {
                val replacement = optimizeCall(element)
                if (replacement !== element) element.replaceWith(replacement)
            }
            is BirWhen -> {
                val replacement = optimizeWhen(element)
                if (replacement !== element) element.replaceWith(replacement)
            }
            is BirBlockBody -> removeUnnecessaryTemporaryVariables(element.statements)
            is BirContainerExpression -> {
                removeUnnecessaryTemporaryVariables(element.statements)
                removeUnnecessaryIrTypeOperatorCall(element)
            }
            is BirSetValue -> rewritePrefixIncrDecr(element)?.let { element.replaceWith(it) }
            else -> {}
        }
    }

    private fun optimizeCall(expression: BirCall): BirExpression {
        val callee = expression.symbol.owner
        if (callee.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) {
            return optimizePropertyAccess(expression)
        }

        if (isNegation(expression) && isNegation(expression.dispatchReceiver!!)) {
            return (expression.dispatchReceiver as BirCall).dispatchReceiver!!
        }

        getOperandsIfCallToEQEQOrEquals(expression)?.let { [left, right] ->
            if (left.isNullConst() && right.isNullConst())
                return BirConstImpl(expression.startOffset, expression.endOffset, irBuiltIns.booleanType, IrConstKind.Boolean, true)

            if (left.isNullConst() && right is BirConst || right.isNullConst() && left is BirConst)
                return BirConstImpl(expression.startOffset, expression.endOffset, irBuiltIns.booleanType, IrConstKind.Boolean, false)
        }

        return expression
    }

    private fun BirExpression.isNullConst() = this is BirConst && this.kind == IrConstKind.Null
    private fun BirExpression.isTrueConst() = this is BirConst && this.kind == IrConstKind.Boolean && this.value == true
    private fun BirExpression.isFalseConst() = this is BirConst && this.kind == IrConstKind.Boolean && this.value == false

    private fun optimizePropertyAccess(expression: BirCall): BirExpression {
        val accessor = expression.symbol.owner
        if (accessor.modality != Modality.FINAL || accessor.isExternal) return expression
        val property = accessor.correspondingPropertySymbol?.owner ?: return expression
        if (property.isLateinit) return expression
        val backingField = property.backingField ?: return expression
        val data = expression.findAncestor<BirDeclaration>() ?: return expression
        // The inline call sites are those of the IR the file was converted from. The lowerings that run on BIR before this one
        // do not add inline lambdas and do not move them to another class, so the containers are the same.
        val resolver = inlineScopeResolver
            ?: (file.sourceIr as IrFile).findInlineCallSites(irContext).also { inlineScopeResolver = it }
        val scope = resolver.findContainer(session.irOf(data)) ?: return expression
        if (scope !== (accessor.parent as BirElementBase).sourceIr || scope !== (backingField.parent as BirElementBase).sourceIr) {
            return expression
        }
        val receiver = expression.dispatchReceiver
        val builder = context.builder(expression)
        val block = builder.irBlock(resultType = expression.type) {
            if (backingField.isStatic && receiver != null && receiver !is BirGetValue) {
                // If the field is static, evaluate the receiver for potential side effects.
                +receiver.coerceToUnit()
            }
            if (accessor.parameters.any { it.kind == IrParameterKind.Regular }) {
                +BirSetFieldImpl().apply {
                    initOffsets(expression.startOffset, expression.endOffset)
                    symbol = backingField.symbol
                    this.receiver = receiver.takeUnless { backingField.isStatic }
                    value = expression.arguments.last()!!
                    type = irBuiltIns.unitType
                }
            } else {
                +BirGetFieldImpl().apply {
                    initOffsets(expression.startOffset, expression.endOffset)
                    symbol = backingField.symbol
                    type = expression.type
                    this.receiver = receiver.takeUnless { backingField.isStatic }
                }
            }
        }
        return block.statements.singleOrNull() as? BirExpression ?: block
    }

    private fun BirExpression.coerceToUnit(): BirExpression =
        if (type.isUnit() || type.isNothing()) {
            this
        } else {
            BirTypeOperatorCallImpl(
                startOffset, endOffset, irBuiltIns.unitType, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, irBuiltIns.unitType, this
            )
        }

    private fun optimizeWhen(expression: BirWhen): BirExpression {
        val isCompilerGenerated = expression.origin == null
        // Remove all branches with constant false condition.
        expression.branches.removeIf {
            it.condition.isFalseConst() && isCompilerGenerated
        }
        if (expression.origin == IrStatementOrigin.ANDAND) {
            // Replace conjunction condition with intrinsic "and" function call
            return BirCallImpl(
                expression.startOffset, expression.endOffset, irBuiltIns.booleanType, context.bir(irBuiltIns.andandSymbol)
            ).apply {
                arguments[0] = expression.branches[0].condition
                arguments[1] = expression.branches[0].result
            }
        }
        if (expression.origin == IrStatementOrigin.OROR) {
            return BirCallImpl(
                expression.startOffset, expression.endOffset, irBuiltIns.booleanType, context.bir(irBuiltIns.ororSymbol)
            ).apply {
                arguments[0] = expression.branches[0].condition
                arguments[1] = expression.branches[1].result
            }
        }

        // If there are no conditions left, remove the 'when' entirely and replace it with an empty block.
        if (expression.branches.size == 0) {
            return BirBlockImpl(expression.startOffset, expression.endOffset, irBuiltIns.unitType)
        }

        // If the only condition that is left has a constant true condition, remove the 'when' in favor of the result.
        val firstBranch = expression.branches.first()
        if (firstBranch.condition.isTrueConst() && isCompilerGenerated) {
            return firstBranch.result
        }

        return expression
    }

    // Remove unnecessary GETSTATIC when @JvmStatic functions call each other
    private fun removeUnnecessaryIrTypeOperatorCall(container: BirContainerExpression) {
        val statements = container.statements
        val typeOperatorCalls = statements.filter {
            it is BirTypeOperatorCall
                    && it.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT
                    && it.argument is BirGetField
        }
        if (typeOperatorCalls.isEmpty())
            return

        val data = container.findAncestor<BirDeclaration>()
        typeOperatorCalls.forEach {
            val arg = ((it as BirTypeOperatorCall).argument as BirGetField).symbol.owner
            if (arg.parentClassOrNull == data?.parentClassOrNull)
                statements.remove(it)
        }
    }

    private fun reuseLoopVariableAsInductionVariableIfPossible(irForLoopBlock: BirContainerExpression) {
        if (irForLoopBlock.statements.size != 2) return
        val loopInitialization = irForLoopBlock.statements[0] as? BirComposite ?: return
        val inductionVariableIndex = loopInitialization.statements.indexOfFirst { it.isInductionVariable() }
        if (inductionVariableIndex < 0) return
        val inductionVariable = loopInitialization.statements[inductionVariableIndex] as? BirVariable ?: return

        val loopVariablePosition = findLoopVariablePosition(irForLoopBlock.statements[1]) ?: return
        val [loopVariableContainer, loopVariableIndex] = loopVariablePosition
        val loopVariable = loopVariableContainer.statements[loopVariableIndex] as? BirVariable ?: return
        val loopVariableInitializer = loopVariable.initializer ?: return
        if (loopVariableInitializer !is BirGetValue) return
        if (loopVariableInitializer.symbol != inductionVariable.symbol) return

        val inductionVariableType = inductionVariable.type
        val loopVariableType = loopVariable.type
        if (loopVariableType.isNullable()) return
        if (loopVariableType.classifierOrNull != inductionVariableType.classifierOrNull) return

        val newLoopVariable = BirVariableImpl(
            loopVariable.startOffset, loopVariable.endOffset, loopVariable.origin,
            loopVariable.name, loopVariableType,
            isVar = true, // NB original loop variable is 'val'
        )
        newLoopVariable.initializer = inductionVariable.initializer
        loopInitialization.statements[inductionVariableIndex] = newLoopVariable
        loopVariableContainer.statements.removeAt(loopVariableIndex)

        // The reads and writes of both variables in the loop now refer to the new variable.
        val loop = irForLoopBlock.statements[1]
        for (reference in session.referencesTo(inductionVariable) + session.referencesTo(loopVariable)) {
            if (!reference.isInside(loop)) continue
            when (reference) {
                is BirGetValue -> {
                    reference.type = newLoopVariable.type
                    reference.symbol = newLoopVariable
                }
                is BirSetValue -> reference.symbol = newLoopVariable
                else -> {}
            }
        }
    }

    private fun BirElement.isInside(ancestor: BirElement): Boolean {
        var element = treeParent
        while (element != null) {
            if (element === ancestor) return true
            element = element.treeParent
        }
        return false
    }

    private fun BirStatement.isInductionVariable() =
        this is BirVariable && origin == irContext.inductionVariableOrigin && name.asString() == "inductionVariable"

    private fun findLoopVariablePosition(statement: BirStatement): Pair<BirContainerExpression, Int>? {
        when (statement) {
            is BirDoWhileLoop -> {
                // Expecting counter loop
                if (statement.origin != JvmLoweredStatementOrigin.DO_WHILE_COUNTER_LOOP) return null
                val doWhileLoopBody = statement.body as? BirComposite ?: return null
                if (doWhileLoopBody.origin != IrStatementOrigin.FOR_LOOP_INNER_WHILE) return null
                val iterationInitialization = doWhileLoopBody.statements[0] as? BirComposite ?: return null
                val loopVariableIndex = iterationInitialization.statements.indexOfFirst { it.isLoopVariable() }
                if (loopVariableIndex < 0) return null
                return iterationInitialization to loopVariableIndex
            }
            is BirWhen -> {
                // Expecting if-guarded counter loop
                val doWhileLoop = statement.branches[0].result as? BirDoWhileLoop ?: return null
                return findLoopVariablePosition(doWhileLoop)
            }
            else -> {
                return null
            }
        }
    }

    private fun BirStatement.isLoopVariable() =
        this is BirVariable && origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE

    private fun BirContainerExpression.rewritePostfixIncrDecr(): BirCall? {
        val tmpVar = this.statements[0] as? BirVariable ?: return null
        val getIncrVar = tmpVar.initializer as? BirGetValue ?: return null
        if (!getIncrVar.type.isInt()) return null

        val setVar = this.statements[1] as? BirSetValue ?: return null
        if (setVar.symbol != getIncrVar.symbol) return null
        val setVarValue = setVar.value as? BirCall ?: return null
        val calleeName = setVarValue.symbol.owner.name
        if (calleeName != OperatorNameConventions.INC && calleeName != OperatorNameConventions.DEC) return null
        val calleeArg = setVarValue.dispatchReceiver as? BirGetValue ?: return null
        if (calleeArg.symbol != tmpVar.symbol) return null

        val getTmpVar = this.statements[2] as? BirGetValue ?: return null
        if (getTmpVar.symbol != tmpVar.symbol) return null

        val delta = BirConstImpl(
            startOffset, endOffset, irBuiltIns.intType, IrConstKind.Int, if (calleeName == OperatorNameConventions.INC) 1 else -1
        )
        val intPostfixIncrDecr = context.bir(irContext.symbols.intPostfixIncrDecr)
        return BirCallImpl(this.startOffset, this.endOffset, intPostfixIncrDecr.returnType, intPostfixIncrDecr).apply {
            arguments[0] = getIncrVar
            arguments[1] = delta
        }
    }

    private fun rewritePrefixIncrDecr(expression: BirSetValue): BirExpression? {
        if (!expression.symbol.owner.type.isInt())
            return null

        when (expression.origin) {
            IrStatementOrigin.PREFIX_INCR, IrStatementOrigin.PREFIX_DECR -> {
                return prefixIncr(expression, if (expression.origin == IrStatementOrigin.PREFIX_INCR) 1 else -1)
            }
            IrStatementOrigin.PLUSEQ, IrStatementOrigin.MINUSEQ -> {
                val argument = (expression.value as BirCall).arguments[1]!!
                if (!hasSameLineNumber(argument, expression)) {
                    return null
                }
                return rewriteCompoundAssignmentAsPrefixIncrDecr(expression, argument, expression.origin == IrStatementOrigin.MINUSEQ)
            }
            IrStatementOrigin.EQ -> {
                val value = expression.value
                if (!hasSameLineNumber(value, expression)) {
                    return null
                }
                if (value is BirCall) {
                    val receiver = value.arguments.getOrNull(0) ?: return null
                    val symbol = expression.symbol
                    if (!hasSameLineNumber(receiver, expression)) {
                        return null
                    }
                    if (value.origin == IrStatementOrigin.PLUS || value.origin == IrStatementOrigin.MINUS) {
                        val argument = value.arguments[1]!!
                        if (receiver is BirGetValue && receiver.symbol == symbol && hasSameLineNumber(argument, expression)) {
                            return rewriteCompoundAssignmentAsPrefixIncrDecr(
                                expression, argument, value.origin == IrStatementOrigin.MINUS
                            )
                        }
                    }
                }
            }
        }
        return null
    }

    private fun rewriteCompoundAssignmentAsPrefixIncrDecr(
        expression: BirSetValue,
        value: BirExpression?,
        isMinus: Boolean
    ): BirExpression? {
        if (value is BirConst && value.kind == IrConstKind.Int) {
            val delta = value.value as Int
            val upperBound = Byte.MAX_VALUE.toInt() + (if (isMinus) 1 else 0)
            val lowerBound = Byte.MIN_VALUE.toInt() + (if (isMinus) 1 else 0)
            if (delta in lowerBound..upperBound) {
                return prefixIncr(expression, if (isMinus) -delta else delta)
            }
        }
        return null
    }

    private fun prefixIncr(expression: BirSetValue, delta: Int): BirExpression {
        val startOffset = expression.startOffset
        val endOffset = expression.endOffset
        val intPrefixIncrDecr = context.bir(irContext.symbols.intPrefixIncrDecr)
        return BirCallImpl(startOffset, endOffset, intPrefixIncrDecr.returnType, intPrefixIncrDecr).apply {
            arguments[0] = BirGetValueImpl(startOffset, endOffset, expression.symbol.owner.type, expression.symbol)
            arguments[1] = BirConstImpl(startOffset, endOffset, irBuiltIns.intType, IrConstKind.Int, delta)
        }
    }

    private fun hasSameLineNumber(e1: BirElement, e2: BirElement) =
        getLineNumberForOffset(e1.startOffset) == getLineNumberForOffset(e2.startOffset)

    private fun getLineNumberForOffset(offset: Int): Int =
        file.fileEntry.getLineNumber(offset) + 1

    private fun getInlineableValueForTemporaryVal(statement: BirStatement): BirExpression? {
        val variable = statement as? BirVariable ?: return null
        if (variable.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || variable.isVar) return null
        if (isEliminationForbidden(variable)) return null

        when (val initializer = variable.initializer) {
            is BirConst ->
                return initializer
            is BirGetValue ->
                when (val initializerValue = initializer.symbol.owner) {
                    is BirVariable ->
                        return when {
                            initializerValue.isVar ->
                                null
                            initializerValue.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE ->
                                getInlineableValueForTemporaryVal(initializerValue)
                                    ?: initializer
                            else ->
                                initializer
                        }
                    is BirValueParameter ->
                        return if (initializerValue.isAssignable)
                            null
                        else
                            initializer
                }
            else -> {}
        }

        return null
    }

    private fun optimizeGetValue(expression: BirGetValue): BirExpression {
        // Replace IrGetValue of an immutable temporary variable with a constant
        // initializer with the constant initializer.
        val variable = expression.symbol.owner
        return when (val replacement = getInlineableValueForTemporaryVal(variable)) {
            is BirConst -> BirConstImpl(expression.startOffset, expression.endOffset, replacement.type, replacement.kind, replacement.value)
            is BirGetValue -> BirGetValueImpl(
                expression.startOffset,
                expression.endOffset,
                replacement.type,
                replacement.symbol,
                replacement.origin
            )
            else ->
                expression
        }
    }

    private fun removeUnnecessaryTemporaryVariables(statements: MutableList<BirStatement>) {
        // Remove declarations of immutable temporary variables that can be inlined.
        statements.removeIf {
            getInlineableValueForTemporaryVal(it) != null
        }

        // Remove a block that contains only two statements: the declaration of a temporary
        // variable and a load of the value of that temporary variable with just the initializer
        // for the temporary variable. We only perform this transformation for compiler generated
        // temporary variables. Local variables can be changed at runtime and therefore eliminating
        // an actual local variable changes debugging behavior.
        if (statements.size == 2) {
            val first = statements[0]
            val second = statements[1]
            if (first is BirVariable
                && first.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE
                && second is BirGetValue
                && first.symbol == second.symbol
            ) {
                statements.clear()
                first.initializer?.let { statements.add(it) }
            }
        }
    }
}
