/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.codegen

import org.jetbrains.kotlin.backend.common.IrWhenUtils
import org.jetbrains.kotlin.backend.jvm.JvmLoweredStatementOrigin
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isFalseConst
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.util.isTrueConst
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.org.objectweb.asm.Label
import org.jetbrains.org.objectweb.asm.Type

// TODO: eliminate the temporary variable
class SwitchGenerator(private val expression: IrWhen, private val data: BlockInfo, private val codegen: ExpressionCodegen) {
    data class ExpressionToLabel(val expression: IrExpression, val label: Label)
    data class CallToLabel(val call: IrCall, val label: Label)
    data class ValueToLabel(val value: Any?, val label: Label)

    private val context = codegen.context

    // @return null if the IrWhen cannot be emitted as lookupswitch or tableswitch.
    fun generate(): PromisedValue? {
        val expressionToLabels = ArrayList<ExpressionToLabel>()
        var elseExpression: IrExpression? = null
        val callToLabels = ArrayList<CallToLabel>()

        // Parse the when structure. Note that the condition can be nested. See matchConditions() for details.
        for (branch in expression.branches) {
            if (branch is IrElseBranch) {
                elseExpression = branch.result
            } else {
                val conditions = IrWhenUtils.matchConditions(context.irBuiltIns.ororSymbol, branch.condition) {
                    it is IrCall || it.unwrapNullGuardedComparison() != null
                }?.map { it as? IrCall ?: it.unwrapNullGuardedComparison()!! } ?: return null
                val thenLabel = Label()
                expressionToLabels.add(ExpressionToLabel(branch.result, thenLabel))
                callToLabels += conditions.map { CallToLabel(it, thenLabel) }
            }
        }

        // switch isn't applicable if there's no case at all, e.g., when() { else -> ... }
        if (callToLabels.size == 0)
            return null

        val calls = callToLabels.map { it.call }

        // To generate a switch from a when it must be a comparison of a single
        // variable, the "subject", against a series of constants. We assume the
        // subject is the left hand side of the first condition, provided the
        // first condition is a comparison of the form
        //
        //     CALL EQEQ(var,_)
        //
        // or, for Byte and Short subjects, CALL EQEQ(var.toInt(),_), or, for
        // unsigned subjects, CALL EQEQ(<unsafe-coerce-to-unboxed><UInt, Int>(var),_) (and
        // similarly for UByte and UShort) arising from the unwrapping of the
        // unsigned inline class.

        val firstCondition = callToLabels[0].call
        if (firstCondition.symbol != context.irBuiltIns.eqeqSymbol) return null
        val subject = firstCondition.arguments[0]
        return when {
            subject is IrGetValue || subject is IrCall || subject is IrConst && subject.kind == IrConstKind.String -> // also generate tableswitch for literal string subject
                generatePrimitiveSwitch(subject, calls, callToLabels, expressionToLabels, elseExpression)
            else ->
                null
        }?.genOptimizedIfEnoughCases()
    }

    private fun generatePrimitiveSwitch(
        subject: IrExpression,
        conditions: List<IrCall>,
        callToLabels: ArrayList<CallToLabel>,
        expressionToLabels: ArrayList<ExpressionToLabel>,
        elseExpression: IrExpression?
    ): Switch? {
        generateIntLikeSwitch(callToLabels, expressionToLabels, elseExpression)?.let { return it }

        // Checks if all conditions are CALL EQEQ(var,constant)
        if (!areConstantComparisons(conditions)) return null

        return when {
            areConstStringComparisons(conditions) -> {
                val cases = extractSwitchCasesAndFilterUnreachableLabels(callToLabels, expressionToLabels)
                StringSwitch(
                    subject,
                    elseExpression,
                    expressionToLabels,
                    cases
                )
            }
            else ->
                null
        }
    }

