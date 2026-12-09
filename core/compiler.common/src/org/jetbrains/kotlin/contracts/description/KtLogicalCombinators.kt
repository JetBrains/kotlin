/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.contracts.description

class KtBinaryLogicExpression<Type, Diagnostic>(
    val left: KtBooleanExpression<Type, Diagnostic>,
    val right: KtBooleanExpression<Type, Diagnostic>,
    val kind: LogicOperationKind
) : KtBooleanExpression<Type, Diagnostic> {
    override val erroneous: Boolean
        get() = left.erroneous || right.erroneous

    override fun <R, D> accept(contractDescriptionVisitor: KtContractDescriptionVisitor<R, D, Type, Diagnostic>, data: D): R {
        return contractDescriptionVisitor.visitLogicalBinaryOperationContractExpression(this, data)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is KtBinaryLogicExpression<*, *>) return false
        return left == other.left && right == other.right && kind == other.kind
    }

    override fun hashCode(): Int {
        var result = left.hashCode()
        result = 31 * result + right.hashCode()
        result = 31 * result + kind.hashCode()
        return result
    }
}

class KtLogicalNot<Type, Diagnostic>(val arg: KtBooleanExpression<Type, Diagnostic>) : KtBooleanExpression<Type, Diagnostic> {
    override val erroneous: Boolean
        get() = arg.erroneous

    override fun <R, D> accept(contractDescriptionVisitor: KtContractDescriptionVisitor<R, D, Type, Diagnostic>, data: D): R =
        contractDescriptionVisitor.visitLogicalNot(this, data)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is KtLogicalNot<*, *>) return false
        return arg == other.arg
    }

    override fun hashCode(): Int = arg.hashCode()
}
