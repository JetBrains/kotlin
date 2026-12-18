/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi

import com.intellij.lang.ASTNode
import com.intellij.openapi.diagnostic.Logger
import com.intellij.psi.stubs.StubElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.psi.stubs.KotlinPlaceHolderStub
import org.jetbrains.kotlin.utils.exceptions.logErrorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry

/**
 * Represents a dot-qualified expression for member/extension access.
 *
 * ### Example:
 *
 * ```kotlin
 * val len = str.length
 * //        ^________^
 * ```
 */
@OptIn(KtImplementationDetail::class)
class KtDotQualifiedExpression : KtExpressionImplStub<StubElement<KtDotQualifiedExpression>>, KtQualifiedExpression {
    @KtImplementationDetail
    constructor(node: ASTNode) : super(node)

    @OptIn(KtIdeApi::class)
    @KtImplementationDetail
    constructor(stub: KotlinPlaceHolderStub<KtDotQualifiedExpression>) : super(stub, KtNodeTypes.DOT_QUALIFIED_EXPRESSION)

    override fun <R, D> accept(visitor: KtVisitor<R, D>, data: D): R {
        return visitor.visitDotQualifiedExpression(this, data)
    }

    override val receiverExpression: KtExpression
        get() = stubReceiverExpression ?: super.receiverExpression

    @KtPsiInconsistencyHandling
    override val receiverExpressionOrNull: KtExpression?
        get() = stubReceiverExpression ?: super.receiverExpressionOrNull

    private val stubReceiverExpression: KtExpression?
        get() = getChildStubValue(index = 0)

    override val selectorExpression: KtExpression?
        get() = getChildStubValue(index = 1) ?: super.selectorExpression

    private fun getChildStubValue(index: Int): KtExpression? {
        val stub = stub
        if (stub != null) {
            val childExpressionsByStub = getChildExpressionsByStub(stub)
            // If one part is missing in the stub, we cannot be sure whether we have a receiver or a selector
            if (childExpressionsByStub != null && childExpressionsByStub.size == 2) {
                return childExpressionsByStub[index]
            }
        }

        return null
    }

    private fun getChildExpressionsByStub(stub: StubElement<KtDotQualifiedExpression>): List<KtExpression>? {
        val expressions = stub.childrenStubs.mapNotNull { it.psi as? KtExpression }
        if (expressions.size !in 1..2) {
            LOG.logErrorWithAttachment("Invalid stub structure. DOT_QUALIFIED_EXPRESSION must have one or two children. Was: ${expressions.size}") {
                withPsiEntry("file", containingFile)
            }

            return null
        }

        return expressions
    }

    companion object {
        private val LOG = Logger.getInstance(KtDotQualifiedExpression::class.java)
    }
}