    private fun areConstantComparisons(conditions: List<IrCall>): Boolean {

        fun isValidIrGetValueTypeLHS(): Boolean {
            val lhs = conditions.map {
                it.takeIf { it.symbol == context.irBuiltIns.eqeqSymbol }?.arguments[0] as? IrGetValue
            }
            return lhs.all { it != null && it.symbol == lhs[0]!!.symbol }
        }

        fun isValidIrConstTypeLHS(): Boolean {
            val lhs = conditions.map {
                it.takeIf { it.symbol == context.irBuiltIns.eqeqSymbol }?.arguments[0] as? IrConst
            }
            return lhs.all { it != null && it.value == lhs[0]!!.value }
        }

        // All conditions are equality checks && all LHS refer to the same tmp variable.
        if (!isValidIrGetValueTypeLHS() && !isValidIrConstTypeLHS())
            return false

        // All RHS are constants
        if (conditions.any { it.arguments[1] !is IrConst })
            return false

        return true
    }

    // Checks that all conditions are of the form
    //
    //   CALL EQEQ(var, constant)
    //
    // where var is the same variable of type Int, Char, Byte, Short, UInt, UByte or UShort (nullable or not), and
    // constant is either `null` or a constant of the same type. Comparisons of Byte and Short values with constants
    // are widened to Int, and comparisons of unsigned values are done on the underlying signed values, so conditions
    // of the forms
    //
    //   CALL EQEQ(var.toInt(), Int constant)
    //   CALL EQEQ(<unsafe-coerce-to-unboxed><UInt, Int>(var), <unsafe-coerce-to-unboxed><UInt, Int>(constant))
    //
    // are accepted as well (similarly for UByte and UShort), where var can also be implicitly cast from a nullable type.
    //
    // @return null if the conditions don't match this form.
    private fun generateIntLikeSwitch(
        callToLabels: List<CallToLabel>,
        expressionToLabels: ArrayList<ExpressionToLabel>,
        elseExpression: IrExpression?
    ): IntSwitch? {
        var subject: IrGetValue? = null
        val allCases = ArrayList<ValueToLabel>(callToLabels.size)
        for ((call, label) in callToLabels) {
            if (call.symbol != context.irBuiltIns.eqeqSymbol) return null
            val constant = call.arguments[1] ?: return null
            val case = call.arguments[0]?.toIntSwitchCase(constant) ?: return null
            val variable = case.first
            if (subject == null) {
                subject = variable
            } else if (variable.symbol != subject.symbol) {
                return null
            }
            allCases += ValueToLabel(case.second, label)
        }
        val switchSubject = subject ?: return null

        // Don't generate repeated cases, which are unreachable but allowed in Kotlin.
        // Only keep the first encountered case. A non-nullable subject never matches `null`.
        val isNullableSubject = switchSubject.type.isNullable()
        val cases = allCases.distinctBy { it.value }.filter { it.value != null || isNullableSubject }

        expressionToLabels.removeUnreachableLabels(cases)

        return IntSwitch(switchSubject, elseExpression, expressionToLabels, cases)
    }

    // @return the compared variable and the Int value of the constant (null for the `null` constant),
    // or null if this is not a comparison of a supported variable with a constant.
    private fun IrExpression.toIntSwitchCase(rhs: IrExpression): Pair<IrGetValue, Int?>? {
        if (this is IrCall && isUnsignedToSignedCoercion()) {
            val constantCoercion = rhs as? IrCall ?: return null
            if (!constantCoercion.isUnsignedToSignedCoercion()) return null
            if (constantCoercion.typeArguments[0]?.classifierOrNull != typeArguments[0]?.classifierOrNull) return null
            val constant = constantCoercion.arguments[0] as? IrConst ?: return null
            val variable = arguments[0]?.unwrapImplicitCast() as? IrGetValue ?: return null
            if (variable.type.makeNotNull().classifierOrNull != typeArguments[0]?.classifierOrNull) return null
            // Unsigned constants are stored as their signed counterparts, which are also the switch keys.
            val value = when (constant.kind) {
                IrConstKind.Int -> constant.value as Int
                IrConstKind.Byte -> (constant.value as Byte).toInt()
                IrConstKind.Short -> (constant.value as Short).toInt()
                else -> return null
            }
            return variable to value
        }

        val constant = rhs as? IrConst ?: return null
        if (this is IrCall) {
            if (constant.kind != IrConstKind.Int || !isByteOrShortToInt()) return null
            val variable = arguments[0]?.unwrapImplicitCast() as? IrGetValue ?: return null
            if (!variable.type.makeNotNull().let { it.isByte() || it.isShort() }) return null
            return variable to constant.value as Int
        }

        if (this !is IrGetValue) return null
        val subjectType = type.makeNotNull()
        val value = when (constant.kind) {
            IrConstKind.Null -> if (subjectType.isIntSwitchSubjectType()) null else return null
            IrConstKind.Int -> if (subjectType.isInt()) constant.value as Int else return null
            IrConstKind.Char -> if (subjectType.isChar()) (constant.value as Char).code else return null
            IrConstKind.Byte -> if (subjectType.isByte()) (constant.value as Byte).toInt() else return null
            IrConstKind.Short -> if (subjectType.isShort()) (constant.value as Short).toInt() else return null
            else -> return null
        }
        return this to value
    }

