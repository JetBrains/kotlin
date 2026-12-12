/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.impl

import com.intellij.psi.stubs.StubElement
import com.intellij.util.io.StringRef
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.stubs.KotlinNameReferenceExpressionStub
import org.jetbrains.kotlin.psi.stubs.KotlinStubElement

@KtImplementationDetail
class KotlinNameReferenceExpressionStubImpl(
    parent: StubElement<*>?,
    private val referencedNameRef: StringRef,
    internal val kind: KotlinNameReferenceKind,
) : KotlinStubBaseImpl<KtNameReferenceExpression>(parent, KtNodeTypes.REFERENCE_EXPRESSION), KotlinNameReferenceExpressionStub {
    override val referencedName: String
        get() = referencedNameRef.string

    val isClassRef: Boolean
        get() = kind == KotlinNameReferenceKind.CLASS

    val isTypeParameterRef: Boolean
        get() = kind == KotlinNameReferenceKind.TYPE_PARAMETER

    @KtImplementationDetail
    override fun copyInto(newParent: StubElement<*>?): KotlinNameReferenceExpressionStubImpl = KotlinNameReferenceExpressionStubImpl(
        parent = newParent,
        referencedNameRef = referencedNameRef,
        kind = kind,
    )

    @KtImplementationDetail
    override fun isEquivalentTo(other: KotlinStubElement<*>): Boolean =
        other is KotlinNameReferenceExpressionStubImpl &&
                other.kind == kind &&
                other.referencedNameRef == referencedNameRef
}