    private fun IrType.isIntSwitchSubjectType(): Boolean =
        isInt() || isChar() || isByte() || isShort() || isUnsignedSwitchSubjectType()

    private fun IrType.isUnsignedSwitchSubjectType(): Boolean =
        isUInt() || isUByte() || isUShort()

    private fun IrExpression.unwrapImplicitCast(): IrExpression =
        if (this is IrTypeOperatorCall && operator == IrTypeOperator.IMPLICIT_CAST) argument else this

    private fun IrCall.isUnsignedToSignedCoercion(): Boolean {
        if (symbol != context.symbols.unsafeCoerceToUnboxedIntrinsic) return false
        val from = typeArguments[0] ?: return false
        val to = typeArguments[1] ?: return false
        return from.isUInt() && to.isInt() || from.isUByte() && to.isByte() || from.isUShort() && to.isShort()
    }

    // A comparison of a nullable Byte, Short or unsigned variable with a constant is guarded by a null check, either
    // as a folded safe call:
    //
    //   BLOCK {
    //     WHEN(FOLDED_SAFE_CALL) {
    //       !(var == null) -> CALL EQEQ(var.toInt(), Int constant)
    //       else -> false
    //     }
    //   }
    //
    // or, for unsigned types, as:
    //
    //   BLOCK {
    //     WHEN {
    //       var == null -> false
    //       else -> CALL EQEQ(<unsafe-coerce-to-unboxed><UInt, Int>(var), <unsafe-coerce-to-unboxed><UInt, Int>(constant))
    //     }
    //   }
    //
    // Such a condition is false when var is null, so it is equivalent to the inner comparison dispatched after the
    // null check of the subject, which is what a switch does.
    //
    // @return the inner comparison, or null if this is not such a condition.
    private fun IrExpression.unwrapNullGuardedComparison(): IrCall? {
        val guard = (if (this is IrBlock) statements.singleOrNull() else this) as? IrWhen ?: return null
        if (guard.branches.size != 2) return null
        val firstBranch = guard.branches[0]
        val elseBranch = guard.branches[1]
        if (!elseBranch.condition.isTrueConst()) return null

        val checkedVariable: IrGetValue
        val comparison: IrExpression
        when (guard.origin) {
            JvmLoweredStatementOrigin.FOLDED_SAFE_CALL -> {
                if (!elseBranch.result.isFalseConst()) return null
                val notNullCheck = firstBranch.condition.let { if (it is IrComposite) it.statements.singleOrNull() else it } as? IrCall
                if (notNullCheck == null || notNullCheck.symbol != context.irBuiltIns.booleanNotSymbol) return null
                checkedVariable = notNullCheck.arguments[0]?.nullCheckedVariable() ?: return null
                comparison = firstBranch.result
            }
            null -> {
                if (!firstBranch.result.isFalseConst()) return null
                checkedVariable = firstBranch.condition.nullCheckedVariable() ?: return null
                comparison = elseBranch.result
            }
            else -> return null
        }

        if (comparison !is IrCall || comparison.symbol != context.irBuiltIns.eqeqSymbol) return null
        val conversion = comparison.arguments[0] as? IrCall ?: return null
        if (!conversion.isByteOrShortToInt() && !conversion.isUnsignedToSignedCoercion()) return null
        val comparedVariable = conversion.arguments[0]?.unwrapImplicitCast() as? IrGetValue ?: return null
        return comparison.takeIf { comparedVariable.symbol == checkedVariable.symbol }
    }

    // @return var if this is CALL EQEQ(var, null).
    private fun IrExpression.nullCheckedVariable(): IrGetValue? {
        if (this !is IrCall || symbol != context.irBuiltIns.eqeqSymbol) return null
        if ((arguments[1] as? IrConst)?.kind != IrConstKind.Null) return null
        return arguments[0] as? IrGetValue
    }

    private fun IrCall.isByteOrShortToInt(): Boolean {
        val function = symbol.owner
        val receiverType = function.dispatchReceiverParameter?.type ?: return false
        return function.name.asString() == "toInt" && arguments.size == 1 && (receiverType.isByte() || receiverType.isShort())
    }

    private fun areConstStringComparisons(conditions: List<IrCall>): Boolean {
        return checkTypeSpecifics(
            conditions,
            { it.isString() || it.isNullableString() },
            { it.kind == IrConstKind.String || it.kind == IrConstKind.Null })
    }

    private fun checkTypeSpecifics(
        conditions: List<IrCall>,
        subjectTypePredicate: (IrType) -> Boolean,
        irConstPredicate: (IrConst) -> Boolean
    ): Boolean {
        val lhs = conditions.map { it.arguments[0] as? IrGetValue ?: it.arguments[0] as IrConst }
        if (lhs.any { !subjectTypePredicate(it.type) })
            return false

        val rhs = conditions.map { it.arguments[1] as IrConst }
        if (rhs.any { !irConstPredicate(it) })
            return false

        return true
    }

    private fun extractSwitchCasesAndFilterUnreachableLabels(
        callToLabels: List<CallToLabel>,
        expressionToLabels: ArrayList<ExpressionToLabel>
    ): List<ValueToLabel> {
        // Don't generate repeated cases, which are unreachable but allowed in Kotlin.
        // Only keep the first encountered case:
        val cases =
            callToLabels.map { ValueToLabel((it.call.arguments[1] as IrConst).value, it.label) }.distinctBy { it.value }

        expressionToLabels.removeUnreachableLabels(cases)

        return cases
    }

    private fun ArrayList<ExpressionToLabel>.removeUnreachableLabels(cases: List<ValueToLabel>) {
        val reachableLabels = HashSet(cases.map { it.label })
        removeIf { it.label !in reachableLabels }
    }

    abstract inner class Switch(
        val subject: IrExpression,
        val elseExpression: IrExpression?,
        val expressionToLabels: ArrayList<ExpressionToLabel>
    ) {
        protected val defaultLabel = Label()

        open fun shouldOptimize() = false

        open fun genOptimizedIfEnoughCases(): PromisedValue? {
            if (!shouldOptimize())
                return null

            genSwitch()
            return genBranchTargets()
        }

        protected abstract fun genSwitch()

        protected fun genIntSwitch(unsortedIntCases: List<ValueToLabel>) {
            val intCases = unsortedIntCases.sortedBy { it.value as Int }
            val caseMin = intCases.first().value as Int
            val caseMax = intCases.last().value as Int
            val rangeLength = caseMax.toLong() - caseMin.toLong() + 1L

            // Emit either tableswitch or lookupswitch, depending on the code size.
            //
            // lookupswitch is 2X as large as tableswitch with the same entries. However, lookupswitch is sparse while tableswitch must
            // enumerate all the entries in the range.
            with(codegen) {
                if (preferLookupOverSwitch(intCases.size, rangeLength)) {
                    mv.lookupswitch(defaultLabel, intCases.map { it.value as Int }.toIntArray(), intCases.map { it.label }.toTypedArray())
                } else {
                    val labels = Array(rangeLength.toInt()) { defaultLabel }
                    for (case in intCases)
                        labels[case.value as Int - caseMin] = case.label
                    mv.tableswitch(caseMin, caseMax, defaultLabel, *labels)
                }
            }
        }

        // In modern JVM implementations it shouldn't matter very much for runtime performance
        // whether to choose lookupswitch or tableswitch.
        // The only metric that really matters is bytecode size and here we can estimate:
        // - lookupswitch: ~ 2 * labelsNumber
        // - tableswitch: ~ rangeLength
        private fun preferLookupOverSwitch(labelsNumber: Int, rangeLength: Long): Boolean =
            rangeLength > 2L * labelsNumber || rangeLength > Int.MAX_VALUE

        private fun genBranchTargets(): PromisedValue {
            with(codegen) {
                val endLabel = Label()

                for ((val thenExpression = expression, val label) in expressionToLabels) {
                    mv.visitLabel(label)
                    thenExpression.accept(this, data).also {
                        if (elseExpression != null) {
                            it.materializedAt(expression.type)
                        } else {
                            it.discard()
                        }
                    }
                    mv.goTo(endLabel)
                }

                mv.visitLabel(defaultLabel)
                val result = elseExpression?.accept(this, data)?.materializedAt(expression.type) ?: unitValue
                mv.mark(endLabel)
                return result
            }
        }
    }

    inner class IntSwitch(
        subject: IrGetValue,
        elseExpression: IrExpression?,
        expressionToLabels: ArrayList<ExpressionToLabel>,
        private val cases: List<ValueToLabel>
    ) : Switch(subject, elseExpression, expressionToLabels) {

        // null is handled specially and will never be dispatched from the switch.
        private val nullCaseLabel = cases.find { it.value == null }?.label
        private val intCases = cases.filter { it.value != null }

        // IF is more compact when there are only 1 or fewer branches, in addition to else.
        override fun shouldOptimize() = intCases.size > 1

        override fun genSwitch() {
            // Do not generate line numbers for the table switching. In particular,
            // the subject is extracted from the condition of the first branch which
            // will give the wrong stepping behavior for code such as:
            //
            // when {
            //   x == 42 -> 1
            //   x == 32 -> 2
            //   x == 24 -> 3
            //   ...
            // }
            //
            // If the subject line number is generated, we will not stop on the line
            // of the `when` but instead stop on the `x == 42` line. When x is 24,
            // we would stop on the line `x == 42` and then step to the line `x == 24`.
            // That is confusing and we prefer to stop on the `when` line and then step
            // to the `x == 24` line. This is accomplished by ignoring the line number
            // information for the subject as the `when` line number has already been
            // emitted.
            //
            // A nullable subject is checked for null first, jumping to the case where null is handled, if defined,
            // and to the default label otherwise. Then it is unboxed and dispatched by the switch.
            with(codegen) {
                noLineNumberScope {
                    var subjectValue = subject.accept(this, data)
                    if (subject.type.isNullable() && !AsmUtil.isPrimitive(subjectValue.type)) {
                        subjectValue.materialize()
                        mv.ifnull(nullCaseLabel ?: defaultLabel)
                        // Reevaluating the subject is fine here because it is a read of a temporary.
                        subjectValue = subject.accept(this, data)
                    }
                    val notNullSubjectType = subject.type.makeNotNull()
                    if (notNullSubjectType.isUnsignedSwitchSubjectType()) {
                        // Unbox the unsigned value to its underlying signed primitive (I, B or S), which is an int on the stack.
                        subjectValue.materializeAt(typeMapper.mapType(notNullSubjectType), notNullSubjectType)
                    } else {
                        subjectValue.materializeAt(Type.INT_TYPE, subjectValue.irType)
                    }
                }
                genIntSwitch(intCases)
            }
        }
    }

    // The following when structure:
    //
    //   when (s) {
    //     s1, s2 -> e1,
    //     s3 -> e2,
    //     s4 -> e3,
    //     ...
    //     else -> e
    //   }
    //
    // is implemented as:
    //
    //   // if s is String?, generate the following null check:
    //   if (s == null)
    //     // jump to the case where null is handled, if defined.
    //     // otherwise, jump out of the when().
    //     ...
    //   ...
    //   when (s.hashCode()) {
    //     h1 -> {
    //       if (s == s1)
    //         e1
    //       else if (s == s2)
    //         e1
    //       else if (s == s3)
    //         e2
    //       else
    //         e
    //     }
    //     h2 -> if (s == s3) e2 else e,
    //     ...
    //     else -> e
    //   }
    //
    // where s1.hashCode() == s2.hashCode() == s3.hashCode() == h1,
    //       s4.hashCode() == h2.
    //
    // A tableswitch or lookupswitch is then used for the hash code lookup.

    inner class StringSwitch(
        subject: IrExpression,
        elseExpression: IrExpression?,
        expressionToLabels: ArrayList<ExpressionToLabel>,
        private val cases: List<ValueToLabel>
    ) : Switch(subject, elseExpression, expressionToLabels) {

        private val hashToStringAndExprLabels = HashMap<Int, ArrayList<ValueToLabel>>()
        private val hashAndSwitchLabels = ArrayList<ValueToLabel>()

        init {
            for (case in cases)
                if (case.value != null) // null is handled specially and will never be dispatched from the switch.
                    hashToStringAndExprLabels.getOrPut(case.value.hashCode()) { ArrayList() }.add(
                        ValueToLabel(case.value, case.label)
                    )

            for (key in hashToStringAndExprLabels.keys)
                hashAndSwitchLabels.add(ValueToLabel(key, Label()))
        }

        // Using a switch, the subject string has to be traversed at least twice
        // (hash + comparison * N, where N is #strings hashed into the same bucket).
        // The optimization isn't better than an IF cascade when #switch-targets <= 2.
        //
        // Generate "optimized" version for @EnhancedNullability subject type
        // to model 1.0 behavior causing NPE in case of null value.
        // TODO make 'when' with String subject behavior consistent.
        // see:
        //  box/when/stringOptimization/enhancedNullability.kt
        //  box/when/stringOptimization/flexibleNullability.kt
        //
        // Generate "optimized" version for literal string subject to avoid performance regression
        // see:
        //  box/unit/nullableUnitInWhen3.kt
        override fun shouldOptimize() =
            hashAndSwitchLabels.size > (if (subject is IrConst) 0 else 2) ||
                    subject.type.hasAnnotation(JvmAnnotationNames.ENHANCED_NULLABILITY_ANNOTATION) && hashAndSwitchLabels.isNotEmpty()

        override fun genSwitch() {
            with(codegen) {
                // Do not generate line numbers for the table switching. In particular,
                // the subject is extracted from the condition of the first branch which
                // will give the wrong stepping behavior for code such as:
                //
                // when {
                //   x == "x" -> 1
                //   x == "y" -> 2
                //   x == "z" -> 3
                //   ...
                // }
                //
                // If the subject line number is generated, we will not stop on the line
                // of the `when` but instead stop on the `x == "x"` line. When x is "z",
                // we would stop on the line `x == "x"` and then step to the line `x == "z"`.
                // That is confusing and we prefer to stop on the `when` line and then step
                // to the `x == "z"` line. This is accomplished by ignoring the line number
                // information for the subject as the `when` line number has already been
                // emitted.
                noLineNumberScope {
                    if (subject.type.isNullableString()) {
                        subject.accept(this, data).materialize()
                        mv.ifnull(cases.find { it.value == null }?.label ?: defaultLabel)
                    }
                    // Reevaluating the subject is fine here because it is a read of a temporary.
                    subject.accept(this, data).materialize()
                    mv.invokevirtual("java/lang/String", "hashCode", "()I", false)
                }
                genIntSwitch(hashAndSwitchLabels)

                // Multiple strings can be hashed into the same bucket.
                // Generate an if cascade to resolve that for each bucket.
                for ((val hash = value, val switchLabel = label) in hashAndSwitchLabels) {
                    mv.visitLabel(switchLabel)
                    for ((val string = value, val label) in hashToStringAndExprLabels[hash]!!) {
                        noLineNumberScope {
                            subject.accept(this, data).materialize()
                        }
                        mv.aconst(string)
                        mv.invokevirtual("java/lang/String", "equals", "(Ljava/lang/Object;)Z", false)
                        mv.ifne(label)
                    }
                    mv.goTo(defaultLabel)
                }
            }
        }
    }
}
